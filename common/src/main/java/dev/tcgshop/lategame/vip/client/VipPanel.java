package dev.tcgshop.lategame.vip.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C4a item 17) Empire app panel of the VIP lounge (server: lategame.vip.VipLounge): how it works, the shop picker,
 * whether that shop's lounge works now (and why not), build / pay upkeep / buy a sofa.
 */
public final class VipPanel implements EmpirePanel {
    private static final String SYS = "viplounge";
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.vip.info", d.getInt("arr") + "%", d.getInt("browse"), d.getInt("ceil") + "%", d.getInt("tip") + "%",
                d.getInt("tipPct") + "%", d.getInt("days"), d.getInt("maxDays"), PanelKit.money(d.getLong("daily"))), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long wallet = d.getLong("wallet");
            long now = PeakClientKit.now(d);
            boolean built = s.getBoolean("built");
            Component left = PeakClientKit.left(now, s.getLong("until"));
            int sofas = s.getInt("sofas");
            Component status = !built ? Component.translatable("tcgshop.vip.st.none")
                    : left == null ? Component.translatable("tcgshop.vip.st.unpaid")
                    : sofas <= 0 ? Component.translatable("tcgshop.vip.st.no_sofa", left)
                    : Component.translatable("tcgshop.vip.st.works", left, sofas);
            boolean works = built && left != null && sofas > 0;
            if (yy + 30 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 26, works ? 0xAAFFD34D : 0x553A3F5C);
                ctx.renderItem(new ItemStack(PeakBlocks.VIP_SOFA_ITEM), x + 4, yy + 5);
                PanelKit.wrap(ctx, status, x + 24, yy + 4, w - 28, works ? PanelKit.GOOD : built ? PanelKit.WARN : PanelKit.MUTED, yy + 24);
            }
            yy += 30;
            if (!built) {
                long p = d.getLong("build");
                PanelKit.payButton(ctx, sink, arm, "build", x, yy, w, 16, Component.translatable("tcgshop.vip.build", PanelKit.money(p)), p, mx, my, wallet >= p,
                        PanelKit.ACCENT, top, bottom, () -> send(s, "build", p));
                yy += 20;
            } else {
                long p = d.getLong("upkeep");
                PanelKit.payButton(ctx, sink, arm, "upkeep", x, yy, w, 16, Component.translatable("tcgshop.vip.upkeep", d.getInt("days"), PanelKit.money(p)), p, mx, my,
                        wallet >= p, PanelKit.GREEN, top, bottom, () -> send(s, "upkeep", p));
                yy += 20;
                long sp = d.getLong("sofa");
                PanelKit.payButton(ctx, sink, arm, "sofa", x, yy, w, 16, Component.translatable("tcgshop.vip.sofa", PanelKit.money(sp)), sp, mx, my, wallet >= sp,
                        PanelKit.ACCENT, top, bottom, () -> send(s, "sofa", sp));
                yy += 20;
            }
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.vip.hint").getString(), w - 4), x + 2, yy + 2, PanelKit.MUTED, false);
            yy += 14;
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private static void send(CompoundTag s, String op, long price) {
        PanelKit.act(SYS, op, a -> { a.putUUID("zone", s.getUUID("id")); a.putLong("seen", price); });
    }
}
