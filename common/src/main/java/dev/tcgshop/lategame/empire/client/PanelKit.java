package dev.tcgshop.lategame.empire.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.RankingApp;
import dev.tcgshop.client.phone.UpgradesPanel;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2) drawing helpers shared by the Empire system panels: buttons that need a second click to pay, tabs, wrapped
 * text, label/value rows, scrolled lists with clipped click areas and the "emp_act" sender.
 */
public final class PanelKit {
    private PanelKit() {}

    public static final int GOLD = 0xFFFFD34D, MUTED = 0xFF9A9FB8, TEXT = 0xFFE4E8F4, SOFT = 0xFFB8BED6, GOOD = 0xFF6BE07B, BAD = 0xFFFF6B6B,
            WARN = 0xFFFF9F6B, PURPLE = 0xFF9B6BFF, ACCENT = 0xFF6A3FB8, GREEN = 0xFF2E8A4A, ARMED = 0xFFE0A030, CYAN = 0xFF4EE2EC;

    public static Font font() {
        return Minecraft.getInstance().font;
    }

    public static String money(long v) {
        return RankingApp.compact(v);
    }

    /** "Click again to pay" state of one panel: one armed key at a time, forgotten after 4 s. */
    public static final class Arm {
        @Nullable private String key;
        private double at;

        private static double now() {
            return System.nanoTime() / 1e9;
        }

        public boolean armed(String k) {
            if (key != null && now() - at > 4) key = null;
            return k.equals(key);
        }

        /** True = second click (run the action); false = now armed. */
        public boolean click(String k) {
            if (armed(k)) {
                key = null;
                return true;
            }
            key = k;
            at = now();
            return false;
        }
    }

    /** Sends a panel action of that system (EmpireSystem.handle gets "op" and the fields). */
    public static void act(String sys, String op, @Nullable Consumer<CompoundTag> fill) {
        CompoundTag t = new CompoundTag();
        t.putString("op", op);
        if (fill != null) fill.accept(t);
        EmpireClient.act(sys, t);
    }

    public static void button(GuiGraphics ctx, UpgradesPanel.Sink sink, int x, int y, int w, int h, Component label, int mx, int my,
                              boolean enabled, int color, int clipTop, int clipBottom, Runnable r) {
        Ui.button(ctx, x, y, w, h, label, mx, my, enabled, color);
        if (enabled) clipped(sink, x, y, w, h, clipTop, clipBottom, r);
    }

    /** A paying button: the first click arms it (label "Click again: <price>"), the second one runs the action. */
    public static void payButton(GuiGraphics ctx, UpgradesPanel.Sink sink, Arm arm, String key, int x, int y, int w, int h, Component label,
                                 long price, int mx, int my, boolean enabled, int color, int clipTop, int clipBottom, Runnable r) {
        boolean armed = enabled && arm.armed(key);
        Component l = armed ? Component.translatable("tcgshop.empire.kit.again", money(price)) : label;
        Ui.button(ctx, x, y, w, h, l, mx, my, enabled, armed ? ARMED : color);
        if (enabled) clipped(sink, x, y, w, h, clipTop, clipBottom, () -> { if (arm.click(key)) r.run(); });
    }

    /** A button that needs a second click (nothing paid: cancel, sell the empire...). */
    public static void confirmButton(GuiGraphics ctx, UpgradesPanel.Sink sink, Arm arm, String key, int x, int y, int w, int h, Component label,
                                     int mx, int my, boolean enabled, int color, int clipTop, int clipBottom, Runnable r) {
        boolean armed = enabled && arm.armed(key);
        Ui.button(ctx, x, y, w, h, armed ? Component.translatable("tcgshop.empire.kit.sure") : label, mx, my, enabled, armed ? ARMED : color);
        if (enabled) clipped(sink, x, y, w, h, clipTop, clipBottom, () -> { if (arm.click(key)) r.run(); });
    }

    /** Adds a click area cut to the visible band [top, bottom) (nothing when it is scrolled out). */
    public static void clipped(UpgradesPanel.Sink sink, int x, int y, int w, int h, int top, int bottom, Runnable r) {
        int y0 = Math.max(y, top), y1 = Math.min(y + h, bottom);
        if (y1 > y0 && w > 0) sink.add(x, y0, w, y1 - y0, r);
    }

    /** Tabs row (height 14): returns nothing, calls pick with the clicked index. */
    public static void tabs(GuiGraphics ctx, UpgradesPanel.Sink sink, int x, int y, int w, Component[] labels, int sel, int mx, int my, IntConsumer pick) {
        int n = labels.length, tw = (w - (n - 1) * 3) / n;
        for (int i = 0; i < n; i++) {
            int tx = x + i * (tw + 3);
            boolean on = i == sel, hover = Ui.in(mx, my, tx, y, tw, 14);
            Ui.rounded(ctx, tx, y, tw, 14, 4, on ? 0xFF4A3590 : hover ? 0xFF2E3350 : 0xFF22263A);
            if (on) Ui.roundedOutline(ctx, tx, y, tw, 14, 4, PURPLE);
            Ui.text(ctx, Component.literal(Ui.ellipsis(labels[i].getString(), tw - 6)), tx, y + 2, tw, 10, on ? 0xFFFFFFFF : SOFT, false);
            int idx = i;
            sink.add(tx, y, tw, 14, () -> pick.accept(idx));
            dev.tcgshop.client.gamepad.Hotspots.add(ctx, tx, y, tw, 14); // 2.3.0: controller snap target
        }
    }

    /** Wrapped text; returns the y below it (stops before maxY). */
    public static int wrap(GuiGraphics ctx, Component text, int x, int y, int w, int color, int maxY) {
        Font f = font();
        for (FormattedCharSequence l : f.split(text, Math.max(20, w))) {
            if (y + 9 > maxY) break;
            ctx.drawString(f, l, x, y, color, false);
            y += 10;
        }
        return y;
    }

    /** Wrapped text height (lines x 10). */
    public static int wrapHeight(Component text, int w) {
        return font().split(text, Math.max(20, w)).size() * 10;
    }

    /** Label on the left, value on the right. */
    public static void kv(GuiGraphics ctx, Component k, String v, int x, int y, int w, int vColor) {
        Font f = font();
        ctx.drawString(f, Ui.ellipsis(k.getString(), w - f.width(v) - 6), x, y, MUTED, false);
        ctx.drawString(f, v, x + w - f.width(v), y, vColor, false);
    }

    /** Small card background of a list row. */
    public static void card(GuiGraphics ctx, int x, int y, int w, int h, int outline) {
        Ui.roundedGradient(ctx, x, y, w, h, 5, 0xFF242842, 0xFF1A1D2E);
        Ui.roundedOutline(ctx, x, y, w, h, 5, outline);
    }

    /** Scroll value clamped to the content. */
    public static double clampScroll(double scroll, int content, int view) {
        return Mth.clamp(scroll, 0, Math.max(0, content - view));
    }

    /** Small text (scale 0.75). */
    public static void small(GuiGraphics ctx, Component text, int x, int y, int maxW, int color) {
        var m = ctx.pose();
        m.pushPose();
        m.translate(x, y, 0);
        m.scale(0.75f, 0.75f, 1);
        ctx.drawString(font(), Ui.ellipsis(text.getString(), (int) (maxW / 0.75f)), 0, 0, color, false);
        m.popPose();
    }

    public static String pct(double v) {
        return (v >= 0 ? "+" : "") + Math.round(v * 100) + "%";
    }
}
