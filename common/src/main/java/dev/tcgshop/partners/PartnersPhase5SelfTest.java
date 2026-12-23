package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallState;
import net.minecraft.nbt.CompoundTag;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0 (partners phase 5) part of the "partners" selftest (called by {@link PartnersSelfTest#run}): the 32-partner roster
 * (all flagged v1 and selectable, group sizes, every partner fully voiced but Oak, Elm / Rowan voiced, voice / chats /
 * cafe / deck data, voice moods backed by an approved card), the picker layout at GUI scales 1-4 for common window sizes,
 * the reaction / former partner rules (record sale, absence, once a day, former rotation, line keys), their generic lang
 * lines and the Professor app strings in en_us + es_es, and the CallState phase 5 NBT round trip + migration. The
 * per-partner reaction lines are checked with every other bond topic by PartnersSelfTest (PHASE5_TOPICS are bond topics).
 */
final class PartnersPhase5SelfTest {
    private PartnersPhase5SelfTest() {}

    /** Partners per group in the bundled roster. */
    static final Map<String, Integer> GROUP_SIZES = Map.of("professor", 8, "gym_leader", 12, "champion", 5, "friend", 7);

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }

    static int run(Partners.Data d, List<String> fails) {
        int checks = 0;

        // ---------------------------------------------------------------- roster
        check(d.partners().size() == Partners.ROSTER, "phase 5: " + Partners.ROSTER + " partners", fails);
        Map<String, Integer> sizes = new HashMap<>();
        List<String> notV1 = new ArrayList<>(), unvoiced = new ArrayList<>(), data = new ArrayList<>();
        for (Partners.Partner p : d.partners()) {
            sizes.merge(p.group(), 1, Integer::sum);
            if (!p.v1() || !Partners.selectable(p.id(), false)) notV1.add(p.id());
            if (!p.id().equals("oak") && !PartnerLines.voiced(p.id())) unvoiced.add(p.id());
            if (p.voice().ring() == null) data.add(p.id() + " ring");
            if (p.deck().isEmpty()) data.add(p.id() + " deck");
            Set<String> moods = new HashSet<>();
            for (Partners.Card c : p.approvedCards()) moods.add(c.mood());
            for (Map.Entry<String, String> m : p.voice().moods().entrySet())
                if (!moods.contains(m.getValue())) data.add(p.id() + " mood " + m.getKey() + "=" + m.getValue() + " has no approved card");
        }
        check(sizes.equals(GROUP_SIZES), "group sizes " + GROUP_SIZES + " (got " + sizes + ")", fails);
        check(notV1.isEmpty(), "every partner v1 + selectable without allPartners " + notV1, fails);
        check(unvoiced.isEmpty(), "every partner but Oak speaks their own lines " + unvoiced, fails);
        check(data.isEmpty(), "partner data " + data, fails);
        check(PartnerLines.voiced("elm") && PartnerLines.voiced("rowan") && !PartnerLines.voiced("oak") && !PartnerLines.voiced("birch"),
                "Elm / Rowan voiced, Oak / Birch keep the professor lines", fails);
        check(Partners.selectableList(false).size() == Partners.ROSTER, "selectable list = the whole roster", fails);
        checks += 6;

        // ---------------------------------------------------------------- picker layout (GUI scales 1-4)
        int most = 0;
        for (int n : GROUP_SIZES.values()) most = Math.max(most, n);
        List<String> bad = new ArrayList<>();
        int[][] screens = {{3840, 2160}, {2560, 1440}, {1920, 1080}, {1600, 900}, {1366, 768}, {1280, 720}, {854, 480}};
        for (int[] sc : screens) {
            for (int scale = 1; scale <= 4; scale++) {
                int w = (int) Math.ceil(sc[0] / (double) scale), h = (int) Math.ceil(sc[1] / (double) scale);
                PickerLayout l = PickerLayout.of(w, h, most);
                String at = sc[0] + "x" + sc[1] + "@" + scale;
                if (l.px() < 0 || l.py() < 0 || l.px() + l.pw() > w || l.py() + l.ph() > h) bad.add(at + " panel outside");
                if (l.cols() < 1 || l.cell() < PickerLayout.MIN_CELL || l.cell() > PickerLayout.MAX_CELL || l.colW() < l.cell()) bad.add(at + " cells");
                if (l.cols() * l.colW() > l.gw() || l.gh() < 20) bad.add(at + " grid");
                if (l.tabW(Partners.GROUPS.size()) < 20) bad.add(at + " tabs");
                if (w >= 320 && h >= 180 && l.maxScroll(most) > 0) bad.add(at + " biggest group scrolls");
                double s = l.scrollTo(most - 1, most, 0);
                int top = ((most - 1) / l.cols()) * l.rowH();
                if (s < 0 || s > l.maxScroll(most) || top < s || top + Math.min(l.rowH(), l.gh()) > s + l.gh() + 0.5) bad.add(at + " scrollTo last");
                if (l.scrollTo(0, most, s) != 0) bad.add(at + " scrollTo first");
            }
        }
        check(bad.isEmpty(), "picker layout " + bad, fails);
        checks++;

        // ---------------------------------------------------------------- reaction rules
        check(PartnerReactions.recordSale(30_000, 10_000, 25_000) && !PartnerReactions.recordSale(20_000, 0, 25_000)
                && !PartnerReactions.recordSale(30_000, 30_000, 25_000) && !PartnerReactions.recordSale(30_000, 40_000, 25_000),
                "record sale: at least the minimum and a new best", fails);
        long hour = 3_600_000L;
        check(PartnerReactions.absent(1, 1 + 72 * hour, 72) && !PartnerReactions.absent(1, 71 * hour, 72) && !PartnerReactions.absent(0, 999 * hour, 72),
                "absence: hours offline, unknown last seen never counts", fails);
        Map<String, Long> rd = new HashMap<>(Map.of(PartnerLines.REACT_SALE, 5L));
        check(!PartnerReactions.freeToday(rd, PartnerLines.REACT_SALE, 5) && PartnerReactions.freeToday(rd, PartnerLines.REACT_SALE, 6)
                && PartnerReactions.freeToday(rd, PartnerLines.REACT_GOD, 5), "one text per topic per day", fails);
        check(!PartnerReactions.formerDue(-1, 100, 5) && !PartnerReactions.formerDue(10, 14, 5) && PartnerReactions.formerDue(10, 15, 5),
                "former texts: timer", fails);
        Map<String, Integer> bond = new HashMap<>(Map.of("iono", 40, "misty", 40, "arven", 10, "penny", 0, "ghost", 30));
        Set<String> got = new HashSet<>();
        for (long day = 0; day < 6; day++) got.add(PartnerReactions.former(bond, "iono", day, id -> !id.equals("ghost")));
        check(got.equals(Set.of("misty", "arven")) && PartnerReactions.former(bond, "iono", 3, id -> true) != null
                && PartnerReactions.former(Map.of("iono", 50), "iono", 1, id -> true) == null
                && "misty".equals(PartnerReactions.former(bond, "iono", 0, id -> true)),
                "former partner: bonded, known, not active, rotating (highest bond first)", fails);
        Map<String, Integer> five = Map.of("iono", 50, "a", 9, "b", 8, "c", 7, "d", 6, "e", 5);
        Set<String> spaced = new HashSet<>();
        for (long day = 3; day < 3 + 5 * 5; day += 5) spaced.add(PartnerReactions.former(five, "iono", PartnerReactions.formerTurn(day, 5), id -> true));
        check(spaced.size() == 5, "former partner: every one takes a turn with texts formerTextDays apart", fails);
        Partners.Partner iono = d.find("iono");
        Partners.Partner plain = Partners.parse("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\"}]}").find("a");
        check(iono != null && PartnerReactions.lineKey(iono, PartnerLines.REACT_DON).equals("tcgshop.pline.iono.react_don.1")
                && PartnerReactions.lineKey(plain, PartnerLines.FORMER).equals(PartnerLines.REACT_GENERIC_PREFIX + PartnerLines.FORMER),
                "reaction line keys (own, else generic)", fails);
        check(PartnerLines.BOND_TOPICS.containsAll(PartnerLines.PHASE5_TOPICS) && PartnerLines.MAX_ARG.get(PartnerLines.REACT_SALE) == 1
                && PartnerLines.MAX_ARG.get(PartnerLines.REACT_GOD) == 1 && PartnerLines.MAX_ARG.get(PartnerLines.FORMER) == 0,
                "phase 5 topics are bond topics with their arg limits", fails);
        checks += 7;

        // ---------------------------------------------------------------- lang: generic reactions + Professor app
        JsonObject en = lang("en_us"), es = lang("es_es");
        if (en == null || es == null) {
            check(false, "lang files readable", fails);
            return checks + 1;
        }
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject l = code.equals("en_us") ? en : es;
            List<String> missing = new ArrayList<>();
            for (String t : PartnerLines.PHASE5_TOPICS) {
                String k = PartnerLines.REACT_GENERIC_PREFIX + t;
                if (!l.has(k) || l.get(k).getAsString().isBlank()) { missing.add("missing " + k); continue; }
                String v = l.get(k).getAsString();
                if (!CallDialog.fits(v) || PartnerLines.maxArg(v) > PartnerLines.MAX_ARG.getOrDefault(t, 0)) missing.add("bad " + k);
            }
            for (String k : l.keySet())
                if (k.startsWith(PartnerLines.REACT_GENERIC_PREFIX)) { // 2.3.0 (story phase 3): + variants and the bus's topics
                    LineVariants.Seg seg = LineVariants.genericSeg(k, PartnerLines.REACT_GENERIC_PREFIX);
                    if (seg == null || !(PartnerLines.PHASE5_TOPICS.contains(seg.topic()) || PartnerLines.OPTIONAL.containsKey(seg.topic())))
                        missing.add("orphan " + k);
                }
            for (String k : new String[]{"tcgshop.call.app.title.partner", "tcgshop.call.app.sub.partner"})
                if (!l.has(k) || PartnerLines.maxArg(l.get(k).getAsString()) != 1) missing.add("bad " + k);
            check(missing.isEmpty(), code + " phase 5 lines " + missing, fails);
            checks++;
        }
        List<String> parity = new ArrayList<>();
        for (String k : en.keySet()) if (k.startsWith("tcgshop.preact.") && !es.has(k)) parity.add("es lacks " + k);
        for (String k : es.keySet()) if (k.startsWith("tcgshop.preact.") && !en.has(k)) parity.add("en lacks " + k);
        check(parity.isEmpty(), "phase 5 line parity " + parity, fails);
        checks++;

        // ---------------------------------------------------------------- CallState phase 5 NBT
        CallState.Entry e = new CallState.Entry();
        e.reactDay.put(PartnerLines.REACT_GOD, 12L);
        e.saleBest = 123_456;
        e.lastSeenMs = 987_654_321L;
        e.formerDay = 7;
        CallState.Entry r = CallState.roundTrip(e);
        check(r.reactDay.get(PartnerLines.REACT_GOD) == 12L && r.saleBest == 123_456 && r.lastSeenMs == 987_654_321L && r.formerDay == 7,
                "CallState phase 5 round trip", fails);
        CompoundTag old = new CallState.Entry().write();
        for (String k : new String[]{"rDay", "sBest", "seen", "fDay"}) old.remove(k); // a phase 4 save
        CallState.Entry mg = CallState.Entry.read(old);
        check(mg.reactDay.isEmpty() && mg.saleBest == 0 && mg.lastSeenMs == 0 && mg.formerDay == -1, "migration: no reactions yet", fails);
        // 2.3.0 (bond): the hard bond ledger shares reactDay with the reactions: its keys never look like a reaction topic,
        // and a save from before hard bond keeps every point (no ledger = nothing earned today, no carry, slow gate open)
        Map<String, Long> shared = new HashMap<>(Map.of(PartnerLines.REACT_GOD, 12L));
        Bond.ledgerAdd(shared, "iono", 12, new Bond.Gain(2, 10, false, false));
        CallState.Entry pre = new CallState.Entry();
        pre.bond.put("iono", 97);
        CallState.Entry kept = CallState.roundTrip(pre);
        check(!PartnerReactions.freeToday(shared, PartnerLines.REACT_GOD, 12) && PartnerReactions.freeToday(shared, PartnerLines.REACT_SALE, 12)
                && kept.bondOf("iono") == 97 && Bond.ledgerGot(kept.reactDay, "iono", 50) == 0 && Bond.ledgerFrac(kept.reactDay, "iono") == 0
                && Bond.slowOpen(Bond.ledgerSlow(kept.reactDay, "iono"), 50, Bond.DEFAULT_SLOW_DAYS, false), "hard bond: older saves keep their points", fails);
        checks += 3;
        return checks;
    }

    private static JsonObject lang(String code) {
        try (InputStream in = PartnersPhase5SelfTest.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            return null;
        }
    }
}
