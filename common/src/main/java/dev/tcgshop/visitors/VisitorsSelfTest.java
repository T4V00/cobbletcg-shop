package dev.tcgshop.visitors;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.events.EventDef;
import dev.tcgshop.events.EventRegistry;
import dev.tcgshop.events.EventSchema;
import dev.tcgshop.events.Mods;
import dev.tcgshop.events.actor.ActorEffect;
import dev.tcgshop.events.effect.NpcEffect;
import dev.tcgshop.events.incident.IncidentKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * 2.0.0 (Phase 6) selftest "npcs_events": the 4 entity types, the 8 new events, the event schema of EVERY definition
 * (with lang keys), the visitors' lang keys in both languages, signed card value, Kecleon trainer team levels, the
 * Kid's fair trade-up plan, the Card Artist fee, deck recipes, the npc effect, pickSpecies and the species filter,
 * and the graffiti incident kind. Returns a one-line summary; each failure is a "[selftest] npcs_events FAIL" line.
 */
public final class VisitorsSelfTest {
    private VisitorsSelfTest() {}

    public static final List<String> EVENTS = List.of("prerelease_weekend", "mass_outbreak", "shiny_sighting", "ditto_impostor",
            "kecleon_shoplifter", "smeargle_graffiti", "pikachu_fan_meetup", "regional_announcement");

    private static int fails, checks;

    private static void check(boolean ok, String what, Object detail) {
        checks++;
        if (!ok) {
            fails++;
            TcgShop.LOGGER.warn("[selftest] npcs_events FAIL: {} ({})", what, detail);
        }
    }

    public static String run(ServerLevel world, BlockPos base) {
        fails = 0;
        checks = 0;
        try {
            entities(world);
            events(world);
            lang();
            signed();
            trainer();
            kid();
            artist();
            recipes();
            npcEffect();
            pickSpecies();
            check(IncidentKind.parse("graffiti") == IncidentKind.GRAFFITI, "incident kind graffiti", "parse");
        } catch (Throwable t) {
            fails++;
            TcgShop.LOGGER.error("[selftest] npcs_events FAIL: exception", t);
        }
        return (fails == 0 ? "OK" : "FAIL " + fails) + " (" + checks + " checks)";
    }

    private static void entities(ServerLevel w) {
        List<EntityType<?>> types = List.of(TcgEntities.RETIRED_PRO, TcgEntities.CARD_ARTIST, TcgEntities.BINDER_KID, TcgEntities.OFFICER);
        String[] ids = {"retired_pro", "card_artist", "binder_kid", "officer"};
        for (int i = 0; i < types.size(); i++) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, ids[i]);
            check(BuiltInRegistries.ENTITY_TYPE.containsKey(id) && BuiltInRegistries.ENTITY_TYPE.get(id) == types.get(i), "entity registered", id);
            check(!types.get(i).canSerialize(), "entity noSave", id);
            Entity e = types.get(i).create(w); // not added to the world
            check(e != null, "entity creates", id);
            if (e != null) {
                check(i < 3 ? e instanceof VisitorMob : e instanceof dev.tcgshop.entity.OfficerEntity, "entity class", id + " " + e.getClass().getSimpleName());
                e.discard();
            }
        }
    }

    private static void events(ServerLevel w) {
        for (String id : EVENTS) {
            EventDef d = EventRegistry.get(TcgShop.MOD_ID + ":" + id);
            check(d != null, "event loaded", id + " " + EventRegistry.lastErrors());
            if (d == null) continue;
            check(!d.negative() || d.hasFix(), "negative event has a fix", id);
        }
        int neg = 0;
        for (String id : EVENTS) {
            EventDef d = EventRegistry.get(TcgShop.MOD_ID + ":" + id);
            if (d != null && d.negative()) neg++;
        }
        check(neg == 4, "4 negative events", neg);
        List<String> schema = EventSchema.checkAll(w.getServer().getResourceManager(), true);
        long errs = EventSchema.errors(schema);
        for (String m : schema) if (EventSchema.isError(m)) TcgShop.LOGGER.warn("[selftest] npcs_events schema {}", m);
        check(errs == 0, "event schema errors (all definitions)", errs);
        // the schema really catches mistakes
        JsonObject bad = JsonParser.parseString("{\"category\":\"bad\",\"typo\":1,\"effects\":[{\"type\":\"nope\"},{\"type\":\"modifier\",\"spawnMul\":2}]}").getAsJsonObject();
        List<String> bm = EventSchema.validate("test:bad", bad);
        check(EventSchema.errors(bm) == 2 && bm.size() == 4, "schema flags category, type, unknown keys", bm);
    }

    private static void lang() {
        Set<String> en = new TreeSet<>(), es = new TreeSet<>();
        for (String k : EventSchema.langKeys("en_us")) if (mine(k)) en.add(k);
        for (String k : EventSchema.langKeys("es_es")) if (mine(k)) es.add(k);
        Set<String> onlyEn = new TreeSet<>(en), onlyEs = new TreeSet<>(es);
        onlyEn.removeAll(es);
        onlyEs.removeAll(en);
        check(onlyEn.isEmpty() && onlyEs.isEmpty(), "visitor lang keys in both languages", "en only " + onlyEn + ", es only " + onlyEs);
        for (String k : List.of("entity.tcgshop.retired_pro", "entity.tcgshop.card_artist", "entity.tcgshop.binder_kid", "entity.tcgshop.officer",
                "tcgshop.visitor.signed_tooltip", "tcgshop.visitor.recipe.open", "advancement.tcgshop.visitor_signed_card.title",
                "advancement.tcgshop.visitor_kecleon.title", "tcgshop.incident.need.graffiti"))
            check(en.contains(k) || EventSchema.langKeys("en_us").contains(k), "lang key", k);
    }

    private static boolean mine(String k) {
        return k.startsWith("tcgshop.visitor.") || k.startsWith("tcgshop.evline.v_") || k.startsWith("advancement.tcgshop.visitor_")
                || k.startsWith("tcgshop.role.retired_pro") || k.startsWith("tcgshop.role.card_artist") || k.startsWith("tcgshop.role.binder_kid")
                || k.startsWith("tcgshop.role.officer") || EVENTS.stream().anyMatch(e -> k.startsWith("tcgshop.event." + e + "."));
    }

    @org.jetbrains.annotations.Nullable
    private static ItemStack anyCard() {
        List<Item> cards = dev.tcgshop.entity.CardPools.cards();
        return cards.isEmpty() ? null : new ItemStack(cards.get(0));
    }

    private static void signed() {
        ItemStack card = anyCard();
        check(card != null, "a card to sign", "CardPools empty");
        if (card == null) return;
        check(!SignedCards.isSigned(card), "plain card not signed", card);
        ItemStack s = SignedCards.sign(card, "Hana Inkwell");
        check(SignedCards.isSigned(s) && "Hana Inkwell".equals(SignedCards.artist(s)), "sign + artist", SignedCards.artist(s));
        check(!SignedCards.isSigned(card), "sign copies", card);
        long expect = 1000 + Math.round(Math.min(1000 * (VisitorsConfig.INSTANCE.signedValueMult - 1), CardArtist.fee(1000))); // 2.0.0: premium <= fee
        check(SignedCards.adjustValue(s, 1000) == expect && SignedCards.adjustValue(card, 1000) == 1000, "signed value", SignedCards.adjustValue(s, 1000));
        long plain = dev.tcgshop.pricing.PriceService.priceCd(card), signedV = dev.tcgshop.pricing.PriceService.priceCd(s);
        check(plain < 4 || signedV > plain, "priceCd includes the signature (PriceService line)", plain + " -> " + signedV);
        ItemStack s2 = SignedCards.sign(card, "x".repeat(80));
        check(SignedCards.artist(s2).length() <= SignedCards.MAX_NAME, "artist name capped", SignedCards.artist(s2).length());
    }

    private static void trainer() {
        List<String> t = ActorEffect.resolveTeam(List.of("kecleon level=+2 moves=shadowsneak,thief", "smeargle level=-60",
                "ditto level=120 uncatchable=no", "zorua", "kecleon level=+2|hp,atk"), 50);
        check(t.size() == 5, "team size", t);
        if (t.size() < 5) return;
        check(t.get(0).equals("kecleon level=52 moves=shadowsneak,thief uncatchable=yes"), "relative level +", t.get(0));
        check(t.get(1).equals("smeargle level=1 uncatchable=yes"), "relative level clamp", t.get(1));
        check(t.get(2).equals("ditto level=100 uncatchable=no"), "absolute level clamp, own uncatchable kept", t.get(2));
        check(t.get(3).equals("zorua level=50 uncatchable=yes"), "missing level = best", t.get(3));
        check(t.get(4).equals("kecleon level=52 uncatchable=yes|hp,atk"), "EV suffix kept", t.get(4));
        check(dev.tcgshop.compat.TrainerBattle.parseSpec(t.get(0)).level() == 52, "TrainerBattle parses it", t.get(0));
        EventDef k = EventRegistry.get(TcgShop.MOD_ID + ":kecleon_shoplifter");
        check(k != null && !k.effects().isEmpty(), "kecleon event", k);
    }

    private static void kid() {
        List<Integer> p = BinderKid.plan(new long[]{100, 100, 100, 40}, new boolean[4], 200);
        check(p != null && p.size() == 2, "kid plan 2 x 100 for 200", p);
        check(BinderKid.plan(new long[]{100, 100}, new boolean[2], 500) == null, "kid refuses unfair", "500");
        check(BinderKid.plan(new long[]{500, 10}, new boolean[2], 450) == null, "kid wants 2..3 cards", "one card covers");
        List<Integer> p3 = BinderKid.plan(new long[]{70, 70, 70, 70}, new boolean[]{false, true, true, true}, 200);
        long sum = 0;
        if (p3 != null) for (int i : p3) sum += new long[]{70, 70, 70, 70}[i];
        check(p3 != null && p3.size() == 3 && sum >= 190 && sum <= 220, "kid plan 3 cards fair", p3);
    }

    private static void artist() {
        VisitorsConfig c = VisitorsConfig.INSTANCE;
        check(CardArtist.fee(0) == c.signFeeMin, "fee min", CardArtist.fee(0));
        check(CardArtist.fee(Long.MAX_VALUE / 4) == c.signFeeMax, "fee max", CardArtist.fee(Long.MAX_VALUE / 4));
        long mid = (long) Math.ceil(c.signFeeMin / Math.max(1e-6, c.signFeeFraction)) * 2;
        long f = CardArtist.fee(mid);
        check(f >= c.signFeeMin && f <= c.signFeeMax, "fee in range", f);
        // 2.0.0: signing never adds more value than its fee (no sign-and-sell profit past signFeeMax)
        ItemStack any = anyCard();
        if (any != null) {
            ItemStack sg = SignedCards.sign(any, "Hana Inkwell");
            long big = 2_000_000L;
            check(SignedCards.adjustValue(sg, big) - big <= CardArtist.fee(big), "signed premium <= fee", SignedCards.adjustValue(sg, big) - big);
        }
    }

    private static void recipes() {
        List<DeckRecipes.Recipe> all = DeckRecipes.all();
        check(!all.isEmpty(), "deck recipes", all.size());
        if (all.isEmpty()) return;
        UUID u = UUID.fromString("00000000-0000-0000-0000-000000000042");
        check(DeckRecipes.pick(u, 3, 0) == DeckRecipes.pick(u, 3, 0), "recipe deterministic", "");
        int bad = 0;
        for (DeckRecipes.Recipe r : all) if (r.cards().size() != 60) bad++;
        check(bad == 0, "recipes are 60 cards", bad);
    }

    private static void npcEffect() {
        NpcEffect ok = new NpcEffect(JsonParser.parseString("{\"type\":\"npc\",\"npc\":\"card_artist\",\"delay\":[100,600],\"stay\":6000}").getAsJsonObject(), "t");
        check(ok != null, "npc effect parses", "");
        boolean threw = false;
        try {
            new NpcEffect(JsonParser.parseString("{\"type\":\"npc\",\"npc\":\"wizard\"}").getAsJsonObject(), "t");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check(threw, "npc effect rejects unknown npc", "wizard");
        check(dev.tcgshop.events.EffectTypes.get("npc") != null, "npc type registered", dev.tcgshop.events.EffectTypes.types());
    }

    private static void pickSpecies() {
        JsonObject o = JsonParser.parseString("{\"category\":\"positive\",\"pickSpecies\":{\"from\":\"catalog\"},"
                + "\"effects\":[{\"type\":\"modifier\",\"buy\":[{\"filter\":\"species:@pick\",\"mult\":1.3}]}]}").getAsJsonObject();
        EventDef d = EventDef.parse("tcgshop:test_pick", o);
        check(d.effects().size() == 2 && d.effects().get(0) instanceof EventDef.PickSpecies, "pickSpecies effect first", d.effects());
        check(EventSchema.errors(EventSchema.validate("tcgshop:test_pick", o)) == 0, "pickSpecies schema", "");
        // the species filter on a real card
        ItemStack hit = null;
        List<Item> cards = dev.tcgshop.entity.CardPools.cards();
        for (int i = 0; i < Math.min(400, cards.size()) && hit == null; i++) {
            ItemStack st = new ItemStack(cards.get(i));
            if (!dev.tcgshop.collection.Titles.speciesOf(st).isEmpty()) hit = st;
        }
        check(hit != null, "a card with a species", "");
        if (hit == null) return;
        String sp = dev.tcgshop.collection.Titles.speciesOf(hit);
        check(Mods.matchesFilter("species:" + sp, hit, 1), "species filter matches", sp);
        check(!Mods.matchesFilter("species:zzz_none", hit, 1), "species filter rejects", sp);
    }
}
