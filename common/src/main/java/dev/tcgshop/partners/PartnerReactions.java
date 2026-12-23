package dev.tcgshop.partners;

import dev.masterball.api.card.Rarity;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * 2.3.0 (partners phase 5): the ROADMAP section 4 reactions and the former partners' texts. Everything is a phone message
 * in the partner's voice (lang {@code tcgshop.pline.<id>.<topic>.1}, PartnerLines.PHASE5_TOPICS), decided on the server
 * from server state only (no client request can trigger one), at most one per topic per in-game day:
 * <ul>
 *   <li>react_sale: a single NPC sale of at least {@code reactSaleMin} that beats the owner's best sale so far (the owner
 *       may be offline: the message waits in the inbox);</li>
 *   <li>react_god: a pulled card of the top rarity tier (the celebration tier), unless a pack night is waiting for that pull
 *       (the hangout's own reaction answers it);</li>
 *   <li>react_don: the player passes Don Cobbledome in the Ranking (once per player, from Ranking);</li>
 *   <li>react_back: logging in after {@code absenceHours} real hours offline;</li>
 *   <li>former: every {@code formerTextDays} in-game days one partner the player bonded with before (bond above 0, not the
 *       active one) texts them, rotating by day; the timer restarts when the partner changes.</li>
 * </ul>
 * Only a chosen partner reacts (none = the region professor, who does not text). The pure rules are public for the
 * selftest.
 * <p>
 * 2.3.0 (story phase 3): the <b>reactions bus</b> ({@link #react}): every achievement goes through one entry point that
 * decides call vs text (big moments are a short "react" call when nothing else is ringing or waiting and the day's call
 * budget allows, everything else a text), spaces them out ({@code reactGapSeconds}: one-time milestones wait in a small
 * queue, repeatable events are dropped), caps repeatable texts per in-game day ({@code reactTextsPerDay}) and respects the
 * story switch. Lines come from {@link Dialogue} (variants, never repeated), own topics first, then the generic
 * {@code tcgshop.preact.generic.<topic>} family.
 */
public final class PartnerReactions {
    private PartnerReactions() {}

    /** Rarity tier of a "god pull" (Rarity#tier 3 = the celebration tier). */
    public static final int GOD_TIER = 3;
    /** Real ms between two "last seen" saves while online (so a crash loses at most this much). */
    static final long SEEN_REFRESH_MS = 10 * 60_000L;

    private static boolean registered;

    /** Calls.register: login / logout hooks and the pull listener (registered before the pack night's). */
    public static void register() {
        if (registered) return;
        registered = true;
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> onJoin(p)));
        PlayerEvents.LEAVE.register(PartnerReactions::onLeave);
        PlayerEvents.LEAVE.register(p -> QUEUE.remove(p.getUUID())); // 2.3.0 (story phase 3)
        dev.tcgshop.pack.PullEvents.register(PartnerReactions::onPull);
    }

    private static boolean on() {
        CallsConfig c = CallsConfig.INSTANCE;
        return c.enabled && c.reactions;
    }

    // ------------------------------------------------------------------ pure rules (selftest)

    /** A sale worth a text: at least the minimum and a new record. */
    public static boolean recordSale(long earned, long best, long min) {
        return earned >= Math.max(1, min) && earned > best;
    }

    /** Offline long enough for a "welcome back" (an unknown last-seen time never counts). */
    public static boolean absent(long lastSeenMs, long nowMs, int hours) {
        return lastSeenMs > 0 && nowMs - lastSeenMs >= Math.max(1, hours) * 3_600_000L;
    }

    /** One text per topic per in-game day. */
    public static boolean freeToday(Map<String, Long> reactDay, String topic, long today) {
        Long last = reactDay.get(topic);
        return last == null || last != today;
    }

    /** A former partner text is due (formerDay = the last text or partner switch; -1 = not started yet). */
    public static boolean formerDue(long formerDay, long today, int every) {
        return formerDay >= 0 && today - formerDay >= Math.max(1, every);
    }

    /**
     * The rotation turn of a former partner text: texts come every {@code every} days, so rotate on day / interval
     * (rotating on the raw day would repeat the same partner whenever the partner count shares a factor with the interval).
     */
    public static long formerTurn(long today, int every) {
        return Math.floorDiv(today, (long) Math.max(1, every));
    }

    /**
     * Who texts as a former partner: the partners with bond above 0 that are known and not the active one, ordered by
     * bond (highest first, then id), picked by turn (the day divided by the text interval, so consecutive texts move to
     * the next partner whatever the interval is) so they take turns. null = nobody.
     */
    public static @Nullable String former(Map<String, Integer> bond, String active, long turn, Predicate<String> known) {
        List<Map.Entry<String, Integer>> list = new ArrayList<>();
        for (Map.Entry<String, Integer> e : bond.entrySet())
            if (e.getValue() != null && e.getValue() > 0 && !e.getKey().equals(active) && known.test(e.getKey())) list.add(e);
        if (list.isEmpty()) return null;
        list.sort((a, b) -> a.getValue().equals(b.getValue()) ? a.getKey().compareTo(b.getKey()) : b.getValue() - a.getValue());
        return list.get((int) Math.floorMod(turn, (long) list.size())).getKey();
    }

    // ------------------------------------------------------------------ 2.3.0 (story phase 3): the reactions bus

    /** How an event is told: a text, a call when the line is free (else a text), or a call that waits its turn. */
    public static final int TEXT = 0, CALL = 1, CALL_WAIT = 2;

    /** A milestone that waited for the gap (runtime only: a restart drops it, the achievement itself is kept). */
    private record Pending(List<String> topics, int kind, Set<String> tags, Object[] args) {}

    private static final Map<UUID, Deque<Pending>> QUEUE = new HashMap<>();

    /** Pure: may a repeatable reaction go out (the day's text budget and once per topic per day)? */
    public static boolean repeatableAllowed(int textsToday, int perDay, Map<String, Long> reactDay, String topic, long today) {
        return textsToday < Math.max(0, perDay) && freeToday(reactDay, topic, today);
    }

    /** Pure: is the gap since the last reaction over? */
    public static boolean gapOver(long lastMs, long nowMs, int gapSeconds) {
        return lastMs <= 0 || nowMs - lastMs >= Math.max(0, gapSeconds) * 1000L;
    }

    /**
     * The reactions bus. {@code topics} = the candidate topics, most specific first (the partner's own lines of any of them,
     * else the generic family of each); {@code kind} = {@link #TEXT} / {@link #CALL} / {@link #CALL_WAIT}; {@code milestone}
     * = a one-time achievement (never dropped by the daily cap, queued behind the gap); {@code tags} = extra context tags;
     * {@code args} = the line args (a Component, or a String: "@@key" = a lang key, else literal text). True = told or queued.
     */
    public static boolean react(ServerPlayer p, List<String> topics, int kind, boolean milestone, Set<String> tags, Object... args) {
        if (p == null || topics == null || topics.isEmpty() || !on()) return false;
        try {
            if (!dev.tcgshop.story.Story.active(p)) return false;
            CallState st = CallState.get(p.server);
            CallState.Entry e = st.entry(p.getUUID());
            Partners.Partner pt = e.partner == null || e.partner.isEmpty() ? null : Partners.find(e.partner);
            if (pt == null) return false;
            CallsConfig c = CallsConfig.INSTANCE;
            long today = PartnerBond.day(p);
            if (e.reactCountDay != today) {
                e.reactCountDay = today;
                e.reactTexts = 0;
                e.reactCalls = 0;
                st.setDirty();
            }
            String key = topics.get(topics.size() - 1);
            if (!milestone && !repeatableAllowed(e.reactTexts, c.reactTextsPerDay, e.reactDay, key, today)) return false;
            long now = System.currentTimeMillis();
            if (!gapOver(e.reactLastMs, now, c.reactGapSeconds)) {
                if (!milestone) return false;
                Deque<Pending> q = QUEUE.computeIfAbsent(p.getUUID(), k -> new ArrayDeque<>());
                if (q.size() < 16) q.add(new Pending(List.copyOf(topics), kind, Set.copyOf(tags == null ? Set.of() : tags), args));
                return true;
            }
            return tell(p, st, e, pt, topics, kind, milestone, tags, today, now, args);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[partners] reaction {} failed: {}", topics, t.toString());
            return false;
        }
    }

    /** Convenience: one topic. */
    public static boolean react(ServerPlayer p, String topic, int kind, boolean milestone, Object... args) {
        return react(p, List.of(topic), kind, milestone, Set.of(), args);
    }

    private static boolean tell(ServerPlayer p, CallState st, CallState.Entry e, Partners.Partner pt, List<String> topics, int kind,
                                boolean milestone, @Nullable Set<String> tags, long today, long now, Object[] args) {
        CallsConfig c = CallsConfig.INSTANCE;
        String key = topics.get(topics.size() - 1);
        if (kind != TEXT && c.reactCalls && e.reactCalls < c.reactCallsPerDay) {
            String topic = callTopic(pt.id(), topics);
            if (topic != null) {
                String[] ca = new String[2 + args.length];
                ca[0] = topic;
                ca[1] = tags == null ? "" : String.join(",", tags);
                for (int i = 0; i < args.length; i++) ca[2 + i] = callArg(args[i]);
                if (dev.tcgshop.calls.Calls.reactCall(p, kind == CALL_WAIT, ca)) {
                    e.reactCalls++;
                    e.reactLastMs = now;
                    e.reactDay.put(key, today);
                    st.setDirty();
                    return true;
                }
            }
        }
        Set<String> ctx = Dialogue.context(p.server, p.getUUID(), p, pt.id());
        if (tags != null) ctx.addAll(tags);
        String base = Dialogue.resolve(p.server, p.getUUID(), bases(pt.id(), topics), ctx);
        if (base == null) return false; // no line written for it (yet): say nothing rather than a raw key
        Object[] ta = new Object[args.length];
        for (int i = 0; i < args.length; i++) ta[i] = textArg(args[i]);
        PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), Component.translatable(LineVariants.first(base, ""), ta), false);
        if (!milestone) e.reactTexts++;
        e.reactLastMs = now;
        e.reactDay.put(key, today);
        st.setDirty();
        return true;
    }

    /** Own lines of every topic first, then the generic family of each (topics without one are skipped). */
    public static List<String> bases(String partner, List<String> topics) {
        List<String> out = new ArrayList<>();
        for (String t : topics) out.add(Dialogue.own(partner, t));
        for (String t : topics) if (!PartnerLines.noGeneric(t)) out.add(Dialogue.generic(t));
        return out;
    }

    /** The topic a reaction call plays: the first with the partner's own lines, else the first with generic ones. */
    static @Nullable String callTopic(String partner, List<String> topics) {
        for (String t : topics) if (!Dialogue.variants(Dialogue.own(partner, t)).isEmpty()) return t;
        for (String t : topics) if (!PartnerLines.noGeneric(t) && !Dialogue.variants(Dialogue.generic(t)).isEmpty()) return t;
        return null;
    }

    /** A call arg: the client translates a lang key, else shows the text. */
    static String callArg(Object a) {
        if (a instanceof Component c) {
            if (c.getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents tc && tc.getArgs().length == 0) return tc.getKey();
            return c.getString();
        }
        String s = a == null ? "" : a.toString();
        return s.startsWith(KEY) ? s.substring(KEY.length()) : s;
    }

    static Object textArg(Object a) {
        if (a instanceof Component c) return c;
        String s = a == null ? "" : a.toString();
        return s.startsWith(KEY) ? Component.translatable(s.substring(KEY.length())) : Component.literal(s);
    }

    /** Prefix of a String arg that is a lang key. */
    public static final String KEY = "@@";

    /** Calls.scan (periodic): the next queued milestone once the gap is over. */
    private static void flush(ServerPlayer p, CallState st, CallState.Entry e) {
        Deque<Pending> q = QUEUE.get(p.getUUID());
        if (q == null || q.isEmpty()) return;
        long now = System.currentTimeMillis();
        if (!gapOver(e.reactLastMs, now, CallsConfig.INSTANCE.reactGapSeconds)) return;
        Pending n = q.poll();
        if (q.isEmpty()) QUEUE.remove(p.getUUID());
        if (n == null || !on() || !dev.tcgshop.story.Story.active(p)) return;
        Partners.Partner pt = e.partner == null || e.partner.isEmpty() ? null : Partners.find(e.partner);
        if (pt != null) tell(p, st, e, pt, n.topics(), n.kind(), true, n.tags(), PartnerBond.day(p), now, n.args());
    }

    // ------------------------------------------------------------------ 2.3.0 (story phase 3): event hooks

    /**
     * HardGyms: a Cobbleverse gym leader beaten for the first time. The first badge and a region's eighth have their own
     * calls (first_rct_badge, region_complete_&lt;region&gt;): there only personal lines (react_badge_&lt;leader&gt;) come,
     * as a text. Otherwise a partner with personal lines about that leader calls; the rest text (react_badge).
     */
    public static void onRctBadge(ServerPlayer p, String region, String leaderId, int badgesTotal, int badgesRegion) {
        String partner = dev.tcgshop.calls.Calls.partnerOf(p);
        if (partner.isEmpty()) return;
        String personal = "react_badge_" + leaderId;
        boolean own = !Dialogue.variants(Dialogue.own(partner, personal)).isEmpty();
        boolean hasCall = badgesTotal <= 1 || badgesRegion >= dev.tcgshop.progress.Progress.LEADERS_PER_REGION;
        if (hasCall) { // the moment call covers it; only a personal word still comes, as a text
            if (own) react(p, List.of(personal), TEXT, true, Set.of(), KEY + "tcgshop.leader." + leaderId);
            return;
        }
        react(p, List.of(personal, "react_badge"), own ? CALL : TEXT, true, Set.of(), KEY + "tcgshop.leader." + leaderId);
    }

    /** HardGyms: an Elite Four member beaten for the first time. */
    public static void onEliteFour(ServerPlayer p, String region, String trainerId) {
        react(p, List.of("react_e4"), TEXT, true, Set.of(), KEY + "tcgshop.story.member." + trainerId, KEY + "tcgshop.call.region." + region);
    }

    /** GymMatch: a TCG gym badge won (badges = how many now). */
    public static void onTcgBadge(ServerPlayer p, String type, int badges) {
        react(p, List.of("react_tcgbadge"), TEXT, true, Set.of(), KEY + "tcgshop.duel.type." + type, String.valueOf(badges));
    }

    /** CatchCards: a shiny capture (shinyCard = the catch card was shiny too). */
    public static void onShiny(ServerPlayer p, Component species, @Nullable Component card, boolean shinyCard) {
        CallState.Entry e = CallState.get(p.server).existing(p.getUUID());
        boolean first = e == null || !e.reactDay.containsKey("react_shiny") && !e.reactDay.containsKey("react_shiny_card");
        Set<String> tags = Set.of(first ? "first" : "again");
        if (shinyCard && card != null) react(p, List.of("react_shiny_card", "react_shiny"), TEXT, first, tags, species, card);
        else react(p, List.of("react_shiny"), TEXT, first, tags, species);
    }

    /** GradingService: a card came back a 10. */
    public static void onGrade10(ServerPlayer p, Component card) {
        react(p, List.of("react_grade10"), TEXT, false, Set.of(), card);
    }

    /** VillageEvents: a village event won (the first win has its own call). */
    public static void onVillageEvent(ServerPlayer p, String format, int wins) {
        if (wins <= 1) return;
        react(p, List.of("react_vevent"), TEXT, false, Set.of(), KEY + "tcgshop.vevent.format." + format);
    }

    /** DonRivalry: one of Don's sabotages hit (kind = the lang key of what happened). */
    public static void onRivalry(MinecraftServer s, UUID u, String whatKey) {
        ServerPlayer p = s.getPlayerList().getPlayer(u);
        if (p != null) react(p, List.of("react_rivalry"), TEXT, false, Set.of(), KEY + whatKey);
    }

    /** TitleMatch: lost against Don (losses = how many so far). */
    public static void onTitleLost(ServerPlayer p, int losses) {
        react(p, List.of("react_titlematch_lost"), TEXT, losses <= 1, Set.of(losses <= 1 ? "first" : "again"));
    }

    /**
     * Story.scan: a story reaction beat ("pr:&lt;what&gt;") became true (each once per player): act_&lt;n&gt; (the act just
     * finished), lategame, piece_&lt;i&gt; (Don's buyout piece i, 0-based), champ_&lt;region&gt;, dragon, wither, nether, end,
     * champion (the Title Match won), fairmarket.
     */
    public static void storyBeat(ServerPlayer p, String beat) {
        String topic = beatTopic(beat);
        if (topic == null) return;
        String b = beat.substring(3);
        if (b.startsWith("piece_")) {
            int i = Integer.parseInt(b.substring(6)); // beatTopic checked it
            boolean big = i == dev.tcgshop.lategame.buyout.DonBuyout.COBBLEDOME || i == dev.tcgshop.lategame.buyout.DonBuyout.TITLE;
            react(p, List.of(topic), big ? CALL : TEXT, true, Set.of(), KEY + "tcgshop.buyout.piece." + i);
        } else if (b.startsWith("champ_")) {
            react(p, List.of(topic), CALL_WAIT, true, Set.of(), KEY + "tcgshop.story.member." + dev.tcgshop.story.StoryLeague.champion(b.substring(6)));
        } else {
            int kind = switch (b) {
                case "lategame" -> CALL;
                case "champion" -> CALL_WAIT;
                default -> TEXT;
            };
            react(p, topic, kind, true);
        }
    }

    /** Pure: the reaction topic of a story beat ("pr:piece_3" -> react_buyout_4), null = not a reaction beat. */
    public static @Nullable String beatTopic(String beat) {
        if (beat == null || !beat.startsWith("pr:")) return null;
        String b = beat.substring(3);
        if (b.startsWith("act_")) return PartnerLines.OPTIONAL.containsKey("react_" + b) ? "react_" + b : null;
        if (b.startsWith("piece_")) {
            try {
                int i = Integer.parseInt(b.substring(6));
                return i >= 0 && i < 6 ? "react_buyout_" + (i + 1) : null;
            } catch (NumberFormatException ex) {
                return null;
            }
        }
        if (b.startsWith("champ_")) return dev.tcgshop.calls.CallScripts.REGIONS.contains(b.substring(6)) ? "react_champion_" + b.substring(6) : null;
        return switch (b) {
            case "lategame", "dragon", "wither", "nether", "end", "fairmarket" -> "react_" + b;
            case "champion" -> "react_champion_tcg";
            default -> null;
        };
    }

    /** The lang key of a partner's text: their own line (every v1 partner has one), else the generic line. */
    public static String lineKey(Partners.Partner pt, String topic) {
        return pt != null && pt.v1() ? PartnerLines.key(pt.id(), topic, 1) : PartnerLines.REACT_GENERIC_PREFIX + topic;
    }

    // ------------------------------------------------------------------ hooks

    /** ShopServer.payFromNpc: a finished NPC sale of the zone owner (online or not). */
    public static void onSale(MinecraftServer server, UUID owner, long earned) {
        if (server == null || owner == null || earned <= 0 || !on()) return;
        try {
            CallState st = CallState.get(server);
            CallState.Entry e = st.existing(owner); // never creates entries (selftest shops have fake owners)
            if (e == null) return;
            boolean record = recordSale(earned, e.saleBest, CallsConfig.INSTANCE.reactSaleMin);
            if (earned > e.saleBest) {
                e.saleBest = earned;
                st.setDirty();
            }
            if (record) text(server, owner, st, e, PartnerLines.REACT_SALE, dev.tcgshop.pricing.PriceService.format(earned));
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[partners] sale reaction failed: {}", t.toString());
        }
    }

    /** PullEvents: a card of the god tier (the best one names the text). */
    static void onPull(ServerPlayer p, List<ItemStack> cards, List<Long> prices) {
        if (!on() || PartnerHangouts.packPending(p.getUUID())) return;
        ItemStack best = ItemStack.EMPTY;
        long bestPrice = -1;
        for (int i = 0; i < cards.size(); i++) {
            ItemStack c = cards.get(i);
            if (c.isEmpty()) continue;
            int tier;
            try {
                tier = Rarity.of(c).tier;
            } catch (Throwable t) {
                continue; // an odd stack: no rarity
            }
            long pr = i < prices.size() && prices.get(i) != null ? prices.get(i) : 0;
            if (tier >= GOD_TIER && pr > bestPrice) {
                bestPrice = pr;
                best = c;
            }
        }
        if (best.isEmpty()) return;
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.existing(p.getUUID());
        if (e != null) text(p.server, p.getUUID(), st, e, PartnerLines.REACT_GOD, best.getHoverName());
    }

    /** Ranking: the player just passed Don Cobbledome (once per player). */
    public static void onDon(ServerPlayer p) {
        if (p == null || !on()) return;
        try {
            CallState st = CallState.get(p.server);
            text(p.server, p.getUUID(), st, st.entry(p.getUUID()), PartnerLines.REACT_DON);
        } catch (Throwable t) {
            TcgShop.LOGGER.debug("[partners] Don reaction failed: {}", t.toString());
        }
    }

    private static void onJoin(ServerPlayer p) {
        if (p == null || p.isRemoved()) return;
        CallState st = CallState.get(p.server);
        CallState.Entry e = st.entry(p.getUUID());
        long now = System.currentTimeMillis();
        if (on() && absent(e.lastSeenMs, now, CallsConfig.INSTANCE.absenceHours)) text(p.server, p.getUUID(), st, e, PartnerLines.REACT_BACK);
        e.lastSeenMs = now;
        st.setDirty();
    }

    private static void onLeave(ServerPlayer p) {
        if (p == null || p.server == null) return;
        CallState st = CallState.get(p.server);
        st.entry(p.getUUID()).lastSeenMs = System.currentTimeMillis();
        st.setDirty();
    }

    /** Calls.scan (every 100 ticks per player with a phone): the "last seen" refresh and the former partners' texts. */
    public static void periodic(ServerPlayer p, CallState st, CallState.Entry e) {
        flush(p, st, e); // 2.3.0 (story phase 3): a queued milestone reaction
        long now = System.currentTimeMillis();
        if (now - e.lastSeenMs >= SEEN_REFRESH_MS) {
            e.lastSeenMs = now;
            st.setDirty();
        }
        CallsConfig c = CallsConfig.INSTANCE;
        if (!c.enabled || !c.formerTexts) return;
        long today = PartnerBond.day(p);
        if (e.formerDay < 0) { // first scan: the timer starts now (no text right away)
            e.formerDay = today;
            st.setDirty();
            return;
        }
        if (!formerDue(e.formerDay, today, c.formerTextDays)) return;
        e.formerDay = today;
        st.setDirty();
        String active = e.partner == null ? "" : e.partner;
        String who = former(e.bond, active, formerTurn(today, c.formerTextDays), id -> Partners.find(id) != null);
        Partners.Partner pt = who == null ? null : Partners.find(who);
        if (pt == null) return;
        // 2.3.0 (story phase 3): a variant the player has not heard yet
        PhoneMessages.send(p.server, p.getUUID(), pt.nameKey(), Dialogue.text(p.server, p.getUUID(), p, pt, List.of(PartnerLines.FORMER),
                PartnerLines.REACT_GENERIC_PREFIX + PartnerLines.FORMER, Set.of(), lineKey(pt, PartnerLines.FORMER)), false);
    }

    /** The player changed partner: the former partners' timer restarts (no text the same day as the switch). */
    public static void onSwitch(MinecraftServer server, CallState.Entry e) {
        e.formerDay = PartnerBond.day(server); // 2.3.0 (bond): the same day as the rest (doDaylightCycle off = game time)
    }

    // ------------------------------------------------------------------ sending

    /** The active partner texts (once per topic per in-game day). */
    private static void text(MinecraftServer server, UUID to, CallState st, CallState.Entry e, String topic, Object... args) {
        if (!dev.tcgshop.story.Story.active(server, to)) return; // 2.3.0 (story): no partner texts with the story off
        Partners.Partner pt = e.partner == null || e.partner.isEmpty() ? null : Partners.find(e.partner);
        if (pt == null) return;
        long today = PartnerBond.day(server); // 2.3.0 (bond): the same day as the rest
        if (!freeToday(e.reactDay, topic, today)) return;
        e.reactDay.put(topic, today);
        st.setDirty();
        // 2.3.0 (story phase 3): a variant the player has not heard yet (the owner may be offline: saved facts only)
        Component body = Dialogue.text(server, to, server.getPlayerList().getPlayer(to), pt, List.of(topic),
                PartnerLines.REACT_GENERIC_PREFIX + topic, Set.of(), lineKey(pt, topic), args);
        PhoneMessages.send(server, to, pt.nameKey(), body, false);
    }
}
