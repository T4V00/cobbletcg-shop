package dev.tcgshop.lategame.walloffame.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C3b item 44) Empire app panel of the Wall of Fame (server: lategame.walloffame.WallOfFame): how it works,
 * «Buy a frame», the totals and every frame you placed (position, slabs, value, whether it hangs in one of your shops).
 */
public final class WallOfFamePanel implements EmpirePanel {
    private static final String SYS = "walloffame";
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
        Component info = Component.translatable("tcgshop.wall.info", d.getInt("per"), d.getInt("max"));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4) + 3;
        long price = d.getLong("price");
        PanelKit.payButton(ctx, sink, arm, "buy", x, yy, w, 16, Component.translatable("tcgshop.wall.buy", PanelKit.money(price)), price, mx, my,
                d.getLong("wallet") >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", a -> a.putLong("seen", price)));
        yy += 20;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.wall.summary", d.getInt("bought"), l.size(), d.getInt("slabs"),
                PanelKit.money(d.getLong("value"))).getString(), w - 4), x + 2, yy + 2, PanelKit.GOLD, false);
        yy += 14;
        if (l.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.wall.none"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            yy += 22;
        }
        for (int i = 0; i < l.size(); i++, yy += 26) {
            if (yy + 24 < top || yy > bottom) continue;
            CompoundTag t = l.getCompound(i);
            boolean in = t.getBoolean("inShop");
            PanelKit.card(ctx, x, yy, w, 24, in ? 0xAAFFD34D : 0x55FF6B6B);
            String dim = t.getString("dim");
            dim = dim.substring(dim.indexOf(':') + 1);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.wall.row", t.getInt("x"), t.getInt("y"), t.getInt("z"), dim).getString(), w - 10),
                    x + 5, yy + 3, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable(in ? "tcgshop.wall.row_in" : "tcgshop.wall.row_out", t.getInt("n"), PanelKit.money(t.getLong("value"))),
                    x + 5, yy + 14, w - 10, in ? PanelKit.SOFT : PanelKit.WARN);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
