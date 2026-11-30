package dev.tcgshop.lategame.league.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C5 item 20) Empire app panel of official leagues (server: lategame.league.OfficialLeagues): how points are
 * scored (with the house-win rules of each division), this week (day, your rating, your shops' league reputation), your entry with the live standings (NPC points
 * grow over the week) or the five divisions to enter, and last week's result.
 */
public final class LeaguesPanel implements EmpirePanel {
    private static final String SYS = "leagues";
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
        int[] ai = d.getIntArray("aiPts");
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.league.info", ai.length > 3 ? ai[0] : 0, ai.length > 3 ? ai[1] : 0, ai.length > 3 ? ai[2] : 0,
                ai.length > 3 ? ai[3] : 0, d.getInt("pvpPts"), d.getInt("maxWins"), d.getInt("weekDays")), x, yy, w, PanelKit.SOFT) + 2;
        int[] aiMin = d.getIntArray("aiMin"), aiCap = d.getIntArray("aiCap");
        if (aiMin.length >= 5 && aiCap.length >= 5) {
            Object[] args = new Object[10];
            for (int i = 0; i < 5; i++) {
                args[i] = Component.translatable("tcgshop.league.lv." + Math.max(0, Math.min(4, aiMin[i])));
                args[5 + i] = aiCap[i];
            }
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.league.ai_rule", args), x, yy, w, PanelKit.SOFT) + 2;
        }
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.league.week", d.getLong("week") + 1, d.getInt("dayOfWeek") + 1, d.getInt("weekDays")), x, yy, w);
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.your_rating"), String.valueOf(d.getInt("rating")), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.your_rep"), "+" + d.getInt("myRep"), x + 2, yy, w - 4, d.getInt("myRep") > 0 ? PanelKit.GOOD : PanelKit.MUTED);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.medals"), String.valueOf(d.getInt("medals")), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 14;
        long[] fee = d.getLongArray("fee"), pm = d.getLongArray("prizeMult");
        if (d.getBoolean("in")) yy = standings(ctx, d, fee, pm, x, yy, w, top, bottom);
        else yy = divisions(ctx, sink, d, fee, pm, x, yy, w, mx, my, top, bottom);
        if (d.contains("last", Tag.TAG_COMPOUND)) {
            CompoundTag l = d.getCompound("last");
            yy += 2;
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.league.last", l.getLong("week") + 1, Component.translatable("tcgshop.league.div." + l.getInt("div")),
                    l.getInt("place"), l.getInt("field"), l.getInt("pts"), PanelKit.money(l.getLong("prize")), l.getInt("rep")), x, yy, w, 0x55FFD34D, PanelKit.TEXT);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private int standings(GuiGraphics ctx, CompoundTag d, long[] fee, long[] pm, int x, int yy, int w, int top, int bottom) {
        int div = d.getInt("div");
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.league.in_div", Component.translatable("tcgshop.league.div." + div)), x, yy, w);
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.points"), d.getInt("pts") + " (" + d.getInt("wins") + ")", x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.today"), d.getInt("dayWins") + " / " + d.getInt("maxWins"), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 11;
        int[] aiCap = d.getIntArray("aiCap");
        PanelKit.kv(ctx, Component.translatable("tcgshop.league.ai_week"), d.getInt("aiPtsWeek") + " / " + (div < aiCap.length ? aiCap[div] : 0), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 14;
        ListTag t = d.getList("table", Tag.TAG_COMPOUND);
        List<CompoundTag> rows = new ArrayList<>();
        for (int i = 0; i < t.size(); i++) rows.add(t.getCompound(i));
        rows.sort((a, b) -> a.getInt("p") != b.getInt("p") ? Integer.compare(b.getInt("p"), a.getInt("p")) : Boolean.compare(b.getBoolean("pl"), a.getBoolean("pl")));
        long f = div < fee.length ? fee[div] : 0;
        for (int i = 0; i < rows.size(); i++) {
            CompoundTag r = rows.get(i);
            if (yy + 12 >= top && yy <= bottom) {
                boolean me = r.getBoolean("me");
                if (me) Ui.rounded(ctx, x, yy - 1, w, 11, 3, 0x553A7A4A);
                String prize = i < pm.length && pm[i] > 0 ? PanelKit.money(f * pm[i] / 100) : "";
                String name = (i + 1) + ". " + r.getString("n");
                ctx.drawString(PanelKit.font(), Ui.ellipsis(name, w - 90), x + 4, yy, me ? PanelKit.GOOD : r.getBoolean("pl") ? PanelKit.CYAN : PanelKit.TEXT, false);
                String pts = r.getInt("p") + "";
                ctx.drawString(PanelKit.font(), pts, x + w - 52 - PanelKit.font().width(pts), yy, PanelKit.TEXT, false);
                ctx.drawString(PanelKit.font(), prize, x + w - 4 - PanelKit.font().width(prize), yy, PanelKit.GOLD, false);
            }
            yy += 11;
        }
        return CompeteClientKit.text(ctx, Component.translatable("tcgshop.league.npc_note"), x, yy + 2, w, PanelKit.MUTED);
    }

    private int divisions(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, long[] fee, long[] pm, int x, int yy, int w, int mx, int my, int top, int bottom) {
        int[] min = d.getIntArray("minRating"), rep = d.getIntArray("rep");
        int rating = d.getInt("rating"), repDiv = d.getInt("repDiv");
        long wallet = d.getLong("wallet");
        for (int i = 0; i < 5 && i < fee.length; i++) {
            if (yy + 46 >= top && yy <= bottom) {
                boolean ok = i >= min.length || rating >= min[i];
                PanelKit.card(ctx, x, yy, w, 44, ok ? 0x55FFD34D : 0x553A3F5C);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.league.div." + i).getString(), w - 10), x + 6, yy + 4, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.league.div_row", i < min.length ? min[i] : 0, PanelKit.money(pm.length > 0 ? fee[i] * pm[0] / 100 : 0),
                        (rep.length > 0 ? rep[0] : 0) + repDiv * i), x + 6, yy + 14, w - 12, ok ? PanelKit.SOFT : PanelKit.WARN);
                long price = fee[i];
                int div = i;
                PanelKit.payButton(ctx, sink, arm, "enter" + i, x + 4, yy + 25, w - 8, 15, Component.translatable("tcgshop.league.enter", PanelKit.money(price)), price, mx, my,
                        ok && wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "enter", a -> { a.putInt("div", div); a.putLong("seen", price); }));
            }
            yy += 48;
        }
        return yy;
    }
}
