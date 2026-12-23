package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.cobblemon.MonProgress;
import dev.tcgshop.compat.rct.RctGyms;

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
 * 2.3.0 (bond) part of the "partners" selftest (called by {@link PartnersSelfTest#run}): the hard bond math (bands, daily
 * caps, gain scale, carried hundredths, the slow 95-99 band, birthdays, the day ledger, the balance: 45+ in-game days of
 * perfect play to max bond and clearly more for casual play), the partner gift rules (sender, card value pick, badge once),
 * the partners.json "mons" / "badge" data (species in the species map, the 7 expected badges, each an RCT leader's), the
 * parser, the config defaults, the gift lines in en_us + es_es and the ledger / badge claim NBT round trip. 2.3.0 (bond
 * fixes): capLeft / capBlocks (gifts and hangouts wait instead of being used up for 0), the progress in hundredths and its
 * text, a capped gain keeping the carry, the capped max-bond gift pick and the day with doDaylightCycle off.
 */
final class PartnersBondSelfTest {
    private PartnersBondSelfTest() {}

    /** The partners with a COBBLEVERSE Badges badge (the other 25 have none there). */
    static final Map<String, String> BADGES = Map.of("brock", "cobbleversebadges:kanto_boulder_badge", "misty", "cobbleversebadges:kanto_cascade_badge",
            "surge", "cobbleversebadges:kanto_thunder_badge", "erika", "cobbleversebadges:kanto_rainbow_badge",
            "giovanni", "cobbleversebadges:kanto_earth_badge", "morty", "cobbleversebadges:johto_fog_badge",
            "gardenia", "cobbleversebadges:sinnoh_forest_badge");

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }

    static int run(Partners.Data d, List<String> fails) {
        int checks = 0;
        int[] caps = Bond.DEFAULT_DAILY_CAPS, pct = Bond.DEFAULT_GAIN_PERCENT;

        // ---------------------------------------------------------------- hard bond math
        check(Bond.band(0) == 0 && Bond.band(24) == 0 && Bond.band(25) == 1 && Bond.band(44) == 1 && Bond.band(45) == 2 && Bond.band(65) == 3
                && Bond.band(85) == 4 && Bond.band(94) == 4 && Bond.band(95) == Bond.SLOW_BAND && Bond.band(99) == Bond.SLOW_BAND, "hard bond: bands", fails);
        check(Bond.dailyCap(0, caps, false) == 3 && Bond.dailyCap(25, caps, false) == 3 && Bond.dailyCap(45, caps, false) == 2
                && Bond.dailyCap(65, caps, false) == 1 && Bond.dailyCap(85, caps, false) == 1 && Bond.dailyCap(95, caps, false) == 1
                && Bond.dailyCap(100, caps, false) == 0, "hard bond: daily caps 3/3/2/1/1", fails);
        check(Bond.dailyCap(0, caps, true) == 6 && Bond.dailyCap(85, caps, true) == 2 && Bond.dailyCap(97, caps, true) == 1,
                "hard bond: birthdays double the cap (95+: one point that day)", fails);
        check(Bond.gainPercent(0, pct) == 100 && Bond.gainPercent(30, pct) == 75 && Bond.gainPercent(50, pct) == 50 && Bond.gainPercent(70, pct) == 35
                && Bond.gainPercent(90, pct) == 25 && Bond.gainPercent(96, pct) == 20, "hard bond: gains shrink by band", fails);
        Bond.Gain g = Bond.hardGain(0, 3, 0, 0, false, true, caps, pct);
        check(g.points() == 3 && g.frac() == 0 && !g.capped(), "hard bond: a small gain below 25 is whole", fails);
        g = Bond.hardGain(24, 10, 0, 0, false, true, caps, pct);
        check(g.points() == 3 && g.capped(), "hard bond: the cap of the band reached counts the day's points (24 -> 27)", fails);
        g = Bond.hardGain(10, 9, 0, 2, false, true, caps, pct);
        check(g.points() == 1 && g.capped(), "hard bond: the day's earlier points count toward the cap", fails);
        Bond.Gain half = Bond.hardGain(45, 1, 0, 0, false, true, caps, pct);
        Bond.Gain whole = Bond.hardGain(45, 1, half.frac(), 0, false, true, caps, pct);
        check(half.points() == 0 && half.frac() == 50 && !half.capped() && whole.points() == 1 && whole.frac() == 0, "hard bond: hundredths carry over", fails);
        Bond.Gain slow = Bond.hardGain(95, 5, 0, 0, false, true, caps, pct), shut = Bond.hardGain(95, 5, 0, 0, false, false, caps, pct);
        check(slow.points() == 1 && slow.slow() && shut.points() == 0 && shut.capped(), "hard bond: 95-99 one point when the slow gate is open", fails);
        check(Bond.hardGain(99, 50, 0, 0, false, true, caps, pct).points() == 1 && Bond.hardGain(100, 50, 0, 0, false, true, caps, pct).points() == 0
                && Bond.hardGain(40, -5, 0, 0, false, true, caps, pct).points() == 0, "hard bond: never past 100, no negative gain", fails);
        check(Bond.hardGain(0, 20, 0, 0, true, true, caps, pct).points() == 6, "hard bond: birthday cap 6 below 25", fails);
        check(Bond.slowOpen(-1, 5, 2, false) && !Bond.slowOpen(4, 5, 2, false) && Bond.slowOpen(3, 5, 2, false) && Bond.slowOpen(4, 5, 2, true)
                && Bond.slowOpen(9, 5, 2, false), "hard bond: slow gate every 2 days (birthday / clock back opens it)", fails);
        check(Bond.add(50, -5) == 45 && Bond.add(97, -1) == 96, "hard bond: losses unchanged", fails);
        checks += 13;

        // 2.3.0 (bond fixes): what is left today, progress below one point, the carry kept on a cut gain, the day
        check(Bond.capLeft(30, 0, false, true, caps) == 3 && Bond.capLeft(30, 2, false, true, caps) == 1 && Bond.capLeft(30, 3, false, true, caps) == 0
                && Bond.capLeft(30, 9, false, true, caps) == 0 && Bond.capLeft(30, 3, true, true, caps) == 3 && Bond.capLeft(90, 0, false, true, caps) == 1
                && Bond.capLeft(90, 1, false, true, caps) == 0 && Bond.capLeft(96, 0, false, true, caps) == 1 && Bond.capLeft(96, 0, false, false, caps) == 0
                && Bond.capLeft(100, 0, false, true, caps) == 0, "hard bond: capLeft (daily cap minus the day's points, slow gate at 95+)", fails);
        check(Bond.capBlocks(30, 0) && !Bond.capBlocks(30, 1) && Bond.capBlocks(96, 0) && !Bond.capBlocks(Bond.MAX, 0),
                "hard bond: a used-up day blocks gifts / hangouts, max bond never does", fails);
        Bond.Gain quarter = Bond.hardGain(90, 1, 50, 0, false, true, caps, pct);
        check(quarter.points() == 0 && quarter.frac() == 75 && Bond.progress(quarter, 50) == 25
                && Bond.progress(Bond.hardGain(90, 5, 0, 0, false, true, caps, pct), 0) == 125
                && Bond.progress(Bond.hardGain(10, 2, 0, 0, false, true, caps, pct), 0) == 200, "hard bond: progress in hundredths (85+: +0.25)", fails);
        Bond.Gain cut = Bond.hardGain(90, 1, 90, 1, false, true, caps, pct);
        check(cut.points() == 0 && cut.capped() && cut.frac() == 90 && Bond.progress(cut, 90) == 0,
                "hard bond: a gain cut by the cap keeps the carried hundredths", fails);
        check(Bond.progressText(25).equals("+0.25") && Bond.progressText(50).equals("+0.5") && Bond.progressText(5).equals("+0.05")
                && Bond.progressText(100).equals("+1") && Bond.progressText(125).equals("+1.25") && Bond.progressText(-3).equals("+0"),
                "hard bond: progress text", fails);
        check(Bond.dayOf(48_000, 5_000, true) == 2 && Bond.dayOf(6_000, 96_500, false) == 4 && Bond.dayOf(-5, 0, true) == 0,
                "bond day: the world clock, or game time with doDaylightCycle off", fails);
        checks += 6;

        // ledger (CallState.Entry#reactDay keys)
        Map<String, Long> led = new HashMap<>();
        boolean ledOk = Bond.ledgerGot(led, "iono", 7) == 0 && Bond.ledgerFrac(led, "iono") == 0 && Bond.ledgerSlow(led, "iono") == -1;
        Bond.ledgerAdd(led, "iono", 7, new Bond.Gain(3, 40, false, false));
        ledOk &= Bond.ledgerGot(led, "iono", 7) == 3 && Bond.ledgerFrac(led, "iono") == 40;
        Bond.ledgerAdd(led, "iono", 7, new Bond.Gain(1, 0, true, true));
        ledOk &= Bond.ledgerGot(led, "iono", 7) == 4 && Bond.ledgerSlow(led, "iono") == 7 && Bond.ledgerGot(led, "iono", 8) == 0
                && Bond.ledgerGot(led, "misty", 7) == 0;
        Bond.ledgerAdd(led, "iono", 8, new Bond.Gain(2, 0, false, false));
        ledOk &= Bond.ledgerGot(led, "iono", 8) == 2;
        for (String k : led.keySet()) ledOk &= k.startsWith(Bond.LEDGER) && !PartnerLines.PHASE5_TOPICS.contains(k);
        check(ledOk, "hard bond: per-partner day ledger (resets each day, never clashes with reaction topics)", fails);
        checks++;

        // balance: perfect daily play (3 full calls with the best chat replies, a loved gift, a cafe hangout)
        int[] perfect = {1, 1, 3, 1, 1, 3, 1, 1, 3, 5, 7}, casual = {1, 1, 2}, alternate = {1, 1, 2, 3};
        int dp = Bond.daysToMax(perfect, 1, caps, pct, Bond.DEFAULT_SLOW_DAYS), dc = Bond.daysToMax(casual, 1, caps, pct, Bond.DEFAULT_SLOW_DAYS),
                da = Bond.daysToMax(alternate, 2, caps, pct, Bond.DEFAULT_SLOW_DAYS);
        check(dp >= 60 && dp <= 80, "hard bond: perfect play needs 60-80 in-game days to max (got " + dp + ")", fails);
        check(dc >= dp && da >= 100, "hard bond: casual play takes clearly longer (daily one call " + dc + ", every other day " + da + ")", fails);
        checks += 2;

        // config defaults
        CallsConfig cfg = new CallsConfig();
        check(cfg.bondHard && java.util.Arrays.equals(cfg.bondDailyCaps, Bond.DEFAULT_DAILY_CAPS) && java.util.Arrays.equals(cfg.bondGainPercent, Bond.DEFAULT_GAIN_PERCENT)
                && cfg.bondSlowDays == Bond.DEFAULT_SLOW_DAYS && cfg.partnerGifts && cfg.giftEveryDays == 5 && cfg.giftMinBond == 25 && cfg.giftMaxCd == 4_000
                && cfg.giftTopMinCd == 20_000 && cfg.giftTopMaxCd == 250_000 && cfg.giftBadgeBond == 85 && !cfg.giftBadgeNeedsWin && cfg.giftChance > 0 && cfg.giftChance <= 1
                && cfg.giftFormerShare < 0.5, "bond / gift config defaults", fails);
        checks++;

        // ---------------------------------------------------------------- partner gifts (pure)
        Map<String, Integer> bond = new HashMap<>(Map.of("iono", 40, "misty", 30, "arven", 10, "ghost", 60));
        java.util.function.Predicate<String> known = id -> !id.equals("ghost");
        check("iono".equals(PartnerGifts.sender("iono", bond, 25, 0.9, 0.25, 0, known)) && "misty".equals(PartnerGifts.sender("iono", bond, 25, 0.1, 0.25, 0, known))
                && PartnerGifts.sender("arven", bond, 25, 0.9, 0.25, 0, known) == null && "iono".equals(PartnerGifts.sender("arven", bond, 25, 0.1, 0.25, 0, known))
                && "iono".equals(PartnerGifts.sender("iono", Map.of("iono", 30), 25, 0.0, 0.25, 0, known))
                && PartnerGifts.sender("", Map.of(), 25, 0.0, 0.25, 0, known) == null,
                "gifts: the active partner at bond 25+, a former one only on the share, unknown ids skipped", fails);
        long[] prices = {500, 3_000, 9_000, 25_000, 0};
        boolean low = true;
        int cheap = 0, dear = 0;
        for (int i = 0; i < 1000; i++) {
            int k = PartnerGifts.pickCard(prices, false, 4_000, 20_000, 250_000, 5, i / 1000.0);
            low &= k == 0 || k == 1;
            if (k == 0) cheap++;
            if (k == 1) dear++;
        }
        check(low && cheap > dear, "gifts: below max bond only cards up to giftMaxCd, cheaper ones likelier (" + cheap + " vs " + dear + ")", fails);
        check(PartnerGifts.pickCard(prices, true, 4_000, 20_000, 250_000, 5, 0.3) == 3
                && PartnerGifts.pickCard(new long[]{500, 3_000, 9_000}, true, 4_000, 20_000, 250_000, 2, 0.0) == 2
                && PartnerGifts.pickCard(new long[]{500, 3_000, 9_000}, true, 4_000, 20_000, 250_000, 2, 0.99) == 1
                && PartnerGifts.pickCard(new long[]{0, 0}, true, 4_000, 20_000, 250_000, 5, 0.5) == -1
                && PartnerGifts.pickCard(new long[0], false, 4_000, 20_000, 250_000, 5, 0.5) == -1
                && PartnerGifts.pickCard(new long[]{9_000}, false, 4_000, 20_000, 250_000, 5, 0.5) == -1,
                "gifts: max bond = a card worth 20,000+, else their most valuable; none = no gift", fails);
        // 2.3.0 (balance): max bond = 20,000..250,000 weighted to the cheaper cards; above the cap only when nothing else exists
        long[] top = {30_000, 10_000_000, 200_000, 1_000, 2_800_000};
        int[] th = new int[top.length];
        for (int i = 0; i < 1000; i++) th[PartnerGifts.pickCard(top, true, 4_000, 20_000, 250_000, 5, i / 1000.0)]++;
        check(th[1] == 0 && th[4] == 0 && th[3] == 0 && th[0] > th[2] && th[2] > 200,
                "gifts: max bond capped at giftTopMaxCd and weighted to the cheaper cards " + java.util.Arrays.toString(th), fails);
        check(PartnerGifts.pickCard(new long[]{900_000, 5_000_000, 3_000}, true, 4_000, 20_000, 250_000, 5, 0.99) == 2
                && PartnerGifts.pickCard(new long[]{900_000, 5_000_000, 400_000}, true, 4_000, 20_000, 250_000, 2, 0.5) == 0,
                "gifts: nothing in 20,000..250,000 = a top card up to the cap, else the cheapest top card", fails);
        Partners.Partner brock = d.find("brock"), iono = d.find("iono");
        Set<String> claimed = new HashSet<>();
        boolean badge = brock != null && iono != null && PartnerGifts.badgeDue(brock, 85, claimed, 85) && !PartnerGifts.badgeDue(brock, 84, claimed, 85)
                && !PartnerGifts.badgeDue(iono, 100, claimed, 85);
        claimed.add(PartnerGifts.badgeKey("brock"));
        badge &= brock != null && !PartnerGifts.badgeDue(brock, 100, claimed, 85) && Bond.unclaimed("brock", 100, claimed).size() == Bond.TIERS.length;
        check(badge, "gifts: the badge once per partner at bond 85+ (its claim key is not a tier key)", fails);
        check(iono != null && PartnerGifts.lineKey(iono, PartnerGifts.GIFT_CARD, k -> true).equals("tcgshop.pline.iono.gift_card.1")
                && PartnerGifts.lineKey(iono, PartnerGifts.GIFT_BADGE, k -> false).equals(PartnerGifts.GENERIC_PREFIX + PartnerGifts.GIFT_BADGE),
                "gifts: own line, else the generic one", fails);
        checks += 7;

        // ---------------------------------------------------------------- data: mons + badges
        Set<String> species = new HashSet<>();
        for (String s : dev.tcgshop.collection.Titles.allSpecies()) species.add(MonProgress.norm(s));
        List<String> bad = new ArrayList<>();
        Map<String, String> badges = new HashMap<>();
        for (Partners.Partner p : d.partners()) {
            if (p.mons().size() < 5 || p.mons().size() > 8) bad.add(p.id() + " has " + p.mons().size() + " mons");
            for (String m : p.mons()) {
                if (!Partners.validSpecies(m)) bad.add(p.id() + " species " + m);
                else if (!species.isEmpty() && !species.contains(MonProgress.norm(m))) bad.add(p.id() + " species " + m + " has no cards");
            }
            if (!p.badge().isEmpty()) {
                badges.put(p.id(), p.badge());
                RctGyms.Leader l = PartnerGifts.leaderOf(p.badge());
                if (l == null) bad.add(p.id() + " badge " + p.badge() + " is no RCT leader's");
            }
        }
        check(bad.isEmpty(), "partners.json mons / badges " + bad, fails);
        check(badges.equals(BADGES), "the 7 partners with a COBBLEVERSE badge (got " + badges + ")", fails);
        RctGyms.Leader morty = PartnerGifts.leaderOf(BADGES.get("morty")), gardenia = PartnerGifts.leaderOf(BADGES.get("gardenia"));
        check(morty != null && morty.trainerId().equals("johto_angelo") && gardenia != null && gardenia.trainerId().equals("sinnoh_gardenia")
                && PartnerGifts.leaderOf("") == null && PartnerGifts.leaderOf("minecraft:stone") == null, "badge -> RCT leader", fails);
        checks += 3;

        // parser
        String pre = "{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",";
        Partners.Partner def = Partners.parse(pre + "\"v1\":true}]}").find("a");
        Partners.Partner ok = Partners.parse(pre + "\"mons\":[\"Ho-Oh\",\"pikachu\",\"pikachu\",\"iron_moth\"],\"badge\":\"cobbleversebadges:kanto_boulder_badge\"}]}").find("a");
        check(def.mons().isEmpty() && def.badge().isEmpty() && ok.mons().equals(List.of("ho-oh", "pikachu", "iron_moth"))
                && ok.badge().equals("cobbleversebadges:kanto_boulder_badge"), "parser: mons / badge (defaults, lower case, no duplicates)", fails);
        check(throwsIae(pre + "\"mons\":[\"ho oh\"]}]}") && throwsIae(pre + "\"mons\":[\"-oh\"]}]}") && throwsIae(pre + "\"badge\":\"boulder\"}]}")
                && throwsIae(pre + "\"mons\":[\"a\",\"b\",\"c\",\"d\",\"e\",\"f\",\"g\",\"h\",\"i\",\"j\",\"k\",\"l\",\"m\"]}]}"),
                "parser: bad species / badge id / too many mons", fails);
        checks += 2;

        // ---------------------------------------------------------------- lang
        JsonObject en = lang("en_us"), es = lang("es_es");
        if (en == null || es == null) {
            check(false, "lang files readable", fails);
            return checks + 1;
        }
        Set<String> ui = Set.of("tcgshop.pgift.card.toast", "tcgshop.pgift.card.big", "tcgshop.pgift.badge.got");
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject l = code.equals("en_us") ? en : es;
            List<String> miss = new ArrayList<>();
            for (Partners.Partner p : d.partners()) {
                for (String t : PartnerGifts.TOPICS) {
                    String k = PartnerLines.key(p.id(), t, 1);
                    boolean wanted = t.equals(PartnerGifts.GIFT_CARD) || !p.badge().isEmpty();
                    if (!wanted) {
                        if (l.has(k)) miss.add("orphan " + k);
                        continue;
                    }
                    if (!l.has(k) || l.get(k).getAsString().isBlank()) { miss.add("missing " + k); continue; }
                    String v = l.get(k).getAsString();
                    if (!CallDialog.fits(v) || PartnerLines.maxArg(v) > PartnerGifts.MAX_ARG.get(t)) miss.add("bad " + k);
                }
            }
            for (String t : PartnerGifts.TOPICS) {
                String k = PartnerGifts.GENERIC_PREFIX + t;
                if (!l.has(k) || l.get(k).getAsString().isBlank() || PartnerLines.maxArg(l.get(k).getAsString()) > 1) miss.add("bad " + k);
            }
            for (String k : ui) if (!l.has(k) || l.get(k).getAsString().isBlank()) miss.add("missing " + k);
            if (l.has("tcgshop.pgift.card.toast") && PartnerLines.maxArg(l.get("tcgshop.pgift.card.toast").getAsString()) > 3) miss.add("bad card.toast args");
            for (String k : new String[]{"tcgshop.bond.cap", "tcgshop.bond.cap.slow", "tcgshop.bond.gift.capped"}) // 2.3.0: + gift.capped
                if (!l.has(k) || PartnerLines.maxArg(l.get(k).getAsString()) != 1) miss.add("bad " + k);
            if (!l.has("tcgshop.bond.progress") || PartnerLines.maxArg(l.get("tcgshop.bond.progress").getAsString()) != 2)
                miss.add("bad tcgshop.bond.progress"); // 2.3.0 (bond): %1$s = partner, %2$s = "+0.25"
            for (String k : l.keySet()) { // orphans: tcgshop.pgift.* is the generic lines and the UI strings above
                if (!k.startsWith("tcgshop.pgift.")) continue;
                LineVariants.Seg seg = LineVariants.genericSeg(k, PartnerGifts.GENERIC_PREFIX); // 2.3.0 (story phase 3): + variants
                boolean known2 = ui.contains(k) || (seg != null && PartnerGifts.TOPICS.contains(seg.topic()));
                if (!known2) miss.add("orphan " + k);
            }
            check(miss.isEmpty(), code + " gift lines " + (miss.size() > 12 ? miss.subList(0, 12) + " (+" + (miss.size() - 12) + ")" : miss), fails);
            checks++;
        }
        List<String> parity = new ArrayList<>();
        for (String k : en.keySet()) if (k.startsWith("tcgshop.pgift.") && !es.has(k)) parity.add("es lacks " + k);
        for (String k : es.keySet()) if (k.startsWith("tcgshop.pgift.") && !en.has(k)) parity.add("en lacks " + k);
        check(parity.isEmpty(), "gift line parity " + parity, fails);
        checks++;

        // ---------------------------------------------------------------- CallState: ledger + badge claim survive a save
        CallState.Entry e = new CallState.Entry();
        e.bond.put("iono", 96);
        Bond.ledgerAdd(e.reactDay, "iono", 30, new Bond.Gain(1, 25, false, true));
        e.reactDay.put(PartnerGifts.TIMER, 28L);
        e.claimed.add(PartnerGifts.badgeKey("brock"));
        CallState.Entry r = CallState.roundTrip(e);
        check(r.bondOf("iono") == 96 && Bond.ledgerGot(r.reactDay, "iono", 30) == 1 && Bond.ledgerFrac(r.reactDay, "iono") == 25
                && Bond.ledgerSlow(r.reactDay, "iono") == 30 && r.reactDay.get(PartnerGifts.TIMER) == 28L && r.claimed.contains("brock:badge"),
                "CallState: bond ledger, gift timer and badge claim round trip", fails);
        checks++;
        return checks;
    }

    private static boolean throwsIae(String json) {
        try {
            Partners.parse(json);
            return false;
        } catch (IllegalArgumentException ex) {
            return true;
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private static JsonObject lang(String code) {
        try (InputStream in = PartnersBondSelfTest.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            return null;
        }
    }
}
