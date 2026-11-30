package dev.tcgshop.lategame.sponsor.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C5 item 21) Empire app panel of sponsored PvP (server: lategame.sponsor.SponsoredPvp): your stake on the next
 * PvP match (or the stakes to choose from), your prize pool (or the pools to fund), the pools running on the server and
 * your totals.
 */
public final class SponsorPanel implements EmpirePanel {
    private static final String SYS = "sponsorpvp";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long now = PeakClientKit.now(d), wallet = d.getLong("wallet");
        // ---- stakes
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.sponsor.stakes_title"), x, yy, w);
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.sponsor.stakes_info", d.getInt("cut"), d.getInt("stakeHours")), x, yy, w, PanelKit.SOFT);
        long stake = d.getLong("stake");
        if (stake > 0) {
            Component left = PeakClientKit.left(now, d.getLong("stakeUntil"));
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.sponsor.stake_on", PanelKit.money(stake), left == null ? Component.literal("-") : left), x, yy, w,
                    0xAA6BE07B, PanelKit.GOOD);
            PanelKit.confirmButton(ctx, sink, arm, "unstake", x + 4, yy, w - 8, 15, Component.translatable("tcgshop.sponsor.unstake"), mx, my, true, 0xFF8A3A3A, top, bottom,
                    () -> PanelKit.act(SYS, "unstake", null));
            yy += 19;
        } else {
            long[] st = d.getLongArray("stakes");
            int cols = 2, bw = (w - 12) / cols;
            for (int i = 0; i < st.length; i++) {
                int bx = x + 4 + (i % cols) * (bw + 4), by = yy + (i / cols) * 19;
                long amt = st[i];
                int idx = i;
                PanelKit.payButton(ctx, sink, arm, "stake" + i, bx, by, bw, 15, Component.translatable("tcgshop.sponsor.stake", PanelKit.money(amt)), amt, mx, my,
                        wallet >= amt, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "stake", a -> { a.putInt("i", idx); a.putLong("seen", amt); }));
            }
            yy += ((st.length + cols - 1) / cols) * 19;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.sponsor.totals"), "+" + PanelKit.money(d.getLong("won")) + " / -" + PanelKit.money(d.getLong("lost")), x + 2, yy, w - 4,
                PanelKit.TEXT);
        yy += 16;
        // ---- prize pools
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.sponsor.pools_title"), x, yy, w);
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.sponsor.pools_info", d.getInt("fee"), d.getInt("prizes"), d.getInt("poolDays"), d.getInt("perWinner")), x, yy, w, PanelKit.SOFT);
        int[] rep = d.getIntArray("rep");
        if (d.getBoolean("pool")) {
            Component left = PeakClientKit.left(now, d.getLong("until"));
            int sz = d.getInt("size");
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.sponsor.pool_on", d.getInt("left"), PanelKit.money(d.getLong("prize")),
                    left == null ? Component.literal("-") : left, sz < rep.length ? rep[sz] : 0), x, yy, w, 0xAAFFD34D, PanelKit.GOLD);
        } else {
            long[] pools = d.getLongArray("pools");
            for (int i = 0; i < pools.length; i++) {
                long amt = pools[i];
                int idx = i;
                PanelKit.payButton(ctx, sink, arm, "fund" + i, x + 4, yy, w - 8, 15, Component.translatable("tcgshop.sponsor.fund", PanelKit.money(amt), i < rep.length ? rep[i] : 0),
                        amt, mx, my, wallet >= amt, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "fund", a -> { a.putInt("i", idx); a.putLong("seen", amt); }));
                yy += 19;
            }
        }
        yy += 2;
        ListTag run = d.getList("running", Tag.TAG_COMPOUND);
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.sponsor.running"), x, yy, w);
        if (run.isEmpty()) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.sponsor.running_none"), x, yy, w, PanelKit.MUTED);
        for (int i = 0; i < run.size(); i++) {
            CompoundTag r = run.getCompound(i);
            String v = PanelKit.money(r.getLong("prize")) + " x" + r.getInt("left");
            PanelKit.kv(ctx, Component.literal(Ui.ellipsis(r.getString("n"), w / 2)), v, x + 2, yy, w - 4, r.getBoolean("me") ? PanelKit.GOOD : PanelKit.GOLD);
            yy += 11;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.sponsor.paid"), String.valueOf(d.getInt("paidPrizes")), x + 2, yy + 2, w - 4, PanelKit.TEXT);
        yy += 16;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
