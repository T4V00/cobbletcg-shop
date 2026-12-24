package dev.tcgshop.packduel;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.TrainerBattle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;

/** 2.4.0 selftest "pack_challenger": difficulty curve, pack pick, teams, lines in the language files. */
public final class PackDuelSelfTest {
    private PackDuelSelfTest() {}

    public static String run(net.minecraft.server.level.ServerLevel world) {
        List<String> bad = new ArrayList<>();
        curve(bad);
        pick(bad);
        teams(bad);
        lines(bad);
        catalogue(bad);
        body(bad, world);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] pack_challenger FAIL: {}", b);
        return bad.isEmpty() ? "OK" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    /** 2.7.3: Cobblemon must see the NPC behind the trainer, or its Pokémon never come out (battle stuck at turn 0). */
    private static void body(List<String> bad, net.minecraft.server.level.ServerLevel world) {
        if (!TrainerBattle.available()) return;
        var npc = dev.tcgshop.entity.TcgEntities.PACK_CHALLENGER.create(world);
        if (npc == null) { bad.add("no challenger"); return; }
        npc.moveTo(3, 70, 5);
        String err = TrainerBattle.bodyCheck(npc);
        check(bad, err == null, "trainer body: " + err);
    }

    private static void check(List<String> bad, boolean ok, String what) { if (!ok) bad.add(what); }

    private static void curve(List<String> bad) {
        PackDuelRules.Curve c = new PackDuelRules.Curve(-3, 6, 80, 6, 5);
        check(bad, PackDuelRules.difficulty(1, 5_000, 1_000_000) == 0 && PackDuelRules.difficulty(5_000, 5_000, 1_000_000) == 0
                && PackDuelRules.difficulty(9_000_000, 5_000, 1_000_000) == 1, "difficulty ends");
        check(bad, Math.abs(PackDuelRules.difficulty(70_711, 5_000, 1_000_000) - 0.5) < 0.01, "difficulty middle");
        check(bad, PackDuelRules.difficulty(100, 0, 0) == 0.5, "broken config");
        for (int best : new int[]{1, 20, 50, 100}) {
            PackDuelRules.Plan last = null;
            for (int i = 0; i <= 20; i++) {
                PackDuelRules.Plan p = PackDuelRules.plan(i / 20.0, best, 6, c);
                check(bad, p.level() >= 1 && p.level() <= 100 && p.size() >= 2 && p.size() <= 6 && p.ivs() >= 0 && p.ivs() <= 6 && p.ai() >= 0 && p.ai() <= 5
                        && p.items() <= p.size(), "plan out of range at " + i + "/" + best);
                if (last != null) check(bad, p.level() >= last.level() && p.size() >= last.size() && p.ivs() >= last.ivs() && p.ai() >= last.ai()
                        && p.items() >= last.items() && p.tier() >= last.tier(), "easier for a more expensive pack at " + i + "/" + best);
                last = p;
            }
        }
        PackDuelRules.Plan easy = PackDuelRules.plan(0, 30, 1, c), hard = PackDuelRules.plan(1, 60, 1, c);
        check(bad, easy.level() == 27 && easy.size() == 2 && easy.ivs() == 0 && easy.items() == 0 && easy.ai() == 1, "cheap pack not fair: " + easy);
        check(bad, hard.level() == 80 && hard.size() == 6 && hard.ivs() == 6 && hard.items() == 6 && hard.ai() == 5 && hard.tier() == 2, "expensive pack not hard: " + hard);
        check(bad, PackDuelRules.plan(1, 90, 6, c).level() == 96, "level offset");
        check(bad, !PackDuelRules.offered(1, 10, c) && PackDuelRules.offered(0, 1, c) && PackDuelRules.offered(1, 68, c), "who is offered an expensive pack");
        check(bad, PackDuelRules.sameTerms(30, 3, PackDuelRules.plan(0, 30, 6, c)) && !PackDuelRules.sameTerms(7, 2, PackDuelRules.plan(0, 100, 6, c)), "swapping the party after reading the terms");
        check(bad, PackDuelRules.stars(0) == 1 && PackDuelRules.stars(1) == 5 && PackDuelRules.stars(0.5) == 3, "stars");
    }

    private static void pick(List<String> bad) {
        List<Long> v = List.of(5_000L, 0L, 50_000L, 1_000_000L);
        int[] n = new int[4];
        for (int i = 0; i < 10_000; i++) n[PackDuelRules.pick(v, 0.8, i / 10_000.0)]++;
        check(bad, n[1] == 0, "a pack without price was picked");
        check(bad, n[0] > 5 * n[2] && n[2] > n[3] && n[3] > 0, "cheap packs are not the common ones: " + n[0] + "/" + n[2] + "/" + n[3]);
        check(bad, PackDuelRules.pick(List.of(), 1, 0.5) == -1 && PackDuelRules.pick(List.of(0L), 1, 0.5) == -1 && PackDuelRules.pick(v, 1, 1) == 3, "pick ends");
        check(bad, PackDuelRules.evolve("weedle>kakuna@7>beedrill@10", 6).equals("weedle") && PackDuelRules.evolve("weedle>kakuna@7>beedrill@10", 7).equals("kakuna")
                && PackDuelRules.evolve("weedle>kakuna@7>beedrill@10", 90).equals("beedrill") && PackDuelRules.evolve("snorlax", 1).equals("snorlax"), "evolution lines");
    }

    private static void teams(List<String> bad) {
        PackDuelRules.Curve c = new PackDuelRules.Curve(-3, 6, 80, 6, 5);
        RandomSource r = RandomSource.create(24);
        for (PackTrainers.Archetype a : PackTrainers.Archetype.values())
            for (int i = 0; i <= 20; i++) {
                double d = i / 20.0;
                PackDuelRules.Plan p = PackTrainers.adjust(PackDuelRules.plan(d, 45, 6, c), a, 5);
                List<String> team = PackTrainers.team(a, p, r);
                check(bad, team.size() == p.size(), a.key + " at " + d + ": " + team.size() + " of " + p.size());
                int held = 0;
                for (String s : team) {
                    TrainerBattle.Spec sp = TrainerBattle.parseSpec(s);
                    if (s.contains("held_item=")) held++;
                    check(bad, sp.level() == p.level() && !sp.species().isEmpty() && !sp.species().contains(">") && !sp.species().contains("@") && s.contains("uncatchable=yes"), "spec " + s);
                }
                check(bad, held == Math.min(p.items(), team.size()), a.key + " holds " + held + " items, not " + p.items());
                check(bad, PackTrainers.pick(d, r) != null, "nobody at " + d);
            }
    }

    private static void lines(List<String> bad) {
        for (String lang : new String[]{"en_us", "es_es"}) {
            try (var in = PackDuelSelfTest.class.getResourceAsStream("/assets/tcgshop/lang/" + lang + ".json")) {
                if (in == null) { bad.add("no " + lang); continue; }
                var o = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                PackChallengers.COMMON.forEach((cat, n) -> {
                    for (int i = 0; i < n; i++) check(bad, o.has("tcgshop.packch.line." + cat + "." + i), lang + " line " + cat + "." + i);
                    if (PackChallengers.OWN_CATS.contains(cat)) for (PackTrainers.Archetype a : PackTrainers.Archetype.values())
                        for (int i = 0; i < PackChallengers.OWN; i++) check(bad, o.has("tcgshop.packch.line." + cat + "." + a.key + "." + i), lang + " line " + cat + "." + a.key + "." + i);
                });
                for (PackTrainers.Archetype a : PackTrainers.Archetype.values()) check(bad, o.has(a.roleKey()), lang + " " + a.roleKey());
            } catch (Exception e) {
                bad.add(lang + ": " + e);
            }
        }
    }

    private static void catalogue(List<String> bad) {
        List<ResourceLocation> all = PackChallengers.candidates();
        if (all.isEmpty()) return; // no card library loaded
        RandomSource r = RandomSource.create(7);
        for (int i = 0; i < 200; i++) {
            ResourceLocation id = PackChallengers.pickPack(r, 1 + i % 100);
            if (id == null || !all.contains(id)) { bad.add("picked " + id); return; }
        }
    }
}
