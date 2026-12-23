package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.masterball.api.card.CardCatalog;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.calls.CallState;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0 selftest "partners": partners.json parses (32 partners, the 12 of v1 flagged), groups / moods / birthdays valid,
 * every card key exists in the masterball-api catalog, every crop inside the card image, the selectable rule (v1 only
 * unless allPartners), the parser rejects broken data, the lang keys (names, groups, regions, months, picker and settings
 * strings) in en_us and es_es, the CallState partner NBT round trip and the migration of older saves (no partner). No
 * card approved yet is fine (reported, not a failure).
 * <p>
 * 2.3.0 phase 2: the per-partner lines (PartnerLines): topics cover every call script, every voiced v1 partner has every
 * topic line in en_us and es_es (non-blank, fits the call box, only the allowed %n$s args, short picker line), no
 * orphan tcgshop.pline.* keys, en/es key parity, the fallback rules (legacy professors, unknown partner, missing topic,
 * consecutive lines, greet/bye variants) and the voice block (speed, ringtone, topic moods) incl. parser errors.
 * <p>
 * 2.3.0 phase 3: bond math (tiers, crossing, idempotent claims, hearts, gift points, call cap, periodic perks, ringtone
 * gate, reply order), gift tags and reactions, partners.json bond data (reward card in the catalog, crop quality, gift
 * tags, chat scores), the parser's new errors, the chat / bond lines in en_us + es_es (fit, reply length, no args, no
 * orphans, parity), the bond UI strings, partner sleeves + titles, and the CallState bond NBT round trip + migration.
 * <p>
 * 2.3.0 phase 4: see {@link PartnersPhase4SelfTest} (calendar, hangouts, expression rotation, fan art, signed cards, cafe
 * and generic lines, species tags, CallState phase 4 NBT).
 * <p>
 * 2.3.0 phase 5: every partner is flagged v1 (selectable, fully voiced but Oak, so the line / bond / cafe checks above now
 * cover all 32, the reaction and former partner topics included); see {@link PartnersPhase5SelfTest} (roster, picker
 * layout at GUI scales 1-4, reaction rules, generic reaction lines, CallState phase 5 NBT).
 * <p>
 * 2.3.0 (bond): see {@link PartnersBondSelfTest} (hard bond math and balance, partner gifts, mons / badges data, gift
 * lines); the per-partner gift_card / gift_badge lines are allowed tcgshop.pline.* keys here.
 */
public final class PartnersSelfTest {
    private PartnersSelfTest() {}

    private static final String[] UI_KEYS = {"birthday", "chosen", "greet.1", "greet.2", "bye", "picker.title", "picker.sub",
            "picker.confirm", "picker.later", "picker.cancel", "picker.hint", "picker.download", "settings.tab", "settings.title",
            "settings.none", "settings.change", "settings.choose", "settings.hint", "picker.change_later"};

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        int checks = 0, cards = 0, approved = 0;

        // ---------------------------------------------------------------- data
        Partners.Data d = Partners.get();
        check(d.partners().size() >= 32, "at least 32 partners (got " + d.partners().size() + ")", fails);
        checks++;
        Set<String> v1 = new HashSet<>();
        for (Partners.Partner p : d.partners()) if (p.v1()) v1.add(p.id());
        // 2.3.0 (phase 5): the whole roster is flagged v1 (the original 12 included)
        check(v1.size() == Partners.ROSTER && v1.containsAll(Partners.V1), "v1 flags on all " + Partners.ROSTER + " (got " + v1.size() + ")", fails);
        checks++;
        for (String g : Partners.GROUPS) {
            boolean any = false;
            for (Partners.Partner p : Partners.selectableList(false)) any |= p.group().equals(g);
            check(any, "v1 has a " + g, fails);
            checks++;
        }
        for (Partners.Partner p : d.partners()) {
            check(!p.cards().isEmpty(), p.id() + ": no cards", fails);
            check((p.accent() >>> 24) == 0xFF, p.id() + ": accent not opaque", fails);
            check(!p.region().isEmpty(), p.id() + ": no region", fails);
            checks += 3;
            Set<String> keys = new HashSet<>();
            for (Partners.Card c : p.cards()) {
                cards++;
                if (c.approved()) approved++;
                check(keys.add(c.key()), p.id() + ": duplicate card " + c.key(), fails);
                check(CardCatalog.card(c.set(), c.leaf()) != null, p.id() + ": card " + c.key() + " not in the catalog", fails);
                check(Partners.cropInside(c), p.id() + ": crop of " + c.key() + " outside the card", fails);
                check(Partners.MOODS.contains(c.mood()), p.id() + ": mood " + c.mood(), fails);
                checks += 4;
            }
        }
        // the 4 legacy professors keep their sprites (oak is a partner, elm / rowan too; birch is only a fallback)
        check(CallScripts.profFor("kanto").equals("oak") && CallScripts.profFor("paldea").equals("oak"), "legacy fallback professor", fails);
        checks++;
        for (String prof : CallScripts.PROFS) {
            Partners.Partner lp = Partners.find(prof);
            if (lp != null) check(lp.legacy(), prof + " legacy flag", fails);
        }
        check(!Partners.find("iono").legacy(), "iono is not legacy", fails);
        checks++;

        // ---------------------------------------------------------------- selectable rule
        // 2.3.0 (phase 5): the rule on a parsed roster (a partner without the v1 flag needs allPartners); the bundled one is all v1
        Partners.Data rule = Partners.parse("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"v1\":true},{\"id\":\"b\",\"group\":\"friend\"}]}");
        check(Partners.selectableRule(rule.find("a"), false) && !Partners.selectableRule(rule.find("b"), false) && Partners.selectableRule(rule.find("b"), true)
                && Partners.selectable("iono", false) && Partners.selectable("giovanni", false), "selectable: v1 only unless allPartners", fails);
        check(!Partners.selectable("nobody", true) && !Partners.selectable("", true) && !Partners.selectable((String) null, true)
                && !Partners.selectableRule(null, true), "unknown id refused", fails);
        check(Partners.selectableList(false).size() == Partners.ROSTER && Partners.selectableList(true).size() == d.partners().size(), "selectable lists", fails);
        checks += 3;

        // ---------------------------------------------------------------- parser
        check(throwsIae("{\"partners\":[{\"id\":\"a\",\"group\":\"villain\"}]}"), "parser: unknown group", fails);
        check(throwsIae("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\"},{\"id\":\"a\",\"group\":\"friend\"}]}"), "parser: duplicate id", fails);
        check(throwsIae("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"cards\":[{\"key\":\"nokey\"}]}]}"), "parser: bad card key", fails);
        check(throwsIae("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"cards\":[{\"key\":\"s/l\",\"video\":[0,0,1]}]}]}"), "parser: short crop", fails);
        check(throwsIae("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"birthday\":{\"month\":13,\"day\":1}}]}"), "parser: bad birthday", fails);
        Partners.Data mini = Partners.parse("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"accent\":\"#112233\",\"cards\":[{\"key\":\"s/l\"}]}]}");
        Partners.Card mc = mini.find("a").cards().get(0);
        check(mini.find("a").accent() == 0xFF112233 && !mc.approved() && mc.mood().equals("neutral") && Partners.cropInside(mc),
                "parser: defaults (unapproved, neutral, default crop inside)", fails);
        checks += 6;

        // ---------------------------------------------------------------- lang
        for (String lang : new String[]{"en_us", "es_es"}) {
            JsonObject l = lang(lang);
            if (l == null) {
                fails.add(lang + ".json missing");
                continue;
            }
            List<String> missing = new ArrayList<>();
            for (Partners.Partner p : d.partners()) {
                need(l, p.nameKey(), missing);
                need(l, "tcgshop.partner.region." + p.region(), missing);
            }
            for (String g : Partners.GROUPS) {
                need(l, Partners.groupKey(g), missing);
                need(l, "tcgshop.partner.groups." + g, missing);
            }
            for (int m = 1; m <= 12; m++) need(l, "tcgshop.partner.month." + m, missing);
            for (String k : UI_KEYS) need(l, "tcgshop.partner." + k, missing);
            check(missing.isEmpty(), lang + " missing " + missing, fails);
            checks++;
        }

        // ---------------------------------------------------------------- 2.3.0 phase 2: partner lines + voice
        checks += lines(d, fails);

        // ---------------------------------------------------------------- 2.3.0 phase 3: bond
        checks += bond(d, fails);

        // ---------------------------------------------------------------- 2.3.0 phase 4: hangouts, rewards, birthdays, fan art
        checks += PartnersPhase4SelfTest.run(d, fails);

        // ---------------------------------------------------------------- 2.3.0 phase 5: roster, picker, reactions
        checks += PartnersPhase5SelfTest.run(d, fails);

        // ---------------------------------------------------------------- 2.3.0 (bond): hard bond, partner gifts
        checks += PartnersBondSelfTest.run(d, fails);

        // ---------------------------------------------------------------- CallState partner NBT
        CallState.Entry e = new CallState.Entry();
        e.partner = "iono";
        check("iono".equals(CallState.roundTrip(e).partner), "CallState partner round trip", fails);
        CompoundTag old = new CallState.Entry().write();
        old.remove("pt"); // a 2.2.x save
        check("".equals(CallState.Entry.read(old).partner), "migration: older save = no partner", fails);
        check("".equals(CallState.roundTrip(new CallState.Entry()).partner), "new entry = no partner", fails);
        checks += 3;

        String summary = d.partners().size() + " partners, " + cards + " cards, " + approved + " approved, " + lineCount + " partner lines";
        return fails.isEmpty() ? "OK (" + checks + " checks; " + summary + ")" : "FAIL (" + fails.size() + "/" + checks + "): " + String.join("; ", fails);
    }

    /** 2.3.0 phase 2: per-partner lines and voices; returns the number of checks. */
    private static int lines(Partners.Data d, List<String> fails) {
        int checks = 0;
        // topics <-> call scripts
        for (String id : CallScripts.IDS) {
            // 2.3.0 (story phase 3): Oak's story calls and the reaction call have no partner topic of their own
            if (dev.tcgshop.story.StoryLogic.storyScript(id) || PartnerLines.REACT_SCRIPT.equals(id)
                    || dev.tcgshop.scene.SceneRunner.SCRIPT.equals(id)) continue; // 2.4.0: conversations bring their own lines
            check(PartnerLines.TOPICS.containsKey(PartnerLines.topic(id)), "script " + id + " has no partner topic", fails);
            checks++;
        }
        Set<String> scriptTopics = new HashSet<>();
        for (String id : CallScripts.IDS) scriptTopics.add(PartnerLines.topic(id));
        for (String t : PartnerLines.TOPICS.keySet()) {
            boolean ui = PartnerLines.UI_TOPICS.contains(t); // 2.3.0 phase 3: + the bond topics
            check(ui || scriptTopics.contains(t), "topic " + t + " is not a call script", fails);
            check(PartnerLines.MAX_ARG.containsKey(t), "topic " + t + " has no arg limit", fails);
            checks += 2;
        }
        check(PartnerLines.topic("region_complete_kanto").equals("region_complete") && PartnerLines.topic("intro").equals("intro"), "topic mapping", fails);
        check(PartnerLines.maxArg("a %1$s b %2$s") == 2 && PartnerLines.maxArg("%s and %s") == 2 && PartnerLines.maxArg("none") == 0, "maxArg", fails);
        checks += 2;

        // lang: every voiced v1 partner has every line; the legacy ones have their picker line
        int voiced = 0, total = 0;
        for (String lang : new String[]{"en_us", "es_es"}) {
            JsonObject l = lang(lang);
            if (l == null) continue; // reported above
            List<String> bad = new ArrayList<>();
            for (Partners.Partner p : d.partners()) {
                if (!p.v1()) continue;
                boolean full = PartnerLines.voiced(p.id());
                if (full && lang.equals("en_us")) voiced++;
                for (String t : PartnerLines.TOPICS.keySet()) {
                    // the legacy Oak: his picker line and (2.3.0 phase 3) the bond topics
                    if (!full && !t.equals(PartnerLines.PICK) && !PartnerLines.BOND_TOPICS.contains(t)) continue;
                    // 2.3.0 (story phase 3): required = line 1 of variant 1; more lines / variants are optional
                    String k = PartnerLines.key(p.id(), t, 1);
                    total++;
                    if (!l.has(k) || l.get(k).getAsString().isBlank()) bad.add("missing " + k);
                }
            }
            // 2.3.0 (story phase 3): every tcgshop.pline.<partner>.<topic>[@tag..][~v].<n>: a known partner, topic and tags,
            // n within the topic's line limit and consecutive, the variant number unique in the topic, fit and args
            Map<String, String> vOwner = new java.util.HashMap<>();
            for (String k : l.keySet()) {
                if (!k.startsWith(PartnerLines.PREFIX)) continue;
                String rest = k.substring(PartnerLines.PREFIX.length());
                int dot = rest.indexOf('.'), last = rest.lastIndexOf('.');
                if (dot <= 0 || last <= dot) { bad.add("orphan " + k); continue; }
                String partner = rest.substring(0, dot), nStr = rest.substring(last + 1);
                LineVariants.Seg seg = LineVariants.parse(rest.substring(dot + 1, last));
                if (Partners.find(partner) == null || seg == null || !PartnerLines.knownTopic(seg.topic()) || !nStr.matches("[1-9]")) {
                    bad.add("orphan " + k);
                    continue;
                }
                if (!LineVariants.TAGS.containsAll(seg.tags())) bad.add("unknown tag in " + k);
                int n = Integer.parseInt(nStr);
                String base = PartnerLines.PREFIX + partner + "." + seg.topic(), suf = LineVariants.suffix(seg.tags(), seg.v());
                if (n > PartnerLines.maxLines(seg.topic())) bad.add("too many lines " + k);
                if (n > 1 && !l.has(base + suf + "." + (n - 1))) bad.add("line gap before " + k);
                String prev = vOwner.putIfAbsent(base + "~" + seg.v(), suf);
                if (prev != null && !prev.equals(suf)) bad.add("variant number used twice " + k);
                String v = l.get(k).getAsString();
                if (v.isBlank()) bad.add("blank " + k);
                if (!CallDialog.fits(v)) bad.add("too long " + k);
                if (PartnerLines.maxArg(v) > PartnerLines.maxArgOf(seg.topic())) bad.add("bad arg in " + k);
                if (seg.topic().equals(PartnerLines.PICK) && v.length() > PICK_MAX) bad.add("picker line > " + PICK_MAX + " " + k);
            }
            check(bad.isEmpty(), lang + " partner lines: " + (bad.size() > 12 ? bad.subList(0, 12) + " (+" + (bad.size() - 12) + ")" : bad), fails);
            checks++;
        }
        JsonObject en = lang("en_us"), es = lang("es_es");
        if (en != null && es != null) {
            List<String> parity = new ArrayList<>();
            for (String k : en.keySet()) if (k.startsWith(PartnerLines.PREFIX) && !es.has(k)) parity.add("es lacks " + k);
            for (String k : es.keySet()) if (k.startsWith(PartnerLines.PREFIX) && !en.has(k)) parity.add("en lacks " + k);
            check(parity.isEmpty(), "partner line parity " + parity, fails);
            checks++;
        }
        // 2.3.0 (phase 5): all 32 are v1; Oak keeps the professor lines (Elm and Rowan have their own now)
        check(voiced == Partners.ROSTER - 1, (Partners.ROSTER - 1) + " voiced partners (oak keeps the professor lines; got " + voiced + ")", fails);
        checks++;

        // fallback rules (a fake key set: iono has region_complete 1+2 and greet 1, a gap at intro 3)
        Set<String> keys = new HashSet<>(List.of(PartnerLines.key("iono", "region_complete", 1), PartnerLines.key("iono", "region_complete", 2),
                PartnerLines.key("iono", "greet", 1), PartnerLines.key("iono", "intro", 1), PartnerLines.key("iono", "intro", 2),
                PartnerLines.key("iono", "intro", 4), PartnerLines.key("oak", "intro", 1), PartnerLines.key("oak", "pick", 1)));
        java.util.function.Predicate<String> has = keys::contains;
        List<String> generic = List.of("g.1", "g.2", "g.3");
        check(PartnerLines.scriptLines("iono", "region_complete_hoenn", generic, has).equals(
                List.of(PartnerLines.key("iono", "region_complete", 1), PartnerLines.key("iono", "region_complete", 2))), "own lines replace the generic", fails);
        check(PartnerLines.scriptLines("iono", "intro", generic, has).size() == 2, "own lines stop at a gap", fails);
        check(PartnerLines.scriptLines("iono", "first_shop", generic, has) == generic, "missing topic -> generic", fails);
        check(PartnerLines.scriptLines("oak", "intro", generic, has) == generic, "legacy professor keeps the generic lines", fails);
        check(PartnerLines.scriptLines("", "intro", generic, has) == generic && PartnerLines.scriptLines("nobody", "intro", generic, has) == generic
                && PartnerLines.scriptLines(null, "intro", generic, has) == generic, "no / unknown partner -> generic", fails);
        check(PartnerLines.ownScript("iono", "region_complete_kanto", has) && !PartnerLines.ownScript("iono", "first_shop", has)
                && !PartnerLines.ownScript("oak", "intro", has), "ownScript", fails);
        check(PartnerLines.key("iono", "greet", 1).equals(PartnerLines.ui("iono", PartnerLines.GREET, 2, has)), "greet variant 2 missing -> 1", fails);
        check(PartnerLines.ui("iono", PartnerLines.BYE, 1, has) == null && PartnerLines.ui("oak", PartnerLines.GREET, 1, has) == null,
                "no own bye / legacy greet -> generic", fails);
        check(PartnerLines.pick("oak", has) != null && PartnerLines.pick("iono", has) == null && PartnerLines.pick("", has) == null, "picker line", fails);
        checks += 9;

        // voice data
        for (Partners.Partner p : d.partners()) {
            Partners.Voice v = p.voice();
            check(v.speed() >= 0.5f && v.speed() <= 2f, p.id() + ": voice speed", fails);
            checks++;
            if (p.v1() && (!p.legacy() || PartnerLines.voiced(p.id()))) { // 2.3.0 (phase 5): + Elm / Rowan
                check(v.ring() != null && v.ring().length == Partners.RING_NOTES, p.id() + ": no ringtone", fails);
                checks++;
            }
        }
        Partners.Partner misty = Partners.find("misty");
        check(misty != null && "flustered".equals(PartnerLines.mood("misty", "stuck_money", "thinking", true))
                && "thinking".equals(PartnerLines.mood("misty", "stuck_money", "thinking", false))
                && "smile".equals(PartnerLines.mood("misty", "first_shop", "smile", true)), "voice moods (own lines only)", fails);
        check(PartnerLines.speed("nobody") == 1f && PartnerLines.speed("") == 1f, "default speed", fails);
        checks += 2;

        // voice parser
        String base = "{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",\"voice\":";
        Partners.Data ok = Partners.parse(base + "{\"speed\":1.2,\"ring\":[0,2,4,5,7,24],\"moods\":{\"intro\":\"happy\"}}}]}");
        Partners.Voice ov = ok.find("a").voice();
        check(ov.speed() == 1.2f && ov.ring()[5] == 24 && ov.mood("intro", "x").equals("happy") && ov.mood("checkin", "x").equals("x"), "parser: voice", fails);
        check(Partners.parse("{\"partners\":[{\"id\":\"a\",\"group\":\"friend\"}]}").find("a").voice() == Partners.Voice.DEFAULT, "parser: default voice", fails);
        check(throwsIae(base + "{\"speed\":3}}]}"), "parser: voice speed", fails);
        check(throwsIae(base + "{\"ring\":[1,2,3]}}]}"), "parser: short ringtone", fails);
        check(throwsIae(base + "{\"ring\":[0,0,0,0,0,25]}}]}"), "parser: ringtone note range", fails);
        check(throwsIae(base + "{\"moods\":{\"intro\":\"angry\"}}}]}"), "parser: voice mood", fails);
        check(throwsIae(base + "{\"moods\":{\"nap\":\"happy\"}}}]}"), "parser: voice mood topic", fails);
        checks += 7;
        PartnersSelfTest.lineCount = total;
        return checks;
    }

    /** 2.3.0 phase 3: longest bond chat reply label (one row of the call's reply list at GUI scale 4). */
    static final int REPLY_MAX = 38;
    private static int chatLines;

    /** 2.3.0 phase 3: bond math, gift tags, bond data and lines; returns the number of checks. */
    private static int bond(Partners.Data d, List<String> fails) {
        int checks = 0;
        // math
        check(Bond.add(95, 10) == 100 && Bond.add(3, -10) == 0 && Bond.add(40, 5) == 45, "bond add clamps 0..100", fails);
        check(Bond.tier(0) == 0 && Bond.tier(9) == 0 && Bond.tier(10) == 10 && Bond.tier(44) == 25 && Bond.tier(45) == 45 && Bond.tier(100) == 100,
                "bond tiers", fails);
        check(Bond.next(0) == 10 && Bond.next(25) == 45 && Bond.next(99) == 100 && Bond.next(100) == -1, "next tier", fails);
        check(Bond.crossed(5, 30).equals(List.of(10, 25)) && Bond.crossed(30, 20).isEmpty() && Bond.crossed(10, 10).isEmpty()
                && Bond.crossed(0, 100).size() == Bond.TIERS.length, "tiers crossed", fails);
        Set<String> claimed = new HashSet<>(Set.of(Bond.claimKey("iono", 10)));
        check(Bond.unclaimed("iono", 30, claimed).equals(List.of(25)) && Bond.unclaimed("iono", 5, claimed).isEmpty()
                && Bond.unclaimed("misty", 30, claimed).equals(List.of(10, 25)), "reward claims are idempotent per partner", fails);
        claimed.add(Bond.claimKey("iono", 25));
        check(Bond.unclaimed("iono", 30, claimed).isEmpty() && Bond.unclaimed("iono", 50, claimed).equals(List.of(45)), "claimed tier never pays twice", fails);
        check(Bond.halfHearts(0) == 0 && Bond.halfHearts(9) == 0 && Bond.halfHearts(10) == 1 && Bond.halfHearts(20) == 2
                && Bond.halfHearts(100) == 10 && Bond.halfHearts(250) == 10, "hearts", fails);
        check(Bond.giftPoints(GiftTags.LOVED) == 5 && Bond.giftPoints(GiftTags.LIKED) == 3 && Bond.giftPoints(GiftTags.NEUTRAL) == 1
                && Bond.giftPoints(GiftTags.DISLIKED) == 0 && Bond.giftPoints(null) == 0, "gift points", fails);
        check(Bond.callBondLeft(4, 3, 5) && Bond.callBondLeft(5, 2, 5) && !Bond.callBondLeft(5, Bond.CALLS_PER_DAY, 5), "daily call bond cap", fails);
        check(Bond.due(-1, 0, 3) && !Bond.due(10, 12, 3) && Bond.due(10, 13, 3) && Bond.due(10, 11, 0), "periodic perks", fails);
        check(!Bond.ringtone(0) && !Bond.ringtone(9) && Bond.ringtone(10) && Bond.ringtone(100), "ringtone gated at bond 10", fails);
        checks += 11;

        // gift tags
        GiftTags.Facts cake = new GiftTags.Facts("minecraft:cake", true, false, false, false, false, false, null);
        GiftTags.Facts poppy = new GiftTags.Facts("minecraft:poppy", false, false, false, false, true, false, null);
        GiftTags.Facts slab = new GiftTags.Facts("masterball:base/cards/bs001", false, true, true, false, false, false, "eevee");
        GiftTags.Facts pack = new GiftTags.Facts("masterball:base/sealed_x", false, false, false, true, false, false, null);
        GiftTags.Facts flesh = new GiftTags.Facts("minecraft:rotten_flesh", true, false, false, false, false, false, null);
        GiftTags.Facts ball = new GiftTags.Facts("cobblemon:poke_ball", false, false, false, false, false, false, null);
        GiftTags.Facts star = new GiftTags.Facts("cobblemon:star_piece", false, false, false, false, false, false, null);
        GiftTags.Facts stone = new GiftTags.Facts("minecraft:stone", false, false, false, false, false, false, null);
        check(GiftTags.classify(cake).containsAll(List.of("food", "sweets")), "gift: cake = food + sweets", fails);
        check(GiftTags.classify(poppy).contains("flowers"), "gift: flower tag", fails);
        check(GiftTags.classify(slab).equals(Set.of("card", "slab", "species:eevee")), "gift: graded Eevee card", fails);
        check(GiftTags.classify(pack).equals(Set.of("pack")), "gift: booster pack", fails);
        check(GiftTags.classify(flesh).contains("junk") && GiftTags.classify(ball).contains("pokeball"), "gift: junk / poke ball", fails);
        check(GiftTags.classify(star).contains("gems") && !GiftTags.classify(star).contains("sweets"), "gift: star piece is a gem, not a pie", fails);
        check(GiftTags.classify(stone).isEmpty(), "gift: plain block has no tags", fails);
        check(GiftTags.valid("species:eevee") && GiftTags.valid("food") && !GiftTags.valid("species:") && !GiftTags.valid("cars")
                && !GiftTags.valid(null), "gift tag names", fails);
        Partners.Gifts g = new Partners.Gifts(List.of("sweets"), List.of("food"), List.of("junk"));
        check(GiftTags.react(g, GiftTags.classify(cake)).equals(GiftTags.LOVED) && GiftTags.react(g, GiftTags.classify(flesh)).equals(GiftTags.LIKED)
                && GiftTags.react(g, GiftTags.classify(stone)).equals(GiftTags.NEUTRAL)
                && GiftTags.react(g, Set.of("junk")).equals(GiftTags.DISLIKED), "gift reactions (loved > liked > disliked > neutral)", fails);
        check(GiftTags.react(null, Set.of("card")).equals(GiftTags.LIKED), "default gifts: cards liked", fails);
        Partners.Partner penny = d.find("penny");
        check(penny != null && GiftTags.react(penny.gifts(), GiftTags.classify(slab)).equals(GiftTags.LOVED), "Penny loves Eevee cards", fails);
        checks += 11;

        // data
        int quality = 0;
        for (Partners.Partner p : d.partners()) {
            check(!p.reward().isEmpty() && Partners.validKey(p.reward()), p.id() + ": no reward card", fails);
            if (!p.reward().isEmpty() && Partners.validKey(p.reward()))
                check(CardCatalog.card(p.rewardSet(), p.reward().substring(p.reward().indexOf('/') + 1)) != null, p.id() + ": reward " + p.reward() + " not in the catalog", fails);
            check(!p.gifts().loved().isEmpty() && !p.gifts().disliked().isEmpty(), p.id() + ": gift likes", fails);
            check(dev.tcgshop.duel.Cosmetics.exists(PartnerBond.sleeveKey(p.id())), p.id() + ": partner sleeve", fails);
            checks += 4;
            for (Partners.Card c : p.cards()) {
                check(c.quality() >= 1 && c.quality() <= 5, p.id() + " " + c.key() + ": quality", fails);
                quality++;
            }
        }
        checks += quality > 0 ? 1 : 0;

        // parser
        String pre = "{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",";
        check(throwsIae(pre + "\"gifts\":{\"loved\":[\"cars\"]}}]}"), "parser: unknown gift tag", fails);
        check(throwsIae(pre + "\"reward\":\"nokey\"}]}"), "parser: bad reward key", fails);
        check(throwsIae(pre + "\"cards\":[{\"key\":\"s/l\",\"quality\":6}]}]}"), "parser: quality range", fails);
        Partners.Partner def = Partners.parse(pre + "\"cards\":[{\"key\":\"s/l\"}]}]}").find("a");
        check(def.reward().isEmpty() && def.gifts() == Partners.Gifts.DEFAULT && def.cards().get(0).quality() == 3
                && def.rewardSet().isEmpty(), "parser: bond defaults", fails);
        Partners.Partner ok = Partners.parse(pre + "\"reward\":\"s/l\",\"gifts\":{\"loved\":[\"species:eevee\"]}}]}").find("a");
        check(ok.rewardSet().equals("s") && ok.gifts().loved().equals(List.of("species:eevee"))
                && ok.gifts().liked().isEmpty(), "parser: bond data", fails);
        checks += 7;

        // lang: chats, bond UI, titles, sleeves
        JsonObject en = lang("en_us"), es = lang("es_es");
        if (en == null || es == null) return checks;
        int lines = 0;
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject l = code.equals("en_us") ? en : es;
            List<String> bad = new ArrayList<>();
            List<String> ui = new ArrayList<>();
            for (int t : Bond.TIERS) ui.addAll(List.of("tcgshop.bond.tier." + t, "tcgshop.bond.reward." + t));
            ui.addAll(List.of("tcgshop.bond.cap", "tcgshop.bond.cap.slow", "tcgshop.bond.progress")); // 2.3.0 (bond): the daily cap / progress notes
            ui.addAll(List.of("tcgshop.bond.tier.0", "tcgshop.bond.up", "tcgshop.bond.up.generic", "tcgshop.bond.next", "tcgshop.bond.max",
                    "tcgshop.bond.pack.msg", "tcgshop.bond.pack.toast", "tcgshop.wallpaper.partner"));
            for (String s : new String[]{"title", "to", "button", "done", "give", "sending", "close", "pick", "one", "today", "phone", "already", "none",
                    PartnerBond.CAPPED}) // 2.3.0 (bond): today's bond is maxed
                ui.add("tcgshop.bond.gift." + s);
            for (String r : GiftTags.REACTIONS) ui.add("tcgshop.bond.gift." + r);
            for (Partners.Partner p : d.partners()) {
                ui.add("tcgshop.title.partner." + p.id());
                ui.add(dev.tcgshop.duel.Cosmetics.nameKey(PartnerBond.sleeveKey(p.id())));
            }
            for (String k : ui) if (!l.has(k) || l.get(k).getAsString().isBlank()) bad.add("missing " + k);
            check(bad.isEmpty(), code + " bond lines: " + (bad.size() > 12 ? bad.subList(0, 12) + " (+" + (bad.size() - 12) + ")" : bad), fails);
            checks++;
        }
        List<String> parity = new ArrayList<>();
        for (String k : en.keySet()) if (k.startsWith("tcgshop.bond.") && !es.has(k)) parity.add("es lacks " + k);
        for (String k : es.keySet()) if (k.startsWith("tcgshop.bond.") && !en.has(k)) parity.add("en lacks " + k);
        check(parity.isEmpty(), "bond line parity " + parity, fails);
        check("tcgshop.title.partner.iono".equals(((net.minecraft.network.chat.contents.TranslatableContents)
                dev.tcgshop.collection.Titles.display(PartnerBond.titleKey("iono")).getContents()).getKey()), "partner title display key", fails);
        checks += 2;
        chatLines = lines / 2;

        // CallState bond NBT
        CallState.Entry e = new CallState.Entry();
        e.bond.put("iono", 47);
        e.claimed.add(Bond.claimKey("iono", 45));
        e.giftDay = 12;
        e.bondCallDay = 11;
        e.bondCalls = 2;
        e.checkinDay = 10;
        e.packDay.put("iono", 9L);
        CallState.Entry r = CallState.roundTrip(e);
        check(r.bondOf("iono") == 47 && r.claimed.contains("iono:45") && r.giftDay == 12 && r.bondCallDay == 11 && r.bondCalls == 2
                && r.checkinDay == 10 && r.packDay.get("iono") == 9L && r.bondOf("misty") == 0, "CallState bond round trip", fails);
        CompoundTag old = new CallState.Entry().write();
        for (String k : new String[]{"bond", "bCl", "gDay", "bcDay", "bc", "ciDay", "pDay"}) old.remove(k); // a 2.3.0 phase 1-2 save
        CallState.Entry m = CallState.Entry.read(old);
        check(m.bond.isEmpty() && m.claimed.isEmpty() && m.giftDay == -1 && m.checkinDay == -1 && m.packDay.isEmpty(), "migration: no bond yet", fails);
        // 2.3.0: one player-wide pack timer (switching partners must not pay one pack per partner); old per-partner days fold in
        CallState.Entry pk = new CallState.Entry();
        boolean packOk = PartnerBond.lastPackDay(pk) == -1L;
        pk.packDay.put("iono", 9L);
        pk.packDay.put("misty", 14L);
        packOk &= PartnerBond.lastPackDay(pk) == 14L;
        pk.packDay.put(PartnerBond.PACK_KEY, 20L);
        packOk &= PartnerBond.lastPackDay(pk) == 20L && !Bond.due(PartnerBond.lastPackDay(pk), 21L, 3);
        check(packOk, "bond pack timer is shared by all partners", fails);
        checks += 3;
        return checks;
    }

    /** Longest picker line (the picker's subtitle row). */
    private static final int PICK_MAX = 64;
    private static int lineCount;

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

    private static void need(JsonObject l, String key, List<String> missing) {
        if (!l.has(key) || l.get(key).getAsString().isBlank()) missing.add(key);
    }

    private static JsonObject lang(String code) {
        try (InputStream in = PartnersSelfTest.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            return null;
        }
    }
}
