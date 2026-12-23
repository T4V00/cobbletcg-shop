package dev.tcgshop.poster.client;

import dev.tcgshop.TcgShop;
import dev.tcgshop.poster.PosterData;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: poster background layers. The 20 generated backgrounds ({@code textures/poster/bg/<id>.png},
 * tools/gen_poster_bg.py) have one cached render type each; {@code png:<file>} is the player's own picture from
 * {@code config/tcgshop/posters/backgrounds/} ({@link PosterImages}); {@code none} draws nothing. Also the plain white
 * texture used for vertex-coloured frames and plates.
 */
public final class PosterBackgrounds {
    private PosterBackgrounds() {}

    public static final ResourceLocation WHITE = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/poster/white.png");
    private static final Map<String, RenderType> TYPES = new HashMap<>();
    private static final Map<String, ResourceLocation> TEXTURES = new HashMap<>();
    private static RenderType white, glow;

    public static ResourceLocation texture(String id) {
        return TEXTURES.computeIfAbsent(id, k -> ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/poster/bg/" + k + ".png"));
    }

    /** Render type of a background id, or null (none / missing PNG / still loading). */
    @Nullable
    public static RenderType type(String bg) {
        if (bg == null || bg.isEmpty() || bg.equals("none")) return null;
        if (bg.startsWith("png:")) {
            PosterImages.Img i = PosterImages.get(PosterImages.BACKGROUNDS, bg.substring(4));
            return i == null ? null : i.cutout();
        }
        if (!PosterData.BACKGROUNDS.contains(bg)) return null;
        RenderType t = TYPES.get(bg);
        if (t == null) {
            t = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(texture(bg));
            TYPES.put(bg, t);
        }
        return t;
    }

    /** Opaque vertex-coloured quads (frames, plates, rods). */
    public static RenderType white() {
        if (white == null) white = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(WHITE);
        return white;
    }

    /** Translucent vertex-coloured quads (holo shimmer, neon halo). */
    public static RenderType glow() {
        if (glow == null) glow = dev.masterball.api.client.RenderTypeCache.entityTranslucent(WHITE);
        return glow;
    }
}
