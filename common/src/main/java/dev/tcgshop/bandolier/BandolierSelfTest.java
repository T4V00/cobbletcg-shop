package dev.tcgshop.bandolier;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import dev.tcgshop.TcgShop;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * 2.3.0 selftest "bandolier" (pure; runs on a dedicated server too):
 * <ul>
 *   <li>storage math: cap, deposit / withdraw, partial deposits, no negative counts, no int overflow with huge or
 *       negative requests, a count above a lowered cap is kept (never cut) but takes no more;</li>
 *   <li>BandolierData: sanitised on creation (zero / negative / blank dropped), immutable, codec + packet round trip;</li>
 *   <li>the item + component are registered, the default stack is empty with ground pickup on;</li>
 *   <li>ball detection: Cobblemon balls yes (when Cobblemon is loaded), vanilla items and the bandolier itself no,
 *       renamed balls are refused;</li>
 *   <li>assets (model, texture, recipe, Accessories tags) and the tcgshop.bandolier.* texts in en_us and es_es.</li>
 * </ul>
 */
public final class BandolierSelfTest {
    private BandolierSelfTest() {}

    private static int ok, fail;
    private static String firstFail;

    public static String run() {
        ok = 0;
        fail = 0;
        firstFail = null;
        try {
            math();
            data();
            items();
            assets();
            lang();
        } catch (RuntimeException ex) {
            fail++;
            if (firstFail == null) firstFail = "exception " + ex;
            TcgShop.LOGGER.error("[selftest] bandolier FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail) + (firstFail == null ? "" : " first failure: " + firstFail);
    }

    private static void math() {
        check("deposit into empty", BandolierMath.acceptable(0, 64, 300) == 64);
        check("deposit partial at cap", BandolierMath.acceptable(280, 64, 300) == 20);
        check("deposit when full", BandolierMath.acceptable(300, 5, 300) == 0);
        check("deposit above lowered cap", BandolierMath.acceptable(400, 5, 300) == 0);
        check("deposit negative", BandolierMath.acceptable(10, -5, 300) == 0);
        check("deposit zero cap", BandolierMath.acceptable(0, 5, 0) == 0);
        check("deposit huge", BandolierMath.acceptable(0, Integer.MAX_VALUE, 300) == 300);
        check("deposit negative stored", BandolierMath.acceptable(-50, 10, 300) == 10);
        check("deposit huge cap no overflow", BandolierMath.acceptable(Integer.MAX_VALUE - 1, Integer.MAX_VALUE, Integer.MAX_VALUE) == 1);
        check("withdraw some", BandolierMath.withdrawable(100, 64) == 64);
        check("withdraw more than stored", BandolierMath.withdrawable(10, 64) == 10);
        check("withdraw negative", BandolierMath.withdrawable(10, -3) == 0);
        check("withdraw from empty", BandolierMath.withdrawable(0, 1) == 0);
        check("withdraw huge", BandolierMath.withdrawable(300, Integer.MAX_VALUE) == 300);

        Map<String, Integer> m = new HashMap<>();
        m = BandolierMath.with(m, "a:b", 200, 300);
        check("with add", m.get("a:b") == 200);
        m = BandolierMath.with(m, "a:b", 500, 300);
        check("with clamps to cap", m.get("a:b") == 300);
        m = BandolierMath.with(m, "a:b", -1000, 300);
        check("with never negative (entry removed)", !m.containsKey("a:b"));
        m = BandolierMath.with(m, "a:b", Long.MAX_VALUE, 300);
        check("with long overflow", m.get("a:b") == 300);
        check("with long overflow on a count", BandolierMath.with(Map.of("a:b", 5), "a:b", Long.MAX_VALUE, 300).get("a:b") == 300);
        m = BandolierMath.with(Map.of("a:b", 450), "a:b", -10, 300);
        check("with keeps count above lowered cap", m.get("a:b") == 440);
        m = BandolierMath.with(Map.of("a:b", 450), "a:b", 10, 300);
        check("with no growth above lowered cap", m.get("a:b") == 450);
        Map<String, Integer> dirty = new HashMap<>();
        dirty.put("x:y", 0);
        dirty.put("x:z", -4);
        dirty.put("", 5);
        dirty.put("x:w", 7);
        check("clean", BandolierMath.clean(dirty).equals(Map.of("x:w", 7)));
        check("total long", BandolierMath.total(Map.of("a", Integer.MAX_VALUE, "b", Integer.MAX_VALUE)) == 2L * Integer.MAX_VALUE);

        // a full session: 3 deposits, 2 withdrawals = always the same as plain arithmetic within [0, cap]
        int stored = 0, cap = 300, inHand = 500;
        for (int k = 0; k < 3; k++) {
            int n = BandolierMath.acceptable(stored, Math.min(64, inHand), cap);
            stored += n;
            inHand -= n;
        }
        check("session deposits", stored == 192 && inHand == 308);
        int t1 = BandolierMath.withdrawable(stored, 64), t2 = BandolierMath.withdrawable(stored - t1, 1000);
        check("session withdrawals", t1 == 64 && t2 == 128 && stored - t1 - t2 == 0);
        check("conservation", inHand + t1 + t2 == 500);
    }

    private static void data() {
        Map<String, Integer> dirty = new HashMap<>();
        dirty.put("cobblemon:poke_ball", 12);
        dirty.put("cobblemon:great_ball", 0);
        BandolierData d = new BandolierData(dirty, false);
        check("data sanitised", d.balls().size() == 1 && d.count("cobblemon:poke_ball") == 12);
        boolean immutable;
        try {
            d.balls().put("x", 1);
            immutable = false;
        } catch (UnsupportedOperationException ex) {
            immutable = true;
        }
        check("data immutable", immutable);
        BandolierData d2 = d.add("cobblemon:great_ball", 50, 300).add("cobblemon:poke_ball", -20, 300);
        check("data add", d2.count("cobblemon:great_ball") == 50 && d2.count("cobblemon:poke_ball") == 0 && !d2.autoPickup());
        check("data original unchanged", d.count("cobblemon:poke_ball") == 12);
        check("data total", d2.total() == 50);
        JsonElement enc = BandolierData.CODEC.encodeStart(JsonOps.INSTANCE, d2).getOrThrow();
        BandolierData back = BandolierData.CODEC.parse(JsonOps.INSTANCE, enc).getOrThrow();
        check("codec round trip", back.equals(d2));
        BandolierData old = BandolierData.CODEC.parse(JsonOps.INSTANCE, new JsonObject()).getOrThrow();
        check("codec empty -> defaults", old.balls().isEmpty() && old.autoPickup());
        ByteBuf buf = Unpooled.buffer();
        try {
            BandolierData.PACKET_CODEC.encode(buf, d2);
            check("packet round trip", BandolierData.PACKET_CODEC.decode(buf).equals(d2));
        } finally {
            buf.release();
        }
        check("toggle", d2.withAutoPickup(true).autoPickup() && d2.withAutoPickup(true).balls().equals(d2.balls()));
    }

    private static void items() {
        check("item registered", BuiltInRegistries.ITEM.getKey(BallBandolier.ITEM).toString().equals("tcgshop:ball_bandolier"));
        check("component registered", BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(BallBandolier.DATA) != null);
        ItemStack st = new ItemStack(BallBandolier.ITEM);
        check("default empty + auto", BallBandolier.data(st).total() == 0 && BallBandolier.data(st).autoPickup());
        check("stacks to 1", st.getMaxStackSize() == 1);
        check("bandolier is not a ball", !BallBandolier.isBallItem(BallBandolier.ITEM));
        check("dirt is not a ball", !BallBandolier.isBallItem(Items.DIRT) && !BallBandolier.accepts(new ItemStack(Items.DIRT)));
        check("empty stack refused", !BallBandolier.accepts(ItemStack.EMPTY));
        check("unknown id", BallBandolier.item("nope:nothing") == null && BallBandolier.item("not a key!") == null);
        ResourceLocation pb = ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_ball");
        if (BuiltInRegistries.ITEM.containsKey(pb)) {
            var ball = BuiltInRegistries.ITEM.get(pb);
            check("poke ball is a ball", BallBandolier.isBallItem(ball));
            check("poke ball accepted", BallBandolier.accepts(new ItemStack(ball, 64)));
            ItemStack named = new ItemStack(ball);
            named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Lucky"));
            check("renamed ball refused", !BallBandolier.accepts(named));
            check("all ball ids hold poke_ball", BallBandolier.allBallIds().contains("cobblemon:poke_ball"));
            ResourceLocation mb = ResourceLocation.fromNamespaceAndPath("cobblemon", "master_ball");
            if (BuiltInRegistries.ITEM.containsKey(mb)) check("master ball is a ball", BallBandolier.isBallItem(BuiltInRegistries.ITEM.get(mb)));
        }
        check("ids unique", BallBandolier.allBallIds().size() == new java.util.HashSet<>(BallBandolier.allBallIds()).size());
    }

    private static void assets() {
        check("item model", exists("/assets/tcgshop/models/item/ball_bandolier.json"));
        check("item texture", exists("/assets/tcgshop/textures/item/ball_bandolier.png"));
        check("recipe", exists("/data/tcgshop/recipe/ball_bandolier.json"));
        JsonObject belt = json("/data/accessories/tags/item/belt.json");
        check("accessories belt tag", belt != null && belt.toString().contains("tcgshop:ball_bandolier"));
    }

    private static void lang() {
        String[] keys = {"item.tcgshop.ball_bandolier", "key.tcgshop.open_bandolier", "tcgshop.bandolier.title", "tcgshop.bandolier.msg.none",
                "tcgshop.bandolier.tip.total", "tcgshop.bandolier.deposit_all", "tcgshop.bandolier.auto.on", "tcgshop.bandolier.hint"};
        for (String l : new String[]{"en_us", "es_es"}) {
            JsonObject j = json("/assets/tcgshop/lang/" + l + ".json");
            if (!check(l + " lang file", j != null)) continue;
            for (String k : keys) check(l + " " + k, j.has(k) && !j.get(k).getAsString().isBlank());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static JsonObject json(String path) {
        try (InputStream in = BandolierSelfTest.class.getResourceAsStream(path)) {
            if (in == null) return null;
            JsonElement e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean exists(String path) {
        try (InputStream in = BandolierSelfTest.class.getResourceAsStream(path)) {
            return in != null;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean check(String what, boolean cond) {
        if (cond) ok++;
        else {
            fail++;
            if (firstFail == null) firstFail = what;
            TcgShop.LOGGER.warn("[selftest] bandolier FAIL: {}", what);
        }
        return cond;
    }
}
