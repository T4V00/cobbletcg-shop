package dev.tcgshop.poster.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.TcgShop;
import java.util.Set;
import net.minecraft.client.Minecraft;

/**
 * 2.0.0 poster bake pixel test (like the StyleBake checks): runs once, on the first model bake, when the game is
 * started with {@code -Dtcgshop.posterBakeTest=true}. It reads the atlas back from the GPU (what the posters really
 * sample) and compares the baked slot with a fresh live draw of the same portrait (the GUI draw path, same box and
 * pose). PASS when at least 99% of the pixels match within 8 per channel and the portrait is not empty.
 */
public final class PosterBakeTest {
    private PosterBakeTest() {}

    static void run(Minecraft mc, String species, Set<String> aspects, int yaw, int slot) {
        int id = PosterAtlas.textureId();
        NativeImage live = PosterAtlas.renderOffscreen(mc, species, aspects, yaw);
        if (id < 0 || live == null) {
            TcgShop.LOGGER.warn("[posters] bake test FAIL: nothing to compare (atlas {}, live {})", id, live != null);
            if (live != null) live.close();
            return;
        }
        NativeImage atlas = new NativeImage(PosterAtlas.SIZE, PosterAtlas.SIZE, false);
        try {
            RenderSystem.bindTexture(id);
            atlas.downloadTexture(0, false);
            int sx = (slot % PosterAtlas.ROW) * PosterAtlas.CELL, sy = (slot / PosterAtlas.ROW) * PosterAtlas.CELL;
            int same = 0, opaque = 0, n = PosterAtlas.CELL * PosterAtlas.CELL;
            for (int y = 0; y < PosterAtlas.CELL; y++)
                for (int x = 0; x < PosterAtlas.CELL; x++) {
                    int a = atlas.getPixelRGBA(sx + x, sy + y), b = live.getPixelRGBA(x, PosterAtlas.CELL - 1 - y);
                    if (((b >>> 24) & 0xFF) > 0) opaque++;
                    if (close(a, b)) same++;
                }
            float match = same * 100f / n;
            boolean pass = match >= 99f && opaque > 0;
            TcgShop.LOGGER.info("[posters] bake test {}: {} ({}), {}% of pixels match, {} opaque pixels", pass ? "PASS" : "FAIL", species, aspects,
                    String.format(java.util.Locale.ROOT, "%.2f", match), opaque);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.warn("[posters] bake test FAIL: {}", e.toString());
        } finally {
            atlas.close();
            live.close();
        }
    }

    private static boolean close(int a, int b) {
        for (int s = 0; s < 32; s += 8)
            if (Math.abs(((a >>> s) & 0xFF) - ((b >>> s) & 0xFF)) > 8) return false;
        return true;
    }
}
