package dev.tcgshop.calls;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 2.2.0: config/tcgshop-calls.json, the professor video calls (BW2 Xtransceiver style). Read on both sides: the server
 * schedules and rings, the client uses the volume / blip options. Reloaded by /tcgshop reload.
 */
public class CallsConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Path FILE = Platform.INSTANCE.configDir().resolve("tcgshop-calls.json");

    public static CallsConfig INSTANCE = new CallsConfig();

    public Map<String, String> _help = new LinkedHashMap<>();

    /** Master switch: no calls at all when false (the phone app and call backs are hidden / refused too). */
    public boolean enabled = true;
    /** Real minutes between two calls the server starts on its own (milestone calls ring even inside this window). */
    public int minMinutesBetweenCalls = 20;
    /** How long a call rings before it becomes a missed call. */
    public int ringSeconds = 20;
    /** In-game days without finishing an objective before a professor calls with advice. */
    public int stuckDays = 3;
    /** 2.4.0: one-way calls about progress and advice even with a partner who has real conversations. */
    public boolean plainCalls = false;
    /** 2.4.0: a partner the player ignores for more than {@code bondCoolAfterDays} in-game days cools one point a day (never below the last gate). */
    public boolean bondCools = true;
    public int bondCoolAfterDays = 7;
    /** 2.4.0: the bond waits at 10 / 25 / 45 / 65 / 85 / 99 until the work for it is done (partners.BondGates). */
    public boolean bondGates = true;
    /** 2.4.0: real minutes between two calls of the Wholesaler (they are rare on purpose; 0 = never). */
    public int wholesalerCallMinutes = 240;
    /** The introduction call a few minutes after a player first carries a phone. */
    public boolean introCall = true;
    /** Seconds of play (20 ticks each) after the first phone before the intro call rings (180 = 3 minutes). */
    public int introDelaySeconds = 180;
    /** Milestone calls when a progress chapter (or the end goal) is done. */
    public boolean callOnChapter = true;
    /** Progress calls for key moments: first shop, first Cobbleverse badge, a finished region, Netherite shop... */
    public boolean callOnObjectives = true;
    /** Advice calls when a player is stuck. */
    public boolean adviceCalls = true;
    /** A missed / declined call leaves a phone message with a «Call back» button (and a chat line). */
    public boolean missedCallMessage = true;
    /** The Professor app on the TCG Phone: call your professor yourself for a check-in. */
    public boolean professorApp = true;
    /** Seconds between two calls a player starts (Professor app / call back). */
    public int dialCooldownSeconds = 30;
    /** Client: ringtone volume (0-1); 0 = vibration only. */
    public double ringtoneVolume = 0.7;
    /** Client: talk blips while the professor speaks. */
    public boolean talkBlips = true;
    /** Client: typewriter speed in characters per second. */
    public int textSpeed = 45;
    /**
     * 2.3.0: every partner of partners.json can be picked. 2.3.0 (phase 5): the whole bundled roster (32) is flagged v1, so
     * this only matters for partners a data pack adds without the flag.
     */
    public boolean allPartners = false;
    /** 2.3.0 (phase 3): bond with the partner (hearts, chats in calls, gifts, tier rewards). */
    public boolean bond = true;
    /** 2.3.0 (phase 3): in-game days between two check-in calls of a partner at bond 10+. */
    public int bondCheckinDays = 2;
    /** 2.3.0 (phase 3): in-game days between two themed booster packs at bond 25+. */
    public int bondPackDays = 3;
    /** 2.3.0 (phase 4): the phone "Partner" app with one daily hangout (cafe, pack night, practice duel, photo walk, shop shift). */
    public boolean hangouts = true;
    /** 2.3.0 (phase 4): extra customer arrivals during a shop shift (0.25 = +25 %), the rest of that in-game day. */
    public double shiftArrivalBoost = 0.25;
    /** 2.3.0 (phase 4): in-game days between two shop visits of the partner (bond 85+). */
    public int bondVisitDays = 7;
    /** 2.3.0 (phase 4): in-game days between two max-bond packs (bond 100). */
    public int bondWeeklyDays = 7;
    /** 2.3.0 (phase 4): value premium of a partner-signed card (0.5 = market value x 1.5); never sellable to NPCs. */
    public double signedPremium = 0.5;
    /** 2.3.0 (phase 4): in-game days per month of the partner calendar (birthdays, anniversaries); 31 = the real calendar. */
    public int calendarDaysPerMonth = 8;
    /** 2.3.0 (phase 4), client: show fan art from &lt;game&gt;/masterball/partner_fanart (credited) and prefer it over card art. */
    public boolean fanArt = true;
    public boolean preferFanArt = false;
    /** 2.3.0 (phase 5): the active partner texts you about a record sale, a god pull, passing Don Cobbledome and a long absence. */
    public boolean reactions = true;
    /** 2.3.0 (phase 5): least CobbleDollars a single NPC sale needs (and it must beat your best sale) for a partner text. */
    public long reactSaleMin = 25_000;
    /** 2.3.0 (phase 5): real hours offline before the partner says "welcome back" when you log in. */
    public int absenceHours = 72;
    /** 2.3.0 (phase 5): former partners (bond above 0, not the active one) occasionally text you, every this many in-game days. */
    public boolean formerTexts = true;
    public int formerTextDays = 5;
    /**
     * 2.3.0 (story phase 3): the reactions bus (partners.PartnerReactions#react). Big moments may be a short call from the
     * partner (reactCalls, at most reactCallsPerDay per in-game day, only when no other call is ringing or waiting),
     * everything else a text; repeatable events (shiny catches, Grade 10s, village event wins, rivalry attacks...) get at
     * most reactTextsPerDay texts per in-game day; one-time milestones always get theirs, spaced reactGapSeconds apart.
     */
    public boolean reactCalls = false; // 2.4.0: big moments are texts; calls are conversations
    public int reactCallsPerDay = 1;
    public int reactTextsPerDay = 3;
    public int reactGapSeconds = 90;
    /** 2.3.0 (story phase 3): a missed / declined partner call leaves an in-character text (missed_call lines). */
    public boolean missedCallTexts = true;
    /** 2.3.0 (story phase 3): a missed story call rings again after this many real minutes until it is heard (0 = only «Call back»). */
    public int storyRetryMinutes = 30;
    /**
     * 2.3.0 (bond): hard bond. Gains shrink as the bond grows ({@code bondGainPercent} per band: 0-24, 25-44, 45-64, 65-84,
     * 85-94, 95-99) and a partner's bond grows at most {@code bondDailyCaps} points per in-game day (bands 0-24 .. 85-94);
     * at 95-99 one point every {@code bondSlowDays} days. Birthdays double the cap. false = the 2.3.0 phase 3 rules.
     */
    public boolean bondHard = true;
    public int[] bondDailyCaps = {3, 3, 2, 1, 1};
    public int[] bondGainPercent = {100, 75, 50, 35, 25, 20};
    public int bondSlowDays = 3;
    /**
     * 2.3.0 (bond): partner gifts. Every {@code giftEveryDays} in-game days a {@code giftChance} roll: the active partner
     * (bond {@code giftMinBond}+; a former partner instead with {@code giftFormerShare}) mails one card of their Pokemon,
     * priced at most {@code giftMaxCd} (cheaper ones likelier) below max bond; at 100 one worth {@code giftTopMinCd} up to
     * {@code giftTopMaxCd}, cheaper ones likelier (else the cheapest-first pick of their {@code giftTopCount} most valuable). At bond {@code giftBadgeBond}+ a partner with a badge may send
     * it instead ({@code giftBadgeChance}, once per partner; {@code giftBadgeNeedsWin} = only after beating that RCT leader).
     */
    public boolean partnerGifts = true;
    public int giftEveryDays = 5;
    public double giftChance = 0.6;
    public int giftMinBond = 25;
    public double giftFormerShare = 0.25;
    public long giftMaxCd = 4_000;
    public long giftTopMinCd = 20_000;
    public long giftTopMaxCd = 250_000; // 2.3.0 (bond): upper value of a max-bond gift card
    public int giftTopCount = 5;
    public int giftBadgeBond = 85;
    public double giftBadgeChance = 0.35;
    public boolean giftBadgeNeedsWin = false;

    public int configVersion = 2;

    private void sanitize() {
        minMinutesBetweenCalls = Math.max(0, Math.min(24 * 60, minMinutesBetweenCalls));
        ringSeconds = Math.max(5, Math.min(120, ringSeconds));
        stuckDays = Math.max(1, Math.min(365, stuckDays));
        introDelaySeconds = Math.max(5, Math.min(3600, introDelaySeconds));
        dialCooldownSeconds = Math.max(0, Math.min(3600, dialCooldownSeconds));
        if (!(ringtoneVolume >= 0)) ringtoneVolume = 0.7;
        ringtoneVolume = Math.min(1, ringtoneVolume);
        textSpeed = Math.max(10, Math.min(400, textSpeed));
        bondCheckinDays = Math.max(1, Math.min(365, bondCheckinDays));
        bondPackDays = Math.max(1, Math.min(365, bondPackDays));
        if (!(shiftArrivalBoost >= 0)) shiftArrivalBoost = 0.25; // 2.3.0 (phase 4)
        shiftArrivalBoost = Math.min(2, shiftArrivalBoost);
        bondVisitDays = Math.max(1, Math.min(365, bondVisitDays));
        bondWeeklyDays = Math.max(1, Math.min(365, bondWeeklyDays));
        if (!(signedPremium >= 0)) signedPremium = 0.5;
        signedPremium = Math.min(5, signedPremium);
        calendarDaysPerMonth = Math.max(1, Math.min(31, calendarDaysPerMonth));
        reactSaleMin = Math.max(1, reactSaleMin); // 2.3.0 (phase 5)
        absenceHours = Math.max(1, Math.min(24 * 365, absenceHours));
        formerTextDays = Math.max(1, Math.min(365, formerTextDays));
        reactCallsPerDay = Math.max(0, Math.min(10, reactCallsPerDay)); // 2.3.0 (story phase 3)
        reactTextsPerDay = Math.max(0, Math.min(50, reactTextsPerDay));
        reactGapSeconds = Math.max(0, Math.min(3600, reactGapSeconds));
        storyRetryMinutes = Math.max(0, Math.min(24 * 60, storyRetryMinutes));
        bondDailyCaps = ints(bondDailyCaps, dev.tcgshop.partners.Bond.DEFAULT_DAILY_CAPS, 1, 100); // 2.3.0 (bond)
        bondGainPercent = ints(bondGainPercent, dev.tcgshop.partners.Bond.DEFAULT_GAIN_PERCENT, 1, 1000);
        bondSlowDays = Math.max(1, Math.min(365, bondSlowDays));
        bondCoolAfterDays = Math.max(1, Math.min(365, bondCoolAfterDays)); // 2.4.0
        wholesalerCallMinutes = Math.max(0, Math.min(60 * 24 * 30, wholesalerCallMinutes));
        giftEveryDays = Math.max(1, Math.min(365, giftEveryDays));
        giftChance = unit(giftChance, 0.6);
        giftMinBond = Math.max(0, Math.min(100, giftMinBond));
        giftFormerShare = unit(giftFormerShare, 0.25);
        giftMaxCd = Math.max(1, giftMaxCd);
        giftTopMinCd = Math.max(1, giftTopMinCd);
        giftTopMaxCd = Math.max(giftTopMinCd, Math.min(1_000_000_000_000L, giftTopMaxCd)); // 2.3.0 (bond)
        giftTopCount = Math.max(1, Math.min(50, giftTopCount));
        giftBadgeBond = Math.max(0, Math.min(100, giftBadgeBond));
        giftBadgeChance = unit(giftBadgeChance, 0.35);
        _help = new LinkedHashMap<>();
        _help.put("apply", "Edit and use /tcgshop reload (operator) or restart.");
        _help.put("enabled", "Professor video calls on/off (you need a TCG Phone or a Basic Phone to receive them).");
        _help.put("minMinutesBetweenCalls", "Real minutes between two calls the server starts on its own (milestones ignore it).");
        _help.put("ringSeconds", "Seconds a call rings before it becomes a missed call (5-120).");
        _help.put("stuckDays", "In-game days without a finished objective before a professor calls with advice.");
        _help.put("plainCalls", "2.4.0: also ring for one-way progress and advice calls when the partner has real conversations.");
        _help.put("bondGates/bondCools/bondCoolAfterDays", "2.4.0: the bond waits at 10 / 25 / 45 / 65 / 85 / 99 until its conversations, daily challenges, quiz and favours are done; a partner ignored for more than bondCoolAfterDays in-game days cools 1 point a day, never below the last gate.");
        _help.put("wholesalerCallMinutes", "2.4.0: least real minutes between two calls of the Wholesaler (0 = they never call).");
        _help.put("introCall/introDelaySeconds", "The welcome call, this many seconds after a player first carries a phone.");
        _help.put("callOnChapter/callOnObjectives/adviceCalls", "Which kinds of calls the server starts on its own.");
        _help.put("missedCallMessage", "A missed or declined call leaves a phone message (and a chat line) with a Call back button.");
        _help.put("professorApp/dialCooldownSeconds", "TCG Phone app to call your professor yourself, and the wait between two such calls.");
        _help.put("allPartners", "2.3.0: let players pick partners a data pack adds without the v1 flag (every bundled partner is selectable).");
        _help.put("bond/bondCheckinDays/bondPackDays", "2.3.0: partner bond (hearts, call chats, gifts, rewards); in-game days between check-in calls (bond 10+) and themed packs (bond 25+).");
        _help.put("hangouts/shiftArrivalBoost", "2.3.0: the phone Partner app (one hangout per in-game day) and the extra customer arrivals of a shop shift (0.25 = +25%).");
        _help.put("bondVisitDays/bondWeeklyDays/signedPremium", "2.3.0: in-game days between partner shop visits (bond 85+) and max-bond packs (bond 100); value premium of a partner-signed card.");
        _help.put("calendarDaysPerMonth", "2.3.0: in-game days per month of the partner calendar (birthdays, bond anniversaries); 31 = the real calendar.");
        _help.put("fanArt/preferFanArt", "2.3.0, client: credited fan art from <game>/masterball/partner_fanart/<partner>/ (png + json with the artist), and prefer it over the card art.");
        _help.put("reactions/reactSaleMin/absenceHours", "2.3.0: the partner texts you about a record NPC sale (at least reactSaleMin), a god pull, passing Don Cobbledome and coming back after absenceHours real hours offline.");
        _help.put("reactCalls/reactCallsPerDay/reactTextsPerDay/reactGapSeconds", "2.3.0: the partner reacts to your achievements (gym badges, regions, Elite Four, Champions, TCG badges, acts, shiny catches, Grade 10s, the late game, Don's buyout, the Ender Dragon, the Wither, the Title Match...). Big moments may be a short call (at most reactCallsPerDay per in-game day, only when no other call is waiting), the rest are texts; repeatable events send at most reactTextsPerDay texts per in-game day; one-time milestones always get theirs, at least reactGapSeconds apart.");
        _help.put("missedCallTexts/storyRetryMinutes", "2.3.0: a missed or declined partner call leaves a text in their own words; a missed story call from Prof. Oak rings again after storyRetryMinutes real minutes until you hear it (0 = only the Call back button).");
        _help.put("formerTexts/formerTextDays", "2.3.0: partners you bonded with before (not the active one) text you now and then, every formerTextDays in-game days.");
        _help.put("bondHard/bondDailyCaps/bondGainPercent/bondSlowDays", "2.3.0: hard partner bond (true = max bond takes 45+ in-game days of perfect daily play). bondGainPercent scales every gain in the bands 0-24, 25-44, 45-64, 65-84, 85-94, 95-99; bondDailyCaps = most points a partner's bond grows per in-game day in the bands 0-24 .. 85-94 (birthdays x2); at 95-99 one point every bondSlowDays days. Existing points are never reduced. Once a partner's bond (below 100) can grow no more today, gifts and hangouts are refused until it can (the item and the day are kept); a gain below one point still counts (carried in hundredths, shown as e.g. +0.25). In-game days follow the world clock (time of day); with the doDaylightCycle game rule off they follow the world's total game time instead (24,000 ticks = one day), so bond caps, gifts and hangouts still reset.");
        _help.put("partnerGifts/giftEveryDays/giftChance/giftMinBond/giftFormerShare", "2.3.0: partners mail you a card of one of their Pokemon now and then: a roll every giftEveryDays in-game days (chance giftChance), from the active partner at bond giftMinBond+ or, with giftFormerShare, a former partner. One shared timer per player.");
        _help.put("giftMaxCd/giftTopMinCd/giftTopMaxCd/giftTopCount", "2.3.0: gift card value: at most giftMaxCd CobbleDollars below max bond (cheaper cards likelier); at bond 100 a card worth giftTopMinCd to giftTopMaxCd (cheaper cards likelier; if none fits, one of their giftTopCount most valuable, cheaper ones likelier, or the cheapest of those if all are above giftTopMaxCd).");
        _help.put("giftBadgeBond/giftBadgeChance/giftBadgeNeedsWin", "2.3.0: gym leaders with a COBBLEVERSE badge may send it once (bond giftBadgeBond+, chance per gift giftBadgeChance); giftBadgeNeedsWin = only after you beat that RCT leader (badges do not gate RCT progress, so off by default).");
        _help.put("ringtoneVolume/talkBlips/textSpeed", "Client: ringtone volume 0-1 (0 = vibrate only), talk blips, typewriter characters per second.");
    }

    /** 2.3.0 (bond): a config int array with the default's length, each value clamped (wrong length = the default). */
    private static int[] ints(int[] v, int[] def, int min, int max) {
        if (v == null || v.length != def.length) return def.clone();
        int[] out = new int[v.length];
        for (int i = 0; i < v.length; i++) out[i] = Math.max(min, Math.min(max, v[i]));
        return out;
    }

    private static double unit(double v, double def) {
        return v >= 0 && v <= 1 ? v : def;
    }

    public static void load() {
        CallsConfig c = null;
        boolean broken = false;
        try {
            if (Files.exists(FILE)) try (Reader r = Files.newBufferedReader(FILE)) { c = GSON.fromJson(r, CallsConfig.class); }
        } catch (Exception e) {
            TcgShop.LOGGER.error("Could not read {} (using default values and NOT overwriting it)", FILE, e);
            broken = true;
        }
        if (c == null) c = new CallsConfig();
        if (c.configVersion < 2) { // 2.4.0: slower bond; values the player changed are kept
            if (java.util.Arrays.equals(c.bondDailyCaps, new int[]{6, 4, 3, 2, 1})) c.bondDailyCaps = dev.tcgshop.partners.Bond.DEFAULT_DAILY_CAPS.clone();
            if (c.bondSlowDays == 2) c.bondSlowDays = dev.tcgshop.partners.Bond.DEFAULT_SLOW_DAYS;
            c.reactCalls = false;
            c.configVersion = 2;
        }
        c.sanitize();
        INSTANCE = c;
        if (!broken) save();
    }

    public static void save() {
        try {
            Files.createDirectories(FILE.getParent());
            try (Writer w = Files.newBufferedWriter(FILE)) { GSON.toJson(INSTANCE, w); }
        } catch (Exception e) {
            TcgShop.LOGGER.warn("Could not save {}", FILE, e);
        }
    }
}
