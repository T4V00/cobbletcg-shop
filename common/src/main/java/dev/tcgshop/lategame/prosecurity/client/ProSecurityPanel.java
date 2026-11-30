package dev.tcgshop.lategame.prosecurity.client;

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
 * 1.3 (C4a item 15) Empire app panel of Pro security (server: lategame.prosecurity.ProSecurity): the shop picker and
 * one card per piece of equipment (cameras 1-3, laser grid, armoured vault) plus the theft insurance with its claims
 * till.
 */
public final class ProSecurityPanel implements EmpirePanel {
    private static final String SYS = "prosecurity";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    private interface Row {
        void draw(int yy);
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.prosec.info"), x, yy, w);
        long dormant = d.getLong("dormantClaims");
        if (dormant > 0) { // claims of closed-down shops, which the picker does not list
            if (yy + 22 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 20, 0xAAFFD34D);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.prosec.dormant_claims", PanelKit.money(dormant)).getString(), w - 74), x + 5, yy + 6, PanelKit.GOLD, false);
                PanelKit.button(ctx, sink, x + w - 64, yy + 3, 60, 15, Component.translatable("tcgshop.prosec.collect"), mx, my, true, PanelKit.GREEN, top, bottom,
                        () -> PanelKit.act(SYS, "collect_dormant", a -> {}));
            }
            yy += 24;
        }
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) {
            long wallet = d.getLong("wallet");
            long now = PeakClientKit.now(d);
            if (!s.getBoolean("guard")) yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.prosec.no_guard"), x + 2, yy, w - 4, PanelKit.WARN, Integer.MAX_VALUE) + 2;
            // cameras
            int cam = s.getInt("cam");
            long[] cp = d.getLongArray("camPrice");
            yy = row(ctx, x, yy, w, top, bottom, new ItemStack(Items.OBSERVER), Component.translatable("tcgshop.prosec.cameras", cam),
                    Component.translatable("tcgshop.prosec.cameras_eff", d.getInt("camThief") + "%", d.getInt("camSpot") + "%"), cam > 0, yy0 -> {
                        if (cam >= 3 || cam >= cp.length) {
                            PanelKit.small(ctx, Component.translatable("tcgshop.prosec.max"), x + 6, yy0 + 3, w - 12, PanelKit.GOOD);
                            return;
                        }
                        long price = cp[cam];
                        PanelKit.payButton(ctx, sink, arm, "cam", x + 4, yy0, w - 8, 15, Component.translatable("tcgshop.prosec.buy_camera", cam + 1, PanelKit.money(price)),
                                price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom, () -> send(s, "camera", price));
                    });
            boolean las = s.getBoolean("las");
            long lp = d.getLong("laserPrice");
            yy = row(ctx, x, yy, w, top, bottom, new ItemStack(Items.REDSTONE_TORCH), Component.translatable("tcgshop.prosec.lasers"),
                    Component.translatable("tcgshop.prosec.lasers_eff", d.getInt("laserSlip") + "%"), las, yy0 -> {
                        if (las) PanelKit.small(ctx, Component.translatable("tcgshop.prosec.installed"), x + 6, yy0 + 3, w - 12, PanelKit.GOOD);
                        else PanelKit.payButton(ctx, sink, arm, "las", x + 4, yy0, w - 8, 15, Component.translatable("tcgshop.prosec.install", PanelKit.money(lp)),
                                lp, mx, my, wallet >= lp, PanelKit.ACCENT, top, bottom, () -> send(s, "laser", lp));
                    });
            boolean vau = s.getBoolean("vau");
            long vp = d.getLong("vaultPrice");
            yy = row(ctx, x, yy, w, top, bottom, new ItemStack(Items.IRON_DOOR), Component.translatable("tcgshop.prosec.vault"),
                    Component.translatable("tcgshop.prosec.vault_eff", d.getInt("vaultExtra") + "%"), vau, yy0 -> {
                        if (vau) PanelKit.small(ctx, Component.translatable("tcgshop.prosec.installed"), x + 6, yy0 + 3, w - 12, PanelKit.GOOD);
                        else PanelKit.payButton(ctx, sink, arm, "vau", x + 4, yy0, w - 8, 15, Component.translatable("tcgshop.prosec.install", PanelKit.money(vp)),
                                vp, mx, my, wallet >= vp, PanelKit.ACCENT, top, bottom, () -> send(s, "vault", vp));
                    });
            Component left = PeakClientKit.left(now, s.getLong("ins"));
            long prem = s.getLong("premium");
            yy = row(ctx, x, yy, w, top, bottom, new ItemStack(Items.WRITABLE_BOOK),
                    left == null ? Component.translatable("tcgshop.prosec.insurance_off") : Component.translatable("tcgshop.prosec.insurance_on", left),
                    Component.translatable("tcgshop.prosec.insurance_eff", d.getInt("insCover") + "%", PanelKit.money(prem), d.getInt("insDays"),
                            PanelKit.money(s.getLong("stock")), d.getInt("insMax")), left != null,
                    yy0 -> PanelKit.payButton(ctx, sink, arm, "ins", x + 4, yy0, w - 8, 15, Component.translatable("tcgshop.prosec.insure", d.getInt("insDays"), PanelKit.money(prem)),
                            prem, mx, my, wallet >= prem, PanelKit.GREEN, top, bottom, () -> send(s, "insure", prem)));
            long claims = s.getLong("claims");
            if (yy + 30 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 28, claims > 0 ? 0xAAFFD34D : 0x553A3F5C);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.prosec.claims", PanelKit.money(claims)).getString(), w - 10), x + 5, yy + 3, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.prosec.claims_total", PanelKit.money(s.getLong("claimsTotal"))), x + 5, yy + 15, w / 2, PanelKit.MUTED);
                PanelKit.button(ctx, sink, x + w - 64, yy + 7, 60, 15, Component.translatable("tcgshop.prosec.collect"), mx, my, claims > 0, PanelKit.GREEN, top, bottom,
                        () -> PanelKit.act(SYS, "collect", a -> a.putUUID("zone", s.getUUID("id"))));
            }
            yy += 32;
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private static void send(CompoundTag s, String op, long price) {
        PanelKit.act(SYS, op, a -> { a.putUUID("zone", s.getUUID("id")); a.putLong("seen", price); });
    }

    /** One equipment card: icon, title, wrapped effect text and the action row; returns the y below it. */
    private static int row(GuiGraphics ctx, int x, int yy, int w, int top, int bottom, ItemStack icon, Component title, Component eff, boolean on, Row action) {
        int effH = PanelKit.wrapHeight(eff, w - 30);
        int ch = 16 + effH + 20;
        if (yy + ch >= top && yy <= bottom) {
            PanelKit.card(ctx, x, yy, w, ch, on ? 0xAA6BE07B : 0x553A3F5C);
            ctx.renderItem(icon, x + 4, yy + 4);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(title.getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
            PanelKit.wrap(ctx, eff, x + 24, yy + 15, w - 30, PanelKit.SOFT, Integer.MAX_VALUE);
            action.draw(yy + 16 + effH);
        }
        return yy + ch + 4;
    }
}
