package dev.tcgshop.lategame.giantcards.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C4a item 40) Empire app panel of Giant card statues (server: lategame.giantcards.GiantCards): how it works,
 * «Buy a pedestal», the totals and every pedestal you placed (position, grade of its slab, value, reputation, whether it
 * stands in one of your shops).
 */
public final class GiantCardsPanel implements EmpirePanel {
    private static final String SYS = "giantcards";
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
        int[] rep = d.getIntArray("rep");
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.giant.info", rep.length > 0 ? rep[0] : 0, rep.length > 1 ? rep[1] : 0, rep.length > 2 ? rep[2] : 0,
                d.getInt("max"), d.getInt("points")), x, yy, w);
        long price = d.getLong("price");
        PanelKit.payButton(ctx, sink, arm, "buy", x, yy, w, 16, Component.translatable("tcgshop.giant.buy", PanelKit.money(price)), price, mx, my,
                d.getLong("wallet") >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", a -> a.putLong("seen", price)));
        yy += 20;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.giant.summary", d.getInt("bought"), l.size(), PanelKit.money(d.getLong("value"))).getString(),
                w - 4), x + 2, yy + 2, PanelKit.GOLD, false);
        yy += 14;
        if (l.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.giant.none"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            yy += 22;
        }
        for (int i = 0; i < l.size(); i++, yy += 26) {
            if (yy + 24 < top || yy > bottom) continue;
            CompoundTag t = l.getCompound(i);
            boolean in = t.getBoolean("inShop");
            int g = t.getInt("grade");
            PanelKit.card(ctx, x, yy, w, 24, in && g > 0 ? 0xAAFFD34D : 0x55FF6B6B);
            String dim = t.getString("dim");
            dim = dim.substring(dim.indexOf(':') + 1);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.giant.row", t.getInt("x"), t.getInt("y"), t.getInt("z"), dim).getString(), w - 10),
                    x + 5, yy + 3, 0xFFFFFFFF, false);
            Component sub = g <= 0 ? Component.translatable("tcgshop.giant.row_empty")
                    : Component.translatable(in ? "tcgshop.giant.row_in" : "tcgshop.giant.row_out", dev.tcgshop.grading.Grading.format(g), PanelKit.money(t.getLong("value")),
                    t.getInt("rep"));
            PanelKit.small(ctx, sub, x + 5, yy + 14, w - 10, in && g > 0 ? PanelKit.SOFT : PanelKit.WARN);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
