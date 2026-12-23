package dev.tcgshop.partners;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BooleanSupplier;

/**
 * 2.3.0 (partners phase 3): the bond system, server side. State lives in {@link CallState.Entry} (bond per partner,
 * claimed tier rewards, gift / call / pack / check-in days); the math is {@link Bond}. Only the ACTIVE partner earns
 * bond. Everything here is called from {@link Calls} (call events, the C2S act payload, the per-player scan).
 * <p>
 * Client messages (calls State payload): {@code {a: "bond", p, b, d}} after every change (b = new bond, d = delta) and
 * {@code {a: "gift", r, d, b}} as the answer to a gift (r = loved / liked / neutral / disliked, or "already" / "none";
 * 2.3.0 (bond): or {@link #CAPPED} = today's bond is maxed, the item was not taken; dh = the progress in hundredths).
 */
public final class PartnerBond {
    private PartnerBond() {}

    /** The arg of a partner-initiated daily check-in call ("checkin" script): the client uses the "daily" lines. */
    public static final String DAILY_ARG = "daily";

    /** Per player: the call id that last earned call bond and whether it was inside the daily cap (1) or not (0). */
    private static final Map<UUID, long[]> COUNTED = new HashMap<>();
    /** Per player: the call id whose bond chat was already answered. */

    public static void forget(UUID id) {
        COUNTED.remove(id);
    }

    public static void clear() {
        COUNTED.clear();
    }

    private static boolean on() {
        return CallsConfig.INSTANCE.enabled && CallsConfig.INSTANCE.bond;
    }

    /**
     * The in-game day of the partner systems. 2.3.0 (bond): with the doDaylightCycle game rule off the world's total game time
     * counts instead of the frozen clock ({@link Bond#dayOf}), so days still pass.
     */
    public static long day(ServerPlayer p) {
        return day(p.serverLevel());
    }

    /** 2.3.0 (bond): the same day for code without a player (the overworld's clock). */
    public static long day(MinecraftServer server) {
        return day(server.overworld());
    }

    public static long day(ServerLevel w) {
        return Bond.dayOf(w.getDayTime(), w.getGameTime(), w.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT));
    }

    // ------------------------------------------------------------------ call events

    /** A call from the partner was answered (the player's own calls do not count). */
    public static void onAnswered(ServerPlayer p, CallQueue.Call c) {
        if (c == null || c.direct()) return;
        callBond(p, c.id(), Bond.ANSWER);
    }

    /** The player ended the call with «Goodbye» (not hanging up early). */
    public static void onFinished(ServerPlayer p, CallQueue.Call c) {
        if (c == null) return;
        callBond(p, c.id(), Bond.FINISH);
    }

    /** Call bond, limited to Bond.CALLS_PER_DAY calls per in-game day (every event of a counted call adds). */
    private static void callBond(ServerPlayer p, long callId, int pts) {
        if (!on()) return;
        String id = Calls.partnerOf(p);
        if (id.isEmpty()) return;
        UUID u = p.getUUID();
        long[] cnt = COUNTED.get(u);
        if (cnt == null || cnt[0] != callId) {
            CallState st = CallState.get(p.server);
            CallState.Entry e = st.entry(u);
            long today = day(p);
            boolean ok = Bond.callBondLeft(e.bondCallDay, e.bondCalls, today);
            if (ok) {
                if (e.bondCallDay != today) {
                    e.bondCallDay = today;
                    e.bondCalls = 0;
                }
                e.bondCalls++;
                st.setDirty();
            }
            cnt = new long[]{callId, ok ? 1 : 0};
            COUNTED.put(u, cnt);
        }
        if (cnt[1] == 1 && pts > 0) add(p, id, pts);
    }

    // ------------------------------------------------------------------ gifts

    /** C2S gift: one item from inventory slot {@code slot} (0..35 main, 40 off-hand) to the active partner. */
    public static void gift(ServerPlayer p, int slot) {
        String id = Calls.partnerOf(p);
        Partners.Partner pt = Partners.find(id);
        if (!on() || pt == null || slot < 0 || (slot > 35 && slot != 40) || slot >= p.getInventory().getContainerSize()) {
            giftResult(p, "none", 0, 0, 0);
            return;
        }
        ItemStack st = p.getInventory().getItem(slot);
        if (st.isEmpty() || !giftable(st)) {
            giftResult(p, "none", 0, 0, 0);
            return;
        }
        CallState s = CallState.get(p.server);
        CallState.Entry e = s.entry(p.getUUID());
        long today = day(p);
        if (e.giftDay == today) {
            giftResult(p, "already", 0, 0, e.bondOf(id));
            return;
        }
        if (cappedToday(p, e, pt)) { // 2.3.0 (bond): today's bond is maxed: the item and the day's gift are kept
            giftResult(p, CAPPED, 0, 0, e.bondOf(id));
            return;
        }
        String reaction = GiftTags.react(pt.gifts(), GiftTags.classify(facts(st)));
        st.shrink(1);
        p.getInventory().setChanged();
        e.giftDay = today;
        s.setDirty();
        int pts = Bond.giftPoints(reaction);
        Applied got = pts > 0 ? apply(p, id, pts) : Applied.NONE; // 2.3.0 (bond): what it really gave (hard bond scales and caps it)
        giftResult(p, reaction, got.points(), got.hundredths(), CallState.get(p.server).entry(p.getUUID()).bondOf(id));
    }

    /** 2.3.0 (bond): the gift answer when today's bond is maxed (lang tcgshop.bond.gift.capped, %1$s = the partner). */
    public static final String CAPPED = "capped";

    /**
     * 2.3.0 (bond): the bond with this partner can grow no more today under the hard rules (daily cap used up, or the 95-99
     * slow band closed), below max bond: gifts and hangouts are refused then instead of being used up for nothing.
     */
    public static boolean cappedToday(ServerPlayer p, CallState.Entry e, Partners.Partner pt) {
        if (!hard() || pt == null) return false;
        CallsConfig cfg = CallsConfig.INSTANCE;
        long today = day(p);
        boolean birthday = PartnerRewards.birthdayToday(p, pt);
        int pts = e.bondOf(pt.id());
        int left = Bond.capLeft(pts, Bond.ledgerGot(e.reactDay, pt.id(), today), birthday,
                Bond.slowOpen(Bond.ledgerSlow(e.reactDay, pt.id()), today, cfg.bondSlowDays, birthday), cfg.bondDailyCaps);
        return Bond.capBlocks(pts, left);
    }

    /** Phones are never given away (the player would lose their calls). */
    public static boolean giftable(ItemStack st) {
        return !st.isEmpty() && !st.is(TcgItems.TCG_PHONE) && !st.is(TcgItems.BASIC_PHONE);
    }

    public static GiftTags.Facts facts(ItemStack st) {
        String id = BuiltInRegistries.ITEM.getKey(st.getItem()).toString();
        boolean card = CardInfo.isCard(st), graded = false;
        String species = null;
        try {
            graded = card && dev.tcgshop.grading.Grading.isGraded(st);
            species = card ? dev.tcgshop.collection.Titles.speciesOf(st) : null;
        } catch (Throwable ignored) {
            // grading / species data unavailable: a plain card
        }
        return new GiftTags.Facts(id, st.has(DataComponents.FOOD), card, graded, CardInfo.isPack(st), st.is(ItemTags.FLOWERS),
                st.is(ItemTags.FISHES), species);
    }

    private static void giftResult(ServerPlayer p, String r, int pts, int hundredths, int bond) {
        if (!Net.INSTANCE.canSend(p, CallPayloads.State.ID)) return;
        CompoundTag t = CallPayloads.act("gift", 0);
        t.putString("r", r);
        t.putInt("d", pts);
        t.putInt("dh", hundredths); // 2.3.0 (bond): the progress in hundredths (0.25 = 25)
        t.putInt("b", bond);
        if (r.startsWith("loved") || r.equals("liked") || r.equals("neutral") || r.equals("disliked")) { // 2.3.0 (story phase 3): the variant
            String partner = Calls.partnerOf(p);
            if (!partner.isEmpty()) {
                String k = Dialogue.key(p.server, p.getUUID(), List.of(Dialogue.own(partner, "gift_" + r)),
                        Dialogue.context(p.server, p.getUUID(), p, partner), "");
                if (!k.isEmpty()) t.putString("lk", k);
            }
        }
        Net.INSTANCE.send(p, new CallPayloads.State(t));
    }

    // ------------------------------------------------------------------ bond + tiers

    /** 2.3.0 (bond): the hard bond rules are on (scaled gains, daily caps, slow 95-99 band). */
    public static boolean hard() {
        return CallsConfig.INSTANCE.bondHard;
    }

    /**
     * Adds bond to a partner, delivers newly reached tier rewards and tells the client. 2.3.0 (bond): returns the change
     * really applied; with {@link #hard()} a gain is scaled and capped per in-game day ({@link Bond#hardGain}).
     */
    public static int add(ServerPlayer p, String partner, int delta) {
        return apply(p, partner, delta).points();
    }

    /**
     * 2.3.0 (bond): what a bond change really did: whole points (as {@link #add} returns) and the progress in hundredths
     * (points x 100 plus the change of the carried part; a gain below one point at 85+ is still progress).
     */
    public record Applied(int points, int hundredths) {
        public static final Applied NONE = new Applied(0, 0);
    }

    /** 2.3.0 (bond): {@link #add} with the progress in hundredths; a gain under one point shows a small action-bar note. */
    public static Applied apply(ServerPlayer p, String partner, int delta) {
        Partners.Partner pt = Partners.find(partner);
        if (pt == null || delta == 0) return Applied.NONE;
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        boolean birthday = PartnerRewards.birthdayToday(p, pt);
        delta = Bond.birthdayDelta(delta, birthday); // 2.3.0 (phase 4): double bond on their birthday
        int before = e.bondOf(partner), after, hundredths;
        if (delta > 0 && hard()) { // 2.3.0 (bond): losses are never scaled or capped
            CallsConfig cfg = CallsConfig.INSTANCE;
            long today = day(p), carry = Bond.ledgerFrac(e.reactDay, partner);
            Bond.Gain g = Bond.hardGain(before, delta, carry, Bond.ledgerGot(e.reactDay, partner, today), birthday,
                    Bond.slowOpen(Bond.ledgerSlow(e.reactDay, partner), today, cfg.bondSlowDays, birthday), cfg.bondDailyCaps, cfg.bondGainPercent);
            Bond.ledgerAdd(e.reactDay, partner, today, g);
            st.setDirty();
            int reach = cfg.bondGates && Partners.find(partner) != null ? BondGates.cap(before, BondGates.work(p.server, p.getUUID(), partner)) : Bond.MAX; // 2.4.0
            after = Math.min(reach, Bond.add(before, g.points()));
            if (after == reach && reach < Bond.MAX) gateNotice(p, e, pt, reach, today);
            hundredths = Bond.progress(g, carry);
            if (g.capped()) capNotice(p, e, pt, today);
            else if (g.points() == 0 && hundredths > 0) progressNote(p, pt, hundredths);
        } else {
            after = Bond.add(before, delta);
            hundredths = Math.max(0, after - before) * 100;
        }
        if (after == before) return new Applied(0, hundredths);
        e.bond.put(partner, after);
        if (after > 0) e.bondSince.putIfAbsent(partner, day(p)); // 2.3.0 (phase 4): the anniversaries count from here
        st.setDirty();
        for (int t : Bond.crossed(before, after)) announce(p, pt, t);
        claimAll(p, e, pt);
        if (Net.INSTANCE.canSend(p, CallPayloads.State.ID)) {
            CompoundTag t = CallPayloads.act("bond", 0);
            t.putString("p", partner);
            t.putInt("b", after);
            t.putInt("d", after - before);
            Net.INSTANCE.send(p, new CallPayloads.State(t));
        }
        Calls.syncPartner(p);
        return new Applied(after - before, hundredths);
    }

    /** 2.4.0: the bond is held at a gate: an action bar note, once per in-game day. */
    private static void gateNotice(ServerPlayer p, CallState.Entry e, Partners.Partner pt, int gate, long today) {
        Long shown = e.reactDay.put(Bond.LEDGER + "gatemsg", today);
        if (shown != null && shown == today) return;
        p.displayClientMessage(Component.translatable("tcgshop.bond.gate.held", Component.translatable(pt.nameKey()), gate).withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** 2.4.0: a neglected partner: one point a day after some days without a word, never below the last gate passed. */
    static void cool(ServerPlayer p, CallState st, CallState.Entry e, Partners.Partner pt) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (!cfg.bondCools || !dev.tcgshop.scene.Scenes.has(pt.id())) return;
        dev.tcgshop.scene.SceneState ss = dev.tcgshop.scene.SceneState.get(p.server);
        dev.tcgshop.scene.SceneState.Entry s = ss.entry(p.getUUID());
        long today = day(p);
        Long last = s.talked.get(pt.id()), cooled = s.cooled.get(pt.id());
        if (last == null) { // never talked since 2.4.0: the clock starts now
            s.talked.put(pt.id(), today - 1);
            ss.setDirty();
            return;
        }
        if (today - last <= cfg.bondCoolAfterDays || (cooled != null && cooled >= today)) return;
        s.cooled.put(pt.id(), today); // days offline or without playing do not add up: one point per day seen
        ss.setDirty();
        int b = e.bondOf(pt.id());
        if (b <= BondGates.floor(b)) return;
        e.bond.put(pt.id(), b - 1);
        st.setDirty();
        Calls.syncPartner(p);
    }

    /** 2.3.0 (bond): a gain below one whole point (the carried hundredths grew): "Iono: +0.25 bond progress" on the action bar. */
    private static void progressNote(ServerPlayer p, Partners.Partner pt, int hundredths) {
        p.displayClientMessage(Component.translatable("tcgshop.bond.progress", Component.translatable(pt.nameKey()), Bond.progressText(hundredths))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** 2.3.0 (bond): ledger key of the day the "that's all for today" notice was shown (once per player and day). */
    static final String CAP_NOTICE = Bond.LEDGER + "capmsg";

    /** 2.3.0 (bond): the daily cap cut a gain: an action bar note, once per in-game day. */
    private static void capNotice(ServerPlayer p, CallState.Entry e, Partners.Partner pt, long today) {
        Long shown = e.reactDay.get(CAP_NOTICE);
        if (shown != null && shown == today) return;
        e.reactDay.put(CAP_NOTICE, today);
        boolean slow = Bond.band(e.bondOf(pt.id())) >= Bond.SLOW_BAND;
        p.displayClientMessage(Component.translatable(slow ? "tcgshop.bond.cap.slow" : "tcgshop.bond.cap", Component.translatable(pt.nameKey()))
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    /** Gives every reached tier reward not claimed yet (10 / 25 / 45; 2.3.0 phase 4: 65 / 85 / 100 by PartnerRewards). */
    static void claimAll(ServerPlayer p, CallState.Entry e, Partners.Partner pt) {
        boolean dirty = false;
        for (int t : Bond.unclaimed(pt.id(), e.bondOf(pt.id()), e.claimed)) {
            if (Bond.LATER.contains(t)) continue; // 2.3.0: phase 4 delivers these (claimed then)
            e.claimed.add(Bond.claimKey(pt.id(), t));
            dirty = true;
            try {
                if (t == Bond.PACKS) {
                    givePack(p, pt);
                    e.packDay.put(PACK_KEY, day(p)); // 2.3.0: one shared pack timer per player
                } else if (t == Bond.COSMETICS) {
                    dev.tcgshop.duel.Cosmetics.grant(p, sleeveKey(pt.id()));
                    dev.tcgshop.collection.CollectionService.sync(p); // the title list grows (picked in the General Binder)
                } else PartnerRewards.onTier(p, e, pt, t); // 2.3.0 (phase 4): 65 / 85 / 100
            } catch (Throwable ex) {
                TcgShop.LOGGER.warn("[partners] bond reward {} for {} failed: {}", t, pt.id(), ex.toString());
            }
        }
        if (dirty) CallState.get(p.server).setDirty();
    }

    /** Tier reached: chat line (tier name + what it unlocks) and a phone message in the partner's voice. */
    private static void announce(ServerPlayer p, Partners.Partner pt, int tier) {
        Component name = Component.translatable(pt.nameKey());
        p.sendSystemMessage(Component.literal("\u2665 ").withStyle(ChatFormatting.LIGHT_PURPLE)
                .append(Component.translatable("tcgshop.bond.up", name, Component.translatable("tcgshop.bond.tier." + tier)).withStyle(ChatFormatting.LIGHT_PURPLE))
                .append(Component.literal(" ")).append(Component.translatable("tcgshop.bond.reward." + tier).withStyle(ChatFormatting.GRAY)));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
        try {
            // v1 partners have their own bond_up line (PartnersSelfTest checks it); the others get the generic one
            // 2.3.0 (story phase 3): a variant the player has not heard yet
            Component body = pt.v1() ? Dialogue.text(p.server, p.getUUID(), p, pt, List.of(PartnerLines.BOND_UP), null, java.util.Set.of(),
                    PartnerLines.key(pt.id(), PartnerLines.BOND_UP, 1), name) : Component.translatable("tcgshop.bond.up.generic", name);
            PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), body, false);
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] bond message failed: {}", ex.toString());
        }
    }

    public static String sleeveKey(String partner) {
        return "sleeve:partner_" + partner;
    }

    /** Partner titles a player has earned (bond >= 45 with that partner, any partner): "partner|&lt;id&gt;". */
    public static List<String> titles(ServerPlayer p) {
        List<String> out = new ArrayList<>();
        if (p == null || p.server == null) return out;
        CallState.Entry e = CallState.get(p.server).entry(p.getUUID());
        for (Partners.Partner pt : Partners.get().partners()) if (e.bondOf(pt.id()) >= Bond.COSMETICS) out.add(titleKey(pt.id()));
        return out;
    }

    public static String titleKey(String partner) {
        return "partner|" + partner;
    }

    // ------------------------------------------------------------------ periodic perks (from the calls scan)

    /**
     * Daily perks of the active partner: the themed pack every {@code bondPackDays} days (bond >= 25) and a check-in call
     * every {@code bondCheckinDays} days (bond >= 10; {@code offerCheckin} queues it and says whether it was accepted).
     */
    public static void perks(ServerPlayer p, CallState st, CallState.Entry e, BooleanSupplier offerCheckin, BooleanSupplier offerBirthday) {
        if (!on()) return;
        try {
            PartnerGifts.periodic(p, st, e); // 2.3.0 (bond): partner gift mail (active partner, former ones less often)
        } catch (Throwable ex) {
            TcgShop.LOGGER.warn("[partners] partner gift failed: {}", ex.toString());
        }
        Partners.Partner pt = Partners.find(Calls.partnerOf(p));
        if (pt == null) return;
        cool(p, st, e, pt); // 2.4.0
        claimAll(p, e, pt); // a reward missed earlier (an error, an older build) is delivered now
        int b = e.bondOf(pt.id());
        long today = day(p);
        CallsConfig cfg = CallsConfig.INSTANCE;
        if (b >= Bond.PACKS && Bond.due(lastPackDay(e), today, cfg.bondPackDays)) {
            e.packDay.put(PACK_KEY, today);
            st.setDirty();
            givePack(p, pt);
        }
        // 2.3.0 (phase 4): anniversary boxes, shop visit, weekly pack, birthday call (it rings first: no check-in that day)
        PartnerRewards.periodic(p, st, e, pt, offerBirthday);
        if (e.birthdayDay == today) return;
        if (b >= Bond.CHECKIN && Bond.due(e.checkinDay, today, cfg.bondCheckinDays) && offerCheckin.getAsBoolean()) {
            e.checkinDay = today;
            st.setDirty();
        }
    }

    /**
     * 2.3.0: key of the single, player-wide bond pack timer in {@code CallState.Entry#packDay}. The timer is shared by all
     * partners so switching the active partner in Settings cannot pay one pack per partner (only the active one is paid).
     */
    public static final String PACK_KEY = "*";

    /** 2.3.0: day of the last bond pack; older saves kept one day per partner, so the latest of those counts. */
    public static long lastPackDay(CallState.Entry e) {
        Long shared = e.packDay.get(PACK_KEY);
        if (shared != null) return shared;
        long last = -1L;
        for (long d : e.packDay.values()) last = Math.max(last, d);
        return last;
    }

    /** The partner's themed booster pack: the set of their reward card, else of one of their cards, if it has packs. */
    public static @Nullable String packSet(Partners.Partner pt) {
        List<String> sets = new ArrayList<>();
        if (!pt.rewardSet().isEmpty()) sets.add(pt.rewardSet());
        for (Partners.Card c : pt.cards()) if (!sets.contains(c.set())) sets.add(c.set());
        for (String s : sets) {
            if (CardCatalog.set(s) != null && !dev.tcgshop.shop.BoosterBox.isDeadSet(s)) return s;
        }
        return null;
    }

    /** 2.3.0 (phase 4): gives one themed pack without a message; returns the set's name, or null if there is none. */
    static @Nullable Component givePackItem(ServerPlayer p, Partners.Partner pt) {
        String set = packSet(pt);
        Item pack = set == null ? null : dev.tcgshop.shop.BoosterBox.sealedFor(set);
        if (pack == null) {
            TcgShop.LOGGER.debug("[partners] no themed pack for {}", pt.id());
            return null;
        }
        ItemStack st = PartnerGiftPacks.mark(new ItemStack(pack), pt.id()); // 2.3.0: a gift: can be opened, never sold
        if (!p.getInventory().add(st)) p.drop(st, false);
        CardCatalog.SetInfo info = CardCatalog.set(set);
        return Component.literal(info == null ? set : info.name());
    }

    private static void givePack(ServerPlayer p, Partners.Partner pt) {
        Component setName = givePackItem(p, pt);
        if (setName == null) return;
        try {
            PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(),
                    Component.translatable("tcgshop.bond.pack.msg", Component.translatable(pt.nameKey()), setName), false);
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] pack message failed: {}", ex.toString());
        }
        p.displayClientMessage(Component.translatable("tcgshop.bond.pack.toast", Component.translatable(pt.nameKey()), setName)
                .withStyle(ChatFormatting.LIGHT_PURPLE), true);
    }

    // ------------------------------------------------------------------ sync

    /** Bond fields of the partner sync: bond {id: pts} (non-zero only) and gd = a gift was already counted today. */
    public static void writeSync(ServerPlayer p, CompoundTag t) {
        CallState.Entry e = CallState.get(p.server).entry(p.getUUID());
        CompoundTag b = new CompoundTag();
        for (Map.Entry<String, Integer> en : e.bond.entrySet()) if (en.getValue() > 0) b.putInt(en.getKey(), en.getValue());
        t.put("bond", b);
        String active = Calls.partnerOf(p); // 2.4.0: gates, routes, journal
        if (!active.isEmpty()) BondGates.writeSync(p.server, p.getUUID(), active, t);
        t.putBoolean("gd", e.giftDay == day(p));
        t.putBoolean("bon", on());
    }
}
