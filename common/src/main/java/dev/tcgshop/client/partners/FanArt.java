package dev.tcgshop.client.partners;

import com.mojang.blaze3d.platform.NativeImage;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.partners.FanArtMeta;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 2.3.0 (partners phase 4): the fan art slot. Players drop images into {@code <game>/masterball/partner_fanart/<partner>/}
 * ({@code name.png} + {@code name.json} with the artist, see {@link FanArtMeta}); they join the partner's picture pool like
 * approved cards and are ALWAYS drawn with a discreet "Art: &lt;artist&gt;" credit. Nothing is bundled or downloaded: the
 * folder is only read. Rescanned at most every few seconds when its listing changed (render thread; a handful of files).
 */
public final class FanArt {
    private FanArt() {}

    /** One loaded fan art image. aspect = width / height. */
    public record Entry(String partner, String key, ResourceLocation tex, float aspect, FanArtMeta.Meta meta) {}

    private static final long RESCAN_MS = 5000;
    private static final long MAX_BYTES = 8L << 20, MAX_JSON = 16 << 10;
    private static final int MAX_SIDE = 4096, MAX_PER_PARTNER = 32;

    private static Map<String, List<Entry>> byPartner = Map.of();
    private static final List<ResourceLocation> LOADED = new ArrayList<>();
    private static long lastScan = -RESCAN_MS;
    private static String signature = "";
    private static int problems;

    public static Path dir() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("masterball").resolve("partner_fanart");
    }

    /** The partner's credited fan art (empty when the slot is off or the folder is empty). */
    public static List<Entry> of(String partner) {
        if (!CallsConfig.INSTANCE.fanArt || partner == null || partner.isEmpty()) return List.of();
        maybeScan();
        return byPartner.getOrDefault(partner, List.of());
    }

    /** Images skipped in the last scan (no sidecar / artist, too big, unreadable): shown in the Partner app. */
    public static int problems() {
        return problems;
    }

    /** Forces a rescan on the next use (the Partner app's «Reload»). */
    public static void invalidate() {
        lastScan = -RESCAN_MS;
        signature = "";
    }

    private static void maybeScan() {
        long now = Util.getMillis();
        if (now - lastScan < RESCAN_MS) return;
        lastScan = now;
        Path root = dir();
        String sig;
        try {
            if (!Files.isDirectory(root)) {
                Files.createDirectories(root); // an empty slot to drop images into (nothing is ever downloaded)
            }
            sig = listing(root);
        } catch (Exception e) {
            sig = "";
        }
        if (sig.equals(signature)) return;
        signature = sig;
        reload(root);
    }

    /** Names, sizes and dates of every file: cheap change detection. */
    private static String listing(Path root) throws Exception {
        StringBuilder sb = new StringBuilder();
        try (DirectoryStream<Path> parts = Files.newDirectoryStream(root)) {
            for (Path p : parts) {
                if (!Files.isDirectory(p)) continue;
                try (DirectoryStream<Path> files = Files.newDirectoryStream(p)) {
                    for (Path f : files) sb.append(p.getFileName()).append('/').append(f.getFileName()).append(':').append(Files.size(f))
                            .append(':').append(Files.getLastModifiedTime(f).toMillis()).append(';');
                }
            }
        }
        return sb.toString();
    }

    private static void reload(Path root) {
        var tm = Minecraft.getInstance().getTextureManager();
        for (ResourceLocation rl : LOADED) tm.release(rl);
        LOADED.clear();
        Map<String, List<Entry>> out = new HashMap<>();
        int bad = 0;
        try (DirectoryStream<Path> parts = Files.newDirectoryStream(root)) {
            for (Path p : parts) {
                String partner = p.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!Files.isDirectory(p) || !FanArtMeta.validFolder(partner)) continue;
                List<Path> images = new ArrayList<>();
                try (DirectoryStream<Path> files = Files.newDirectoryStream(p, "*.png")) {
                    for (Path f : files) images.add(f);
                }
                images.sort(null);
                List<Entry> list = new ArrayList<>();
                for (Path img : images) {
                    if (list.size() >= MAX_PER_PARTNER) break;
                    Entry e = load(partner, img, list.size());
                    if (e == null) bad++;
                    else list.add(e);
                }
                if (!list.isEmpty()) out.put(partner, List.copyOf(list));
            }
        } catch (Exception e) {
            TcgShop.LOGGER.debug("[partners] fan art folder unreadable: {}", e.toString());
        }
        byPartner = out;
        problems = bad;
    }

    private static Entry load(String partner, Path img, int n) {
        String file = img.getFileName().toString();
        Path json = img.resolveSibling(file.substring(0, file.length() - 4) + ".json");
        try {
            if (!Files.isRegularFile(json) || Files.size(json) > MAX_JSON || Files.size(img) > MAX_BYTES) {
                TcgShop.LOGGER.warn("[partners] fan art {} skipped: needs a {} sidecar with the artist (and at most 8 MB)", img, json.getFileName());
                return null;
            }
            String sidecar = Files.readString(json, StandardCharsets.UTF_8);
            NativeImage image;
            try (InputStream in = Files.newInputStream(img)) {
                image = NativeImage.read(in);
            }
            if (image.getWidth() <= 0 || image.getHeight() <= 0 || image.getWidth() > MAX_SIDE || image.getHeight() > MAX_SIDE) {
                image.close();
                TcgShop.LOGGER.warn("[partners] fan art {} skipped: larger than {} px", img, MAX_SIDE);
                return null;
            }
            float aspect = image.getWidth() / (float) image.getHeight();
            FanArtMeta.Meta meta;
            try {
                meta = FanArtMeta.parse(sidecar, aspect);
            } catch (IllegalArgumentException ex) {
                image.close();
                TcgShop.LOGGER.warn("[partners] fan art {} skipped: {}", json, ex.getMessage());
                return null;
            }
            DynamicTexture tex = new DynamicTexture(image);
            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "dynamic/fanart/" + partner + "/" + n);
            Minecraft.getInstance().getTextureManager().register(rl, tex);
            tex.setFilter(true, false);
            LOADED.add(rl);
            return new Entry(partner, "fan:" + partner + "/" + file, rl, aspect, meta);
        } catch (Exception ex) {
            TcgShop.LOGGER.warn("[partners] fan art {} skipped: {}", img, ex.toString());
            return null;
        }
    }
}
