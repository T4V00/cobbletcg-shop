package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.network.TradePayloads;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.trade.TradeManager;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;

/**
 * Trade table: your card on the left, theirs on the right, your tradeable cards below.
 * 1.2 overhaul: both cards' values with a "good for you / fair / good for them" meter (the rule is still the same rarity
 * family), a filter bar on your cards (search, set, rarity, type, price range, owned / missing, duplicates, graded and
 * grade range, print variant, sort; remembered, CardFilterBar), owned badges, right-click zoom, Undo (offers the card
 * you had on the table before; Ctrl+Z) and a confirmation summary before Confirm.
 */
public class TradeScreen extends Screen {
    private record Area(int x, int y, int w, int h, Runnable action) {}

    private final String partner;
    private final List<Area> areas = new ArrayList<>();
    private ItemStack mine = ItemStack.EMPTY, theirs = ItemStack.EMPTY;
    private boolean myOk, theirOk, finished, success;
    private String message = "";
    private double messageAt = -10, doneAt = -10, scroll;
    private ItemStack gave = ItemStack.EMPTY, got = ItemStack.EMPTY;
    private final CardFilterBar bar = new CardFilterBar("trade.p2p");
    private final CardZoom zoom = new CardZoom();
    private final TradeSummary summary = new TradeSummary();
    /** 1.2: slots offered before (Undo offers the previous one again). */
    private final java.util.ArrayDeque<Integer> history = new java.util.ArrayDeque<>();
    private int offeredSlot = -1;
    private ItemStack hoverCard = ItemStack.EMPTY;

    public TradeScreen(String partner) {
        super(Component.translatable("tcgshop.trade.title"));
        this.partner = partner;
        OwnedBadge.refresh(); // 1.2: owned / missing badge on the card they put on the table
        bar.context = () -> { // the filter panel's set / rarity lists (built at most once a second by the bar)
            List<ItemStack> c = new ArrayList<>();
            if (minecraft != null && minecraft.player != null) for (int s : tradeableSlots()) c.add(CardPickGrid.stackAt(minecraft.player, s));
            return c;
        };
    }

    @Override
    public boolean isPauseScreen() { return false; }

    public void onState(TradePayloads.State s) {
        if (!theirs.isEmpty() && !ItemStack.isSameItemSameComponents(theirs, s.theirs()) || theirs.isEmpty() && !s.theirs().isEmpty()) ding(1.2f);
        // 1.2: a summary of cards no longer on the table must not confirm the new ones (the server checks it too)
        if (summary.isOpen() && (!ItemStack.isSameItemSameComponents(mine, s.mine()) || !ItemStack.isSameItemSameComponents(theirs, s.theirs()))) summary.close();
        mine = s.mine();
        theirs = s.theirs();
        myOk = s.myOk();
        theirOk = s.theirOk();
        if (!s.message().isEmpty()) { message = s.message(); messageAt = now(); }
    }

    public void onDone(TradePayloads.Done d) {
        finished = true;
        summary.close();
        success = d.success();
        gave = d.gave();
        got = d.got();
        message = d.message();
        messageAt = doneAt = now();
        if (success) ding(1.6f);
    }

    private void ding(float pitch) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING.value(), pitch, 0.6f));
    }

    private static double now() { return System.nanoTime() / 1e9; }

    private Component messageText() {
        String[] parts = message.split("\\|", 2);
        return parts.length > 1 ? Component.translatable(parts[0], parts[1]) : Component.translatable(parts[0]);
    }

    @Override
    public void tick() {
        if (finished && now() - doneAt > (success ? 2.6 : 1.6)) super.onClose();
    }

    @Override
    public void onClose() {
        if (!finished) ClientPlatform.INSTANCE.send(TradePayloads.Answer.cancel());
        super.onClose();
    }

    @Override
    public void removed() {
        bar.save();
        super.removed();
    }

    /** 1.2: offers the card in that slot, remembering the previous one for Undo. */
    private void offer(int slot) {
        if (offeredSlot >= 0 && offeredSlot != slot) {
            history.push(offeredSlot);
            while (history.size() > 20) history.removeLast();
        }
        offeredSlot = slot;
        ClientPlatform.INSTANCE.send(new TradePayloads.Select(slot));
    }

    private void undo() {
        while (!history.isEmpty()) {
            int s = history.pop();
            if (minecraft != null && minecraft.player != null && TradeManager.tradeable(CardPickGrid.stackAt(minecraft.player, s))) {
                offeredSlot = s;
                ClientPlatform.INSTANCE.send(new TradePayloads.Select(s));
                return;
            }
        }
    }

    private void askConfirm() {
        ItemStack sawMine = mine.copy(), sawTheirs = theirs.copy(); // what the summary shows is what gets confirmed
        long a = PriceService.priceCd(mine), b = PriceService.priceCd(theirs);
        summary.open(Component.translatable("tcgshop.tsum.title"), List.of(new TradeSummary.Line(theirs.getHoverName(), b)),
                List.of(new TradeSummary.Line(mine.getHoverName(), a)), dev.tcgshop.trade.TradeMeter.verdict(a, b, 0),
                Component.translatable("tcgshop.trade.confirm_note", partner), () -> ClientPlatform.INSTANCE.send(new TradePayloads.Answer(true, sawMine, sawTheirs)));
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX0, int mouseY0, float delta) {
        areas.clear();
        hoverCard = ItemStack.EMPTY;
        boolean blocked = zoom.isOpen() || summary.isOpen();
        int mouseX = blocked ? -1000 : mouseX0, mouseY = blocked ? -1000 : mouseY0;
        double t = now();
        ctx.fillGradient(0, 0, width, height, 0xC0081020, 0xE0030610);
        int w = Math.min(width - 16, 420), h = Math.min(height - 16, 300), x = (width - w) / 2, y = (height - h) / 2;
        Ui.leather(ctx, x, y, w, h, 0xFF23406E, 0xFF101E36);
        Draw.scaledCentered(ctx, title.copy().withStyle(ChatFormatting.BOLD), width / 2f, y + 7, 1.3f, Ui.GOLD);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.trade.with", partner), width / 2, y + 21, 0xFFCCD6FF);

        int ch = Math.min(118, h / 2 - 28), cw = Math.round(ch * Draw.CARD_RATIO);
        int cy = y + 34;
        int lx = x + w / 4 - cw / 2, rx = x + 3 * w / 4 - cw / 2;
        if (finished && success) {
            // animation: the cards cross the table
            double p = Draw.easeOutCubic(Mth.clamp((t - doneAt) / 1.1, 0, 1));
            int ax = (int) Mth.lerp(p, lx, rx), bx = (int) Mth.lerp(p, rx, lx);
            int arc = (int) (Math.sin(p * Math.PI) * 20);
            slot(ctx, gave, ax, cy - arc, cw, ch, t, mouseX, false);
            slot(ctx, got, bx, cy + arc, cw, ch, t, mouseX, false);
            if (p >= 1) Draw.scaledCentered(ctx, messageText().copy().withStyle(ChatFormatting.GREEN, ChatFormatting.BOLD), width / 2f, cy + ch + 10, 1.3f, 0xFFFFFFFF);
            return;
        }
        ctx.drawCenteredString(font, Component.translatable("tcgshop.trade.you"), lx + cw / 2, cy - 10, 0xFFFFFFFF);
        ctx.drawCenteredString(font, Component.literal(partner), rx + cw / 2, cy - 10, 0xFFFFFFFF);
        slot(ctx, mine, lx, cy, cw, ch, t, mouseX, myOk);
        slot(ctx, theirs, rx, cy, cw, ch, t, mouseX, theirOk);
        OwnedBadge.draw(ctx, theirs, rx, cy, cw); // 1.2: do you already own their card?
        long myV = mine.isEmpty() ? 0 : PriceService.priceCd(mine), theirV = theirs.isEmpty() ? 0 : PriceService.priceCd(theirs);
        if (!mine.isEmpty()) Ui.text(ctx, Component.literal(PriceService.format(myV)), lx - 20, cy + ch + 12, cw + 40, 10, Ui.GOLD, true);
        if (!theirs.isEmpty()) Ui.text(ctx, Component.literal(PriceService.format(theirV)), rx - 20, cy + ch + 12, cw + 40, 10, Ui.GOLD, true);
        if (Ui.in(mouseX, mouseY, lx, cy, cw, ch) && !mine.isEmpty()) hoverCard = mine;
        if (Ui.in(mouseX, mouseY, rx, cy, cw, ch) && !theirs.isEmpty()) hoverCard = theirs;
        if (!blocked) { // 2.3.0: controller cursor reaches the cards on the table (right-click / X = zoom)
            if (!mine.isEmpty()) dev.tcgshop.client.gamepad.Hotspots.add(ctx, lx, cy, cw, ch);
            if (!theirs.isEmpty()) dev.tcgshop.client.gamepad.Hotspots.add(ctx, rx, cy, cw, ch);
        }
        // center indicator
        boolean both = !mine.isEmpty() && !theirs.isEmpty();
        boolean same = both && Rarity.of(mine).family == Rarity.of(theirs).family;
        int mx = width / 2;
        float pulse = (float) (0.6 + 0.4 * Math.sin(t * 4));
        Draw.scaledCentered(ctx, Component.literal("⇄").withStyle(ChatFormatting.BOLD), mx, cy + ch / 2f - 10, 2.4f,
                both ? (same ? Draw.withAlpha(0xFF6BE07B, pulse) : 0xFFFF6B6B) : 0xFF6A7390);
        if (both) Ui.text(ctx, Component.translatable(same ? "tcgshop.trade.match" : "tcgshop.trade.same_rarity"), mx - 50, cy + ch / 2 + 14, 100, 10,
                same ? 0xFF6BE07B : 0xFFFF6B6B, false);
        if (both) { // 1.2: value meter (informative: the rule is the rarity family)
            int mw = Math.min(110, rx - lx - cw - 16);
            dev.tcgshop.trade.TradeMeter.Verdict v = TradeSummary.meter(ctx, mx - mw / 2, cy + ch / 2 + 28, mw, myV, theirV, 0, false);
            Ui.text(ctx, Component.translatable("tcgshop.tmeter." + v.key), mx - 60, cy + ch / 2 + 38, 120, 10, TradeSummary.color(v), false);
        }

        // buttons
        int by = cy + ch + 24;
        boolean canConfirm = same && !myOk && !finished;
        Ui.button(ctx, mx - 136, by, 90, 18, Component.translatable(myOk ? "tcgshop.trade.waiting" : "tcgshop.trade.confirm"), mouseX, mouseY, canConfirm, 0xFF3C8A4A);
        if (canConfirm) areas.add(new Area(mx - 136, by, 90, 18, this::askConfirm));
        boolean canUndo = !history.isEmpty() && !finished;
        Ui.button(ctx, mx - 42, by, 84, 18, Component.translatable("tcgshop.trader.undo"), mouseX, mouseY, canUndo, 0xFF39415E);
        if (canUndo) areas.add(new Area(mx - 42, by, 84, 18, this::undo));
        Ui.button(ctx, mx + 46, by, 90, 18, Component.translatable("tcgshop.trade.cancel"), mouseX, mouseY, !finished, 0xFF7A2020);
        if (!finished) areas.add(new Area(mx + 46, by, 90, 18, this::onClose));

        // your tradeable cards
        int gy = by + 24, gh = y + h - 8 - gy;
        ctx.fill(x + 8, gy, x + w - 8, gy + gh, 0x55000000);
        Component pickL = Component.translatable("tcgshop.trade.pick");
        ctx.drawString(font, pickL, x + 12, gy + 3, 0xFFCCCCCC, false);
        List<Integer> all = tradeableSlots();
        int barX = x + 16 + font.width(pickL);
        bar.render(ctx, barX, gy + 1, x + w - 12 - barX, mouseX, mouseY, delta);
        List<Integer> slots = minecraft == null || minecraft.player == null ? all
                : bar.apply(all, s -> CardPickGrid.stackAt(minecraft.player, s), this::price);
        int th = Math.min(60, gh - 18), tw = Math.round(th * Draw.CARD_RATIO), gap = 4;
        int cols = Math.max(1, (w - 24 + gap) / (tw + gap));
        int rows = (slots.size() + cols - 1) / cols;
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows * (th + gap) - (gh - 16)));
        ctx.enableScissor(x + 8, gy + 15, x + w - 8, gy + gh);
        // 1.2 (X1): only the rows inside the viewport are visited
        int rowStep = th + gap, firstRow = Math.max(0, (int) scroll / rowStep - 1), lastRow = Math.min(rows - 1, ((int) scroll + gh) / rowStep + 1);
        for (int k = firstRow * cols, kEnd = Math.min(slots.size(), (lastRow + 1) * cols); k < kEnd; k++) {
            int s = slots.get(k);
            int tx = x + 12 + (k % cols) * (tw + gap), ty = gy + 16 + (k / cols) * (th + gap) - (int) scroll;
            if (ty + th < gy + 15 || ty > gy + gh) continue;
            ItemStack st = CardPickGrid.stackAt(minecraft.player, s);
            boolean hover = Ui.in(mouseX, mouseY, tx, ty, tw, th) && mouseY >= gy + 15 && mouseY <= gy + gh;
            boolean picked = ItemStack.isSameItemSameComponents(st, mine);
            Rarity r = Rarity.of(st);
            int lift = hover ? 2 : 0;
            Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, tx, ty - lift, tw, th, 1f);
            Ui.outline(ctx, tx - 1, ty - 1 - lift, tw + 2, th + 2, picked ? Ui.GOLD : hover ? 0xFFFFFFFF : r.color);
            if (st.getCount() > 1) ctx.drawString(font, "x" + st.getCount(), tx + tw - 13, ty + th - 9 - lift, 0xFFFFFFFF, true);
            OwnedBadge.draw(ctx, st, tx, ty - lift, tw); // 1.2: copies you own
            if (hover) {
                hoverCard = st;
                ctx.renderComponentTooltip(font, List.of(st.getHoverName(), r.displayName().copy().withColor(r.color),
                        Component.literal(PriceService.format(PriceService.priceCd(st))).withStyle(ChatFormatting.GOLD), OwnedBadge.line(st),
                        Component.translatable("tcgshop.zoom.hint").withStyle(ChatFormatting.DARK_GRAY)), mouseX, mouseY);
            }
            if (hover && !finished) areas.add(new Area(tx, ty, tw, th, () -> offer(s)));
            if (!blocked) { // 2.3.0: controller hotspot, clipped to the visible part of the list
                int hy0 = Math.max(ty, gy + 15), hy1 = Math.min(ty + th, gy + gh);
                if (hy1 > hy0) dev.tcgshop.client.gamepad.Hotspots.add(ctx, tx, hy0, tw, hy1 - hy0);
            }
        }
        ctx.disableScissor();
        if (slots.isEmpty()) Ui.text(ctx, Component.translatable(all.isEmpty() ? "tcgshop.trade.none" : "tcgshop.trader.filter.none"),
                x + 8, gy + gh / 2 - 4, w - 16, 10, Ui.MUTED, false);

        if (!message.isEmpty() && t - messageAt < 3) {
            Component m = messageText();
            int mw = font.width(m) + 12;
            Ui.round(ctx, width / 2 - mw / 2, y + h - 22, mw, 14, 0xE0101010);
            ctx.drawCenteredString(font, m, width / 2, y + h - 19, finished && !success ? 0xFFFF6B6B : 0xFFFFD34D);
        }
        bar.renderPanel(ctx, mouseX0, mouseY0, delta, width, height);
        if (summary.isOpen()) dev.tcgshop.client.gamepad.Hotspots.cover(); // 2.3.0: the summary covers the screen: no controller targets underneath
        summary.render(ctx, width, height, mouseX0, mouseY0);
        if (zoom.isOpen()) dev.tcgshop.client.gamepad.Hotspots.cover(); // 2.3.0: the zoomed card covers the screen: no controller targets underneath
        zoom.render(ctx, width, height, mouseX0, mouseY0);
    }

    /**
     * 1.4.0 (O, A1-12): price per stack instance for the filter bar (it priced every card again on each recompute).
     * PriceService.priceCd reads only the stack and the price tables, and every table / market day / economy change bumps
     * PriceService.revision, which clears this map: same values as pricing on the spot.
     */
    private final java.util.Map<ItemStack, Long> priceCache = new java.util.IdentityHashMap<>();
    private int priceCacheRev = Integer.MIN_VALUE;

    private long price(ItemStack st) {
        int rev = PriceService.revision();
        if (rev != priceCacheRev || priceCache.size() > 20_000) {
            priceCache.clear();
            priceCacheRev = rev;
        }
        Long v = priceCache.get(st);
        if (v == null) {
            v = PriceService.priceCd(st);
            priceCache.put(st, v);
        }
        return v;
    }

    /** 1.2 (X1): the tradeable slots, cached (see {@link #tradeableSlots}). */
    private List<Integer> tradeable = List.of();
    private long tradeableStamp;
    private boolean tradeableBuilt;

    /**
     * Your tradeable cards (inventory, then the Binder). Rebuilt only when an inventory slot changes (stack identity or
     * count) or the Binder is synced again, instead of testing every Binder card on every frame. 1.4.0 (O, A1-12): no
     * half-second rebuild any more: TradeManager.tradeable reads only the stack (card, grade, damage, rarity), and the
     * stamp covers every stack it is asked about. The same list instance is kept while nothing changed (the filter bar's
     * cache checks it by identity).
     */
    private List<Integer> tradeableSlots() {
        if (minecraft == null || minecraft.player == null) return List.of();
        var p = minecraft.player;
        long h = 1469598103934665603L ^ dev.tcgshop.client.binder.ClientBinderSlots.version();
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            h = (h * 1099511628211L) ^ (System.identityHashCode(st) * 31L + st.getCount());
        }
        if (tradeableBuilt && h == tradeableStamp) return tradeable;
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < 36; i++) if (TradeManager.tradeable(p.getInventory().getItem(i))) all.add(i);
        for (int bsl : dev.tcgshop.client.binder.ClientBinderSlots.slots())
            if (TradeManager.tradeable(CardPickGrid.stackAt(p, bsl))) all.add(bsl); // and the Binder ones
        if (!all.equals(tradeable)) tradeable = java.util.Collections.unmodifiableList(all);
        tradeableStamp = h;
        tradeableBuilt = true;
        return tradeable;
    }

    private void slot(GuiGraphics ctx, ItemStack st, int x, int y, int w, int h, double t, int mouseX, boolean ok) {
        if (st.isEmpty()) {
            Ui.round(ctx, x, y, w, h, 0x33000000);
            Ui.outline(ctx, x, y, w, h, 0xFF4A5068);
            Ui.text(ctx, Component.literal("?"), x, y, w, h, 0xFF6A7390, true);
            return;
        }
        Rarity r = Rarity.of(st);
        if (r.tier > 0) Draw.glow(ctx, x + w / 2f, y + h / 2f, w, h, r.color, 0.3f);
        Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, x, y, w, h, 1f);
        if (r.tier > 0) Draw.holo(ctx, x, y, w, h, r.tier, r.color, t, mouseX);
        Ui.text(ctx, r.displayName(), x - 20, y + h + 2, w + 40, 10, r.color, false);
        if (ok) {
            Ui.round(ctx, x + w - 16, y - 6, 20, 20, 0xFF3CB043);
            Ui.text(ctx, Component.literal("✔").withStyle(ChatFormatting.BOLD), x + w - 16, y - 6, 20, 20, 0xFFFFFFFF, true);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (zoom.isOpen()) { zoom.close(); return true; }
        if (summary.mouseClicked(mouseX, mouseY)) return true;
        if (bar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 1) { // 1.2: right-click = zoom
            if (!hoverCard.isEmpty()) zoom.open(hoverCard, PriceService.priceCd(hoverCard));
            return true;
        }
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (Ui.in(mouseX, mouseY, a.x, a.y, a.w, a.h)) { a.action.run(); return true; }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (zoom.isOpen() || summary.isOpen() || bar.isOpen()) return true;
        scroll -= v * 20;
        return true;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (zoom.isOpen() && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { zoom.close(); return true; }
        if (summary.isOpen() && keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) { summary.close(); return true; }
        if (bar.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_Z && hasControlDown()) { undo(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (bar.charTyped(c, modifiers)) return true;
        return super.charTyped(c, modifiers);
    }
}
