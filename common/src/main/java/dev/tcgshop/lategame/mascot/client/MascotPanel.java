package dev.tcgshop.lategame.mascot.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C6 item 65) Empire app panel of shop mascots (server: lategame.mascot.Mascots): how it works, the shop picker,
 * the shop's mascot with its care time (pay care, release) and the eight mascots with the customers they attract (from
 * the server's mascotWeights), the arrival bonus and the adoption price.
 */
public final class MascotPanel implements EmpirePanel {
    private static final String SYS = "mascots";
    private static final String[] TYPES = {"regular", "picky", "whale", "thief", "haggler", "seller", "trader"};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    /** "Whales x1.6, thieves x1.2" from the hundredths of each type (types at x1 are left out). */
    static Component effects(long[] w, long arr) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        boolean any = false;
        for (int i = 0; i < w.length && i < TYPES.length; i++) {
            if (w[i] == 100) continue;
            if (any) out.append(", ");
            out.append(Component.translatable("tcgshop.mascot.type." + TYPES[i])).append(" " + CompeteClientKit.mult(w[i]));
            any = true;
        }
        if (arr != 100) {
            if (any) out.append(", ");
            out.append(Component.translatable("tcgshop.mascot.arrivals", CompeteClientKit.mult(arr)));
        }
        return out;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        yy += PeakClientKit.info(ctx, Component.translatable(d.getBoolean("spawn") ? "tcgshop.mascot.info" : "tcgshop.mascot.info_nomon", d.getInt("days"), d.getInt("maxDays")),
                x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        long wallet = d.getLong("wallet"), now = PeakClientKit.now(d);
        long[] price = d.getLongArray("price"), care = d.getLongArray("care"), arr = d.getLongArray("arr");
        ListTag weights = d.getList("weights", Tag.TAG_LONG_ARRAY);
        if (s != null) {
            int m = s.getInt("m");
            Component left = m >= 0 ? PeakClientKit.left(now, s.getLong("until")) : null;
            if (m >= 0) {
                yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.mascot.current", Component.translatable("tcgshop.mascot.name." + m)), x, yy, w);
                yy = CompeteClientKit.text(ctx, left != null ? Component.translatable("tcgshop.mascot.cared_for", left) : Component.translatable("tcgshop.mascot.hungry"), x, yy, w,
                        left != null ? PanelKit.GOOD : PanelKit.BAD);
                long cp = m < care.length ? care[m] : 0;
                int bw = (w - 6) / 2;
                PanelKit.payButton(ctx, sink, arm, "care", x + 2, yy, bw, 14, Component.translatable("tcgshop.mascot.care", PanelKit.money(cp), d.getInt("days")), cp, mx, my,
                        wallet >= cp, PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "care", a -> { a.putUUID("zone", s.getUUID("id")); a.putLong("seen", cp); }));
                PanelKit.confirmButton(ctx, sink, arm, "rel", x + 4 + bw, yy, bw, 14, Component.translatable("tcgshop.mascot.release"), mx, my, true, 0xFF8A3A3A, top, bottom,
                        () -> PanelKit.act(SYS, "release", a -> a.putUUID("zone", s.getUUID("id"))));
                yy += 18;
            }
            for (int i = 0; i < 8 && i < price.length; i++) {
                if (yy + 46 >= top && yy <= bottom) {
                    PanelKit.card(ctx, x, yy, w, 42, i == m ? PanelKit.GOLD : 0x55B36BFF);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.mascot.name." + i).getString(), w - 10), x + 6, yy + 4, PanelKit.GOLD, false);
                    long[] ww = i < weights.size() && weights.get(i) instanceof LongArrayTag la ? la.getAsLongArray() : new long[0];
                    PanelKit.small(ctx, effects(ww, i < arr.length ? arr[i] : 100), x + 6, yy + 14, w - 12, PanelKit.TEXT);
                    long p = price[i];
                    int idx = i;
                    PanelKit.payButton(ctx, sink, arm, "ad" + i, x + 4, yy + 24, w - 8, 14, Component.translatable(i == m ? "tcgshop.mascot.readopt" : "tcgshop.mascot.adopt",
                            PanelKit.money(p)), p, mx, my, wallet >= p, PanelKit.ACCENT, top, bottom,
                            () -> PanelKit.act(SYS, "adopt", a -> { a.putUUID("zone", s.getUUID("id")); a.putInt("m", idx); a.putLong("seen", p); }));
                }
                yy += 46;
            }
        } else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
