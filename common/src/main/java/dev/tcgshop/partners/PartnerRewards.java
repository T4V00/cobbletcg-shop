package dev.tcgshop.partners;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.function.BooleanSupplier;

/**
 * 2.3.0 (partners phase 4): the tier 65 / 85 / 100 rewards Phase 3 announced but left unclaimed, delivered by
 * {@link PartnerBond#claimAll} (so players who passed those tiers before this update get them on the next scan: their
 * claim keys were never written), plus the periodic ones from the calls scan ({@link #periodic}):
 * <ul>
 *   <li>65 Best friend: a sealed booster box of the partner's set at once and on every bond anniversary (calendar years
 *       since the bond's first day, PartnerCalendar); the shop shift hangout unlocks;</li>
 *   <li>85 Trusted: the partner visits your shop as a customer NPC (PartnerVisits) now and every bondVisitDays;</li>
 *   <li>100 Max bond: their reward card (partners.json "reward", their most valuable card) as a partner-SIGNED print
 *       (PartnerSigned) and a themed pack now and every bondWeeklyDays.</li>
 * </ul>
 * Birthdays (any bond): a special call that in-game day ({@link #BIRTHDAY_ARG}) and double bond (PartnerBond.add).
 */
public final class PartnerRewards {
    private PartnerRewards() {}

    /** The arg of the birthday call ("checkin" script): the client uses the partner's birthday line. */
    public static final String BIRTHDAY_ARG = "birthday";

    static int dpm() {
        return CallsConfig.INSTANCE.calendarDaysPerMonth;
    }

    public static boolean birthdayToday(ServerPlayer p, Partners.Partner pt) {
        return pt != null && PartnerCalendar.isBirthday(pt, PartnerBond.day(p), dpm());
    }

    /** A tier reward reached for the first time (or retroactively); called once per partner and tier. */
    static void onTier(ServerPlayer p, CallState.Entry e, Partners.Partner pt, int tier) {
        long today = PartnerBond.day(p);
        switch (tier) {
            case Bond.BEST -> {
                e.bondSince.putIfAbsent(pt.id(), today);
                e.boxYears.put(pt.id(), PartnerCalendar.anniversaries(e.bondSince.get(pt.id()), today, dpm()));
                giveBox(p, pt, false);
            }
            case Bond.TRUSTED -> {
                e.visitDay.remove(pt.id()); // due now: the next scan in the player's shop spawns the visit
                notice(p, pt, "tcgshop.hangout.visit.soon");
            }
            case Bond.MAX_TIER -> {
                giveSigned(p, pt);
                e.weeklyDay = today;
                PartnerBond.givePackItem(p, pt);
            }
            default -> {}
        }
    }

    /**
     * Scan of the active partner: the bond's first day, anniversary boxes (65+), the shop visit (85+), the weekly pack
     * (100) and the birthday call ({@code offerBirthday} queues it and says whether it was accepted).
     */
    static void periodic(ServerPlayer p, CallState st, CallState.Entry e, Partners.Partner pt, BooleanSupplier offerBirthday) {
        long today = PartnerBond.day(p);
        int b = e.bondOf(pt.id());
        String id = pt.id();
        if (b > 0 && !e.bondSince.containsKey(id)) { // older saves: the bond starts counting now
            e.bondSince.put(id, today);
            st.setDirty();
        }
        if (e.claimed.contains(Bond.claimKey(id, Bond.BEST))) {
            int years = PartnerCalendar.anniversaries(e.bondSince.getOrDefault(id, today), today, dpm());
            int paid = e.boxYears.getOrDefault(id, years);
            if (!e.boxYears.containsKey(id)) {
                e.boxYears.put(id, years);
                st.setDirty();
            } else if (years > paid) {
                e.boxYears.put(id, years);
                st.setDirty();
                giveBox(p, pt, true);
            }
        }
        if (e.claimed.contains(Bond.claimKey(id, Bond.TRUSTED)) && Bond.due(e.visitDay.getOrDefault(id, -1L), today, CallsConfig.INSTANCE.bondVisitDays)
                && PartnerVisits.trySpawn(p, pt)) {
            e.visitDay.put(id, today);
            st.setDirty();
            p.displayClientMessage(Component.translatable("tcgshop.hangout.visit.here", Component.translatable(pt.nameKey()))
                    .withStyle(ChatFormatting.LIGHT_PURPLE), true);
        }
        if (e.claimed.contains(Bond.claimKey(id, Bond.MAX_TIER)) && Bond.due(e.weeklyDay, today, CallsConfig.INSTANCE.bondWeeklyDays)) {
            e.weeklyDay = today;
            st.setDirty();
            if (PartnerBond.givePackItem(p, pt) != null) say(p, pt, PartnerLines.WEEKLY);
        }
        if (birthdayToday(p, pt) && e.birthdayDay != today && offerBirthday.getAsBoolean()) {
            e.birthdayDay = today;
            st.setDirty();
        }
    }

    // ------------------------------------------------------------------ rewards

    /** The sealed booster box of the partner's themed set (their reward card's set, else one of their cards' sets). */
    private static void giveBox(ServerPlayer p, Partners.Partner pt, boolean anniversary) {
        String set = PartnerBond.packSet(pt);
        if (set == null) {
            TcgShop.LOGGER.debug("[partners] no themed box for {}", pt.id());
            return;
        }
        ItemStack box = PartnerGiftPacks.mark(dev.tcgshop.shop.BoosterBox.of(set), pt.id()); // 2.3.0: a gift box (its packs are gifts too)
        if (!p.getInventory().add(box)) p.drop(box, false);
        say(p, pt, PartnerLines.ANNIVERSARY);
        p.displayClientMessage(Component.translatable(anniversary ? "tcgshop.hangout.box.anniversary" : "tcgshop.hangout.box.first",
                Component.translatable(pt.nameKey())).withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** The max-bond reward: the partner's reward card, signed to the player. */
    private static void giveSigned(ServerPlayer p, Partners.Partner pt) {
        ItemStack card = rewardCard(pt);
        if (card.isEmpty()) {
            TcgShop.LOGGER.warn("[partners] reward card {} of {} is not a card item", pt.reward(), pt.id());
            return;
        }
        ItemStack signed = PartnerSigned.sign(card, pt.id(), p.getGameProfile().getName());
        if (!p.getInventory().add(signed)) p.drop(signed, false);
        say(p, pt, PartnerLines.SIGNED);
        p.sendSystemMessage(Component.literal("\u2605 ").withStyle(ChatFormatting.GOLD)
                .append(Component.translatable("tcgshop.hangout.signed.got", Component.translatable(pt.nameKey()), signed.getHoverName())
                        .withStyle(ChatFormatting.GOLD)));
    }

    /** The reward card item (unsigned), or EMPTY if the key is not a known card. */
    public static ItemStack rewardCard(Partners.Partner pt) {
        if (pt == null || !Partners.validKey(pt.reward())) return ItemStack.EMPTY;
        int s = pt.reward().indexOf('/');
        try {
            Item item = CardInfo.item(ResourceLocation.fromNamespaceAndPath(CardInfo.NS, pt.reward().substring(0, s) + "/cards/" + pt.reward().substring(s + 1)));
            ItemStack st = item == null ? ItemStack.EMPTY : new ItemStack(item);
            return CardInfo.isCard(st) ? st : ItemStack.EMPTY;
        } catch (RuntimeException ex) {
            return ItemStack.EMPTY;
        }
    }

    /** A phone message from the partner with a generic text (arg = their name). */
    private static void notice(ServerPlayer p, Partners.Partner pt, String genericKey) {
        try {
            PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), Component.translatable(genericKey, Component.translatable(pt.nameKey())), false);
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] message failed: {}", ex.toString());
        }
    }

    /** A phone message in the partner's voice (their own line of the topic, else the generic one). */
    private static void say(ServerPlayer p, Partners.Partner pt, String topic) {
        try {
            PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), PartnerVisits.line(p, pt.id(), topic), false); // 2.3.0 (story phase 3): variants
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] message failed: {}", ex.toString());
        }
    }
}
