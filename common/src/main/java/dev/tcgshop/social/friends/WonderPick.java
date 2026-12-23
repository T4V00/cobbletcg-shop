package dev.tcgshop.social.friends;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.BinderSlots;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.SocialServer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): Wonder Pick. Every pulled card (PullEvents: packs, sealed cases, error packs) goes into the puller's
 * recent pool (the last wonderPickPool card ids). Once per wonderPicksPerDay, a player opens a friend's pool: 5 cards
 * are dealt face down (fixed for that friend, day and pick, so reopening cannot reroll; 2.0.0: seeded with a server-only
 * secret and reshuffled after every pick, so the order can be neither computed nor replayed), the player picks one and gets a NEW
 * standard copy of it; the friend loses nothing and is not told. Not noteObtained (set rewards stay pull-only).
 */
public final class WonderPick {
    private WonderPick() {}

    public static final int HAND = 5;

    /** The 5 face-down cards dealt to a player (picker -> deal). */
    private record Deal(UUID friend, long day, List<String> cards) {}

    private static final Map<UUID, Deal> DEALS = new HashMap<>();

    static void forget(UUID p) { DEALS.remove(p); }

    static void clear() { DEALS.clear(); }

    /** PullEvents listener: standard ids of the pulled cards into the puller's pool. */
    static void onPull(ServerPlayer p, List<ItemStack> cards, List<Long> prices) {
        FriendData fd = FriendData.get(p.getServer());
        int cap = FriendSocial.cfg().wonderPickPool;
        for (ItemStack st : cards) {
            if (st.isEmpty() || !CardInfo.isCard(st) || dev.tcgshop.lategame.staff.Counterfeits.is(st)) continue;
            fd.addPull(p.getUUID(), CardInfo.id(st).toString(), cap);
        }
    }

    /** Pure: the hand dealt from a pool (distinct ids first, then repeats), deterministic for the seed. */
    public static List<String> deal(List<String> pool, long seed) {
        List<String> distinct = new ArrayList<>();
        for (String s : pool) if (!distinct.contains(s)) distinct.add(s);
        List<String> rest = new ArrayList<>(pool);
        Random r = new Random(seed);
        java.util.Collections.shuffle(distinct, r);
        List<String> out = new ArrayList<>();
        for (String s : distinct) { if (out.size() >= HAND) break; out.add(s); rest.remove(s); }
        java.util.Collections.shuffle(rest, r);
        for (String s : rest) { if (out.size() >= HAND) break; out.add(s); }
        return out;
    }

    /**
     * 2.0.0: server-only secret mixed into every hand, so a (modded) client cannot recompute the face-down order from
     * the public UUIDs and the day. Stable for this server run: reopening the same friend the same day still deals the
     * same hand (no reroll).
     */
    private static final long SECRET = new java.security.SecureRandom().nextLong();

    static long seed(UUID picker, UUID friend, long day) {
        return seed(picker, friend, day, 0);
    }

    /** 2.0.0: {@code used} = picks already used today, so after a reveal the next hand of that friend is reshuffled. */
    static long seed(UUID picker, UUID friend, long day, int used) {
        long h = SECRET;
        h = mix(h ^ picker.getMostSignificantBits());
        h = mix(h ^ picker.getLeastSignificantBits());
        h = mix(h ^ friend.getMostSignificantBits());
        h = mix(h ^ friend.getLeastSignificantBits());
        h = mix(h ^ day);
        return mix(h ^ used);
    }

    private static long mix(long z) { // SplitMix64 finaliser
        z += 0x9E3779B97F4A7C15L;
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    static void handle(ServerPlayer p, CompoundTag d) {
        switch (d.getString("a")) {
            case "wonder_friends" -> friends(p);
            case "wonder_open" -> { if (d.hasUUID("friend")) open(p, d.getUUID("friend")); }
            case "wonder_pick" -> pick(p, d.getInt("idx"));
            default -> {}
        }
    }

    private static int left(ServerPlayer p) {
        MinecraftServer s = p.getServer();
        return FriendData.get(s).left(p.getUUID(), FriendData.WONDER, FriendSocial.day(s), FriendSocial.cfg().wonderPicksPerDay);
    }

    /** k = wonder_friends: each friend with the size of their pool, plus my picks left today. */
    private static void friends(ServerPlayer p) {
        MinecraftServer server = p.getServer();
        FriendData fd = FriendData.get(server);
        ListTag l = new ListTag();
        for (UUID f : SocialServer.friendsOf(server, p.getUUID())) {
            CompoundTag c = new CompoundTag();
            c.putUUID("u", f);
            c.putString("n", SocialServer.nameOf(server, f));
            c.putBoolean("on", server.getPlayerList().getPlayer(f) != null);
            c.putInt("pool", fd.recentPulls(f).size());
            l.add(c);
        }
        CompoundTag d = new CompoundTag();
        d.putString("k", "wonder_friends");
        d.put("list", l);
        d.putInt("left", left(p));
        d.putInt("cap", FriendSocial.cfg().wonderPicksPerDay);
        FriendSocial.send(p, d);
    }

    private static void open(ServerPlayer p, UUID friend) {
        MinecraftServer server = p.getServer();
        if (!SocialServer.areFriends(server, p.getUUID(), friend)) { FriendSocial.notice(p, "error", "tcgshop.social.n.friends_needed"); return; }
        if (left(p) <= 0) { FriendSocial.notice(p, "error", "tcgshop.social.n.cap_wonder"); return; }
        long day = FriendSocial.day(server);
        Deal deal = DEALS.get(p.getUUID());
        if (deal == null || !deal.friend().equals(friend) || deal.day() != day) {
            List<String> pool = FriendData.get(server).recentPulls(friend);
            if (pool.isEmpty()) { FriendSocial.notice(p, "error", "tcgshop.social.n.wonder_empty", SocialServer.nameOf(server, friend)); return; }
            int used = Math.max(0, FriendSocial.cfg().wonderPicksPerDay - left(p)); // 2.0.0: new order after each pick
            deal = new Deal(friend, day, deal(pool, seed(p.getUUID(), friend, day, used)));
            DEALS.put(p.getUUID(), deal);
        }
        CompoundTag d = new CompoundTag();
        d.putString("k", "wonder");
        d.putUUID("friend", friend);
        d.putString("n", SocialServer.nameOf(server, friend));
        d.putInt("count", deal.cards().size());
        d.putInt("picked", -1);
        d.putInt("left", left(p));
        FriendSocial.send(p, d);
    }

    private static void pick(ServerPlayer p, int idx) {
        MinecraftServer server = p.getServer();
        Deal deal = DEALS.get(p.getUUID());
        long day = FriendSocial.day(server);
        if (deal == null || deal.day() != day || idx < 0 || idx >= deal.cards().size()) { FriendSocial.notice(p, "error", "tcgshop.social.n.expired"); return; }
        if (!SocialServer.areFriends(server, p.getUUID(), deal.friend())) { FriendSocial.notice(p, "error", "tcgshop.social.n.friends_needed"); return; }
        FriendData fd = FriendData.get(server);
        if (!fd.tryUse(p.getUUID(), FriendData.WONDER, day, FriendSocial.cfg().wonderPicksPerDay)) { FriendSocial.notice(p, "error", "tcgshop.social.n.cap_wonder"); return; }
        DEALS.remove(p.getUUID());
        String id = deal.cards().get(idx);
        ItemStack card = BinderSlots.stackFor(id, 1);
        if (card.isEmpty()) { TcgShop.LOGGER.warn("Wonder Pick: unknown card {} in a pool", id); return; }
        List<ItemStack> give = new ArrayList<>();
        give.add(card.copy());
        if (!CollectionService.store(p, give)) for (ItemStack st : give) if (!p.getInventory().add(st) && !st.isEmpty()) p.drop(st, false);
        String friendName = SocialServer.nameOf(server, deal.friend());
        long value = Math.max(0, PriceService.priceCd(card));
        CompoundTag h = new CompoundTag();
        h.putString("k", "wonder");
        h.putString("c", id);
        h.putInt("q", 1);
        h.putLong("p", value);
        h.putString("w", friendName);
        SocialServer.addHistory(server, p.getUUID(), h);
        CompoundTag lg = h.copy();
        lg.putUUID("a", p.getUUID());
        lg.putUUID("b", deal.friend());
        lg.putLong("day", day);
        lg.putLong("t", System.currentTimeMillis());
        fd.log(lg);
        TcgShop.LOGGER.info("Wonder Pick: {} picked {} from {}'s pulls", p.getName().getString(), id, friendName);
        CompoundTag d = new CompoundTag();
        d.putString("k", "wonder");
        d.putUUID("friend", deal.friend());
        d.putString("n", friendName);
        d.putInt("count", deal.cards().size());
        d.putInt("picked", idx);
        ListTag ids = new ListTag();
        for (String s : deal.cards()) ids.add(StringTag.valueOf(s));
        d.put("cards", ids);
        d.putInt("left", left(p));
        FriendSocial.send(p, d);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.8f);
        CardAdvancements.grant(p, "social_wonder_pick");
    }
}
