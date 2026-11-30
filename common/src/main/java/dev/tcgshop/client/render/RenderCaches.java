package dev.tcgshop.client.render;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.TcgShop;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;

/**
 * 1.4.0 (O, A2-03): generation counter of the per-frame text caches of the world renderers (slab labels, booster box
 * names, paper price tags). Every cached text / width remembers the generation it was built in and is rebuilt when it
 * changes: on a resource reload (fonts, language files), while a loading overlay is up and on the first call after it
 * (a frame may draw between two reload listeners), and when the language code or the font options (Force Unicode Font,
 * Japanese Glyph Variants) change.
 */
public final class RenderCaches {
    private static int gen;
    private static boolean wasOverlay;
    private static String lang;
    private static int fontFlags = -1;

    private RenderCaches() {}

    /** From TcgShopClient init. */
    public static void initClient() {
        ClientPlatform.INSTANCE.clientReloadListener(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "render_text_caches"), manager -> invalidate());
        ClientEvents.DISCONNECT.register(mc -> mc.execute(() -> {
            invalidate();
            ShopRenderers.clearClientCaches();
            ClientCull.clear();
        }));
    }

    public static void invalidate() {
        gen++;
    }

    /** The current generation (render thread). */
    public static int gen() {
        Minecraft mc = Minecraft.getInstance();
        boolean overlay = mc.getOverlay() != null;
        if (overlay || wasOverlay) {
            gen++;
            wasOverlay = overlay;
        }
        String l = mc.options == null ? null : mc.options.languageCode;
        if (l != lang) {
            if (l == null || !l.equals(lang)) gen++;
            lang = l;
        }
        // Force Unicode Font / Japanese Glyph Variants change glyph widths without a resource reload or overlay
        int f = mc.options == null ? 0 : (mc.options.forceUnicodeFont().get() ? 1 : 0) | (mc.options.japaneseGlyphVariants().get() ? 2 : 0);
        if (f != fontFlags) {
            gen++;
            fontFlags = f;
        }
        return gen;
    }
}
