package dev.tcgshop.lategame.charity.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.life.client.LifeClientKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C6 item 27) Empire app panel of charity foundations (server: lategame.charity.Foundations): how it works, your
 * philanthropy rank with the progress to the next one, the reputation it gives, the title switch and aura picker, and
 * the five foundations with what you gave each and the donation buttons.
 */
public final class CharityPanel implements EmpirePanel {
    private static final String SYS = "charity";
    private static final ItemStack[] ICONS = {new ItemStack(Items.BOOKSHELF), new ItemStack(Items.HAY_BLOCK), new ItemStack(Items.RED_BED),
            new ItemStack(Items.WRITABLE_BOOK), new ItemStack(Items.BRICKS)};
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
        long wallet = d.getLong("wallet"), total = d.getLong("total");
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.charity.info", PanelKit.money(d.getLong("goal")), d.getInt("patronRep")), x, yy, w);
        int rank = d.getInt("rank");
        long[] ranks = d.getLongArray("ranks");
        int[] rankRep = d.getIntArray("rankRep");
        yy = CompeteClientKit.header(ctx, rank > 0 ? Component.translatable("tcgshop.charity.rank_now", Component.translatable("tcgshop.charity.rank." + (rank - 1)))
                : Component.translatable("tcgshop.charity.rank_none"), x, yy, w);
        if (rank < ranks.length) {
            long need = ranks[rank], from = rank > 0 ? ranks[rank - 1] : 0;
            yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.charity.next", Component.translatable("tcgshop.charity.rank." + rank),
                    rank < rankRep.length ? rankRep[rank] : 0), PanelKit.money(total) + " / " + PanelKit.money(need),
                    (float) ((total - from) / (double) Math.max(1, need - from)), x, yy, w, PanelKit.PURPLE);
        } else yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.charity.max", PanelKit.money(total)), x, yy, w, PanelKit.GOLD);
        PanelKit.kv(ctx, Component.translatable("tcgshop.charity.rep"), "+" + d.getInt("rep"), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 13;
        if (rank > 0) {
            PanelKit.button(ctx, sink, x + 2, yy, w - 4, 14, Component.translatable(d.getBoolean("show") ? "tcgshop.charity.title_on" : "tcgshop.charity.title_off"), mx, my, true,
                    d.getBoolean("show") ? PanelKit.GREEN : 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "show", a -> a.putBoolean("on", !d.getBoolean("show"))));
            yy += 17;
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.charity.aura"), x + 2, yy + 3, PanelKit.MUTED, false);
            yy += 13;
            int aura = d.getInt("aura"), n = rank + 1, bw = (w - 4 - (n - 1) * 2) / n;
            for (int i = -1; i < rank; i++) {
                int v = i;
                PanelKit.button(ctx, sink, x + 2 + (i + 1) * (bw + 2), yy, bw, 14, Component.translatable("tcgshop.charity.aura." + (i + 1)), mx, my, true,
                        aura == i ? PanelKit.ACCENT : 0xFF2E3350, top, bottom, () -> PanelKit.act(SYS, "aura", a -> a.putInt("v", v)));
            }
            yy += 18;
        }
        long[] per = d.getLongArray("f"), amounts = d.getLongArray("amounts");
        long goal = d.getLong("goal");
        for (int i = 0; i < 5; i++) {
            if (yy + 54 >= top && yy <= bottom) {
                boolean patron = i < per.length && per[i] >= goal;
                PanelKit.card(ctx, x, yy, w, 50, patron ? PanelKit.GOLD : 0x55B36BFF);
                ctx.renderItem(ICONS[i], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.charity.f." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.charity.fdesc." + i), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                PanelKit.small(ctx, Component.translatable(patron ? "tcgshop.charity.given_patron" : "tcgshop.charity.given", PanelKit.money(i < per.length ? per[i] : 0)),
                        x + 24, yy + 22, w - 28, patron ? PanelKit.GOLD : PanelKit.TEXT);
                int f = i;
                LifeClientKit.moneyRow(ctx, sink, arm, "g" + i, amounts, x + 4, yy + 32, w - 8, mx, my, wallet, true, top, bottom,
                        a -> PanelKit.act(SYS, "give", t -> { t.putInt("f", f); t.putLong("amount", a); }));
            }
            yy += 54;
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
