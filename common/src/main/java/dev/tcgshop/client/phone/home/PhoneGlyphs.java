package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.StylePainter;
import dev.tcgshop.client.screen.Draw;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 2.0.0: the drawn (texture-free, original) glyphs of phone app icons, drawn inside an s x s icon whose top-left is (x, y).
 * The first seven are the pre-2.0 built-in icons, moved here unchanged; the rest are new for add-on apps and the icon
 * picker. Fill-only parts are batched with Draw.managed.
 */
public final class PhoneGlyphs {
    private PhoneGlyphs() {}

    public static final List<String> NAMES = List.of("chart", "grade", "messages", "stats", "ranking", "empire", "loans", "trade", "gift",
            "wonder", "poster", "pokeball", "badge", "heart", "star", "bolt", "card", "binder", "helpers", "phone", "info"); // 2.4.0: + phone, info

    private static final Component ONE = Component.literal("1").withStyle(ChatFormatting.BOLD);
    private static final Component RUB = Component.literal("₽").withStyle(ChatFormatting.BOLD);
    private static final Component UP = Component.literal("↗").withStyle(ChatFormatting.BOLD);
    private static final Component QUESTION = Component.literal("?").withStyle(ChatFormatting.BOLD);

    public static void draw(GuiGraphics ctx, String name, int x, int y, int s) {
        var font = Minecraft.getInstance().font;
        switch (name) {
            case "phone" -> Draw.managed(ctx, () -> { // 2.4.0: a handset with two signal arcs
                int r = Math.max(2, s / 9), x0 = x + s * 7 / 24, y0 = y + s * 7 / 24, len = s * 10 / 24;
                for (int i = 0; i <= len; i++) { // the grip sags towards the bottom left
                    int bend = (int) Math.round(Math.sin(Math.PI * i / Math.max(1, len)) * s / 9.0), w = Math.max(1, s / 14);
                    int px = x0 + i - bend, py = y0 + i + bend;
                    ctx.fill(px - w, py - w, px + w + 1, py + w + 1, 0xFFFFFFFF);
                }
                StylePainter.circle(ctx, x0 + 1, y0, r, 0xFFFFFFFF);
                StylePainter.circle(ctx, x0 + len, y0 + len - 1, r, 0xFFFFFFFF);
                int ax = x + s * 13 / 24, ay = y + s * 11 / 24;
                for (int k = 1; k <= 2; k++) for (int d = 0; d <= 12; d++) {
                    double a = -Math.PI / 2 * d / 12, rr = k * s / 8.0;
                    int px = ax + (int) Math.round(Math.cos(a) * rr), py = ay + (int) Math.round(Math.sin(a) * rr);
                    ctx.fill(px, py, px + 1, py + 1, 0xDDFFFFFF);
                }
            });
            case "info" -> Draw.managed(ctx, () -> { // 2.4.0: white disc with an i
                int cx = x + s / 2, cy = y + s / 2, r = Math.max(4, s * 3 / 10), w = Math.max(1, s / 14);
                StylePainter.circle(ctx, cx, cy, r, 0xFFFFFFFF);
                ctx.fill(cx - w, cy - r * 3 / 5, cx + w, cy - r * 3 / 5 + w * 2, 0xFF1C4F8A);
                ctx.fill(cx - w, cy - r / 6, cx + w, cy + r * 2 / 3, 0xFF1C4F8A);
            });
            case "grade" -> Draw.managed(ctx, () -> { // graded-card slab
                int w = s * 9 / 20, h = s * 13 / 20, gx = x + (s - w) / 2, gy = y + (s - h) / 2 + 1;
                ctx.fill(gx - 1, gy - 1, gx + w + 1, gy + h + 1, 0xCCFFFFFF);
                ctx.fill(gx, gy, gx + w, gy + h / 4, 0xFFF2F2F2);
                ctx.fill(gx, gy, gx + 2, gy + h / 4, 0xFFE5B21E);
                ctx.fill(gx + 2, gy + h / 4 + 2, gx + w - 2, gy + h - 2, 0xFF2F6FB0);
                ctx.fill(gx + 4, gy + h / 4 + 4, gx + w - 4, gy + h - 4, 0xFF6BC5FF);
            });
            case "messages" -> Draw.managed(ctx, () -> { // envelope
                int w = s * 13 / 20, h = s * 9 / 20, ex = x + (s - w) / 2, ey = y + (s - h) / 2;
                ctx.fill(ex - 1, ey - 1, ex + w + 1, ey + h + 1, 0x66000000);
                ctx.fill(ex, ey, ex + w, ey + h, 0xFFF4F6FB);
                for (int i = 0; i <= w / 2; i++) { // flap
                    int fy = ey + i * h / Math.max(1, w);
                    ctx.fill(ex + i, fy, ex + i + 1, fy + 1, 0xFF8FA6C8);
                    ctx.fill(ex + w - 1 - i, fy, ex + w - i, fy + 1, 0xFF8FA6C8);
                }
            });
            case "stats" -> Draw.managed(ctx, () -> { // pie + bars
                int pr = s / 4, pcx = x + s / 3 + 1, pcy = y + s / 2;
                StylePainter.circle(ctx, pcx, pcy, pr, 0xFFFFFFFF);
                for (int dy = -pr; dy <= 0; dy++) for (int dx = 0; dx <= pr; dx++)
                    if (dx * dx + dy * dy <= pr * pr) ctx.fill(pcx + dx, pcy + dy, pcx + dx + 1, pcy + dy + 1, 0xFFFFD34D);
                int bw = Math.max(2, s / 10), bx = x + s * 3 / 5, by = y + s - s / 4;
                for (int i = 0; i < 3; i++) {
                    int bh = (5 + i * 4) * s / 24;
                    ctx.fill(bx + i * (bw + 1), by - bh, bx + i * (bw + 1) + bw, by, 0xFFFFFFFF);
                }
            });
            case "ranking" -> { // trophy
                int tw = s / 2, tx = x + (s - tw) / 2, ty = y + s / 5;
                Draw.managed(ctx, () -> {
                    ctx.fill(tx, ty, tx + tw, ty + tw / 2 + 2, 0xFFFFE680);
                    ctx.fill(tx + 2, ty + tw / 2 + 2, tx + tw - 2, ty + tw / 2 + 4, 0xFFFFD34D);
                    ctx.fill(tx - 2, ty + 1, tx, ty + tw / 3, 0xFFFFE680);
                    ctx.fill(tx + tw, ty + 1, tx + tw + 2, ty + tw / 3, 0xFFFFE680);
                    ctx.fill(tx + tw / 2 - 1, ty + tw / 2 + 4, tx + tw / 2 + 1, ty + tw / 2 + 7, 0xFFFFD34D);
                    ctx.fill(tx + 1, ty + tw / 2 + 7, tx + tw - 1, ty + tw / 2 + 9, 0xFFB8860B);
                });
                ctx.drawString(font, ONE, tx + tw / 2 - 2, ty + 2, 0xFF8A6A12, false);
            }
            case "empire" -> Draw.managed(ctx, () -> { // crown with a gem
                int cw = s * 3 / 5, cx0 = x + (s - cw) / 2, base = y + s * 2 / 3, ch = Math.max(3, s / 7);
                ctx.fill(cx0, base - ch, cx0 + cw, base, 0xFFFFD34D);
                ctx.fill(cx0, base - 1, cx0 + cw, base, 0xFFB8860B);
                int sp = s / 3;
                for (int k = 0; k < 3; k++) {
                    int px = cx0 + k * (cw - 1) / 2, top = base - ch - sp + (k == 1 ? -2 : 2);
                    for (int yy = top; yy < base - ch; yy++) {
                        int half = Math.max(0, (yy - top) / 2);
                        ctx.fill(px - half, yy, px + half + 1, yy + 1, 0xFFFFE680);
                    }
                }
                ctx.fill(x + s / 2 - 1, base - ch + 1, x + s / 2 + 2, base - 1, 0xFF4EE2EC);
            });
            case "loans" -> { // coin stack
                Draw.managed(ctx, () -> {
                    int cw = s / 2, cx0 = x + (s - cw) / 2, base = y + s - s / 4, ch = Math.max(2, s / 10);
                    for (int i = 0; i < 4; i++) {
                        int cy0 = base - i * (ch + 1);
                        ctx.fill(cx0 + (i % 2), cy0 - ch, cx0 + cw + (i % 2), cy0, 0xFFFFD34D);
                        ctx.fill(cx0 + (i % 2), cy0 - 1, cx0 + cw + (i % 2), cy0, 0xFFB8860B);
                    }
                });
                ctx.drawString(font, RUB, x + s - 10, y + 3, 0xFFFFFFFF, true);
            }
            case "trade" -> Draw.managed(ctx, () -> { // two opposite arrows
                int w = s * 3 / 5, x0 = x + (s - w) / 2, t = Math.max(2, s / 12), a = Math.max(3, s / 7);
                int y1 = y + s * 2 / 5, y2 = y + s * 3 / 5;
                ctx.fill(x0, y1 - t / 2, x0 + w - a, y1 - t / 2 + t, 0xFFFFFFFF);
                for (int i = 0; i < a; i++) ctx.fill(x0 + w - a + i, y1 - (a - i), x0 + w - a + i + 1, y1 + (a - i), 0xFFFFFFFF);
                ctx.fill(x0 + a, y2 - t / 2, x0 + w, y2 - t / 2 + t, 0xFFFFE680);
                for (int i = 0; i < a; i++) ctx.fill(x0 + a - i - 1, y2 - (a - i), x0 + a - i, y2 + (a - i), 0xFFFFE680);
            });
            case "gift" -> Draw.managed(ctx, () -> { // box with a ribbon
                int w = s * 3 / 5, h = s / 2, bx = x + (s - w) / 2, by = y + s * 2 / 5;
                ctx.fill(bx, by, bx + w, by + h, 0xFFFFFFFF);
                ctx.fill(bx - 1, by - h / 4, bx + w + 1, by, 0xFFF2F2F2);
                int r = Math.max(2, s / 10);
                ctx.fill(x + s / 2 - r / 2, by - h / 4, x + s / 2 - r / 2 + r, by + h, 0xFFE53935);
                ctx.fill(bx, by + h / 3, bx + w, by + h / 3 + r, 0xFFE53935);
                StylePainter.circle(ctx, x + s / 2 - r, by - h / 4 - r / 2, r, 0xFFE53935);
                StylePainter.circle(ctx, x + s / 2 + r, by - h / 4 - r / 2, r, 0xFFE53935);
            });
            case "wonder" -> { // a face-down card with a question mark
                int w = s * 9 / 20, h = s * 13 / 20, cx = x + (s - w) / 2, cy = y + (s - h) / 2;
                Draw.managed(ctx, () -> {
                    ctx.fill(cx - 1, cy - 1, cx + w + 1, cy + h + 1, 0xFFFFFFFF);
                    ctx.fill(cx, cy, cx + w, cy + h, 0xFF3A2A8A);
                    ctx.fill(cx + 2, cy + 2, cx + w - 2, cy + h - 2, 0xFF5A4AC0);
                });
                ctx.drawString(font, QUESTION, x + s / 2 - 2, y + s / 2 - 4, 0xFFFFE680, true);
            }
            case "poster" -> Draw.managed(ctx, () -> { // a framed picture: sun over hills
                int w = s * 3 / 5, h = s / 2, px = x + (s - w) / 2, py = y + (s - h) / 2;
                ctx.fill(px - 2, py - 2, px + w + 2, py + h + 2, 0xFF8D6E63);
                ctx.fill(px, py, px + w, py + h, 0xFF7FC8FF);
                StylePainter.circle(ctx, px + w * 3 / 4, py + h / 3, Math.max(1, s / 12), 0xFFFFE680);
                for (int c = 0; c < w; c++) {
                    int hh = Math.max(1, h / 2 - Math.abs(c - w / 3) * h / Math.max(1, w));
                    ctx.fill(px + c, py + h - hh, px + c + 1, py + h, 0xFF43A047);
                }
            });
            case "pokeball" -> pokeball(ctx, x + s / 2, y + s / 2, Math.max(3, s * 3 / 10));
            case "badge" -> Draw.managed(ctx, () -> { // a gym-badge diamond
                int r = Math.max(3, s * 3 / 10), cx = x + s / 2, cy = y + s / 2;
                for (int i = -r; i <= r; i++) {
                    int half = r - Math.abs(i);
                    ctx.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, i < 0 ? 0xFFFFE680 : 0xFFFFC233);
                }
                int r2 = r / 2;
                for (int i = -r2; i <= r2; i++) {
                    int half = r2 - Math.abs(i);
                    ctx.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, 0xFFB8860B);
                }
            });
            case "heart" -> Draw.managed(ctx, () -> {
                int r = Math.max(2, s / 7), cx = x + s / 2, top = y + s * 2 / 5;
                StylePainter.circle(ctx, cx - r, top, r, 0xFFFF5A7A);
                StylePainter.circle(ctx, cx + r, top, r, 0xFFFF5A7A);
                int span = 2 * r + 1;
                for (int i = 0; i <= span; i++) ctx.fill(cx - span + i, top + i, cx + span - i + 1, top + i + 1, 0xFFFF5A7A);
            });
            case "star" -> star(ctx, x + s / 2, y + s / 2, Math.max(3, s * 3 / 10), 0xFFFFE680);
            case "bolt" -> Draw.managed(ctx, () -> { // lightning bolt
                int h = s * 3 / 5, top = y + (s - h) / 2, cx = x + s / 2, t = Math.max(2, s / 9);
                for (int i = 0; i < h / 2; i++) ctx.fill(cx + t - i / 2, top + i, cx + 2 * t - i / 2, top + i + 1, 0xFFFFE680);
                ctx.fill(cx - t, top + h / 2 - 1, cx + 2 * t - h / 4 + 1, top + h / 2 + 1, 0xFFFFE680);
                for (int i = 0; i < h / 2; i++) ctx.fill(cx - i / 2, top + h / 2 + i, cx + t - i / 2, top + h / 2 + i + 1, 0xFFFFE680);
            });
            case "card" -> Draw.managed(ctx, () -> { // a card face
                int w = s * 9 / 20, h = s * 13 / 20, cx = x + (s - w) / 2, cy = y + (s - h) / 2;
                ctx.fill(cx - 1, cy - 1, cx + w + 1, cy + h + 1, 0xFFFFD34D);
                ctx.fill(cx, cy, cx + w, cy + h, 0xFFFFF4C8);
                ctx.fill(cx + 2, cy + 3, cx + w - 2, cy + h / 2, 0xFF6BC5FF);
                ctx.fill(cx + 2, cy + h / 2 + 2, cx + w - 2, cy + h / 2 + 3, 0xFF9A8A60);
                ctx.fill(cx + 2, cy + h / 2 + 5, cx + w - 4, cy + h / 2 + 6, 0xFF9A8A60);
            });
            case "binder" -> Draw.managed(ctx, () -> { // a closed binder with rings
                int w = s / 2, h = s * 3 / 5, bx = x + (s - w) / 2 + 2, by = y + (s - h) / 2;
                ctx.fill(bx, by, bx + w, by + h, 0xFFFFFFFF);
                ctx.fill(bx + 2, by + 2, bx + w - 2, by + h - 2, 0xFFB3262E);
                for (int i = 0; i < 3; i++) {
                    int ry = by + h * (i + 1) / 4;
                    ctx.fill(bx - 3, ry - 1, bx + 2, ry + 1, 0xFFDDDDDD);
                }
            });
            case "helpers" -> Draw.managed(ctx, () -> { // a paw print
                int r = Math.max(2, s / 8), cx = x + s / 2, cy = y + s * 3 / 5;
                StylePainter.circle(ctx, cx, cy, r + 1, 0xFFFFFFFF);
                StylePainter.circle(ctx, cx - r * 2, cy - r * 2, Math.max(1, r * 2 / 3), 0xFFFFFFFF);
                StylePainter.circle(ctx, cx, cy - r * 3, Math.max(1, r * 2 / 3), 0xFFFFFFFF);
                StylePainter.circle(ctx, cx + r * 2, cy - r * 2, Math.max(1, r * 2 / 3), 0xFFFFFFFF);
            });
            default -> { // price chart
                Draw.managed(ctx, () -> {
                    int bx = x + s / 5, by = y + s - s / 4, bw = Math.max(2, s / 9);
                    for (int i = 0; i < 5; i++) {
                        int bh = CHART[i] * s / 22;
                        ctx.fill(bx + i * (bw + 1), by - bh, bx + i * (bw + 1) + bw, by, 0xFFFFFFFF);
                    }
                });
                ctx.drawString(font, UP, x + s - 11, y + 3, 0xFFFFE680, true);
            }
        }
    }

    private static final int[] CHART = {4, 7, 5, 10, 13};

    /** A Poké Ball-style disc of radius r centred at (cx, cy) (drawn, original). */
    public static void pokeball(GuiGraphics ctx, int cx, int cy, int r) {
        Draw.managed(ctx, () -> {
            StylePainter.circle(ctx, cx, cy, r + 1, 0xFF1A1A1A);
            StylePainter.circle(ctx, cx, cy, r, 0xFFF4F4F4);
            for (int dy = -r; dy < 0; dy++) { // top half in red
                int half = (int) Math.sqrt(Math.max(0, r * r - dy * dy));
                ctx.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, 0xFFE53935);
            }
            ctx.fill(cx - r, cy - 1, cx + r + 1, cy + 1, 0xFF1A1A1A);
            StylePainter.circle(ctx, cx, cy, Math.max(1, r / 3), 0xFF1A1A1A);
            StylePainter.circle(ctx, cx, cy, Math.max(1, r / 3 - 1), 0xFFFFFFFF);
        });
    }

    // render-thread scratch of star() (no allocation per frame)
    private static final double[] SPX = new double[10], SPY = new double[10], SXS = new double[10];

    /** 2.4.0: crescent moon of radius r (silent mode on). */
    public static void moon(GuiGraphics ctx, int cx, int cy, int r, int color) {
        Draw.managed(ctx, () -> {
            double ox = cx + r * 0.55, oy = cy - r * 0.35, cut = r * 0.85;
            for (int dy = -r; dy <= r; dy++) for (int dx = -r; dx <= r; dx++) {
                double ex = cx + dx - ox, ey = cy + dy - oy;
                if (dx * dx + dy * dy <= r * r + r * 0.5 && ex * ex + ey * ey > cut * cut) ctx.fill(cx + dx, cy + dy, cx + dx + 1, cy + dy + 1, color);
            }
        });
    }

    /** 2.4.0: bell about 2r + 1 px high (silent mode off). */
    public static void bell(GuiGraphics ctx, int cx, int cy, int r, int color) {
        Draw.managed(ctx, () -> {
            for (int dy = -r; dy < r; dy++) {
                int half = dy < 0 ? (int) Math.round(r * 0.75 * Math.sqrt(Math.max(0, 1 - (double) dy * dy / (r * r)))) : dy < r - 1 ? (int) Math.round(r * 0.75) : r;
                ctx.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, color);
            }
            ctx.fill(cx - Math.max(0, r / 4), cy + r, cx + Math.max(0, r / 4) + 1, cy + r + 1, color);
        });
    }

    /** A five-pointed star (row fills). */
    public static void star(GuiGraphics ctx, int cx, int cy, int r, int color) {
        Draw.managed(ctx, () -> {
            double[] px = SPX, py = SPY, xs = SXS;
            for (int i = 0; i < 10; i++) {
                double a = -Math.PI / 2 + i * Math.PI / 5, rr = i % 2 == 0 ? r : r * 0.45;
                px[i] = cx + Math.cos(a) * rr;
                py[i] = cy + Math.sin(a) * rr;
            }
            for (int yy = cy - r; yy <= cy + r; yy++) { // scanline fill of the polygon
                double sy = yy + 0.5;
                int crossings = 0;
                for (int i = 0; i < 10; i++) {
                    int j = (i + 1) % 10;
                    if ((py[i] <= sy) != (py[j] <= sy)) xs[crossings++] = px[i] + (sy - py[i]) * (px[j] - px[i]) / (py[j] - py[i]);
                }
                java.util.Arrays.sort(xs, 0, crossings);
                for (int k = 0; k + 1 < crossings; k += 2) ctx.fill((int) Math.round(xs[k]), yy, (int) Math.round(xs[k + 1]), yy + 1, color);
            }
        });
    }
}
