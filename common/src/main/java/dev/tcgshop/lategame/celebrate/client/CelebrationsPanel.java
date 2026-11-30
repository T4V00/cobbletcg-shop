package dev.tcgshop.lategame.celebrate.client;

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
 * 1.3 (C4a item 45) Empire app panel of Celebrations (server: lategame.celebrate.Celebrations): how it works, one card
 * per show (charges, rockets, buzz, buy a charge, launch now) and the automatic shows for god packs and milestones.
 */
public final class CelebrationsPanel implements EmpirePanel {
    private static final String SYS = "celebrations";
    private static final ItemStack[] ICONS = {new ItemStack(Items.FIREWORK_STAR), new ItemStack(Items.FIREWORK_ROCKET), new ItemStack(Items.NETHER_STAR)};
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
        int ann = d.getInt("announce");
        yy += PeakClientKit.info(ctx, ann >= 3 ? Component.translatable("tcgshop.celebrate.info_never")
                : Component.translatable("tcgshop.celebrate.info", Component.translatable("tcgshop.celebrate.show." + Math.max(0, ann))), x, yy, w);
        int[] ch = d.getIntArray("ch"), rockets = d.getIntArray("rockets"), secs = d.getIntArray("secs"), buzz = d.getIntArray("buzz"), bh = d.getIntArray("buzzHours");
        long[] price = d.getLongArray("price");
        long wallet = d.getLong("wallet");
        boolean running = d.getBoolean("running");
        int max = d.getInt("max");
        for (int i = 0; i < 3 && i < price.length; i++) {
            int n = i < ch.length ? ch[i] : 0;
            if (yy + 44 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 42, n > 0 ? 0xAAB36BFF : 0x553A3F5C);
                ctx.renderItem(ICONS[i], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.celebrate.card", Component.translatable("tcgshop.celebrate.show." + i), n).getString(), w - 30),
                        x + 24, yy + 4, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.celebrate.row", i < rockets.length ? rockets[i] : 0, i < secs.length ? secs[i] : 0,
                        (i < buzz.length ? buzz[i] : 0) + "%", i < bh.length ? bh[i] : 0), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                long p = price[i];
                int show = i;
                int bw = (w - 12) / 2;
                PanelKit.payButton(ctx, sink, arm, "buy" + i, x + 4, yy + 24, bw, 15, Component.translatable("tcgshop.celebrate.buy", PanelKit.money(p)), p, mx, my,
                        wallet >= p && n < max, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", a -> { a.putInt("show", show); a.putLong("seen", p); }));
                PanelKit.confirmButton(ctx, sink, arm, "launch" + i, x + 8 + bw, yy + 24, bw, 15, Component.translatable("tcgshop.celebrate.launch"), mx, my,
                        n > 0 && !running, PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "launch", a -> a.putInt("show", show)));
            }
            yy += 46;
        }
        yy = auto(ctx, sink, x, yy, w, mx, my, top, bottom, "auto_god", "tcgshop.celebrate.auto_god", d.getInt("ag"));
        yy = auto(ctx, sink, x, yy, w, mx, my, top, bottom, "auto_mile", "tcgshop.celebrate.auto_mile", d.getInt("am"));
        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.celebrate.launched", d.getInt("n")).getString(), w - 4), x + 2, yy + 2, PanelKit.MUTED, false);
        yy += 14;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    /** "On a god pack: [None] [Sparkle] [Grand] [Legendary]". */
    private static int auto(GuiGraphics ctx, UpgradesPanel.Sink sink, int x, int yy, int w, int mx, int my, int top, int bottom, String op, String label, int sel) {
        if (yy + 12 >= top && yy <= bottom) ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable(label).getString(), w - 4), x + 2, yy + 1, PanelKit.TEXT, false);
        yy += 12;
        int bw = (w - 9) / 4;
        for (int i = -1; i < 3; i++) {
            int bx = x + (i + 1) * (bw + 3);
            int show = i;
            Component l = i < 0 ? Component.translatable("tcgshop.celebrate.auto_none") : Component.translatable("tcgshop.celebrate.short." + i);
            PanelKit.button(ctx, sink, bx, yy, bw, 15, l, mx, my, sel != i, sel == i ? PanelKit.PURPLE : 0xFF3A3F5C, top, bottom,
                    () -> PanelKit.act(SYS, op, a -> a.putInt("show", show)));
        }
        return yy + 19;
    }
}
