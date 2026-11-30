package dev.tcgshop.lategame.misprint.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.cards.CardExtras;
import dev.tcgshop.lategame.cards.client.CardsClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C3b item 52) Empire app panel of the Premium packs (server: lategame.misprint.ErrorPacks). Tab «Packs»: every set
 * with its premium pack price and «x1» / «x5» buttons. Tab «Error cards»: the error chance per card and every error type
 * with its share, value multiplier range and fixed value, plus the player's totals.
 */
public final class ErrorPacksPanel implements EmpirePanel {
    private static final String SYS = "errorpacks";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab;
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        PanelKit.tabs(ctx, sink, x, y, w, new Component[]{Component.translatable("tcgshop.errorpacks.tab.packs"), Component.translatable("tcgshop.errorpacks.tab.errors")},
                tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 18, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        if (tab == 0) {
            Component intro = Component.translatable("tcgshop.errorpacks.intro", CardExtras.mult(d.getDouble("mult")), PanelKit.money(d.getLong("min")),
                    CardsClientKit.pct(d.getDouble("chance")));
            PanelKit.wrap(ctx, intro, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
            yy += PanelKit.wrapHeight(intro, w - 4) + 4;
            long wallet = d.getLong("wallet");
            ListTag sets = d.getList("sets", Tag.TAG_COMPOUND);
            int bw = Math.min(80, (w - 12) / 3);
            for (int i = 0; i < sets.size(); i++, yy += 30) {
                if (yy + 28 < top || yy > bottom) continue;
                CompoundTag s = sets.getCompound(i);
                String set = s.getString("set");
                long one = s.getLong("price");
                PanelKit.card(ctx, x, yy, w, 26, 0x66FF5A5A);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(s.getString("name"), w - 2 * bw - 16), x + 5, yy + 4, 0xFFFFFFFF, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.errorpacks.each", PanelKit.money(one)), x + 5, yy + 15, w - 2 * bw - 16, PanelKit.SOFT);
                for (int k = 0; k < 2; k++) {
                    int n = k == 0 ? 1 : 5;
                    long price = one * n;
                    PanelKit.payButton(ctx, sink, arm, set + n, x + w - (2 - k) * (bw + 3) - 1, yy + 5, bw, 16, Component.translatable("tcgshop.errorpacks.buy", n, PanelKit.money(price)),
                            price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", t -> {
                                t.putString("set", set);
                                t.putInt("n", n);
                                t.putLong("seen", price);
                            }));
                }
            }
        } else {
            String best = d.getString("bestName");
            Component stats = Component.translatable("tcgshop.errorpacks.stats", d.getInt("bought"), d.getInt("opened"), d.getInt("errors"),
                    best.isEmpty() ? "-" : best + " (" + PanelKit.money(d.getLong("best")) + ")");
            PanelKit.wrap(ctx, stats, x + 2, yy, w - 4, PanelKit.GOLD, Integer.MAX_VALUE);
            yy += PanelKit.wrapHeight(stats, w - 4) + 4;
            Component how = Component.translatable("tcgshop.errorpacks.how", CardsClientKit.pct(d.getDouble("chance")));
            PanelKit.wrap(ctx, how, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
            yy += PanelKit.wrapHeight(how, w - 4) + 4;
            ListTag types = d.getList("types", Tag.TAG_COMPOUND);
            for (int i = 0; i < types.size() && i < CardExtras.ERRORS.length; i++, yy += 30) {
                CompoundTag t = types.getCompound(i);
                String k = CardExtras.ERRORS[i];
                if (yy + 28 >= top && yy <= bottom) {
                    PanelKit.card(ctx, x, yy, w, 27, 0x55FF5A5A);
                    ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.misprint.type." + k), x + 5, yy + 3, CardExtras.ERROR_COLOR, false);
                    String share = CardsClientKit.pct(t.getDouble("share"));
                    ctx.drawString(PanelKit.font(), share, x + w - 5 - PanelKit.font().width(share), yy + 3, PanelKit.MUTED, false);
                    PanelKit.small(ctx, Component.translatable("tcgshop.errorpacks.type_row", CardExtras.mult(t.getDouble("lo")), CardExtras.mult(t.getDouble("hi")),
                            PanelKit.money(t.getLong("flat"))), x + 5, yy + 13, w - 10, PanelKit.SOFT);
                    PanelKit.small(ctx, Component.translatable("tcgshop.misprint.desc." + k), x + 5, yy + 20, w - 10, PanelKit.MUTED);
                }
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
