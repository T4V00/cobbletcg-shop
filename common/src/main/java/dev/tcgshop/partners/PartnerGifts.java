package dev.tcgshop.partners;

import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.compat.rct.RctGyms;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * 2.3.0 (bond): partner gifts. Now and then a partner mails the player one card of a Pokemon they use (partners.json
 * "mons"), and once, at high bond, a gym leader sends their COBBLEVERSE badge (partners.json "badge"):
 * <ul>
 *   <li>a roll every {@code giftEveryDays} in-game days (one shared timer per player, {@link #TIMER} in
 *       CallState.Entry#reactDay, so switching partners cannot farm gifts), won with {@code giftChance};</li>
 *   <li>the sender: the active partner at bond {@code giftMinBond}+, or with {@code giftFormerShare} a former partner at that
 *       bond (rotating like the former partner texts); formers only ever send on that share;</li>
 *   <li>the card ({@link #pickCard}): below max bond one priced at most {@code giftMaxCd}, cheaper ones likelier
 *       (weight 1/sqrt(price + 100)); at bond 100 one worth {@code giftTopMinCd} up to {@code giftTopMaxCd}, also cheaper ones
 *       likelier (2.3.0 balance: no 10M jackpot every few days), else a cheapest-first pick of their {@code giftTopCount}
 *       most valuable cards;</li>
 *   <li>the badge: at bond {@code giftBadgeBond}+ a gift is the badge instead with {@code giftBadgeChance}, once per partner
 *       (claim key {@link #badgeKey} in CallState.Entry#claimed). COBBLEVERSE badges do not gate progress (RCT level caps
 *       and series follow RCT's defeat records), so {@code giftBadgeNeedsWin} is off by default.</li>
 * </ul>
 * Delivery: the inventory (dropped at the feet when full) and a phone message in the partner's voice (lang
 * {@code tcgshop.pline.<id>.gift_card.1} with %1$s = the card's name, {@code gift_badge.1} without args; generic
 * {@link #GENERIC_PREFIX} lines otherwise). The pure rules are public for the selftest.
 */
public final class PartnerGifts {
    private PartnerGifts() {}

    /** Line topics (not PartnerLines.TOPICS: gift_badge only exists for partners with a badge). */
    public static final String GIFT_CARD = "gift_card", GIFT_BADGE = "gift_badge";
    public static final List<String> TOPICS = List.of(GIFT_CARD, GIFT_BADGE);
    /** Highest %n$s of each topic. */
    public static final Map<String, Integer> MAX_ARG = Map.of(GIFT_CARD, 1, GIFT_BADGE, 0);
    /** Generic lines (same args, the badge's name as %1$s) for partners without their own. */
    public static final String GENERIC_PREFIX = "tcgshop.pgift.generic.";
    /** Key of the player-wide gift timer in CallState.Entry#reactDay (the day of the last roll). */
    public static final String TIMER = "gift:*";

    // ------------------------------------------------------------------ pure rules (selftest)

    /** Claim key of a partner's badge gift (never given twice). */
    public static String badgeKey(String partner) {
        return partner + ":badge";
    }

    /** The badge can come with this gift: the partner has one, bond high enough, not given yet. */
    public static boolean badgeDue(@Nullable Partners.Partner pt, int bond, Set<String> claimed, int minBond) {
        return pt != null && !pt.badge().isEmpty() && bond >= minBond && !claimed.contains(badgeKey(pt.id()));
    }

    /**
     * Who sends a gift (null = nobody): the active partner when bonded enough, unless {@code roll} &lt; formerShare and a
     * former partner (bond &gt;= minBond, known, not active; rotating by turn) exists; without an eligible active partner
     * only that share sends.
     */
    public static @Nullable String sender(@Nullable String active, Map<String, Integer> bond, int minBond, double roll, double formerShare,
                                          long turn, Predicate<String> known) {
        String act = active == null ? "" : active;
        boolean activeOk = !act.isEmpty() && known.test(act) && bond.getOrDefault(act, 0) >= Math.max(1, minBond);
        Map<String, Integer> eligible = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : bond.entrySet())
            if (e.getValue() != null && e.getValue() >= Math.max(1, minBond)) eligible.put(e.getKey(), e.getValue());
        String former = PartnerReactions.former(eligible, act, turn, known);
        if (former != null && roll < formerShare) return former;
        return activeOk ? act : null;
    }

    /**
     * The card to send (index into prices, -1 = none): below max bond a card priced 1..maxCd, weighted 1/sqrt(price + 100)
     * (cheaper = likelier). 2.3.0 (balance): at max bond a card worth topMinCd..topMaxCd, weighted the same way; when none
     * fits, their topCount most valuable cards: those up to topMaxCd weighted the same way, or the cheapest of them if all
     * are above topMaxCd. roll in [0, 1).
     */
    public static int pickCard(long[] prices, boolean maxBond, long maxCd, long topMinCd, long topMaxCd, int topCount, double roll) {
        double r = Double.isNaN(roll) ? 0 : Math.max(0, Math.min(0.999999, roll));
        List<Integer> pool = new ArrayList<>();
        if (!maxBond) {
            for (int i = 0; i < prices.length; i++) if (prices[i] > 0 && prices[i] <= maxCd) pool.add(i);
            return weighted(prices, pool, r);
        }
        long cap = Math.max(topMinCd, topMaxCd);
        for (int i = 0; i < prices.length; i++) if (prices[i] >= topMinCd && prices[i] <= cap) pool.add(i);
        if (!pool.isEmpty()) return weighted(prices, pool, r);
        List<Integer> top = new ArrayList<>();
        for (int i = 0; i < prices.length; i++) if (prices[i] > 0) top.add(i);
        top.sort((a, b) -> Long.compare(prices[b], prices[a])); // stable: equal prices keep their order
        if (top.size() > Math.max(1, topCount)) top = new ArrayList<>(top.subList(0, Math.max(1, topCount)));
        if (top.isEmpty()) return -1;
        for (int i : top) if (prices[i] <= cap) pool.add(i);
        return pool.isEmpty() ? top.get(top.size() - 1) : weighted(prices, pool, r);
    }

    /** Gift card weight: 1/sqrt(price + 100), cheaper cards likelier. */
    public static double weight(long price) {
        return 1.0 / Math.sqrt(Math.max(0, price) + 100.0);
    }

    /** 2.3.0: one of these indexes (in list order), weighted by {@link #weight}; roll in [0, 1); -1 = an empty list. */
    private static int weighted(long[] prices, List<Integer> idx, double roll) {
        if (idx.isEmpty()) return -1;
        double total = 0;
        for (int i : idx) total += weight(prices[i]);
        double t = roll * total;
        for (int i : idx) {
            t -= weight(prices[i]);
            if (t < 0) return i;
        }
        return idx.get(idx.size() - 1);
    }

    /** The RCT gym leader whose badge this is (null = not one of the 32). */
    public static @Nullable RctGyms.Leader leaderOf(String badge) {
        if (badge == null || badge.isEmpty()) return null;
        for (RctGyms.Leader l : RctGyms.leaders()) if (l.badgeItem().equals(badge)) return l;
        return null;
    }

    /** Lang key of a gift line: the partner's own (v1 partners), else the generic one. */
    public static String lineKey(Partners.Partner pt, String topic, Predicate<String> exists) {
        String own = pt == null ? null : PartnerLines.key(pt.id(), topic, 1);
        return own != null && pt.v1() && exists.test(own) ? own : GENERIC_PREFIX + topic;
    }

    // ------------------------------------------------------------------ server

    /** From the calls scan (PartnerBond.perks, every few seconds per player with a phone): the gift timer and roll. */
    static void periodic(ServerPlayer p, CallState st, CallState.Entry e) {
        CallsConfig c = CallsConfig.INSTANCE;
        if (!c.partnerGifts) return;
        long today = PartnerBond.day(p);
        Long last = e.reactDay.get(TIMER);
        if (last == null || today < last) { // first scan (or the clock went back): the timer starts now, no gift right away
            e.reactDay.put(TIMER, today);
            st.setDirty();
            return;
        }
        if (!Bond.due(last, today, c.giftEveryDays)) return;
        e.reactDay.put(TIMER, today);
        st.setDirty();
        RandomSource r = p.getRandom();
        if (r.nextDouble() >= c.giftChance) return;
        String who = sender(e.partner, e.bond, c.giftMinBond, r.nextDouble(), c.giftFormerShare,
                PartnerReactions.formerTurn(today, c.giftEveryDays), id -> Partners.find(id) != null);
        Partners.Partner pt = who == null ? null : Partners.find(who);
        if (pt == null) return;
        int bond = e.bondOf(pt.id());
        if (badgeDue(pt, bond, e.claimed, c.giftBadgeBond) && r.nextDouble() < c.giftBadgeChance && giveBadge(p, e, pt)) {
            st.setDirty();
            return;
        }
        giveCard(p, pt, bond >= Bond.MAX, r.nextDouble());
    }

    /** Every card item of the partner's Pokemon (registry order, no duplicates; unknown species have none). */
    public static List<Item> cardsOf(Partners.Partner pt) {
        Set<Item> out = new LinkedHashSet<>();
        for (String m : pt.mons()) {
            try {
                out.addAll(dev.tcgshop.cobblemon.MonTrades.cardsOf(m));
            } catch (Throwable t) {
                TcgShop.LOGGER.debug("[partners] no cards for {}: {}", m, t.toString());
            }
        }
        return new ArrayList<>(out);
    }

    /** Sends one card of the partner's Pokemon; returns it (EMPTY = none fit the value rule). */
    static ItemStack giveCard(ServerPlayer p, Partners.Partner pt, boolean maxBond, double roll) {
        List<Item> pool = cardsOf(pt);
        if (pool.isEmpty()) return ItemStack.EMPTY;
        long[] prices = new long[pool.size()];
        for (int i = 0; i < prices.length; i++) prices[i] = Math.max(0, PriceService.priceCd(new ItemStack(pool.get(i))));
        CallsConfig c = CallsConfig.INSTANCE;
        int i = pickCard(prices, maxBond, c.giftMaxCd, c.giftTopMinCd, c.giftTopMaxCd, c.giftTopCount, roll);
        if (i < 0) {
            TcgShop.LOGGER.debug("[partners] no gift card of {} fits (max bond {})", pt.id(), maxBond);
            return ItemStack.EMPTY;
        }
        ItemStack card = new ItemStack(pool.get(i));
        Component name = card.getHoverName(), who = Component.translatable(pt.nameKey());
        give(p, card.copy());
        say(p, pt, GIFT_CARD, maxBond, name);
        Component price = Component.literal(PriceService.format(prices[i])).withStyle(maxBond ? ChatFormatting.GOLD : ChatFormatting.YELLOW);
        p.displayClientMessage(Component.translatable("tcgshop.pgift.card.toast", who, name, price).withStyle(ChatFormatting.LIGHT_PURPLE), true);
        if (maxBond) {
            p.sendSystemMessage(Component.literal("\u2605 ").withStyle(ChatFormatting.GOLD)
                    .append(Component.translatable("tcgshop.pgift.card.big", who, name, price).withStyle(ChatFormatting.GOLD)));
            p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.5f);
        } else {
            p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.8f, 1.3f);
        }
        return card;
    }

    /** The partner's badge, once; false = no such item (mod missing) or the leader is not beaten yet (giftBadgeNeedsWin). */
    static boolean giveBadge(ServerPlayer p, CallState.Entry e, Partners.Partner pt) {
        Item item = badgeItem(pt.badge());
        if (item == null) return false;
        if (CallsConfig.INSTANCE.giftBadgeNeedsWin && !beatLeader(p, pt.badge())) return false;
        e.claimed.add(badgeKey(pt.id()));
        ItemStack st = new ItemStack(item);
        Component name = st.getHoverName();
        give(p, st);
        say(p, pt, GIFT_BADGE, true, name);
        p.sendSystemMessage(Component.literal("\u2605 ").withStyle(ChatFormatting.GOLD)
                .append(Component.translatable("tcgshop.pgift.badge.got", Component.translatable(pt.nameKey()), name).withStyle(ChatFormatting.GOLD)));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.2f);
        return true;
    }

    /** The badge item, or null when the id is not a registered item (CobbleverseBadges not installed). */
    static @Nullable Item badgeItem(String id) {
        ResourceLocation rl = id == null || id.isEmpty() ? null : ResourceLocation.tryParse(id);
        if (rl == null) return null;
        Item it = BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
        return it == null || it == Items.AIR ? null : it;
    }

    /** The player beat the RCT leader of this badge (tcgshop's progress flag or RCT's own defeat record). */
    static boolean beatLeader(ServerPlayer p, String badge) {
        RctGyms.Leader l = leaderOf(badge);
        if (l == null) return false;
        try {
            if (dev.tcgshop.progress.Progress.has(p.server, p.getUUID(), "rctgym:" + l.region() + ":" + l.trainerId())) return true;
            return RctGyms.defeated(p).contains(l.trainerId());
        } catch (Throwable t) {
            return false;
        }
    }

    private static void give(ServerPlayer p, ItemStack st) {
        if (!p.getInventory().add(st)) p.drop(st, false);
    }

    private static void say(ServerPlayer p, Partners.Partner pt, String topic, boolean gold, Component arg) {
        try {
            // 2.3.0 (story phase 3): a variant the player has not heard yet (their own, else the generic family)
            Component body = Dialogue.text(p.server, p.getUUID(), p, pt.v1() ? pt : null, List.of(topic), GENERIC_PREFIX + topic,
                    java.util.Set.of(), lineKey(pt, topic, PartnerVisits::has), arg);
            PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), body, gold);
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] gift message failed: {}", ex.toString());
        }
    }
}
