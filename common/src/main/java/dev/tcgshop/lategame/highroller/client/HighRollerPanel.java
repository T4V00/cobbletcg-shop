package dev.tcgshop.lategame.highroller.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C6 item 28) Empire app panel of the high-roller room (server: lategame.highroller.HighRoller + Lottery): tabs
 * Baccarat, Sic Bo and Lottery. The games show the stake picker, the bets with their payouts and the last round (cards
 * or dice); they need a High-roller table nearby (sold here). The lottery tab shows the running draw, its jackpot,
 * tickets and the last result.
 */
public final class HighRollerPanel implements EmpirePanel {
    private static final String SYS = "highroller";
    private static final String[] RANKS = {"?", "A", "2", "3", "4", "5", "6", "7", "8", "9", "10", "J", "Q", "K"};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab, stake;
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        PanelKit.tabs(ctx, sink, x, y, w, new Component[]{Component.translatable("tcgshop.highroller.tab.0"), Component.translatable("tcgshop.highroller.tab.1"),
                Component.translatable("tcgshop.highroller.tab.2")}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 18, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet");
        if (tab < 2) {
            yy += PeakClientKit.info(ctx, Component.translatable(tab == 0 ? "tcgshop.highroller.info.bac" : "tcgshop.highroller.info.sic", d.getLong("comm") + "%", d.getInt("tie"),
                    d.getInt("range")), x, yy, w);
            if (!d.getBoolean("on")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.highroller.off"), x, yy, w, PanelKit.WARN);
            boolean near = d.getBoolean("near");
            if (!near) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.highroller.no_table", d.getInt("range")), x, yy, w, PanelKit.WARN);
            long tp = d.getLong("tablePrice");
            PanelKit.payButton(ctx, sink, arm, "table", x + 2, yy, w - 4, 14, Component.translatable("tcgshop.highroller.buy_table", PanelKit.money(tp)), tp, mx, my,
                    wallet >= tp && d.getBoolean("on"), 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "table", a -> a.putLong("seen", tp)));
            yy += 18;
            long[] stakes = d.getLongArray("stakes");
            if (stake >= stakes.length) stake = 0;
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.highroller.stake"), x + 2, yy + 3, PanelKit.MUTED, false);
            yy += 13;
            int n = Math.max(1, stakes.length), bw = (w - 4 - (n - 1) * 2) / n;
            for (int i = 0; i < stakes.length; i++) {
                int idx = i;
                PanelKit.button(ctx, sink, x + 2 + i * (bw + 2), yy, bw, 14, Component.literal(PanelKit.money(stakes[i])), mx, my, true,
                        stake == i ? PanelKit.ACCENT : 0xFF2E3350, top, bottom, () -> stake = idx);
            }
            yy += 18;
            long bet = stakes.length == 0 ? 0 : stakes[stake];
            boolean can = near && d.getBoolean("on") && wallet >= bet && bet > 0 && bet <= d.getLong("maxBet");
            String op = tab == 0 ? "bac" : "sicbo";
            int sides = tab == 0 ? 3 : 2, sw = (w - 4 - (sides - 1) * 2) / sides;
            for (int s = 0; s < sides; s++) {
                int side = s;
                Component label = Component.translatable("tcgshop.highroller." + op + ".side." + s);
                PanelKit.button(ctx, sink, x + 2 + s * (sw + 2), yy, sw, 18, label, mx, my, can, s == 2 ? 0xFF2E8A8A : PanelKit.GREEN, top, bottom,
                        () -> PanelKit.act(SYS, op, a -> { a.putLong("bet", bet); a.putInt("side", side); }));
            }
            yy += 21;
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.highroller." + op + ".pays", d.getLong("comm") + "%", d.getInt("tie")), x, yy, w, PanelKit.SOFT);
            CompoundTag last = d.getCompound("last");
            if (last.contains("g") && last.getInt("g") == tab) {
                PanelKit.card(ctx, x, yy, w, 42, PanelKit.GOLD);
                if (tab == 0) {
                    ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.highroller.bac.hand", cards(last.getIntArray("pc")), last.getInt("pt")), x + 6, yy + 4, PanelKit.CYAN, false);
                    ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.highroller.bac.bank", cards(last.getIntArray("bc")), last.getInt("bt")), x + 6, yy + 14, PanelKit.BAD, false);
                } else {
                    int[] dice = last.getIntArray("dice");
                    String ds = dice.length == 3 ? dice[0] + " · " + dice[1] + " · " + dice[2] : "?";
                    ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.highroller.sic.dice", ds, last.getInt("sum")), x + 6, yy + 4, PanelKit.TEXT, false);
                    ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.highroller.sic.res." + last.getInt("res")), x + 6, yy + 14, PanelKit.SOFT, false);
                }
                long back = last.getLong("back"), b = last.getLong("bet");
                Component res = tab == 0 ? Component.translatable("tcgshop.highroller.bac.res." + last.getInt("res")) : Component.empty();
                Component out = back > b ? Component.translatable("tcgshop.highroller.won", PanelKit.money(back - b))
                        : back == b ? Component.translatable("tcgshop.highroller.push") : Component.translatable("tcgshop.highroller.lost", PanelKit.money(b));
                ctx.drawString(PanelKit.font(), Ui.ellipsis(res.copy().append(" ").append(out).getString(), w - 12), x + 6, yy + 28, back > b ? PanelKit.GOOD : back == b ? PanelKit.TEXT : PanelKit.BAD,
                        false);
                yy += 46;
            }
            long net = d.getLong("net");
            PanelKit.kv(ctx, Component.translatable("tcgshop.highroller.stats", PanelKit.money(d.getLong("wag"))), (net < 0 ? "-" : "+") + PanelKit.money(Math.abs(net)),
                    x + 2, yy, w - 4, net >= 0 ? PanelKit.GOOD : PanelKit.BAD);
            yy += 14;
        } else {
            CompoundTag l = d.getCompound("lottery");
            yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.lottery.info", PanelKit.money(l.getLong("ticket")), l.getInt("max"), l.getInt("npc"), l.getLong("share") + "%"), x, yy, w);
            if (!l.getBoolean("on")) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.lottery.off"), x, yy, w, PanelKit.WARN);
            else {
                yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.lottery.draw", l.getInt("no")), x, yy, w);
                PanelKit.kv(ctx, Component.translatable("tcgshop.lottery.pot"), PanelKit.money(l.getLong("pot")), x + 2, yy, w - 4, PanelKit.GOLD);
                yy += 11;
                long days = Math.max(0, l.getLong("day") - l.getLong("today"));
                PanelKit.kv(ctx, Component.translatable("tcgshop.lottery.ends"), Component.translatable("tcgshop.lottery.days", days).getString(), x + 2, yy, w - 4, PanelKit.TEXT);
                yy += 11;
                long sold = l.getLong("sold");
                PanelKit.kv(ctx, Component.translatable("tcgshop.lottery.sold"), sold + " + " + l.getInt("npc") + " NPC", x + 2, yy, w - 4, PanelKit.SOFT);
                yy += 11;
                int mine = l.getInt("mine");
                double chance = mine * 100.0 / Math.max(1, sold + l.getInt("npc"));
                PanelKit.kv(ctx, Component.translatable("tcgshop.lottery.mine"), mine + " (" + String.format(java.util.Locale.ROOT, "%.2f", chance) + "%)", x + 2, yy, w - 4,
                        PanelKit.CYAN);
                yy += 14;
                long t = l.getLong("ticket");
                int[] counts = {1, 10, 100};
                int bw = (w - 8) / 3;
                for (int k = 0; k < 3; k++) {
                    int c = counts[k];
                    long cost = t * c;
                    PanelKit.payButton(ctx, sink, arm, "lot" + k, x + 2 + k * (bw + 2), yy, bw, 14, Component.translatable("tcgshop.lottery.buy", c), cost, mx, my,
                            wallet >= cost && mine + c <= l.getInt("max"), PanelKit.ACCENT, top, bottom,
                            () -> PanelKit.act(SYS, "lot", a -> { a.putInt("n", c); a.putLong("seen", t); }));
                }
                yy += 18;
            }
            if (l.getInt("lastNo") > 0) {
                String who = l.getString("lastWinner");
                yy = CompeteClientKit.note(ctx, who.isEmpty() ? Component.translatable("tcgshop.lottery.last_roll", l.getInt("lastNo"), PanelKit.money(l.getLong("lastAmount")))
                        : Component.translatable("tcgshop.lottery.last_win", l.getInt("lastNo"), who, PanelKit.money(l.getLong("lastAmount"))), x, yy, w, PanelKit.GOLD, PanelKit.TEXT);
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private static String cards(int[] c) {
        StringBuilder b = new StringBuilder();
        for (int v : c) {
            if (b.length() > 0) b.append(' ');
            b.append(RANKS[Math.max(0, Math.min(13, v))]);
        }
        return b.toString();
    }
}
