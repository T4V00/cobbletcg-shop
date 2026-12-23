package dev.tcgshop.ptcg.challenge;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.Cosmetics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 1.8.0 selftest "challenges": every challenge JSON parsed; every referenced script and cosmetic exists; every
 * advancement is loaded; "requires" point to real challenges; the ladder has 10 challengers with 3 deck slots and
 * unique playmats; deck ids either exist in the pool or fall back to the engine's pick (counted, not an error);
 * the week rotation covers the whole ladder; a Run survives a save/load round trip.
 */
public final class ChallengeSelfTest {
    private ChallengeSelfTest() {}

    public static String run(MinecraftServer server) {
        List<String> problems = new ArrayList<>(ChallengeRegistry.errors());
        if (!ChallengeRegistry.loaded()) problems.add("registry never loaded");
        int slots = 0, fallback = 0;
        List<String> missing = new ArrayList<>();
        Set<String> types = new HashSet<>();
        for (ChallengeDef d : ChallengeRegistry.all()) {
            types.add(d.type());
            for (String r : d.requires()) if (ChallengeRegistry.get(r) == null) problems.add(d.id() + ": requires unknown " + r);
            for (String r : d.rules()) if (!ChallengeDef.checkRule(r).isEmpty()) problems.add(d.id() + ": " + ChallengeDef.checkRule(r));
            check(server, d, problems);
            for (ChallengeDef.Stage s : d.stages()) {
                if (s.decks().isEmpty()) { fallback++; slots++; continue; }
                for (List<String> slot : s.decks()) {
                    slots++;
                    if (ChallengeRegistry.resolveDeck(d.format(), slot) == null) { fallback++; missing.add(d.id() + ":" + slot); }
                }
            }
        }
        for (String t : new String[]{"gym", "elite_four", "rocket", "fossil", "rule"})
            if (!types.contains(t)) problems.add("no challenge of type " + t);
        long gyms = ChallengeRegistry.all().stream().filter(c -> c.type().equals("gym")).count();
        if (gyms != 8) problems.add(gyms + " gyms (want 8)");
        ChallengerLadder lad = ChallengeRegistry.ladder();
        if (lad.challengers().size() != 10) problems.add(lad.challengers().size() + " challengers (want 10)");
        Set<String> ids = new HashSet<>(), mats = new HashSet<>();
        for (ChallengerLadder.Entry e : lad.challengers()) {
            if (!ids.add(e.id())) problems.add("duplicate challenger " + e.id());
            if (!mats.add(e.cosmetic())) problems.add("challenger cosmetic reused " + e.cosmetic());
            if (!Cosmetics.exists(e.cosmetic())) problems.add(e.id() + ": unknown cosmetic " + e.cosmetic());
            Set<String> distinct = new HashSet<>();
            for (List<String> slot : e.decks()) {
                slots++;
                distinct.add(String.join(",", slot));
                if (ChallengeRegistry.resolveDeck(lad.format(), slot) == null) { fallback++; missing.add(e.id() + ":" + slot); }
            }
            if (distinct.size() < 3) problems.add(e.id() + ": the 3 games need 3 different decks");
            check(server, lad.def(e), problems);
        }
        for (String c : lad.ladderCosmetics()) if (!Cosmetics.exists(c)) problems.add("ladder: unknown cosmetic " + c);
        if (!lad.ladderAdvancement().isEmpty() && server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, lad.ladderAdvancement())) == null)
            problems.add("ladder: unknown advancement " + lad.ladderAdvancement());
        Set<Integer> seen = new HashSet<>();
        for (long w = 0; w < lad.challengers().size(); w++) seen.add(lad.indexForWeek(Challenges.week() + w));
        if (seen.size() != lad.challengers().size()) problems.add("rotation does not cover the ladder");
        if (Challenges.sealedDeck().isEmpty()) problems.add("no sealed theme deck available for the Challenger reward");
        // Run save/load round trip
        ChallengeState.Run r = new ChallengeState.Run();
        r.def = "gym_fire";
        r.stage = 2;
        r.game = 1;
        r.wins = 1;
        r.losses = 1;
        r.token = 7;
        r.fee = 1234;
        r.week = 99;
        r.challenger = "kael";
        r.playing = true; // 1.8.0: saved, so a game cut by a crash is settled as a loss on join
        r.started = true;
        ChallengeState.Run back = ChallengeState.Run.load(r.save());
        if (!back.def.equals(r.def) || back.stage != 2 || back.game != 1 || back.wins != 1 || back.losses != 1 || back.token != 7
                || back.fee != 1234 || back.week != 99 || !back.challenger.equals("kael") || !back.playing || !back.started || back.untouched())
            problems.add("run save/load mismatch");
        ChallengeState.Run fresh = new ChallengeState.Run();
        if (!fresh.untouched()) problems.add("a new run is not refundable");
        // 1.8.0: a forced deck slot that resolves to nothing silently plays an off-theme random deck: that is an error now
        if (!missing.isEmpty()) problems.add("deck slots with no pool deck in their format: " + missing);
        if (!problems.isEmpty()) throw new IllegalStateException(String.join("; ", problems));
        return ChallengeRegistry.all().size() + " challenges, " + lad.challengers().size() + " challengers, " + slots + " deck slots ("
                + fallback + " fall back to the engine pick), " + ChallengeRegistry.knownDecks().size() + " pool decks known";
    }

    private static void check(MinecraftServer server, ChallengeDef d, List<String> problems) {
        for (ChallengeDef.Stage s : d.stages()) if (!ChallengeDef.SCRIPTS.contains(s.script())) problems.add(d.id() + ": unknown script " + s.script());
        for (String c : d.rewards().cosmetics()) if (!Cosmetics.exists(c)) problems.add(d.id() + ": unknown cosmetic " + c);
        String adv = d.rewards().advancement();
        if (!adv.isEmpty() && server.getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, adv)) == null)
            problems.add(d.id() + ": unknown advancement " + adv);
        if (d.stages().isEmpty()) problems.add(d.id() + ": no stages");
    }
}
