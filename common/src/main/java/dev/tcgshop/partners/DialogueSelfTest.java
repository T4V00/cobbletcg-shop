package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.calls.CallState;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0 selftest "dialogue" (story phase 3, living dialogue): the variant key grammar (parse / split / index), the
 * no-repeat picks (never the same twice in a row, everything heard before anything repeats, reset), conditional variants
 * (preferred when they fit, never when they do not), the context bands (bond, money, night), the reactions bus rules
 * (daily cap, gap, topic order, story beats -> topics), the heard record NBT, and the lang: every optional topic has its
 * generic fallback, every variant of every family has known tags, a unique number, fits a call line and keeps its args,
 * and the new UI strings exist (en_us + es_es).
 */
public final class DialogueSelfTest {
    private DialogueSelfTest() {}

    private static int checks;

    private static void check(boolean ok, String what, List<String> fails) {
        checks++;
        if (!ok) fails.add(what);
    }

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        checks = 0;

        // ---------------------------------------------------------------- grammar
        LineVariants.Seg a = LineVariants.parse("checkin");
        check(a != null && a.topic().equals("checkin") && a.v() == 1 && a.tags().isEmpty(), "parse: variant 1", fails);
        LineVariants.Seg b = LineVariants.parse("checkin~3");
        check(b != null && b.v() == 3 && b.tags().isEmpty(), "parse: ~3", fails);
        LineVariants.Seg c = LineVariants.parse("react_badge_kanto_brock@night@bond_high~12");
        check(c != null && c.topic().equals("react_badge_kanto_brock") && c.v() == 12 && c.tags().equals(Set.of("night", "bond_high")), "parse: tags", fails);
        check(LineVariants.parse("checkin@night") == null, "parse: a tag needs ~v", fails);
        check(LineVariants.parse("checkin~1") == null && LineVariants.parse("checkin~57") == null && LineVariants.parse("checkin~0") == null, "parse: v range", fails);
        check(LineVariants.parse("Check-in") == null && LineVariants.parse("") == null && LineVariants.parse(null) == null, "parse: bad text", fails);
        check(LineVariants.suffix(List.of(), 1).isEmpty() && LineVariants.suffix(List.of(), 4).equals("~4")
                && LineVariants.suffix(List.of("night", "rain"), 5).equals("@night@rain~5"), "suffix", fails);
        String[] sp = LineVariants.split("tcgshop.pline.iono.checkin@night~3.1");
        check(sp != null && sp[0].equals("tcgshop.pline.iono.") && sp[1].equals("checkin@night~3"), "split: partner line", fails);
        check(LineVariants.split("tcgshop.pline.iono.checkin.2") == null, "split: only line 1 indexes a variant", fails);
        String[] sc = LineVariants.split("tcgshop.call.s.stuck_money~2.1");
        check(sc != null && sc[0].equals("tcgshop.call.s.") && sc[1].equals("stuck_money~2"), "split: professor script", fails);
        String[] sg = LineVariants.split("tcgshop.preact.generic.react_badge~2");
        check(sg != null && sg[0].equals("tcgshop.preact.generic.") && sg[1].equals("react_badge~2"), "split: generic family", fails);
        check(LineVariants.numbered("tcgshop.pline.iono.checkin") && !LineVariants.numbered("tcgshop.preact.generic.react_badge"), "numbered", fails);
        check(LineVariants.first("tcgshop.pline.iono.checkin", "~2").equals("tcgshop.pline.iono.checkin~2.1")
                && LineVariants.first("tcgshop.hangout.line.pull_ok", "~2").equals("tcgshop.hangout.line.pull_ok~2"), "first line key", fails);

        Set<String> keys = new HashSet<>(List.of("tcgshop.pline.iono.checkin.1", "tcgshop.pline.iono.checkin.2", "tcgshop.pline.iono.checkin~2.1",
                "tcgshop.pline.iono.checkin~3.1", "tcgshop.pline.iono.checkin~4.1", "tcgshop.pline.iono.checkin@night~5.1",
                "tcgshop.pline.iono.checkin@night@rain~6.1", "tcgshop.preact.generic.react_badge", "tcgshop.preact.generic.react_badge~2",
                "tcgshop.pline.iono.greet.1", "unrelated.key"));
        Map<String, List<LineVariants.Variant>> idx = LineVariants.index(keys);
        List<LineVariants.Variant> ck = idx.getOrDefault("tcgshop.pline.iono.checkin", List.of());
        check(ck.size() == 6 && ck.get(0).v() == 1 && ck.get(5).v() == 6, "index: 6 checkin variants (got " + ck.size() + ")", fails);
        check(idx.getOrDefault("tcgshop.preact.generic.react_badge", List.of()).size() == 2 && idx.containsKey("tcgshop.pline.iono.greet")
                && idx.size() == 3, "index: families", fails);

        // ---------------------------------------------------------------- picks
        Set<String> day = Set.of("day"), night = Set.of("night"), storm = Set.of("night", "rain");
        long state = 0;
        int lastV = -1;
        boolean noRepeat = true, noNight = true;
        Set<Integer> firstRound = new HashSet<>();
        for (int i = 0; i < 40; i++) {
            LineVariants.Choice ch = LineVariants.choose(ck, day, state, 1234L + i);
            if (ch.variant() == null) { noRepeat = false; break; }
            int v = ch.variant().v();
            if (v == lastV) noRepeat = false;
            if (v >= 5) noNight = false;
            if (i < 4) firstRound.add(v);
            lastV = v;
            state = ch.state();
        }
        check(noRepeat, "never the same variant twice in a row", fails);
        check(noNight, "a variant whose tags do not fit is never picked", fails);
        check(firstRound.equals(Set.of(1, 2, 3, 4)), "every fitting variant is heard before any repeats (got " + firstRound + ")", fails);
        LineVariants.Choice n1 = LineVariants.choose(ck, night, 0, 99L);
        check(n1.variant() != null && n1.variant().v() == 5, "a fitting tagged variant comes first", fails);
        LineVariants.Choice n2 = LineVariants.choose(ck, storm, 0, 7L);
        check(n2.variant() != null && n2.variant().tagged(), "storm: a tagged variant first", fails);
        LineVariants.Choice n3 = LineVariants.choose(ck, storm, n2.state(), 7L);
        check(n3.variant() != null && n3.variant().tagged() && n3.variant().v() != n2.variant().v(), "storm: the other tagged one next", fails);
        List<LineVariants.Variant> one = List.of(new LineVariants.Variant(1, Set.of(), ""));
        LineVariants.Choice o1 = LineVariants.choose(one, day, 0, 1), o2 = LineVariants.choose(one, day, o1.state(), 2);
        check(o1.variant() != null && o2.variant() != null && o2.variant().v() == 1, "a lone variant still plays", fails);
        List<LineVariants.Variant> two = List.of(new LineVariants.Variant(1, Set.of(), ""), new LineVariants.Variant(2, Set.of(), "~2"));
        long st2 = 0;
        int prev = -1;
        boolean alternates = true;
        for (int i = 0; i < 10; i++) {
            LineVariants.Choice ch = LineVariants.choose(two, day, st2, i * 31L);
            if (ch.variant() == null || ch.variant().v() == prev) alternates = false;
            prev = ch.variant() == null ? -1 : ch.variant().v();
            st2 = ch.state();
        }
        check(alternates, "two variants alternate after the reset", fails);
        check(LineVariants.choose(List.of(new LineVariants.Variant(2, Set.of("night"), "@night~2")), day, 0, 1).variant() == null,
                "only unfitting variants: none (the caller falls back)", fails);
        long h = LineVariants.hear(LineVariants.hear(0, 3), 56);
        check(LineVariants.heard(h, 3) && LineVariants.heard(h, 56) && !LineVariants.heard(h, 4) && LineVariants.last(h) == 56, "heard record bits", fails);
        check(!LineVariants.eligible(new LineVariants.Variant(2, Set.of("bogus"), "@bogus~2"), Set.of("bogus")), "unknown tags never fit", fails);

        // ---------------------------------------------------------------- context bands
        check(Dialogue.bondTag(0).equals("bond_low") && Dialogue.bondTag(24).equals("bond_low") && Dialogue.bondTag(25).equals("bond_mid")
                && Dialogue.bondTag(64).equals("bond_mid") && Dialogue.bondTag(65).equals("bond_high") && Dialogue.bondTag(99).equals("bond_high")
                && Dialogue.bondTag(100).equals("bond_max"), "bond bands", fails);
        check(Dialogue.moneyTags(-1).isEmpty() && Dialogue.moneyTags(100).equals(List.of("broke")) && Dialogue.moneyTags(50_000).isEmpty()
                && Dialogue.moneyTags(6_000_000).equals(List.of("rich")) && Dialogue.moneyTags(2_000_000_000L).contains("tycoon"), "money bands", fails);
        check(!Dialogue.night(6000) && Dialogue.night(13000) && Dialogue.night(18000) && !Dialogue.night(23000) && Dialogue.night(24000 * 5 + 14000),
                "night clock", fails);
        for (String t : List.of("bond_low", "bond_mid", "bond_high", "bond_max", "broke", "rich", "tycoon", "night", "day", "story_off", "act1", "act6",
                "declined", "first", "again", "kanto", "sinnoh"))
            check(LineVariants.TAGS.contains(t), "tag " + t + " is known", fails);

        // ---------------------------------------------------------------- reactions bus rules
        Map<String, Long> rd = new HashMap<>();
        check(PartnerReactions.repeatableAllowed(0, 3, rd, "react_grade10", 5), "bus: first text of the day", fails);
        rd.put("react_grade10", 5L);
        check(!PartnerReactions.repeatableAllowed(0, 3, rd, "react_grade10", 5) && PartnerReactions.repeatableAllowed(0, 3, rd, "react_grade10", 6),
                "bus: once per topic per day", fails);
        check(!PartnerReactions.repeatableAllowed(3, 3, new HashMap<>(), "react_shiny", 1), "bus: daily text cap", fails);
        check(PartnerReactions.gapOver(0, 1000, 90) && !PartnerReactions.gapOver(1000, 60_000, 90) && PartnerReactions.gapOver(1000, 91_000, 90),
                "bus: gap", fails);
        check(PartnerReactions.bases("misty", List.of("react_badge_kanto_brock", "react_badge")).equals(List.of(
                "tcgshop.pline.misty.react_badge_kanto_brock", "tcgshop.pline.misty.react_badge", "tcgshop.preact.generic.react_badge")),
                "bus: own topics first, then the generic families (none for per-leader topics)", fails);
        for (String beat : dev.tcgshop.story.Story.PR_BEATS) {
            if (beat.equals("pr:base")) continue;
            String t = PartnerReactions.beatTopic(beat);
            check(t != null && PartnerLines.OPTIONAL.containsKey(t), "story beat " + beat + " -> a known topic (" + t + ")", fails);
        }
        check(PartnerReactions.beatTopic("pr:piece_3").equals("react_buyout_4") && PartnerReactions.beatTopic("pr:champion").equals("react_champion_tcg")
                && PartnerReactions.beatTopic("pr:nope") == null && PartnerReactions.beatTopic("story_dragon") == null, "beat topics", fails);
        for (String t : List.of("react_e4", "react_tcgbadge", "react_shiny", "react_shiny_card", "react_grade10", "react_vevent", "react_rivalry",
                "react_titlematch_lost", "react_badge", "react_badge_kanto_misty", "react_region_johto", PartnerLines.MISSED_CALL))
            check(PartnerLines.OPTIONAL.containsKey(t), "optional topic " + t, fails);
        check(PartnerLines.maxLines("greet") == 1 && PartnerLines.maxLines("bye") == 1 && PartnerLines.maxLines("react_grade10") == 1
                && PartnerLines.maxLines("react_champion_kanto") == 3 && PartnerLines.maxLines("daily") == 3
                && PartnerLines.maxLines("checkin") == PartnerLines.MAX_LINES && PartnerLines.maxLines("missed_call") == 1, "lines per variant", fails);
        check(PartnerLines.knownTopic("react_badge_sinnoh_corrado") && PartnerLines.knownTopic("gift_card") && !PartnerLines.knownTopic("react_nap"),
                "known topics", fails);
        check(CallScripts.valid(PartnerLines.REACT_SCRIPT), "the reaction call script is valid", fails);

        // ---------------------------------------------------------------- state NBT
        CallState.Entry e = new CallState.Entry();
        e.heard.put("pline.iono.checkin", LineVariants.hear(0, 7));
        e.storyPending.put("story_dragon", 123L);
        e.reactCountDay = 9;
        e.reactTexts = 2;
        e.reactCalls = 1;
        e.reactLastMs = 456;
        CallState.Entry r = CallState.roundTrip(e);
        check(r.heard.equals(e.heard) && r.storyPending.equals(e.storyPending) && r.reactCountDay == 9 && r.reactTexts == 2 && r.reactCalls == 1
                && r.reactLastMs == 456, "heard / pending / bus counters NBT round trip", fails);
        CallState.Entry fresh = CallState.roundTrip(new CallState.Entry());
        check(fresh.heard.isEmpty() && fresh.storyPending.isEmpty() && fresh.reactCountDay == -1, "older saves: nothing heard", fails);

        // ---------------------------------------------------------------- lang
        lang(fails);
        return fails.isEmpty() ? "OK (" + checks + " checks)" : "FAIL (" + fails.size() + "/" + checks + "): " + String.join("; ", fails);
    }

    /** New UI strings of story phase 3. */
    static List<String> uiKeys() {
        List<String> k = new ArrayList<>(List.of("tcgshop.call.s.react.1", "tcgshop.hangout.live"));
        for (dev.tcgshop.story.StoryLeague.Member m : dev.tcgshop.story.StoryLeague.all()) k.add("tcgshop.story.member." + m.trainerId());
        for (int i = 0; i < 4; i++) k.add("tcgshop.rivalry.what." + i);
        return k;
    }

    private static void lang(List<String> fails) {
        JsonObject en, es;
        try {
            en = CallDialog.readJar("/assets/tcgshop/lang/en_us.json");
            es = CallDialog.readJar("/assets/tcgshop/lang/es_es.json");
        } catch (Exception ex) {
            check(false, "lang files readable: " + ex, fails);
            return;
        }
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject l = code.equals("en_us") ? en : es;
            List<String> bad = new ArrayList<>();
            // optional topics: the generic fallback exists (variant 1), fits and keeps its args
            for (Map.Entry<String, Integer> t : PartnerLines.OPTIONAL.entrySet()) {
                if (PartnerLines.noGeneric(t.getKey())) continue;
                String k = PartnerLines.REACT_GENERIC_PREFIX + t.getKey();
                if (!l.has(k) || l.get(k).getAsString().isBlank()) bad.add("missing " + k);
            }
            for (String k : uiKeys()) if (!l.has(k) || l.get(k).getAsString().isBlank()) bad.add("missing " + k);
            // every variant family: known tags, unique variant numbers, fit, args
            Map<String, String> vOwner = new HashMap<>();
            for (String k : l.keySet()) {
                String fam = null;
                for (String p : LineVariants.SINGLE) if (k.startsWith(p)) fam = p;
                if (fam == null && k.startsWith("tcgshop.call.s.")) fam = "tcgshop.call.s.";
                if (fam == null) continue; // partner lines: PartnersSelfTest
                String rest = k.substring(fam.length());
                String nPart = "";
                if (fam.equals("tcgshop.call.s.")) {
                    int dot = rest.lastIndexOf('.');
                    if (dot <= 0) { bad.add("orphan " + k); continue; }
                    nPart = rest.substring(dot + 1);
                    rest = rest.substring(0, dot);
                }
                LineVariants.Seg seg = LineVariants.parse(rest);
                if (seg == null) {
                    if (fam.equals("tcgshop.call.s.")) continue; // older professor keys outside the grammar: CallsSelfTest
                    bad.add("malformed " + k);
                    continue;
                }
                if (!LineVariants.TAGS.containsAll(seg.tags())) bad.add("unknown tag in " + k);
                String suf = LineVariants.suffix(seg.tags(), seg.v());
                String prevS = vOwner.putIfAbsent(fam + seg.topic() + "~" + seg.v(), suf);
                if (prevS != null && !prevS.equals(suf)) bad.add("variant number used twice " + k);
                String v = l.get(k).getAsString();
                if (!CallDialog.fits(v)) bad.add("too long " + k);
                if (seg.v() > 1 || !seg.tags().isEmpty()) { // a variant keeps the args of its variant 1
                    String first = fam.equals("tcgshop.call.s.") ? fam + seg.topic() + "." + nPart : fam + seg.topic();
                    if (!l.has(first)) bad.add("variant without variant 1: " + k);
                    else if (PartnerLines.maxArg(v) > PartnerLines.maxArg(l.get(first).getAsString())
                            && PartnerLines.maxArg(v) > Math.max(0, PartnerLines.maxArgOf(seg.topic()))) bad.add("bad arg in " + k);
                } else if (fam.equals(PartnerLines.REACT_GENERIC_PREFIX) && PartnerLines.maxArgOf(seg.topic()) >= 0
                        && PartnerLines.maxArg(v) > PartnerLines.maxArgOf(seg.topic())) bad.add("bad arg in " + k);
            }
            check(bad.isEmpty(), code + " dialogue lines " + (bad.size() > 15 ? bad.subList(0, 15) + " (+" + (bad.size() - 15) + ")" : bad), fails);
        }
        List<String> parity = new ArrayList<>();
        for (String k : en.keySet())
            if ((k.startsWith(PartnerLines.REACT_GENERIC_PREFIX) || k.startsWith(PartnerLines.GENERIC_PREFIX) || k.startsWith("tcgshop.call.s.")) && !es.has(k))
                parity.add("es lacks " + k);
        for (String k : es.keySet())
            if ((k.startsWith(PartnerLines.REACT_GENERIC_PREFIX) || k.startsWith(PartnerLines.GENERIC_PREFIX) || k.startsWith("tcgshop.call.s.")) && !en.has(k))
                parity.add("en lacks " + k);
        check(parity.isEmpty(), "dialogue line parity " + (parity.size() > 12 ? parity.subList(0, 12) : parity), fails);
    }
}
