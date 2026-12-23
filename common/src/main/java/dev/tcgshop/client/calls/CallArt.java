package dev.tcgshop.client.calls;

import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallScripts;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * 2.2.0: the call screen's original art (tools/gen_professors_22.py) and the small drawing helpers around it: the
 * professor sprite sheets (6 frames of 96 x 96), the lab backgrounds (192 x 108), the 9-sliced bezel, the scanline
 * overlay and the 16 px glyphs. Every id is created once.
 */
public final class CallArt {
    private CallArt() {}

    public static final int FRAME = 96, SHEET_W = 576, LAB_W = 192, LAB_H = 108;
    public static final int NEUTRAL = 0, TALK_A = 1, TALK_B = 2, BLINK = 3, SMILE = 4, THINK = 5;
    public static final int ICON_ANSWER = 0, ICON_DECLINE = 1, ICON_MIC = 2, ICON_MIC_OFF = 3, ICON_CAM = 4, ICON_CAM_OFF = 5,
            ICON_PHONE = 6, ICON_SIGNAL = 7;

    public static final ResourceLocation FRAME_TEX = id("frame");
    public static final ResourceLocation SCANLINES = id("scanlines");
    public static final ResourceLocation ICONS = id("icons");
    private static final Map<String, ResourceLocation> PROF = new HashMap<>(), LAB = new HashMap<>();

    static {
        for (String p : CallScripts.PROFS) {
            PROF.put(p, id("prof_" + p));
            LAB.put(p, id("lab_" + p));
        }
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/gui/calls/" + name + ".png");
    }

    public static ResourceLocation prof(String p) {
        return PROF.getOrDefault(p, PROF.get("oak"));
    }

    public static ResourceLocation lab(String p) {
        return LAB.getOrDefault(p, LAB.get("oak"));
    }

    /** Accent colour per professor (name tag, ring banner edge, buttons). */
    public static int accent(String p) {
        return switch (p) {
            case "elm" -> 0xFF3E9E62;
            case "birch" -> 0xFF2E86B8;
            case "rowan" -> 0xFF7A68C8;
            default -> 0xFFD0503F;
        };
    }

    /** One portrait frame scaled to a size x size square (float position for the breathing bob). */
    public static void portrait(GuiGraphics g, String p, int frame, float x, float y, float size) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        float s = size / FRAME;
        pose.scale(s, s, 1);
        g.blit(prof(p), 0, 0, FRAME * Math.max(0, Math.min(5, frame)), 0, FRAME, FRAME, SHEET_W, FRAME);
        pose.popPose();
    }

    /** The head of a portrait (a 40 x 40 crop around the face) in a size x size square. */
    public static void head(GuiGraphics g, String p, int frame, int x, int y, int size) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        float s = size / 40f;
        pose.scale(s, s, 1);
        g.blit(prof(p), 0, 0, FRAME * Math.max(0, Math.min(5, frame)) + 28, 14, 40, 40, SHEET_W, FRAME);
        pose.popPose();
    }

    public static void icon(GuiGraphics g, int index, int x, int y, int size) {
        g.blit(ICONS, x, y, size, size, index * 16, 0, 16, 16, 128, 16);
    }

    /** The 32 x 32 bezel texture drawn 9-sliced (10 px borders) over x, y, w, h. */
    public static void bezel(GuiGraphics g, int x, int y, int w, int h) {
        int b = 10, t = 32, m = t - 2 * b;
        int iw = Math.max(0, w - 2 * b), ih = Math.max(0, h - 2 * b);
        // corners
        g.blit(FRAME_TEX, x, y, b, b, 0, 0, b, b, t, t);
        g.blit(FRAME_TEX, x + w - b, y, b, b, t - b, 0, b, b, t, t);
        g.blit(FRAME_TEX, x, y + h - b, b, b, 0, t - b, b, b, t, t);
        g.blit(FRAME_TEX, x + w - b, y + h - b, b, b, t - b, t - b, b, b, t, t);
        // edges (stretched)
        g.blit(FRAME_TEX, x + b, y, iw, b, b, 0, m, b, t, t);
        g.blit(FRAME_TEX, x + b, y + h - b, iw, b, b, t - b, m, b, t, t);
        g.blit(FRAME_TEX, x, y + b, b, ih, 0, b, b, m, t, t);
        g.blit(FRAME_TEX, x + w - b, y + b, b, ih, t - b, b, b, m, t, t);
        // centre
        g.blit(FRAME_TEX, x + b, y + b, iw, ih, b, b, m, m, t, t);
    }
}
