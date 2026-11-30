package dev.tcgshop.lategame.halloffame.client;

import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.PeakBlocks;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C4a item 18) Empire app panel of the Hall of Fame (server: lategame.halloffame.HallOfFame): how it works, your
 * statue (where it stands and whether it counts), and «Buy the statue» / «Replace the statue».
 */
public final class HallOfFamePanel implements EmpirePanel {
    private static final String SYS = "halloffame";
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.hof.info", d.getInt("rep")), x, yy, w);
        boolean has = d.contains("statue", Tag.TAG_COMPOUND);
        if (yy + 30 >= top && yy <= bottom) {
            Component line;
            boolean ok = false;
            if (has) {
                CompoundTag t = d.getCompound("statue");
                String dim = t.getString("dim");
                dim = dim.substring(dim.indexOf(':') + 1);
                ok = t.getBoolean("town");
                line = Component.translatable(ok ? "tcgshop.hof.st.town" : "tcgshop.hof.st.in_shop", t.getInt("x"), t.getInt("y"), t.getInt("z"), dim, d.getInt("rep"), d.getInt("shops"));
            } else if (d.getBoolean("carry")) line = Component.translatable("tcgshop.hof.st.carry");
            else line = Component.translatable(d.getInt("bought") > 0 ? "tcgshop.hof.st.lost" : "tcgshop.hof.st.none");
            PanelKit.card(ctx, x, yy, w, 28, ok ? 0xAAFFD34D : 0x553A3F5C);
            ctx.renderItem(new ItemStack(PeakBlocks.HOF_STATUE_ITEM), x + 4, yy + 6);
            PanelKit.wrap(ctx, line, x + 24, yy + 4, w - 28, ok ? PanelKit.GOOD : PanelKit.SOFT, yy + 26);
        }
        yy += 32;
        boolean canBuy = d.getInt("bought") == 0 || (!has && !d.getBoolean("carry"));
        long p = d.getLong("price");
        if (canBuy) {
            PanelKit.payButton(ctx, sink, arm, "buy", x, yy, w, 16, Component.translatable(d.getInt("bought") == 0 ? "tcgshop.hof.buy" : "tcgshop.hof.replace", PanelKit.money(p)),
                    p, mx, my, d.getLong("wallet") >= p, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", a -> a.putLong("seen", p)));
            yy += 20;
        }
        yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.hof.hint"), x + 2, yy + 2, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
