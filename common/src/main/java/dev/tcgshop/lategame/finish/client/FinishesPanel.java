package dev.tcgshop.lategame.finish.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.cards.CardExtras;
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
 * 1.3 (C3b item 43) Empire app panel of the Premium slab finishes (server: lategame.finish.SlabFinishes): the slab held
 * (its grade, value without a finish and now), then the three finishes with their multiplier, lowest grade, fee and the
 * slab's value after it, each with a paying button (second click).
 */
public final class FinishesPanel implements EmpirePanel {
    private static final String SYS = "finishes";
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
        boolean slab = d.getBoolean("slab");
        ItemStack held = CardsClientKit.item(d.getCompound("item"));
        PanelKit.card(ctx, x, yy, w, 34, slab ? 0xAAFFD34D : 0x553A6FD8);
        if (!held.isEmpty()) ctx.renderItem(held, x + 5, yy + 9);
        if (slab) {
            int g = d.getInt("grade"), cur = d.getInt("cur");
            ctx.drawString(PanelKit.font(), Ui.ellipsis(held.getHoverName().getString(), w - 30), x + 26, yy + 4, 0xFFFFFFFF, false);
            Component sub = Component.translatable("tcgshop.finish.held", Grading.format(g), PanelKit.money(d.getLong("base")), PanelKit.money(d.getLong("now")),
                    cur >= 0 ? Component.translatable("tcgshop.finish." + CardExtras.FINISHES[cur]) : Component.translatable("tcgshop.finish.none"));
            PanelKit.small(ctx, sub, x + 26, yy + 16, w - 30, PanelKit.SOFT);
            if (d.getInt("count") > 1) PanelKit.small(ctx, Component.translatable("tcgshop.finish.err.stack"), x + 26, yy + 25, w - 30, PanelKit.WARN);
        } else {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.finish.hold"), x + 26, yy + 6, w - 30, PanelKit.WARN, yy + 34);
        }
        PanelKit.button(ctx, sink, x + w - 18, yy + 2, 15, 12, Component.literal("↻"), mx, my, true, 0xFF3A3F5C, top, bottom,
                dev.tcgshop.lategame.empire.client.EmpireClient::request); // the slab held may have changed
        yy += 38;
        ListTag fl = d.getList("finishes", Tag.TAG_COMPOUND);
        long wallet = d.getLong("wallet");
        for (int f = 0; f < fl.size() && f < CardExtras.FINISHES.length; f++, yy += 40) {
            CompoundTag t = fl.getCompound(f);
            int col = CardExtras.FINISH_COLORS[f];
            PanelKit.card(ctx, x, yy, w, 36, col & 0xAAFFFFFF);
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.finish." + CardExtras.FINISHES[f]), x + 5, yy + 4, col, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.finish.row", CardExtras.mult(t.getDouble("mult")), Grading.format(t.getInt("min")),
                    PanelKit.money(t.getLong("feeBase")), Math.round(t.getDouble("feeShare") * 100) + "%"), x + 5, yy + 15, w - 110, PanelKit.SOFT);
            if (slab) {
                PanelKit.small(ctx, Component.translatable("tcgshop.finish.after", PanelKit.money(t.getLong("after"))), x + 5, yy + 25, w - 110, PanelKit.GOOD);
                long fee = t.getLong("fee");
                int ff = f, cert = d.getInt("cert");
                PanelKit.payButton(ctx, sink, arm, "f" + f + cert, x + w - 100, yy + 10, 96, 16, Component.translatable("tcgshop.finish.apply", PanelKit.money(fee)), fee, mx, my,
                        t.getBoolean("ok") && wallet >= fee, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "apply", a -> {
                            a.putInt("f", ff);
                            a.putInt("cert", cert);
                            a.putLong("seen", fee);
                        }));
            }
        }
        Component info = Component.translatable("tcgshop.finish.info", PanelKit.money(d.getLong("spent")));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
