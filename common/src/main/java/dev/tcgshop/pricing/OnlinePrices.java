package dev.tcgshop.pricing;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgShopConfig;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * 1.6.0: opt-in online price refresh (config/tcgshop.json {@code onlinePrices}, default false).
 *
 * <p>When enabled, the SERVER downloads {@link TcgShopConfig#onlinePricesUrl} (the masterball-api rolling "prices"
 * release, written daily by its GitHub Action with tools/fetch_prices.py) at most once per day, on a background thread
 * (connect 10 s, request 60 s, whole job 120 s, 20 MB cap). The file must have the tcgshop_prices format; it is
 * validated, cached at config/tcgshop-prices-online.json and layered over the bundled snapshot by
 * {@link PriceService#applyOnlineLayer} (a datapack that overrides a price still wins). Clients get the result through
 * the normal price sync (PriceSyncPayload). Any failure keeps the last good cache (at most {@link #MAX_STALE_DAYS} days
 * old) or else the bundled snapshot, with one log line.</p>
 */
public final class OnlinePrices {
    static final long MAX_BYTES = 20L * 1024 * 1024;
    static final int MIN_CARDS = 1000;
    static final long MAX_STALE_DAYS = 7;
    private static final long DAY_MS = 24L * 3600 * 1000;
    private static final int CHECK_TICKS = 20 * 60 * 10; // every 10 minutes: due? enabled/disabled since?
    private static final Pattern CARD_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.*-]{1,64}");

    private static final Path CACHE = Platform.INSTANCE.configDir().resolve("tcgshop-prices-online.json");
    /** Time of the last download attempt (success or not), so a failing URL is not retried more than once a day. */
    private static final Path STAMP = Platform.INSTANCE.configDir().resolve("tcgshop-prices-online.stamp");

    /** A validated price file. Maps use the PriceService key scheme (cards: id; sealed/medians: "set|key"). */
    record Layer(Map<String, Double> cards, Map<String, Double> sealed, Map<String, Double> medians, String generated) {}

    private static volatile Layer layer;
    private static volatile boolean busy;
    private static volatile MinecraftServer server;
    private static boolean registered;
    private static ExecutorService executor;

    private OnlinePrices() {}

    /** Called once from the price reload listener's constructor (common init, both loaders). */
    static synchronized void register() {
        if (registered) return;
        registered = true;
        ServerEvents.STARTED.register(s -> {
            server = s;
            check(s);
        });
        ServerEvents.STOPPED.register(s -> server = null);
        ServerEvents.TICK_END.register(s -> {
            if (s.getTickCount() % CHECK_TICKS == 0) check(s);
        });
    }

    /** The layer to apply now, or null (disabled, nothing downloaded, or older than the bundled snapshot). */
    static Layer active(String bundledGenerated) {
        Layer l = layer;
        if (l == null || !TcgShopConfig.INSTANCE.onlinePrices) return null;
        if (bundledGenerated != null && l.generated() != null && l.generated().compareTo(bundledGenerated) < 0) return null;
        return l;
    }

    /** Server thread. Starts the background job when enabled and due; drops the layer when the option was turned off. */
    private static void check(MinecraftServer s) {
        if (!TcgShopConfig.INSTANCE.onlinePrices) {
            if (layer != null) {
                layer = null;
                changed(s);
            }
            return;
        }
        if (busy) return;
        boolean due = System.currentTimeMillis() - lastAttempt() >= DAY_MS;
        if (!due && layer != null) return;
        busy = true;
        if (due) markAttempt(); // 1.6.0: before submitting, so a slow or stuck download is not queued again every check
        String url = TcgShopConfig.INSTANCE.onlinePricesUrl;
        CompletableFuture.supplyAsync(() -> load(url, due), executor())
                .orTimeout(120, TimeUnit.SECONDS)
                .whenComplete((l, err) -> {
                    busy = false;
                    if (err != null) {
                        Throwable c = err.getCause() != null ? err.getCause() : err;
                        TcgShop.LOGGER.warn("Online prices: refresh failed ({}); using {}",
                                c.getMessage() != null ? c.getMessage() : c.toString(),
                                layer != null ? "the last downloaded prices" : "the bundled prices");
                        return;
                    }
                    MinecraftServer now = server;
                    if (l == null || now != s) return;
                    now.execute(() -> {
                        if (l == layer) return;
                        layer = l;
                        changed(now);
                    });
                });
    }

    /** Re-applies the tables and sends them to every player. */
    private static void changed(MinecraftServer s) {
        PriceService.onlineLayerChanged();
        for (ServerPlayer p : s.getPlayerList().getPlayers()) TcgShop.syncPrices(p);
    }

    // ------------------------------------------------------------------ background job

    private static synchronized ExecutorService executor() {
        if (executor == null) executor = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "tcgshop-online-prices");
            t.setDaemon(true);
            return t;
        });
        return executor;
    }

    /**
     * Background thread: downloads when due (else reads the cache). On a failed download the last good cache is used
     * when it is at most MAX_STALE_DAYS old (one warning); otherwise the exception reaches check() (one warning).
     */
    private static Layer load(String url, boolean download) {
        if (download) {
            try {
                byte[] data = fetch(url);
                Layer l = parse(data);
                writeCache(data);
                TcgShop.LOGGER.info("Online prices: downloaded {} card prices (generated {})", l.cards().size(), l.generated());
                return l;
            } catch (Exception e) {
                Layer cached = readCache(MAX_STALE_DAYS * DAY_MS);
                if (cached == null) throw new RuntimeException(String.valueOf(e.getMessage() != null ? e.getMessage() : e), e);
                TcgShop.LOGGER.warn("Online prices: download failed ({}); using the cached file from {}", e, cached.generated());
                return cached;
            }
        }
        return readCache(MAX_STALE_DAYS * DAY_MS);
    }

    private static byte[] fetch(String url) throws IOException, InterruptedException {
        URI uri = URI.create(url);
        if (!"https".equalsIgnoreCase(uri.getScheme())) throw new IOException("only https URLs are allowed");
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(10))
                .followRedirects(HttpClient.Redirect.NORMAL) // GitHub release assets redirect to their CDN (https only)
                .build();
        HttpRequest req = HttpRequest.newBuilder(uri)
                .timeout(Duration.ofSeconds(60))
                .header("User-Agent", "MasterBallTradersCo-prices")
                .header("Accept", "application/json, application/octet-stream")
                .GET().build();
        HttpResponse<InputStream> resp = client.send(req, HttpResponse.BodyHandlers.ofInputStream());
        // 1.6.0: the request timeout only covers the headers; a body that trickles in is cut off after 90 s
        InputStream body = resp.body();
        java.util.concurrent.atomic.AtomicBoolean done = new java.util.concurrent.atomic.AtomicBoolean();
        CompletableFuture.delayedExecutor(90, TimeUnit.SECONDS).execute(() -> {
            if (!done.get()) try { body.close(); } catch (IOException ignored) {}
        });
        try (InputStream in = body) {
            if (resp.statusCode() != 200) throw new IOException("HTTP " + resp.statusCode());
            long len = resp.headers().firstValueAsLong("Content-Length").orElse(-1);
            if (len > MAX_BYTES) throw new IOException("file too large (" + len + " bytes)");
            byte[] data = in.readNBytes((int) MAX_BYTES + 1);
            if (data.length > MAX_BYTES) throw new IOException("file larger than " + MAX_BYTES + " bytes");
            return data;
        } finally {
            done.set(true);
        }
    }

    private static boolean isCard(String id) {
        net.minecraft.resources.ResourceLocation rl = net.minecraft.resources.ResourceLocation.tryParse(id);
        return rl != null && net.minecraft.core.registries.BuiltInRegistries.ITEM.containsKey(rl);
    }

    /** Validates the tcgshop_prices format. Bad entries are skipped; more than 10 % bad (or too few cards) rejects the file. */
    static Layer parse(byte[] data) throws IOException {
        JsonElement rootEl;
        try {
            rootEl = JsonParser.parseString(new String(data, StandardCharsets.UTF_8));
        } catch (RuntimeException e) {
            throw new IOException("not JSON: " + e.getMessage());
        }
        if (!rootEl.isJsonObject()) throw new IOException("not a JSON object");
        JsonObject root = rootEl.getAsJsonObject();
        if (!root.has("cards_usd") || !root.get("cards_usd").isJsonObject()) throw new IOException("no cards_usd object");
        int[] bad = {0};
        Map<String, Double> cards = new HashMap<>();
        for (Map.Entry<String, JsonElement> e : root.getAsJsonObject("cards_usd").entrySet()) {
            Double v = price(e.getValue());
            // 1.6.0: only cards that exist here, so a bad or huge file can't inflate the synced price table
            if (v != null && CARD_ID.matcher(e.getKey()).matches() && isCard(e.getKey())) cards.put(e.getKey(), v);
            else bad[0]++;
        }
        if (cards.size() < MIN_CARDS) throw new IOException("only " + cards.size() + " card prices");
        if (bad[0] * 10 > cards.size() + bad[0]) throw new IOException(bad[0] + " invalid card prices");
        Map<String, Double> sealed = nested(root, "sealed_usd", bad), medians = nested(root, "rarity_median_usd", bad);
        String gen = root.has("generated") && root.get("generated").isJsonPrimitive() ? root.get("generated").getAsString() : null;
        if (gen != null && !gen.matches("\\d{4}-\\d{2}-\\d{2}.*")) gen = null;
        return new Layer(Collections.unmodifiableMap(cards), Collections.unmodifiableMap(sealed),
                Collections.unmodifiableMap(medians), gen);
    }

    private static Map<String, Double> nested(JsonObject root, String key, int[] bad) {
        Map<String, Double> out = new HashMap<>();
        if (!root.has(key) || !root.get(key).isJsonObject()) return out;
        for (Map.Entry<String, JsonElement> s : root.getAsJsonObject(key).entrySet()) {
            if (!s.getValue().isJsonObject() || !KEY.matcher(s.getKey()).matches()) { bad[0]++; continue; }
            for (Map.Entry<String, JsonElement> k : s.getValue().getAsJsonObject().entrySet()) {
                Double v = price(k.getValue());
                if (v != null && KEY.matcher(k.getKey()).matches()) out.put(s.getKey() + "|" + k.getKey(), v);
                else bad[0]++;
            }
        }
        return out;
    }

    private static Double price(JsonElement el) {
        if (el == null || !el.isJsonPrimitive() || !el.getAsJsonPrimitive().isNumber()) return null;
        double v = el.getAsDouble();
        return Double.isFinite(v) && v > 0 && v < 10_000_000 ? v : null;
    }

    // ------------------------------------------------------------------ disk

    private static Layer readCache(long maxAgeMs) {
        try {
            if (!Files.isRegularFile(CACHE)) return null;
            if (System.currentTimeMillis() - Files.getLastModifiedTime(CACHE).toMillis() > maxAgeMs) return null;
            if (Files.size(CACHE) > MAX_BYTES) return null;
            return parse(Files.readAllBytes(CACHE));
        } catch (Exception e) {
            return null; // a broken cache is just ignored (the next download replaces it)
        }
    }

    private static void writeCache(byte[] data) throws IOException {
        Path tmp = CACHE.resolveSibling(CACHE.getFileName() + ".tmp");
        Files.write(tmp, data);
        try {
            Files.move(tmp, CACHE, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException e) {
            Files.move(tmp, CACHE, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static long lastAttempt() {
        try {
            return Files.isRegularFile(STAMP) ? Long.parseLong(Files.readString(STAMP).trim()) : 0;
        } catch (Exception e) {
            return 0;
        }
    }

    private static void markAttempt() {
        try {
            Files.writeString(STAMP, Long.toString(System.currentTimeMillis()));
        } catch (IOException ignored) {
            // read-only config folder: at worst one attempt per server start
        }
    }
}
