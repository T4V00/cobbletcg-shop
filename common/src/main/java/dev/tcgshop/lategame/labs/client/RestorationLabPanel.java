package dev.tcgshop.lategame.labs.client;

import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C3 item 8) Empire app panel of the Restoration lab (server: lategame.labs.RestorationLab): the lab's current
 * bonuses on your Card Restorer orders (fee, time, second-roll chance) and the next level's, «Upgrade», the NPC jobs
 * business (jobs per day, expected net, till, «Collect») and what the lab has done so far.
 */
public final class RestorationLabPanel implements EmpirePanel {
    private static final String SYS = "restorelab";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        scroll = 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    private static String pctOff(double mult) {
        return "-" + Math.round((1 - mult) * 100) + "%";
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int lvl = d.getInt("lvl"), max = d.getInt("maxLvl");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.lab.restore.summary", lvl, max), x + 2, y + 4, PanelKit.TEXT, false);
        long till = d.getLong("till"), wallet = d.getLong("wallet");
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.lab.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, y, y + 15,
                () -> PanelKit.act(SYS, "collect", null));
        int top = y + 20, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll, kw = w - 10;
        boolean hasNext = d.contains("nFeeMult");
        // restorer bonuses: now -> next level
        PanelKit.card(ctx, x, yy, w, 64, 0x88B07CFF);
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.lab.restore.bonuses"), x + 5, yy + 4, PanelKit.GOLD, false);
        int ky = yy + 16;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.restore.fee"), pctOff(d.getDouble("feeMult")) + (hasNext ? "  →  " + pctOff(d.getDouble("nFeeMult")) : ""),
                x + 5, ky, kw, PanelKit.GOOD);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.restore.time"), pctOff(d.getDouble("timeMult")) + (hasNext ? "  →  " + pctOff(d.getDouble("nTimeMult")) : ""),
                x + 5, ky, kw, PanelKit.CYAN);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.restore.second"), Math.round(d.getDouble("second") * 100) + "%"
                + (hasNext ? "  →  " + Math.round(d.getDouble("nSecond") * 100) + "%" : ""), x + 5, ky, kw, PanelKit.PURPLE);
        ky += 11;
        long up = d.getLong("up");
        if (up >= 0) PanelKit.payButton(ctx, sink, arm, "up", x + 5, ky, kw, 14, Component.translatable("tcgshop.lab.upgrade", lvl + 1, PanelKit.money(up)), up, mx, my,
                wallet >= up, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "upgrade", t -> t.putLong("seen", up)));
        else PanelKit.button(ctx, sink, x + 5, ky, kw, 14, Component.translatable("tcgshop.lab.max_level"), mx, my, false, PanelKit.ACCENT, top, bottom, () -> {});
        yy += 68;
        // NPC business
        PanelKit.card(ctx, x, yy, w, 50, 0x553A6FD8);
        ky = yy + 5;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.restore.jobs"), String.valueOf(d.getLong("jobsDay")), x + 5, ky, kw, PanelKit.TEXT);
        ky += 11;
        long exp = d.getLong("exp");
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.expected"), (exp < 0 ? "-" : "") + PanelKit.money(Math.abs(exp)), x + 5, ky, kw, exp >= 0 ? PanelKit.GOOD : PanelKit.BAD);
        ky += 11;
        long last = d.getLong("last");
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.last_day"), (last < 0 ? "-" : "") + PanelKit.money(Math.abs(last)), x + 5, ky, kw, last >= 0 ? PanelKit.GOOD : PanelKit.BAD);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.till"), PanelKit.money(till) + " / " + PanelKit.money(d.getLong("cap")), x + 5, ky, kw, PanelKit.TEXT);
        yy += 54;
        PanelKit.small(ctx, Component.translatable("tcgshop.lab.restore.stats", d.getLong("own"), d.getLong("jobs"), PanelKit.money(d.getLong("earned"))), x + 2, yy, w - 4, PanelKit.MUTED);
        yy += 10;
        Component info = Component.translatable("tcgshop.lab.restore.info", d.getInt("tillDays"));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
