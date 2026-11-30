package dev.tcgshop.client.binder;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.binder.BinderServer;
import dev.tcgshop.binder.BinderStyles;
import dev.tcgshop.binder.PersonalBinderData;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.BinderActionPayload;
import dev.tcgshop.pricing.PriceService;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * Personal Binder: freely arrange your cards on pages of 9 pockets.
 *  · "My cards" drawer (your General Binder) and "♥ Wishlist".
 *  · Drag a card into a pocket, or double-click to put it in the first free slot.
 *  · Wishlisted cards you don't own are placed as a veiled slot with ♥ (they don't use up cards).
 *  · Click an occupied pocket = return the card to the General Binder. Drag between pockets = move.
 *  · Shift+click or right-click a card (pocket or drawer) = view it large.
 *  · Customize the cover (color + pattern) and background with what you unlock through advancements.
 *  · 1.0: Ctrl+click pockets (or Ctrl+drag over them) to select several cards; «Select pages» picks every card on the
 *    open spread and «Take out selected» returns them all at once (to the General Binder, or the inventory without one).
 *    «File inventory cards» puts the cards you carry into free pockets. Fixed-size binders (25-card starter) lock the
 *    pockets past their capacity.
 */
public class PersonalBinderScreen extends Screen {
    private record Area(int x, int y, int w, int h, Runnable action) {}

    private final InteractionHand hand;
    private final Set<String> unlocked;
    private final List<Area> areas = new ArrayList<>();
    private int spread;
    private double flipStart = -10;
    private int flipDir = 1;
    private boolean wishTab;
    private EditBox search;
    private double drawerScroll;
    private boolean customizing;
    private String customizeTab = "palette";
    private String lastDrawerClick;
    private long lastDrawerClickTime;
    /** Zoomed view of a card (overlay: the binder keeps page, tab and scroll). */
    private final CardZoom zoom = new CardZoom();
    /** Multi-select: selected pocket indexes. */
    private final Set<Integer> selected = new HashSet<>();
    /** Ctrl+drag over pockets: true = adding to the selection, false = removing, null = not painting. */
    private Boolean paintSelect;

    // dragging
    private String dragCard;
    private int dragFromSlot = -1;
    private double pressX, pressY;
    private boolean dragging;

    private int drawerX, drawerY, drawerW, drawerH, bookX, bookY, bookW, bookH, pageW, pageH;

    public PersonalBinderScreen(InteractionHand hand, List<String> unlocked) {
        super(Component.translatable("item.tcgshop.personal_binder"));
        this.hand = hand;
        this.unlocked = new HashSet<>(unlocked);
    }

    /**
     * 1.4.0 (O, A1-16): the binder data resolved once per render pass. renderBackground, render and renderDrawerButtons each
     * called data(), and every call scanned the inventory and the Accessories slots (reflection) twice. Input handlers
     * still resolve it fresh; between frames it is never reused, so a server sync shows on the next frame as before.
     */
    private PersonalBinderData frameData;

    private PersonalBinderData data() {
        if (frameData != null) return frameData;
        if (minecraft == null || minecraft.player == null) return PersonalBinderData.DEFAULT;
        ItemStack st = dev.tcgshop.binder.PersonalBinders.ownedOrUnbound(minecraft.player, hand);
        return st.isEmpty() ? PersonalBinderData.DEFAULT : st.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT);
    }

    @Override
    protected void init() {
        StyleBake.clear(); // 1.4.0 (O, A1-02): new size / GUI scale: the baked cover and background are redone
        drawerW = 128;
        drawerX = 8;
        drawerY = 30;
        drawerH = height - 56;
        int availW = width - drawerW - 46;
        bookH = Math.min(height - 70, Math.round(availW / 1.45f));
        bookW = Math.round(bookH * 1.45f);
        bookX = drawerX + drawerW + 24 + (availW - bookW) / 2;
        bookY = (height - bookH) / 2 - 4;
        pageW = (bookW - 24) / 2;
        pageH = bookH - 16;
        String prev = search == null ? "" : search.getValue();
        search = new EditBox(font, drawerX + 5, drawerY + 22, drawerW - 10, 13, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(prev);
        search.setResponder(s -> drawerScroll = 0);
        addWidget(search);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        String bg = data().background();
        if (bg.equals("none")) ctx.fillGradient(0, 0, width, height, 0xB0101018, 0xD0050508);
        else {
            StylePainter.background(ctx, bg, 0, 0, width, height, System.nanoTime() / 1e9);
            ctx.fillGradient(0, height - 40, width, height, 0x00000000, 0x55000000);
        }
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        frameData = null;
        frameData = data();
        try {
            renderFrame(ctx, mouseX, mouseY, delta);
        } finally {
            frameData = null;
        }
    }

    @Override
    public void removed() {
        StyleBake.clear(); // 1.4.0 (O, A1-02): free the baked textures with the screen
        super.removed();
    }

    private void renderFrame(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        int realX = mouseX, realY = mouseY;
        if (zoom.isOpen()) { mouseX = -10000; mouseY = -10000; } // no hover or tooltips underneath the zoomed view
        ClientCollection.tick();
        areas.clear();
        double t = System.nanoTime() / 1e9;
        PersonalBinderData d = data();
        int spreads = Math.max(1, (d.pages() + 1) / 2);
        spread = Mth.clamp(spread, 0, spreads - 1);
        selected.removeIf(i -> !isCardPocket(d, i));

        renderBackground(ctx, mouseX, mouseY, delta);
        renderBook(ctx, d, mouseX, mouseY, t, spreads);
        renderDrawer(ctx, mouseX, mouseY, t);
        search.render(ctx, mouseX, mouseY, delta);

        int bx = width - 104, by = 6;
        Ui.button(ctx, bx, by, 96, 18, Component.translatable("tcgshop.personal.customize"), mouseX, mouseY, true, 0xFF8E44AD);
        areas.add(new Area(bx, by, 96, 18, () -> customizing = !customizing));
        Ui.roundGradient(ctx, bookX + bookW / 2 - 70, 6, 140, 18, 0xCC1A1D2B, 0xCC12141F);
        Ui.text(ctx, Component.translatable("item.tcgshop.personal_binder").withStyle(ChatFormatting.BOLD), bookX + bookW / 2 - 70, 6, 140, 18, Ui.GOLD, true);

        // help bar
        Component help = Component.translatable(dragCard != null && dragging ? "tcgshop.personal.help_drag"
                : !selected.isEmpty() ? "tcgshop.personal.help_select" : "tcgshop.personal.help");
        int hw = Math.min(width - 20, font.width(help) + 16);
        Ui.roundGradient(ctx, (width - hw) / 2, height - 20, hw, 15, 0xCC12141F, 0xCC0A0B12);
        Ui.text(ctx, help, (width - hw) / 2, height - 20, hw, 15, 0xFFDDDDDD, false);

        if (customizing) renderCustomize(ctx, mouseX, mouseY, t, d);

        if (dragging && dragCard != null) {
            Catalog.Card c = Catalog.card(dragCard.startsWith(BinderServer.WISH) ? dragCard.substring(BinderServer.WISH.length()) : dragCard);
            if (c != null) {
                int cw = 42, ch = Math.round(cw / Draw.CARD_RATIO);
                ctx.pose().pushPose();
                ctx.pose().translate(0, 0, 400);
                Draw.glow(ctx, mouseX, mouseY, cw, ch, Ui.GOLD, 0.4f);
                ItemStack sp = dragFromSlot >= 0 ? data().special(dragFromSlot) : null;
                Draw.cardFace(ctx, c.texture(), sp != null ? sp : c.stack(), mouseX - cw / 2f, mouseY - ch / 2f, cw, ch, 0.95f);
                ctx.pose().popPose();
            }
        }
        if (zoom.isOpen()) zoom.render(ctx, width, height, realX, realY);
    }

    // ------------------------------------------------------------------ book

    private int pocketW() { return (pageW - 16) / 3; }
    private int pocketH() { return (pageH - 18) / 3; }

    private int pocketX(int side, int i) {
        int spineX = bookX + bookW / 2;
        int pageX = side == 0 ? bookX + 8 : spineX + 4;
        return pageX + 5 + (i % 3) * (pocketW() + 3);
    }

    private int pocketY(int i) { return bookY + 8 + 5 + (i / 3) * (pocketH() + 3); }

    private void renderBook(GuiGraphics ctx, PersonalBinderData d, int mouseX, int mouseY, double t, int spreads) {
        ctx.fill(bookX + 6, bookY + 8, bookX + bookW + 6, bookY + bookH + 8, 0x77000000);
        StylePainter.cover(ctx, d.palette(), d.pattern(), bookX, bookY, bookW, bookH, t);
        Ui.outline(ctx, bookX, bookY, bookW, bookH, 0xFF000000);
        int spineX = bookX + bookW / 2;
        ctx.fillGradient(spineX - 6, bookY, spineX + 6, bookY + bookH, 0x66000000, 0x33000000);
        for (int i = 0; i < 4; i++) {
            int ry = bookY + bookH * (i + 1) / 5;
            Ui.round(ctx, spineX - 5, ry - 2, 10, 5, 0xFFC9CED6);
            ctx.fill(spineX - 4, ry - 1, spineX + 4, ry, 0xFFFFFFFF);
        }
        for (int side = 0; side < 2; side++) renderPage(ctx, d, spread * 2 + side, side, mouseX, mouseY, t);

        double fp = (t - flipStart) / 0.35;
        if (fp < 1) {
            float s = (float) Math.abs(Math.cos(fp * Math.PI));
            int w = Math.round(pageW * s);
            boolean rightSide = (flipDir > 0) == (fp < 0.5);
            int x0 = rightSide ? spineX + 4 : spineX - 4 - w;
            ctx.fillGradient(x0, bookY + 8, x0 + w, bookY + 8 + pageH, 0xFFF7F4ED, 0xFFDCD7CA);
            Ui.outline(ctx, x0, bookY + 8, Math.max(2, w), pageH, 0xFF8A8577);
        }

        int ay = bookY + bookH / 2 - 12;
        if (spread > 0) {
            Ui.button(ctx, bookX - 24, ay, 18, 24, Component.literal("◀"), mouseX, mouseY, true, 0xFF444A60);
            areas.add(new Area(bookX - 24, ay, 18, 24, () -> turn(-1)));
        }
        if (spread < spreads - 1) {
            Ui.button(ctx, bookX + bookW + 6, ay, 18, 24, Component.literal("▶"), mouseX, mouseY, true, 0xFF444A60);
            areas.add(new Area(bookX + bookW + 6, ay, 18, 24, () -> turn(1)));
        } else if (!d.fixedSize() && d.pages() < PersonalBinderData.MAX_PAGES) {
            Ui.button(ctx, bookX + bookW + 6, ay, 18, 24, Component.literal("+"), mouseX, mouseY, true, 0xFF3C8A4A);
            areas.add(new Area(bookX + bookW + 6, ay, 18, 24, () -> ClientCollection.action(BinderActionPayload.PERSONAL_ADD_PAGE, "", 0)));
            if (Ui.in(mouseX, mouseY, bookX + bookW + 6, ay, 18, 24)) setTooltipForNextRenderPass(Component.translatable("tcgshop.personal.add_pages"));
        }
        Component pages = d.fixedSize()
                ? Component.translatable("tcgshop.personal.pages_capacity", spread * 2 + 1, spread * 2 + 2, d.pages(), d.cards(), d.limit())
                : Component.translatable("tcgshop.personal.pages", spread * 2 + 1, spread * 2 + 2, d.pages(), d.filled());
        int pw = font.width(pages) + 12;
        Ui.roundGradient(ctx, bookX + bookW / 2 - pw / 2, bookY + bookH + 4, pw, 13, 0xCC12141F, 0xCC0A0B12);
        Ui.text(ctx, pages, bookX + bookW / 2 - pw / 2, bookY + bookH + 4, pw, 13, 0xFFFFFFFF, false);
    }

    private void renderPage(GuiGraphics ctx, PersonalBinderData d, int page, int side, int mouseX, int mouseY, double t) {
        int spineX = bookX + bookW / 2;
        int x = side == 0 ? bookX + 8 : spineX + 4, y = bookY + 8;
        ctx.fillGradient(x, y, x + pageW, y + pageH, 0xFFF7F4ED, 0xFFE6E1D4);
        Ui.outline(ctx, x, y, pageW, pageH, 0xFF8A8577);
        int pw = pocketW(), ph = pocketH();
        boolean placing = dragging && dragCard != null;
        for (int i = 0; i < 9; i++) {
            int slot = page * 9 + i;
            int px = pocketX(side, i), py = pocketY(i);
            boolean hover = Ui.in(mouseX, mouseY, px, py, pw, ph) && !customizing;
            String id = slot < d.slots().size() ? d.slots().get(slot) : "";
            if (d.isLocked(slot)) { // fixed-size binder (starter): no pocket here
                ctx.fill(px, py, px + pw, py + ph, 0x40303038);
                Ui.outline(ctx, px, py, pw, ph, 0x40505060);
                Ui.outline(ctx, px + pw / 2 - 3, py + ph / 2 - 6, 6, 5, 0x80707080);
                ctx.fill(px + pw / 2 - 5, py + ph / 2 - 1, px + pw / 2 + 5, py + ph / 2 + 6, 0x80707080);
                if (hover) setTooltipForNextRenderPass(Component.translatable("tcgshop.personal.locked_pocket", d.capacity()));
                continue;
            }
            boolean sel = selected.contains(slot);
            int bg = hover && placing ? 0x5543C463 : hover ? 0x40A0C8FF : 0x2090A0B0;
            ctx.fill(px, py, px + pw, py + ph, bg);
            Ui.outline(ctx, px, py, pw, ph, hover && placing ? 0xFF43C463 : 0x7070788A);
            boolean wish = id.startsWith(BinderServer.WISH);
            String cardKey = wish ? id.substring(BinderServer.WISH.length()) : id;
            if (!id.isEmpty() && !(dragging && dragFromSlot == slot)) {
                Catalog.Card c = Catalog.card(cardKey);
                int cw = Math.min(pw - 4, Math.round((ph - 4) * Draw.CARD_RATIO)), ch = Math.round(cw / Draw.CARD_RATIO);
                int cx = px + (pw - cw) / 2, cy = py + (ph - ch) / 2;
                ItemStack special = wish ? null : d.special(slot);
                ItemStack face = special != null ? special : c != null ? c.stack() : ItemStack.EMPTY;
                if (c != null) {
                    ctx.fill(cx + 1, cy + 2, cx + cw + 1, cy + ch + 2, 0x55000000);
                    Draw.cardFace(ctx, c.texture(), face, cx, cy, cw, ch, 1f);
                    if (special != null) SpecialCards.badge(ctx, font, special, cx, cy, cw);
                    if (sel) {
                        ctx.fill(cx, cy, cx + cw, cy + ch, 0x403A7BD5);
                        Ui.outline(ctx, cx - 1, cy - 1, cw + 2, ch + 2, Ui.GOLD);
                        ctx.drawString(font, "✔", cx + cw - 8, cy + 2, Ui.GOLD, true);
                    }
                    if (wish) {
                        boolean owned = ClientCollection.count(cardKey) > 0;
                        ctx.fill(cx, cy, cx + cw, cy + ch, owned ? 0x8010301A : 0xB0101018);
                        ctx.drawString(font, "♥", cx + cw / 2 - 3, cy + ch / 2 - 4, owned ? 0xFF8BE08B : 0xFFFF6FA8, true);
                    } else if (hover && c.rarity().tier > 0) Draw.holo(ctx, cx, cy, cw, ch, c.rarity().tier, c.rarity().color, t, mouseX);
                    if (hover) {
                        List<FormattedCharSequence> tip = new ArrayList<>();
                        tip.add(c.name().getVisualOrderText());
                        tip.add(c.rarity().displayName().copy().withColor(c.rarity().color & 0xFFFFFF).getVisualOrderText());
                        if (special != null) for (Component line : SpecialCards.lines(special)) tip.add(line.getVisualOrderText());
                        tip.add(Component.literal(PriceService.format(PriceService.priceCd(face))).withColor(0xFFD34D).getVisualOrderText());
                        if (wish) tip.add(Component.translatable(ClientCollection.count(cardKey) > 0 ? "tcgshop.personal.wish_owned" : "tcgshop.personal.wish_missing")
                                .withStyle(ChatFormatting.GRAY).getVisualOrderText());
                        else {
                            tip.add(Component.translatable(ClientCollection.hasGeneral ? "tcgshop.personal.click_return" : "tcgshop.personal.click_return_inv")
                                    .withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
                            tip.add(Component.translatable("tcgshop.personal.ctrl_select").withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
                        }
                        tip.add(Component.translatable("tcgshop.binder.zoom_hint_personal").withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
                        setTooltipForNextRenderPass(tip);
                    }
                }
            } else if (id.isEmpty() && hover) {
                ctx.drawCenteredString(font, "+", px + pw / 2, py + ph / 2 - 4, placing ? 0xFF43C463 : 0x883A7BD5);
            }
            ctx.fill(px + 2, py + 2, px + pw / 3, py + 3, 0x55FFFFFF); // plastic sleeve reflection
        }
        String num = String.valueOf(page + 1);
        ctx.drawString(font, num, x + pageW / 2 - font.width(num) / 2, y + pageH - 9, 0xFF8A8577, false);
    }

    private void clickPocket(int slot, String current) {
        if (current.startsWith(BinderServer.WISH)) {
            String key = current.substring(BinderServer.WISH.length());
            if (ClientCollection.count(key) > 0) { // you own it now!: place it for real
                ClientCollection.action(BinderActionPayload.PERSONAL_PLACE, key, slot);
                play(1.4f);
            } else {
                ClientCollection.action(BinderActionPayload.PERSONAL_REMOVE, "", slot);
                play(0.9f);
            }
        } else if (!current.isEmpty()) {
            ClientCollection.action(BinderActionPayload.PERSONAL_REMOVE, "", slot);
            play(0.9f);
        }
    }

    /** Places the card in the first free pocket (current spread first; otherwise, any). */
    private void autoPlace(String card) {
        PersonalBinderData d = data();
        int start = spread * 18, lim = d.limit();
        int target = -1;
        for (int i = start; i < Math.min(lim, start + 18); i++) if (d.slots().get(i).isEmpty()) { target = i; break; }
        if (target < 0) for (int i = 0; i < lim; i++) if (d.slots().get(i).isEmpty()) { target = i; break; }
        if (target < 0) {
            if (minecraft != null && minecraft.player != null)
                minecraft.player.displayClientMessage(d.fixedSize() ? Component.translatable("tcgshop.personal.full_fixed", d.limit()) : Component.translatable("tcgshop.personal.full"), true);
            return;
        }
        place(card, target);
        int targetSpread = target / 18;
        if (targetSpread != spread) turn(targetSpread - spread);
    }

    private void place(String card, int slot) {
        boolean owned = ClientCollection.count(card) > 0;
        String arg = wishTab && !owned ? BinderServer.WISH + card : card;
        if (!owned && !wishTab) return;
        ClientCollection.action(BinderActionPayload.PERSONAL_PLACE, arg, slot);
        play(1.2f);
    }

    private void turn(int dir) {
        spread += dir;
        flipStart = System.nanoTime() / 1e9;
        flipDir = dir;
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(TcgSounds.CARD_FLIP, 0.9f + dir * 0.05f, 0.7f));
    }

    private void play(float pitch) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(TcgSounds.CARD_SLIDE, pitch, 0.6f));
    }

    // ------------------------------------------------------------------ drawer

    /** 1.2 (X1): the drawer's list and what it was built from (it is read twice per frame). */
    private List<Catalog.Card> drawerCache;
    private String drawerKey;

    private List<Catalog.Card> drawerCards() {
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        // rebuilt only when the tab, the search, the collection sync or the language changed: walking the whole catalog
        // (and resolving every card name while searching) on every frame made the drawer lag with big collections
        Catalog.syncNames();
        String key = wishTab + "|" + q + "|" + ClientCollection.revision + "|" + System.identityHashCode(ClientCollection.counts) + "|"
                + System.identityHashCode(ClientCollection.wishlist) + "|" + Catalog.version() + "|"
                + net.minecraft.client.Minecraft.getInstance().getLanguageManager().getSelected();
        if (drawerCache != null && key.equals(drawerKey)) return drawerCache;
        List<Catalog.Card> list = new ArrayList<>();
        drawerKey = key;
        drawerCache = list;
        for (Catalog.CardSet s : Catalog.sets())
            for (Catalog.Card c : s.cards()) {
                boolean in = wishTab ? ClientCollection.wishlist.contains(c.key()) : ClientCollection.count(c.key()) > 0;
                if (in && (q.isEmpty() || Catalog.lowerName(c).contains(q))) list.add(c);
            }
        drawerCache = java.util.Collections.unmodifiableList(list);
        return drawerCache;
    }

    private int drawerTop() { return drawerY + 40; }

    /** Height of the drawer card list (the bottom of the drawer holds the file / select / take out buttons). */
    private int drawerListH() { return Math.max(30, drawerH - 44 - 56); }

    /** Pocket holding a real card (not empty, not a wish, inside the usable pockets). */
    private static boolean isCardPocket(PersonalBinderData d, int i) {
        return i >= 0 && i < d.slots().size() && !d.slots().get(i).isEmpty() && !d.slots().get(i).startsWith(BinderServer.WISH);
    }

    private void renderDrawerButtons(GuiGraphics ctx, int mouseX, int mouseY) {
        PersonalBinderData d = data();
        int x = drawerX + 5, w = drawerW - 10, bh = 15;
        int y = drawerY + drawerH - 4 - 3 * (bh + 3);
        Ui.button(ctx, x, y, w, bh, Component.translatable("tcgshop.personal.deposit"), mouseX, mouseY, true, 0xFF3C8A4A);
        areas.add(new Area(x, y, w, bh, () -> {
            ClientCollection.action(BinderActionPayload.PERSONAL_DEPOSIT, "", 0);
            play(1.2f);
        }));
        if (Ui.in(mouseX, mouseY, x, y, w, bh)) setTooltipForNextRenderPass(Component.translatable("tcgshop.personal.deposit_tip"));
        y += bh + 3;
        int hw = (w - 3) / 2;
        Ui.button(ctx, x, y, hw, bh, Component.translatable("tcgshop.personal.select_pages"), mouseX, mouseY, true, 0xFF444A60);
        areas.add(new Area(x, y, hw, bh, () -> {
            for (int i = spread * 18; i < spread * 18 + 18; i++) if (isCardPocket(d, i)) selected.add(i);
        }));
        boolean any = !selected.isEmpty();
        Ui.button(ctx, x + hw + 3, y, w - hw - 3, bh, Component.translatable("tcgshop.binder.sel_clear"), mouseX, mouseY, any, 0xFF444A60);
        if (any) areas.add(new Area(x + hw + 3, y, w - hw - 3, bh, selected::clear));
        y += bh + 3;
        Ui.button(ctx, x, y, w, bh, Component.translatable("tcgshop.personal.take_selected", selected.size()), mouseX, mouseY, any, 0xFF2F6FB0);
        if (any) areas.add(new Area(x, y, w, bh, this::takeSelected));
        if (Ui.in(mouseX, mouseY, x, y, w, bh)) setTooltipForNextRenderPass(Component.translatable(ClientCollection.hasGeneral ? "tcgshop.personal.take_selected_tip"
                : "tcgshop.personal.take_selected_tip_inv"));
    }

    private void takeSelected() {
        if (selected.isEmpty()) return;
        List<String> idx = new ArrayList<>();
        for (int i : selected) idx.add(String.valueOf(i));
        ClientCollection.action(BinderActionPayload.PERSONAL_REMOVE_MANY, String.join(",", idx), 0);
        selected.clear();
        play(0.9f);
    }

    private void renderDrawer(GuiGraphics ctx, int mouseX, int mouseY, double t) {
        Ui.leather(ctx, drawerX, drawerY, drawerW, drawerH, 0xFF2B2F42, 0xFF1A1D2B);
        int tw = (drawerW - 12) / 2;
        Ui.chip(ctx, drawerX + 5, drawerY + 5, tw, 14, Component.translatable("tcgshop.personal.tab_mine"), !wishTab,
                Ui.in(mouseX, mouseY, drawerX + 5, drawerY + 5, tw, 14), 0xFFE0B33C, 0);
        areas.add(new Area(drawerX + 5, drawerY + 5, tw, 14, () -> { wishTab = false; drawerScroll = 0; }));
        Ui.chip(ctx, drawerX + 7 + tw, drawerY + 5, tw, 14, Component.translatable("tcgshop.personal.tab_wish"), wishTab,
                Ui.in(mouseX, mouseY, drawerX + 7 + tw, drawerY + 5, tw, 14), 0xFFFF6FA8, 0);
        areas.add(new Area(drawerX + 7 + tw, drawerY + 5, tw, 14, () -> { wishTab = true; drawerScroll = 0; }));

        List<Catalog.Card> cards = drawerCards();
        int cols = 3, cw = (drawerW - 14) / cols - 2, ch = Math.round(cw / Draw.CARD_RATIO);
        int top = drawerTop(), h = drawerListH();
        int rows = (cards.size() + cols - 1) / cols;
        drawerScroll = Mth.clamp(drawerScroll, 0, Math.max(0, rows * (ch + 3) - h));
        ctx.enableScissor(drawerX + 2, top, drawerX + drawerW - 2, top + h);
        // 1.4.0 (O, A1-04): all the visible faces first (one flush, no flush per face), then the overlays; drawer cards
        // never overlap, so the pixels are the same as drawing each card whole
        ctx.flush();
        for (int i = 0; i < cards.size(); i++) {
            int x = drawerX + 6 + (i % cols) * (cw + 2), y = top + (i / cols) * (ch + 3) - (int) drawerScroll;
            if (y + ch < top || y > top + h) continue;
            Catalog.Card c = cards.get(i);
            Draw.cardFaceNoFlush(ctx, c.texture(), c.stack(), x, y, cw, ch, 1f);
        }
        for (int i = 0; i < cards.size(); i++) {
            int x = drawerX + 6 + (i % cols) * (cw + 2), y = top + (i / cols) * (ch + 3) - (int) drawerScroll;
            if (y + ch < top || y > top + h) continue;
            Catalog.Card c = cards.get(i);
            boolean hover = Ui.in(mouseX, mouseY, x, y, cw, ch) && Ui.in(mouseX, mouseY, drawerX, top, drawerW, h);
            int n = ClientCollection.count(c.key());
            if (n == 0) ctx.fill(x, y, x + cw, y + ch, 0xB0101018);
            Ui.outline(ctx, x, y, cw, ch, hover ? 0xFFFFFFFF : 0xFF000000);
            if (n > 1) ctx.drawString(font, "x" + n, x + cw - font.width("x" + n) - 1, y + ch - 8, 0xFFFFFFFF, true);
            if (wishTab) ctx.drawString(font, "♥", x + 2, y + 2, n > 0 ? 0xFF8BE08B : 0xFFFF6FA8, true);
            if (hover) setTooltipForNextRenderPass(List.of(c.name().getVisualOrderText(), Component.translatable("tcgshop.personal.drawer_tip").withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText(),
                    Component.translatable("tcgshop.binder.zoom_hint_personal").withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText()));
        }
        ctx.disableScissor();
        if (cards.isEmpty()) {
            int y = top + 10;
            String empty = wishTab ? "tcgshop.personal.wish_empty" : ClientCollection.hasGeneral ? "tcgshop.personal.drawer_empty" : "tcgshop.personal.drawer_no_general";
            for (var line : font.split(Component.translatable(empty), drawerW - 12)) {
                ctx.drawString(font, line, drawerX + 6, y, Ui.MUTED);
                y += 10;
            }
        }
        renderDrawerButtons(ctx, mouseX, mouseY);
    }

    // ------------------------------------------------------------------ customization

    private void renderCustomize(GuiGraphics ctx, int mouseX, int mouseY, double t, PersonalBinderData d) {
        int w = Math.min(360, width - 40), h = Math.min(240, height - 40);
        int x = (width - w) / 2, y = (height - h) / 2;
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 300);
        ctx.fill(0, 0, width, height, 0x88000000);
        Ui.leather(ctx, x, y, w, h, 0xFF2B2F42, 0xFF181B27);
        Ui.text(ctx, Component.translatable("tcgshop.personal.customize").withStyle(ChatFormatting.BOLD), x, y + 5, w, 12, Ui.GOLD, true);
        String[] tabs = {"palette", "pattern", "background"};
        int tw = (w - 20) / 3;
        for (int i = 0; i < tabs.length; i++) {
            int tx = x + 8 + i * (tw + 2);
            String tab = tabs[i];
            Ui.chip(ctx, tx, y + 22, tw, 16, Component.translatable("tcgshop.style.tab." + tab), customizeTab.equals(tab), Ui.in(mouseX, mouseY, tx, y + 22, tw, 16), 0xFFB983FF, 0);
            areas.add(new Area(tx, y + 22, tw, 16, () -> customizeTab = tab));
        }
        List<BinderStyles.Style> styles = BinderStyles.ofKind(customizeTab);
        int sw = 56, sh = 36, cols = Math.max(1, (w - 16) / (sw + 6));
        String current = switch (customizeTab) {
            case "background" -> d.background();
            case "pattern" -> d.pattern();
            default -> d.palette();
        };
        for (int i = 0; i < styles.size(); i++) {
            BinderStyles.Style s = styles.get(i);
            int sx = x + 8 + (i % cols) * (sw + 6), sy = y + 44 + (i / cols) * (sh + 16);
            boolean open = unlocked.contains(s.kind() + "=" + s.id());
            boolean hover = Ui.in(mouseX, mouseY, sx, sy, sw, sh);
            // 1.4.0 (O, A1-02): static previews come from a baked texture of exactly this rectangle (no scissor needed)
            boolean baked = switch (s.kind()) {
                case "background" -> StyleBake.staticBackground(s.id()) && StyleBake.background(ctx, s.id(), sx, sy, sw, sh);
                case "pattern" -> StyleBake.staticPattern(s.id()) && StyleBake.cover(ctx, d.palette(), s.id(), sx, sy, sw, sh);
                default -> false;
            };
            if (!baked) {
                ctx.enableScissor(sx, sy, sx + sw, sy + sh);
                switch (s.kind()) {
                    case "background" -> StylePainter.background(ctx, s.id(), sx, sy, sw, sh, t);
                    case "pattern" -> StylePainter.cover(ctx, d.palette(), s.id(), sx, sy, sw, sh, t);
                    default -> StylePainter.cover(ctx, s.id(), "none", sx, sy, sw, sh, t);
                }
                ctx.disableScissor();
            }
            if (!open) {
                ctx.fill(sx, sy, sx + sw, sy + sh, 0xB0000000);
                Ui.outline(ctx, sx + sw / 2 - 4, sy + sh / 2 - 9, 8, 7, 0xFFCCCCCC);
                Ui.round(ctx, sx + sw / 2 - 6, sy + sh / 2 - 3, 12, 9, 0xFFCCCCCC);
            }
            Ui.outline(ctx, sx, sy, sw, sh, s.id().equals(current) ? Ui.GOLD : hover ? 0xFFFFFFFF : 0xFF000000);
            Ui.text(ctx, Component.translatable(s.translationKey()), sx - 2, sy + sh + 1, sw + 4, 11, open ? Ui.TEXT : Ui.MUTED, false);
            if (hover) {
                if (open) setTooltipForNextRenderPass(Component.translatable(s.translationKey()));
                else setTooltipForNextRenderPass(Component.translatable("tcgshop.style.locked",
                        Component.translatable("advancement." + s.advancement().replace(':', '.') + ".title").withStyle(ChatFormatting.GOLD)));
            }
            if (open) areas.add(new Area(sx, sy, sw, sh, () -> ClientCollection.action(BinderActionPayload.PERSONAL_STYLE, s.kind() + "=" + s.id(), 0)));
        }
        int bx = x + w - 60, by = y + h - 22;
        Ui.button(ctx, bx, by, 52, 16, Component.translatable("gui.done"), mouseX, mouseY, true, 0xFF3C8A4A);
        areas.add(new Area(bx, by, 52, 16, () -> customizing = false));
        ctx.pose().popPose();
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (zoom.isOpen()) return zoom.mouseClicked(mouseX, mouseY, button);
        if (search.mouseClicked(mouseX, mouseY, button)) {
            setFocused(search);
            return true;
        }
        search.setFocused(false);
        // Shift+click or right-click on a card = view it large (a normal click still returns/drags)
        if (!customizing && (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || hasShiftDown()) && tryZoom(mouseX, mouseY)) return true;
        pressX = mouseX;
        pressY = mouseY;
        dragging = false;
        dragCard = null;
        dragFromSlot = -1;
        paintSelect = null;
        if (!customizing && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hasControlDown()) { // multi-select
            PersonalBinderData d = data();
            int slot = pocketAt(mouseX, mouseY);
            if (isCardPocket(d, slot)) {
                paintSelect = !selected.contains(slot);
                if (paintSelect) selected.add(slot);
                else selected.remove(slot);
                play(1.5f);
                return true;
            }
        }
        if (!customizing) {
            PersonalBinderData d = data();
            int slot = pocketAt(mouseX, mouseY);
            if (slot >= 0 && slot < d.slots().size() && !d.slots().get(slot).isEmpty()) {
                dragCard = d.slots().get(slot);
                dragFromSlot = slot;
                return true;
            }
            String drawer = drawerCardAt(mouseX, mouseY);
            if (drawer != null) {
                dragCard = drawer;
                return true;
            }
        }
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (Ui.in(mouseX, mouseY, a.x, a.y, a.w, a.h)) {
                a.action.run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (zoom.isOpen()) return true;
        if (paintSelect != null) { // Ctrl+drag: paint the selection over the pockets you cross
            int slot = pocketAt(mouseX, mouseY);
            if (isCardPocket(data(), slot)) {
                if (paintSelect) selected.add(slot);
                else selected.remove(slot);
            }
            return true;
        }
        if (dragCard != null && Math.hypot(mouseX - pressX, mouseY - pressY) > 4) dragging = true;
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (paintSelect != null) {
            paintSelect = null;
            return true;
        }
        if (dragCard == null) return false;
        String card = dragCard;
        int from = dragFromSlot;
        dragCard = null;
        dragFromSlot = -1;
        if (!dragging) {
            if (from >= 0) clickPocket(from, data().slots().get(from));
            else {
                // double-click in the drawer = place in the first free slot
                long now = System.currentTimeMillis();
                if (card.equals(lastDrawerClick) && now - lastDrawerClickTime < 350) {
                    autoPlace(card);
                    lastDrawerClick = null;
                } else {
                    lastDrawerClick = card;
                    lastDrawerClickTime = now;
                }
            }
            return true;
        }
        dragging = false;
        int target = pocketAt(mouseX, mouseY);
        if (from >= 0) {
            if (target < 0 && Ui.in(mouseX, mouseY, drawerX, drawerY, drawerW, drawerH)) {
                ClientCollection.action(BinderActionPayload.PERSONAL_REMOVE, "", from);
                play(0.9f);
            } else if (target >= 0 && target != from && !data().isLocked(target)) {
                // one server action: works without a General Binder and keeps variants / graded cards intact
                ClientCollection.action(BinderActionPayload.PERSONAL_MOVE, String.valueOf(from), target);
                if (selected.remove(from)) selected.add(target);
                play(1.1f);
            }
        } else if (target >= 0 && !data().isLocked(target)) {
            place(card, target);
        }
        return true;
    }

    private boolean tryZoom(double mx, double my) {
        String key;
        boolean placed = false; // real card placed in a pocket (no longer counted in the General Binder, but it's yours)
        PersonalBinderData d = data();
        int slot = pocketAt(mx, my);
        if (slot >= 0 && slot < d.slots().size() && !d.slots().get(slot).isEmpty()) {
            key = d.slots().get(slot);
            placed = !key.startsWith(BinderServer.WISH);
        } else key = drawerCardAt(mx, my);
        if (key == null) return false;
        if (key.startsWith(BinderServer.WISH)) key = key.substring(BinderServer.WISH.length());
        Catalog.Card c = Catalog.card(key);
        if (c == null) return false;
        dragCard = null;
        dragFromSlot = -1;
        dragging = false;
        zoom.open(c, placed || ClientCollection.count(key) > 0);
        return true;
    }

    private int pocketAt(double mx, double my) {
        for (int side = 0; side < 2; side++)
            for (int i = 0; i < 9; i++)
                if (Ui.in(mx, my, pocketX(side, i), pocketY(i), pocketW(), pocketH())) return (spread * 2 + side) * 9 + i;
        return -1;
    }

    private String drawerCardAt(double mx, double my) {
        List<Catalog.Card> cards = drawerCards();
        int cols = 3, cw = (drawerW - 14) / cols - 2, ch = Math.round(cw / Draw.CARD_RATIO);
        int top = drawerTop(), h = drawerListH();
        if (!Ui.in(mx, my, drawerX, top, drawerW, h)) return null;
        for (int i = 0; i < cards.size(); i++) {
            int x = drawerX + 6 + (i % cols) * (cw + 2), y = top + (i / cols) * (ch + 3) - (int) drawerScroll;
            if (Ui.in(mx, my, x, y, cw, ch)) return cards.get(i).key();
        }
        return null;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (zoom.isOpen()) return true;
        if (Ui.in(mouseX, mouseY, drawerX, drawerY, drawerW, drawerH)) drawerScroll -= v * 30;
        else if (v != 0 && !customizing) {
            int spreads = Math.max(1, (data().pages() + 1) / 2);
            int ns = Mth.clamp(spread - (int) Math.signum(v), 0, spreads - 1);
            if (ns != spread) turn(ns - spread);
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (zoom.isOpen()) return true;
        return search.isFocused() && search.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (zoom.isOpen()) return zoom.keyPressed(keyCode, scanCode);
        if (search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) return search.keyPressed(keyCode, scanCode, modifiers) || true;
        if (customizing && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            customizing = false;
            return true;
        }
        if (!customizing && keyCode == GLFW.GLFW_KEY_A && hasControlDown()) { // Ctrl+A: select the open spread
            PersonalBinderData d = data();
            for (int i = spread * 18; i < spread * 18 + 18; i++) if (isCardPocket(d, i)) selected.add(i);
            return true;
        }
        if (!selected.isEmpty() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            selected.clear();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
