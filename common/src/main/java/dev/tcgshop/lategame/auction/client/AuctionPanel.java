package dev.tcgshop.lategame.auction.client;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.ClientGrading;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.empire.client.EmpireClient;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3 item 6) Empire app panel of the Grail auction house (server: lategame.auction.GrailAuctions). Top: money held
 * in your leading bids, money owed back, lots won and when the next catalogue comes. Tab «Lots»: every lot of this week
 * with its card, market value, current bid and leader, time left (LIVE in the last minutes), the last bids, and two bid
 * buttons (the minimum raise and a bigger jump; second click pays the hold = bid + buyer's premium). Tab «Results»: the
 * last finished lots. While open it asks the server for fresh data every second, so NPC bids appear live.
 */
public final class AuctionPanel implements EmpirePanel {
    private static final String SYS = "auctions";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final Map<String, ItemStack> cards = new HashMap<>();
    private int tab;
    private double scroll, lastPoll;

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    @Override
    public void onEnter(CompoundTag data) {
        tab = 0;
        scroll = 0;
        lastPoll = now();
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    /** Same rounding as the server (GrailAuctions.niceUp): up to two significant figures. */
    static long niceUp(long v) {
        if (v <= 100) return Math.max(1, v);
        long p = 1;
        while (v / p >= 100) p *= 10;
        return (v + p - 1) / p * p;
    }

    private ItemStack card(CompoundTag lot) {
        String key = lot.getInt("id") + ":" + lot.getCompound("card").hashCode();
        ItemStack st = cards.get(key);
        if (st == null) {
            var level = Minecraft.getInstance().level;
            st = level == null ? ItemStack.EMPTY : ItemStack.parse(level.registryAccess(), lot.getCompound("card")).orElse(ItemStack.EMPTY);
            if (cards.size() > 64) cards.clear();
            cards.put(key, st);
        }
        return st;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        if (now() - lastPoll > 1) { // live bidding: fresh data every second while the panel is open
            lastPoll = now();
            EmpireClient.requestSystem(SYS); // 1.4.0 (O, B6): only the auctions entry, not the whole hub
        }
        ListTag lots = d.getList("lots", Tag.TAG_COMPOUND);
        long held = 0;
        for (int i = 0; i < lots.size(); i++) if (lots.getCompound(i).getBoolean("mine") && !lots.getCompound(i).getBoolean("done")) held += lots.getCompound(i).getLong("escrow");
        Component top1 = Component.translatable("tcgshop.auction.summary", PanelKit.money(held), PanelKit.money(d.getLong("credit")), d.getInt("won"));
        PanelKit.small(ctx, top1, x + 2, y + 2, w - 4, PanelKit.TEXT);
        Component top2 = d.getBoolean("enabled") ? Component.translatable("tcgshop.auction.next", ClientGrading.duration(d.getLong("nextIn")), PanelKit.pct(d.getDouble("premium")))
                : Component.translatable("tcgshop.auction.disabled");
        PanelKit.small(ctx, top2, x + 2, y + 10, w - 4, PanelKit.MUTED);
        PanelKit.tabs(ctx, sink, x, y + 19, w, new Component[]{Component.translatable("tcgshop.auction.tab.lots", lots.size()),
                Component.translatable("tcgshop.auction.tab.results")}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 37, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? lots(ctx, d, lots, x, top, w, bottom, mx, my, sink) : results(ctx, d, x, top, w, bottom);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    private int lots(GuiGraphics ctx, CompoundTag d, ListTag lots, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        Component info = Component.translatable("tcgshop.auction.info", PanelKit.pct(d.getDouble("inc")), PanelKit.pct(d.getDouble("premium")),
                ClientGrading.duration(d.getLong("extend")));
        int ih = PanelKit.wrapHeight(info, w - 4);
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += ih + 4;
        if (lots.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.auction.none"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            return yy + 20 + (int) scroll - top;
        }
        long wallet = d.getLong("wallet");
        double premium = d.getDouble("premium");
        int ch = 74, gap = 4;
        for (int i = 0; i < lots.size(); i++, yy += ch + gap) {
            if (yy + ch < top || yy > bottom) continue;
            CompoundTag l = lots.getCompound(i);
            boolean done = l.getBoolean("done"), live = l.getBoolean("live") && !done, mine = l.getBoolean("mine");
            PanelKit.card(ctx, x, yy, w, ch, live ? 0xCCFF6B6B : mine ? 0xAA6BE07B : 0x66FFC266);
            ItemStack st = card(l);
            int th = ch - 10, tw = Math.round(th * Draw.CARD_RATIO);
            if (!st.isEmpty()) Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, x + 4, yy + 5, tw, th, done ? 0.5f : 1f);
            if (l.getBoolean("graded")) {
                Ui.rounded(ctx, x + 4, yy + 5 + th - 10, tw, 10, 3, 0xDD1A1D2E);
                Ui.text(ctx, Component.literal("CG 10"), x + 4, yy + 5 + th - 10, tw, 10, Grading.color(100), false);
            }
            int tx = x + tw + 10, tW = w - (tx - x) - 4;
            String name = st.isEmpty() ? "?" : st.getHoverName().getString();
            ctx.drawString(PanelKit.font(), Ui.ellipsis(name, tW - 40), tx, yy + 4, 0xFFFFFFFF, true);
            Component state = done ? Component.translatable("tcgshop.auction.closed") : live ? Component.translatable("tcgshop.auction.live")
                    : Component.translatable("tcgshop.auction.ends", ClientGrading.duration(l.getLong("left")));
            String ss = Ui.ellipsis(state.getString(), 90);
            ctx.drawString(PanelKit.font(), ss, x + w - 5 - PanelKit.font().width(ss), yy + 4, live ? PanelKit.BAD : done ? PanelKit.MUTED : PanelKit.GOLD, false);
            if (live) PanelKit.small(ctx, Component.translatable("tcgshop.auction.live_left", ClientGrading.duration(l.getLong("left"))), tx, yy + 14, tW, PanelKit.WARN);
            else PanelKit.small(ctx, Component.translatable("tcgshop.auction.market", PanelKit.money(l.getLong("market")), l.getInt("bidders")), tx, yy + 14, tW, PanelKit.SOFT);
            long bid = l.getLong("bid");
            Component cur = bid <= 0 ? Component.translatable("tcgshop.auction.no_bids", PanelKit.money(l.getLong("next")))
                    : Component.translatable(mine ? "tcgshop.auction.bid_you" : "tcgshop.auction.bid_by", PanelKit.money(bid), l.getString("leader"));
            ctx.drawString(PanelKit.font(), Ui.ellipsis(cur.getString(), tW), tx, yy + 23, mine ? PanelKit.GOOD : PanelKit.TEXT, false);
            ListTag hist = l.getList("hist", Tag.TAG_COMPOUND);
            for (int k = 0; k < Math.min(2, hist.size()); k++) {
                CompoundTag b = hist.getCompound(k);
                PanelKit.small(ctx, Component.literal((b.getBoolean("npc") ? "♦ " : "★ ") + b.getString("n") + " · " + PanelKit.money(b.getLong("a"))),
                        tx, yy + 34 + k * 8, tW, k == 0 ? PanelKit.SOFT : PanelKit.MUTED);
            }
            int by = yy + ch - 19, bw = (tW - 4) / 2;
            if (done) {
                PanelKit.small(ctx, Component.translatable(mine ? "tcgshop.auction.won" : "tcgshop.auction.lost"), tx, by + 4, tW, mine ? PanelKit.GOOD : PanelKit.MUTED);
                continue;
            }
            int lid = l.getInt("id");
            long min = l.getLong("next"), jump = niceUp(Math.round(min * 1.25));
            long held = mine ? l.getLong("escrow") : 0;
            // what the click takes from the wallet: the hold (bid + premium), minus what you already hold as the leader
            long holdMin = Math.max(0, min + Math.round(min * premium) - held), holdJump = Math.max(0, jump + Math.round(jump * premium) - held);
            PanelKit.payButton(ctx, sink, arm, "min" + lid, tx, by, bw, 15, Component.translatable("tcgshop.auction.bid", PanelKit.money(min)), holdMin, mx, my,
                    wallet >= holdMin, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "bid", t -> { t.putInt("lid", lid); t.putLong("amount", min); }));
            PanelKit.payButton(ctx, sink, arm, "jump" + lid, tx + bw + 4, by, bw, 15, Component.translatable("tcgshop.auction.bid", PanelKit.money(jump)), holdJump, mx, my,
                    wallet >= holdJump, 0xFF8A4FD8, top, bottom, () -> PanelKit.act(SYS, "bid", t -> { t.putInt("lid", lid); t.putLong("amount", jump); }));
        }
        return yy + (int) scroll - top;
    }

    private int results(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom) {
        ListTag res = d.getList("results", Tag.TAG_COMPOUND);
        int yy = top - (int) scroll;
        PanelKit.small(ctx, Component.translatable("tcgshop.auction.stats", d.getInt("won"), PanelKit.money(d.getLong("spent"))), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 11;
        if (res.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.auction.no_results"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            return yy + 12 + (int) scroll - top;
        }
        for (int i = 0; i < res.size(); i++, yy += 26) {
            if (yy + 24 < top || yy > bottom) continue;
            CompoundTag r = res.getCompound(i);
            PanelKit.card(ctx, x, yy, w, 23, r.getBoolean("npc") ? 0x553A3F5C : 0xAA6BE07B);
            ResourceLocation rl = ResourceLocation.tryParse(r.getString("card"));
            Item it = rl == null ? null : CardInfo.item(rl);
            String name = it == null ? r.getString("card") : new ItemStack(it).getHoverName().getString();
            if (r.getInt("grade") > 0) name += " [CG " + Grading.format(r.getInt("grade")) + "]";
            ctx.drawString(PanelKit.font(), Ui.ellipsis(name, w - 10), x + 5, yy + 3, 0xFFFFFFFF, false);
            Component who = r.getLong("price") <= 0 ? Component.translatable("tcgshop.auction.unsold")
                    : Component.translatable(r.getBoolean("npc") ? "tcgshop.auction.sold_npc" : "tcgshop.auction.sold_player", r.getString("winner"), PanelKit.money(r.getLong("price")));
            PanelKit.small(ctx, who, x + 5, yy + 13, w - 10, r.getBoolean("npc") ? PanelKit.SOFT : PanelKit.GOOD);
        }
        return yy + (int) scroll - top;
    }
}
