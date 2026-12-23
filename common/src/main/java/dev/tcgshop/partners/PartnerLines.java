package dev.tcgshop.partners;

import dev.tcgshop.calls.CallScripts;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2.3.0 (partners phase 2): each partner's own call lines. Pure (no client classes): the caller passes a "key exists"
 * test (I18n::exists on the client, the lang JSON in the selftest).
 * <p>
 * Keys: {@code tcgshop.pline.<partner>.<topic>.<n>} (n from 1, consecutive). A topic is a call script id (the four
 * {@code region_complete_<region>} scripts share "region_complete") or one of the UI topics greet / bye / ask / pick.
 * When a partner has line 1 of a topic, their consecutive lines REPLACE the generic script lines; otherwise the generic
 * 2.2.0 lines are used, so a partner without lines (or a missing key) never breaks a call. The legacy professors (oak /
 * elm / birch / rowan) keep the 2.2.0 professor lines, which are written in their voice; only their picker line ("pick")
 * is per partner.
 * <p>
 * Arguments: script lines get the call's server args (the same positions as the generic lines: region_complete %1$s =
 * region, hard_gym_beaten %1$s = leader, vevent_announce %1$s = place, %2$s = format); greet and bye get %1$s = player
 * name, %2$s = the partner's name; ask and pick get none. {@link #MAX_ARG} is what the selftest allows per topic.
 * <p>
 * <b>2.3.0 (story phase 3): variants and conditions.</b> Every topic may have more variants than line set 1:
 * {@code tcgshop.pline.<partner>.<topic>~<v>.<n>} (v = 2..56, each a consecutive set .1..N) and conditional ones
 * {@code tcgshop.pline.<partner>.<topic>@<tag>[@<tag>]~<v>.<n>} (tags before the number; v unique in the topic). The server
 * ({@link Dialogue}, rules in {@link LineVariants}) picks one the player has not heard yet, never the same twice in a row,
 * preferring conditional variants whose tags all match the moment, and falls back to untagged ones. The same suffixes
 * work on the generic families ({@code tcgshop.preact.generic.<topic>~2}, {@code tcgshop.hangout.line.<topic>~2},
 * {@code tcgshop.pgift.generic.<topic>~2}) and on the professors' script lines ({@code tcgshop.call.s.<script>~2.<n>}).
 * Context tags ({@link LineVariants#TAGS}):
 * <ul>
 *   <li>day / night (the clock where they stand), rain, thunder; overworld / nether / end / underground (below y 50, no sky);</li>
 *   <li>story_on / story_off; act1..act6 (act1 A Fair Counter, act2 Word of Mouth, act3 Four Regions, act4 The Long Game,
 *       act5 the Title Match is open, act6 the epilogue); champion (won the Title Match); fair_market; lategame;</li>
 *   <li>shop / no_shop (2.6.1: whether the player owns a shop: every line that takes one for granted needs the tag);</li>
 *   <li>bond_low (0-24) / bond_mid (25-64) / bond_high (65-99) / bond_max (100) with that partner;</li>
 *   <li>broke (under 5,000 CD on hand) / rich (5M+) / tycoon (1B+, with rich); hard (Hard Gyms on);</li>
 *   <li>kanto / johto / hoenn / sinnoh: the Cobbleverse region the player is working on;</li>
 *   <li>event tags set by the caller: declined (missed_call after a declined call), first / again (the first time or a
 *       repeat, e.g. react_titlematch_lost, react_shiny).</li>
 * </ul>
 * Optional topics ({@link #OPTIONAL}: the reactions bus and missed calls) fall back to the generic
 * {@code tcgshop.preact.generic.<topic>} lines when a partner has none.
 */
public final class PartnerLines {
    private PartnerLines() {}

    public static final String PREFIX = "tcgshop.pline.";

    /** UI topics (not call scripts). */
    public static final String GREET = "greet", BYE = "bye", ASK = "ask", PICK = "pick";
    /**
     * 2.3.0 (phase 3) bond topics, one line each, no args: daily (a partner-initiated check-in call: replaces the
     * checkin script lines), gift_&lt;reaction&gt; (the gift screen), bond_up (the tier-up phone message). Every v1
     * partner has them, the legacy professor Oak included.
     */
    public static final String DAILY = "daily", BOND_UP = "bond_up";
    /**
     * 2.3.0 (phase 4) hangout / reward topics, one line each (also required of every v1 partner, Oak included): the
     * hangout openers (hangout_&lt;kind&gt;), pack night reactions (pull_&lt;loved|great|ok&gt;, %1$s = the best card's
     * name), practice duel results, the birthday call, the anniversary box, the shop visit (arrive / browse / buy) and the
     * max-bond messages (signed card, weekly pack).
     */
    public static final String BIRTHDAY = "birthday", ANNIVERSARY = "anniversary", SIGNED = "signed", WEEKLY = "weekly";
    public static final List<String> PHASE4_TOPICS = List.of("hangout_pack", "hangout_duel", "hangout_photo", "hangout_shift",
            "pull_loved", "pull_great", "pull_ok", "duel_win", "duel_lose", BIRTHDAY, ANNIVERSARY, "visit_arrive", "visit_browse", "visit_buy",
            SIGNED, WEEKLY);
    /**
     * 2.3.0 (phase 5) partner texts (phone messages, one line each, required of every partner): the ROADMAP section 4
     * reactions (react_sale %1$s = the sale's amount, react_god %1$s = the card's name, react_don, react_back) and the
     * message a former partner sends now and then ("former"). Generic fallbacks: {@code tcgshop.preact.generic.<topic>}.
     */
    public static final String REACT_SALE = "react_sale", REACT_GOD = "react_god", REACT_DON = "react_don", REACT_BACK = "react_back",
            FORMER = "former";
    public static final List<String> PHASE5_TOPICS = List.of(REACT_SALE, REACT_GOD, REACT_DON, REACT_BACK, FORMER);
    public static final String REACT_GENERIC_PREFIX = "tcgshop.preact.generic.";
    public static final List<String> BOND_TOPICS;

    static {
        List<String> b = new ArrayList<>(List.of(DAILY, "gift_loved", "gift_liked", "gift_neutral", "gift_disliked", BOND_UP));
        b.addAll(PHASE4_TOPICS); // 2.3.0 (phase 4)
        b.addAll(PHASE5_TOPICS); // 2.3.0 (phase 5)
        BOND_TOPICS = List.copyOf(b);
    }
    /** Topics that are not call scripts (2.3.0 phase 3: public for the selftest). */
    public static final List<String> UI_TOPICS;

    /** Every topic and how many lines a fully voiced partner has for it (file order = writing order). */
    public static final Map<String, Integer> TOPICS;
    /** Highest %n$s a topic's lines may use. */
    public static final Map<String, Integer> MAX_ARG;

    static {
        Map<String, Integer> t = new LinkedHashMap<>();
        t.put(GREET, 2);
        t.put(BYE, 2);
        t.put(ASK, 1);
        t.put(PICK, 1);
        t.put("intro", 3);
        t.put("checkin", 1);
        for (int i = 1; i <= 6; i++) t.put("chapter_" + i + "_done", 2);
        t.put("end_goal", 2);
        for (String s : CallScripts.STUCK) t.put(s, 2);
        t.put("first_shop", 2);
        t.put("first_rct_badge", 2);
        t.put("region_complete", 2);
        t.put("netherite_shop", 2);
        t.put("hard_gym_beaten", 2);
        t.put("vevent_announce", 2);
        t.put("vevent_won", 2);
        t.put("catch_card_first", 2);
        for (String b : BOND_TOPICS) t.put(b, 1); // 2.3.0 (phase 3)
        TOPICS = Collections.unmodifiableMap(t);
        List<String> ui = new ArrayList<>(List.of(GREET, BYE, ASK, PICK));
        ui.addAll(BOND_TOPICS);
        UI_TOPICS = List.copyOf(ui);
        Map<String, Integer> a = new LinkedHashMap<>();
        for (String k : t.keySet()) a.put(k, 0);
        a.put(GREET, 2);
        a.put(BYE, 2);
        a.put("region_complete", 1);
        a.put("hard_gym_beaten", 1);
        a.put("vevent_announce", 2);
        for (String pull : new String[]{"pull_loved", "pull_great", "pull_ok"}) a.put(pull, 1); // 2.3.0 (phase 4): the card's name
        a.put(REACT_SALE, 1); // 2.3.0 (phase 5): the sale's amount
        a.put(REACT_GOD, 1); // 2.3.0 (phase 5): the card's name
        MAX_ARG = Collections.unmodifiableMap(a);
    }

    /** 2.3.0 (story phase 3): the reactions bus's call script (args: topic, extra tags, line args). */
    public static final String REACT_SCRIPT = "react";
    /** 2.3.0 (story phase 3): a partner (or Prof. Oak) texts this when their call was missed or declined (tag "declined"). */
    public static final String MISSED_CALL = "missed_call";
    /**
     * 2.3.0 (story phase 3): optional topics -> highest %n$s. A partner without one uses the generic
     * {@code tcgshop.preact.generic.<topic>} lines (every topic here except react_badge_&lt;leader&gt; and
     * react_region_&lt;region&gt;, whose fallbacks are react_badge and the region_complete call lines). Arguments:
     * react_badge(_&lt;leader&gt;) %1$s = the gym leader; react_e4 %1$s = the Elite Four member, %2$s = the region;
     * react_champion_&lt;region&gt; %1$s = the Champion; react_tcgbadge %1$s = the TCG gym's type, %2$s = TCG badges now;
     * react_shiny %1$s = the species; react_shiny_card %1$s = the species, %2$s = the card; react_grade10 %1$s = the card;
     * react_vevent %1$s = the format; react_buyout_&lt;n&gt; %1$s = the piece; react_rivalry %1$s = what Don did.
     */
    public static final Map<String, Integer> OPTIONAL;

    static {
        Map<String, Integer> o = new LinkedHashMap<>();
        o.put("react_badge", 1);
        for (dev.tcgshop.compat.rct.RctGyms.Leader l : dev.tcgshop.compat.rct.RctGyms.leaders()) o.put("react_badge_" + l.trainerId(), 1);
        for (String r : CallScripts.REGIONS) o.put("react_region_" + r, 1);
        o.put("react_e4", 2);
        for (String r : CallScripts.REGIONS) o.put("react_champion_" + r, 1);
        o.put("react_tcgbadge", 2);
        for (int i = 1; i <= 4; i++) o.put("react_act_" + i, 0);
        o.put("react_shiny", 1);
        o.put("react_shiny_card", 2);
        o.put("react_grade10", 1);
        o.put("react_vevent", 1);
        o.put("react_lategame", 0);
        for (int i = 1; i <= 6; i++) o.put("react_buyout_" + i, 1);
        o.put("react_rivalry", 1);
        o.put("react_nether", 0);
        o.put("react_end", 0);
        o.put("react_dragon", 0);
        o.put("react_wither", 0);
        o.put("react_champion_tcg", 0);
        o.put("react_titlematch_lost", 0);
        o.put("react_fairmarket", 0);
        o.put(MISSED_CALL, 0);
        o.putAll(dev.tcgshop.story.StoryEcho.TOPICS); // 2.6.0
        OPTIONAL = java.util.Collections.unmodifiableMap(o);
    }

    /** 2.3.0 (story phase 3): optional topics without a generic family of their own (their fallback is another topic). */
    public static boolean noGeneric(String topic) {
        return topic.startsWith("react_badge_") || topic.startsWith("react_region_");
    }

    /** 2.3.0 (story phase 3): any topic a partner line may use (required, optional, gift). */
    public static boolean knownTopic(String topic) {
        return TOPICS.containsKey(topic) || OPTIONAL.containsKey(topic) || PartnerGifts.TOPICS.contains(topic);
    }

    /**
     * 2.3.0 (story phase 3): the reaction topics that may be played as a short call (PartnerReactions): their line 1 must
     * also work alone as a text (the bus falls back to a text when no call is possible).
     */
    public static boolean callable(String topic) {
        return topic.startsWith("react_badge_") || topic.startsWith("react_region_") || topic.startsWith("react_champion_")
                || topic.equals("react_lategame") || topic.equals("react_buyout_4") || topic.equals("react_buyout_6")
                || topic.equals("react_sanctuary") || topic.equals("react_giovanni"); // 2.6.0
    }

    /**
     * 2.3.0 (story phase 3): most lines one variant of a topic may have. Call scripts: MAX_LINES (4 recommended); the daily
     * check-in and the birthday call: 3; callable reactions: 3 (line 1 must stand alone); everything shown as one text,
     * toast or speech bubble (greet, bye, ask, pick, texts, gift / hangout / visit lines, missed_call): 1.
     */
    public static int maxLines(String topic) {
        if (topic == null) return 0;
        if (topic.equals(DAILY) || topic.equals(BIRTHDAY) || callable(topic)) return 3;
        if (TOPICS.containsKey(topic) && !UI_TOPICS.contains(topic)) return MAX_LINES;
        return 1;
    }

    /** 2.3.0 (story phase 3): highest %n$s of any known topic (-1 = unknown). */
    public static int maxArgOf(String topic) {
        Integer a = MAX_ARG.get(topic);
        if (a == null) a = OPTIONAL.get(topic);
        if (a == null) a = PartnerGifts.MAX_ARG.get(topic);
        return a == null ? -1 : a;
    }

    /** Upper bound of lines read per topic (a resource pack may add a few). */
    public static final int MAX_LINES = 6;

    /** The topic of a call script id ("region_complete_kanto" -> "region_complete"). */
    public static String topic(String script) {
        if (script == null) return "";
        return script.startsWith("region_complete_") ? "region_complete" : script;
    }

    public static String key(String partner, String topic, int n) {
        return PREFIX + partner + "." + topic + "." + n;
    }

    /**
     * 2.3.0 (phase 5): legacy professors that have their own full line set (written for the roster expansion); only Oak
     * (and Birch, who is not a partner) keep the 2.2.0 professor lines.
     */
    public static final List<String> VOICED_PROFS = List.of("elm", "rowan");

    /** A partner that speaks with their own lines: chosen, known, and not a legacy professor (2.3.0 phase 5: or Elm / Rowan). */
    public static boolean voiced(String partner) {
        return partner != null && !partner.isEmpty() && (!CallScripts.PROFS.contains(partner) || VOICED_PROFS.contains(partner))
                && Partners.find(partner) != null;
    }

    /** The partner's consecutive lines of a topic (1..MAX_LINES while they exist); empty = none. */
    public static List<String> own(String partner, String topic, Predicate<String> exists) {
        List<String> out = new ArrayList<>();
        if (partner == null || partner.isEmpty()) return out;
        for (int n = 1; n <= MAX_LINES; n++) {
            String k = key(partner, topic, n);
            if (!exists.test(k)) break;
            out.add(k);
        }
        return out;
    }

    /** The line keys a call script shows: the partner's own lines when voiced and present, else the generic ones. */
    public static List<String> scriptLines(String partner, String script, List<String> generic, Predicate<String> exists) {
        if (!voiced(partner)) return generic;
        List<String> own = own(partner, topic(script), exists);
        return own.isEmpty() ? generic : own;
    }

    /** Whether {@link #scriptLines} would use the partner's own lines. */
    public static boolean ownScript(String partner, String script, Predicate<String> exists) {
        return voiced(partner) && exists.test(key(partner, topic(script), 1));
    }

    /** One line of a UI topic (greet / bye: variant 1..2, ask: 1), or null when the partner has none (use the generic). */
    public static String ui(String partner, String topic, int variant, Predicate<String> exists) {
        if (!voiced(partner)) return null;
        String k = key(partner, topic, Math.max(1, variant));
        if (exists.test(k)) return k;
        String first = key(partner, topic, 1);
        return exists.test(first) ? first : null;
    }

    /** The picker / app line of any partner (legacy professors included), or null. */
    public static String pick(String partner, Predicate<String> exists) {
        if (partner == null || partner.isEmpty()) return null;
        String k = key(partner, PICK, 1);
        return exists.test(k) ? k : null;
    }

    /** The portrait mood for a script when the partner speaks their own lines (voice.moods), else the script's mood. */
    public static String mood(String partner, String script, String scriptMood, boolean own) {
        Partners.Partner p = own ? Partners.find(partner) : null;
        return p == null ? scriptMood : p.voice().mood(topic(script), scriptMood);
    }

    /** Text speed multiplier of a partner (1 for none / legacy look). */
    public static float speed(String partner) {
        Partners.Partner p = Partners.find(partner);
        return p == null ? 1f : p.voice().speed();
    }

    private static final Pattern ARG = Pattern.compile("%(?:(\\d+)\\$)?s");

    /** Highest argument a text uses (%s counts positionally; 0 = none). */
    public static int maxArg(String text) {
        Matcher m = ARG.matcher(text);
        int max = 0, seq = 0;
        while (m.find()) {
            int n = m.group(1) != null ? Integer.parseInt(m.group(1)) : ++seq;
            max = Math.max(max, n);
        }
        return max;
    }

    /** 2.3.0 (phase 3): a bond topic line of any partner with lines (the legacy Oak too), or null (use the generic). */
    public static String bond(String partner, String topic, Predicate<String> exists) {
        if (partner == null || partner.isEmpty() || Partners.find(partner) == null) return null;
        String k = key(partner, topic, 1);
        return exists.test(k) ? k : null;
    }

    /** 2.3.0 (phase 4): the partner's own line of a topic, else the generic {@code tcgshop.hangout.line.<topic>} key. */
    public static String bondOrGeneric(String partner, String topic, Predicate<String> exists) {
        String own = bond(partner, topic, exists);
        return own != null ? own : GENERIC_PREFIX + topic;
    }

    /** 2.3.0 (phase 4): generic lines of the phase 4 topics for partners without their own (same args). */
    public static final String GENERIC_PREFIX = "tcgshop.hangout.line.";

    /** Total lines of a fully voiced partner. */
    public static int perPartner() {
        int n = 0;
        for (int c : TOPICS.values()) n += c;
        return n;
    }
}
