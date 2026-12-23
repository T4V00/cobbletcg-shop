package dev.tcgshop.partners;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 2.3.0 (partners phase 4) part of the "partners" selftest (called by {@link PartnersSelfTest#run}): the in-game calendar
 * and birthdays, the hangout rules (unlocks, once a day, cafe prompt rotation, pull reactions, points, shift boost), the
 * expression rotation, the fan art sidecar parser, partner-signed cards (mark, dedication, premium, non-cards), the new
 * partners.json fields (cafe scores, practice duel deck in the TCG gyms, illustrator) and their parser errors, every
 * species: gift tag in the species map (Ho-Oh fixed), the cafe / generic / UI lang keys in en_us + es_es (fit, reply
 * length, args, orphans, parity) and the CallState phase 4 NBT round trip + migration.
 */
final class PartnersPhase4SelfTest {
    private PartnersPhase4SelfTest() {}

    private static final int REPLY_MAX = 38;
    static int lines;

    private static void check(boolean ok, String what, List<String> fails) {
        if (!ok) fails.add(what);
    }

    static int run(Partners.Data d, List<String> fails) {
        int checks = 0;

        // ---------------------------------------------------------------- calendar + birthdays
        check(PartnerCalendar.month(0, 8) == 1 && PartnerCalendar.dayOfMonth(0, 8) == 1 && PartnerCalendar.month(8, 8) == 2
                && PartnerCalendar.dayOfMonth(15, 8) == 8 && PartnerCalendar.month(95, 8) == 12 && PartnerCalendar.month(96, 8) == 1
                && PartnerCalendar.month(-1, 8) == 12, "calendar months / days", fails);
        check(PartnerCalendar.scaledDay(1, 8) == 1 && PartnerCalendar.scaledDay(31, 8) == 8 && PartnerCalendar.scaledDay(15, 31) == 15
                && PartnerCalendar.scaledDay(99, 8) == 8 && PartnerCalendar.clampMonthDays(0) == 1 && PartnerCalendar.clampMonthDays(99) == 31,
                "calendar scaling", fails);
        long bday = 7 * 8; // August 1st with 8 days a month
        check(PartnerCalendar.isBirthday(8, 1, bday, 8) && !PartnerCalendar.isBirthday(8, 1, bday + 1, 8)
                && PartnerCalendar.isBirthday(8, 1, bday + 96, 8) && PartnerCalendar.daysUntilBirthday(8, 1, bday, 8) == 0
                && PartnerCalendar.daysUntilBirthday(8, 1, bday + 1, 8) == 95 && PartnerCalendar.daysUntilBirthday(8, 1, bday - 3, 8) == 3,
                "birthdays", fails);
        check(PartnerCalendar.anniversaries(10, 105, 8) == 0 && PartnerCalendar.anniversaries(10, 106, 8) == 1
                && PartnerCalendar.anniversaries(10, 10 + 96 * 3, 8) == 3 && PartnerCalendar.anniversaries(-1, 500, 8) == 0
                && PartnerCalendar.anniversaries(50, 10, 8) == 0, "bond anniversaries", fails);
        check(Bond.birthdayDelta(3, true) == 6 && Bond.birthdayDelta(3, false) == 3 && Bond.birthdayDelta(-2, true) == -2
                && Bond.birthdayDelta(0, true) == 0, "double bond on birthdays (gains only)", fails);
        // 2.3.0 (bond): with hard bond a birthday doubles the daily cap too, and a doubled gain still stops at it
        int[] caps = Bond.DEFAULT_DAILY_CAPS, pct = Bond.DEFAULT_GAIN_PERCENT;
        check(Bond.dailyCap(30, caps, true) == 2 * Bond.dailyCap(30, caps, false)
                && Bond.hardGain(30, Bond.birthdayDelta(10, true), 0, 0, true, true, caps, pct).points() == 2 * Bond.dailyCap(30, caps, false)
                && Bond.hardGain(30, Bond.birthdayDelta(10, false), 0, 0, false, true, caps, pct).points() == Bond.dailyCap(30, caps, false),
                "hard bond: birthdays double the daily cap", fails);
        boolean everyPartnerHasOne = true;
        for (Partners.Partner p : d.partners()) {
            int hits = 0;
            for (long day = 0; day < PartnerCalendar.yearDays(8); day++) if (PartnerCalendar.isBirthday(p, day, 8)) hits++;
            everyPartnerHasOne &= hits == 1;
        }
        check(everyPartnerHasOne, "every partner has exactly one birthday a year", fails);
        check(Bond.LATER.isEmpty() && Bond.BEST == 65 && Bond.TRUSTED == 85 && Bond.MAX_TIER == 100, "phase 4 delivers 65 / 85 / 100", fails);
        checks += 8;

        // ---------------------------------------------------------------- hangout rules
        check(Hangouts.KINDS.size() == 4 && Hangouts.check("bowling", 100, -1, 3).equals(Hangouts.UNKNOWN)
                && Hangouts.check(Hangouts.PHOTO, 0, -1, 3).isEmpty() && Hangouts.check(Hangouts.PHOTO, 0, 3, 3).equals(Hangouts.DONE)
                && Hangouts.check(Hangouts.PHOTO, 0, 2, 3).isEmpty(), "hangout once per in-game day", fails);
        check(Hangouts.check(Hangouts.SHIFT, 64, -1, 3).equals(Hangouts.LOCKED) && Hangouts.check(Hangouts.SHIFT, 65, -1, 3).isEmpty()
                && Hangouts.check(Hangouts.DUEL, 24, -1, 3).equals(Hangouts.LOCKED) && Hangouts.check(Hangouts.PACK, 9, -1, 3).equals(Hangouts.LOCKED)
                && Hangouts.minBond(Hangouts.PHOTO) == 0, "hangout unlocks (shift at bond 65)", fails);
        check(Hangouts.pullReaction(true, 0).equals("loved") && Hangouts.pullReaction(false, Hangouts.GREAT_TIER).equals("great")
                && Hangouts.pullReaction(false, 0).equals("ok") && Hangouts.pullPoints(true) > Hangouts.pullPoints(false)
                && Hangouts.duelPoints(true) > Hangouts.duelPoints(false) && Hangouts.duelPoints(false) > 0, "pack night / duel points", fails);
        check(Math.abs(Hangouts.shiftMult(true, 0.25) - 1.25) < 1e-9 && Hangouts.shiftMult(false, 0.25) == 1 && Hangouts.shiftMult(true, 9) == 3
                && Hangouts.shiftMult(true, -1) == 1, "shop shift boost", fails);
        for (String k : Hangouts.KINDS) check(PartnerLines.BOND_TOPICS.contains("hangout_" + k), "line topic hangout_" + k, fails);
        checks += 4 + Hangouts.KINDS.size();

        // ---------------------------------------------------------------- expression rotation
        boolean rot = Expressions.pick(0, 1, -1) == -1 && Expressions.pick(1, 99, 0) == 0;
        Set<Integer> seen = new HashSet<>();
        for (int s = 0; s < 200; s++) {
            int avoid = s % 4, i = Expressions.pick(4, Expressions.seed(s, s), avoid);
            rot &= i >= 0 && i < 4 && i != avoid && i == Expressions.pick(4, Expressions.seed(s, s), avoid);
            seen.add(i);
        }
        check(rot && seen.size() == 4, "expression rotation: deterministic, in range, never the previous card, uses all", fails);
        check(Expressions.seed(5, 1) != Expressions.seed(5, 2) && Expressions.seed(5, 1) != Expressions.seed(6, 1), "expression seeds per call + line", fails);
        checks += 2;

        // ---------------------------------------------------------------- fan art sidecar
        FanArtMeta.Meta m = FanArtMeta.parse("{\"artist\":\"  Jane \\u00a7cDoe  \",\"url\":\"javascript:x\",\"mood\":\"happy\"}", 0.7f);
        check(m.artist().equals("Jane cDoe") && m.url().isEmpty() && m.mood().equals("happy") && FanArtMeta.inside(m.video(), m.face(), 0.7f),
                "fan art: artist cleaned, bad url dropped, default crop inside", fails);
        FanArtMeta.Meta m2 = FanArtMeta.parse("{\"artist\":\"" + "x".repeat(80) + "\",\"url\":\"https://example.org/a\"}", 1.5f);
        check(m2.artist().length() == FanArtMeta.MAX_ARTIST && m2.url().equals("https://example.org/a") && m2.mood().equals("neutral"),
                "fan art: artist capped, url kept, default mood", fails);
        boolean crops = true;
        for (float a : new float[]{0.4f, 0.716f, 1f, 1.777f, 3f}) {
            FanArtMeta.Meta x = FanArtMeta.parse("{\"artist\":\"A\"}", a);
            crops &= FanArtMeta.inside(x.video(), x.face(), a) && Math.abs(x.video()[2] * a / x.video()[3] - 4f / 3f) < 0.01f;
        }
        check(crops, "fan art: default 4:3 crops for any aspect", fails);
        check(fanIae("{\"url\":\"https://a.b\"}") && fanIae("{\"artist\":\"  \"}") && fanIae("{\"artist\":\"A\",\"mood\":\"angry\"}")
                && fanIae("{\"artist\":\"A\",\"video\":[0.5,0,0.8,0.5]}") && fanIae("not json"), "fan art: sidecar errors", fails);
        check(FanArtMeta.validFolder("iono") && !FanArtMeta.validFolder("nobody") && !FanArtMeta.validFolder("../iono")
                && !FanArtMeta.validFolder("Iono"), "fan art: folder names", fails);
        checks += 5;

        // ---------------------------------------------------------------- partner-signed cards
        check(PartnerSigned.premium(1000, 0.5) == 1500 && PartnerSigned.premium(1000, -1) == 1000 && PartnerSigned.premium(1000, 99) == 6000
                && PartnerSigned.premium(Long.MAX_VALUE / 2, 5) == Long.MAX_VALUE, "signed premium", fails);
        ItemStack card = PartnerRewards.rewardCard(d.find("iono"));
        check(!card.isEmpty(), "iono's reward card resolves to a card item", fails);
        if (!card.isEmpty()) {
            ItemStack s = PartnerSigned.sign(card, "iono", "Some|Player" + "y".repeat(40));
            check(PartnerSigned.isSigned(s) && "iono".equals(PartnerSigned.partner(s)) && PartnerSigned.to(s).length() == PartnerSigned.MAX_NAME
                    && !PartnerSigned.to(s).contains("|") && s.getCount() == 1 && !PartnerSigned.isSigned(card), "signed mark + dedication", fails);
            check(PartnerSigned.partner(PartnerSigned.sign(s, "misty", "X")).equals("iono"), "a signed card is never re-signed", fails);
            check(PartnerSigned.adjustValue(card, 100) == 100 && PartnerSigned.adjustValue(s, 100) == PartnerSigned.premium(100, dev.tcgshop.calls.CallsConfig.INSTANCE.signedPremium) && PartnerSigned.adjustValue(s, 0) == 0,
                    "signed value premium only on signed copies", fails);
            check(!PartnerSigned.signatureSuffix(s).isEmpty() && PartnerSigned.signatureSuffix(card).isEmpty()
                    && dev.tcgshop.lategame.cards.CardExtras.isSpecial(s), "signed copies are their own binder entries", fails);
            checks += 4;
        }
        check(!PartnerSigned.isSigned(PartnerSigned.sign(new ItemStack(Items.DIRT), "iono", "X")), "only cards can be signed", fails);
        checks += 3;

        // ---------------------------------------------------------------- 2.3.0: partner gift packs (open, never sell)
        String giftSet = PartnerBond.packSet(d.find("iono"));
        net.minecraft.world.item.Item packItem = giftSet == null ? null : dev.tcgshop.shop.BoosterBox.sealedFor(giftSet);
        ItemStack plain = new ItemStack(packItem != null ? packItem : Items.PAPER);
        ItemStack gift = PartnerGiftPacks.mark(plain.copy(), "iono");
        ItemStack gift2 = PartnerGiftPacks.mark(plain.copy(), "iono");
        ItemStack other = PartnerGiftPacks.mark(plain.copy(), "misty");
        check(PartnerGiftPacks.isGift(gift) && "iono".equals(PartnerGiftPacks.partner(gift)) && !PartnerGiftPacks.isGift(plain)
                && PartnerGiftPacks.partner(plain) == null && PartnerGiftPacks.tooltip(plain) == null && PartnerGiftPacks.tooltip(gift) != null,
                "gift mark", fails);
        check(ItemStack.isSameItemSameComponents(gift, gift2) && !ItemStack.isSameItemSameComponents(gift, plain)
                && !ItemStack.isSameItemSameComponents(gift, other), "gift packs stack only with identical gifts", fails);
        ItemStack box = PartnerGiftPacks.mark(dev.tcgshop.shop.BoosterBox.of(giftSet == null ? "mew151" : giftSet), "iono");
        check(PartnerGiftPacks.isGift(box) && box.has(dev.tcgshop.shop.TcgBlocks.BOX_SET), "gift box keeps its set", fails);
        checks += 3;

        // ---------------------------------------------------------------- partners.json phase 4 data
        for (Partners.Partner p : d.partners()) {
            if (!p.v1()) continue;
            dev.tcgshop.world.gym.GymLeaders.Leader l = dev.tcgshop.world.gym.GymLeaders.byType(p.deck());
            check(!p.deck().isEmpty() && l != null && l.deckForGame(0) != null && l.type().equals(p.deck()),
                    p.id() + ": practice duel deck '" + p.deck() + "' is a TCG gym type", fails);
            check(!PartnerRewards.rewardCard(p).isEmpty(), p.id() + ": reward card " + p.reward() + " is a card item", fails);
            check(PartnerBond.packSet(p) != null, p.id() + ": has a themed set (anniversary box / weekly pack)", fails);
            checks += 4;
        }
        String pre = "{\"partners\":[{\"id\":\"a\",\"group\":\"friend\",";
        Partners.Partner np = Partners.parse(pre + "\"deck\":\"Fire\",\"cards\":[{\"key\":\"s/l\",\"illustrator\":\" Ken \"}]}]}").find("a");
        check(np.deck().equals("fire") && np.cards().get(0).illustrator().equals("Ken"),
                "parser: deck, illustrator", fails);
        Partners.Partner nd = Partners.parse(pre + "\"cards\":[{\"key\":\"s/l\"}]}]}").find("a");
        check(nd.deck().isEmpty() && nd.cards().get(0).illustrator().isEmpty(),
                "parser: phase 4 defaults", fails);
        check(throwsIae(pre + "\"deck\":\"fire2\"}]}"),
                "parser: deck errors", fails);
        checks += 3;

        // ---------------------------------------------------------------- species tags (Ho-Oh)
        java.util.Collection<String> species = dev.tcgshop.collection.Titles.allSpecies();
        check(!species.isEmpty(), "species map loaded", fails);
        List<String> unknown = new ArrayList<>();
        for (Partners.Partner p : d.partners()) {
            List<String> tags = new ArrayList<>(p.gifts().loved());
            tags.addAll(p.gifts().liked());
            tags.addAll(p.gifts().disliked());
            for (String t : tags)
                if (t.startsWith(GiftTags.SPECIES) && !species.isEmpty() && !species.contains(t.substring(GiftTags.SPECIES.length())))
                    unknown.add(p.id() + ":" + t);
        }
        check(unknown.isEmpty(), "species: gift tags not in the species map " + unknown, fails);
        check(GiftTags.valid("species:ho-oh") && GiftTags.valid("species:porygon-z") && !GiftTags.valid("species:-oh")
                && !GiftTags.valid("species:ho--oh") && !GiftTags.valid("species:ho-"), "species tags allow inner hyphens", fails);
        boolean morty = false;
        Partners.Partner mp = d.find("morty");
        if (mp != null) morty = mp.gifts().loved().contains("species:ho-oh");
        check(morty, "morty loves species:ho-oh", fails);
        checks += 4;

        // ---------------------------------------------------------------- lang
        check(PartnerLines.bondOrGeneric("iono", "hangout_photo", k -> k.equals("tcgshop.pline.iono.hangout_photo.1")).equals("tcgshop.pline.iono.hangout_photo.1")
                && PartnerLines.bondOrGeneric("nobody", "visit_buy", k -> false).equals(PartnerLines.GENERIC_PREFIX + "visit_buy"),
                "own line, else the generic one", fails);
        checks++;
        JsonObject en = lang("en_us"), es = lang("es_es");
        if (en == null || es == null) {
            check(false, "lang files readable", fails);
            return checks + 1;
        }
        int n = 0;
        for (String code : new String[]{"en_us", "es_es"}) {
            JsonObject l = code.equals("en_us") ? en : es;
            List<String> bad = new ArrayList<>();
            for (String t : PartnerLines.PHASE4_TOPICS) { // generic lines for partners without their own
                String k = PartnerLines.GENERIC_PREFIX + t;
                if (!l.has(k) || l.get(k).getAsString().isBlank()) { bad.add("missing " + k); continue; }
                String v = l.get(k).getAsString();
                if (!CallDialog.fits(v) || PartnerLines.maxArg(v) > PartnerLines.MAX_ARG.getOrDefault(t, 0)) bad.add("bad " + k);
                n++;
            }
            for (String k : l.keySet())
                if (k.startsWith(PartnerLines.GENERIC_PREFIX)) { // 2.3.0 (story phase 3): + variants (~v, @tag~v)
                    LineVariants.Seg seg = LineVariants.genericSeg(k, PartnerLines.GENERIC_PREFIX);
                    if (seg == null || !PartnerLines.PHASE4_TOPICS.contains(seg.topic())) bad.add("orphan " + k);
                }
            List<String> ui = new ArrayList<>(List.of("tcgshop.phone.partner_app", "tcgshop.partner.art_credit", "tcgshop.signed.line",
                    "tcgshop.signed.to", "tcgshop.signed.no_npc", "tcgshop.role.partner", "tcgshop.hangout.duel.refund",
                    "tcgshop.hangout.birthday.today",
                    "tcgshop.hangout.birthday.in", "tcgshop.hangout.birthday.double", "tcgshop.hangout.pack.hint",
                    "tcgshop.hangout.pack.card", "tcgshop.hangout.photo.hint", "tcgshop.hangout.photo.hide", "tcgshop.hangout.shift.active",
                    "tcgshop.hangout.result.photo", "tcgshop.hangout.visit.soon", "tcgshop.hangout.visit.here",
                    "tcgshop.hangout.box.first", "tcgshop.hangout.box.anniversary", "tcgshop.hangout.signed.got", "tcgshop.hangout.fanart.title",
                    "tcgshop.hangout.fanart.off", "tcgshop.hangout.fanart.count", "tcgshop.hangout.fanart.skipped", "tcgshop.hangout.fanart.open",
                    "tcgshop.hangout.fanart.reload"));
            for (String s : new String[]{"none", "choose", "title", "needs", "waiting", "done", "off", "tomorrow", "rewards"}) ui.add("tcgshop.hangout.app." + s);
            for (String s : new String[]{Hangouts.UNKNOWN, Hangouts.LOCKED, Hangouts.DONE, "busy", Hangouts.CAPPED}) // 2.3.0 (bond): + capped
                ui.add("tcgshop.hangout.why." + s);
            for (String k : Hangouts.KINDS) {
                ui.add("tcgshop.hangout." + k);
                ui.add("tcgshop.hangout." + k + ".desc");
            }
            for (String k : ui) if (!l.has(k) || l.get(k).getAsString().isBlank()) bad.add("missing " + k);
            for (int t : new int[]{Bond.BEST, Bond.TRUSTED, Bond.MAX_TIER})
                if (l.has("tcgshop.bond.reward." + t) && l.get("tcgshop.bond.reward." + t).getAsString().toLowerCase().contains("future update"))
                    bad.add("reward " + t + " still says future update");
            if (!CallDialog.fits(l.has("tcgshop.hangout.birthday.double") ? l.get("tcgshop.hangout.birthday.double").getAsString() : ""))
                bad.add("birthday line does not fit the call box");
            check(bad.isEmpty(), code + " phase 4 lines: " + (bad.size() > 12 ? bad.subList(0, 12) + " (+" + (bad.size() - 12) + ")" : bad), fails);
            checks++;
        }
        List<String> parity = new ArrayList<>();
        for (String k : en.keySet()) if (k.startsWith("tcgshop.hangout.") && !es.has(k)) parity.add("es lacks " + k);
        for (String k : es.keySet()) if (k.startsWith("tcgshop.hangout.") && !en.has(k)) parity.add("en lacks " + k);
        check(parity.isEmpty(), "phase 4 line parity " + parity, fails);
        checks++;
        lines = n / 2;

        // ---------------------------------------------------------------- CallState phase 4 NBT
        CallState.Entry e = new CallState.Entry();
        e.hangoutDay = 40;
        e.shiftDay = 39;
        e.weeklyDay = 33;
        e.birthdayDay = 38;
        e.bondSince.put("iono", 2L);
        e.boxYears.put("iono", 1);
        e.visitDay.put("iono", 35L);
        CallState.Entry r = CallState.roundTrip(e);
        check(r.hangoutDay == 40 && r.shiftDay == 39 && r.weeklyDay == 33 && r.birthdayDay == 38 && r.bondSince.get("iono") == 2L
                && r.boxYears.get("iono") == 1 && r.visitDay.get("iono") == 35L, "CallState phase 4 round trip", fails);
        CompoundTag old = new CallState.Entry().write();
        for (String k : new String[]{"hgDay", "shDay", "wkDay", "bdDay", "bSince", "boxY", "vDay"}) old.remove(k); // a phase 3 save
        CallState.Entry mg = CallState.Entry.read(old);
        check(mg.hangoutDay == -1 && mg.shiftDay == -1 && mg.weeklyDay == -1 && mg.birthdayDay == -1 && mg.bondSince.isEmpty()
                && mg.boxYears.isEmpty() && mg.visitDay.isEmpty(), "migration: no hangouts yet", fails);
        checks += 2;
        return checks;
    }

    private static boolean fanIae(String json) {
        try {
            FanArtMeta.parse(json, 1f);
            return false;
        } catch (IllegalArgumentException ex) {
            return true;
        }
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
        try (InputStream in = PartnersPhase4SelfTest.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/" + code + ".json")) {
            if (in == null) return null;
            return JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        } catch (Exception ex) {
            return null;
        }
    }
}
