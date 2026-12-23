package dev.tcgshop.client.hud;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import org.joml.Matrix4f;

/**
 * 2.3.0: what the HUD drawers ask: is the element shown, where does it go, how big and how opaque. {@link #begin} moves
 * the pose to the element's top-left, applies its scale and multiplies everything drawn (fills, text, textures) by its
 * opacity through the shader color; {@link #end} undoes it. Elements draw at (0, 0) in their own units.
 */
public final class Hud {
    private Hud() {}

    /** Opacity applied by the open {@link #begin} (1 = none), re-applied by {@link #reapply} after a texture reset it. */
    private static float curAlpha = 1f;
    private static int depth;

    public static HudConfig.Entry e(String id) {
        return HudConfig.entry(id);
    }

    /** Is the element drawn at all (its own switch, "hide all" for the on-screen ones, and a non-zero opacity)? */
    public static boolean shown(String id) {
        HudConfig.Entry en = e(id);
        if (en.opacity <= 0) return false;
        if (HudElements.BUBBLES.equals(id)) return dev.tcgshop.client.ClientSettings.INSTANCE.bubbles;
        if (HudElements.HIGHLIGHT.equals(id)) return en.shown;
        return en.shown && !HudConfig.get().hideAll;
    }

    /** The user's switch alone (the bubbles use the speech bubbles setting of tcgshop-client.json). */
    public static boolean switchOn(String id) {
        if (HudElements.BUBBLES.equals(id)) return dev.tcgshop.client.ClientSettings.INSTANCE.bubbles;
        return e(id).shown;
    }

    public static void setSwitch(String id, boolean on) {
        if (HudElements.BUBBLES.equals(id)) {
            dev.tcgshop.client.ClientSettings.INSTANCE.bubbles = on;
            dev.tcgshop.client.ClientSettings.save();
        } else e(id).shown = on;
    }

    public static float scale(String id) {
        return (float) e(id).scale;
    }

    public static float opacity(String id) {
        float o = e(id).opacity / 100f;
        // speech bubbles: never fully invisible (scripted tutorial lines must stay readable; the switch hides NPC ones)
        return HudElements.BUBBLES.equals(id) ? Math.max(0.1f, o) : o;
    }

    /** A background color of the element with its configured background opacity (relative to the default). */
    public static int bg(String id, int argb) {
        HudConfig.Entry en = e(id);
        return en.background < 0 ? argb : HudMath.background(argb, en.background, HudElements.get(id).defBg());
    }

    /** Background opacity in percent (or 100 when the element has none). */
    public static int bgPct(String id) {
        int b = e(id).background;
        return b < 0 ? 100 : b;
    }

    /** Left edge in GUI px of the element (natural width {@code w}) on a GUI {@code guiW} wide. */
    public static int x(String id, int w, int guiW) {
        HudConfig.Entry en = e(id);
        return HudMath.x(guiW, scaled(w, en.scale), en.anchor, en.offX);
    }

    public static int y(String id, int h, int guiH) {
        HudConfig.Entry en = e(id);
        return HudMath.y(guiH, scaled(h, en.scale), en.anchor, en.offY);
    }

    public static int scaled(int v, double s) {
        return (int) Math.ceil(v * s);
    }

    public static int row(String id) {
        return HudMath.row(e(id).anchor);
    }

    public static int col(String id) {
        return HudMath.col(e(id).anchor);
    }

    /** Pushes the pose to (x, y) GUI px with the element's scale and opacity. Pair with {@link #end}. */
    public static void begin(GuiGraphics g, String id, float x, float y) {
        begin(g, id, x, y, 1f);
    }

    /** Same with an extra alpha (fade in / out of the element itself). */
    public static void begin(GuiGraphics g, String id, float x, float y, float extraAlpha) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        float s = scale(id);
        if (s != 1f) pose.scale(s, s, 1f);
        alpha(g, opacity(id) * extraAlpha);
    }

    public static void end(GuiGraphics g) {
        alpha(g, 1f);
        g.pose().popPose();
    }

    /** Opacity of everything drawn next (flushes what was drawn before, so it keeps its own). */
    public static void alpha(GuiGraphics g, float a) {
        a = Math.max(0f, Math.min(1f, a));
        g.flush();
        curAlpha = a;
        if (a < 1f) RenderSystem.enableBlend();
        RenderSystem.setShaderColor(1f, 1f, 1f, a);
    }

    /** Re-applies the open element opacity (after a texture helper reset the shader color to white). */
    public static void reapply(GuiGraphics g) {
        if (curAlpha < 1f) {
            g.flush();
            RenderSystem.enableBlend();
            RenderSystem.setShaderColor(1f, 1f, 1f, curAlpha);
        }
    }

    // ------------------------------------------------------------------ toasts (vanilla toast stack)

    /**
     * Moves one of the mod's toasts from the vanilla slot (top-right, sliding in from the right edge) to the configured
     * place: the same stack order (downwards, upwards for bottom anchors) and slide, with the toast scale and opacity.
     * Returns false when the toasts are hidden (the toast should end at once). Pair a true result with {@link #end}.
     */
    public static boolean beginToast(GuiGraphics g, int w, int h) {
        String id = HudElements.TOASTS;
        if (!shown(id)) return false;
        HudConfig.Entry en = e(id);
        Matrix4f m = g.pose().last().pose();
        float cx = m.m30(), cy = m.m31();
        int gw = g.guiWidth(), gh = g.guiHeight();
        float s = (float) en.scale;
        float slide = Math.max(0f, cx - (gw - w)); // hidden part while it slides in / out
        int bx = HudMath.x(gw, scaled(w, s), en.anchor, en.offX), by = HudMath.y(gh, scaled(h, s), en.anchor, en.offY);
        int col = HudMath.col(en.anchor), row = HudMath.row(en.anchor);
        float tx = bx + (col == 2 ? slide * s : col == 0 ? -slide * s : 0f);
        float ty = row == 2 ? by - cy * s : by + cy * s;
        float fade = col == 1 ? Math.max(0f, 1f - slide / Math.max(1f, w)) : 1f; // centered: fade instead of sliding
        var pose = g.pose();
        pose.pushPose();
        pose.translate(tx - cx, ty - cy, 0);
        if (s != 1f) pose.scale(s, s, 1f);
        alpha(g, opacity(id) * fade);
        return true;
    }

    // ------------------------------------------------------------------ sizes for the editor

    /** Body height of the objectives HUD on a GUI (the real one when there is data, else a placeholder). */
    public static int objectivesHeight(int guiW, int guiH) {
        double s = scale(HudElements.OBJECTIVES);
        int h = dev.tcgshop.client.progress.ProgressHud.previewHeight((int) Math.floor(guiW / s), (int) Math.floor(guiH / s));
        return h < 0 ? 64 : h;
    }

    /** Last drawn height of the Manager Goggles panel (or a typical one). */
    public static int gogglesHeight() {
        return gogglesH > 0 ? gogglesH : 72;
    }

    private static int gogglesH;

    public static void gogglesDrawn(int h) {
        gogglesH = h;
    }
}
