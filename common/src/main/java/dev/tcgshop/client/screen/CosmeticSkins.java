package dev.tcgshop.client.screen;

import com.google.gson.JsonObject;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.client.ClientPtcg;
import dev.tcgshop.client.binder.StylePainter;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.duel.Cosmetics;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * 1.8.0: draws the cosmetics of the new kinds (duel/Cosmetics.Kind SLEEVE, PLAYMAT, BINDER_COVER, PHONE_FRAME).
 * <ul>
 *   <li>The equipped ids come from the League sync (ClientPtcg.league → "cos" → "equipped"), the same path as the
 *       equipped board; a duel view may carry its own "sleeveMe" / "sleeveOpp" / "playmat" (read by the duel screen).</li>
 *   <li>Each id maps to a generated texture (tools/gen_cosmetics_18.py → textures/gui/cosmetics/&lt;prefix&gt;/&lt;id&gt;.png)
 *       or, when the texture is missing, to a tint of the cosmetic's two colours. "classic" and unknown ids are the mod's
 *       default look: the draw methods return false and the caller draws what it always drew. Never a missing texture.</li>
 * </ul>
 */
public final class CosmeticSkins {
    private CosmeticSkins() {}

    /** Generated texture sizes (see tools/gen_cosmetics_18.py). */
    private static final int PLAYMAT_W = 256, PLAYMAT_H = 160, COVER_TILE = 64;

    private static final Map<String, ResourceLocation> TEX = new HashMap<>();

    /** The equipped id of a kind from the last League sync; "classic" before any sync. */
    public static String equipped(Cosmetics.Kind kind) {
        try {
            JsonObject L = ClientPtcg.league;
            if (L != null && L.has("cos")) {
                JsonObject c = L.getAsJsonObject("cos");
                if (c.has("equipped")) {
                    JsonObject eq = c.getAsJsonObject("equipped");
                    if (eq.has(kind.prefix) && !eq.get(kind.prefix).isJsonNull()) return eq.get(kind.prefix).getAsString();
                }
            }
        } catch (RuntimeException ignored) {}
        return "classic";
    }

    /** The cosmetic to draw, or null for the default look ("classic", empty or unknown id). */
    @Nullable
    public static Cosmetics.Extra skin(Cosmetics.Kind kind, @Nullable String id) {
        if (id == null || id.isEmpty() || id.equals("classic")) return null;
        return Cosmetics.extra(kind, id);
    }

    /** Its generated texture, or null when the resource is missing (the caller then tints). */
    @Nullable
    public static ResourceLocation texture(Cosmetics.Extra x) {
        ResourceLocation rl = TEX.computeIfAbsent(x.key(),
                k -> ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/gui/cosmetics/" + x.kind().prefix + "/" + x.id() + ".png"));
        return Draw.textureExists(rl) ? rl : null;
    }

    // ------------------------------------------------------------------ sleeves (card backs)

    /** A card back in the rectangle: the sleeve's art, its tint, or the classic back for the default. */
    public static void cardBack(GuiGraphics ctx, @Nullable String sleeveId, int x, int y, int w, int h) {
        if (!sleeve(ctx, sleeveId, x, y, w, h)) classicBack(ctx, x, y, w, h);
    }

    /** Draws a sleeve; false = default look (nothing drawn). */
    public static boolean sleeve(GuiGraphics ctx, @Nullable String id, int x, int y, int w, int h) {
        Cosmetics.Extra s = skin(Cosmetics.Kind.SLEEVE, id);
        if (s == null) return false;
        ResourceLocation tex = texture(s);
        if (tex != null) {
            Draw.texture(ctx, tex, x, y, w, h, 1f);
            return true;
        }
        int b = Math.max(1, Math.min(w, h) / 14);
        ctx.fill(x, y, x + w, y + h, s.trim());
        ctx.fillGradient(x + b, y + b, x + w - b, y + h - b, Ui.brighten(s.color(), 30), Ui.darken(s.color(), 45));
        int r = Math.max(2, Math.min(w, h) / 5), ccx = x + w / 2, ccy = y + h / 2;
        for (int dy = -r; dy <= r; dy++) { // a diamond emblem in the trim colour
            int half = r - Math.abs(dy);
            ctx.fill(ccx - half, ccy + dy, ccx + half + 1, ccy + dy + 1, s.trim());
        }
        return true;
    }

    /**
     * The default card back: the official one when the player uses official art and has that picture (like the packs and
     * card items do), else the mod's own (blue with a white rim and a capsule emblem).
     */
    public static void classicBack(GuiGraphics ctx, int x, int y, int w, int h) {
        if (!dev.masterball.api.client.art.CardArt.original() && dev.masterball.api.client.art.CardArt.officialBackPresent()
                && Draw.textureExists(dev.masterball.api.client.art.CardArt.back())) {
            Draw.texture(ctx, dev.masterball.api.client.art.CardArt.back(), x, y, w, h, 1f);
            return;
        }
        ctx.fill(x, y, x + w, y + h, 0xFFFFFFFF);
        ctx.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, 0xFF4C8DF0, 0xFF2856B8);
        int r = Math.max(2, Math.min(w, h) / 4), ccx = x + w / 2, ccy = y + h / 2;
        StylePainter.circle(ctx, ccx, ccy, r + 1, 0xFF1A2236);
        StylePainter.circle(ctx, ccx, ccy, r, 0xFFFFFFFF);
        for (int dy = -r; dy < 0; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy));
            ctx.fill(ccx - half, ccy + dy, ccx + half + 1, ccy + dy + 1, 0xFFFF4D6D);
        }
        ctx.fill(ccx - r, ccy, ccx + r + 1, ccy + 1, 0xFF1A2236);
        if (r >= 3) StylePainter.circle(ctx, ccx, ccy, Math.max(1, r / 3), 0xFFFFFFFF);
    }

    // ------------------------------------------------------------------ playmats

    /** Draws a playmat over the rectangle (art cropped to cover it, keeping its aspect); false = default look. */
    public static boolean playmat(GuiGraphics ctx, @Nullable String id, int x, int y, int w, int h, float alpha) {
        Cosmetics.Extra s = skin(Cosmetics.Kind.PLAYMAT, id);
        if (s == null || w <= 0 || h <= 0) return false;
        ResourceLocation tex = texture(s);
        if (tex != null) {
            int uw = PLAYMAT_W, vh = PLAYMAT_H;
            if (w * PLAYMAT_H > h * PLAYMAT_W) vh = Math.max(1, Math.round(PLAYMAT_W * h / (float) w)); // wider: crop top/bottom
            else uw = Math.max(1, Math.round(PLAYMAT_H * w / (float) h)); // taller: crop the sides
            ctx.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, alpha);
            ctx.blit(tex, x, y, w, h, (PLAYMAT_W - uw) / 2f, (PLAYMAT_H - vh) / 2f, uw, vh, PLAYMAT_W, PLAYMAT_H);
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
            return true;
        }
        Ui.roundGradient(ctx, x, y, w, h, withAlpha(Ui.brighten(s.color(), 20), alpha), withAlpha(Ui.darken(s.color(), 40), alpha));
        Ui.outline(ctx, x + 4, y + 4, w - 8, h - 8, withAlpha(s.trim(), alpha * 0.85f));
        ctx.fill(x + 8, y + h / 2, x + w - 8, y + h / 2 + 1, withAlpha(s.trim(), alpha * 0.55f));
        return true;
    }

    /** The default playmat as the duel shows it (light veil), for previews. */
    public static void classicPlaymat(GuiGraphics ctx, int x, int y, int w, int h) {
        ctx.fillGradient(x, y, x + w, y + h, 0xFFE9F2FB, 0xFFD3E4F4);
        Ui.outline(ctx, x + 3, y + 3, w - 6, h - 6, 0xAAFFFFFF);
        ctx.fill(x + 6, y + h / 2, x + w - 6, y + h / 2 + 1, 0x8870B4FF);
    }

    // ------------------------------------------------------------------ binder covers

    /** The collection binder's leather frame with a cover; false = default look (nothing drawn). */
    public static boolean binderCover(GuiGraphics ctx, @Nullable String id, int x, int y, int w, int h) {
        Cosmetics.Extra s = skin(Cosmetics.Kind.BINDER_COVER, id);
        if (s == null) return false;
        Ui.leather(ctx, x, y, w, h, Ui.brighten(s.color(), 10), Ui.darken(s.color(), 50));
        ResourceLocation tex = texture(s);
        if (tex != null && w > 4 && h > 4) {
            ctx.flush();
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.setShaderColor(1f, 1f, 1f, 0.92f);
            ctx.enableScissor(x + 2, y + 2, x + w - 2, y + h - 2);
            for (int ty = y + 2; ty < y + h - 2; ty += COVER_TILE)
                for (int tx = x + 2; tx < x + w - 2; tx += COVER_TILE)
                    ctx.blit(tex, tx, ty, COVER_TILE, COVER_TILE, 0f, 0f, COVER_TILE, COVER_TILE, COVER_TILE, COVER_TILE);
            ctx.disableScissor();
            RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        }
        stitches(ctx, x, y, w, h, withAlpha(s.trim(), 0.8f));
        return true;
    }

    /** The default collection binder leather (red), for previews. */
    public static void classicCover(GuiGraphics ctx, int x, int y, int w, int h) {
        Ui.leather(ctx, x, y, w, h, 0xFF7A2328, 0xFF471216);
    }

    private static void stitches(GuiGraphics ctx, int x, int y, int w, int h, int color) {
        for (int i = x + 6; i < x + w - 6; i += 6) {
            ctx.fill(i, y + 3, i + 3, y + 4, color);
            ctx.fill(i, y + h - 4, i + 3, y + h - 3, color);
        }
        for (int j = y + 6; j < y + h - 6; j += 6) {
            ctx.fill(x + 3, j, x + 4, j + 3, color);
            ctx.fill(x + w - 4, j, x + w - 3, j + 3, color);
        }
    }

    // ------------------------------------------------------------------ phone frames

    /** Default phone casing: outer edge top/bottom, middle top/bottom, inner top/bottom, top highlight, side buttons. */
    private static final int[] CLASSIC_CASING = {0xFF9AA0B2, 0xFF2A2D36, 0xFF5A6070, 0xFF1C1E26, 0xFF15161C, 0xFF07080A, 0x88FFFFFF, 0xFF6A7080};

    /** The phone casing colours of a frame (the default ones for "classic" / unknown ids). Phone frames are tinted only. */
    public static int[] phoneCasing(@Nullable String id) {
        Cosmetics.Extra s = skin(Cosmetics.Kind.PHONE_FRAME, id);
        if (s == null) return CLASSIC_CASING;
        int c = s.color(), tr = s.trim();
        return new int[]{Ui.brighten(tr, 10), Ui.darken(tr, 70), Ui.brighten(c, 25), Ui.darken(c, 55),
                Ui.lerpC(0xFF15161C, c, 0.55f), Ui.lerpC(0xFF07080A, c, 0.3f), withAlpha(Ui.brighten(tr, 60), 0.55f), tr};
    }

    /** A small phone with a frame's casing, for previews. */
    public static void phoneThumb(GuiGraphics ctx, @Nullable String id, int x, int y, int w, int h) {
        int[] k = phoneCasing(id);
        int r = Math.max(3, Math.min(w, h) / 6);
        Ui.roundedGradient(ctx, x, y, w, h, r, k[0], k[1]);
        Ui.roundedGradient(ctx, x + 1, y + 1, w - 2, h - 2, r, k[2], k[3]);
        Ui.roundedGradient(ctx, x + 3, y + 3, w - 6, h - 6, Math.max(2, r - 2), 0xFF2A3350, 0xFF0E1220);
        ctx.fill(x + w / 2 - w / 8, y + 4, x + w / 2 + w / 8, y + 6, 0xFF000000);
        ctx.fill(x + w, y + h / 4, x + w + 1, y + h / 4 + Math.max(3, h / 6), k[7]);
    }
}
