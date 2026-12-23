package dev.tcgshop.client.story;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.TcgShop;
import dev.tcgshop.client.binder.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.3.0: Don Cobbledome is never shown: only his silhouette (a giant top hat, the shoulders, a thin backlight), drawn from
 * textures/gui/story/don_silhouette.png (generated from vector shapes by tools/gen_don_silhouette_230.py; no AI or
 * downloaded art) over a dim, slightly flickering backdrop. If the texture is missing a flat procedural silhouette is drawn.
 */
public final class DonArt {
    private DonArt() {}

    public static final ResourceLocation TEX = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/gui/story/don_silhouette.png");
    private static final int SIZE = 256;
    private static Boolean present;

    private static boolean present() {
        if (present == null) present = Minecraft.getInstance().getResourceManager().getResource(TEX).isPresent();
        return present;
    }

    /** The "shared screen" picture: backdrop, spotlight from behind, the silhouette centred and anchored at the bottom. */
    public static void feed(GuiGraphics g, int x, int y, int w, int h, double t) {
        g.enableScissor(x, y, x + w, y + h);
        g.fillGradient(x, y, x + w, y + h, 0xFF2A2D35, 0xFF0B0C10);
        // the light behind him: a few soft concentric bands
        int cx = x + w / 2, cy = y + h / 3;
        for (int i = 6; i >= 1; i--) {
            int r = Math.max(4, Math.min(w, h) * i / 9);
            Ui.rounded(g, cx - r, cy - r / 2, r * 2, r, r / 2, (0x08 + (6 - i) * 2) << 24 | 0x9AA4B8);
        }
        float flick = 0.92f + 0.08f * (float) Math.sin(t * 13.0) * (float) Math.sin(t * 2.3);
        int s = Math.min(w, Math.round(h * 1.05f));
        int sx = x + (w - s) / 2, sy = y + h - s;
        if (present()) {
            RenderSystem.enableBlend();
            g.setColor(flick, flick, flick, 1f);
            g.blit(TEX, sx, sy, s, s, 0, 0, SIZE, SIZE, SIZE, SIZE);
            g.setColor(1f, 1f, 1f, 1f);
            RenderSystem.disableBlend();
        } else procedural(g, sx, sy, s);
        // faint scanlines: it is a recording on Oak's screen
        for (int yy = y + (int) (t * 12) % 3; yy < y + h; yy += 3) g.fill(x, yy, x + w, yy + 1, 0x14000000);
        g.disableScissor();
    }

    /** Square avatar for messages and the contact (x, y = top-left corner). */
    public static void head(GuiGraphics g, int x, int y, int size) {
        Ui.rounded(g, x, y, size, size, Math.max(2, size / 5), 0xFF1A1C22);
        g.enableScissor(x, y, x + size, y + size);
        int s = Math.round(size * 1.45f);
        int sx = x + (size - s) / 2, sy = y + size - s + Math.round(size * 0.18f);
        if (present()) {
            RenderSystem.enableBlend();
            g.blit(TEX, sx, sy, s, s, 0, 0, SIZE, SIZE, SIZE, SIZE);
            RenderSystem.disableBlend();
        } else procedural(g, sx, sy, s);
        g.disableScissor();
    }

    /** Fallback: the same shapes as the generator, as flat rectangles (s = side of the square). */
    private static void procedural(GuiGraphics g, int x, int y, int s) {
        int c = 0xFF141519;
        g.fill(x + s * 82 / 256, y + s * 10 / 256, x + s * 174 / 256, y + s * 114 / 256, c); // crown
        g.fill(x + s * 84 / 256, y + s * 90 / 256, x + s * 172 / 256, y + s * 106 / 256, 0xFF23252C); // band
        g.fill(x + s * 24 / 256, y + s * 108 / 256, x + s * 232 / 256, y + s * 122 / 256, c); // brim
        g.fill(x + s * 98 / 256, y + s * 120 / 256, x + s * 158 / 256, y + s * 182 / 256, c); // head
        g.fill(x + s * 115 / 256, y + s * 166 / 256, x + s * 141 / 256, y + s * 206 / 256, c); // neck
        g.fill(x + s * 10 / 256, y + s * 204 / 256, x + s * 246 / 256, y + s, c); // shoulders
    }
}
