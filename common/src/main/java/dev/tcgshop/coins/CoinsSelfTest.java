package dev.tcgshop.coins;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.shop.sealed.SealedKind;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 2.2.1 selftest "tcg_coins" (pure; runs on a dedicated server too):
 * <ul>
 *   <li>the design table (24 designs, unique "tcg_" ids, index = position, every series present, positive values);</li>
 *   <li>Cosmetics: the League coins keep their indices (gold first) and every design is an ITEM coin after them, never
 *       auto-unlocked by progress, known to exists();</li>
 *   <li>the item + component: registered, stack -> design round trip (component and custom_model_data), rarity by tier,
 *       a bare item falls back to the Poke Ball coin;</li>
 *   <li>assets: models/item/tcg_coin.json overrides 1..24 -> coins/&lt;id&gt;, every coin model, heads / tails / rim item
 *       textures, the 128 px heads / tails duel textures;</li>
 *   <li>prices positive and growing with the tier, the Wholesaler / phone Market goods hold the basic coins only;</li>
 *   <li>sources: ETB (same coin per set), Pokemon Center ETB (foil), UPC, premium / special collections, theme decks,
 *       none for blisters; the booster box pool skips basic and champion coins; the champion coin;</li>
 *   <li>AI coin by type and level (shiny from level 4), empty deck = Poke Ball;</li>
 *   <li>the tcgshop.tcg_coin.* / tcgshop.coin.tcg_* / item texts in en_us and es_es.</li>
 * </ul>
 */
public final class CoinsSelfTest {
    private CoinsSelfTest() {}

    private static int ok, fail;
    private static String firstFail;

    public static String run() {
        ok = 0;
        fail = 0;
        firstFail = null;
        try {
            designs();
            cosmetics();
            items();
            assets();
            prices();
            sources();
            ai();
            lang();
        } catch (RuntimeException ex) {
            fail++;
            if (firstFail == null) firstFail = "exception " + ex;
            TcgShop.LOGGER.error("[selftest] tcg_coins FAIL: exception", ex);
        }
        return (fail == 0 ? "OK " : "FAIL ") + ok + "/" + (ok + fail) + (firstFail == null ? "" : " first failure: " + firstFail);
    }

    private static void designs() {
        List<CoinDesigns.Design> all = CoinDesigns.ALL;
        check("24 designs", all.size() == 24);
        Set<String> ids = new HashSet<>();
        for (int i = 0; i < all.size(); i++) {
            CoinDesigns.Design d = all.get(i);
            check(d.id() + ": index", d.index() == i);
            check(d.id() + ": unique", ids.add(d.id()));
            check(d.id() + ": tcg_ prefix", d.id().startsWith("tcg_"));
            check(d.id() + ": tier 0..3", d.tier() >= 0 && d.tier() <= 3);
            check(d.id() + ": value", d.usd() > 0);
            check(d.id() + ": byId / byModel", CoinDesigns.byId(d.id()) == d && CoinDesigns.byModel(i + 1) == d);
        }
        for (CoinDesigns.Series s : CoinDesigns.Series.values()) check("series " + s + " used", !CoinDesigns.series(s).isEmpty());
        check("byModel out of range", CoinDesigns.byModel(0) == null && CoinDesigns.byModel(all.size() + 1) == null);
        check("champion + default exist", CoinDesigns.byId(CoinDesigns.CHAMPION) != null && CoinDesigns.byId(CoinDesigns.DEFAULT) != null);
    }

    private static void cosmetics() {
        List<Cosmetics.Coin> coins = Cosmetics.COINS;
        check("League coins first (gold at 0)", coins.get(0).id().equals("gold"));
        int first = coins.size() - CoinDesigns.ALL.size();
        check("League coins kept (27)", first == 27);
        for (CoinDesigns.Design d : CoinDesigns.ALL) {
            Cosmetics.Coin c = Cosmetics.coin(d.id());
            check(d.id() + ": cosmetic coin", c != null && c.rule() == Cosmetics.Rule.ITEM);
            check(d.id() + ": cosmetic index", Cosmetics.coinIndex(d.id()) == first + d.index());
            check(d.id() + ": exists", Cosmetics.exists(d.cosmeticKey()));
        }
        check("ITEM never met by progress", !Cosmetics.met(Cosmetics.Rule.ITEM, 0, new dev.tcgshop.duel.League.Entry(), 0));
    }

    private static void items() {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "tcg_coin");
        check("item registered", BuiltInRegistries.ITEM.get(id) == TcgCoins.COIN);
        check("component registered", BuiltInRegistries.DATA_COMPONENT_TYPE.get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "coin_design")) == TcgCoins.DESIGN);
        for (CoinDesigns.Design d : CoinDesigns.ALL) {
            ItemStack st = TcgCoins.stack(d);
            check(d.id() + ": round trip", TcgCoins.designOf(st) == d);
            CustomModelData cmd = st.get(DataComponents.CUSTOM_MODEL_DATA);
            check(d.id() + ": model data", cmd != null && cmd.value() == d.index() + 1);
            check(d.id() + ": rarity", st.get(DataComponents.RARITY) == TcgCoins.rarity(d.tier()));
            ItemStack byModel = new ItemStack(TcgCoins.COIN);
            byModel.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(d.index() + 1));
            check(d.id() + ": design from model data", TcgCoins.designOf(byModel) == d);
        }
        check("bare item = Poke Ball coin", TcgCoins.designOf(new ItemStack(TcgCoins.COIN)) == CoinDesigns.byId(CoinDesigns.DEFAULT));
        check("unknown id = Poke Ball coin", TcgCoins.designOf(TcgCoins.stack("nope")) == CoinDesigns.byId(CoinDesigns.DEFAULT));
        check("not a coin", TcgCoins.designOf(ItemStack.EMPTY) == null);
        check("creative stacks", TcgCoins.creativeStacks().size() == CoinDesigns.ALL.size());
    }

    private static void assets() {
        JsonObject base = json("/assets/tcgshop/models/item/tcg_coin.json");
        check("tcg_coin.json parses", base != null);
        if (base != null) {
            JsonArray ov = base.has("overrides") ? base.getAsJsonArray("overrides") : new JsonArray();
            check("24 overrides", ov.size() == CoinDesigns.ALL.size());
            for (int i = 0; i < ov.size() && i < CoinDesigns.ALL.size(); i++) {
                JsonObject o = ov.get(i).getAsJsonObject();
                int cmd = o.getAsJsonObject("predicate").get("custom_model_data").getAsInt();
                check("override " + i, cmd == i + 1 && o.get("model").getAsString().equals("tcgshop:item/coins/" + CoinDesigns.ALL.get(i).id()));
            }
        }
        JsonObject disc = json("/assets/tcgshop/models/item/tcg_coin_base.json");
        check("tcg_coin_base.json: elements + display", disc != null && disc.has("elements") && disc.getAsJsonArray("elements").size() >= 2
                && disc.has("display") && disc.getAsJsonObject("display").has("gui"));
        for (CoinDesigns.Design d : CoinDesigns.ALL) {
            JsonObject m = json("/assets/tcgshop/models/item/coins/" + d.id() + ".json");
            check(d.id() + ": model", m != null && m.has("textures"));
            for (String s : new String[]{"heads", "tails", "rim"})
                check(d.id() + ": item texture " + s, exists("/assets/tcgshop/textures/item/coin/" + d.id() + "_" + s + ".png"));
            for (String s : new String[]{"heads", "tails"})
                check(d.id() + ": duel texture " + s, exists("/assets/tcgshop/textures/gui/coin/" + d.id() + "_" + s + ".png"));
        }
    }

    private static void prices() {
        double[] sum = new double[4];
        int[] n = new int[4];
        for (CoinDesigns.Design d : CoinDesigns.ALL) {
            long p = TcgCoins.price(TcgCoins.stack(d), 1.0);
            check(d.id() + ": price", p > 0);
            check(d.id() + ": shop price", dev.tcgshop.shop.ShopServer.priceOf(TcgCoins.stack(d), 1.0) == p);
            sum[d.tier()] += p;
            n[d.tier()]++;
        }
        for (int t = 1; t < 4; t++) check("tier " + t + " dearer", n[t] == 0 || n[t - 1] == 0 || sum[t] / n[t] > sum[t - 1] / n[t - 1]);
        List<ItemStack> goods = dev.tcgshop.shop.ShopServer.wholesaleGoods(List.of(), null);
        int basic = 0, other = 0;
        for (ItemStack st : goods) {
            CoinDesigns.Design d = TcgCoins.designOf(st);
            if (d == null) continue;
            if (d.series() == CoinDesigns.Series.ENERGY || d.id().equals(CoinDesigns.DEFAULT)) basic++;
            else other++;
        }
        check("wholesaler sells the 9 basic coins", basic == 9);
        check("wholesaler sells no rare coin", other == 0);
    }

    private static void sources() {
        RandomSource r = RandomSource.create(7);
        String etb = TcgCoins.sealedCoin(SealedKind.ETB, "mew151", r);
        check("ETB coin", etb != null && CoinDesigns.byId(etb) != null);
        boolean same = true;
        for (int i = 0; i < 40; i++) {
            String again = TcgCoins.sealedCoin(SealedKind.ETB, "mew151", r);
            String base = again == null ? null : again.replace("tcg_shiny_", "tcg_");
            same &= base != null && base.equals(etb.replace("tcg_shiny_", "tcg_"));
        }
        check("ETB coin fixed per set", same);
        String pc = TcgCoins.sealedCoin(SealedKind.PC_ETB, "mew151", r);
        check("PC ETB = foil", pc != null && CoinDesigns.byId(pc).series() == CoinDesigns.Series.FOIL);
        String upc = TcgCoins.sealedCoin(SealedKind.UPC, "mew151", r);
        check("UPC coin", "tcg_master_ball".equals(upc) || "tcg_galaxy".equals(upc));
        check("SPC coin", CoinDesigns.byId(TcgCoins.sealedCoin(SealedKind.SPC, "sv1", r)) != null);
        check("premium collection coin", CoinDesigns.byId(TcgCoins.sealedCoin(SealedKind.PREMIUM_COLLECTION, "sv2", r)) != null);
        String deck = TcgCoins.sealedCoin(SealedKind.DECK, "sv1", r);
        check("theme deck = energy coin", deck != null && CoinDesigns.byId(deck).series() == CoinDesigns.Series.ENERGY);
        check("blister has none", TcgCoins.sealedCoin(SealedKind.BLISTER_1, "sv1", r) == null && TcgCoins.sealedCoin(SealedKind.TIN, "sv1", r) == null);
        check("null kind", TcgCoins.sealedCoin(null, "sv1", r) == null);
        List<CoinDesigns.Design> pool = TcgCoins.boxPool();
        boolean poolOk = !pool.isEmpty();
        for (CoinDesigns.Design d : pool) poolOk &= d.tier() >= 2 && d.series() != CoinDesigns.Series.EVENT;
        check("box pool: rare + epic only, no champion", poolOk);
        check("box drop chance sane", TcgCoins.BOX_DROP_CHANCE > 0 && TcgCoins.BOX_DROP_CHANCE < 0.25);
        check("champion coin", TcgCoins.designOf(TcgCoins.championCoin()).id().equals(CoinDesigns.CHAMPION));
    }

    private static void ai() {
        check("fire", TcgCoins.coinForType("fire", 1).equals("tcg_fire"));
        check("fire master = shiny", TcgCoins.coinForType("fire", 4).equals("tcg_shiny_fire"));
        check("grass master (no shiny)", TcgCoins.coinForType("grass", 4).equals("tcg_grass"));
        check("colorless", TcgCoins.coinForType("colorless", 0).equals(CoinDesigns.DEFAULT));
        check("colorless master", TcgCoins.coinForType("colorless", 4).equals("tcg_shiny_poke_ball"));
        check("fairy", TcgCoins.coinForType("fairy", 0).equals("tcg_rose_gold"));
        check("dragon", TcgCoins.coinForType("dragon", 2).equals("tcg_gem"));
        check("empty deck", TcgCoins.aiCoin(List.of(), 1).equals(CoinDesigns.DEFAULT));
        check("null deck", TcgCoins.mainType(null).equals("colorless"));
        for (String t : new String[]{"grass", "fire", "water", "lightning", "psychic", "fighting", "darkness", "metal"})
            check("type " + t, CoinDesigns.byId(CoinDesigns.forType(t)) != null);
        if (dev.tcgshop.ptcg.PtcgCards.briefReady()) {
            String t = TcgCoins.mainType(List.of("Fire Energy SVE", "Fire Energy SVE", "Darkness Energy SVE"));
            check("main type by count (" + t + ")", t.equals("fire"));
        }
    }

    private static void lang() {
        for (String l : new String[]{"en_us", "es_es"}) {
            JsonObject j = json("/assets/tcgshop/lang/" + l + ".json");
            if (!check("lang " + l, j != null)) continue;
            List<String> keys = new java.util.ArrayList<>(List.of("item.tcgshop.tcg_coin", "tcgshop.cos.rule.item", "tcgshop.cos.collector",
                    "tcgshop.tcg_coin.tip.series", "tcgshop.tcg_coin.tip.use", "tcgshop.tcg_coin.tip.case",
                    "tcgshop.tcg_coin.msg.registered", "tcgshop.tcg_coin.msg.active", "tcgshop.tcg_coin.msg.flip_heads", "tcgshop.tcg_coin.msg.flip_tails",
                    "tcgshop.tcg_coin.msg.sealed", "tcgshop.tcg_coin.msg.box", "tcgshop.tcg_coin.msg.champion", "tcgshop.tcg_coin.msg.not_owned",
                    "tcgshop.tcg_coin.case.title", "tcgshop.tcg_coin.case.count", "tcgshop.tcg_coin.case.heads", "tcgshop.tcg_coin.case.tails",
                    "tcgshop.tcg_coin.case.use", "tcgshop.tcg_coin.case.in_use", "tcgshop.tcg_coin.case.locked", "tcgshop.tcg_coin.case.hint"));
            for (CoinDesigns.Series s : CoinDesigns.Series.values()) keys.add(s.langKey());
            keys.add("tcgshop.league.help.rule.item"); // 2.2.1: League help rewards row for Cosmetics.Rule.ITEM
            Set<String> src = new HashSet<>();
            for (CoinDesigns.Design d : CoinDesigns.ALL) {
                keys.add(d.nameKey());
                if (src.add(d.source())) keys.add("tcgshop.tcg_coin.src." + d.source());
            }
            for (String k : keys) check(l + " " + k, j.has(k) && !j.get(k).getAsString().isBlank());
        }
    }

    // ------------------------------------------------------------------ helpers

    private static JsonObject json(String path) {
        try (InputStream in = CoinsSelfTest.class.getResourceAsStream(path)) {
            if (in == null) return null;
            JsonElement e = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            return e.isJsonObject() ? e.getAsJsonObject() : null;
        } catch (Exception e) {
            return null;
        }
    }

    private static boolean exists(String path) {
        try (InputStream in = CoinsSelfTest.class.getResourceAsStream(path)) {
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
            TcgShop.LOGGER.warn("[selftest] tcg_coins FAIL: {}", what);
        }
        return cond;
    }
}
