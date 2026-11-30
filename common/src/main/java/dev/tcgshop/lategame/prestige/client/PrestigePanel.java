package dev.tcgshop.lategame.prestige.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.prestige.Prestige;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 5) Empire app panel «Prestige» (server: lategame.prestige.Prestige): current rank and bonus, the empire
 * value against the requirement, what the sale pays and costs, what is lost and kept, and the «Sell my empire» button
 * (second click confirms).
 */
public final class PrestigePanel implements EmpirePanel {
    private static final String SYS = "prestige";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int lvl = d.getInt("lvl"), max = d.getInt("max");
        long value = d.getLong("value"), need = d.getLong("need"), fee = d.getLong("fee"), sale = d.getLong("sale"), wallet = d.getLong("wallet");
        double bonus = d.getDouble("bonus");
        int bottom = y + h - 22;
        ctx.enableScissor(x, y, x + w, bottom);
        int yy = y - (int) scroll;
        Component rank = lvl <= 0 ? Component.translatable("tcgshop.prestige.none")
                : Component.literal("✦" + lvl + " ").append(Component.translatable("tcgshop.prestige.rank." + Math.min(lvl, Prestige.RANK_NAMES)));
        ctx.drawString(PanelKit.font(), rank.copy().withStyle(ChatFormatting.BOLD), x + 2, yy + 2, 0xFFC98BFF, true);
        yy += 13;
        PanelKit.kv(ctx, Component.translatable("tcgshop.prestige.bonus_now"), PanelKit.pct(lvl * bonus), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 12;
        if (lvl >= max) {
            yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.prestige.maxed"), x + 2, yy, w - 4, PanelKit.GOLD, Integer.MAX_VALUE) + 4;
        } else {
            PanelKit.kv(ctx, Component.translatable("tcgshop.prestige.value"), PanelKit.money(value) + " / " + PanelKit.money(need), x + 2, yy, w - 4,
                    value >= need ? PanelKit.GOOD : PanelKit.WARN);
            yy += 11;
            Ui.progress(ctx, x + 2, yy, w - 4, 5, need <= 0 ? 1 : (float) Math.min(1, value / (double) need), 0xFFC98BFF);
            yy += 9;
            PanelKit.kv(ctx, Component.translatable("tcgshop.prestige.sale"), PanelKit.money(sale), x + 2, yy, w - 4, PanelKit.GOOD);
            yy += 11;
            PanelKit.kv(ctx, Component.translatable("tcgshop.prestige.fee"), PanelKit.money(fee), x + 2, yy, w - 4, PanelKit.BAD);
            yy += 11;
            PanelKit.kv(ctx, Component.translatable("tcgshop.prestige.next"), "✦" + (lvl + 1) + " · " + PanelKit.pct((lvl + 1) * bonus), x + 2, yy, w - 4, 0xFFC98BFF);
            yy += 14;
        }
        yy = PanelKit.wrap(ctx, Component.translatable("tcgshop.prestige.info", d.getInt("franchises"), d.getInt("contracts"), PanelKit.pct(bonus)),
                x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - y, bottom - y);
        if (lvl < max) {
            boolean can = value >= need && wallet + sale >= fee;
            PanelKit.confirmButton(ctx, sink, arm, "prestige", x, y + h - 18, w, 17, Component.translatable("tcgshop.prestige.button", lvl + 1), mx, my, can,
                    0xFF7A3FB8, y, y + h, () -> PanelKit.act(SYS, "prestige", t -> t.putLong("seen", fee)));
        }
    }
}
