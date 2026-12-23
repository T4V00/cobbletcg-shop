package dev.tcgshop.client.partners;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.TcgShop;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.story.DonArt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/**
 * 2.4.0: people on the phone who are not partners and never show a face: the Wholesaler (a silhouette in the back of the
 * van), Don Cobbledome (the light is behind him), Emma (a street under a lamp), Officer Jenny (a station desk) and Looker (the cab of a delivery van).
 */
public final class ContactArt {
    private ContactArt() {}

    public static final List<String> IDS = List.of("wholesaler", "don", "stranger", "emma", "jenny", "looker");
    private static final ResourceLocation WHOLESALER = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/gui/story/wholesaler_silhouette.png");
    private static final int SIZE = 256;

    public static boolean is(String face) {
        return face != null && IDS.contains(face);
    }

    /** The id the call pictures use: a partner, a contact, or "" (the legacy professor). */
    public static String face(CompoundTag ctx) {
        String p = ctx.getString("partner");
        if (dev.tcgshop.partners.Partners.find(p) != null) return p;
        String f = ctx.getString("face");
        return is(f) ? f : is(p) ? p : "";
    }

    public static Component name(String face) {
        return Component.translatable("tcgshop.contact." + face);
    }

    public static int accent(String face) {
        return switch (face) {
            case "wholesaler" -> 0xFFB7793A;
            case "don", "stranger" -> 0xFF7D8796;
            case "emma" -> 0xFFC06A7E;
            case "jenny" -> 0xFF4F7FC0;
            case "looker" -> 0xFF9A7B4F;
            default -> 0xFF5E8F86;
        };
    }

    public static void feed(GuiGraphics g, String face, int x, int y, int w, int h, double t) {
        switch (face) {
            case "don", "stranger" -> DonArt.feed(g, x, y, w, h, t);
            case "looker" -> { // 2.6.0: the cab of the van: the windscreen, the road coming, boxes on the passenger seat
                g.enableScissor(x, y, x + w, y + h);
                g.fillGradient(x, y, x + w, y + h, 0xFF2A2622, 0xFF15110E);
                int gx = x + w / 12, gw = w * 5 / 6, gy = y + h / 10, gh = h * 11 / 20;
                g.fillGradient(gx, gy, gx + gw, gy + gh / 2, 0xFF39455E, 0xFF8C7C78);
                g.fillGradient(gx, gy + gh / 2, gx + gw, gy + gh, 0xFF37382F, 0xFF24241F);
                int cx = gx + gw / 2;
                for (int i = 0; i < 6; i++) { // the lane marks run towards the camera
                    double k = (i / 6.0 + t * 0.35) % 1.0;
                    int ly = gy + gh / 2 + (int) (gh / 2.0 * k * k), lw = 1 + (int) (4 * k);
                    g.fill(cx - lw / 2, ly, cx - lw / 2 + lw, ly + 1 + (int) (5 * k), 0xFFE6DFC4);
                }
                g.fill(cx - 1, y, cx + 1, gy + 4, 0xFF15110E);
                Ui.rounded(g, cx - w / 14, gy + 2, w / 7, Math.max(4, h / 18), 2, 0xFF0E0C0A); // the mirror
                g.fill(x, y + h * 7 / 10, x + w, y + h, 0xFF3A322A);
                int r = Math.max(8, h / 6), wx = x + w / 4, wy = y + h * 9 / 10;
                Ui.rounded(g, wx - r, wy - r, r * 2, r * 2, r, 0xFF0F0D0C);
                Ui.rounded(g, wx - r + 3, wy - r + 3, r * 2 - 6, r * 2 - 6, r - 3, 0xFF3A322A);
                for (int i = 0; i < 3; i++) {
                    int bw = w / 7, bh = h / 7, bx = x + w - bw - w / 24 - i * 3, by = y + h - bh * (i + 1);
                    g.fill(bx, by, bx + bw, by + bh - 1, 0xFF9C7446);
                    g.fill(bx + bw / 2 - 1, by, bx + bw / 2 + 1, by + bh - 1, 0xFFC9A56B);
                }
                g.disableScissor();
            }
            case "emma" -> { // 2.6.0: she is always outside somebody's house: a street in the evening, one lamp, one lit door
                g.enableScissor(x, y, x + w, y + h);
                g.fillGradient(x, y, x + w, y + h, 0xFF2B3352, 0xFF7A5A68);
                int road = y + h * 4 / 5;
                for (int i = 0; i < 4; i++) {
                    int hw = w / 4 + 2, hx = x + i * w / 4 - 1, hh = h * (9 + (i * 5) % 4) / 20;
                    g.fill(hx, road - hh, hx + hw - 3, road, 0xFF1D2136);
                    for (int k = 0; k < 4; k++) if ((i * 3 + k) % 3 == 0) g.fill(hx + hw / 6 + (k % 2) * hw / 3, road - hh + 6 + (k / 2) * hh / 3, hx + hw / 6 + (k % 2) * hw / 3 + hw / 7, road - hh + 6 + (k / 2) * hh / 3 + hh / 8, 0xFFF2CF7A);
                }
                g.fillGradient(x, road, x + w, y + h, 0xFF3A3446, 0xFF221F2C);
                int lx = x + w * 3 / 4, ly = y + h / 4;
                boolean on = Math.sin(t * 0.9) > -0.97;
                g.fill(lx - 1, ly, lx + 1, road + 3, 0xFF0F1018);
                Ui.rounded(g, lx - w / 9, ly - w / 9, w * 2 / 9, w * 2 / 9, w / 9, on ? 0x28FFE0A0 : 0x08FFE0A0);
                Ui.rounded(g, lx - 4, ly - 4, 8, 8, 4, on ? 0xFFFFE9B8 : 0xFF6B6250);
                g.fillGradient(lx - w / 7, ly, lx + w / 7, road + h / 8, on ? 0x26FFE0A0 : 0, 0x00FFE0A0);
                g.disableScissor();
            }
            case "jenny" -> { // 2.6.0: the station at night: city lights behind a blind, a desk lamp, an empty chair
                g.enableScissor(x, y, x + w, y + h);
                g.fillGradient(x, y, x + w, y + h, 0xFF2C3344, 0xFF161A24);
                int wx = x + w / 8, wy = y + h / 8, ww = w / 2, wh = h / 2;
                g.fill(wx - 2, wy - 2, wx + ww + 2, wy + wh + 2, 0xFF4A3B2C);
                g.fillGradient(wx, wy, wx + ww, wy + wh, 0xFF1B2748, 0xFF4A4468);
                for (int i = 0; i < 9; i++) // windows across the street, one of them going on and off
                    if (i != 4 || Math.sin(t * 0.5) > 0) g.fill(wx + ww * (i * 2 + 1) / 20, wy + wh / 2 + (i * 7 % 5) * wh / 14, wx + ww * (i * 2 + 1) / 20 + 2, wy + wh / 2 + (i * 7 % 5) * wh / 14 + 3, 0xFFF2CF7A);
                for (int i = 1; i < 7; i++) g.fill(wx, wy + wh * i / 7, wx + ww, wy + wh * i / 7 + 1, 0x90D8D2C4);
                int dy = y + h * 5 / 6;
                g.fill(x, dy, x + w, y + h, 0xFF5A4029);
                int cx = x + w * 3 / 4, cw = Math.max(8, w / 7);
                g.fill(cx - cw, y + h / 2, cx + cw, dy, 0xFF3A2A22); // his chair
                g.fill(cx - cw + 2, y + h / 2 + 2, cx + cw - 2, dy, 0xFF6B4B36);
                g.fillGradient(x, dy - h / 5, x + w / 2, dy, 0x00FFD890, 0x38FFD890);
                g.disableScissor();
            }
            case "wholesaler" -> {
                g.enableScissor(x, y, x + w, y + h);
                g.fillGradient(x, y, x + w, y + h, 0xFF4A3421, 0xFF130D08);
                // the open van doors: street light behind stacked boxes
                int cx = x + w / 2, dw = w * 3 / 5;
                g.fillGradient(cx - dw / 2, y + h / 10, cx + dw / 2, y + h, 0xFFE0A860, 0xFF6E4824);
                g.fill(cx - 1, y + h / 10, cx + 1, y + h, 0x60130D08);
                for (int i = 0; i < 5; i++) {
                    int bw = w / 9, bh = h / 6, bx = x + (i < 3 ? w / 40 : w - bw - w / 40), by = y + h - bh * (i < 3 ? i + 1 : i - 2);
                    g.fill(bx, by, bx + bw, by + bh - 1, 0xFF2A1C10);
                    g.fill(bx + bw / 2 - 1, by, bx + bw / 2 + 1, by + bh - 1, 0xFF3B2918);
                }
                int s = Math.min(w, Math.round(h * 1.02f)), sway = (int) Math.round(Math.sin(t * 0.9) * 1.5);
                RenderSystem.enableBlend();
                g.blit(WHOLESALER, x + (w - s) / 2 + sway, y + h - s, s, s, 0, 0, SIZE, SIZE, SIZE, SIZE);
                RenderSystem.disableBlend();
                g.disableScissor();
            }
            default -> {
                g.enableScissor(x, y, x + w, y + h);
                g.fillGradient(x, y, x + w, y + h, 0xFF35302C, 0xFF1D1A18);
                int ww = w * 2 / 3, wh = h * 4 / 5, wx = x + (w - ww) / 2, wy = y + h / 12;
                g.fill(wx - 3, wy - 3, wx + ww + 3, wy + wh + 3, 0xFF6B5A48);
                g.fillGradient(wx, wy, wx + ww, wy + wh, 0xFF8FB4C4, 0xFFE8D9B8);
                g.fillGradient(wx, wy + wh * 3 / 4, wx + ww, wy + wh, 0xFF5D7F8C, 0xFF7FA3A6); // the sea
                for (int i = 0; i < 9; i++) {
                    int lw = 6 + (i * 13) % 17, lx = wx + (int) ((i * 61 + t * (3 + i % 3)) % Math.max(1, ww - lw));
                    g.fill(lx, wy + wh * 3 / 4 + 3 + (i * 7) % Math.max(1, wh / 4 - 5), lx + lw, wy + wh * 3 / 4 + 4 + (i * 7) % Math.max(1, wh / 4 - 5), 0x50FFFFFF);
                }
                g.fill(wx + ww / 2 - 1, wy, wx + ww / 2 + 2, wy + wh, 0xFF6B5A48);
                g.fill(wx, wy + wh / 2 - 1, wx + ww, wy + wh / 2 + 2, 0xFF6B5A48);
                int sw = (int) Math.round(Math.sin(t * 0.6) * 2); // the curtain moves
                g.fillGradient(wx - 6, wy - 3, wx + ww / 7 + sw, wy + wh + 3, 0xC0D8CDB8, 0xA0A89C86);
                g.disableScissor();
            }
        }
    }

    /** Round avatar. */
    public static void head(GuiGraphics g, String face, int cx, int cy, int r) {
        int s = Math.max(4, Math.round(r * 1.45f)); // the square inside the circle
        Ui.rounded(g, cx - r, cy - r, r * 2, r * 2, r, face.equals("don") || face.equals("stranger") ? 0xFF1A1C22 : face.equals("looker") ? 0xFF4A3D2C
                : face.equals("emma") ? 0xFF2B3352 : face.equals("jenny") ? 0xFF26313B : 0xFFC98F4E);
        switch (face) {
            case "don", "stranger" -> DonArt.head(g, cx - s / 2, cy - s / 2, s);
            case "looker" -> { // a van
                g.fill(cx - s / 3, cy - s / 5, cx + s / 8, cy + s / 5, 0xFFE8DDC8);
                g.fill(cx + s / 8, cy - s / 12, cx + s / 3, cy + s / 5, 0xFFC9A56B);
                Ui.rounded(g, cx - s / 4, cy + s / 9, s / 6, s / 6, s / 12, 0xFF15110E);
                Ui.rounded(g, cx + s / 10, cy + s / 9, s / 6, s / 6, s / 12, 0xFF15110E);
            }
            case "emma" -> { // the street lamp
                g.fill(cx - 1, cy - s / 5, cx + 1, cy + s / 3, 0xFF0F1018);
                Ui.rounded(g, cx - s / 5, cy - s * 2 / 5, s * 2 / 5, s * 2 / 5, s / 5, 0x50FFE0A0);
                Ui.rounded(g, cx - s / 9, cy - s * 3 / 10, s * 2 / 9, s * 2 / 9, s / 9, 0xFFFFE9B8);
            }
            case "jenny" -> { // the lit window
                g.fill(cx - s / 3, cy - s / 3, cx + s / 3, cy + s / 3, 0xFF4A3B2C);
                g.fill(cx - s / 3 + 1, cy - s / 3 + 1, cx + s / 3 - 1, cy + s / 3 - 1, 0xFFF2CF7A);
                for (int i = 1; i < 4; i++) g.fill(cx - s / 3 + 1, cy - s / 3 + s * i / 6, cx + s / 3 - 1, cy - s / 3 + s * i / 6 + 1, 0xFF8A6A3A);
            }
            case "wholesaler" -> {
                RenderSystem.enableBlend();
                g.blit(WHOLESALER, cx - s / 2, cy - s / 2, s, s, 0, 0, SIZE, SIZE, SIZE, SIZE);
                RenderSystem.disableBlend();
            }
            default -> {
                int q = s * 2 / 3;
                g.fillGradient(cx - q / 2, cy - q / 2, cx + q / 2, cy + q / 2, 0xFF8FB4C4, 0xFFE8D9B8);
                g.fill(cx, cy - q / 2, cx + 1, cy + q / 2, 0xFF6B5A48);
                g.fill(cx - q / 2, cy, cx + q / 2, cy + 1, 0xFF6B5A48);
            }
        }
    }
}
