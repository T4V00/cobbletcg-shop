package dev.tcgshop.social.friends.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.binder.PersonalBinderData;
import dev.tcgshop.binder.PersonalBinderMeta;
import dev.tcgshop.client.ClientSocial;
import dev.tcgshop.social.friends.FriendPayloads;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): client entry points of the friends features, for the binders, CardZoom and the phone apps. Every
 * call only asks the server (friend_act); the server decides and answers through friend_sync / Messages.
 */
public final class SocialClientApi {
    private SocialClientApi() {}

    public record Friend(UUID id, String name, boolean online) {}

    public record Owner(UUID id, String name, boolean online, int copies) {}

    private static CompoundTag friendsTag;
    private static List<Friend> friendsCache = List.of();
    private static long lastRefresh;
    /** card id -> owners (LRU, 256 ids); a missing id = pending / unknown. */
    private static final Map<String, List<Owner>> OWNERS = new LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<Owner>> e) { return size() > 256; }
    };
    private static final Map<String, Long> OWNERS_ASKED = new HashMap<>();

    // ------------------------------------------------------------------ friends

    /** Last friends sync (ClientSocial.friends); call {@link #refresh} to ask again. Online friends first, then by name. */
    public static List<Friend> friends() {
        CompoundTag t = ClientSocial.friends;
        if (!t.contains("friends")) refresh(); // never synced this session (the Friends app was not opened yet): ask once every 3 s
        if (t != friendsTag) {
            friendsTag = t;
            List<Friend> out = new ArrayList<>();
            ListTag l = t.getList("friends", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompound(i);
                if (c.hasUUID("u")) out.add(new Friend(c.getUUID("u"), c.getString("n"), c.getBoolean("on")));
            }
            out.sort((a, b) -> a.online() != b.online() ? (a.online() ? -1 : 1) : a.name().compareToIgnoreCase(b.name()));
            friendsCache = Collections.unmodifiableList(out);
        }
        return friendsCache;
    }

    /** Asks the server for the friend list again (at most every 3 s). */
    public static void refresh() {
        long now = System.currentTimeMillis();
        if (now - lastRefresh < 3000 && now >= lastRefresh) return;
        if (Minecraft.getInstance().getConnection() == null) return;
        lastRefresh = now;
        ClientSocial.act("friends", "refresh");
    }

    // ------------------------------------------------------------------ friends who own this

    /** Server counts copies in each friend's General Binder(s), online or not; at most one request per second per id. */
    public static void requestOwners(String cardId) {
        if (cardId == null || cardId.isEmpty()) return;
        long now = System.currentTimeMillis();
        Long last = OWNERS_ASKED.get(cardId);
        if (last != null && now - last < 1000 && now >= last) return;
        if (OWNERS_ASKED.size() > 512) OWNERS_ASKED.clear();
        OWNERS_ASKED.put(cardId, now);
        CompoundTag d = act("owners");
        d.putString("id", cardId);
        send(d);
    }

    /** null = pending / unknown; friends with 0 copies are left out. */
    @Nullable
    public static List<Owner> owners(String cardId) {
        return OWNERS.get(cardId);
    }

    // ------------------------------------------------------------------ share / gift / offer

    /** Friend picker -> share_card (a snapshot of this copy; the server checks you own it). */
    public static void shareCard(ItemStack card) {
        if (card == null || card.isEmpty()) return;
        ItemStack one = card.copyWithCount(1);
        FriendPickScreen.open(Component.translatable("tcgshop.social.pick.share_card"), f -> {
            CompoundTag st = save(one);
            if (st == null) return;
            CompoundTag d = act("share_card");
            d.putUUID("to", f.id());
            d.put("st", st);
            send(d);
        });
    }

    /** Page (in the meta's layout) of a Personal Binder -> share_page. */
    public static void sharePage(PersonalBinderData data, @Nullable PersonalBinderMeta meta, int page) {
        if (data == null) return;
        int layout = PersonalBinderMeta.layoutOf(meta);
        int first = Math.max(0, page) * layout;
        ListTag slots = new ListTag();
        CompoundTag sp = new CompoundTag();
        for (int i = 0; i < layout; i++) {
            int idx = first + i;
            String s = idx < data.slots().size() && !data.isLocked(idx) ? data.slots().get(idx) : "";
            slots.add(StringTag.valueOf(s == null ? "" : s));
            ItemStack special = idx < data.slots().size() ? data.special(idx) : null;
            if (special != null && !special.isEmpty() && s != null && !s.isEmpty() && !s.startsWith("wish:")) {
                CompoundTag t = save(special.copyWithCount(1));
                if (t != null) sp.put(String.valueOf(i), t);
            }
        }
        String name = meta == null ? "" : meta.pageName(first);
        FriendPickScreen.open(Component.translatable("tcgshop.social.pick.share_page"), f -> {
            CompoundTag d = act("share_page");
            d.putUUID("to", f.id());
            d.putInt("layout", layout);
            d.putString("name", name == null ? "" : name);
            d.put("slots", slots.copy());
            d.put("sp", sp.copy());
            d.putString("bg", data.background());
            d.putString("pattern", data.pattern());
            d.putString("palette", data.palette());
            send(d);
        });
    }

    /** 2.0.0: most cards one gift can carry (SocialConfig.phoneTradeMaxCards is clamped to 1..9). */
    public static final int GIFT_MAX = 9;

    /** Friend picker -> gift of these General Binder copies (card ids; one entry per copy). */
    public static void gift(List<String> cardIds) {
        if (cardIds == null || cardIds.isEmpty()) return;
        // 2.0.0: never more than the server accepts (phoneTradeMaxCards, at most 9): a Ctrl+A selection of thousands of
        // ids overflowed the serverbound packet limit and disconnected the player
        if (cardIds.size() > GIFT_MAX) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) mc.player.displayClientMessage(Component.translatable("tcgshop.social.n.too_many")
                    .withStyle(net.minecraft.ChatFormatting.RED), true);
            return;
        }
        List<String> ids = List.copyOf(cardIds);
        FriendPickScreen.open(Component.translatable("tcgshop.social.pick.gift", ids.size()), f -> {
            CompoundTag d = act("gift");
            d.putUUID("to", f.id());
            ListTag l = new ListTag();
            for (String id : ids) l.add(StringTag.valueOf(id));
            d.put("ids", l);
            send(d);
        });
    }

    /** Opens the Trade app with these cards (General Binder copies) as my side; the player then picks who to trade with. */
    public static void offer(List<String> cardIds) {
        List<String> keys = new ArrayList<>();
        if (cardIds != null) for (String id : cardIds) keys.add(id.startsWith("#") ? "binder:" + id.substring(1) : "binder:" + id);
        TradeApp.prepare(keys, null, "");
        dev.tcgshop.client.screen.PhoneScreen.openTo("trade");
    }

    /** Opens the Trade app and invites that friend, asking for that card. */
    public static void makeOffer(UUID friend, String wantCardId) {
        TradeApp.prepare(List.of(), friend, wantCardId == null ? "" : wantCardId);
        dev.tcgshop.client.screen.PhoneScreen.openTo("trade");
    }

    // ------------------------------------------------------------------ network

    static CompoundTag act(String a) {
        CompoundTag d = new CompoundTag();
        d.putString("a", a);
        return d;
    }

    static void send(CompoundTag d) {
        if (Minecraft.getInstance().getConnection() == null) return;
        ClientPlatform.INSTANCE.send(new FriendPayloads.Act(d));
    }

    @Nullable
    static CompoundTag save(ItemStack st) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || st.isEmpty()) return null;
        return (CompoundTag) st.save(mc.level.registryAccess());
    }

    static ItemStack load(CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || t == null || t.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.parseOptional(mc.level.registryAccess(), t);
    }

    /** friend_sync from the server (client thread). */
    static void accept(CompoundTag d) {
        switch (d.getString("k")) {
            case "owners" -> {
                List<Owner> out = new ArrayList<>();
                ListTag l = d.getList("list", Tag.TAG_COMPOUND);
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag c = l.getCompound(i);
                    if (c.hasUUID("u")) out.add(new Owner(c.getUUID("u"), c.getString("n"), c.getBoolean("on"), c.getInt("c")));
                }
                out.sort((a, b) -> Integer.compare(b.copies(), a.copies()));
                OWNERS.put(d.getString("id"), Collections.unmodifiableList(out));
            }
            case "trade" -> TradeApp.accept(d);
            case "wonder", "wonder_friends" -> WonderApp.accept(d);
            default -> {}
        }
    }

    static void reset() {
        OWNERS.clear();
        OWNERS_ASKED.clear();
        friendsTag = null;
        friendsCache = List.of();
        lastRefresh = 0;
        TradeApp.reset();
        WonderApp.reset();
    }
}
