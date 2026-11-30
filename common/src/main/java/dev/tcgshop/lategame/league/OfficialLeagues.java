package dev.tcgshop.lategame.league;

import dev.tcgshop.TcgShop;
import dev.tcgshop.duel.League;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.compete.CompeteItems;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.LongArrayTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C5 item 20) Official leagues (Empire system "leagues"): weekly competitions in five divisions [Regional, National,
 * Continental, Masters, Legends]. Pay the division's weekly entry fee (CompeteConfig.leagueFee; needs leagueMinRating
 * TCG League rating) and, while entered, every League (ranked) win scores points: leagueAiPoints by the house's level
 * (only from the division's leagueAiMinLevel up, and at most leagueAiPointsCap x leagueNpcMean a week from house wins),
 * leaguePvpPoints against a player (PvP house bonus minimum length, one win a day per opponent), at most
 * leagueMaxWinsPerDay wins a phone day. Hooked matches (tournaments, arena...) never count. A week is leagueWeekDays
 * phone days; when it ends, everyone who entered a division that week is ranked against leagueNpcCount NPC entrants
 * (points fixed by the world seed, the week and the division: 45%-175% of leagueNpcMean; a player ranks above an NPC on
 * equal points): the prize is leaguePrizeMult[place] x the fee, the reputation leagueRep[place] (+ leagueRepDivision per
 * division) in every shop during the next week, and 1st place gets a league medal. Save: Empire.data(player, "leagues").
 */
public final class OfficialLeagues implements EmpireSystem {
    public static final String ID = "leagues";
    public static final int DIVISIONS = 5;
    private static final String[] FIRST = {"Aldo", "Bea", "Corin", "Dalia", "Emil", "Fenna", "Gus", "Hana", "Ivo", "Juno", "Kai", "Lena", "Milo", "Nora",
            "Otto", "Pia", "Quin", "Rosa", "Sven", "Tess", "Ugo", "Vera", "Wim", "Xena", "Yuri", "Zoe"};
    private static final String[] LAST = {"Foilbright", "Deckard", "Sleeveman", "Mintwood", "Holloway", "Packer", "Shufflen", "Ravel", "Booster", "Graydon",
            "Prismo", "Tradewell", "Cardigan", "Bindersen", "Toploader", "Stackhouse"};

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 71; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:bell"; }
    @Override public boolean enabled() { return c().leagueEnabled; }

    static long week(long day) {
        return Math.floorDiv(day, c().leagueWeekDays);
    }

    static long today(MinecraftServer s) {
        return EmpireKit.today(s);
    }

    /** One NPC entrant of a week's division: name and final points. */
    record Npc(String name, int pts) {}

    static List<Npc> npcs(MinecraftServer s, long week, int div) {
        Random r = new Random(s.overworld().getSeed() * 0x5DEECE66DL ^ week * 0x9E3779B97F4A7C15L ^ (div + 1) * 0xBF58476D1CE4E5B9L);
        List<Npc> out = new ArrayList<>();
        int mean = c().leagueNpcMean[div];
        for (int i = 0; i < c().leagueNpcCount; i++) {
            String name = FIRST[r.nextInt(FIRST.length)] + " " + LAST[r.nextInt(LAST.length)];
            double f = 0.45 + 1.30 * Math.pow(r.nextDouble(), 1.3);
            out.add(new Npc(name, (int) Math.round(mean * f)));
        }
        return out;
    }

    /** Reputation of the player's shops this week (from last week's result). */
    public static int repBonus(MinecraftServer s, UUID owner) {
        if (!c().leagueEnabled) return 0;
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null || !d.contains("repWeek") || d.getLong("repWeek") != week(today(s))) return 0;
        return d.getInt("rep");
    }

    static boolean entered(CompoundTag d, long week) {
        return d.contains("week") && d.getLong("week") == week && !d.getBoolean("done");
    }

    // ---------------------------------------------------------------- panel

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long day = today(s), wk = week(day);
        out.putLong("week", wk);
        out.putInt("dayOfWeek", (int) (day - wk * c().leagueWeekDays));
        out.putInt("weekDays", c().leagueWeekDays);
        out.putInt("rating", League.get(s).entry(p.getUUID(), p.getGameProfile().getName()).rating);
        out.putLongArray("fee", c().leagueFee.clone());
        out.putIntArray("minRating", c().leagueMinRating.clone());
        out.putIntArray("aiPts", c().leagueAiPoints.clone());
        out.putInt("pvpPts", c().leaguePvpPoints);
        out.putInt("maxWins", c().leagueMaxWinsPerDay);
        out.putIntArray("aiMin", c().leagueAiMinLevel.clone());
        int[] cap = new int[DIVISIONS];
        for (int i = 0; i < DIVISIONS; i++) cap[i] = aiCap(i);
        out.putIntArray("aiCap", cap);
        long[] pm = new long[c().leaguePrizeMult.length];
        for (int i = 0; i < pm.length; i++) pm[i] = Math.round(c().leaguePrizeMult[i] * 100);
        out.putLongArray("prizeMult", pm);
        out.putIntArray("rep", c().leagueRep.clone());
        out.putInt("repDiv", c().leagueRepDivision);
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putInt("myRep", repBonus(s, p.getUUID()));
        boolean in = entered(d, wk);
        out.putBoolean("in", in);
        if (in) {
            int div = d.getInt("div");
            out.putInt("div", div);
            out.putInt("pts", d.getInt("pts"));
            out.putInt("wins", d.getInt("wins"));
            out.putInt("aiPtsWeek", d.getInt("aiPts"));
            out.putInt("dayWins", d.getLong("dwDay") == day ? d.getInt("dw") : 0);
            // live standings: NPC points so far grow over the week (their final points by the last day)
            double frac = Math.min(1.0, (day - wk * c().leagueWeekDays + 1) / (double) c().leagueWeekDays);
            ListTag l = new ListTag();
            for (Npc n : npcs(s, wk, div)) {
                CompoundTag t = new CompoundTag();
                t.putString("n", n.name());
                t.putInt("p", (int) Math.floor(n.pts() * frac));
                l.add(t);
            }
            Empire.forEachUnlocked(s, ID, (u, od) -> {
                if (!entered(od, wk) || od.getInt("div") != div) return;
                CompoundTag t = new CompoundTag();
                t.putString("n", od.getString("name"));
                t.putInt("p", od.getInt("pts"));
                t.putBoolean("pl", true);
                if (u.equals(p.getUUID())) t.putBoolean("me", true);
                l.add(t);
            });
            out.put("table", l);
        }
        if (d.contains("last", Tag.TAG_COMPOUND)) out.put("last", d.getCompound("last").copy());
        out.putInt("medals", d.getInt("medals"));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"enter".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.leagues.name";
        if (!c().leagueEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        int div = a.getInt("div");
        if (div < 0 || div >= DIVISIONS) return;
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long wk = week(today(s));
        if (entered(d, wk)) {
            PhoneApps.notice(p, "error", title, "tcgshop.league.err.entered");
            return;
        }
        if (d.contains("week") && d.getLong("week") < wk && !d.getBoolean("done")) settleNow(s); // last week still open: close it first
        int rating = League.get(s).entry(p.getUUID(), p.getGameProfile().getName()).rating;
        if (rating < c().leagueMinRating[div]) {
            PhoneApps.notice(p, "error", title, "tcgshop.league.err.rating", c().leagueMinRating[div]);
            return;
        }
        long fee = c().leagueFee[div];
        if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, fee) || !EmpireKit.charge(p, fee, title)) return;
        d.putLong("week", wk);
        d.putInt("div", div);
        d.putInt("pts", 0);
        d.putInt("wins", 0);
        d.putInt("aiPts", 0);
        d.putBoolean("done", false);
        d.putString("name", p.getGameProfile().getName());
        d.putLong("fee", fee);
        Empire.dirty(s);
        PhoneApps.notice(p, "success", title, "tcgshop.league.entered", PhoneApps.KEY_ARG + "tcgshop.league.div." + div, PriceService.format(fee), wk + 1);
        p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 1f, 1.4f);
        TcgShop.LOGGER.info("[leagues] {} entered division {} of week {} for {}", p.getGameProfile().getName(), div, wk, fee);
        Empire.send(p);
    }

    // ---------------------------------------------------------------- points

    /** Most points house wins can add in one week of that division. */
    static int aiCap(int div) {
        return (int) Math.round(c().leagueNpcMean[Math.max(0, Math.min(DIVISIONS - 1, div))] * c().leagueAiPointsCap);
    }

    /** PtcgDuels listener: League wins of entered players score points. */
    public static void onMatch(PtcgDuels.MatchEnd e) {
        if (e.hooked() || !e.ranked() || e.winnerSeat() < 0 || !c().leagueEnabled) return;
        UUID winner = e.players()[e.winnerSeat()];
        if (winner == null) return; // the house won
        MinecraftServer s = e.server();
        if (!Empire.unlocked(s, winner, ID)) return;
        CompoundTag d = Empire.data(s, winner, ID);
        long day = today(s), wk = week(day);
        if (!entered(d, wk)) return;
        int pts;
        UUID opp = null;
        ServerPlayer wp = s.getPlayerList().getPlayer(winner);
        String title = "tcgshop.empire.sys.leagues.name";
        boolean ai = e.ai();
        if (ai) {
            int div = Math.max(0, Math.min(DIVISIONS - 1, d.getInt("div")));
            int lv = Math.max(0, Math.min(3, e.level()));
            if (lv < c().leagueAiMinLevel[div]) { // too easy for this division
                if (wp != null) PhoneApps.notice(wp, "info", title, "tcgshop.league.ai_level", PhoneApps.KEY_ARG + "tcgshop.league.div." + div,
                        PhoneApps.KEY_ARG + "tcgshop.league.lv." + Math.min(4, c().leagueAiMinLevel[div]));
                return;
            }
            int room = aiCap(div) - d.getInt("aiPts");
            if (room <= 0) {
                if (wp != null) PhoneApps.notice(wp, "info", title, "tcgshop.league.ai_cap", aiCap(div));
                return;
            }
            pts = Math.min(room, c().leagueAiPoints[lv]);
        } else {
            if (e.turns() < PtcgDuels.PVP_HOUSE_BONUS_MIN_TURNS || e.minutes() < PtcgDuels.PVP_HOUSE_BONUS_MIN_MINUTES) return;
            opp = e.players()[1 - e.winnerSeat()];
            if (d.getLong("odDay") != day) {
                d.putLong("odDay", day);
                d.put("od", new ListTag());
            }
            ListTag od = d.getList("od", Tag.TAG_LONG_ARRAY);
            for (int i = 0; i < od.size(); i++) {
                long[] u = ((LongArrayTag) od.get(i)).getAsLongArray();
                if (opp != null && u.length == 2 && u[0] == opp.getMostSignificantBits() && u[1] == opp.getLeastSignificantBits()) return;
            }
            pts = c().leaguePvpPoints;
        }
        if (d.getLong("dwDay") != day) {
            d.putLong("dwDay", day);
            d.putInt("dw", 0);
        }
        if (d.getInt("dw") >= c().leagueMaxWinsPerDay) {
            if (wp != null) PhoneApps.notice(wp, "info", title, "tcgshop.league.day_limit", c().leagueMaxWinsPerDay);
            return;
        }
        if (opp != null) {
            ListTag od = d.getList("od", Tag.TAG_LONG_ARRAY);
            od.add(new LongArrayTag(new long[]{opp.getMostSignificantBits(), opp.getLeastSignificantBits()}));
            d.put("od", od);
        }
        d.putInt("dw", d.getInt("dw") + 1);
        d.putInt("pts", d.getInt("pts") + pts);
        if (ai) d.putInt("aiPts", d.getInt("aiPts") + pts);
        d.putInt("wins", d.getInt("wins") + 1);
        Empire.dirty(s);
        if (wp != null) PhoneApps.notice(wp, "success", title, "tcgshop.league.scored", pts, d.getInt("pts"));
    }

    // ---------------------------------------------------------------- end of the week

    public static void process(MinecraftServer s) {
        settleNow(s);
    }

    /** Closes every entry of a week that is over (each division's players are ranked together). */
    static void settleNow(MinecraftServer s) {
        long wk = week(today(s));
        Map<String, List<UUID>> groups = new HashMap<>();
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            if (!d.contains("week") || d.getBoolean("done") || d.getLong("week") >= wk) return;
            groups.computeIfAbsent(d.getLong("week") + "|" + d.getInt("div"), k -> new ArrayList<>()).add(u);
        });
        for (Map.Entry<String, List<UUID>> g : groups.entrySet()) {
            String[] k = g.getKey().split("\\|");
            settle(s, Long.parseLong(k[0]), Integer.parseInt(k[1]), g.getValue());
        }
    }

    private static void settle(MinecraftServer s, long week, int div, List<UUID> players) {
        record Row(@Nullable UUID player, String name, int pts) {}
        List<Row> rows = new ArrayList<>();
        for (Npc n : npcs(s, week, Math.max(0, Math.min(DIVISIONS - 1, div)))) rows.add(new Row(null, n.name(), n.pts()));
        for (UUID u : players) {
            CompoundTag d = Empire.data(s, u, ID);
            rows.add(new Row(u, d.getString("name"), d.getInt("pts")));
        }
        rows.sort((a, b) -> a.pts() != b.pts() ? Integer.compare(b.pts(), a.pts()) : Integer.compare(a.player() == null ? 1 : 0, b.player() == null ? 1 : 0));
        String title = "tcgshop.empire.sys.leagues.name";
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (r.player() == null) continue;
            int place = i + 1;
            CompoundTag d = Empire.data(s, r.player(), ID);
            long fee = d.getLong("fee");
            double mult = i < c().leaguePrizeMult.length ? c().leaguePrizeMult[i] : 0;
            long prize = EmpireKit.mul(fee, mult);
            int rep = i < c().leagueRep.length && c().leagueRep[i] > 0 ? c().leagueRep[i] + c().leagueRepDivision * div : 0;
            d.putBoolean("done", true);
            d.putLong("repWeek", week + 1);
            d.putInt("rep", rep);
            CompoundTag last = new CompoundTag();
            last.putLong("week", week);
            last.putInt("div", div);
            last.putInt("place", place);
            last.putInt("field", rows.size());
            last.putInt("pts", r.pts());
            last.putLong("prize", prize);
            last.putInt("rep", rep);
            d.put("last", last);
            if (place == 1) {
                d.putInt("medals", d.getInt("medals") + 1);
                CompoundTag eng = new CompoundTag();
                eng.putInt("div", div);
                eng.putLong("week", week);
                eng.putString("name", r.name());
                CompeteHub.give(s, r.player(), CompeteItems.engraved(CompeteItems.LEAGUE_MEDAL, eng));
            }
            Empire.dirty(s);
            CompeteHub.payout(s, r.player(), prize, title, prize > 0 ? "tcgshop.league.result_prize" : "tcgshop.league.result",
                    PhoneApps.KEY_ARG + "tcgshop.league.div." + div, week + 1, place, rows.size(), r.pts(), PriceService.format(prize), rep);
            TcgShop.LOGGER.info("[leagues] week {} division {}: {} placed {}/{} with {} points, prize {}", week, div, r.name(), place, rows.size(), r.pts(), prize);
        }
    }
}
