package dev.tcgshop.lategame.elite.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C4a item 13) Empire app panel of Elite staff (server: lategame.elite.EliteStaff): how it works, the shop picker
 * and one card per elite role (what it does, whether it works now and why not, hire / pay more days).
 */
public final class ElitePanel implements EmpirePanel {
    private static final String SYS = "elite";
    private static final ItemStack[] ICONS = {new ItemStack(Items.GOLD_INGOT), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.GOLDEN_SHOVEL)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.elite.info", d.getInt("days"), d.getInt("maxDays")), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long now = PeakClientKit.now(d);
            long[] hire = d.getLongArray("hire"), ext = d.getLongArray("ext"), wage = d.getLongArray("wage"), until = s.getLongArray("until");
            int[] staff = s.getIntArray("staff");
            int hired = s.getInt("hired");
            long wallet = d.getLong("wallet");
            for (int r = 0; r < 3; r++) {
                Component eff = switch (r) {
                    case 0 -> Component.translatable("tcgshop.elite.eff.0", Math.round((1 - d.getDouble("svc")) * 100) + "%", Math.round(d.getDouble("tip") * 100) + "%");
                    case 1 -> Component.translatable("tcgshop.elite.eff.1", Math.round((1 - d.getDouble("thief")) * 100) + "%");
                    default -> Component.translatable("tcgshop.elite.eff.2", Math.round((1 - d.getDouble("clean")) * 100) + "%",
                            Math.round((d.getDouble("speed") - 1) * 100) + "%", d.getInt("pass"));
                };
                int effH = PanelKit.wrapHeight(eff, w - 30);
                int ch = 34 + effH + 18;
                if (yy + ch >= top && yy <= bottom) {
                    boolean isHired = (hired & (1 << r)) != 0;
                    long u = r < until.length ? until[r] : 0;
                    boolean hasStaff = r < staff.length && staff[r] != 0;
                    Component left = PeakClientKit.left(now, u);
                    boolean works = isHired && left != null && hasStaff;
                    PanelKit.card(ctx, x, yy, w, ch, works ? 0xAAFFD34D : 0x553A3F5C);
                    ctx.renderItem(ICONS[r], x + 4, yy + 4);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.elite.role." + r).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                    PanelKit.small(ctx, Component.translatable("tcgshop.elite.wage", PanelKit.money(r < wage.length ? wage[r] : 0)), x + 24, yy + 14, w - 30, PanelKit.MUTED);
                    PanelKit.wrap(ctx, eff, x + 24, yy + 22, w - 30, PanelKit.SOFT, Integer.MAX_VALUE);
                    int sy = yy + 22 + effH;
                    Component status = !isHired ? Component.translatable("tcgshop.elite.st.none")
                            : left == null ? Component.translatable("tcgshop.elite.st.unpaid")
                            : !hasStaff ? Component.translatable("tcgshop.elite.st.no_staff." + r, left)
                            : Component.translatable("tcgshop.elite.st.works", left);
                    PanelKit.small(ctx, status, x + 24, sy + 1, w - 30, works ? PanelKit.GOOD : isHired ? PanelKit.WARN : PanelKit.MUTED);
                    int role = r;
                    if (!isHired) {
                        long price = r < hire.length ? hire[r] : 0;
                        PanelKit.payButton(ctx, sink, arm, "hire" + r, x + 4, sy + 10, w - 8, 15,
                                Component.translatable("tcgshop.elite.hire", PanelKit.money(price)), price, mx, my, wallet >= price && hasStaff, PanelKit.ACCENT, top, bottom,
                                () -> PanelKit.act(SYS, "hire", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("role", role); a.putLong("seen", price); }));
                    } else {
                        long price = r < ext.length ? ext[r] : 0;
                        PanelKit.payButton(ctx, sink, arm, "ext" + r, x + 4, sy + 10, w - 8, 15,
                                Component.translatable("tcgshop.elite.extend", d.getInt("days"), PanelKit.money(price)), price, mx, my, wallet >= price, PanelKit.GREEN, top, bottom,
                                () -> PanelKit.act(SYS, "extend", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("role", role); a.putLong("seen", price); }));
                    }
                }
                yy += ch + 4;
            }
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
