package dev.tcgshop.duel.quests;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.duel.League;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.BoosterBox;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 1.8.0 (Phase 4, item 18) "more reasons to play TCG": daily and weekly duel quests, the first-win-of-the-day pack, the
 * monthly ranked season reward (by League rank after your last League match of the season, paid on your next login),
 * the 30-tier free duel pass (XP from matches and quests; CobbleDollars, sealed packs and Cosmetics.grant rewards) and
 * the Dex bonus (cards you own of the Pokémon in your Cobblemon party give extra pass XP). Everything is driven by
 * PtcgDuels match ends; the rules are in {@link QuestDefs}, the save in {@link QuestState}.
 */
public final class DuelQuests {
    private DuelQuests() {}

    private static final Map<UUID, Long> LAST_SYNC = new HashMap<>();
    /** 1.8.0: Dex bonus cache: player -> {computed at ms, matching species}. */
    private static final Map<UUID, long[]> DEX_CACHE = new HashMap<>();
    @Nullable private static List<String> soldSets;

    public static void register() {
        Net.INSTANCE.c2s(QuestPayloads.Act.ID, QuestPayloads.Act.CODEC);
        Net.INSTANCE.s2c(QuestPayloads.Sync.ID, QuestPayloads.Sync.CODEC);
        Net.INSTANCE.receive(QuestPayloads.Act.ID, (p, player) -> player.server.execute(() -> act(player, p.data())));
        PtcgDuels.addListener(DuelQuests::onMatch);
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> login(p)));
        PlayerEvents.LEAVE.register(p -> { LAST_SYNC.remove(p.getUUID()); DEX_CACHE.remove(p.getUUID()); });
        ServerEvents.STOPPED.register(s -> { LAST_SYNC.clear(); DEX_CACHE.clear(); soldSets = null; });
    }

    // ------------------------------------------------------------------ day / week / season roll-over

    /** 1.8.0: resets the quest slots of a new day / week and the pass of a new season. Returns true if the pass was reset. */
    static boolean roll(QuestState.P d, long day) {
        if (d.day != day) { d.day = day; java.util.Arrays.fill(d.daily, 0); d.dailyDone = 0; }
        long week = QuestDefs.weekOf(day);
        if (d.week != week) { d.week = week; java.util.Arrays.fill(d.weekly, 0); d.weeklyDone = 0; }
        if (d.easyDay != day) { d.easyDay = day; d.easyCount = 0; }
        if (d.pvpDay != day) { d.pvpDay = day; d.pvpOpps.clear(); } // 1.8.0: PvP matches per opponent per day
        int season = QuestDefs.seasonOf(day);
        if (d.passSeason != season) {
            boolean had = d.passSeason >= 0;
            d.passSeason = season;
            d.passXp = 0;
            d.passTier = 0;
            return had;
        }
        return false;
    }

    private static void login(ServerPlayer p) {
        QuestState st = QuestState.get(p.server);
        QuestState.P d = st.player(p.getUUID());
        long day = QuestDefs.today();
        if (roll(d, day)) p.displayClientMessage(Component.translatable("tcgshop.quests.season_new", QuestDefs.seasonName(QuestDefs.seasonOf(day)))
                .withStyle(ChatFormatting.AQUA), false);
        settleSeason(p, d, QuestDefs.seasonOf(day));
        st.setDirty();
    }

    /** 1.8.0: pays the reward of a finished season the player had League matches in (once). */
    private static void settleSeason(ServerPlayer p, QuestState.P d, int current) {
        if (d.rankSeason < 0 || d.rankSeason >= current) return;
        int season = d.rankSeason;
        if (d.paidSeason < season) {
            d.paidSeason = season;
            Component rankName = Component.translatable("tcgshop.league.rank." + Math.max(0, Math.min(5, d.rank)));
            // 1.8.0 anti-abuse: enough counted League matches, against enough different opponents (League AI wins count as one each)
            if (d.rankedPlayed >= QuestDefs.SEASON_MIN_MATCHES && seasonOpponents(d) >= QuestDefs.SEASON_MIN_OPPONENTS) {
                long money = QuestDefs.seasonMoney(d.rank);
                int packs = QuestDefs.seasonPacks(d.rank);
                pay(p, money);
                for (int i = 0; i < packs; i++) givePack(p);
                p.displayClientMessage(Component.literal("✦ ").withStyle(ChatFormatting.GOLD).append(Component.translatable("tcgshop.quests.season_paid",
                        QuestDefs.seasonName(season), rankName, PriceService.format(money), packs).withStyle(ChatFormatting.GOLD)), false);
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.1f);
            } else {
                p.displayClientMessage(Component.translatable("tcgshop.quests.season_none_opps", QuestDefs.seasonName(season), QuestDefs.SEASON_MIN_MATCHES,
                        QuestDefs.SEASON_MIN_OPPONENTS).withStyle(ChatFormatting.GRAY), false);
            }
        }
        d.rankSeason = -1;
        d.rankedPlayed = 0;
        d.seasonOpps.clear();
        d.seasonAiWins = 0;
    }

    /** 1.8.0: different League opponents of the season so far (each counted League win against the AI counts as one). */
    static int seasonOpponents(QuestState.P d) {
        return d.seasonOpps.size() + d.seasonAiWins;
    }

    // ------------------------------------------------------------------ match end

    private static void onMatch(PtcgDuels.MatchEnd e) {
        MinecraftServer server = e.server();
        if (server == null) return;
        for (int seat = 0; seat < 2; seat++) {
            UUID u = e.players()[seat];
            if (u == null) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(u);
            if (p == null) continue; // 1.8.0: offline players (disconnect losses) earn nothing
            try {
                onMatch(p, e, seat);
            } catch (RuntimeException ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Duel quests failed for {}: {}", p.getName().getString(), ex.toString());
            }
        }
    }

    private static void onMatch(ServerPlayer p, PtcgDuels.MatchEnd e, int seat) {
        QuestState st = QuestState.get(p.server);
        QuestState.P d = st.player(p.getUUID());
        long day = QuestDefs.today();
        int season = QuestDefs.seasonOf(day);
        roll(d, day);
        settleSeason(p, d, season);
        st.setDirty();
        // ranked snapshot: the League rating only changes in League matches, so the rank after the last one is the season-end rank
        // (the rating only moves in matches: 1.8.0 challenge points are kept apart in League.Entry.challengePoints)
        if (e.ranked() && e.winnerSeat() >= 0) {
            League.Entry le = League.get(p.server).entry(p.getUUID(), p.getName().getString());
            if (d.rankSeason != season) { d.rankSeason = season; d.rankedPlayed = 0; d.seasonOpps.clear(); d.seasonAiWins = 0; }
            d.rank = League.rank(le.rating);
        }
        UUID opp = e.ai() ? null : e.players()[1 - seat];
        int vsOpp = 0;
        if (opp != null) for (UUID o : d.pvpOpps) if (o.equals(opp)) vsOpp++;
        String why = QuestDefs.refuse(e.winnerSeat(), seat, e.turns(), e.minutes(), e.ai(), e.ranked(), e.level(), d.easyCount, vsOpp);
        if (why != null) {
            if (!why.equals("tcgshop.quests.no_result")) {
                Object[] args = switch (why) {
                    case "tcgshop.quests.easy_cap" -> new Object[]{QuestDefs.EASY_DAILY};
                    case "tcgshop.quests.pvp_opponent" -> new Object[]{QuestDefs.PVP_PER_OPPONENT};
                    case "tcgshop.quests.loss_short", "tcgshop.quests.pvp_short" -> new Object[]{QuestDefs.LOSS_MIN_TURNS, QuestDefs.LOSS_MIN_MINUTES};
                    default -> new Object[]{QuestDefs.MIN_TURNS};
                };
                p.displayClientMessage(Component.translatable(why, args).withStyle(ChatFormatting.GRAY), false);
            }
            return;
        }
        boolean won = e.winnerSeat() == seat;
        // 1.8.0 anti-abuse counters (only matches that count)
        if (QuestDefs.casualCapped(e.ai(), e.ranked(), e.level())) d.easyCount++;
        if (opp != null) { d.pvpOpps.add(opp); vsOpp++; }
        if (e.ranked()) {
            d.rankedPlayed++;
            if (opp != null) d.seasonOpps.add(opp);
            else if (won) d.seasonAiWins++;
        }
        List<String> types = e.typesOf(seat); // 1.8.0: both seats' deck types (PvP)
        QuestDefs.MatchView v = new QuestDefs.MatchView(won, e.ai(), e.ranked(), e.level(), e.turns(), e.format(), types, e.prizesOf(seat));
        int xp = QuestDefs.matchXp(v);
        int dex = won ? dexSpecies(p) : 0; // 1.8.0 anti-abuse: the Dex bonus only on wins
        int dexXp = Math.min(dex, QuestDefs.DEX_MAX) * QuestDefs.DEX_XP;
        xp += dexXp;
        // quests
        xp += advance(p, QuestDefs.daily(day), d.daily, true, d, v);
        xp += advance(p, QuestDefs.weekly(QuestDefs.weekOf(day)), d.weekly, false, d, v);
        // first win of the day (1.8.0: AI wins at Normal+ or League PvP wins past the house-bonus rules)
        if (d.firstWinDay != day && QuestDefs.firstWinEligible(won, e.ai(), e.ranked(), e.level(), e.turns(), e.minutes(), vsOpp)) {
            d.firstWinDay = day;
            ItemStack pack = givePack(p);
            p.displayClientMessage(Component.literal("★ ").withStyle(ChatFormatting.YELLOW).append(Component.translatable("tcgshop.quests.first_win",
                    pack.isEmpty() ? Component.literal("?") : pack.getHoverName()).withStyle(ChatFormatting.YELLOW)), false);
        }
        Component line = Component.translatable("tcgshop.quests.xp", xp).withStyle(ChatFormatting.AQUA);
        if (dexXp > 0) line = line.copy().append(Component.translatable("tcgshop.quests.xp_dex", dexXp, dex).withStyle(ChatFormatting.DARK_AQUA));
        p.displayClientMessage(line, false);
        addXp(p, d, xp);
        st.setDirty();
        sync(p, true);
    }

    /** 1.8.0: adds one match to the quest slots; pays the CobbleDollars of finished quests and returns their pass XP. */
    private static int advance(ServerPlayer p, List<QuestDefs.Quest> quests, int[] prog, boolean daily, QuestState.P d, QuestDefs.MatchView v) {
        int xp = 0;
        for (int i = 0; i < quests.size() && i < prog.length; i++) {
            int bit = 1 << i;
            if (((daily ? d.dailyDone : d.weeklyDone) & bit) != 0) continue;
            QuestDefs.Quest q = quests.get(i);
            int add = QuestDefs.progress(q, v);
            if (add <= 0) continue;
            prog[i] = Math.min(q.target(), prog[i] + add);
            if (prog[i] < q.target()) continue;
            if (daily) d.dailyDone |= bit;
            else d.weeklyDone |= bit;
            pay(p, q.money());
            xp += q.xp();
            p.displayClientMessage(Component.literal("✔ ").withStyle(ChatFormatting.GREEN).append(Component.translatable("tcgshop.quests.done",
                    describe(q), q.xp(), PriceService.format(q.money())).withStyle(ChatFormatting.GREEN)), false);
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.5f);
        }
        return xp;
    }

    /** 1.8.0: the quest text (also built on the client from the same keys). */
    public static Component describe(QuestDefs.Quest q) {
        return Component.translatable("tcgshop.quests.k." + q.key(), q.target(), argName(q));
    }

    public static Component argName(QuestDefs.Quest q) {
        return switch (q.kind()) {
            case WIN_TYPE -> Component.translatable("tcgshop.quests.type." + q.arg());
            case WIN_LEVEL -> Component.translatable("tcgshop.quests.level." + q.arg());
            case WIN_FORMAT -> Component.translatable("tcgshop.quests.format." + q.arg());
            default -> Component.literal(q.arg());
        };
    }

    // ------------------------------------------------------------------ duel pass

    private static void addXp(ServerPlayer p, QuestState.P d, int xp) {
        if (xp <= 0) return;
        d.passXp += xp;
        int reached = QuestDefs.tierFor(d.passXp);
        while (d.passTier < reached) {
            d.passTier++;
            payTier(p, d, d.passTier);
        }
    }

    private static void payTier(ServerPlayer p, QuestState.P d, int tier) {
        QuestDefs.Reward r = QuestDefs.reward(tier);
        Component what;
        switch (r.kind()) {
            case MONEY -> {
                pay(p, r.money());
                what = Component.literal(PriceService.format(r.money()));
            }
            case COSMETIC -> {
                // 1.8.0: grant() is false when already owned (an earlier season) or unknown: a pack instead
                if (Cosmetics.grant(p, r.cosmetic())) {
                    d.cosmetics.add(r.cosmetic());
                    what = Component.translatable("tcgshop.quests.reward_cos");
                } else {
                    ItemStack pk = givePack(p);
                    what = pk.isEmpty() ? Component.literal("?") : pk.getHoverName();
                }
            }
            default -> {
                ItemStack pk = givePack(p);
                what = pk.isEmpty() ? Component.literal("?") : pk.getHoverName();
            }
        }
        p.displayClientMessage(Component.literal("⬆ ").withStyle(ChatFormatting.LIGHT_PURPLE).append(Component.translatable("tcgshop.quests.tier_up",
                tier, QuestDefs.MAX_TIER, what).withStyle(ChatFormatting.LIGHT_PURPLE)), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    // ------------------------------------------------------------------ rewards

    private static void pay(ServerPlayer p, long amount) {
        if (amount > 0 && CobbleDollarsBridge.isAvailable()) CobbleDollarsBridge.add(p, amount);
    }

    /** 1.8.0: sets that sell booster boxes today (the "sold" sets the shops stock). */
    private static List<String> soldSets() {
        if (soldSets == null) {
            List<String> l = new ArrayList<>();
            for (CardCatalog.SetInfo s : CardCatalog.sets())
                if (BoosterBox.sold(s.id()) && CardCatalog.isObtainable(s.id())) l.add(s.id());
            soldSets = l;
        }
        return soldSets;
    }

    /** 1.8.0: one sealed pack of a random sold set, into the inventory (dropped if full). Returns a copy of it (empty if none). */
    static ItemStack givePack(ServerPlayer p) {
        List<String> sets = soldSets();
        if (sets.isEmpty()) return ItemStack.EMPTY;
        RandomSource r = p.getRandom();
        Item sealed = BoosterBox.sealedFor(sets.get(r.nextInt(sets.size())));
        if (sealed == null) return ItemStack.EMPTY;
        ItemStack st = new ItemStack(sealed);
        ItemStack shown = st.copy();
        p.getInventory().placeItemBackInInventory(st);
        return shown;
    }

    // ------------------------------------------------------------------ Dex bonus

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** 1.8.0: how many distinct species in the Cobblemon party you own at least one card of (cached for a minute). */
    public static int dexSpecies(ServerPlayer p) {
        long now = System.currentTimeMillis();
        long[] c = DEX_CACHE.get(p.getUUID());
        if (c != null && now - c[0] < 60_000) return (int) c[1];
        Set<String> party = new HashSet<>();
        for (CobblemonParty.Mon m : CobblemonParty.list(p)) party.add(norm(m.species()));
        party.remove("");
        int n = 0;
        if (!party.isEmpty()) {
            Set<String> owned = new HashSet<>();
            try {
                CollectionService.forEachOwned(p, st -> {
                    String sp = Titles.speciesOf(st);
                    if (sp != null) owned.add(norm(sp));
                });
            } catch (RuntimeException ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("Dex bonus: could not read the collection: {}", ex.toString());
            }
            for (String s : party) if (owned.contains(s)) n++;
        }
        DEX_CACHE.put(p.getUUID(), new long[]{now, n});
        return n;
    }

    // ------------------------------------------------------------------ panel

    private static void act(ServerPlayer p, CompoundTag d) {
        if ("sync".equals(d.getString("a"))) sync(p, false);
    }

    /** 1.8.0: sends the Quests tab data (rate-limited to once a second unless forced). */
    public static void sync(ServerPlayer p, boolean force) {
        if (!Net.INSTANCE.canSend(p, QuestPayloads.Sync.ID)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_SYNC.get(p.getUUID());
        if (!force && last != null && now - last < 1000) return;
        LAST_SYNC.put(p.getUUID(), now);
        Net.INSTANCE.send(p, new QuestPayloads.Sync(data(p)));
    }

    private static CompoundTag data(ServerPlayer p) {
        QuestState st = QuestState.get(p.server);
        QuestState.P d = st.player(p.getUUID());
        long day = QuestDefs.today();
        if (roll(d, day)) st.setDirty();
        int season = QuestDefs.seasonOf(day);
        CompoundTag o = new CompoundTag();
        o.putString("season", QuestDefs.seasonName(season));
        o.putInt("seasonDays", QuestDefs.seasonDaysLeft(day));
        o.putInt("weekDays", 7 - Math.floorMod(day + 3, 7));
        o.put("daily", quests(QuestDefs.daily(day), d.daily, d.dailyDone));
        o.put("weekly", quests(QuestDefs.weekly(QuestDefs.weekOf(day)), d.weekly, d.weeklyDone));
        o.putBoolean("firstWin", d.firstWinDay == day);
        o.putInt("easy", d.easyCount);
        o.putInt("easyCap", QuestDefs.EASY_DAILY);
        // pass
        o.putInt("xp", d.passXp);
        o.putInt("tier", d.passTier);
        o.putInt("maxTier", QuestDefs.MAX_TIER);
        o.putInt("tierFrom", QuestDefs.cumulative(d.passTier));
        o.putInt("tierTo", QuestDefs.cumulative(Math.min(QuestDefs.MAX_TIER, d.passTier + 1)));
        ListTag next = new ListTag();
        for (int t = d.passTier + 1; t <= Math.min(QuestDefs.MAX_TIER, d.passTier + 3); t++) {
            QuestDefs.Reward r = QuestDefs.reward(t);
            CompoundTag c = new CompoundTag();
            c.putInt("t", t);
            c.putString("k", r.kind().name().toLowerCase(Locale.ROOT));
            c.putLong("m", r.money());
            next.add(c);
        }
        o.put("next", next);
        // season reward preview (current League rank)
        League.Entry le = League.get(p.server).entry(p.getUUID(), p.getName().getString());
        int rank = League.rank(le.rating);
        o.putInt("rank", rank);
        o.putLong("rankMoney", QuestDefs.seasonMoney(rank));
        o.putInt("rankPacks", QuestDefs.seasonPacks(rank));
        o.putInt("ranked", d.rankSeason == season ? d.rankedPlayed : 0);
        o.putInt("rankedMin", QuestDefs.SEASON_MIN_MATCHES);
        o.putInt("rankedOpps", d.rankSeason == season ? seasonOpponents(d) : 0); // 1.8.0
        o.putInt("rankedOppsMin", QuestDefs.SEASON_MIN_OPPONENTS);
        int dex = dexSpecies(p);
        o.putInt("dex", dex);
        o.putInt("dexXp", Math.min(dex, QuestDefs.DEX_MAX) * QuestDefs.DEX_XP);
        return o;
    }

    private static ListTag quests(List<QuestDefs.Quest> qs, int[] prog, int done) {
        ListTag l = new ListTag();
        for (int i = 0; i < qs.size(); i++) {
            QuestDefs.Quest q = qs.get(i);
            CompoundTag c = new CompoundTag();
            c.putString("k", q.key());
            c.putString("arg", q.arg());
            c.putInt("target", q.target());
            c.putInt("prog", i < prog.length ? prog[i] : 0);
            c.putBoolean("done", (done & (1 << i)) != 0);
            c.putInt("xp", q.xp());
            c.putLong("money", q.money());
            l.add(c);
        }
        return l;
    }
}
