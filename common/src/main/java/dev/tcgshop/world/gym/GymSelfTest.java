package dev.tcgshop.world.gym;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.ptcg.DeckPools;
import dev.tcgshop.duel.League;
import dev.tcgshop.ptcg.PtcgEngine;
import dev.tcgshop.world.design.StructureDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * 1.9.0 selftest "gyms": 15 leaders with distinct types, colours and parody names; every leader deck id is a known
 * format and script and (on the engine thread, logged when it finishes) resolves from the pool, is not picked at random
 * (weight 0) and is legal in its format; every gym design loads with its leader, arena table and trainer markers and
 * fits its box; the 15 structures are registered and in the tcgshop:tcg_gyms tag; badge items, the badge case round
 * trip, the map item, the cosmetics and the advancements exist; GymState's NBT round trip. Logs a FAIL line per
 * problem and returns a summary (the engine part is reported in a later "[selftest] gyms decks" line).
 */
public final class GymSelfTest {
    private GymSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        leaders(bad);
        designs(bad);
        registry(world, bad);
        mapLocate(world, base, bad);
        items(bad);
        state(bad);
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            String[] adv = {"tcg_gym_" + l.type()};
            for (String a : adv)
                if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, a)) == null) bad.add("advancement " + a + " missing");
        }
        for (String a : List.of("tcg_gym_first", "tcg_gym_all", "tcg_gym_champion"))
            if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, a)) == null) bad.add("advancement " + a + " missing");
        decksAsync();
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] gyms FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + GymLeaders.ALL.size() + " leaders, " + GymLeaders.allDecks().size() + " decks; engine check logged separately)"
                : "FAIL " + bad.size() + " (first: " + bad.get(0) + ")";
    }

    private static void leaders(List<String> bad) {
        if (GymLeaders.ALL.size() != 15) bad.add("expected 15 leaders, got " + GymLeaders.ALL.size());
        Set<String> types = new HashSet<>(), names = new HashSet<>(), decks = new HashSet<>();
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            if (!types.add(l.type())) bad.add("duplicate type " + l.type());
            if (!names.add(l.name())) bad.add("duplicate leader name " + l.name());
            if (GymLeaders.byType(l.type()) != l) bad.add("byType(" + l.type() + ") wrong");
            if (l.decks().isEmpty()) bad.add(l.type() + " has no deck");
            if (l.signature() == null || l.signature().isBlank()) bad.add(l.type() + " has no signature card");
            for (GymLeaders.Deck d : l.decks()) {
                if (!decks.add(d.id())) bad.add("deck " + d.id() + " used twice");
                if (!d.id().equals("gym_" + d.id().substring(4)) || !d.id().startsWith("gym_" + l.type())) bad.add("deck id " + d.id() + " does not match " + l.type());
                if (!java.util.Arrays.asList(League.FORMATS).contains(d.format())) bad.add("deck " + d.id() + " has unknown format " + d.format());
                if (!DeckPools.SCRIPTS.contains(d.script())) bad.add("deck " + d.id() + " has unknown script " + d.script());
                if (GymLeaders.ownerOf(d.id()) != l) bad.add("ownerOf(" + d.id() + ") wrong");
            }
            if (l.deckForGame(0) == null || l.deckForGame(1) == null || l.deckForGame(2) == null) bad.add(l.type() + " deckForGame null");
        }
    }

    /** Engine thread: every gym deck resolves by id, keeps its format and script, is legal there and never picked at random. */
    private static void decksAsync() {
        if (PtcgEngine.failed()) {
            TcgShop.LOGGER.warn("[selftest] gyms decks: SKIPPED (engine failed to load)");
            return;
        }
        List<GymLeaders.Deck> all = GymLeaders.allDecks();
        Set<String> ids = new HashSet<>();
        for (GymLeaders.Deck d : all) ids.add(d.id());
        PtcgEngine.call(api -> {
            List<String> fails = new ArrayList<>();
            for (GymLeaders.Deck d : all) {
                DeckPools.Picked p = DeckPools.byId(api, d.id());
                if (p == null) { fails.add(d.id() + " not in the pool"); continue; }
                if (!d.format().equals(p.format())) fails.add(d.id() + " format " + p.format() + " != " + d.format());
                if (!d.script().equals(p.script())) fails.add(d.id() + " script " + p.script() + " != " + d.script());
                if (p.deck().size() != 60) fails.add(d.id() + " has " + p.deck().size() + " cards");
                String v = DeckPools.validate(api, p.deck(), d.format());
                if (!v.isEmpty()) fails.add(d.id() + " illegal in " + d.format() + ": " + v);
            }
            for (String f : League.FORMATS)
                for (int seed = 0; seed < 40; seed++) {
                    DeckPools.Picked r = DeckPools.pick(api, f, 9, seed, null);
                    if (r != null && ids.contains(r.id())) { fails.add("weight-0 deck " + r.id() + " picked at random in " + f); break; }
                }
            return fails;
        }).whenComplete((fails, err) -> {
            if (err != null) TcgShop.LOGGER.warn("[selftest] gyms decks: FAIL ({})", err.toString());
            else if (fails.isEmpty()) TcgShop.LOGGER.info("[selftest] gyms decks: OK ({} decks resolve, legal, weight 0)", all.size());
            else {
                for (String f : fails) TcgShop.LOGGER.warn("[selftest] gyms decks FAIL: {}", f);
                TcgShop.LOGGER.warn("[selftest] gyms decks: FAIL {}", fails.size());
            }
        });
    }

    private static void designs(List<String> bad) {
        List<String> ids = StructureDesign.ids(Gyms.FOLDER);
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            String id = Gyms.designId(l.type());
            if (!ids.contains(id)) bad.add("design " + id + " not listed in " + Gyms.FOLDER);
            StructureDesign d = StructureDesign.get(Gyms.FOLDER, id);
            if (d == null) { bad.add("design " + id + " does not load"); continue; }
            if (d.markers("leader").size() != 1) bad.add(id + ": " + d.markers("leader").size() + " leader markers");
            int trainers = d.markers("trainer").size();
            if (trainers < 2 || trainers > 3) bad.add(id + ": " + trainers + " trainer markers (2..3)");
            if (d.markers("table").size() < 1 + trainers) bad.add(id + ": not enough play tables");
            if (d.markers("door").isEmpty()) bad.add(id + ": no door marker");
            BlockPos anchor = new BlockPos(0, 64, 0);
            for (Direction f : Direction.Plane.HORIZONTAL) {
                AABB box = d.box(anchor, f).inflate(0.01);
                for (StructureDesign.Marker m : d.markers()) {
                    BlockPos p = d.markerPos(anchor, f, m);
                    if (!box.contains(p.getX() + 0.5, p.getY() + 0.5, p.getZ() + 0.5)) {
                        bad.add(id + ": marker " + m.type() + " outside the box facing " + f);
                        break;
                    }
                }
            }
        }
    }

    private static void registry(ServerLevel world, List<String> bad) {
        Registry<Structure> reg = world.registryAccess().registryOrThrow(Registries.STRUCTURE);
        int tagged = 0;
        for (var h : reg.getTagOrEmpty(Gyms.GYMS_TAG)) tagged++;
        if (tagged != 15) bad.add("tag tcgshop:tcg_gyms has " + tagged + " structures (15)");
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            var h = reg.getHolder(Gyms.structureKey(l.type()));
            if (h.isEmpty()) { bad.add("structure tcg_gym_" + l.type() + " not registered"); continue; }
            if (!(h.get().value() instanceof GymStructure g)) bad.add("structure tcg_gym_" + l.type() + " is not a GymStructure");
            else if (!l.type().equals(g.leader())) bad.add("structure tcg_gym_" + l.type() + " has leader " + g.leader());
        }
    }

    /**
     * 1.9.0: the Gym Map path: every gym structure has a placement in this level's generator, and the map's search
     * (ChunkGenerator.findNearestMapStructure with GymMapItem's radius) finds a gym from `base`. Overworld only, and
     * skipped (logged) when tcgGymsEnabled is off.
     */
    private static void mapLocate(ServerLevel world, BlockPos base, List<String> bad) {
        if (world.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            TcgShop.LOGGER.info("[selftest] gyms: map locate skipped (not the overworld)");
            return;
        }
        if (!dev.tcgshop.world.WorldLootConfig.INSTANCE.tcgGymsEnabled) {
            TcgShop.LOGGER.info("[selftest] gyms: map locate skipped (tcgGymsEnabled is off)");
            return;
        }
        if (world.getChunkSource().getGenerator() instanceof net.minecraft.world.level.levelgen.FlatLevelSource) {
            // 2.1.0: superflat worlds only place the structures their preset lists, so placement/locate can't be checked here.
            TcgShop.LOGGER.info("[selftest] gyms: placement + map locate skipped (superflat world)");
            return;
        }
        Registry<Structure> reg = world.registryAccess().registryOrThrow(Registries.STRUCTURE);
        List<net.minecraft.core.Holder<Structure>> all = new ArrayList<>();
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            var h = reg.getHolder(Gyms.structureKey(l.type()));
            if (h.isEmpty()) continue;
            all.add(h.get());
            if (world.getChunkSource().getGeneratorState().getPlacementsForStructure(h.get()).isEmpty())
                bad.add("structure tcg_gym_" + l.type() + " has no placement in the overworld generator (structure set missing?)");
        }
        if (all.isEmpty()) return;
        long t0 = System.nanoTime();
        var found = world.getChunkSource().getGenerator().findNearestMapStructure(world, net.minecraft.core.HolderSet.direct(all), base,
                GymConfig.INSTANCE.mapSearchRadius, false);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        if (found == null) bad.add("gym map locate found no gym within " + GymConfig.INSTANCE.mapSearchRadius + " rings of " + base.toShortString() + " (" + ms + " ms)");
        else TcgShop.LOGGER.info("[selftest] gyms: map locate found {} at {} in {} ms", found.getSecond().unwrapKey().map(k -> k.location().toString()).orElse("?"),
                found.getFirst().toShortString(), ms);
    }

    private static void items(List<String> bad) {
        if (GymItems.BADGES.size() != 15) bad.add(GymItems.BADGES.size() + " badge items");
        List<ItemStack> inv = new ArrayList<>();
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            var it = GymItems.BADGES.get(l.type());
            if (it == null) { bad.add("badge " + l.type() + " missing"); continue; }
            if (!l.type().equals(GymItems.badgeType(new ItemStack(it)))) bad.add("badgeType(" + l.type() + ") wrong");
            if (!Cosmetics.exists("sleeve:tcg_gym_" + l.type())) bad.add("cosmetic sleeve:tcg_gym_" + l.type() + " missing");
            inv.add(new ItemStack(it));
        }
        if (!Cosmetics.exists("playmat:champion_of_champions")) bad.add("cosmetic playmat:champion_of_champions missing");
        if (!Cosmetics.exists("phone_frame:champion_of_champions")) bad.add("cosmetic phone_frame:champion_of_champions missing");
        if (GymItems.BADGE_CASE == null || GymItems.GYM_MAP == null) bad.add("badge case / gym map item missing");
        if (!GymItems.PRICES.containsKey(GymItems.GYM_MAP)) bad.add("gym map has no price");
        if (!GymItems.items().contains(GymItems.GYM_MAP)) bad.add("gym map not in items()");
        // the badge case stores and lists badges
        ItemStack bc = new ItemStack(GymItems.BADGE_CASE);
        List<String> types = new ArrayList<>();
        for (ItemStack st : inv) types.add(GymItems.badgeType(st));
        GymItems.BadgeCaseItem.store(bc, types);
        if (!GymItems.BadgeCaseItem.stored(bc).equals(types)) bad.add("badge case round trip: " + GymItems.BadgeCaseItem.stored(bc));
    }

    private static void state(List<String> bad) {
        GymState s = new GymState();
        UUID u = UUID.randomUUID();
        GymState.Player p = s.of(u);
        p.badges.add("fire");
        p.beaten.add("g#0");
        p.retryUntil.put("ice", 123L);
        p.owed.add("money|5|1");
        p.champion = true;
        p.championRuns = 2;
        s.addGym(new GymState.Gym("g", "minecraft:overworld", "fire", new BlockPos(1, 2, 3), Direction.EAST, new AABB(0, 0, 0, 4, 4, 4)));
        s.addGym(new GymState.Gym("g", "minecraft:overworld", "fire", new BlockPos(1, 2, 3), Direction.EAST, new AABB(0, 0, 0, 4, 4, 4)));
        if (s.gyms().size() != 1) bad.add("addGym is not idempotent");
        CompoundTag t = s.save(new CompoundTag(), null);
        GymState r = GymState.fromNbt(t, null);
        GymState.Player q = r.peek(u);
        if (q == null || !q.badges.contains("fire") || !q.beaten.contains("g#0") || q.retryUntil.getOrDefault("ice", 0L) != 123L
                || q.owed.size() != 1 || !q.champion || q.championRuns != 2) bad.add("player state round trip");
        GymState.Gym g = r.gym("g");
        if (g == null || !"fire".equals(g.type) || g.facing != Direction.EAST || !g.anchor.equals(new BlockPos(1, 2, 3))) bad.add("gym state round trip");
        if (r.gymsIn("minecraft:overworld").size() != 1 || !r.gymsIn("minecraft:the_nether").isEmpty()) bad.add("gymsIn wrong");
    }
}
