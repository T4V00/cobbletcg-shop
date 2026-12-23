package dev.tcgshop.shop;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.ProductKind;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.cobblemon.CatchCards;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.staff.StaffHub;
import dev.tcgshop.pack.NonPackOpen;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0 selftest "misc_22": the four small 2.2.0 items.
 * <ul>
 *  <li>droppings switches: Zone.droppings NBT round trip (old zones read as on), the gate, a shop with droppings off never gets
 *      one placed and its score ignores the ones it still tracks;</li>
 *  <li>counterfeits: the Netherite gate (pure), the old late-game rule when it is off, the 10 s core confirm window, the warning
 *      lang in both languages;</li>
 *  <li>catch cards: the roll (1% high over 100k seeded rolls, shiny x5, cheaper low cards more often, only-high species give the
 *      cheapest, no cards = nothing), the delivery order, and "no Cobblemon = register() does nothing"; 2.3.0: shiny captures
 *      (pickShiny only shiny cards, cheaper more often; pickValuable threshold to the max value, cheaper more often / top 3
 *      cheapest first; the ShinyCards rule, pure and on real ids);</li>
 *  <li>product kinds: energy / kit / promo / pack sets, isRealPack, and what a kit / promo / energy bundle unboxes into.</li>
 * </ul>
 * Needs neither Cobblemon nor any other optional mod. Returns a one-line summary.
 */
public final class Misc22SelfTest {
    private Misc22SelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        int checks = 0;
        checks += droppings(world, base, bad);
        checks += counterfeits(bad);
        checks += catchCards(bad);
        checks += kinds(bad);
        checks += lang(bad);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] misc_22 FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + checks + " checks)" : "FAIL (" + bad.size() + "/" + checks + "): " + String.join("; ", bad);
    }

    private static int check(List<String> bad, boolean ok, String what) {
        if (!ok) bad.add(what);
        return 1;
    }

    // ------------------------------------------------------------------ droppings

    private static int droppings(ServerLevel world, BlockPos base, List<String> bad) {
        int n = 0;
        UUID owner = UUID.randomUUID();
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", base, ShopTier.GOLD.rank());
        n += check(bad, z.droppings, "a new shop starts with droppings off");
        CompoundTag saved = z.write();
        n += check(bad, !saved.getCompound("ext").contains("droppings_off"), "droppings_off written for a shop with droppings on");
        n += check(bad, ShopZones.Zone.read(saved).droppings, "an old / untouched zone reads droppings off");
        z.droppings = false;
        n += check(bad, !ShopZones.Zone.read(z.write()).droppings, "droppings off lost in the NBT round trip");
        // the gate
        n += check(bad, Cleanliness.droppingsGate(true, true), "gate: both on = off");
        n += check(bad, !Cleanliness.droppingsGate(false, true), "gate: server off ignored");
        n += check(bad, !Cleanliness.droppingsGate(true, false), "gate: shop off ignored");
        n += check(bad, !Cleanliness.droppingsOn(z), "droppingsOn true for a shop that turned them off");
        // never placed in a shop with droppings off (returns before touching the world)
        n += check(bad, Cleanliness.placePoop(world, z, base.above(), false) == null, "a dropping was placed in a shop with droppings off");
        // the score ignores tracked droppings while off (graffiti / grime / smell still count)
        z.smell = 0;
        z.grime = 0;
        z.floorDirt = 0;
        for (int i = 0; i < 4; i++) z.poops.add(base.offset(i * 3, 1, 0).asLong());
        n += check(bad, Cleanliness.visibleDirt(z) == 0, "droppings counted as visible dirt while off");
        n += check(bad, Cleanliness.score(z) == 100, "score " + Cleanliness.score(z) + " with droppings off (expected 100)");
        z.droppings = true;
        if (CleanConfig.INSTANCE.poopEnabled && CleanConfig.INSTANCE.poopPenalty > 0) {
            n += check(bad, Cleanliness.visibleDirt(z) == 4, "droppings not counted while on");
            n += check(bad, Cleanliness.score(z) < 100, "droppings do not lower the score while on");
        }
        z.graffiti.add(base.offset(0, 2, 5).asLong());
        z.droppings = false;
        n += check(bad, Cleanliness.visibleDirt(z) == 1, "graffiti stopped counting when droppings are off");
        return n;
    }

    // ------------------------------------------------------------------ counterfeits

    private static int counterfeits(List<String> bad) {
        int n = 0;
        StaffConfig cfg = new StaffConfig();
        n += check(bad, cfg.counterfeitNetheriteOnly, "counterfeitNetheriteOnly is not on by default");
        n += check(bad, !StaffHub.counterfeitAllowed(ShopTier.GOLD, true, cfg), "counterfeits allowed for a Gold owner (late game)");
        n += check(bad, !StaffHub.counterfeitAllowed(ShopTier.DIAMOND, true, cfg), "counterfeits allowed for a Diamond owner");
        n += check(bad, !StaffHub.counterfeitAllowed(null, true, cfg), "counterfeits allowed for an owner without shops");
        n += check(bad, StaffHub.counterfeitAllowed(ShopTier.NETHERITE, false, cfg), "counterfeits refused for a Netherite owner");
        cfg.counterfeitNetheriteOnly = false; // the pre-2.2.0 rule
        n += check(bad, StaffHub.counterfeitAllowed(ShopTier.GOLD, true, cfg), "old rule: late-game Gold owner refused");
        n += check(bad, !StaffHub.counterfeitAllowed(ShopTier.GOLD, false, cfg), "old rule: early Gold owner allowed");
        cfg.counterfeitLateGameOnly = false;
        n += check(bad, StaffHub.counterfeitAllowed(ShopTier.WOOD, false, cfg), "no gate at all still refuses");
        cfg.counterfeitNetheriteOnly = true;
        cfg.counterfeitsEnabled = false;
        n += check(bad, !StaffHub.counterfeitAllowed(ShopTier.NETHERITE, true, cfg), "counterfeits allowed while turned off");
        // the core item confirm window
        UUID zone = UUID.randomUUID();
        long until = 1000 + CoreUpgrade.NETHERITE_CONFIRM_SECONDS * 20L;
        n += check(bad, CoreUpgrade.armedFor(zone, until, zone, 1100), "second click inside the window refused");
        n += check(bad, !CoreUpgrade.armedFor(zone, until, zone, until + 1), "second click after the window accepted");
        n += check(bad, !CoreUpgrade.armedFor(zone, until, UUID.randomUUID(), 1100), "confirm for another shop accepted");
        n += check(bad, !CoreUpgrade.armedFor(null, until, zone, 1100), "unarmed click accepted");
        return n;
    }

    // ------------------------------------------------------------------ catch cards

    private static int catchCards(List<String> bad) {
        int n = 0;
        long[] prices = {100, 450, 2_000, 15_000, 19_999, 20_000, 85_000, 1_500_000};
        long threshold = 20_000;
        RandomSource r = RandomSource.create(220_2026L);
        int rolls = 100_000, high = 0;
        int[] hits = new int[prices.length];
        for (int i = 0; i < rolls; i++) {
            int k = CatchCards.roll(prices, threshold, CatchCards.highChance(0.01, false, 5), r);
            hits[k]++;
            if (prices[k] >= threshold) high++;
        }
        n += check(bad, high >= 850 && high <= 1150, "high cards " + high + "/100k (expected ~1000)");
        n += check(bad, hits[0] > hits[2] && hits[2] > hits[3] && hits[3] > hits[4] * 0.9, "cheaper low cards are not more common: " + java.util.Arrays.toString(hits));
        int shinyHigh = 0;
        for (int i = 0; i < rolls; i++) if (prices[CatchCards.roll(prices, threshold, CatchCards.highChance(0.01, true, 5), r)] >= threshold) shinyHigh++;
        n += check(bad, shinyHigh >= 4_600 && shinyHigh <= 5_400, "shiny high cards " + shinyHigh + "/100k (expected ~5000)");
        n += check(bad, new dev.tcgshop.cobblemon.MonConfig().catchCardShinyMult == 1.0, "2.2.0: shiny captures are not a flat 1% by default");
        n += check(bad, Math.abs(CatchCards.highChance(0.5, true, 5) - 1.0) < 1e-9, "high chance not capped at 1");
        n += check(bad, CatchCards.lowWeight(100) > CatchCards.lowWeight(10_000), "low weight does not favor cheaper cards");
        // 2.2.0: only expensive cards: still the 1% rule (nothing when it misses)
        long[] onlyHigh = {300_000, 25_000, 90_000};
        n += check(bad, CatchCards.roll(onlyHigh, threshold, 0, r) == -1, "only-high species gave a card without the high roll");
        int ohHits = 0;
        for (int i = 0; i < rolls; i++) if (CatchCards.roll(onlyHigh, threshold, 0.01, r) >= 0) ohHits++;
        n += check(bad, ohHits >= 850 && ohHits <= 1150, "only-high species cards " + ohHits + "/100k (expected ~1000)");
        n += check(bad, CatchCards.roll(new long[0], threshold, 0.01, r) == -1, "a species without cards gave something");
        n += check(bad, CatchCards.roll(new long[]{5_000}, threshold, 1, r) == 0, "only-low species with a 100% high chance failed");
        n += shinyCatch(bad, prices, threshold, r); // 2.3.0
        // delivery
        n += check(bad, CatchCards.destination(true, false) == CatchCards.Dest.BINDER, "a binder is not the first choice");
        n += check(bad, CatchCards.destination(false, true) == CatchCards.Dest.INVENTORY, "no binder: not the inventory");
        n += check(bad, CatchCards.destination(false, false) == CatchCards.Dest.DROPPED, "full inventory: not dropped");
        // optional mod
        if (!Platform.INSTANCE.isModLoaded("cobblemon")) {
            CatchCards.register(); // idempotent, and a no-op without Cobblemon
            n += check(bad, !CatchCards.active(), "catch cards active without Cobblemon");
        } else {
            n += check(bad, CatchCards.active(), "catch cards inactive with Cobblemon installed");
        }
        return n;
    }

    /** 2.3.0: shiny captures: the pure picks and the shiny-card rule. */
    private static int shinyCatch(List<String> bad, long[] prices, long threshold, RandomSource r) {
        int n = 0;
        n += check(bad, new dev.tcgshop.cobblemon.MonConfig().catchCardShinyGuaranteed, "2.3.0: shiny captures are not guaranteed by default");
        // a shiny card when there is one: only shiny ones, cheaper more often, the expensive one still possible
        boolean[] flags = {false, false, false, true, false, false, true, false}; // 15,000 and 85,000
        int[] hits = new int[prices.length];
        int none = 0, rolls = 20_000;
        for (int i = 0; i < rolls; i++) {
            int k = CatchCards.pickShiny(prices, flags, r);
            if (k < 0) none++;
            else hits[k]++;
        }
        n += check(bad, none == 0 && hits[3] + hits[6] == rolls, "shiny pick gave a non-shiny card or nothing: " + java.util.Arrays.toString(hits));
        n += check(bad, hits[3] > hits[6] && hits[6] > rolls / 10, "shiny pick not weighted to the cheaper card: " + hits[3] + " / " + hits[6]);
        n += check(bad, CatchCards.pickShiny(prices, new boolean[prices.length], r) == -1, "shiny pick without shiny cards gave one");
        n += check(bad, CatchCards.pickShiny(new long[0], new boolean[0], r) == -1, "shiny pick from no cards gave one");
        // no shiny card: the cards worth the threshold up to the max value (300,000), cheaper ones more often (2.3.0 balance)
        long maxCd = new dev.tcgshop.cobblemon.MonConfig().catchCardShinyFallbackMaxCd;
        n += check(bad, maxCd == 300_000L, "2.3.0: shiny fallback max value is not 300,000 by default");
        int[] v = new int[prices.length];
        for (int i = 0; i < 30_000; i++) v[CatchCards.pickValuable(prices, threshold, maxCd, r)]++;
        n += check(bad, v[0] + v[1] + v[2] + v[3] + v[4] == 0 && v[7] == 0 && v[5] > v[6] && v[6] > 6_000,
                "valuable pick not 20,000..300,000 weighted to the cheaper card: " + java.util.Arrays.toString(v));
        // none reaches it: the 3 most expensive, cheapest first
        long[] cheap = {100, 900, 50, 700, 300};
        int[] c = new int[cheap.length];
        for (int i = 0; i < 9_000; i++) c[CatchCards.pickValuable(cheap, threshold, maxCd, r)]++;
        n += check(bad, c[0] == 0 && c[2] == 0 && c[1] > 2_000 && c[3] > 2_000 && c[4] > c[1],
                "valuable pick without 20,000+ cards is not the top 3 cheapest first: " + java.util.Arrays.toString(c));
        // only cards above the max value: never one worth more than the max when a cheaper top card exists, else the cheapest top card
        n += check(bad, CatchCards.pickValuable(new long[]{500_000, 900_000, 1_000}, threshold, maxCd, r) == 2,
                "valuable pick ignored the max value");
        n += check(bad, CatchCards.pickValuable(new long[]{900_000, 500_000, 2_000_000, 400_000}, threshold, maxCd, r) == 1,
                "valuable pick above the max value is not the cheapest of the top 3");
        n += check(bad, CatchCards.pickValuable(new long[]{5}, threshold, maxCd, r) == 0, "valuable pick of a one-card species failed");
        n += check(bad, CatchCards.pickValuable(new long[0], threshold, maxCd, r) == -1, "valuable pick from no cards gave one");
        // the shiny rule (pure)
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.SHINY_RARE_GX, "Charizard GX", "SV49"), "Shiny Vault GX not shiny");
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.POCKET_SHINY_2, "Charizard ex", "280"), "Pocket Two Shiny not shiny");
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.CLASSIC_COLLECTION, "Shining Magikarp NEO", "35"), "Shining reprint not shiny");
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.HOLO_RARE, "Charizard \u2606 \u03b4", "100"), "Gold Star name not shiny");
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.HOLO_RARE, "Rayquaza", "SL10"), "Call of Legends Shiny Legend not shiny");
        n += check(bad, ShinyRule.of(dev.masterball.api.card.Rarity.RARE, "Shinx", "SH12"), "Arceus SH subset not shiny");
        n += check(bad, !ShinyRule.of(dev.masterball.api.card.Rarity.HOLO_RARE, "Charizard", "4"), "Base Set Charizard counted as shiny");
        n += check(bad, !ShinyRule.of(dev.masterball.api.card.Rarity.PRISM_STAR, "Shaymin Prism Star", "10"), "Prism Star counted as shiny");
        n += check(bad, !ShinyRule.of(dev.masterball.api.card.Rarity.ULTRA_RARE, "Espeon GX", "SV60"), "Sun & Moon SV secret counted as shiny");
        n += check(bad, !ShinyRule.of(dev.masterball.api.card.Rarity.UNCOMMON, "Team Star Grunt", "195"), "Team Star Grunt counted as shiny");
        n += check(bad, !ShinyRule.of(dev.masterball.api.card.Rarity.COMMON, "Shinx", "45"), "plain Shinx counted as shiny");
        n += check(bad, !ShinyRule.of(null, null, null), "unknown card counted as shiny");
        // the rule on real ids (API rarity data + catalog)
        n += check(bad, ShinyRule.id("hfates/cards/hif118"), "Hidden Fates SV49 Charizard GX not shiny (data)");
        n += check(bad, ShinyRule.id("celebr25/cards/c25035"), "Celebrations Shining Magikarp not shiny (data)");
        n += check(bad, ShinyRule.id("pfates/cards/paf131"), "Paldean Fates shiny Pikachu not shiny (data)");
        n += check(bad, ShinyRule.id("col1/cards/sl10"), "Call of Legends SL10 Rayquaza not shiny (data)");
        n += check(bad, !ShinyRule.id("baseset/cards/bs004"), "Base Set Charizard shiny (data)");
        n += check(bad, !ShinyRule.id("teamup/cards/teu010"), "Shaymin Prism Star shiny (data)");
        return n;
    }

    /** Short calls into {@link dev.tcgshop.cobblemon.ShinyCards} for the checks above. */
    private static final class ShinyRule {
        static boolean of(dev.masterball.api.card.Rarity r, String name, String number) {
            return dev.tcgshop.cobblemon.ShinyCards.isShiny(r, name, number);
        }

        static boolean id(String path) {
            return dev.tcgshop.cobblemon.ShinyCards.isShiny(ResourceLocation.fromNamespaceAndPath(CardInfo.NS, path));
        }
    }

    // ------------------------------------------------------------------ product kinds

    private static int kinds(List<String> bad) {
        int n = 0;
        n += kind(bad, "sve", ProductKind.ENERGY);
        n += kind(bad, "mee", ProductKind.ENERGY);
        n += kind(bad, "tkxyn", ProductKind.KIT);
        n += kind(bad, "tkhsg", ProductKind.KIT);
        n += kind(bad, "si1", ProductKind.KIT);
        n += kind(bad, "swshp", ProductKind.PROMO);
        n += kind(bad, "tcgp_pa", ProductKind.PROMO);
        n += kind(bad, "baseset", ProductKind.PACK);
        n += kind(bad, "mew151", ProductKind.PACK);
        n += kind(bad, "pop1", ProductKind.PACK);
        n += kind(bad, "2015xy", ProductKind.PACK);
        n += check(bad, ProductKind.of("no_such_set_22") == ProductKind.PACK, "an unknown set is not a pack");
        // the whole catalog: booster-pack sets stay packs (except the energy ones); every kind exists
        Map<ProductKind, Integer> count = new EnumMap<>(ProductKind.class);
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            ProductKind k = s.kind();
            count.merge(k, 1, Integer::sum);
            if (s.products().contains("booster_pack") && k != ProductKind.PACK && k != ProductKind.ENERGY) bad.add("booster set " + s.id() + " is " + k);
        }
        n++;
        for (ProductKind k : ProductKind.values()) n += check(bad, count.getOrDefault(k, 0) > 0, "no set of kind " + k);
        // items
        n += real(bad, CardInfo.sealedOf("baseset"), true);
        n += real(bad, CardInfo.rippedOf("baseset", 2), true);
        n += real(bad, CardInfo.sealedOf("tkxyn"), false);
        n += real(bad, CardInfo.rippedOf("tkxyn", 1), false);
        n += real(bad, CardInfo.sealedOf("swshp"), false);
        n += real(bad, CardInfo.sealedOf("sve"), false);
        Item card = CardInfo.item(ResourceLocation.fromNamespaceAndPath(CardInfo.NS, "baseset/cards/bs004"));
        if (card != null) {
            n += check(bad, !ProductKind.isRealPack(new ItemStack(card)), "a card is a real pack");
            n += check(bad, ProductKind.of(new ItemStack(card)) == null, "a card has a product kind");
        }
        // contents
        RandomSource r = RandomSource.create(22L);
        CardCatalog.SetInfo kit = CardCatalog.set("tkxyn");
        if (kit != null) {
            List<ItemStack> c = NonPackOpen.contents("tkxyn", ProductKind.KIT, r);
            Set<Item> distinct = new HashSet<>();
            for (ItemStack st : c) distinct.add(st.getItem());
            n += check(bad, NonPackOpen.cardCount(c) == kit.cards().size() && distinct.size() == c.size(),
                    "kit gave " + NonPackOpen.cardCount(c) + " cards (" + distinct.size() + " distinct), expected " + kit.cards().size());
        }
        for (String promo : new String[]{"swshp", "tcgp_pa"}) {
            if (CardCatalog.set(promo) == null) continue;
            for (int i = 0; i < 20; i++) {
                List<ItemStack> c = NonPackOpen.contents(promo, ProductKind.PROMO, r);
                if (NonPackOpen.cardCount(c) != 1 || !CardInfo.isCard(c.get(0)) || !promo.equals(CardInfo.setId(CardInfo.id(c.get(0))))) {
                    bad.add(promo + " promo gave " + c);
                    break;
                }
            }
            n++;
        }
        if (CardCatalog.set("sve") != null) {
            List<ItemStack> c = NonPackOpen.contents("sve", ProductKind.ENERGY, r);
            boolean same = true;
            for (ItemStack st : c) same &= "sve".equals(CardInfo.setId(CardInfo.id(st))) && st.getHoverName().getString().length() > 0;
            n += check(bad, NonPackOpen.cardCount(c) == NonPackOpen.ENERGY_BUNDLE && same, "energy bundle gave " + NonPackOpen.cardCount(c) + " cards");
        }
        n += check(bad, NonPackOpen.contents("baseset", ProductKind.PACK, r).isEmpty(), "a real pack unboxed like a kit");
        // 2.2.0 fix: a kit / promo / energy item is never priced below what it unboxes into (kit = sum, others = average)
        int priced = 0;
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            ProductKind k = ProductKind.of(s.id());
            if (k == ProductKind.PACK) continue;
            double sum = 0;
            int cards = 0;
            for (String leaf : s.cards().keySet()) {
                ResourceLocation id = ResourceLocation.fromNamespaceAndPath(CardInfo.NS, s.id() + "/cards/" + leaf);
                if (CardInfo.item(id) == null) continue;
                sum += dev.tcgshop.pricing.PriceService.priceCd(id, dev.masterball.api.card.Rarity.of(id));
                cards++;
            }
            if (cards == 0) continue;
            double worth = k == ProductKind.KIT ? sum : k == ProductKind.ENERGY ? sum / cards * NonPackOpen.ENERGY_BUNDLE : sum / cards;
            long price = dev.tcgshop.pricing.PriceService.sealedCd(s.id(), dev.tcgshop.pricing.PriceService.Sealed.PACK);
            if (price + 1 < worth) {
                bad.add(s.id() + " (" + k + ") costs " + price + " but unboxes into " + Math.round(worth));
                break;
            }
            priced++;
        }
        n += check(bad, priced > 0 || CardCatalog.set("tkxyn") == null, "no kit / promo / energy set was price-checked");
        return n;
    }

    private static int kind(List<String> bad, String set, ProductKind expect) {
        if (CardCatalog.set(set) == null) return 0; // the catalog may drop a set some day: nothing to check then
        ProductKind k = ProductKind.of(set);
        return check(bad, k == expect, set + " is " + k + ", expected " + expect);
    }

    private static int real(List<String> bad, ResourceLocation id, boolean expect) {
        Item it = id == null ? null : CardInfo.item(id);
        if (it == null) return 0;
        return check(bad, ProductKind.isRealPack(new ItemStack(it)) == expect, id + " isRealPack != " + expect);
    }

    // ------------------------------------------------------------------ lang

    private static final String[] TCGSHOP_KEYS = {"tcgshop.fake.netherite.title", "tcgshop.fake.netherite.warn", "tcgshop.fake.netherite.core_confirm",
            "tcgshop.fake.netherite.bar", "tcgshop.fake.netherite.now", "tcgshop.fake.netherite.click_twice", "tcgshop.fake.netherite.confirm_hint",
            "tcgshop.misc22.poop.button_on", "tcgshop.misc22.poop.button_off", "tcgshop.misc22.poop.button_server_off", "tcgshop.misc22.poop.value_off",
            "tcgshop.misc22.poop.shop_on", "tcgshop.misc22.poop.shop_off", "tcgshop.misc22.poop.on_server_off", "tcgshop.misc22.poop.server_on",
            "tcgshop.misc22.poop.server_off", "tcgshop.misc22.poop.not_op", "tcgshop.misc22.poop.server_row", "tcgshop.misc22.poop.server_row.tip",
            "tcgshop.misc22.poop.tip_title", "tcgshop.misc22.poop.tip", "tcgshop.misc22.poop.tip_server",
            "tcgshop.catch.got", "tcgshop.catch.got_big", "tcgshop.catch.got_big_chat",
            "tcgshop.catch.got_shiny", "tcgshop.catch.got_shiny_chat", "tcgshop.catch.shiny_valuable", "tcgshop.catch.shiny_valuable_chat", // 2.3.0: shiny captures
            "tcgshop.catch.none", "tcgshop.catch.first", "tcgshop.catch.dropped",
            "tcgshop.kind.empty", "tcgshop.kind.to_binder", "tcgshop.kind.to_inventory", "tcgshop.kind.kit.opened", "tcgshop.kind.kit.best",
            "tcgshop.kind.promo.opened", "tcgshop.kind.energy.opened", "tcgshop.kind.toast.kit", "tcgshop.kind.toast.promo", "tcgshop.kind.toast.energy",
            "tcgshop.kind.toast.kit_line", "tcgshop.kind.toast.energy_line"};

    private static int lang(List<String> bad) {
        int n = 0;
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject t = read("/assets/tcgshop/lang/" + code + ".json");
            JsonObject m = read("/assets/masterball/lang/" + code + ".json");
            n += check(bad, t != null && m != null, "lang " + code + " not readable");
            if (t == null || m == null) continue;
            for (String k : TCGSHOP_KEYS) n += check(bad, t.has(k) && !t.get(k).getAsString().isBlank(), code + " misses " + k);
            for (ProductKind k : ProductKind.values()) {
                n += check(bad, m.has(k.nameKey()), code + " misses " + k.nameKey());
                n += check(bad, m.has(k.descKey()), code + " misses " + k.descKey());
            }
        }
        return n;
    }

    private static JsonObject read(String path) {
        try (InputStream in = Misc22SelfTest.class.getResourceAsStream(path)) {
            if (in == null) {
                try (InputStream in2 = ProductKind.class.getResourceAsStream(path)) {
                    return in2 == null ? null : JsonParser.parseReader(new InputStreamReader(in2, StandardCharsets.UTF_8)).getAsJsonObject();
                }
            }
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception e) {
            return null;
        }
    }
}
