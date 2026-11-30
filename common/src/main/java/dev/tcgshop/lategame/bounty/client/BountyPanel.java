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
 * 1.3 (C3b item 63) Empire app panel of the Bounty board (server: lategame.bounty.BountyBoard). Tab «Post»: grade,
 * reward multiple, the reward / fee / total and the NPC chance per day, «Post», «Buy a Bounty Board» and the target
 * list. Tab «My bounties»: the claims box, the open bounties (days left, «Cancel» with a second click) and the totals.
 */
public final class BountyPanel implements EmpirePanel {
    private static final String SYS = "bounties";
    private static final int[] GRADES = {0, 90, 95, 100};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab, target, grade, mult = 1;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = data.getList("open", Tag.TAG_COMPOUND).isEmpty() && data.getList("claims", Tag.TAG_COMPOUND).isEmpty() ? 0 : 1;
        scroll = 0;
        target = 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ListTag open = d.getList("open", Tag.TAG_COMPOUND);
        PanelKit.tabs(ctx, sink, x, y, w, new Component[]{Component.translatable("tcgshop.bounty.tab.post"),
                Component.translatable("tcgshop.bounty.tab.mine", open.size(), d.getInt("max"))}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 18, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? post(ctx, d, x, top, w, bottom, mx, my, sink) : mine(ctx, d, open, x, top, w, bottom, mx, my, sink);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    private int post(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        Component intro = Component.translatable("tcgshop.bounty.intro", d.getInt("days"));
        PanelKit.wrap(ctx, intro, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(intro, w - 4) + 3;
        long boardPrice = d.getLong("boardPrice");
        PanelKit.payButton(ctx, sink, arm, "board", x, yy, w, 15, Component.translatable("tcgshop.bounty.buy_board", PanelKit.money(boardPrice)), boardPrice, mx, my,
                d.getLong("wallet") >= boardPrice, 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "board", a -> a.putLong("seen", boardPrice)));
        yy += 19;
        ListTag targets = d.getList("targets", Tag.TAG_COMPOUND);
        if (targets.isEmpty()) {
            Component none = Component.translatable("tcgshop.cards.no_targets");
            PanelKit.wrap(ctx, none, x + 2, yy, w - 4, PanelKit.WARN, Integer.MAX_VALUE);
            return yy + PanelKit.wrapHeight(none, w - 4) + (int) scroll - top;
        }
        target = Math.max(0, Math.min(targets.size() - 1, target));
        CompoundTag t = targets.getCompound(target);
        long[] v = t.getLongArray("v");
        int gw = (w - 6) / 4;
        for (int g = 0; g < 4; g++) {
            int gg = g;
            PanelKit.button(ctx, sink, x + g * (gw + 2), yy, gw, 15, CardsClientKit.grade(GRADES[g]), mx, my, g != grade, g == grade ? PanelKit.PURPLE : 0xFF3A3F5C,
                    top, bottom, () -> grade = gg);
        }
        yy += 18;
        ListTag mults = d.getList("mults", Tag.TAG_DOUBLE);
        mult = Math.max(0, Math.min(Math.max(0, mults.size() - 1), mult));
        int mw = mults.isEmpty() ? w : (w - 2 * (mults.size() - 1)) / mults.size();
        for (int m = 0; m < mults.size(); m++) {
            int mm = m;
            PanelKit.button(ctx, sink, x + m * (mw + 2), yy, mw, 15, Component.literal(dev.tcgshop.lategame.cards.CardExtras.mult(mults.getDouble(m))), mx, my, m != mult,
                    m == mult ? PanelKit.PURPLE : 0xFF3A3F5C, top, bottom, () -> mult = mm);
        }
        yy += 19;
        double mul = mults.isEmpty() ? 1 : mults.getDouble(mult);
        long value = grade < v.length ? v[grade] : 0, reward = Math.max(1, Math.round(value * mul));
        long fee = Math.max(d.getLong("feeMin"), Math.round(reward * d.getDouble("feeShare"))), total = reward + fee;
        double npc = Math.min(d.getDouble("npcMax"), d.getDouble("npcBase") * mul * mul * mul);
        int kw = w - 6;
        PanelKit.card(ctx, x, yy, w, 40, 0x553A6FD8);
        PanelKit.kv(ctx, Component.translatable("tcgshop.bounty.k.value"), PanelKit.money(value), x + 3, yy + 4, kw, PanelKit.TEXT);
        PanelKit.kv(ctx, Component.translatable("tcgshop.bounty.k.reward_fee"), PanelKit.money(reward) + " + " + PanelKit.money(fee), x + 3, yy + 15, kw, PanelKit.GOLD);
        PanelKit.kv(ctx, Component.translatable("tcgshop.bounty.k.npc"), CardsClientKit.pct(npc), x + 3, yy + 26, kw, PanelKit.SOFT);
        yy += 44;
        boolean full = d.getList("open", Tag.TAG_COMPOUND).size() >= d.getInt("max");
        String card = t.getString("id");
        int g = grade, m = mult;
        PanelKit.payButton(ctx, sink, arm, "post" + card + g + m, x, yy, w, 16, Component.translatable("tcgshop.bounty.post", Ui.ellipsis(t.getString("name"), w / 2),
                PanelKit.money(total)), total, mx, my, !full && value > 0 && d.getLong("wallet") >= total, PanelKit.ACCENT, top, bottom,
                () -> PanelKit.act(SYS, "post", a -> { a.putString("card", card); a.putInt("g", g); a.putInt("m", m); a.putLong("seen", total); }));
        yy += 20;
        if (full) {
            PanelKit.small(ctx, Component.translatable("tcgshop.bounty.err.max", d.getInt("max")), x + 2, yy, w - 4, PanelKit.WARN);
            yy += 10;
        }
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.cards.pick_target"), x + 2, yy + 2, PanelKit.GOLD, false);
        PanelKit.button(ctx, sink, x + w - 18, yy, 15, 12, Component.literal("↻"), mx, my, true, 0xFF3A3F5C, top, bottom,
                dev.tcgshop.lategame.empire.client.EmpireClient::request); // the card held may have changed
        yy += 15;
        yy = PopBountyPanel.targetList(ctx, sink, targets, target, i -> target = i, x, yy, w, top, bottom, mx, my);
        return yy + (int) scroll - top;
    }

    private int mine(GuiGraphics ctx, CompoundTag d, ListTag open, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        yy += CardsClientKit.claims(ctx, sink, SYS, d, x, yy, w, top, bottom, mx, my);
        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.bounty.totals", d.getInt("posted"), d.getInt("players"), d.getInt("npc"), d.getInt("expired"))
                .getString(), w - 4), x + 2, yy + 2, PanelKit.MUTED, false);
        yy += 14;
        if (open.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.bounty.none"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            yy += 20;
        }
        for (int i = 0; i < open.size(); i++, yy += 26) {
            if (yy + 24 < top || yy > bottom) continue;
            CompoundTag b = open.getCompound(i);
            PanelKit.card(ctx, x, yy, w, 24, 0x66FFD34D);
            ItemStack st = CardsClientKit.card(b.getString("card"));
            if (!st.isEmpty()) ctx.renderItem(st, x + 3, yy + 4);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(b.getString("name"), w - 100), x + 22, yy + 3, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.bounty.row", CardsClientKit.grade(b.getInt("grade")), PanelKit.money(b.getLong("reward")), b.getInt("left"),
                    CardsClientKit.pct(b.getDouble("npc"))), x + 22, yy + 14, w - 100, PanelKit.SOFT);
            int id = b.getInt("id");
            PanelKit.confirmButton(ctx, sink, arm, "cancel" + id, x + w - 72, yy + 4, 68, 16, Component.translatable("tcgshop.bounty.cancel"), mx, my, true, 0xFF8A3A3A,
                    top, bottom, () -> PanelKit.act(SYS, "cancel", a -> a.putInt("id", id)));
        }
        return yy + (int) scroll - top;
    }
}
