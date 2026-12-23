package dev.tcgshop.poster.client;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.Random;

/**
 * 2.0.0: original procedural silhouette for species without a Cobblemon model (or posters whose PNG is missing on this
 * client): a seeded creature-like blob (body, head, ears or horns, tail, feet) in a dark ink with a light rim, on a
 * transparent background, painted straight into a {@link NativeImage} region. Same seed = same shape on every client.
 * The dex number + name plate is drawn by the renderer.
 */
public final class PosterSilhouette {
    private PosterSilhouette() {}

    private static final int INK = abgr(0xFF, 0x2A, 0x2F, 0x48), RIM = abgr(0xFF, 0x9C, 0xA8, 0xD8);

    /** NativeImage pixels are ABGR. */
    static int abgr(int a, int r, int g, int b) {
        return (a << 24) | (b << 16) | (g << 8) | r;
    }

    /** Paints the silhouette of {@code seedKey} into the {@code size} x {@code size} region at (ox, oy). */
    public static void paint(NativeImage img, int ox, int oy, int size, String seedKey) {
        Random r = new Random(seedKey.hashCode() * 31L + 7);
        float s = size;
        // shape parameters in [0,1] box coordinates (y down)
        float bodyX = 0.5f, bodyY = 0.64f + r.nextFloat() * 0.06f, bodyRx = 0.2f + r.nextFloat() * 0.12f, bodyRy = 0.16f + r.nextFloat() * 0.1f;
        float headR = 0.12f + r.nextFloat() * 0.07f, headX = 0.5f + (r.nextFloat() - 0.5f) * 0.12f, headY = bodyY - bodyRy - headR * 0.7f;
        int earKind = r.nextInt(3); // 0 pointy ears, 1 round ears, 2 horn
        float earLen = 0.08f + r.nextFloat() * 0.1f;
        boolean tail = r.nextBoolean();
        float tailDir = r.nextBoolean() ? 1 : -1, tailLen = 0.12f + r.nextFloat() * 0.12f;
        boolean wings = r.nextInt(4) == 0;
        boolean[] in = new boolean[size * size];
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                float u = (x + 0.5f) / s, v = (y + 0.5f) / s;
                boolean on = ell(u, v, bodyX, bodyY, bodyRx, bodyRy) || ell(u, v, headX, headY, headR, headR);
                // feet
                on |= ell(u, v, bodyX - bodyRx * 0.55f, bodyY + bodyRy * 0.9f, 0.05f, 0.035f) || ell(u, v, bodyX + bodyRx * 0.55f, bodyY + bodyRy * 0.9f, 0.05f, 0.035f);
                // ears / horn
                for (int side = -1; side <= 1; side += 2) {
                    float ex = headX + side * headR * 0.6f, ey = headY - headR * 0.6f;
                    if (earKind == 0) on |= tri(u, v, ex - 0.035f, ey + 0.02f, ex + 0.035f, ey + 0.02f, ex + side * 0.02f, ey - earLen);
                    else if (earKind == 1) on |= ell(u, v, ex, ey - 0.02f, 0.045f, 0.045f);
                }
                if (earKind == 2) on |= tri(u, v, headX - 0.03f, headY - headR * 0.8f, headX + 0.03f, headY - headR * 0.8f, headX, headY - headR - earLen);
                if (tail) {
                    float tx = bodyX + tailDir * bodyRx * 0.9f, ty = bodyY - bodyRy * 0.1f;
                    on |= tri(u, v, tx, ty - 0.03f, tx, ty + 0.04f, tx + tailDir * tailLen, ty - tailLen * 0.8f);
                }
                if (wings) {
                    for (int side = -1; side <= 1; side += 2)
                        on |= tri(u, v, bodyX + side * bodyRx * 0.3f, bodyY - bodyRy * 0.6f, bodyX + side * bodyRx * 0.6f, bodyY,
                                bodyX + side * (bodyRx + 0.16f), bodyY - bodyRy - 0.12f);
                }
                in[y * size + x] = on;
            }
        for (int y = 0; y < size; y++)
            for (int x = 0; x < size; x++) {
                int c = 0;
                if (in[y * size + x]) {
                    boolean edge = x == 0 || y == 0 || x == size - 1 || y == size - 1 || !in[y * size + x - 1] || !in[y * size + x + 1]
                            || !in[(y - 1) * size + x] || !in[(y + 1) * size + x];
                    c = edge ? RIM : INK;
                }
                img.setPixelRGBA(ox + x, oy + y, c);
            }
    }

    private static boolean ell(float u, float v, float cx, float cy, float rx, float ry) {
        float dx = (u - cx) / rx, dy = (v - cy) / ry;
        return dx * dx + dy * dy <= 1f;
    }

    private static boolean tri(float px, float py, float ax, float ay, float bx, float by, float cx, float cy) {
        float d1 = (px - bx) * (ay - by) - (ax - bx) * (py - by);
        float d2 = (px - cx) * (by - cy) - (bx - cx) * (py - cy);
        float d3 = (px - ax) * (cy - ay) - (cx - ax) * (py - ay);
        boolean neg = d1 < 0 || d2 < 0 || d3 < 0, pos = d1 > 0 || d2 > 0 || d3 > 0;
        return !(neg && pos);
    }
}
