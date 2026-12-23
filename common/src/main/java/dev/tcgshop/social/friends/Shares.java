package dev.tcgshop.social.friends;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.BinderRegistry;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.shop.SocialServer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): sharing. A card snapshot (share_card) or one read-only Personal Binder page (share_page) is sent to a
 * friend as a Messages item; both are checked against what the sender really owns, so a share never shows a card the
 * sender does not have. Also "friends who own this": copies of a card in each friend's General Binder(s), online or not.
 * Nothing here moves a card.
 */
public final class Shares {
    private Shares() {}

    /** Longest page name / style id accepted. */
    static final int MAX_NAME = 24, MAX_STYLE = 48;
    private static final Map<UUID, Long> LAST_OWNERS = new HashMap<>();
    /** 2.0.0: last share_card / share_page per player (ms): the ownership walk is not free, one share per 500 ms. */
    private static final Map<UUID, Long> LAST_SHARE = new HashMap<>();
    private static final long SHARE_GAP_MS = 500;

    static void forget(UUID p) {
        LAST_OWNERS.remove(p);
        LAST_SHARE.remove(p);
    }

    static void clear() {
        LAST_OWNERS.clear();
        LAST_SHARE.clear();
    }

    static void handle(ServerPlayer p, CompoundTag d) {
        switch (d.getString("a")) {
            case "owners" -> owners(p, d.getString("id"));
            case "share_card" -> { if (d.hasUUID("to") && shareGap(p)) shareCard(p, d.getUUID("to"), d.getCompound("st")); }
            case "share_page" -> { if (d.hasUUID("to") && shareGap(p)) sharePage(p, d.getUUID("to"), d); }
            default -> {}
        }
    }

    /** 2.0.0: packet-spam guard of the shares (checked before any ownership work). */
    private static boolean shareGap(ServerPlayer p) {
        long now = System.currentTimeMillis();
        Long last = LAST_SHARE.get(p.getUUID());
        if (last != null && now - last < SHARE_GAP_MS && now >= last) return false;
        LAST_SHARE.put(p.getUUID(), now);
        return true;
    }

    // ------------------------------------------------------------------ friends who own this

    private static void owners(ServerPlayer p, String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !CardInfo.isCard(rl)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_OWNERS.get(p.getUUID());
        if (last != null && now - last < 150 && now >= last) return; // packet spam (the client asks at most once a second per card)
        LAST_OWNERS.put(p.getUUID(), now);
        MinecraftServer server = p.getServer();
        ListTag l = new ListTag();
        BinderRegistry reg = BinderRegistry.get(server);
        for (UUID f : SocialServer.friendsOf(server, p.getUUID())) {
            int n = 0;
            for (BinderData b : reg.ownedBy(f)) n += copies(b, id);
            if (n <= 0) continue;
            CompoundTag c = new CompoundTag();
            c.putUUID("u", f);
            c.putString("n", SocialServer.nameOf(server, f));
            c.putBoolean("on", server.getPlayerList().getPlayer(f) != null);
            c.putInt("c", n);
            l.add(c);
        }
        CompoundTag d = new CompoundTag();
        d.putString("k", "owners");
        d.putString("id", id);
        d.put("list", l);
        FriendSocial.send(p, d);
    }

    /** Copies of that card id in one General Binder (plain + special copies). */
    static int copies(BinderData b, String id) {
        int n = b.count(id);
        for (BinderData.Special s : b.specials)
            if (s.count > 0 && !s.stack.isEmpty() && CardInfo.isCard(s.stack) && CardInfo.id(s.stack).toString().equals(id)) n += s.count;
        return n;
    }

    // ------------------------------------------------------------------ shares

    /** Common checks: friend, daily cap. Returns the friend's name or null (notice sent). */
    @Nullable
    private static String allowed(ServerPlayer p, UUID to) {
        MinecraftServer server = p.getServer();
        if (to.equals(p.getUUID())) { FriendSocial.notice(p, "error", "tcgshop.social.n.self"); return null; }
        if (!SocialServer.areFriends(server, p.getUUID(), to)) { FriendSocial.notice(p, "error", "tcgshop.social.n.friends_needed"); return null; }
        var cfg = FriendSocial.cfg();
        if (FriendData.get(server).left(p.getUUID(), FriendData.SHARES, FriendSocial.day(server), cfg.sharesPerDay) <= 0) {
            FriendSocial.notice(p, "error", "tcgshop.social.n.cap_shares", cfg.sharesPerDay);
            return null;
        }
        return SocialServer.nameOf(server, to);
    }

    /** The one-copy stack the player owns that equals want (same item and components), or EMPTY. */
    static ItemStack ownedMatch(ServerPlayer p, ItemStack want) {
        return ownedMatches(p, List.of(want)).get(0);
    }

    /**
     * 2.0.0: {@link #ownedMatch} for several stacks in ONE walk of the collection (was one full walk per stack).
     * Same order as wants; EMPTY where not owned.
     */
    static List<ItemStack> ownedMatches(ServerPlayer p, List<ItemStack> wants) {
        int n = wants.size();
        ItemStack[] one = new ItemStack[n], hit = new ItemStack[n];
        int[] open = {0};
        for (int i = 0; i < n; i++) {
            ItemStack w = wants.get(i);
            hit[i] = ItemStack.EMPTY;
            one[i] = w.isEmpty() || !CardInfo.isCard(w) ? null : w.copyWithCount(1);
            if (one[i] != null) open[0]++;
        }
        if (open[0] > 0) CollectionService.forEachOwned(p, st -> {
            if (open[0] <= 0) return;
            for (int i = 0; i < n; i++) {
                if (one[i] == null || !hit[i].isEmpty() || !ItemStack.isSameItemSameComponents(st, one[i])) continue;
                hit[i] = st.copyWithCount(1);
                open[0]--;
            }
        });
        return java.util.Arrays.asList(hit);
    }

    static void shareCard(ServerPlayer p, UUID to, CompoundTag stTag) {
        MinecraftServer server = p.getServer();
        String toName = allowed(p, to); // 2.0.0: the cheap checks (friend, daily cap) before the ownership walk
        if (toName == null) return;
        ItemStack want = ItemStack.parseOptional(server.registryAccess(), stTag);
        ItemStack snap = ownedMatch(p, want);
        if (snap.isEmpty()) { FriendSocial.notice(p, "error", "tcgshop.social.n.not_owned"); return; }
        FriendData.get(server).tryUse(p.getUUID(), FriendData.SHARES, FriendSocial.day(server), Integer.MAX_VALUE);
        String name = p.getGameProfile().getName();
        CompoundTag extra = new CompoundTag();
        extra.put("st", snap.save(server.registryAccess()));
        extra.putString("id", CardInfo.id(snap).toString());
        extra.putUUID("from", p.getUUID());
        PhoneMessages.sendFull(server, to, PhoneMessages.SENDER_PLAYER, name, p.getUUID(), "",
                Component.translatable("tcgshop.msg.share.card_body", name, snap.getHoverName()), false, "share_card", extra);
        FriendSocial.notice(p, "success", "tcgshop.social.n.shared", toName);
    }

    private static boolean styleOk(String s) {
        return s.length() <= MAX_STYLE && s.matches("[a-z0-9_:.\\-/]*");
    }

    static void sharePage(ServerPlayer p, UUID to, CompoundTag d) {
        MinecraftServer server = p.getServer();
        int layout = d.getInt("layout");
        if (layout != 4 && layout != 9 && layout != 12) return;
        ListTag sl = d.getList("slots", Tag.TAG_STRING);
        if (sl.size() != layout) return;
        String bg = d.getString("bg"), pattern = d.getString("pattern"), palette = d.getString("palette");
        if (!styleOk(bg) || !styleOk(pattern) || !styleOk(palette)) return;
        String pageName = PhoneMessagesClean.clean(d.getString("name"), MAX_NAME);
        String toName = allowed(p, to); // 2.0.0: the cheap checks (friend, daily cap) before the ownership work
        if (toName == null) return;
        Map<String, Integer> have = CollectionService.storedCopies(p);
        for (int i = 0; i < 36; i++) { // + inventory, like ownedCopies
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty() && CardInfo.isCard(st)) have.merge(CardInfo.id(st).toString(), st.getCount(), Integer::sum);
        }
        ListTag slots = new ListTag();
        Map<String, Integer> used = new HashMap<>();
        for (int i = 0; i < layout; i++) {
            String s = sl.getString(i);
            String id = s.startsWith("wish:") ? s.substring(5) : s;
            if (!id.isEmpty()) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null || !CardInfo.isCard(rl)) { FriendSocial.notice(p, "error", "tcgshop.social.n.bad_card"); return; }
                if (!s.startsWith("wish:") && used.merge(id, 1, Integer::sum) > have.getOrDefault(id, 0)) {
                    FriendSocial.notice(p, "error", "tcgshop.social.n.not_owned");
                    return;
                }
            }
            slots.add(StringTag.valueOf(s));
        }
        CompoundTag spIn = d.getCompound("sp"), sp = new CompoundTag();
        if (spIn.size() > layout) return; // 2.0.0: at most one special stack per pocket
        List<String> keys = new ArrayList<>();
        List<ItemStack> wants = new ArrayList<>();
        for (String k : spIn.getAllKeys()) {
            int idx;
            try { idx = Integer.parseInt(k); } catch (NumberFormatException e) { return; }
            if (idx < 0 || idx >= layout) return;
            String slot = sl.getString(idx);
            ItemStack want = ItemStack.parseOptional(server.registryAccess(), spIn.getCompound(k));
            if (want.isEmpty() || slot.isEmpty() || slot.startsWith("wish:") || !CardInfo.id(want).toString().equals(slot)) return;
            keys.add(k);
            wants.add(want);
        }
        List<ItemStack> snaps = ownedMatches(p, wants); // 2.0.0: one collection walk for all special pockets
        for (int i = 0; i < keys.size(); i++) {
            ItemStack snap = snaps.get(i);
            if (snap.isEmpty()) { FriendSocial.notice(p, "error", "tcgshop.social.n.not_owned"); return; }
            sp.put(keys.get(i), snap.save(server.registryAccess()));
        }
        FriendData.get(server).tryUse(p.getUUID(), FriendData.SHARES, FriendSocial.day(server), Integer.MAX_VALUE);
        String name = p.getGameProfile().getName();
        CompoundTag extra = new CompoundTag();
        extra.putUUID("owner", p.getUUID());
        extra.putString("ownerName", name);
        extra.putInt("layout", layout);
        extra.putString("name", pageName);
        extra.put("slots", slots);
        extra.put("sp", sp);
        extra.putString("bg", bg);
        extra.putString("pattern", pattern);
        extra.putString("palette", palette);
        PhoneMessages.sendFull(server, to, PhoneMessages.SENDER_PLAYER, name, p.getUUID(), "",
                pageName.isEmpty() ? Component.translatable("tcgshop.msg.share.page_body", name)
                        : Component.translatable("tcgshop.msg.share.page_body_named", name, pageName), false, "share_page", extra);
        FriendSocial.notice(p, "success", "tcgshop.social.n.shared", toName);
    }

    /** Player text cleaning (same rules as PhoneMessages.clean, which is package-private). */
    static final class PhoneMessagesClean {
        static String clean(String s, int max) {
            if (s == null) return "";
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < s.length() && b.length() < max; i++) {
                char c = s.charAt(i);
                if (c == '§' || Character.isISOControl(c)) continue;
                b.append(c);
            }
            return b.toString().trim();
        }
    }

    /** Selftest helper. */
    static List<String> styleSamples() {
        return new ArrayList<>(List.of("none", "classic_red"));
    }
}
