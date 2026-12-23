package dev.tcgshop.partners;

import dev.masterball.api.card.Rarity;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.Calls;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.3.0 (partners phase 4): the daily hangouts, server side (rules in {@link Hangouts}). The day is consumed when a
 * hangout starts ({@code CallState.Entry#hangoutDay}); a practice duel that never starts gives it back. Runtime sessions
 * (not saved) remember what the started hangout still waits for: the watched pack, the photo.
 * <p>
 * C2S (calls Act): {@code {a: "hangout", k}}, {@code {a: "hangout_done", k}} (photo taken).
 * S2C (calls State): {@code {a: "hangout", k, why}} (why "" = started) and {@code {a: "hangout_result", k, r,
 * item, d}} (the partner's reaction: r = pull reaction / win / lose, item = the best card's item id, d = bond gained;
 * 2.3.0 (bond): dh = the progress in hundredths). 2.3.0 (bond): with today's bond maxed (hard bond) a hangout does not start
 * (why {@link Hangouts#CAPPED}), so the day is not used up for nothing.
 */
public final class PartnerHangouts {
    private PartnerHangouts() {}

    /** A started hangout still waiting for something (a pack, the photo). */
    private static final class Session {
        final String kind, partner;
        final long day;

        Session(String kind, String partner, long day) {
            this.kind = kind;
            this.partner = partner;
            this.day = day;
        }
    }

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();

    public static void forget(UUID id) {
        SESSIONS.remove(id);
    }

    public static void clear() {
        SESSIONS.clear();
    }

    /** 2.3.0 (phase 5): a pack night waits for this player's next pull (its own reaction replaces the god-pull text). */
    static boolean packPending(UUID id) {
        Session s = SESSIONS.get(id);
        return s != null && Hangouts.PACK.equals(s.kind);
    }

    public static boolean on() {
        CallsConfig c = CallsConfig.INSTANCE;
        return c.enabled && c.bond && c.hangouts;
    }

    // ------------------------------------------------------------------ start

    public static void start(ServerPlayer p, String kind) {
        Partners.Partner pt = Partners.find(Calls.partnerOf(p));
        if (!on() || pt == null) {
            reply(p, kind, Hangouts.UNKNOWN);
            return;
        }
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        long today = PartnerBond.day(p);
        String why = Hangouts.check(kind, e.bondOf(pt.id()), e.hangoutDay, today);
        if (why.isEmpty() && PartnerBond.cappedToday(p, e, pt)) why = Hangouts.CAPPED; // 2.3.0 (bond): the day is kept
        if (why.isEmpty() && Hangouts.DUEL.equals(kind) && dev.tcgshop.ptcg.PtcgDuels.busy(p.getUUID())) why = "busy";
        if (!why.isEmpty()) {
            reply(p, kind, why);
            return;
        }
        long before = e.hangoutDay;
        e.hangoutDay = today;
        st.setDirty();
        SESSIONS.remove(p.getUUID());
        switch (kind) {
            case Hangouts.PACK, Hangouts.PHOTO -> {
                SESSIONS.put(p.getUUID(), new Session(kind, pt.id(), today));
                reply(p, kind, "");
            }
            case Hangouts.SHIFT -> {
                e.shiftDay = today;
                st.setDirty();
                reply(p, kind, "");
                PartnerBond.Applied got = PartnerBond.apply(p, pt.id(), Hangouts.SHIFT_BASE); // 2.3.0 (bond): what it really gave
                result(p, kind, "", "", got);
            }
            case Hangouts.DUEL -> startDuel(p, pt, before);
            default -> reply(p, kind, Hangouts.UNKNOWN);
        }
        Calls.syncPartner(p);
    }

    /** The practice duel: the AI plays the partner's themed deck (a TCG gym's deck A) at Normal level. */
    private static void startDuel(ServerPlayer p, Partners.Partner pt, long dayBefore) {
        dev.tcgshop.world.gym.GymLeaders.Leader l = pt.deck().isEmpty() ? null : dev.tcgshop.world.gym.GymLeaders.byType(pt.deck());
        dev.tcgshop.world.gym.GymLeaders.Deck d = l == null ? null : l.deckForGame(0);
        String format = d == null ? null : d.format(), deck = d == null ? null : d.id();
        String script = d == null || "generic".equals(d.script()) ? null : d.script();
        MinecraftServer server = p.server;
        UUID who = p.getUUID();
        String partner = pt.id();
        reply(p, Hangouts.DUEL, "");
        try {
            dev.tcgshop.ptcg.PtcgDuels.startAi(p, null, dev.tcgshop.ptcg.PtcgDuels.Mode.CHALLENGE, 1, PartnerVisits.englishName(partner),
                    format, deck, script, (winner, outcome) -> server.execute(() -> duelEnded(server, who, partner, dayBefore, winner, outcome)));
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[partners] practice duel could not start: {}", ex.toString());
            duelEnded(server, who, partner, dayBefore, null, -2);
        }
    }

    private static void duelEnded(MinecraftServer server, UUID who, String partner, long dayBefore, @Nullable UUID winner, int outcome) {
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        CallState st = CallState.get(server);
        CallState.Entry e = st.entry(who);
        if (outcome == -2) { // never started (busy, engine loading, no deck): the day is given back
            e.hangoutDay = dayBefore;
            st.setDirty();
            if (p != null) {
                p.displayClientMessage(Component.translatable("tcgshop.hangout.duel.refund").withStyle(ChatFormatting.GRAY), false);
                Calls.syncPartner(p);
            }
            return;
        }
        if (p == null || !partner.equals(Calls.partnerOf(p))) return; // left, or switched partner meanwhile
        boolean won = who.equals(winner);
        PartnerBond.Applied pts = PartnerBond.apply(p, partner, Hangouts.duelPoints(won)); // 2.3.0 (bond): what it really gave
        result(p, Hangouts.DUEL, won ? "win" : "lose", "", pts);
    }

    // ------------------------------------------------------------------ photo

    /** The photo was taken. */
    public static void done(ServerPlayer p, String kind) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || !s.kind.equals(kind) || !Hangouts.PHOTO.equals(kind)) return;
        SESSIONS.remove(p.getUUID());
        if (!s.partner.equals(Calls.partnerOf(p))) return;
        PartnerBond.Applied a = PartnerBond.apply(p, s.partner, Hangouts.PHOTO_BASE);
        result(p, kind, "", "", a);
    }

    // ------------------------------------------------------------------ pack night (PullEvents)

    /** A pull: when pack night is on (started today with this partner) the partner reacts to the best card, once. */
    public static void onPull(ServerPlayer p, List<ItemStack> cards, List<Long> prices) {
        Session s = SESSIONS.get(p.getUUID());
        if (s == null || !Hangouts.PACK.equals(s.kind)) return;
        SESSIONS.remove(p.getUUID());
        Partners.Partner pt = Partners.find(s.partner);
        if (pt == null || !s.partner.equals(Calls.partnerOf(p)) || s.day != PartnerBond.day(p)) return;
        ItemStack best = ItemStack.EMPTY;
        long bestPrice = -1;
        int bestTier = 0;
        boolean loved = false;
        for (int i = 0; i < cards.size(); i++) {
            ItemStack c = cards.get(i);
            if (c.isEmpty()) continue;
            long pr = i < prices.size() && prices.get(i) != null ? prices.get(i) : 0;
            if (pr > bestPrice) {
                bestPrice = pr;
                best = c;
            }
            try {
                bestTier = Math.max(bestTier, Rarity.of(c).tier);
                if (!loved && GiftTags.LOVED.equals(GiftTags.react(pt.gifts(), GiftTags.classify(PartnerBond.facts(c))))) loved = true;
            } catch (Throwable ignored) {
                // an odd stack: no reaction data
            }
        }
        String r = Hangouts.pullReaction(loved, bestTier);
        PartnerBond.Applied pts = PartnerBond.apply(p, pt.id(), Hangouts.pullPoints(loved)); // 2.3.0 (bond): what it really gave
        result(p, Hangouts.PACK, r, best.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(best.getItem()).toString(), pts);
    }

    // ------------------------------------------------------------------ shop shift

    /** ShopLife arrivals: x (1 + shiftArrivalBoost) while the owner's shop shift runs (that in-game day). */
    public static double shiftMult(ServerLevel world, ShopZones.Zone z) {
        if (z == null || !on()) return 1;
        try {
            CallState.Entry e = CallState.get(world.getServer()).entry(z.owner);
            return Hangouts.shiftMult(e.shiftDay >= 0 && e.shiftDay == PartnerBond.day(world.getServer()), // 2.3.0 (bond): the same day
                    CallsConfig.INSTANCE.shiftArrivalBoost);
        } catch (Throwable t) {
            return 1;
        }
    }

    // ------------------------------------------------------------------ messages

    private static void reply(ServerPlayer p, String kind, String why) {
        if (!Net.INSTANCE.canSend(p, CallPayloads.State.ID)) return;
        CompoundTag t = CallPayloads.act("hangout", 0);
        t.putString("k", kind == null ? "" : kind);
        t.putString("why", why);
        if (why.isEmpty() && kind != null) { // 2.3.0 (story phase 3): the opener variant
            putLine(p, t, "lk", "hangout_" + kind, true);
        }
        Net.INSTANCE.send(p, new CallPayloads.State(t));
    }

    private static void result(ServerPlayer p, String kind, String r, String item, PartnerBond.Applied pts) {
        if (!Net.INSTANCE.canSend(p, CallPayloads.State.ID)) return;
        CompoundTag t = CallPayloads.act("hangout_result", 0);
        t.putString("k", kind);
        t.putString("r", r);
        t.putString("item", item);
        t.putInt("d", pts.points());
        t.putInt("dh", pts.hundredths()); // 2.3.0 (bond): the progress in hundredths (0.25 = 25)
        t.putString("p", Calls.partnerOf(p));
        String topic = switch (kind) { // 2.3.0 (story phase 3): the reaction's variant
            case Hangouts.PACK -> "pull_" + r;
            case Hangouts.DUEL -> "lose".equals(r) ? "duel_lose" : "duel_win";
            case Hangouts.SHIFT -> "hangout_shift";
            default -> "";
        };
        if (!topic.isEmpty()) putLine(p, t, "lk", topic, true);
        Net.INSTANCE.send(p, new CallPayloads.State(t));
    }

    /** 2.3.0 (story phase 3): the chosen line key of a topic (own variants, then the generic family when allowed). */
    private static void putLine(ServerPlayer p, CompoundTag t, String field, String topic, boolean generic) {
        try {
            String partner = Calls.partnerOf(p);
            if (partner.isEmpty()) return;
            List<String> bases = generic ? List.of(Dialogue.own(partner, topic), PartnerLines.GENERIC_PREFIX + topic) : List.of(Dialogue.own(partner, topic));
            String k = Dialogue.key(p.server, p.getUUID(), bases, Dialogue.context(p.server, p.getUUID(), p, partner), "");
            if (!k.isEmpty()) t.putString(field, k);
        } catch (Throwable ex) {
            TcgShop.LOGGER.debug("[partners] hangout line failed: {}", ex.toString());
        }
    }

    /** Sync fields: hgDay / shDay (the client compares them with its own day), hk = the waiting hangout, hon = app on. */
    public static void writeSync(ServerPlayer p, CompoundTag t) {
        CallState.Entry e = CallState.get(p.server).entry(p.getUUID());
        t.putLong("hgDay", e.hangoutDay);
        t.putLong("shDay", e.shiftDay);
        Session s = SESSIONS.get(p.getUUID());
        t.putString("hk", s != null && s.day == PartnerBond.day(p) ? s.kind : "");
        t.putBoolean("hon", on());
        t.putInt("dpm", CallsConfig.INSTANCE.calendarDaysPerMonth);
        t.putLong("day", PartnerBond.day(p));
    }
}
