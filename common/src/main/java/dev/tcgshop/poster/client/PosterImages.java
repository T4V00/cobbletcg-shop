package dev.tcgshop.poster.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.poster.PosterData;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: the player's own poster PNGs, read from {@code config/tcgshop/posters/pokemon/} (art) and
 * {@code config/tcgshop/posters/backgrounds/} (backgrounds). Only the file NAME is stored in the poster and synced;
 * the picture is never sent between server and client, so other players see it only if they have the same file
 * (otherwise a silhouette / no background). Files are read and downscaled (max 512 px) on a background thread, then
 * uploaded as {@link DynamicTexture}s on the render thread (client tick); at most {@link #MAX} are kept (LRU) and all
 * are freed on disconnect. This replaces the roadmap's virtual resource pack (a pack source needs per-loader code).
 */
public final class PosterImages {
    private PosterImages() {}

    public static final String ART = "pokemon", BACKGROUNDS = "backgrounds";
    static final int MAX = 32, MAX_SIDE = 512;
    /**
     * 2.0.0: hard cap. Pictures drawn in the last two client ticks are never evicted (that made more than MAX visible
     * pictures reload from disk forever); the cache may then grow past MAX up to HARD_MAX, beyond which new pictures
     * simply are not loaded (silhouette / no background) until some go out of view.
     */
    static final int HARD_MAX = 96;
    private static final long MAX_BYTES = 8L << 20;

    /** A loaded picture: its texture, aspect (w / h) and both render types. */
    public record Img(ResourceLocation tex, float aspect, RenderType cutout) {}

    private record Loaded(String key, NativeImage image) {}

    private static final LinkedHashMap<String, Img> CACHE = new LinkedHashMap<>(MAX, 0.75f, true);
    private static final Set<String> MISSING = new HashSet<>(), LOADING = new HashSet<>();
    private static final ConcurrentLinkedQueue<Loaded> READY = new ConcurrentLinkedQueue<>();
    private static final Map<String, List<String>> LISTS = new HashMap<>();
    private static int counter, generation;
    /** 2.0.0: client tick of the last get() per cached key (eviction skips pictures still in view). */
    private static final Map<String, Integer> LAST_USE = new HashMap<>();
    private static int now;

    public static Path dir(String sub) {
        return Platform.INSTANCE.configDir().resolve("tcgshop").resolve("posters").resolve(sub);
    }

    /** PNG file names in that folder, sorted (re-read by {@link #refresh}); creates the folders on first use. */
    public static List<String> list(String sub) {
        List<String> l = LISTS.get(sub);
        if (l != null) return l;
        List<String> out = new ArrayList<>();
        Path d = dir(sub);
        try {
            Files.createDirectories(d);
            try (DirectoryStream<Path> ds = Files.newDirectoryStream(d, "*.{png,PNG}")) {
                for (Path p : ds) {
                    String n = p.getFileName().toString();
                    if (PosterData.validFile(n) && Files.isRegularFile(p) && out.size() < 500) out.add(n);
                }
            }
        } catch (IOException | RuntimeException e) {
            TcgShop.LOGGER.debug("[posters] could not list {}: {}", d, e.toString());
        }
        out.sort(String.CASE_INSENSITIVE_ORDER);
        l = Collections.unmodifiableList(out);
        LISTS.put(sub, l);
        return l;
    }

    /** Forget the folder listings and missing files (the editor reopens / "refresh" button). */
    public static void refresh() {
        LISTS.clear();
        MISSING.clear();
    }

    /** The loaded picture, or null (missing, failed or still loading: a load is started). Render thread. */
    @Nullable
    public static Img get(String sub, String file) {
        String key = sub + "/" + file;
        Img i = CACHE.get(key);
        if (i != null) {
            LAST_USE.put(key, now);
            return i;
        }
        if (MISSING.contains(key) || LOADING.contains(key)) return null;
        if (CACHE.size() + LOADING.size() >= HARD_MAX) return null; // 2.0.0: full of pictures in view, no thrash
        if (!PosterData.validFile(file)) {
            MISSING.add(key);
            return null;
        }
        LOADING.add(key);
        Path p = dir(sub).resolve(file);
        int gen = generation;
        Util.backgroundExecutor().execute(() -> {
            NativeImage img = null;
            try {
                if (!p.normalize().startsWith(dir(sub).normalize()) || !Files.isRegularFile(p) || Files.size(p) > MAX_BYTES) throw new IOException("missing or too big");
                try (InputStream in = Files.newInputStream(p)) {
                    img = NativeImage.read(in);
                }
                img = downscale(img);
            } catch (IOException | RuntimeException e) {
                if (img != null) img.close();
                img = null;
            }
            if (gen == generation) READY.add(new Loaded(key, img));
            else if (img != null) img.close();
        });
        return null;
    }

    /** Is that file missing / unreadable on this client? */
    public static boolean missing(String sub, String file) {
        return MISSING.contains(sub + "/" + file);
    }

    private static NativeImage downscale(NativeImage img) {
        int w = img.getWidth(), h = img.getHeight();
        if (w <= MAX_SIDE && h <= MAX_SIDE) return img;
        float k = MAX_SIDE / (float) Math.max(w, h);
        NativeImage out = new NativeImage(Math.max(1, Math.round(w * k)), Math.max(1, Math.round(h * k)), false);
        img.resizeSubRectTo(0, 0, w, h, out);
        img.close();
        return out;
    }

    /** Client tick: upload what finished loading. */
    public static void tick(Minecraft mc) {
        now++;
        Loaded l;
        while ((l = READY.poll()) != null) {
            LOADING.remove(l.key);
            if (l.image == null) {
                MISSING.add(l.key);
                continue;
            }
            try {
                DynamicTexture t = new DynamicTexture(l.image);
                ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "dynamic/poster_png_" + (counter++));
                mc.getTextureManager().register(loc, t);
                CACHE.put(l.key, new Img(loc, l.image.getWidth() / (float) Math.max(1, l.image.getHeight()), dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(loc)));
                LAST_USE.put(l.key, now);
            } catch (RuntimeException e) {
                l.image.close();
                MISSING.add(l.key);
            }
        }
        // 2.0.0: evict least recently drawn, but never a picture drawn in the last two ticks (access order: once the
        // eldest is recent, all are)
        Iterator<Map.Entry<String, Img>> it = CACHE.entrySet().iterator();
        while (CACHE.size() > MAX && it.hasNext()) {
            Map.Entry<String, Img> e = it.next();
            Integer last = LAST_USE.get(e.getKey());
            if (last != null && now - last <= 2) break;
            it.remove();
            LAST_USE.remove(e.getKey());
            mc.getTextureManager().release(e.getValue().tex());
        }
    }

    /** Disconnect: free every texture. */
    public static void clear() {
        generation++;
        Minecraft mc = Minecraft.getInstance();
        for (Img i : CACHE.values()) mc.getTextureManager().release(i.tex());
        CACHE.clear();
        LAST_USE.clear();
        LOADING.clear();
        MISSING.clear();
        LISTS.clear();
        Loaded l;
        while ((l = READY.poll()) != null) if (l.image != null) l.image.close();
    }
}
