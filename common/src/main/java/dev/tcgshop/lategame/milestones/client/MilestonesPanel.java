package dev.tcgshop.lategame.milestones.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.milestones.MilestoneItems;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C2 item 71) Empire app panel «Trillionaire milestones» (server: lategame.milestones.Milestones): the three
 * milestones with their trophy, progress of your capital (log scale), the day each one was reached, «Replace trophy»
 * (once per milestone) and «Show / hide badge».
 */
public final class MilestonesPanel implements EmpirePanel {
    private static final String SYS = "milestones";
    private static final int[] COLORS = {0xFFFFD34D, 0xFF4EE2EC, 0xFFC98BFF};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int got = d.getInt("got");
        long[] caps = d.getLongArray("caps"), days = d.getLongArray("days"), replace = d.getLongArray("replace");
        long cap = Math.max(1, d.getLong("capital"));
        int re = d.getInt("re");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.milestone.capital", PanelKit.money(cap)), x + 2, y + 3, PanelKit.TEXT, false);
        PanelKit.button(ctx, sink, x + w - 96, y, 96, 14, Component.translatable(d.getBoolean("hide") ? "tcgshop.milestone.badge_show" : "tcgshop.milestone.badge_hide"),
                mx, my, got > 0, 0xFF3A3F5C, y, y + 14, () -> PanelKit.act(SYS, "badge", null));
        int top = y + 18, bottom = y + h, rh = 46;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        for (int i = 0; i < caps.length; i++, yy += rh) {
            boolean done = i < got;
            PanelKit.card(ctx, x, yy, w, rh - 4, done ? (COLORS[i] & 0x00FFFFFF) | 0xCC000000 : 0x553A3F5C);
            if (i < MilestoneItems.TROPHIES.size()) ctx.renderItem(new ItemStack(MilestoneItems.TROPHIES.get(i)), x + 5, yy + 5);
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.milestone.name." + i, PanelKit.money(caps[i])), x + 26, yy + 4, done ? COLORS[i] : 0xFFFFFFFF, true);
            Component sub = done && i < days.length ? Component.translatable("tcgshop.milestone.done_day", days[i]) : Component.translatable("tcgshop.milestone.reward." + i);
            PanelKit.small(ctx, sub, x + 26, yy + 15, w - 32, done ? PanelKit.GOOD : PanelKit.SOFT);
            float f = (float) Mth.clamp(Math.log10(cap) / Math.log10(Math.max(10, caps[i])), 0, 1);
            Ui.progress(ctx, x + 26, yy + 25, done ? w - 32 : w - 32, 4, done ? 1 : f, COLORS[i]);
            if (done) {
                int idx = i;
                long price = i < replace.length ? replace[i] : 0;
                boolean used = (re & (1 << i)) != 0;
                if (!used) PanelKit.payButton(ctx, sink, arm, "re" + i, x + w - 120, yy + 29, 116, 12, Component.translatable("tcgshop.milestone.replace",
                        PanelKit.money(price)), price, mx, my, true, PanelKit.ACCENT, top, bottom,
                        () -> PanelKit.act(SYS, "replace", t -> { t.putInt("t", idx); t.putLong("seen", price); }));
                else PanelKit.small(ctx, Component.translatable("tcgshop.milestone.replaced_tag"), x + w - 120, yy + 32, 116, PanelKit.MUTED);
            }
        }
        yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.milestone.info"), x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
