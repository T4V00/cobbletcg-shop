package dev.tcgshop.client.binder;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.binder.BinderComponents;
import dev.tcgshop.binder.BinderServer;
import dev.tcgshop.binder.BinderStyles;
import dev.tcgshop.binder.PersonalBinderData;
import dev.tcgshop.binder.PersonalBinderMeta;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.network.BinderActionPayload;
import dev.tcgshop.pricing.PriceService;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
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
import org.jetbrains.annotations.Nullable;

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
 *  · 2.0.0: 4 / 9 / 12-pocket layouts and named pages (PersonalBinderMeta), a page overview to jump anywhere, auto-fill
 *    of a whole set in collector-number order (missing cards become wish pockets), "Share page" to a friend, and a
 *    read-only mode for a friend's shared page ({@link #openReadOnly}).
 *  · 2.3.0: Page Up / Page Down (controller LB / RB) turn the spread, or switch the Customize tab.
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

    // 2.0.0: layouts, page names, page overview, auto-fill and read-only friend pages
    private boolean overviewOpen, fillOpen;
    /** Page being renamed (-1 = none). */
    private int renamePage = -1;
    private EditBox nameBox, fillSearch;
    private double fillScroll;
    private final boolean readOnly;
    @Nullable private Screen parent;
    private PersonalBinderData roData = PersonalBinderData.DEFAULT;
    private PersonalBinderMeta roMeta = PersonalBinderMeta.DEFAULT;
    private String roOwner = "";
    private PersonalBinderMeta frameMeta;

    // dragging
    private String dragCard;
    private int dragFromSlot = -1;
    private double pressX, pressY;
    private boolean dragging;

    private int drawerX, drawerY, drawerW, drawerH, bookX, bookY, bookW, bookH, pageW, pageH;

    public PersonalBinderScreen(InteractionHand hand, List<String> unlocked) {
        this(hand, unlocked, false);
    }

    private PersonalBinderScreen(InteractionHand hand, List<String> unlocked, boolean readOnly) {
        super(Component.translatable("item.tcgshop.personal_binder"));
        this.hand = hand;
        this.unlocked = new HashSet<>(unlocked);
        this.readOnly = readOnly;
    }

    /**
     * 2.0.0: one page of someone else's Personal Binder (a shared page), with no actions. Pockets: slots ("" / "wish:id"
     * allowed), specials = full stacks by pocket index. Zooming a card uses the source "friend_page".
     */
    public static void openReadOnly(String ownerName, List<String> slots, Map<Integer, ItemStack> specials, String background, String pattern,
                                    String palette, int layout, String pageName, @Nullable Screen parent) {
        int l = PersonalBinderMeta.validLayout(layout);
        List<String> s = new ArrayList<>();
        for (int i = 0; i < l; i++) s.add(slots != null && i < slots.size() && slots.get(i) != null ? slots.get(i) : "");
        Map<String, ItemStack> extra = new java.util.HashMap<>();
        if (specials != null) for (Map.Entry<Integer, ItemStack> e : specials.entrySet())
            if (e.getKey() != null && e.getKey() >= 0 && e.getKey() < l && e.getValue() != null && !e.getValue().isEmpty())
                extra.put(String.valueOf(e.getKey()), e.getValue().copyWithCount(1));
        PersonalBinderScreen scr = new PersonalBinderScreen(InteractionHand.MAIN_HAND, List.of(), true);
        scr.roData = new PersonalBinderData(s, BinderStyles.find("background", background) != null ? background : "none",
                BinderStyles.find("pattern", pattern) != null ? pattern : "none",
                BinderStyles.find("palette", palette) != null ? palette : "classic_red", 0, extra);
        scr.roMeta = new PersonalBinderMeta(l, pageName == null || pageName.isBlank() ? Map.of() : Map.of("0", PersonalBinderMeta.cleanName(pageName)));
        scr.roOwner = ownerName == null ? "?" : ownerName;
        scr.parent = parent;
        net.minecraft.client.Minecraft.getInstance().setScreen(scr);
    }

    @Override
    public void onClose() {
        if (readOnly && minecraft != null) { minecraft.setScreen(parent); return; }
        super.onClose();
    }

    /**
     * 1.4.0 (O, A1-16): the binder data resolved once per render pass. renderBackground, render and renderDrawerButtons each
     * called data(), and every call scanned the inventory and the Accessories slots (reflection) twice. Input handlers
     * still resolve it fresh; between frames it is never reused, so a server sync shows on the next frame as before.
     */
    private PersonalBinderData frameData;

    private PersonalBinderData data() {
        if (readOnly) return roData;
        if (frameData != null) return frameData;
        if (minecraft == null || minecraft.player == null) return PersonalBinderData.DEFAULT;
        ItemStack st = dev.tcgshop.binder.PersonalBinders.ownedOrUnbound(minecraft.player, hand);
        return st.isEmpty() ? PersonalBinderData.DEFAULT : st.getOrDefault(TcgItems.PERSONAL_BINDER_DATA, PersonalBinderData.DEFAULT);
    }

    /** 2.0.0: layout and page names of the binder (resolved once per render pass, like data()). */
    private PersonalBinderMeta meta() {
        if (readOnly) return roMeta;
        if (frameMeta != null) return frameMeta;
        if (minecraft == null || minecraft.player == null) return PersonalBinderMeta.DEFAULT;
        ItemStack st = dev.tcgshop.binder.PersonalBinders.ownedOrUnbound(minecraft.player, hand);
        PersonalBinderMeta m = st.isEmpty() ? null : st.get(BinderComponents.META);
        return m == null ? PersonalBinderMeta.DEFAULT : m;
    }

    private int layout() { return meta().layout(); }

    /** 2.0.0: number of 2-page spreads with the current layout. */
    private int spreads(PersonalBinderData d) { return Math.max(1, (d.pages(layout()) + 1) / 2); }

    /** 2.0.0: pockets per spread. */
    private int perSpread() { return layout() * 2; }

    /** 2.0.0: an overlay panel is open (customize, page overview, auto-fill, rename): the pockets do not react. */
    private boolean overlay() { return customizing || overviewOpen || fillOpen || renamePage >= 0; }

    @Override
    protected void init() {
        StyleBake.clear(); // 1.4.0 (O, A1-02): new size / GUI scale: the baked cover and background are redone
        if (readOnly) { // 2.0.0: one page, centred, no drawer
            drawerW = 0;
            drawerX = drawerY = drawerH = 0;
            bookH = Math.max(80, height - 60);
            bookW = Math.round((bookH - 16) * 0.75f) + 16;
            if (bookW > width - 20) { bookW = width - 20; bookH = Math.round((bookW - 16) / 0.75f) + 16; }
            bookX = (width - bookW) / 2;
            bookY = (height - bookH) / 2;
            pageW = bookW - 16;
            pageH = bookH - 16;
            search = new EditBox(font, -1000, -1000, 10, 10, Component.empty()); // never shown
            return;
        }
        drawerW = 128;
        drawerX = 8;
        drawerY = 30;
        drawerH = height - 56;
        // 2.1.1: UiLayout.personalBook keeps room for the "▶" / "+" arrow right of the book (it was drawn past the right
        // edge of the screen at GUI widths up to ~430, where the book is width-limited)
        int[] bk = dev.tcgshop.client.layout.UiLayout.personalBook(width, height, drawerW);
        bookX = bk[0];
        bookY = bk[1];
        bookW = bk[2];
        bookH = bk[3];
        pageW = (bookW - 24) / 2;
        pageH = bookH - 16;
        String prev = search == null ? "" : search.getValue();
        search = new EditBox(font, drawerX + 5, drawerY + 22, drawerW - 10, 13, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(prev);
        search.setResponder(s -> drawerScroll = 0);
        addWidget(search);
        // 2.0.0: page rename and auto-fill set search boxes (drawn only inside their overlays)
        String prevName = nameBox == null ? "" : nameBox.getValue();
        nameBox = new EditBox(font, width / 2 - 90, height / 2 - 8, 180, 14, Component.translatable("tcgshop.binderui.page_name"));
        nameBox.setMaxLength(PersonalBinderMeta.MAX_NAME);
        nameBox.setValue(prevName);
        String prevFill = fillSearch == null ? "" : fillSearch.getValue();
        int fw = Math.min(300, width - 40);
        fillSearch = new EditBox(font, width / 2 - fw / 2 + 8, Math.max(20, height / 2 - Math.min(260, height - 40) / 2) + 22, fw - 16, 14,
                Component.translatable("tcgshop.binder.set_search"));
        fillSearch.setHint(Component.translatable("tcgshop.binder.set_search").withStyle(ChatFormatting.DARK_GRAY));
        fillSearch.setValue(prevFill);
        fillSearch.setResponder(s -> fillScroll = 0);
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
        dev.tcgshop.client.ui.NightMode.veil(ctx, 0, 0, width, height); // 2.2.1: night mode
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        frameData = null;
        frameMeta = null;
        frameData = data();
        frameMeta = meta();
        try {
            renderFrame(ctx, mouseX, mouseY, delta);
        } finally {
            frameData = null;
            frameMeta = null;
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
        int spreads = spreads(d);
        spread = Mth.clamp(spread, 0, spreads - 1);
        selected.removeIf(i -> !isCardPocket(d, i));

        if (readOnly) { // 2.0.0: a friend's shared page
            renderBackground(ctx, mouseX, mouseY, delta);
            renderReadOnly(ctx, d, mouseX, mouseY, t);
            if (zoom.isOpen()) {
                Hotspots.cover(); // 2.3.0: the zoomed view covers the page: no controller targets underneath
                zoom.render(ctx, width, height, realX, realY);
            }
            return;
        }
        renderBackground(ctx, mouseX, mouseY, delta);
        renderBook(ctx, d, mouseX, mouseY, t, spreads);
        renderDrawer(ctx, mouseX, mouseY, t);
        search.render(ctx, mouseX, mouseY, delta);
        if (!overlay()) hot(ctx, search.getX(), search.getY(), search.getWidth(), search.getHeight()); // 2.3.0

        int bx = width - 104, by = 6;
        Ui.button(ctx, bx, by, 96, 18, Component.translatable("tcgshop.personal.customize"), mouseX, mouseY, true, 0xFF8E44AD);
        areas.add(new Area(bx, by, 96, 18, () -> customizing = !customizing));
        renderTopTools(ctx, mouseX, mouseY); // 2.1.1: also draws the title plate (placed between the tools and "Customize")

        // help bar
        Component help = Component.translatable(dragCard != null && dragging ? "tcgshop.personal.help_drag"
                : !selected.isEmpty() ? "tcgshop.personal.help_select" : "tcgshop.personal.help");
        int hw = Math.min(width - 20, font.width(help) + 16);
        Ui.roundGradient(ctx, (width - hw) / 2, height - 20, hw, 15, 0xCC12141F, 0xCC0A0B12);
        Ui.text(ctx, help, (width - hw) / 2, height - 20, hw, 15, 0xFFDDDDDD, false);

        // 2.3.0: each overlay drops the controller targets underneath it (book, drawer, top bar, an earlier overlay)
        if (customizing) { Hotspots.cover(); renderCustomize(ctx, mouseX, mouseY, t, d); }
        if (overviewOpen) { Hotspots.cover(); renderOverview(ctx, d, mouseX, mouseY); }
        if (fillOpen) { Hotspots.cover(); renderFill(ctx, mouseX, mouseY, delta); }
        if (renamePage >= 0) { Hotspots.cover(); renderRename(ctx, mouseX, mouseY, delta); }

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
        if (zoom.isOpen()) {
            Hotspots.cover(); // 2.3.0: the zoomed view covers the binder: no controller targets underneath
            zoom.render(ctx, width, height, realX, realY);
        }
    }

    /** 2.3.0: controller support: a custom click area drawn this frame (Ui.button / Ui.chip register themselves). */
    private void hot(GuiGraphics ctx, int x, int y, int w, int h) {
        if (w > 0 && h > 0 && Hotspots.collecting()) Hotspots.add(ctx, x, y, w, h);
    }

    // ------------------------------------------------------------------ book

    // 2.0.0: pockets per page follow the layout: 4 = 2x2, 9 = 3x3, 12 = 3x4 (the bottom 10 px hold the page footer)
    static int layoutCols(int l) { return l == 4 ? 2 : 3; }
    static int layoutRows(int l) { return l == 4 ? 2 : l == 12 ? 4 : 3; }
    private int cols() { return layoutCols(layout()); }
    private int rows() { return layoutRows(layout()); }
    private int pocketW() { int c = cols(); return (pageW - 10 - 3 * (c - 1)) / c; }
    private int pocketH() { int r = rows(); return (pageH - 22 - 3 * (r - 1)) / r; }

    private int pageX(int side) {
        if (readOnly) return bookX + 8;
        int spineX = bookX + bookW / 2;
        return side == 0 ? bookX + 8 : spineX + 4;
    }

    private int pocketX(int side, int i) {
        return pageX(side) + 5 + (i % cols()) * (pocketW() + 3);
    }

    private int pocketY(int i) { return bookY + 8 + 5 + (i / cols()) * (pocketH() + 3); }

    private void renderBook(GuiGraphics ctx, PersonalBinderData d, int mouseX, int mouseY, double t, int spreads) {
        ctx.fill(bookX + 6, bookY + 8, bookX + bookW + 6, bookY + bookH + 8, 0x77000000);
        StylePainter.cover(ctx, d.palette(), d.pattern(), bookX, bookY, bookW, bookH, t);
        dev.tcgshop.client.ui.NightMode.veil(ctx, bookX, bookY, bookW, bookH); // 2.2.1: night mode dims the cover (pages drawn over it)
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
            ctx.fillGradient(x0, bookY + 8, x0 + w, bookY + 8 + pageH, dev.tcgshop.client.ui.NightMode.pick(0xFFF7F4ED, 0xFF2A2C37), dev.tcgshop.client.ui.NightMode.pick(0xFFDCD7CA, 0xFF1C1E27)); // 2.2.1: night paper
            Ui.outline(ctx, x0, bookY + 8, Math.max(2, w), pageH, dev.tcgshop.client.ui.NightMode.pick(0xFF8A8577, 0xFF3C3F4E));
        }

        int ay = bookY + bookH / 2 - 12;
        if (spread > 0) {
            Ui.button(ctx, bookX - 24, ay, 18, 24, Component.literal("◀"), mouseX, mouseY, true, 0xFF444A60);
            areas.add(new Area(bookX - 24, ay, 18, 24, () -> turn(-1)));
        }
        if (spread < spreads - 1) {
            Ui.button(ctx, bookX + bookW + 6, ay, 18, 24, Component.literal("▶"), mouseX, mouseY, true, 0xFF444A60);
            areas.add(new Area(bookX + bookW + 6, ay, 18, 24, () -> turn(1)));
        } else if (!d.fixedSize() && d.slots().size() < PersonalBinderData.MAX_SLOTS) {
            Ui.button(ctx, bookX + bookW + 6, ay, 18, 24, Component.literal("+"), mouseX, mouseY, true, 0xFF3C8A4A);
            areas.add(new Area(bookX + bookW + 6, ay, 18, 24, () -> ClientCollection.action(BinderActionPayload.PERSONAL_ADD_PAGE, "", 0)));
            if (Ui.in(mouseX, mouseY, bookX + bookW + 6, ay, 18, 24)) setTooltipForNextRenderPass(Component.translatable("tcgshop.personal.add_pages"));
        }
        Component pages = d.fixedSize()
                ? Component.translatable("tcgshop.personal.pages_capacity", spread * 2 + 1, spread * 2 + 2, d.pages(layout()), d.cards(), d.limit())
                : Component.translatable("tcgshop.personal.pages", spread * 2 + 1, spread * 2 + 2, d.pages(layout()), d.filled());
        int pw = font.width(pages) + 12;
        Ui.roundGradient(ctx, bookX + bookW / 2 - pw / 2, bookY + bookH + 4, pw, 13, 0xCC12141F, 0xCC0A0B12);
        Ui.text(ctx, pages, bookX + bookW / 2 - pw / 2, bookY + bookH + 4, pw, 13, 0xFFFFFFFF, false);
    }

    private void renderPage(GuiGraphics ctx, PersonalBinderData d, int page, int side, int mouseX, int mouseY, double t) {
        int x = pageX(side), y = bookY + 8;
        ctx.fillGradient(x, y, x + pageW, y + pageH, dev.tcgshop.client.ui.NightMode.pick(0xFFF7F4ED, 0xFF262833), dev.tcgshop.client.ui.NightMode.pick(0xFFE6E1D4, 0xFF1D1F28)); // 2.2.1: night paper
        Ui.outline(ctx, x, y, pageW, pageH, dev.tcgshop.client.ui.NightMode.pick(0xFF8A8577, 0xFF3C3F4E));
        int pw = pocketW(), ph = pocketH();
        boolean placing = dragging && dragCard != null;
        int lay = layout();
        for (int i = 0; i < lay; i++) {
            int slot = page * lay + i;
            int px = pocketX(side, i), py = pocketY(i);
            boolean hover = Ui.in(mouseX, mouseY, px, py, pw, ph) && !overlay();
            String id = slot < d.slots().size() ? d.slots().get(slot) : "";
            if (slot >= d.slots().size() && !d.fixedSize()) { // 2.0.0: past the end of the list with this layout ("+" adds pages)
                ctx.fill(px, py, px + pw, py + ph, 0x20303038);
                continue;
            }
            if (!overlay()) hot(ctx, px, py, pw, ph); // 2.3.0: pockets (click / drop target; locked ones show a tooltip)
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
                        FormattedCharSequence realLine = dev.tcgshop.client.RealPriceClient.sequence(face); // 2.1.1: real-world USD price (option)
                        if (realLine != null) tip.add(realLine);
                        if (wish) tip.add(Component.translatable(ClientCollection.count(cardKey) > 0 ? "tcgshop.personal.wish_owned" : "tcgshop.personal.wish_missing")
                                .withStyle(ChatFormatting.GRAY).getVisualOrderText());
                        else if (!readOnly) {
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
        renderPageFooter(ctx, d, page, x, y, mouseX, mouseY);
    }

    /** 2.0.0: page number + name (click: rename) and a "share page" button. */
    private void renderPageFooter(GuiGraphics ctx, PersonalBinderData d, int page, int x, int y, int mouseX, int mouseY) {
        int lay = layout();
        String name = meta().pageName(page * lay);
        String label = name.isEmpty() ? String.valueOf(page + 1) : (page + 1) + " · " + name;
        int fy = y + pageH - 10;
        int maxW = pageW - 28;
        String shown = Ui.ellipsis(label, maxW);
        int lw = font.width(shown);
        int lx = x + pageW / 2 - lw / 2;
        boolean canEdit = !readOnly && !overlay() && page * lay < d.slots().size();
        boolean hoverName = canEdit && Ui.in(mouseX, mouseY, lx - 2, fy - 1, lw + 4, 10);
        boolean night = dev.tcgshop.client.ui.NightMode.active(); // 2.2.1: footer ink readable on the night paper
        ctx.drawString(font, shown, lx, fy, hoverName ? (night ? 0xFF8CB8FF : 0xFF3A7BD5) : name.isEmpty() ? (night ? 0xFF9A9CB0 : 0xFF8A8577) : (night ? 0xFFDCD5C6 : 0xFF5A4E3A), false);
        if (!canEdit) return;
        areas.add(new Area(lx - 2, fy - 1, lw + 4, 10, () -> openRename(page)));
        hot(ctx, lx - 2, fy - 1, lw + 4, 10); // 2.3.0
        if (hoverName) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.rename_tip"));
        int sx = x + pageW - 12;
        boolean hoverShare = Ui.in(mouseX, mouseY, sx - 1, fy - 1, 10, 10);
        ctx.drawString(font, "⇪", sx, fy, hoverShare ? (night ? 0xFF8CB8FF : 0xFF3A7BD5) : (night ? 0xFF9A9CB0 : 0xFF8A8577), false);
        areas.add(new Area(sx - 1, fy - 1, 10, 10, () -> sharePage(page)));
        hot(ctx, sx - 1, fy - 1, 10, 10); // 2.3.0
        if (hoverShare) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.share_page"));
    }

    private void sharePage(int page) {
        PersonalBinderData d = data();
        PersonalBinderMeta m = meta();
        try {
            dev.tcgshop.social.friends.client.SocialClientApi.sharePage(d, m, page);
        } catch (RuntimeException | LinkageError e) { // 2.0.0: social features missing / failed: the binder keeps working
            dev.tcgshop.TcgShop.LOGGER.warn("Share page failed: {}", e.toString());
        }
    }

    private void openRename(int page) {
        renamePage = page;
        nameBox.setValue(meta().pageName(page * layout()));
        nameBox.setFocused(true);
        setFocused(nameBox);
    }

    private void commitRename() {
        if (renamePage < 0) return;
        String n = PersonalBinderMeta.cleanName(nameBox.getValue());
        ClientCollection.action(BinderActionPayload.PERSONAL_PAGE_NAME, n, renamePage * layout());
        renamePage = -1;
        nameBox.setFocused(false);
        play(1.2f);
    }

    // ------------------------------------------------------------------ 2.0.0: top tools, overview, auto-fill, rename

    /** Layout cycle, page overview and auto-fill buttons (top left). */
    private void renderTopTools(GuiGraphics ctx, int mouseX, int mouseY) {
        int x = 8, y = 6, h = 18;
        Component lay = Component.translatable("tcgshop.binderui.layout", layout());
        int w = font.width(lay) + 12;
        Ui.button(ctx, x, y, w, h, lay, mouseX, mouseY, true, 0xFF444A60);
        areas.add(new Area(x, y, w, h, this::cycleLayout));
        if (Ui.in(mouseX, mouseY, x, y, w, h)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.layout_tip"));
        x += w + 4;
        Component pages = Component.translatable("tcgshop.binderui.overview");
        w = font.width(pages) + 12;
        Ui.button(ctx, x, y, w, h, pages, mouseX, mouseY, true, 0xFF2F6FB0);
        areas.add(new Area(x, y, w, h, () -> { overviewOpen = !overviewOpen; overview.reset(); }));
        x += w + 4;
        // 2.1.1: the 140 px title plate was centred on the book whatever was around it: at GUI widths 320-480 it ran
        // under the "Customize" button (width - 104). Now the tools come first (Auto-fill only if it ends before
        // "Customize", which used to be hidden behind the plate instead), then the plate is kept between them and that
        // button: centred on the book when possible, narrowed to its text, shrunk, or hidden under 40 px.
        int hi = width - 104 - 4;
        Component fill = Component.translatable("tcgshop.binderui.autofill");
        w = font.width(fill) + 12;
        if (x + w <= hi) {
            Ui.button(ctx, x, y, w, h, fill, mouseX, mouseY, true, 0xFF3C8A4A);
            areas.add(new Area(x, y, w, h, () -> { fillOpen = true; fillScroll = 0; fillSearch.setFocused(true); setFocused(fillSearch); }));
            if (Ui.in(mouseX, mouseY, x, y, w, h)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.autofill_tip"));
            x += w + 4;
        }
        Component title = Component.translatable("item.tcgshop.personal_binder").withStyle(ChatFormatting.BOLD);
        int tw = Math.min(140, font.width(title) + 16);
        int tx = dev.tcgshop.client.layout.UiLayout.centerClamp(bookX + bookW / 2, tw, x, hi);
        if (tx == Integer.MIN_VALUE) { tw = hi - x; tx = x; }
        if (tw >= 40) {
            Ui.roundGradient(ctx, tx, 6, tw, 18, 0xCC1A1D2B, 0xCC12141F);
            Ui.text(ctx, title, tx, 6, tw, 18, Ui.GOLD, true);
        }
    }

    private void cycleLayout() {
        int cur = layout();
        int next = cur == 4 ? 9 : cur == 9 ? 12 : 4;
        int firstSlot = spread * perSpread();
        ClientCollection.action(BinderActionPayload.PERSONAL_LAYOUT, "", next);
        spread = firstSlot / (next * 2); // stay near the cards you were looking at
        selected.clear();
        play(1.3f);
    }

    /** Page overview overlay (PageOverview: thumbnails, click = jump). */
    private final PageOverview overview = new PageOverview();

    private void renderOverview(GuiGraphics ctx, PersonalBinderData d, int mouseX, int mouseY) {
        if (!Hotspots.collecting()) { // 2.3.0: no controller: no per-frame counter / hotspot lambda
            overview.render(ctx, font, d, meta(), spread, width, height, mouseX, mouseY,
                    (x, y, w, h, action) -> areas.add(new Area(x, y, w, h, action)), () -> overviewOpen = false, this::jumpToPage);
            return;
        }
        int[] n = {0};
        overview.render(ctx, font, d, meta(), spread, width, height, mouseX, mouseY, (x, y, w, h, action) -> {
            areas.add(new Area(x, y, w, h, action));
            if (n[0]++ >= 2) hot(ctx, x, y, w, h); // 2.3.0: the thumbnails (the first two areas are the backdrop and the panel)
        }, () -> overviewOpen = false, this::jumpToPage);
    }

    private void jumpToPage(int page) {
        overviewOpen = false;
        int target = page / 2;
        if (target != spread) turn(target - spread);
    }

    /** Auto-fill set picker: rebuilt only when the query, the catalog or the collection changed. */
    private record FillRow(Catalog.CardSet set, int own, int total) {}
    private List<FillRow> fillRows = List.of();
    private String fillKey;

    private List<FillRow> fillRows() {
        String q = fillSearch.getValue().trim().toLowerCase(Locale.ROOT);
        String key = q + "|" + Catalog.version() + "|" + ClientCollection.revision + "|" + dev.tcgshop.client.render.RenderCaches.gen();
        if (key.equals(fillKey)) return fillRows;
        fillKey = key;
        List<FillRow> out = new ArrayList<>();
        for (Catalog.CardSet s : Catalog.sets()) {
            if (!q.isEmpty() && !s.name().getString().toLowerCase(Locale.ROOT).contains(q) && !s.code().toLowerCase(Locale.ROOT).contains(q)) continue;
            int own = 0;
            for (Catalog.Card c : s.cards()) if (ClientCollection.count(c.key()) > 0) own++;
            out.add(new FillRow(s, own, s.cards().size()));
        }
        // sets you own cards from first, then the rest (stable: catalog order inside each group)
        out.sort((a, b) -> Boolean.compare(b.own() > 0, a.own() > 0));
        fillRows = out;
        return out;
    }

    private void renderFill(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        int w = Math.min(300, width - 40), h = Math.min(260, height - 40);
        int x = (width - w) / 2, y = Math.max(20, height / 2 - h / 2);
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 300);
        ctx.fill(0, 0, width, height, 0x88000000);
        areas.add(new Area(0, 0, width, height, () -> fillOpen = false));
        Ui.leather(ctx, x, y, w, h, 0xFF2B2F42, 0xFF181B27);
        areas.add(new Area(x, y, w, h, () -> {}));
        Ui.text(ctx, Component.translatable("tcgshop.binderui.autofill_title").withStyle(ChatFormatting.BOLD), x, y + 5, w, 12, Ui.GOLD, true);
        fillSearch.render(ctx, mouseX, mouseY, delta);
        hot(ctx, fillSearch.getX(), fillSearch.getY(), fillSearch.getWidth(), fillSearch.getHeight()); // 2.3.0
        int top = y + 40, rowH = 16, viewH = h - 48 - 14;
        List<FillRow> rows = fillRows();
        fillScroll = Mth.clamp(fillScroll, 0, Math.max(0, rows.size() * rowH - viewH));
        ctx.enableScissor(x + 2, top, x + w - 2, top + viewH);
        int first = Math.max(0, (int) (fillScroll / rowH));
        for (int i = first; i < rows.size(); i++) {
            int ry = top + i * rowH - (int) fillScroll;
            if (ry > top + viewH) break;
            FillRow r = rows.get(i);
            boolean hover = Ui.in(mouseX, mouseY, x + 6, ry, w - 12, rowH - 2) && mouseY >= top && mouseY < top + viewH;
            Ui.round(ctx, x + 6, ry, w - 12, rowH - 2, hover ? 0xFF30354B : 0xFF1F2333);
            String cnt = r.own() + "/" + r.total();
            ctx.drawString(font, Ui.ellipsis(r.set().name().getString(), w - 30 - font.width(cnt)), x + 10, ry + 3, r.own() > 0 ? Ui.TEXT : Ui.MUTED, false);
            ctx.drawString(font, cnt, x + w - 10 - font.width(cnt), ry + 3, r.own() == r.total() ? 0xFF43C463 : Ui.MUTED, false);
            String id = r.set().id();
            int ay = Math.max(ry, top), ah = Math.min(ry + rowH - 2, top + viewH) - ay;
            if (ah > 0) {
                areas.add(new Area(x + 6, ay, w - 12, ah, () -> autofill(id)));
                hot(ctx, x + 6, ay, w - 12, ah); // 2.3.0
            }
        }
        ctx.disableScissor();
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.binderui.autofill_hint"), x + w / 2f, y + h - 12, 0.75f, Ui.MUTED);
        ctx.pose().popPose();
    }

    private void autofill(String setId) {
        fillOpen = false;
        fillSearch.setFocused(false);
        ClientCollection.action(BinderActionPayload.PERSONAL_AUTOFILL, setId, 0);
        play(1.4f);
    }

    private void renderRename(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        int w = 200, h = 62;
        int x = width / 2 - w / 2, y = height / 2 - 30;
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 300);
        ctx.fill(0, 0, width, height, 0x88000000);
        areas.add(new Area(0, 0, width, height, () -> { renamePage = -1; nameBox.setFocused(false); }));
        Ui.leather(ctx, x, y, w, h, 0xFF2B2F42, 0xFF181B27);
        areas.add(new Area(x, y, w, h, () -> {}));
        Ui.text(ctx, Component.translatable("tcgshop.binderui.rename_title", renamePage + 1).withStyle(ChatFormatting.BOLD), x, y + 4, w, 12, Ui.GOLD, true);
        nameBox.setX(x + 10);
        nameBox.setY(y + 22);
        nameBox.setWidth(w - 20);
        nameBox.render(ctx, mouseX, mouseY, delta);
        hot(ctx, nameBox.getX(), nameBox.getY(), nameBox.getWidth(), nameBox.getHeight()); // 2.3.0
        Ui.button(ctx, x + w - 58, y + h - 20, 50, 15, Component.translatable("gui.done"), mouseX, mouseY, true, 0xFF3C8A4A);
        areas.add(new Area(x + w - 58, y + h - 20, 50, 15, this::commitRename));
        Ui.button(ctx, x + 8, y + h - 20, 50, 15, Component.translatable("gui.cancel"), mouseX, mouseY, true, 0xFF444A60);
        areas.add(new Area(x + 8, y + h - 20, 50, 15, () -> { renamePage = -1; nameBox.setFocused(false); }));
        ctx.pose().popPose();
    }

    /** 2.0.0: a friend's shared page: cover, one page, owner and page name. */
    private void renderReadOnly(GuiGraphics ctx, PersonalBinderData d, int mouseX, int mouseY, double t) {
        ctx.fill(bookX + 6, bookY + 8, bookX + bookW + 6, bookY + bookH + 8, 0x77000000);
        StylePainter.cover(ctx, d.palette(), d.pattern(), bookX, bookY, bookW, bookH, t);
        dev.tcgshop.client.ui.NightMode.veil(ctx, bookX, bookY, bookW, bookH); // 2.2.1: night mode dims the cover (pages drawn over it)
        Ui.outline(ctx, bookX, bookY, bookW, bookH, 0xFF000000);
        renderPage(ctx, d, 0, 0, mouseX, mouseY, t);
        Component title = Component.translatable("tcgshop.binderui.friend_page", roOwner);
        int tw = Math.min(width - 20, font.width(title) + 20);
        Ui.roundGradient(ctx, width / 2 - tw / 2, 6, tw, 18, 0xCC1A1D2B, 0xCC12141F);
        Ui.text(ctx, title.copy().withStyle(ChatFormatting.BOLD), width / 2 - tw / 2, 6, tw, 18, Ui.GOLD, true);
        Component help = Component.translatable("tcgshop.binderui.readonly_help");
        int hw = Math.min(width - 20, font.width(help) + 16);
        Ui.roundGradient(ctx, (width - hw) / 2, height - 20, hw, 15, 0xCC12141F, 0xCC0A0B12);
        Ui.text(ctx, help, (width - hw) / 2, height - 20, hw, 15, 0xFFDDDDDD, false);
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
        int per = perSpread(), start = spread * per, lim = d.limit();
        int target = -1;
        for (int i = start; i < Math.min(lim, start + per); i++) if (d.slots().get(i).isEmpty()) { target = i; break; }
        if (target < 0) for (int i = 0; i < lim; i++) if (d.slots().get(i).isEmpty()) { target = i; break; }
        if (target < 0) {
            if (minecraft != null && minecraft.player != null)
                minecraft.player.displayClientMessage(d.fixedSize() ? Component.translatable("tcgshop.personal.full_fixed", d.limit()) : Component.translatable("tcgshop.personal.full"), true);
            return;
        }
        place(card, target);
        int targetSpread = target / per;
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
            int per = perSpread();
            for (int i = spread * per; i < spread * per + per; i++) if (isCardPocket(d, i)) selected.add(i);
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
            if (!overlay()) { // 2.3.0: the visible part of the card
                int hy = Math.max(y, top);
                hot(ctx, x, hy, cw, Math.min(y + ch, top + h) - hy);
            }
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
        // 2.1.1: the swatches shrink (down to half size) so every row fits above "Done": the 16 palettes need 4 rows of
        // 52 px = 208 px at full size, but the panel has at most 240 - 44 - 26 = 170 px (less on short screens), so the
        // last rows ran under the Done button and out of the panel
        float ss = dev.tcgshop.client.layout.UiLayout.swatchScale(styles.size(), w - 16, h - 44 - 26, 56, 36, 6, 16, 0.5f);
        int sw = Math.round(56 * ss), sh = Math.round(36 * ss), cols = Math.max(1, (w - 16 + 6) / (sw + 6));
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
            hot(ctx, sx, sy, sw, sh); // 2.3.0: locked swatches too (their tooltip names the advancement)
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
        if (readOnly) { // 2.0.0: any click on a card zooms it; nothing else happens
            if (!tryZoom(mouseX, mouseY) && button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) onClose();
            return true;
        }
        if (renamePage >= 0 && nameBox.mouseClicked(mouseX, mouseY, button)) { setFocused(nameBox); return true; }
        if (fillOpen && fillSearch.mouseClicked(mouseX, mouseY, button)) { setFocused(fillSearch); return true; }
        if (overlay() && !customizing) { // 2.0.0: overview / auto-fill / rename: only their own areas react
            for (int i = areas.size() - 1; i >= 0; i--) {
                Area a = areas.get(i);
                if (Ui.in(mouseX, mouseY, a.x, a.y, a.w, a.h)) { a.action.run(); return true; }
            }
            return true;
        }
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
        if (zoom.isOpen() || readOnly) return true;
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
        } else key = readOnly ? null : drawerCardAt(mx, my);
        if (key == null) return false;
        if (key.startsWith(BinderServer.WISH)) key = key.substring(BinderServer.WISH.length());
        Catalog.Card c = Catalog.card(key);
        if (c == null) return false;
        dragCard = null;
        dragFromSlot = -1;
        dragging = false;
        // 2.0.0: zoom context (personal / friend_page) with the pocket's exact copy for variants and slabs
        net.minecraft.nbt.CompoundTag extra = new net.minecraft.nbt.CompoundTag();
        ItemStack sp = slot >= 0 && placed ? d.special(slot) : null;
        if (sp != null && minecraft != null && minecraft.level != null) {
            try { extra.put("st", sp.save(minecraft.level.registryAccess())); } catch (RuntimeException ignored) {}
        }
        if (readOnly) {
            extra.putString("owner", roOwner);
            zoom.open(c, ClientCollection.count(key) > 0, new CardZoom.Context("friend_page", null, roOwner, -1, extra));
        } else zoom.open(c, placed || ClientCollection.count(key) > 0, new CardZoom.Context("personal", null, "", -1, extra));
        return true;
    }

    private int pocketAt(double mx, double my) {
        int lay = layout();
        for (int side = 0; side < (readOnly ? 1 : 2); side++)
            for (int i = 0; i < lay; i++)
                if (Ui.in(mx, my, pocketX(side, i), pocketY(i), pocketW(), pocketH())) return readOnly ? i : (spread * 2 + side) * lay + i;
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
        if (zoom.isOpen() || readOnly) return true;
        if (overviewOpen) { overview.scroll(v); return true; }
        if (fillOpen) { fillScroll -= v * 32; return true; }
        if (renamePage >= 0) return true;
        if (Ui.in(mouseX, mouseY, drawerX, drawerY, drawerW, drawerH)) drawerScroll -= v * 30;
        else if (v != 0 && !customizing) {
            int spreads = spreads(data());
            int ns = Mth.clamp(spread - (int) Math.signum(v), 0, spreads - 1);
            if (ns != spread) turn(ns - spread);
        }
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (zoom.isOpen() || readOnly) return true;
        if (renamePage >= 0) return nameBox.charTyped(chr, modifiers) || true;
        if (fillOpen) return fillSearch.charTyped(chr, modifiers) || true;
        return search.isFocused() && search.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (zoom.isOpen()) return zoom.keyPressed(keyCode, scanCode);
        if (readOnly) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) onClose();
            return true;
        }
        if (renamePage >= 0) { // 2.0.0: page rename box
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { renamePage = -1; nameBox.setFocused(false); return true; }
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) { commitRename(); return true; }
            return nameBox.keyPressed(keyCode, scanCode, modifiers) || true;
        }
        if (fillOpen) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) { fillOpen = false; fillSearch.setFocused(false); return true; }
            return fillSearch.keyPressed(keyCode, scanCode, modifiers) || true;
        }
        if (overviewOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) { overviewOpen = false; return true; }
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) { // 2.3.0: controller LB / RB
            int dir = keyCode == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1;
            if (customizing) {
                List<String> tabs = List.of("palette", "pattern", "background");
                customizeTab = tabs.get(Math.floorMod(tabs.indexOf(customizeTab) + dir, tabs.size()));
            } else if (!overviewOpen) {
                int ns = Mth.clamp(spread + dir, 0, spreads(data()) - 1);
                if (ns != spread) turn(ns - spread);
            }
            return true;
        }
        if (search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) return search.keyPressed(keyCode, scanCode, modifiers) || true;
        if (customizing && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            customizing = false;
            return true;
        }
        if (!overlay() && keyCode == GLFW.GLFW_KEY_A && hasControlDown()) { // Ctrl+A: select the open spread
            PersonalBinderData d = data();
            int per = perSpread();
            for (int i = spread * per; i < spread * per + per; i++) if (isCardPocket(d, i)) selected.add(i);
            return true;
        }
        if (!selected.isEmpty() && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            selected.clear();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
