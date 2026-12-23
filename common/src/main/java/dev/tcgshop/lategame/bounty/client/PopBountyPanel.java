package dev.tcgshop.lategame.bounty.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.cards.client.CardsClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 12) Empire app panel of the Pop bounties (server: lategame.bounty.PopBounties). Tab «Hire»: pick a
 * target card (held card, wishlist, missing top cards), the grade (9.0+, 9.5+, 10) and a scout (commission, days,
 * daily chance), then pay. Tab «Hunts»: the claims box, the running hunts and the totals.
 */
public final class PopBountyPanel implements EmpirePanel {
    static final String SYS = "popbounty";
    static final int[] GRADES = {90, 95, 100};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab, target, grade = 2, scout = 1;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = data.getList("hunts", Tag.TAG_COMPOUND).isEmpty() && data.getList("claims", Tag.TAG_COMPOUND).isEmpty() ? 0 : 1;
        scroll = 0;
        target = 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ListTag hunts = d.getList("hunts", Tag.TAG_COMPOUND);
        PanelKit.tabs(ctx, sink, x, y, w, new Component[]{Component.translatable("tcgshop.pop.tab.hire"),
                Component.translatable("tcgshop.pop.tab.hunts", hunts.size(), d.getInt("max"))}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 18, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? hire(ctx, d, x, top, w, bottom, mx, my, sink) : hunts(ctx, d, hunts, x, top, w, bottom, mx, my, sink);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    /** Target list (shared look with the bounty panel). Returns the y below it; sel = the selected index. */
    static int targetList(GuiGraphics ctx, UpgradesPanel.Sink sink, ListTag targets, int sel, java.util.function.IntConsumer pick, int x, int yy, int w,
                          int top, int bottom, int mx, int my) {
        for (int i = 0; i < targets.size(); i++, yy += 20) {
            if (yy + 18 < top || yy > bottom) continue;
            CompoundTag t = targets.getCompound(i);
            boolean on = i == sel;
            Ui.rounded(ctx, x, yy, w, 18, 4, on ? 0xFF4A3590 : Ui.in(mx, my, x, yy, w, 18) ? 0xFF2E3350 : 0xFF22263A);
            if (on) Ui.roundedOutline(ctx, x, yy, w, 18, 4, PanelKit.PURPLE);
            ItemStack st = CardsClientKit.card(t.getString("id"));
            if (!st.isEmpty()) ctx.renderItem(st, x + 1, yy + 1);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(t.getString("name"), w - 90), x + 20, yy + 2, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.literal(t.getString("set")), x + 20, yy + 11, w - 90, PanelKit.MUTED);
            String src = Component.translatable("tcgshop.cards.src." + t.getInt("src")).getString();
            PanelKit.small(ctx, Component.literal(src), x + w - 4 - (int) (PanelKit.font().width(src) * 0.75f), yy + 6, 80, PanelKit.SOFT);
            int idx = i;
            PanelKit.clipped(sink, x, yy, w, 18, top, bottom, () -> pick.accept(idx));
            if (Math.min(yy + 18, bottom) > Math.max(yy, top)) // 2.3.0: controller hotspot (visible part)
                dev.tcgshop.client.gamepad.Hotspots.add(ctx, x, Math.max(yy, top), w, Math.min(yy + 18, bottom) - Math.max(yy, top));
        }
        return yy;
    }

    private int hire(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        Component intro = Component.translatable("tcgshop.pop.intro");
        PanelKit.wrap(ctx, intro, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(intro, w - 4) + 3;
        ListTag targets = d.getList("targets", Tag.TAG_COMPOUND);
        if (targets.isEmpty()) {
            Component none = Component.translatable("tcgshop.cards.no_targets");
            PanelKit.wrap(ctx, none, x + 2, yy, w - 4, PanelKit.WARN, Integer.MAX_VALUE);
            return yy + PanelKit.wrapHeight(none, w - 4) + (int) scroll - top;
        }
        target = Math.max(0, Math.min(targets.size() - 1, target));
        CompoundTag t = targets.getCompound(target);
        long[] v = t.getLongArray("v");
        // grade
        int gw = (w - 4) / 3;
        for (int g = 0; g < 3; g++) {
            int gg = g;
            PanelKit.button(ctx, sink, x + g * (gw + 2), yy, gw, 15, Component.translatable("tcgshop.pop.grade", CardsClientKit.grade(GRADES[g])), mx, my, g != grade,
                    g == grade ? PanelKit.PURPLE : 0xFF3A3F5C, top, bottom, () -> grade = gg);
        }
        yy += 19;
        // scouts
        ListTag sc = d.getList("scouts", Tag.TAG_COMPOUND);
        long value = grade < v.length ? v[grade] : 0;
        for (int s = 0; s < sc.size(); s++, yy += 26) {
            CompoundTag c = sc.getCompound(s);
            long total = value + Math.round(value * c.getDouble("comm"));
            boolean on = s == scout;
            int ss = s;
            Ui.rounded(ctx, x, yy, w, 24, 4, on ? 0xFF4A3590 : Ui.in(mx, my, x, yy, w, 24) ? 0xFF2E3350 : 0xFF22263A);
            if (on) Ui.roundedOutline(ctx, x, yy, w, 24, 4, PanelKit.PURPLE);
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.pop.scout." + s), x + 5, yy + 3, on ? 0xFFFFFFFF : PanelKit.TEXT, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.pop.scout_row", CardsClientKit.pct(c.getDouble("comm")), c.getInt("days"), CardsClientKit.pct(c.getDouble("chance"))),
                    x + 5, yy + 14, w - 80, PanelKit.SOFT);
            String price = PanelKit.money(total);
            ctx.drawString(PanelKit.font(), price, x + w - 5 - PanelKit.font().width(price), yy + 8, PanelKit.GOLD, false);
            PanelKit.clipped(sink, x, yy, w, 24, top, bottom, () -> scout = ss);
            if (Math.min(yy + 24, bottom) > Math.max(yy, top)) // 2.3.0: controller hotspot (visible part)
                dev.tcgshop.client.gamepad.Hotspots.add(ctx, x, Math.max(yy, top), w, Math.min(yy + 24, bottom) - Math.max(yy, top));
        }
        CompoundTag c = scout < sc.size() ? sc.getCompound(scout) : new CompoundTag();
        long total = value + Math.round(value * c.getDouble("comm"));
        boolean full = d.getList("hunts", Tag.TAG_COMPOUND).size() >= d.getInt("max");
        String card = t.getString("id");
        int g = grade, s = scout;
        PanelKit.payButton(ctx, sink, arm, "hire" + card + g + s, x, yy + 2, w, 16, Component.translatable("tcgshop.pop.hire", Ui.ellipsis(t.getString("name"), w / 2),
                PanelKit.money(total)), total, mx, my, !full && value > 0 && d.getLong("wallet") >= total, PanelKit.ACCENT, top, bottom,
                () -> PanelKit.act(SYS, "hire", a -> { a.putString("card", card); a.putInt("g", g); a.putInt("scout", s); a.putLong("seen", total); }));
        yy += 22;
        if (full) {
            PanelKit.small(ctx, Component.translatable("tcgshop.pop.err.max", d.getInt("max")), x + 2, yy, w - 4, PanelKit.WARN);
            yy += 10;
        }
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.cards.pick_target"), x + 2, yy + 2, PanelKit.GOLD, false);
        PanelKit.button(ctx, sink, x + w - 18, yy, 15, 12, Component.literal("↻"), mx, my, true, 0xFF3A3F5C, top, bottom,
                dev.tcgshop.lategame.empire.client.EmpireClient::request); // the card held may have changed
        yy += 15;
        yy = targetList(ctx, sink, targets, target, i -> target = i, x, yy, w, top, bottom, mx, my);
        return yy + (int) scroll - top;
    }

    private int hunts(GuiGraphics ctx, CompoundTag d, ListTag hunts, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        yy += CardsClientKit.claims(ctx, sink, SYS, d, x, yy, w, top, bottom, mx, my);
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.pop.totals", d.getInt("found"), d.getInt("failed")), x + 2, yy + 2, PanelKit.MUTED, false);
        yy += 14;
        if (hunts.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.pop.none"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            yy += 20;
        }
        for (int i = 0; i < hunts.size(); i++, yy += 26) {
            if (yy + 24 < top || yy > bottom) continue;
            CompoundTag h = hunts.getCompound(i);
            PanelKit.card(ctx, x, yy, w, 24, 0x553A6FD8);
            ItemStack st = CardsClientKit.card(h.getString("card"));
            if (!st.isEmpty()) ctx.renderItem(st, x + 3, yy + 4);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(h.getString("name"), w - 30), x + 22, yy + 3, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.pop.hunt_row", Component.translatable("tcgshop.pop.scout." + h.getInt("scout")),
                    CardsClientKit.grade(h.getInt("grade")), h.getInt("left"), PanelKit.money(h.getLong("value"))), x + 22, yy + 14, w - 26, PanelKit.SOFT);
        }
        return yy + (int) scroll - top;
    }
}
