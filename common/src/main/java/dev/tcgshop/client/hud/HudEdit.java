package dev.tcgshop.client.hud;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.progress.ProgressHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 2.3.0: the value changes shared by the layout editor and the HUD list (one place for the steps and limits), and the
 * placeholder preview of an element.
 */
public final class HudEdit {
    private HudEdit() {}

    public static final double SCALE_STEP = HudMath.SCALE_STEP, SCALE_BIG = 0.25;
    public static final int PCT_STEP = 5, PCT_BIG = 25, OFF_BIG = 10;

    /** Something about the element changed (the objectives HUD caches its layout). */
    public static void changed(String id) {
        if (HudElements.OBJECTIVES.equals(id)) ProgressHud.invalidate();
    }

    public static void scale(String id, double delta) {
        HudConfig.Entry e = HudConfig.entry(id);
        e.scale = HudMath.clampScale(e.scale + delta);
        changed(id);
    }

    public static void opacity(String id, int delta) {
        HudConfig.Entry e = HudConfig.entry(id);
        e.opacity = HudMath.clampPct(e.opacity + delta);
        changed(id);
    }

    public static void background(String id, int delta) {
        HudConfig.Entry e = HudConfig.entry(id);
        if (e.background < 0) return;
        e.background = HudMath.clampPct(e.background + delta);
        changed(id);
    }

    public static void toggle(String id) {
        Hud.setSwitch(id, !Hud.switchOn(id));
        changed(id);
    }

    /** Next / previous anchor; the offsets go back to that anchor's default margin so the element lands there. */
    public static void anchor(String id, int dir) {
        HudConfig.Entry e = HudConfig.entry(id);
        e.anchor = Math.floorMod(e.anchor + dir, HudMath.ANCHORS);
        e.offX = HudMath.defaultOffX(e.anchor);
        e.offY = HudMath.defaultOffY(e.anchor);
        changed(id);
    }

    public static void offset(String id, int dx, int dy) {
        HudConfig.Entry e = HudConfig.entry(id);
        e.offX = HudMath.clamp(e.offX + dx, -HudMath.MAX_OFFSET, HudMath.MAX_OFFSET);
        e.offY = HudMath.clamp(e.offY + dy, -HudMath.MAX_OFFSET, HudMath.MAX_OFFSET);
        changed(id);
    }

    public static void reset(String id) {
        HudConfig.reset(id);
        if (HudElements.BUBBLES.equals(id)) Hud.setSwitch(id, true);
        changed(id);
    }

    public static void resetAll() {
        HudConfig.resetAll();
        Hud.setSwitch(HudElements.BUBBLES, true);
        ProgressHud.invalidate();
    }

    // ------------------------------------------------------------------ preview

    /**
     * Draws a placeholder of the element at (0, 0) in its own units, {@code w} x {@code h} (the caller applied the
     * element's scale). The objectives HUD shows the real panel when the world sent the objectives.
     */
    public static void preview(GuiGraphics g, HudElements.Element el, int w, int h, int guiW, int guiH) {
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        String id = el.id();
        if (HudElements.OBJECTIVES.equals(id) && ProgressHud.hasData()) {
            double s = Hud.scale(id);
            ProgressHud.drawPreview(g, 0, 0, (int) Math.floor(guiW / s), (int) Math.floor(guiH / s));
            return;
        }
        int acc = el.accent();
        if (HudElements.HANGOUT.equals(id)) { // caption line + a 4:3 photo
            g.drawString(font, Ui.ellipsis(Component.translatable(el.nameKey()).getString(), w), 0, 1, 0xFFFFFFFF, true);
            Ui.rounded(g, -2, 10, w + 4, h - 8, 6, Hud.bg(id, 0xE6F6F4EE));
            Ui.roundedGradient(g, 0, 12, w, h - 12, 5, 0xFF8FB8E8, 0xFF5E7FA8);
            g.drawWordWrap(font, Component.translatable("tcgshop.hud.el." + id + ".sample"), 6, 18, w - 12, 0xFF1A1F2E);
            return;
        }
        int r = Math.min(8, h / 3);
        Ui.rounded(g, 1, 2, w, h, r, Hud.bg(id, 0x66000000));
        Ui.roundedGradient(g, 0, 0, w, h, r, Hud.bg(id, 0xF01A1F2E), Hud.bg(id, 0xF00E111A));
        Ui.roundedOutline(g, 0, 0, w, h, r, dev.tcgshop.client.screen.Draw.withAlpha(acc, 0.85f));
        g.fill(1, Math.min(6, h / 4), 3, h - Math.min(6, h / 4), acc);
        g.drawString(font, Component.translatable(el.nameKey()).withStyle(ChatFormatting.BOLD), 8, 5, acc, true);
        int lines = Math.max(0, (h - 18) / 9);
        if (lines > 0) {
            var split = font.split(Component.translatable("tcgshop.hud.el." + id + ".sample"), w - 14);
            for (int i = 0; i < Math.min(lines, split.size()); i++) g.drawString(font, split.get(i), 8, 17 + i * 9, 0xFFA9AEC2, false);
        }
    }
}
