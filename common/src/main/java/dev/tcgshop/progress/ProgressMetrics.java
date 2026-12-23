package dev.tcgshop.progress;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.CardCollection;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.onboarding.Onboarding;
import dev.tcgshop.shop.ShopMissions;
import dev.tcgshop.shop.ShopZones;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.ToLongFunction;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.2.0: the metrics objectives compare against their target, all read from existing systems (no new counters).
 * Named metrics live in a registry; three prefixes are resolved dynamically: "adv:&lt;advancement id&gt;" (1 if done),
 * "flag:&lt;flag&gt;" (1 if the player has that {@link Progress} flag), "count:&lt;prefix&gt;" (flags with that prefix).
 * A metric that throws counts as 0 and logs one warning.
 */
public final class ProgressMetrics {
    private static final Map<String, ToLongFunction<ServerPlayer>> REGISTRY = new LinkedHashMap<>();
    private static final Set<String> WARNED = Collections.synchronizedSet(new HashSet<>());
    /** Metric names whose value is CobbleDollars (the HUD formats them as money). */
    public static final Set<String> MONEY = Set.of("balance", "don_race");
    /** Metric names whose value is a shop tier rank (the HUD shows the tier name). */
    public static final Set<String> TIER = Set.of("best_shop_tier");

    private ProgressMetrics() {}

    static {
        register("starter_packs_opened", ProgressMetrics::starterPacks);
        register("packs_opened", p -> collection(p).packsOpened);
        register("has_phone", p -> hasPhone(p) ? 1 : 0);
        register("phone_tier", p -> {
            var e = dev.tcgshop.phone.PhoneState.get(p.server).find(p.getUUID());
            return e == null ? 0 : e.tier;
        });
        register("shops_owned", p -> ShopZones.ownedBy(p.server, p.getUUID()).size());
        register("best_shop_tier", p -> {
            long best = -1;
            for (ShopZones.Zone z : ShopZones.ownedBy(p.server, p.getUUID())) best = Math.max(best, z.tier);
            return best;
        });
        register("shop_missions", p -> {
            long best = 0;
            for (ShopZones.Zone z : ShopZones.ownedBy(p.server, p.getUUID())) best = Math.max(best, ShopMissions.completedCount(z));
            return best;
        });
        register("balance", p -> CobbleDollarsBridge.isAvailable() ? Math.max(0, CobbleDollarsBridge.getBalance(p)) : 0);
        register("unique_cards", p -> collection(p).credited.size());
        register("caught_species", p -> dev.tcgshop.cobblemon.MonProgress.caughtSpecies(p.server, p.getUUID()).size());
        register("league_rating", p -> {
            var e = dev.tcgshop.duel.League.get(p.server).entry(p.getUUID(), null);
            return Math.max(e.rating, e.peak);
        });
        register("ai_wins", p -> dev.tcgshop.duel.League.get(p.server).entry(p.getUUID(), null).aiWins);
        register("duel_wins", p -> dev.tcgshop.duel.League.get(p.server).entry(p.getUUID(), null).wins);
        register("tcg_badges", p -> {
            var g = dev.tcgshop.world.gym.GymState.get(p.server).peek(p.getUUID());
            return g == null ? 0 : g.badges.size();
        });
        register("graded", p -> CardAdvancements.isDone(p, "tcgshop:grade_send") ? 1 : 0);
        register("late_game", p -> dev.tcgshop.lategame.LateGame.reached(p.server, p.getUUID()) ? 1 : 0);
        // 2.2.2: the true end goal - earn more than Don Cobbledome (ranking capital vs his 100 trillion)
        register("don_race", p -> dev.tcgshop.phone.Ranking.donRace(p.server, p.getUUID()));
        for (String region : Progress.REGIONS)
            register("rct_" + region, p -> Progress.count(p.server, p.getUUID(), "rctgym:" + region + ":"));
        register("rct_total", p -> Progress.count(p.server, p.getUUID(), "rctgym:"));
        register("rct_hard", p -> Progress.count(p.server, p.getUUID(), "rcthard:"));
        register("vevent_wins", p -> Progress.count(p.server, p.getUUID(), "vevent:win:"));
        register("vevent_joined", p -> Progress.has(p.server, p.getUUID(), "vevent:join") ? 1 : 0);
        register("objectives_done", p -> Progress.snapshot(p).done());
        // 2.3.0 (story): each region's Elite Four and Champion (compat/rct/HardGyms records the wins), the vanilla endgame
        // (kill statistics, so kills from before 2.3.0 count) and the Title Match
        for (String region : Progress.REGIONS) {
            register("rct_e4_" + region, p -> Progress.count(p.server, p.getUUID(), dev.tcgshop.story.StoryLeague.E4_FLAG + region + ":"));
            register("rct_champ_" + region, p -> Progress.has(p.server, p.getUUID(), dev.tcgshop.story.StoryLeague.CHAMP_FLAG + region) ? 1 : 0);
        }
        register("rct_champions", p -> Progress.count(p.server, p.getUUID(), dev.tcgshop.story.StoryLeague.CHAMP_FLAG));
        register("dragon_kills", p -> p.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED.get(net.minecraft.world.entity.EntityType.ENDER_DRAGON)));
        register("wither_kills", p -> p.getStats().getValue(net.minecraft.stats.Stats.ENTITY_KILLED.get(net.minecraft.world.entity.EntityType.WITHER)));
        register("title_match", p -> Progress.has(p.server, p.getUUID(), dev.tcgshop.story.Story.CHAMPION_FLAG) ? 1 : 0);
    }

    /** Adds (or replaces) a metric. Other systems may register their own; call from mod init. */
    public static void register(String name, ToLongFunction<ServerPlayer> fn) {
        REGISTRY.put(name, fn);
    }

    /** Is this metric known (registered name or a valid dynamic prefix)? */
    public static boolean resolves(String name) {
        if (name == null || name.isEmpty()) return false;
        if (REGISTRY.containsKey(name)) return true;
        return (name.startsWith("adv:") && name.length() > 4 && name.indexOf(':', 4) > 4)
                || (name.startsWith("flag:") && name.length() > 5)
                || (name.startsWith("count:") && name.length() > 6);
    }

    public static Set<String> names() {
        return Collections.unmodifiableSet(REGISTRY.keySet());
    }

    /** Current value of a metric for an online player (0 on any error or unknown name). */
    public static long value(ServerPlayer p, String name) {
        try {
            ToLongFunction<ServerPlayer> fn = REGISTRY.get(name);
            if (fn != null) return fn.applyAsLong(p);
            if (name.startsWith("adv:")) return CardAdvancements.isDone(p, name.substring(4)) ? 1 : 0;
            if (name.startsWith("flag:")) return Progress.has(p.server, p.getUUID(), name.substring(5)) ? 1 : 0;
            if (name.startsWith("count:")) return Progress.count(p.server, p.getUUID(), name.substring(6));
            if (WARNED.add(name)) TcgShop.LOGGER.warn("2.2.0 progress: unknown metric '{}' (counts as 0)", name);
        } catch (RuntimeException | LinkageError e) {
            if (WARNED.add(name)) TcgShop.LOGGER.warn("2.2.0 progress: metric '{}' failed (counts as 0)", name, e);
        }
        return 0;
    }

    // ------------------------------------------------------------------ helpers

    private static CardCollection collection(ServerPlayer p) {
        return CollectionService.playerData(p);
    }

    /** At least one pack opened (the collection counter), or the starter kit received and its first-pack money settled. */
    private static long starterPacks(ServerPlayer p) {
        long opened = collection(p).packsOpened;
        if (opened > 0) return opened;
        var tags = p.getTags();
        return tags.contains(Onboarding.STARTER_TAG) && !tags.contains(Onboarding.START_MONEY_TAG) && collection(p).totalObtained > 0 ? 1 : 0;
    }

    /** TCG Phone or Basic Phone anywhere in the inventory (main, hotbar, armor, offhand). */
    public static boolean hasPhone(ServerPlayer p) {
        return p.getInventory().hasAnyMatching(st -> st.is(TcgItems.TCG_PHONE) || st.is(TcgItems.BASIC_PHONE));
    }

    /** Evaluates an objective condition ("" = always true): "mod:&lt;id&gt;", "feature:hardmode", "feature:vevents", "feature:story" (2.3.0), "!x" negates. */
    public static boolean condition(String needs, @org.jetbrains.annotations.Nullable ServerPlayer p) {
        if (needs == null || needs.isEmpty()) return true;
        if (needs.startsWith("!")) return !condition(needs.substring(1), p);
        if (needs.startsWith("mod:")) return Platform.INSTANCE.isModLoaded(needs.substring(4));
        return switch (needs) {
            // 2.2.0: hard mode objectives also stay visible for a player who already beat hard leaders (mode turned off later)
            case "feature:hardmode" -> Progress.hardModeActive() || (p != null && Progress.count(p.server, p.getUUID(), "rcthard:") > 0);
            case "feature:vevents" -> Progress.villageEventsActive();
            // 2.3.0: story objectives (the finale) only for players with the story on (or already crowned)
            case "feature:story" -> p == null ? dev.tcgshop.story.Story.enabled()
                    : dev.tcgshop.story.Story.enabled() && (dev.tcgshop.story.Story.mode(p.server, p.getUUID()) == dev.tcgshop.story.StoryLogic.ON
                    || Progress.has(p.server, p.getUUID(), dev.tcgshop.story.Story.CHAMPION_FLAG));
            default -> true;
        };
    }
}
