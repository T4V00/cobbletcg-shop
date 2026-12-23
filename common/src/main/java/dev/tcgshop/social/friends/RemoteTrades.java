package dev.tcgshop.social.friends;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.SocialServer;
import dev.tcgshop.trade.TradeManager;
import dev.tcgshop.trade.TradeMeter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): phone Trade app sessions. An invite goes out as a trade_invite message; once accepted both players
 * build their side (1..phoneTradeMaxCards cards, inventory slots or General Binder entries), every change voids both
 * confirmations, and a confirmation only counts for the table revision the player saw. When both confirmed, the
 * server re-checks eligibility (friends online anywhere, others within phoneTradeNearbyRange in the same dimension),
 * the daily caps and every card, then {@link TradeCore#swap} takes all cards and hands them over in the same tick
 * (rolling back on any failure). Every trade is logged (Binder Market history of both players + FriendData log).
 * Sessions live in memory only: a restart or a disconnect cancels them (no card has moved before the commit).
 */
public final class RemoteTrades {
    private RemoteTrades() {}

    static final long INVITE_TICKS = 20 * 60;

    static final class Session {
        final int id;
        final UUID a, b;
        final String aName, bName;
        final TradeCore.Table table;
        boolean open;
        long expires;
        /** Card id the inviter asked for (Make Offer), or "". */
        String want = "";

        Session(int id, UUID a, String aName, UUID b, String bName, int max) {
            this.id = id;
            this.a = a;
            this.aName = aName;
            this.b = b;
            this.bName = bName;
            this.table = new TradeCore.Table(max);
        }

        int side(UUID p) { return a.equals(p) ? 0 : 1; }

        UUID other(UUID p) { return a.equals(p) ? b : a; }

        String otherName(UUID p) { return a.equals(p) ? bName : aName; }
    }

    private static final Map<Integer, Session> BY_ID = new HashMap<>();
    /** The inviter of a pending invite and both players of an open trade. */
    private static final Map<UUID, Session> BY_PLAYER = new HashMap<>();
    private static int nextId = (int) (System.nanoTime() & 0x3FFFFFFF) | 1;

    static void clear() {
        BY_ID.clear();
        BY_PLAYER.clear();
    }

    /** Is the player in an open phone trade? */
    public static boolean busy(UUID p) {
        Session s = BY_PLAYER.get(p);
        return s != null && s.open;
    }

    // ------------------------------------------------------------------ actions

    static void handle(ServerPlayer p, CompoundTag d) {
        switch (d.getString("a")) {
            case "trade_state" -> sync(p, "");
            case "trade_invite" -> {
                if (d.hasUUID("to")) invite(p, d.getUUID("to"), d.getString("want"), d.getList("e", Tag.TAG_STRING));
            }
            case "trade_accept" -> accept(p, d.getInt("session"));
            case "trade_decline" -> decline(p, d.getInt("session"));
            case "trade_cancel" -> {
                Session s = BY_PLAYER.get(p.getUUID());
                if (s != null) close(p.getServer(), s, "tcgshop.social.n.trade_cancelled", p.getGameProfile().getName(), p.getUUID());
            }
            case "trade_set" -> set(p, d.getList("e", Tag.TAG_STRING));
            case "trade_confirm" -> confirm(p, d.getInt("rev"));
            default -> {}
        }
    }

    /** Can these two trade right now? null = yes, else the notice key. */
    @Nullable
    static String eligibility(ServerPlayer a, ServerPlayer b) {
        if (a == null || b == null || a.hasDisconnected() || b.hasDisconnected()) return "tcgshop.social.n.offline";
        boolean friends = SocialServer.areFriends(a.getServer(), a.getUUID(), b.getUUID());
        if (friends && FriendSocial.cfg().remoteTradesEnabled) return null;
        double r = FriendSocial.cfg().phoneTradeNearbyRange;
        if (a.level() == b.level() && a.distanceToSqr(b) <= r * r) return null;
        return friends ? "tcgshop.social.n.too_far" : "tcgshop.social.n.not_friend_far";
    }

    private static void invite(ServerPlayer p, UUID to, String want, ListTag entries) {
        MinecraftServer server = p.getServer();
        if (!FriendSocial.hasPhone(p)) { FriendSocial.notice(p, "error", "tcgshop.social.n.no_phone"); return; }
        if (to.equals(p.getUUID())) { FriendSocial.notice(p, "error", "tcgshop.social.n.self"); return; }
        ServerPlayer q = server.getPlayerList().getPlayer(to);
        String why = eligibility(p, q);
        if (why != null) { FriendSocial.notice(p, "error", why); return; }
        if (TradeManager.busy(p.getUUID()) || busy(p.getUUID())) { FriendSocial.notice(p, "error", "tcgshop.social.n.busy_self"); return; }
        if (TradeManager.busy(to) || busy(to)) { FriendSocial.notice(p, "error", "tcgshop.social.n.busy", q.getGameProfile().getName()); return; }
        long day = FriendSocial.day(server);
        FriendData fd = FriendData.get(server);
        int cap = FriendSocial.cfg().phoneTradesPerDay;
        if (fd.left(p.getUUID(), FriendData.TRADES, day, cap) <= 0) { FriendSocial.notice(p, "error", "tcgshop.social.n.cap_trades", cap); return; }
        if (fd.left(to, FriendData.TRADES, day, cap) <= 0) { FriendSocial.notice(p, "error", "tcgshop.social.n.cap_them", q.getGameProfile().getName()); return; }
        Session old = BY_PLAYER.remove(p.getUUID()); // an older pending invite of mine is replaced
        if (old != null) BY_ID.remove(old.id);
        Session s = new Session(nextId++, p.getUUID(), p.getGameProfile().getName(), to, q.getGameProfile().getName(), FriendSocial.cfg().phoneTradeMaxCards);
        s.expires = server.overworld().getGameTime() + INVITE_TICKS;
        net.minecraft.resources.ResourceLocation wantId = want == null || want.length() > 96 ? null : net.minecraft.resources.ResourceLocation.tryParse(want);
        s.want = wantId != null && CardInfo.isCard(wantId) ? want : "";
        BY_ID.put(s.id, s);
        BY_PLAYER.put(p.getUUID(), s);
        // my side can be prepared before the other one accepts (Offer from the binder)
        if (!entries.isEmpty()) {
            List<TradeCore.Entry> mine = resolveAll(p, keys(entries), SocialServer.areFriends(server, p.getUUID(), to), null);
            if (mine != null) s.table.set(0, mine);
        }
        CompoundTag extra = new CompoundTag();
        extra.putUUID("from", p.getUUID());
        extra.putInt("session", s.id);
        if (!s.want.isEmpty()) extra.putString("want", s.want);
        PhoneMessages.sendFull(server, to, PhoneMessages.SENDER_PLAYER, s.aName, p.getUUID(), "",
                Component.translatable("tcgshop.msg.share.trade_invite_body", s.aName), false, "trade_invite", extra);
        FriendSocial.notice(p, "success", "tcgshop.social.n.invite_sent", s.bName);
        sync(p, "");
        sync(q, "");
    }

    private static void accept(ServerPlayer q, int id) {
        Session s = BY_ID.get(id);
        MinecraftServer server = q.getServer();
        if (s == null || !s.b.equals(q.getUUID()) || s.open) { FriendSocial.notice(q, "error", "tcgshop.social.n.expired"); sync(q, ""); return; }
        ServerPlayer p = server.getPlayerList().getPlayer(s.a);
        String why = eligibility(q, p);
        if (why != null) { FriendSocial.notice(q, "error", why); return; }
        if (TradeManager.busy(q.getUUID()) || busy(q.getUUID())) { FriendSocial.notice(q, "error", "tcgshop.social.n.busy_self"); return; }
        if (TradeManager.busy(s.a)) { FriendSocial.notice(q, "error", "tcgshop.social.n.busy", s.aName); return; }
        Session mine = BY_PLAYER.remove(q.getUUID()); // my own pending invite to someone else goes away
        if (mine != null && mine != s) BY_ID.remove(mine.id);
        s.open = true;
        BY_PLAYER.put(q.getUUID(), s);
        s.table.changed();
        FriendSocial.notice(p, "success", "tcgshop.social.n.accepted", s.bName);
        sync(p, "");
        sync(q, "");
    }

    private static void decline(ServerPlayer q, int id) {
        Session s = BY_ID.get(id);
        if (s == null || !s.b.equals(q.getUUID()) || s.open) { sync(q, ""); return; }
        close(q.getServer(), s, "tcgshop.social.n.declined", s.bName, q.getUUID());
    }

    private static List<String> keys(ListTag l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size() && i < 32; i++) out.add(l.getString(i));
        return out;
    }

    private static void set(ServerPlayer p, ListTag l) {
        Session s = BY_PLAYER.get(p.getUUID());
        if (s == null) { sync(p, ""); return; }
        List<String> keys = keys(l);
        if (keys.size() > FriendSocial.cfg().phoneTradeMaxCards) { sync(p, "tcgshop.social.n.too_many"); return; }
        String[] why = new String[1];
        List<TradeCore.Entry> entries = resolveAll(p, keys, SocialServer.areFriends(p.getServer(), s.a, s.b), why);
        if (entries == null) { sync(p, why[0] == null ? "tcgshop.social.n.bad_card" : why[0]); return; }
        s.table.set(s.side(p.getUUID()), entries);
        syncBoth(p.getServer(), s, "");
    }

    /**
     * Resolves offered keys into one-copy snapshots of what the player has right now (null = something is missing or
     * not allowed; why[0] says what). A Binder card can be offered as many times as copies are stored; an inventory slot once.
     */
    @Nullable
    static List<TradeCore.Entry> resolveAll(ServerPlayer p, List<String> keys, boolean friends, @Nullable String[] why) {
        List<TradeCore.Entry> out = new ArrayList<>();
        Map<String, Integer> use = new HashMap<>();
        Set<String> slots = new HashSet<>();
        BinderData d = null;
        boolean binderResolved = false;
        Inventory inv = p.getInventory();
        for (String key : keys) {
            ItemStack snap = ItemStack.EMPTY;
            if (key.startsWith("inv:")) {
                int slot;
                try { slot = Integer.parseInt(key.substring(4)); } catch (NumberFormatException e) { return null; }
                if (slot < 0 || slot >= 36 || !slots.add(key)) return null;
                ItemStack st = inv.getItem(slot);
                if (!st.isEmpty() && CardInfo.isCard(st)) snap = st.copyWithCount(1);
            } else if (key.startsWith("binder:")) {
                if (!binderResolved) { d = CollectionService.ownedBinder(p); binderResolved = true; }
                if (d == null) { if (why != null) why[0] = "tcgshop.social.n.no_binder"; return null; }
                String k = key.substring(7);
                int need = use.merge(key, 1, Integer::sum);
                if (k.indexOf('|') >= 0) {
                    BinderData.Special sp = d.findSpecial(k);
                    if (sp != null && d.specialCount(k) >= need) snap = sp.stack.copyWithCount(1);
                } else if (d.count(k) >= need) snap = BinderSlots.stackFor(k, 1);
            }
            if (snap.isEmpty()) return null;
            String r = refuse(p.getServer(), snap, friends);
            if (r != null) { if (why != null) why[0] = r; return null; }
            out.add(new TradeCore.Entry(key, snap));
        }
        return out;
    }

    /** null = this card may change hands in a phone trade between them; else the notice key. */
    @Nullable
    static String refuse(MinecraftServer server, ItemStack st, boolean friends) {
        if (!CardInfo.isCard(st)) return "tcgshop.social.n.bad_card";
        if (dev.tcgshop.entity.CollectorTheft.isHot(server, st)) return "tcgshop.collector_theft.hot";
        if (!friends && dev.tcgshop.grading.Grading.isGradedOrDamaged(st)) return "tcgshop.social.n.friends_only";
        return null;
    }

    private static void confirm(ServerPlayer p, int rev) {
        Session s = BY_PLAYER.get(p.getUUID());
        if (s == null || !s.open) { sync(p, ""); return; }
        boolean both = s.table.confirm(s.side(p.getUUID()), rev);
        if (!both) {
            syncBoth(p.getServer(), s, rev != s.table.rev() ? "tcgshop.social.n.changed" : "");
            return;
        }
        commit(p.getServer(), s);
    }

    // ------------------------------------------------------------------ commit

    private static void commit(MinecraftServer server, Session s) {
        ServerPlayer a = server.getPlayerList().getPlayer(s.a), b = server.getPlayerList().getPlayer(s.b);
        String why = eligibility(a, b);
        if (why != null) { close(server, s, why, "", null); return; }
        boolean friends = SocialServer.areFriends(server, s.a, s.b);
        for (int side = 0; side < 2; side++)
            for (TradeCore.Entry e : s.table.side(side)) {
                String r = refuse(server, e.stack(), friends);
                if (r != null) { s.table.changed(); syncBoth(server, s, r); return; }
            }
        long day = FriendSocial.day(server);
        FriendData fd = FriendData.get(server);
        int cap = FriendSocial.cfg().phoneTradesPerDay;
        if (fd.left(s.a, FriendData.TRADES, day, cap) <= 0 || fd.left(s.b, FriendData.TRADES, day, cap) <= 0) {
            s.table.changed();
            syncBoth(server, s, "tcgshop.social.n.cap_trades_any");
            return;
        }
        List<TradeCore.Entry> ea = List.copyOf(s.table.side(0)), eb = List.copyOf(s.table.side(1));
        PlayerHolder ha = new PlayerHolder(a), hb = new PlayerHolder(b);
        TradeCore.Result r = TradeCore.swap(ha, ea, hb, eb);
        ha.flush();
        hb.flush();
        if (r != TradeCore.Result.OK) {
            // something moved away: keep what is still there, both confirm again
            List<TradeCore.Entry> na = revalidate(a, ea, friends), nb = revalidate(b, eb, friends);
            s.table.set(0, na);
            s.table.set(1, nb);
            syncBoth(server, s, "tcgshop.social.n.changed");
            return;
        }
        fd.tryUse(s.a, FriendData.TRADES, day, Integer.MAX_VALUE);
        fd.tryUse(s.b, FriendData.TRADES, day, Integer.MAX_VALUE);
        long va = value(ea), vb = value(eb);
        log(server, s, a, b, ea, eb, va, vb, day);
        BY_ID.remove(s.id);
        BY_PLAYER.remove(s.a, s);
        BY_PLAYER.remove(s.b, s);
        for (ServerPlayer pl : new ServerPlayer[]{a, b}) {
            boolean isA = pl == a;
            CompoundTag d = state(pl, null, "tcgshop.social.n.trade_done");
            d.putBoolean("done", true);
            d.put("got", stacks(pl, isA ? eb : ea));
            d.put("gave", stacks(pl, isA ? ea : eb));
            FriendSocial.send(pl, d);
            FriendSocial.notice(pl, "success", "tcgshop.social.n.trade_done", isA ? s.bName : s.aName);
            pl.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.5f);
            CardAdvancements.grant(pl, "social_trade_first");
        }
    }

    /** The entries that still resolve after a failed commit (nothing was moved: the swap rolled back). */
    private static List<TradeCore.Entry> revalidate(ServerPlayer p, List<TradeCore.Entry> side, boolean friends) {
        List<TradeCore.Entry> out = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (TradeCore.Entry e : side) {
            keys.add(e.key());
            List<TradeCore.Entry> r = resolveAll(p, keys, friends, null);
            if (r == null || r.size() != keys.size() || !ItemStack.isSameItemSameComponents(r.get(r.size() - 1).stack(), e.stack())) keys.remove(keys.size() - 1);
        }
        List<TradeCore.Entry> r = resolveAll(p, keys, friends, null);
        if (r != null) out.addAll(r);
        return out;
    }

    static long value(List<TradeCore.Entry> side) {
        long v = 0;
        for (TradeCore.Entry e : side) v += Math.max(0, PriceService.priceCd(e.stack()));
        return v;
    }

    private static void log(MinecraftServer server, Session s, ServerPlayer a, ServerPlayer b, List<TradeCore.Entry> ea, List<TradeCore.Entry> eb,
                            long va, long vb, long day) {
        CompoundTag e = new CompoundTag();
        e.putString("k", "phone_trade");
        e.putUUID("a", s.a);
        e.putUUID("b", s.b);
        e.putString("an", s.aName);
        e.putString("bn", s.bName);
        e.put("ga", ids(ea));
        e.put("gb", ids(eb));
        e.putLong("va", va);
        e.putLong("vb", vb);
        e.putLong("day", day);
        e.putLong("t", System.currentTimeMillis());
        FriendData.get(server).log(e);
        SocialServer.addHistory(server, s.a, hist("trade", ea, eb, va, s.bName));
        SocialServer.addHistory(server, s.b, hist("trade", eb, ea, vb, s.aName));
        TcgShop.LOGGER.info("Phone trade: {} gave {} ({}) <-> {} gave {} ({})", s.aName, ids(ea), va, s.bName, ids(eb), vb);
    }

    private static CompoundTag hist(String kind, List<TradeCore.Entry> gave, List<TradeCore.Entry> got, long value, String other) {
        CompoundTag h = new CompoundTag();
        h.putString("k", kind);
        h.putString("c", gave.isEmpty() ? "" : CardInfo.id(gave.get(0).stack()).toString());
        h.putInt("q", gave.size());
        h.putLong("p", value);
        h.putString("w", other);
        h.putString("got", got.isEmpty() ? "" : CardInfo.id(got.get(0).stack()).toString());
        h.putInt("gq", got.size());
        return h;
    }

    private static ListTag ids(List<TradeCore.Entry> side) {
        ListTag l = new ListTag();
        for (TradeCore.Entry e : side) l.add(StringTag.valueOf(CardInfo.id(e.stack()).toString()));
        return l;
    }

    // ------------------------------------------------------------------ closing / ticking

    /** Ends a session; actor = who ended it (no notice for them), null = the server (expiry, range). */
    private static void close(MinecraftServer server, Session s, String key, String arg, @Nullable UUID actor) {
        BY_ID.remove(s.id);
        BY_PLAYER.remove(s.a, s);
        BY_PLAYER.remove(s.b, s);
        for (UUID u : new UUID[]{s.a, s.b}) {
            ServerPlayer pl = server.getPlayerList().getPlayer(u);
            if (pl == null) continue;
            boolean involved = s.open || u.equals(s.a); // a pending invite only concerns the invitee's list
            if (involved && !u.equals(actor)) FriendSocial.notice(pl, "info", key, arg.isEmpty() ? s.otherName(u) : arg);
            sync(pl, "");
        }
    }

    static void leave(ServerPlayer p) {
        Session s = BY_PLAYER.get(p.getUUID());
        if (s != null) close(p.getServer(), s, "tcgshop.social.n.trade_left", p.getGameProfile().getName(), p.getUUID());
        List<Session> incoming = new ArrayList<>();
        for (Session x : BY_ID.values()) if (!x.open && x.b.equals(p.getUUID())) incoming.add(x);
        for (Session x : incoming) close(p.getServer(), x, "tcgshop.social.n.trade_left", p.getGameProfile().getName(), p.getUUID());
    }

    /** Once a second: expired invites, players who went out of range (non-friends). Sessions are few. */
    static void tick(MinecraftServer server) {
        if (BY_ID.isEmpty() || server.getTickCount() % 20 != 0) return;
        long now = server.overworld().getGameTime();
        for (Session s : new ArrayList<>(BY_ID.values())) {
            if (!s.open) {
                if (now > s.expires || now < s.expires - INVITE_TICKS - 20) close(server, s, "tcgshop.social.n.expired", "", null);
                continue;
            }
            String why = eligibility(server.getPlayerList().getPlayer(s.a), server.getPlayerList().getPlayer(s.b));
            if (why != null) close(server, s, why, "", null);
        }
    }

    // ------------------------------------------------------------------ sync

    private static void syncBoth(MinecraftServer server, Session s, String msg) {
        for (UUID u : new UUID[]{s.a, s.b}) {
            ServerPlayer pl = server.getPlayerList().getPlayer(u);
            if (pl != null && (s.open || u.equals(s.a))) sync(pl, msg);
        }
    }

    static void sync(ServerPlayer p, String msg) {
        FriendSocial.send(p, state(p, BY_PLAYER.get(p.getUUID()), msg));
    }

    /** k = trade: my session (state out | open | none), incoming invites, both sides with values, caps. */
    private static CompoundTag state(ServerPlayer p, @Nullable Session s, String msg) {
        MinecraftServer server = p.getServer();
        CompoundTag d = new CompoundTag();
        d.putString("k", "trade");
        d.putString("msg", msg == null ? "" : msg);
        int cap = FriendSocial.cfg().phoneTradesPerDay;
        d.putInt("left", FriendData.get(server).left(p.getUUID(), FriendData.TRADES, FriendSocial.day(server), cap));
        d.putInt("cap", cap);
        d.putInt("max", FriendSocial.cfg().phoneTradeMaxCards);
        d.putBoolean("remote", FriendSocial.cfg().remoteTradesEnabled);
        d.putInt("range", FriendSocial.cfg().phoneTradeNearbyRange);
        ListTag in = new ListTag();
        for (Session x : BY_ID.values()) {
            if (x.open || !x.b.equals(p.getUUID())) continue;
            CompoundTag c = new CompoundTag();
            c.putInt("id", x.id);
            c.putUUID("u", x.a);
            c.putString("n", x.aName);
            c.putString("want", x.want);
            in.add(c);
        }
        d.put("incoming", in);
        if (s == null) {
            d.putString("state", "none");
            return d;
        }
        UUID me = p.getUUID();
        int side = s.side(me);
        d.putString("state", s.open ? "open" : "out");
        d.putInt("sid", s.id);
        d.putUUID("partner", s.other(me));
        d.putString("pname", s.otherName(me));
        d.putBoolean("friends", SocialServer.areFriends(server, s.a, s.b));
        d.putInt("rev", s.table.rev());
        d.putBoolean("okMe", s.table.ok(side));
        d.putBoolean("okThem", s.table.ok(1 - side));
        d.putString("want", s.want);
        d.putBoolean("iWant", side == 0); // the inviter asked for "want"
        ListTag mine = new ListTag(), theirs = new ListTag();
        long give = 0, get = 0;
        for (TradeCore.Entry e : s.table.side(side)) {
            long v = Math.max(0, PriceService.priceCd(e.stack()));
            give += v;
            CompoundTag c = new CompoundTag();
            c.putString("key", e.key());
            c.put("st", e.stack().save(server.registryAccess()));
            c.putLong("v", v);
            mine.add(c);
        }
        for (TradeCore.Entry e : s.table.side(1 - side)) {
            long v = Math.max(0, PriceService.priceCd(e.stack()));
            get += v;
            CompoundTag c = new CompoundTag();
            c.put("st", e.stack().save(server.registryAccess()));
            c.putLong("v", v);
            theirs.add(c);
        }
        d.put("mine", mine);
        d.put("theirs", theirs);
        d.putLong("give", give);
        d.putLong("get", get);
        d.putString("verdict", TradeMeter.verdict(give, get, 0).key);
        return d;
    }

    private static ListTag stacks(ServerPlayer p, List<TradeCore.Entry> side) {
        ListTag l = new ListTag();
        for (TradeCore.Entry e : side) l.add(e.stack().save(p.registryAccess()));
        return l;
    }

    // ------------------------------------------------------------------ the real holder

    /** A player's side: inventory slots and their own General Binder; what they receive is filed at {@link #flush}. */
    static final class PlayerHolder implements TradeCore.Holder {
        private final ServerPlayer p;
        private BinderData d;
        private boolean resolved, binderTouched;
        private final IdentityHashMap<TradeCore.Entry, Integer> took = new IdentityHashMap<>();
        private final List<ItemStack> incoming = new ArrayList<>();

        PlayerHolder(ServerPlayer p) { this.p = p; }

        private BinderData binder() {
            if (!resolved) { resolved = true; d = CollectionService.ownedBinder(p); }
            return d;
        }

        private static boolean same(ItemStack have, ItemStack want) {
            return !have.isEmpty() && ItemStack.isSameItemSameComponents(have, want);
        }

        @Override
        public boolean take(TradeCore.Entry e) {
            if (e.inventory()) {
                Inventory inv = p.getInventory();
                int hint = e.slot(), at = -1;
                if (hint >= 0 && hint < 36 && same(inv.getItem(hint), e.stack())) at = hint;
                else for (int i = 0; i < 36; i++) if (same(inv.getItem(i), e.stack())) { at = i; break; } // moved inside the inventory
                if (at < 0) return false;
                inv.removeItem(at, 1);
                took.put(e, at);
                return true;
            }
            if (!e.binder() || binder() == null) return false;
            String k = e.binderKey();
            if (e.special()) {
                BinderData.Special sp = d.findSpecial(k);
                if (sp == null || !ItemStack.isSameItemSameComponents(sp.stack, e.stack())) return false;
                if (d.removeSpecial(sp, 1).isEmpty()) return false;
            } else if (d.remove(k, 1) != 1) return false;
            binderTouched = true;
            return true;
        }

        @Override
        public void undo(TradeCore.Entry e) {
            ItemStack back = e.stack().copyWithCount(1);
            if (e.inventory()) {
                Inventory inv = p.getInventory();
                Integer at = took.remove(e);
                if (at != null && inv.getItem(at).isEmpty()) inv.setItem(at, back);
                else if (at != null && same(inv.getItem(at), back) && inv.getItem(at).getCount() < inv.getItem(at).getMaxStackSize()) inv.getItem(at).grow(1);
                else inv.placeItemBackInInventory(back);
                return;
            }
            if (d == null) return;
            if (e.special()) d.addSpecial(back, 1);
            else d.add(e.binderKey(), 1);
        }

        @Override
        public void give(ItemStack st) {
            incoming.add(st);
        }

        /** Files what was received (General / Personal Binder, else the inventory) and syncs. */
        void flush() {
            if (binderTouched) BinderSlots.sync(p);
            if (!incoming.isEmpty()) {
                List<ItemStack> list = new ArrayList<>(incoming);
                incoming.clear();
                if (!CollectionService.store(p, list))
                    for (ItemStack st : list) if (!p.getInventory().add(st) && !st.isEmpty()) p.drop(st, false);
            }
            p.inventoryMenu.broadcastChanges();
        }
    }

    /** Selftest: number of live sessions. */
    static int sessions() {
        return new LinkedHashSet<>(BY_ID.values()).size();
    }
}
