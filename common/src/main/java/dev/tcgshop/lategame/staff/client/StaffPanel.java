package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4b) base of the late-game staff panels of the Empire app: scrolling, the info text, the shop picker (every system
 * here is bought per shop) and small drawing helpers. A panel only draws its body for the chosen shop.
 */
abstract class StaffPanel implements EmpirePanel {
    protected final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
    private double scroll;

    /** System id (EmpireClient panel id and the EmpireSystem's id). */
    protected abstract String sys();

    /** The text at the top (how it works). */
    protected abstract Component info(CompoundTag d);

    /** Draws the chosen shop's part from y; returns the y below it. */
    protected abstract int body(Ctx c, CompoundTag s, int y);

    /** Everything a body needs to draw and add click areas. */
    protected static final class Ctx {
        final GuiGraphics g;
        final UpgradesPanel.Sink sink;
        final CompoundTag d;
        final int x, w, mx, my, top, bottom;
        final long now, wallet;

        Ctx(GuiGraphics g, UpgradesPanel.Sink sink, CompoundTag d, int x, int w, int mx, int my, int top, int bottom) {
            this.g = g;
            this.sink = sink;
            this.d = d;
            this.x = x;
            this.w = w;
            this.mx = mx;
            this.my = my;
            this.top = top;
            this.bottom = bottom;
            this.now = PeakClientKit.now(d);
            this.wallet = d.getLong("wallet");
        }

        boolean visible(int y, int h) {
            return y + h >= top && y <= bottom;
        }
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        yy += PeakClientKit.info(ctx, info(d), x, yy, w);
        CompoundTag s = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        if (s != null) yy = body(new Ctx(ctx, sink, d, x, w, mx, my, top, bottom), s, yy);
        else yy += 20;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    // ---------------------------------------------------------------- helpers

    /** A card with an icon, a gold title and wrapped lines under it; returns its height (drawn only when visible). */
    protected static int card(Ctx c, int y, @Nullable ItemStack icon, Component title, int outline, Component... lines) {
        int lw = c.w - 30, h = 16;
        for (Component l : lines) h += PanelKit.wrapHeight(l, lw);
        h += 4;
        if (c.visible(y, h)) {
            PanelKit.card(c.g, c.x, y, c.w, h, outline);
            if (icon != null) c.g.renderItem(icon, c.x + 4, y + 4);
            c.g.drawString(PanelKit.font(), Ui.ellipsis(title.getString(), lw), c.x + 24, y + 4, PanelKit.GOLD, false);
            int ly = y + 15;
            for (Component l : lines) ly = PanelKit.wrap(c.g, l, c.x + 24, ly, lw, PanelKit.SOFT, Integer.MAX_VALUE);
        }
        return h;
    }

    /** A wrapped status / stat line; returns its height. */
    protected static int line(Ctx c, int y, Component text, int color) {
        int h = PanelKit.wrapHeight(text, c.w - 8);
        if (c.visible(y, h)) PanelKit.wrap(c.g, text, c.x + 4, y, c.w - 8, color, Integer.MAX_VALUE);
        return h + 2;
    }

    /** A paying button (two clicks) for this system's op on the chosen shop; returns its height plus a gap. */
    protected int pay(Ctx c, int y, String key, Component label, long price, boolean enabled, int color, CompoundTag s, String op,
                      @Nullable java.util.function.Consumer<CompoundTag> fill) {
        PanelKit.payButton(c.g, c.sink, arm, key, c.x + 4, y, c.w - 8, 15, label, price, c.mx, c.my, enabled && c.wallet >= price, color, c.top, c.bottom,
                () -> PanelKit.act(sys(), op, a -> {
                    a.putUUID("zone", s.getUUID("id"));
                    a.putLong("seen", price);
                    if (fill != null) fill.accept(a);
                }));
        return 18;
    }

    /** A plain button (no payment) for this system's op on the chosen shop. */
    protected void plain(Ctx c, int x, int y, int w, Component label, boolean enabled, int color, CompoundTag s, String op,
                         @Nullable java.util.function.Consumer<CompoundTag> fill) {
        PanelKit.button(c.g, c.sink, x, y, w, 15, label, c.mx, c.my, enabled, color, c.top, c.bottom,
                () -> PanelKit.act(sys(), op, a -> {
                    a.putUUID("zone", s.getUUID("id"));
                    if (fill != null) fill.accept(a);
                }));
    }

    protected static String pct(double share) {
        return Math.round(share * 100) + "%";
    }

    /** "3d 4h" left, or the "not paid" text. */
    protected static Component left(Ctx c, long until) {
        Component l = PeakClientKit.left(c.now, until);
        return l == null ? Component.translatable("tcgshop.lstaff.unpaid") : l;
    }
}
