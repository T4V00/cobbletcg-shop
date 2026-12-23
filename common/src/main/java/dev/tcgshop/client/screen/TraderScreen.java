package dev.tcgshop.client.screen;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.entity.TraderEntity;
import dev.tcgshop.network.MarketPayloads;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.CardSales;
import dev.tcgshop.trade.TradeMeter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * Wandering Collector's stall: his cards on the left, yours on the right. Pick one of his and one or several of yours
 * (1.0: up to TraderEntity.MAX_OFFER) and, if yours add up to at least 85% of his, he accepts the trade. At the top, the
 * card of yours he loves and what he pays you for it (more than market).
 * 1.1: the limits come from your phone tier (TraderOpen.giveMax / takeMax: several of his cards in one deal too); when
 * the offer is a little short, charisma talk buttons show their real chance.
 * 1.2 overhaul: a line with his wants and haves at a glance, filter bars on both sides (search, set, rarity, type, price
 * range, owned / missing, duplicates, graded and grade range, print variant, sort; remembered per side, CardFilterBar),
 * owned / missing badges, both totals and a "good for you / fair / good for them" meter, Undo (button or Ctrl+Z), Clear,
 * Auto-fill (the cheapest offer he accepts, duplicates first), right-click zoom on any card, and a confirmation summary
 * before the offer (or a talk attempt) is sent. The server still validates everything (TraderEntity).
 */
public class TraderScreen extends Screen implements dev.tcgshop.client.NpcScreen {
    private record Area(int x, int y, int w, int h, Runnable action) {}

    /** Undo snapshot: his picks and your selection. */
    private record Snap(List<Integer> his, List<Integer> mine) {}

    private MarketPayloads.TraderOpen data;
    private final CardPickGrid mine = new CardPickGrid();
    private final CardFilterBar mineBar = new CardFilterBar("trader.mine"), hisBar = new CardFilterBar("trader.his");
    private final List<Area> areas = new ArrayList<>();
    /** 1.1: his cards picked for this deal (up to data.takeMax()). */
    private final LinkedHashSet<Integer> picks = new LinkedHashSet<>();
    private final Deque<Snap> undo = new ArrayDeque<>();
    private final CardZoom zoom = new CardZoom();
    private final TradeSummary summary = new TradeSummary();
    private final double openedAt = System.nanoTime() / 1e9;
    private double swapAt = -10;
    /** When the Mega Stone sale button was armed (second click within 3 s confirms). */
    private double megaArmedAt = -10;
    /** 1.0 beta 3: when the Steal button was armed (second click within 3 s steals). */
    private double stealArmedAt = -10;
    /** 1.2: the card under the mouse this frame (right-click zooms it) and its price. */
    private ItemStack hoverCard = ItemStack.EMPTY;
    private long hoverPrice;
    private String flash = "";
    private double flashAt = -10;

    public TraderScreen(MarketPayloads.TraderOpen data) {
        super(Component.translatable("entity.tcgshop.trader"));
        this.data = data;
        OwnedBadge.refresh(); // 1.2: owned / missing badges
        mine.multi = true; // 1.0: several of your cards for one of his
        mine.includeBinder = true; // you can trade or sell cards from your Binder
        mine.price = CardSales::unitValue;
        mine.highlight = data.wishSlot();
        mine.accept = CardInfo::isCard;
        mine.filter = mineBar;
        mineBar.context = () -> mine.candidates(minecraft == null ? null : minecraft.player);
        mineBar.onChange = mine::restartAppear;
        hisBar.context = () -> this.data.stock();
    }

    public int entity() { return data.entity(); }

    /** 2.4.0: the NPC waits while this is open. */
    @Override
    public int npcId() { return data.entity(); }

    public void update(MarketPayloads.TraderOpen p) {
        data = p;
        mine.highlight = p.wishSlot();
        mine.sel.clear();
        undo.clear();
        summary.close();
        swapAt = System.nanoTime() / 1e9;
        picks.removeIf(i -> i >= p.stock().size());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        mineBar.save();
        hisBar.save();
        super.removed();
    }

    private void snapshot() {
        undo.push(new Snap(List.copyOf(picks), List.copyOf(mine.sel)));
        while (undo.size() > 40) undo.removeLast();
    }

    private void undo() {
        Snap s = undo.poll();
        if (s == null) return;
        picks.clear();
        picks.addAll(s.his());
        mine.sel.clear();
        mine.sel.addAll(s.mine());
        click();
    }

    private void flash(String key, Object... args) {
        flash = Component.translatable(key, args).getString();
        flashAt = System.nanoTime() / 1e9;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        areas.clear();
        hoverCard = ItemStack.EMPTY;
        boolean modal = zoom.isOpen() || summary.isOpen() || mineBar.isOpen() || hisBar.isOpen();
        int mx = zoom.isOpen() || summary.isOpen() ? -1000 : mouseX, my = zoom.isOpen() || summary.isOpen() ? -1000 : mouseY;
        double t = System.nanoTime() / 1e9;
        float in = (float) Draw.easeOutCubic(Mth.clamp((t - openedAt) / 0.3, 0, 1));
        ctx.fillGradient(0, 0, width, height, withAlpha(0xFF0B1A16, 0.8f * in), withAlpha(0xFF020605, 0.9f * in));
        int w = Math.min(width - 16, 560), h = Math.min(height - 16, 330), x = (width - w) / 2, y = (height - h) / 2 + Math.round((1 - in) * 16);
        Ui.leather(ctx, x, y, w, h, 0xFF2E6B5A, 0xFF143A30);
        Entity e = minecraft != null && minecraft.level != null ? minecraft.level.getEntity(data.entity()) : null;
        String who = e != null ? e.getName().getString() : title.getString();
        ctx.drawString(font, Component.literal(who).withStyle(ChatFormatting.BOLD), x + 10, y + 8, Ui.GOLD);
        stealButton(ctx, x + 16 + font.width(Component.literal(who).withStyle(ChatFormatting.BOLD)), y + 6, mx, my, t); // 1.0 beta 3
        ctx.drawString(font, Component.translatable("tcgshop.trader.subtitle"), x + 10, y + 19, 0xFFCDEBDD, false);
        String tl = Component.translatable("tcgshop.trader.trades_left", data.tradesLeft()).getString();
        ctx.drawString(font, tl, x + w - 10 - font.width(tl), y + 8, data.tradesLeft() > 0 ? 0xFF8BE08B : 0xFFFF8A8A);
        // 1.1: what your phone tier allows in one deal
        String lim = Component.translatable("tcgshop.trader.limits", data.giveMax(), data.takeMax()).getString();
        if (data.wishSlot() < 0) ctx.drawString(font, lim, x + w - 10 - font.width(lim), y + 19, 0xFFB8D8CC, false);
        glance(ctx, x + 10, y + 31, w - 20);

        // ---- his cards
        int lw = w * 44 / 100, lx = x + 8, ly = y + 44, lh = h - 44 - 56;
        Ui.round(ctx, lx, ly, lw, lh, 0xAA0B1512);
        ctx.drawString(font, Component.translatable("tcgshop.trader.his").withStyle(ChatFormatting.BOLD), lx + 6, ly + 5, 0xFFFFFFFF, false);
        megaStoneButton(ctx, lx, ly, lw, mx, my, t); // 1.0: he also buys Mega Stones
        int hy = ly + 17 + hisBar.render(ctx, lx + 4, ly + 17, lw - 8, mx, my, delta);
        List<Integer> shown = new ArrayList<>();
        for (int k = 0; k < data.stock().size(); k++) if (hisBar.test(data.stock().get(k), data.prices().get(k))) shown.add(k);
        shown = sortHis(shown);
        int n = shown.size(), cols = n <= 4 ? Math.max(1, Math.min(2, n)) : 3, rowsN = Math.max(1, (n + cols - 1) / cols);
        int avail = ly + lh - hy - 4;
        int ch = Math.min(avail / rowsN - 13, Math.round(((lw - 16) / cols - 8) / Draw.CARD_RATIO)), cw = Math.round(ch * Draw.CARD_RATIO);
        int gx0 = lx + (lw - (cols * (cw + 8) - 8)) / 2;
        ItemStack hovered = ItemStack.EMPTY;
        long hoveredPrice = 0;
        if (n == 0) Ui.text(ctx, Component.translatable("tcgshop.trader.filter.none"), lx, hy + avail / 2 - 5, lw, 10, Ui.MUTED, false);
        for (int idx = 0; idx < n; idx++) {
            int k = shown.get(idx);
            ItemStack st = data.stock().get(k);
            int cx = gx0 + (idx % cols) * (cw + 8), cy = hy + 2 + (idx / cols) * (ch + 13);
            float ap = (float) Draw.easeOutBack(Mth.clamp((t - openedAt - idx * 0.05) / 0.3, 0, 1));
            boolean hover = Ui.in(mx, my, cx, cy, cw, ch), on = picks.contains(k);
            Rarity r = Rarity.of(st);
            int lift = (hover || on ? 3 : 0) + Math.round((1 - ap) * 12);
            if (on) Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f - lift, cw, ch, Ui.GOLD, 0.45f);
            else if (r.tier >= 2) Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw, ch, r.color, 0.18f);
            ctx.fill(cx + 2, cy + 3, cx + cw + 2, cy + ch + 3, 0x66000000);
            Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, cx, cy - lift, cw, ch, Math.min(1, ap));
            if (r.tier > 0 && (hover || on)) Draw.holo(ctx, cx, cy - lift, cw, ch, r.tier, r.color, t, mx);
            if (on) Ui.outline(ctx, cx - 1, cy - lift - 1, cw + 2, ch + 2, Ui.GOLD);
            else if (hover) Ui.outline(ctx, cx - 1, cy - lift - 1, cw + 2, ch + 2, 0xFFFFFFFF);
            if (ap >= 1) OwnedBadge.draw(ctx, st, cx, cy - lift, cw); // 1.2: do you already own it?
            if (on) { // 1.2: quick remove mark
                Ui.round(ctx, cx + cw - 11, cy - lift + 2, 9, 9, 0xFF2E9C5A);
                ctx.drawString(font, "✔", cx + cw - 10, cy - lift + 3, 0xFFFFFFFF, false);
            }
            String pr = PriceService.format(data.prices().get(k));
            Ui.text(ctx, Component.literal(pr), cx - 4, cy + ch + 2, cw + 8, 10, on ? Ui.GOLD : 0xFFE8D9A8, true);
            if (hover) { hovered = st; hoveredPrice = data.prices().get(k); }
            if (!zoom.isOpen() && !summary.isOpen()) dev.tcgshop.client.gamepad.Hotspots.add(ctx, cx, cy, cw, ch); // 2.3.0: controller cursor reaches his cards
            int fk = k;
            areas.add(new Area(cx, cy - lift, cw, ch, () -> { // 1.1: several of his cards, up to your tier's limit
                snapshot();
                if (!picks.remove(fk)) {
                    if (data.takeMax() <= 1) picks.clear();
                    if (picks.size() < Math.max(1, data.takeMax())) picks.add(fk);
                    else flash("tcgshop.trader.take_max", data.takeMax());
                }
                click();
            }));
        }

        int hiddenHis = 0; // 1.2: his cards you picked that his filter hides (still part of the deal, like yours)
        for (int k : picks) if (k >= 0 && k < data.stock().size() && !shown.contains(k)) hiddenHis++;
        if (hiddenHis > 0) {
            String hs = Component.translatable("tcgshop.trader.hidden_sel", hiddenHis).getString();
            int hw = Math.min(lw - 8, font.width(hs) + 8);
            Ui.round(ctx, lx + lw - 4 - hw, ly + lh - 14, hw, 11, 0xE0101010);
            ctx.drawString(font, Ui.ellipsis(hs, hw - 8), lx + lw - hw, ly + lh - 12, 0xFFFFD34D, false);
        }

        // ---- your cards
        int rx = lx + lw + 8, rw = x + w - 8 - rx;
        Ui.round(ctx, rx, ly, rw, lh, 0xAA0B1512);
        ctx.drawString(font, Component.translatable("tcgshop.trader.yours").withStyle(ChatFormatting.BOLD), rx + 6, ly + 5, 0xFFFFFFFF, false);
        int hiddenSel = minecraft != null ? mine.hiddenSelected(minecraft.player) : 0;
        if (hiddenSel > 0) {
            String hs = Component.translatable("tcgshop.trader.hidden_sel", hiddenSel).getString();
            ctx.drawString(font, hs, rx + rw - 6 - font.width(hs), ly + 5, 0xFFFFD34D, false);
        }
        int fy = ly + 17 + mineBar.render(ctx, rx + 4, ly + 17, rw - 8, mx, my, delta);
        if (mine.isEmpty()) {
            Ui.text(ctx, Component.translatable(mineBar.filter.activeCount() > 0 || !mineBar.filter.query.isBlank() ? "tcgshop.trader.filter.none" : "tcgshop.sell.no_cards"),
                    rx, ly + lh / 2 - 5, rw, 10, Ui.MUTED, false);
        } else {
            ItemStack hm = mine.render(ctx, rx + 4, fy + 1, rw - 8, ly + lh - 4 - fy - 1, mx, my, 34);
            if (!hm.isEmpty()) { hovered = hm; hoveredPrice = CardSales.unitValue(hm); }
        }

        // ---- bottom bar: totals, meter, tools and the Trade / talk buttons
        int by = y + h - 52;
        List<Integer> hisPicks = new ArrayList<>();
        for (int k : picks) if (k >= 0 && k < data.stock().size()) hisPicks.add(k);
        List<Integer> mySlots = new ArrayList<>();
        long mv = 0;
        if (minecraft != null && minecraft.player != null) for (int s : mine.sel) {
            ItemStack st = CardPickGrid.stackAt(minecraft.player, s);
            if (!CardInfo.isCard(st)) continue;
            mySlots.add(s);
            mv += CardSales.unitValue(st); // one card per slot
        }
        long hv = 0;
        for (int k : hisPicks) hv += data.prices().get(k);
        Ui.round(ctx, x + 8, by, w - 16, 46, 0xAA0B1512);
        boolean both = !hisPicks.isEmpty() && !mySlots.isEmpty();
        boolean tooMany = mySlots.size() > data.giveMax();
        boolean ok = both && !tooMany && mv >= hv * TraderEntity.MIN_RATIO && data.tradesLeft() > 0;
        double ratio = hv <= 0 ? 2 : mv / (double) hv;
        boolean talkable = both && !tooMany && !ok && data.tradesLeft() > 0 && data.talksLeft() > 0
                && TraderEntity.talkChance(TraderEntity.TALK_PROMISE, data.charisma(), ratio) > 0;
        int rightW = talkable ? (64 + 4) * TraderEntity.TALKS : 100;
        int leftW = w - 16 - rightW - 20;
        int half = leftW / 2;
        Component getL = Component.translatable("tcgshop.trader.you_get", hisPicks.size(), PriceService.format(hv));
        Component giveL = Component.translatable("tcgshop.trader.you_give", mySlots.size(), PriceService.format(mv));
        ctx.drawString(font, Ui.ellipsis(getL.getString(), half - 6), x + 14, by + 4, hisPicks.isEmpty() ? Ui.MUTED : 0xFF8BE08B, false);
        if (tooMany) ctx.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.trader.too_many", data.giveMax()).getString(), half - 6),
                x + 14 + half, by + 4, 0xFFFF8A8A, false);
        else ctx.drawString(font, Ui.ellipsis(giveL.getString(), half - 6), x + 14 + half, by + 4, mySlots.isEmpty() ? Ui.MUTED : 0xFFFFB0A0, false);
        int meterW = leftW - 92;
        TradeMeter.Verdict verdict = TradeSummary.meter(ctx, x + 14, by + 17, meterW, mv, hv, TraderEntity.MIN_RATIO, false);
        if (both) ctx.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.tmeter." + verdict.key).getString(), 86), x + 20 + meterW, by + 16,
                TradeSummary.color(verdict), false);
        else ctx.drawString(font, Ui.ellipsis(Component.translatable(hisPicks.isEmpty() ? "tcgshop.trader.pick_his" : "tcgshop.trader.pick_yours").getString(), 86),
                x + 20 + meterW, by + 16, Ui.MUTED, false);
        // tools
        int tby = by + 29, tw = Math.min(60, (leftW - 8) / 3);
        Ui.button(ctx, x + 14, tby, tw, 13, Component.translatable("tcgshop.trader.undo"), mx, my, !undo.isEmpty(), 0xFF39415E);
        if (!undo.isEmpty()) areas.add(new Area(x + 14, tby, tw, 13, this::undo));
        boolean any = !picks.isEmpty() || !mine.sel.isEmpty();
        Ui.button(ctx, x + 18 + tw, tby, tw, 13, Component.translatable("tcgshop.trader.clear"), mx, my, any, 0xFF7A2A3A);
        if (any) areas.add(new Area(x + 18 + tw, tby, tw, 13, () -> { snapshot(); picks.clear(); mine.sel.clear(); click(); }));
        boolean canFill = !hisPicks.isEmpty();
        Ui.button(ctx, x + 22 + tw * 2, tby, tw, 13, Component.translatable("tcgshop.trader.autofill"), mx, my, canFill, 0xFF2E7A9C);
        if (canFill) {
            final long fhv = hv;
            areas.add(new Area(x + 22 + tw * 2, tby, tw, 13, () -> autoFill(fhv)));
            if (Ui.in(mx, my, x + 22 + tw * 2, tby, tw, 13))
                setTooltipForNextRenderPass(font.split(Component.translatable("tcgshop.trader.autofill_tip"), 200),
                        net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, true);
        }
        if (!flash.isEmpty() && t - flashAt < 3) {
            int fw2 = font.width(flash) + 10;
            Ui.round(ctx, x + w / 2 - fw2 / 2, by - 14, fw2, 12, 0xE0101010);
            ctx.drawString(font, flash, x + w / 2 - fw2 / 2 + 5, by - 12, 0xFFFFD34D, false);
        }
        List<Integer> fp = List.copyOf(hisPicks), fs = List.copyOf(mySlots);
        final long fmv = mv, fhv2 = hv;
        if (talkable) { // 1.1: a little short? charisma talk buttons (real chance shown) instead of the Trade button
            int tbw = 64, tx = x + w - 14 - (tbw + 4) * TraderEntity.TALKS + 4;
            String head = Component.translatable("tcgshop.trader.talk.head", data.talksLeft()).getString();
            ctx.drawString(font, head, x + w - 14 - font.width(head), by + 3, 0xFFE0B0FF, false);
            for (int k = 0; k < TraderEntity.TALKS; k++) {
                double tch = TraderEntity.talkChance(k, data.charisma(), ratio);
                int bxk = tx + k * (tbw + 4);
                Component lbl = Component.translatable("tcgshop.trader.talk." + TraderEntity.TALK_KEYS[k] + ".btn", Math.round(tch * 100) + "%");
                Ui.button(ctx, bxk, by + 15, tbw, 18, Component.literal(Ui.ellipsis(lbl.getString(), tbw - 6)), mx, my, tch > 0, 0xFF8A4FD0);
                if (Ui.in(mx, my, bxk, by + 15, tbw, 18)) {
                    List<net.minecraft.util.FormattedCharSequence> tip = new ArrayList<>();
                    tip.add(lbl.copy().withStyle(ChatFormatting.LIGHT_PURPLE).getVisualOrderText());
                    tip.addAll(font.split(Component.translatable("tcgshop.trader.talk." + TraderEntity.TALK_KEYS[k] + ".tip").withStyle(ChatFormatting.GRAY), 200));
                    setTooltipForNextRenderPass(tip, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, true);
                }
                int fk = k;
                if (tch > 0) areas.add(new Area(bxk, by + 15, tbw, 18, () -> confirm(fp, fs, fk, lbl, fmv, fhv2)));
            }
        } else {
            int bw = 92, bx = x + w - bw - 14;
            Ui.button(ctx, bx, by + 13, bw, 22, Component.translatable("tcgshop.trader.trade"), mx, my, ok, 0xFF2E9C5A);
            if (ok) areas.add(new Area(bx, by + 13, bw, 22, () -> confirm(fp, fs, -1, null, fmv, fhv2)));
        }

        // ---- the card he wants
        if (data.wishSlot() >= 0 && minecraft != null && minecraft.player != null) {
            ItemStack ws = CardPickGrid.stackAt(minecraft.player, data.wishSlot());
            if (CardInfo.isCard(ws)) {
                String msg = Component.translatable("tcgshop.trader.wish", ws.getHoverName().getString(), PriceService.format(data.wishPrice())).getString();
                int ww = Math.min(w - 140, font.width(msg) + 12), wx = x + w - 10 - ww - 80, wy = y + 18;
                float pulse = 0.5f + 0.5f * (float) Math.sin(t * 3);
                Ui.round(ctx, wx, wy - 1, ww, 12, withAlpha(0xFFE0457E, 0.35f + 0.2f * pulse));
                ctx.drawString(font, Ui.ellipsis(msg, ww - 10), wx + 5, wy + 1, 0xFFFFFFFF, false);
                boolean can = data.tradesLeft() > 0;
                Ui.button(ctx, x + w - 86, wy - 2, 76, 14, Component.translatable("tcgshop.trader.sell_wish"), mx, my, can, 0xFFE0457E);
                if (can) areas.add(new Area(x + w - 86, wy - 2, 76, 14, () ->
                        ClientPlatform.INSTANCE.send(new MarketPayloads.TraderAction(data.entity(), MarketPayloads.SELL_WISH, -1, data.wishSlot()))));
            }
        }
        double sw = t - swapAt;
        if (sw < 0.5) ctx.fill(x, y, x + w, y + h, withAlpha(0xFFFFFFFF, 0.25f * (float) (1 - sw / 0.5)));
        hoverCard = hovered;
        hoverPrice = hoveredPrice;
        if (!hovered.isEmpty() && !modal) ctx.renderComponentTooltip(font, List.of(hovered.getHoverName(), Rarity.of(hovered).displayName(),
                Component.literal(PriceService.format(hoveredPrice)).withStyle(ChatFormatting.GOLD), OwnedBadge.line(hovered),
                Component.translatable("tcgshop.zoom.hint").withStyle(ChatFormatting.DARK_GRAY)), mouseX, mouseY);
        hisBar.renderPanel(ctx, mouseX, mouseY, delta, width, height);
        mineBar.renderPanel(ctx, mouseX, mouseY, delta, width, height);
        if (summary.isOpen()) dev.tcgshop.client.gamepad.Hotspots.cover(); // 2.3.0: the summary covers the screen: no controller targets underneath
        summary.render(ctx, width, height, mouseX, mouseY);
        if (zoom.isOpen()) dev.tcgshop.client.gamepad.Hotspots.cover(); // 2.3.0: the zoomed card covers the screen: no controller targets underneath
        zoom.render(ctx, width, height, mouseX, mouseY);
    }

    /** 1.2: his stall's order follows the sort of his filter bar. */
    private List<Integer> sortHis(List<Integer> ks) {
        return hisBar.apply(ks, k -> data.stock().get(k), st -> {
            for (int k = 0; k < data.stock().size(); k++) if (data.stock().get(k) == st) return data.prices().get(k);
            return 0L;
        });
    }

    /** 1.2: "Wants: ... · His stall: n cards, m you are missing, best: rarity". */
    private void glance(GuiGraphics ctx, int x, int y, int w) {
        int n = 0, missing = 0;
        Rarity best = null;
        for (ItemStack st : data.stock()) {
            if (st.isEmpty()) continue;
            n++;
            if (OwnedBadge.owned(st) == 0) missing++;
            Rarity r = Rarity.of(st);
            if (best == null || r.rank > best.rank) best = r;
        }
        ItemStack ws = data.wishSlot() >= 0 && minecraft != null && minecraft.player != null ? CardPickGrid.stackAt(minecraft.player, data.wishSlot()) : ItemStack.EMPTY;
        Component wants = CardInfo.isCard(ws) ? Component.translatable("tcgshop.trader.glance.wants", ws.getHoverName().getString())
                : Component.translatable("tcgshop.trader.glance.wants_none");
        Component has = Component.translatable("tcgshop.trader.glance.has", n, missing, best == null ? "-" : best.displayName().getString());
        int hw = Math.min(font.width(has), w / 2);
        ctx.drawString(font, Ui.ellipsis(wants.getString(), w - hw - 12), x, y, 0xFFFF9FC4, false);
        ctx.drawString(font, Ui.ellipsis(has.getString(), hw), x + w - hw, y, missing > 0 ? 0xFFFFD34D : 0xFFB8D8CC, false);
    }

    /** 1.2: the cheapest selection of your shown cards that he accepts (duplicates first, within your tier's limit). */
    private void autoFill(long hv) {
        if (minecraft == null || minecraft.player == null) return;
        List<Integer> cand = new ArrayList<>();
        for (int s : mine.slots(minecraft.player)) if (!mine.locked.test(CardPickGrid.stackAt(minecraft.player, s))) cand.add(s);
        long[] v = new long[cand.size()];
        boolean[] dup = new boolean[cand.size()];
        for (int i = 0; i < cand.size(); i++) {
            ItemStack st = CardPickGrid.stackAt(minecraft.player, cand.get(i));
            v[i] = CardSales.unitValue(st);
            dup[i] = OwnedBadge.owned(st) >= 2;
        }
        long target = TradeMeter.minimumGive(hv, TraderEntity.MIN_RATIO);
        List<Integer> pick = TradeMeter.autoFill(v, dup, target, Math.max(1, data.giveMax()));
        long sum = 0;
        for (int i : pick) sum += v[i];
        if (pick.isEmpty() || sum < target) { flash("tcgshop.trader.autofill_none"); return; }
        snapshot();
        mine.sel.clear();
        for (int i : pick) mine.sel.add(cand.get(i));
        click();
    }

    /** 1.2: confirmation summary before the offer (talk = -1 plain offer, else that talk option). */
    private void confirm(List<Integer> his, List<Integer> my, int talk, Component talkLabel, long mv, long hv) {
        if (minecraft == null || minecraft.player == null) return;
        List<TradeSummary.Line> get = new ArrayList<>(), give = new ArrayList<>();
        for (int k : his) get.add(new TradeSummary.Line(data.stock().get(k).getHoverName(), data.prices().get(k)));
        for (int s : my) {
            ItemStack st = CardPickGrid.stackAt(minecraft.player, s);
            give.add(new TradeSummary.Line(st.getHoverName(), CardSales.unitValue(st)));
        }
        Component note = talk >= 0 ? Component.translatable("tcgshop.trader.talk_note", talkLabel) : Component.empty();
        summary.open(Component.translatable("tcgshop.tsum.title"), get, give, TradeMeter.verdict(mv, hv, TraderEntity.MIN_RATIO), note,
                () -> ClientPlatform.INSTANCE.send(new dev.tcgshop.network.CollectorOfferPayload(data.entity(), his, my, talk)));
    }

    /**
     * 1.0: "Sell N Mega Stone(s) · total" in the header of his panel (right side), only while you carry any. They are worth
     * a lot, so it needs a second click within 3 s. Selling them does not use up one of his deals.
     */
    private void megaStoneButton(GuiGraphics ctx, int px, int py, int pw, int mouseX, int mouseY, double t) {
        if (minecraft == null || minecraft.player == null) return;
        int count = dev.tcgshop.shop.TraderGoods.countMegaStones(minecraft.player);
        long unit = dev.tcgshop.shop.TraderGoods.megaStonePrice();
        if (count <= 0 || unit <= 0) return;
        boolean armed = t - megaArmedAt < 3;
        Component label = armed ? Component.translatable("tcgshop.sell.confirm")
                : Component.translatable("tcgshop.sell.mega_btn", count, PriceService.format(unit * count));
        int hisW = font.width(Component.translatable("tcgshop.trader.his").withStyle(ChatFormatting.BOLD));
        int bw = Math.min(pw - hisW - 18, font.width(label) + 12), bx = px + pw - bw - 4, by = py + 3;
        if (bw < 40) return;
        Ui.button(ctx, bx, by, bw, 12, Component.literal(Ui.ellipsis(label.getString(), bw - 8)), mouseX, mouseY, true, armed ? 0xFFB02020 : 0xFF7B4FD0);
        if (Ui.in(mouseX, mouseY, bx, by, bw, 12))
            setTooltipForNextRenderPass(List.of(Component.translatable("tcgshop.sell.mega_hint", PriceService.format(unit)).getVisualOrderText()),
                    net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, true);
        areas.add(new Area(bx, by, bw, 12, () -> {
            double now = System.nanoTime() / 1e9;
            if (now - megaArmedAt >= 3) { megaArmedAt = now; click(); return; }
            megaArmedAt = -10;
            ClientPlatform.INSTANCE.send(new MarketPayloads.TraderAction(data.entity(), TraderEntity.SELL_MEGA_STONES, -1, -1));
        }));
    }

    /**
     * 1.0 beta 3: "Steal" next to his name. Pockets one random card from his stall; he then hunts you (see
     * entity/CollectorTheft). The tooltip spells out the consequences and it needs a second click within 3 s.
     */
    private void stealButton(GuiGraphics ctx, int bx, int by, int mouseX, int mouseY, double t) {
        boolean any = false;
        for (ItemStack st : data.stock()) if (!st.isEmpty()) { any = true; break; }
        if (!any) return;
        boolean armed = t - stealArmedAt < 3;
        Component label = Component.translatable(armed ? "tcgshop.collector_theft.steal_confirm" : "tcgshop.collector_theft.steal_btn");
        int bw = font.width(label) + 12;
        Ui.button(ctx, bx, by, bw, 12, label, mouseX, mouseY, true, armed ? 0xFFB02020 : 0xFF6E2A2A);
        if (Ui.in(mouseX, mouseY, bx, by, bw, 12)) {
            List<net.minecraft.util.FormattedCharSequence> tip = new ArrayList<>();
            tip.add(Component.translatable("tcgshop.collector_theft.hint.title").withStyle(ChatFormatting.RED, ChatFormatting.BOLD).getVisualOrderText());
            for (int i = 0; i < 4; i++) tip.addAll(font.split(Component.translatable("tcgshop.collector_theft.hint." + i).withStyle(ChatFormatting.GRAY), 220));
            setTooltipForNextRenderPass(tip, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, true);
        }
        areas.add(new Area(bx, by, bw, 12, () -> {
            double now = System.nanoTime() / 1e9;
            if (now - stealArmedAt >= 3) { stealArmedAt = now; click(); return; }
            stealArmedAt = -10;
            ClientPlatform.INSTANCE.send(new MarketPayloads.TraderAction(data.entity(), TraderEntity.STEAL, -1, -1));
            onClose(); // he is not trading anymore
        }));
    }

    private void click() {
        if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 1.2f, 0.4f));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (zoom.isOpen()) { zoom.close(); return true; }
        if (summary.mouseClicked(mouseX, mouseY)) return true;
        if (hisBar.isOpen() && hisBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (mineBar.isOpen() && mineBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (hisBar.mouseClicked(mouseX, mouseY, button) || mineBar.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 1) { // 1.2: right-click = zoom
            if (!hoverCard.isEmpty()) { zoom.open(hoverCard, hoverPrice); return true; }
            return super.mouseClicked(mouseX, mouseY, button);
        }
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (Ui.in(mouseX, mouseY, a.x, a.y, a.w, a.h)) { a.action.run(); return true; }
        }
        java.util.Set<Integer> before = new java.util.LinkedHashSet<>(mine.sel);
        if (mine.click(mouseX, mouseY)) {
            if (!before.equals(mine.sel)) undo.push(new Snap(List.copyOf(picks), List.copyOf(before)));
            click();
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (zoom.isOpen() && keyCode == GLFW.GLFW_KEY_ESCAPE) { zoom.close(); return true; }
        if (summary.isOpen() && keyCode == GLFW.GLFW_KEY_ESCAPE) { summary.close(); return true; }
        if (hisBar.keyPressed(keyCode, scanCode, modifiers) || mineBar.keyPressed(keyCode, scanCode, modifiers)) return true;
        if (keyCode == GLFW.GLFW_KEY_Z && hasControlDown()) { undo(); return true; }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean charTyped(char c, int modifiers) {
        if (hisBar.charTyped(c, modifiers) || mineBar.charTyped(c, modifiers)) return true;
        return super.charTyped(c, modifiers);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (zoom.isOpen() || summary.isOpen() || mineBar.isOpen() || hisBar.isOpen()) return true; // 1.2: not under an open filter panel
        mine.scroll(v);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && !zoom.isOpen() && !summary.isOpen() && mine.drag(mouseX, mouseY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        mine.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }
}
