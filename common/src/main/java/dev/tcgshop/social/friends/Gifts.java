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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/**
 * 2.0.0 (Phase 6): gifts. A player sends 1..phoneTradeMaxCards standard copies from their General Binder to a friend
 * (giftsPerDay per in-game day). The cards leave the giver's Binder at once; an online friend gets them filed straight
 * away, an offline friend gets them on their next join ({@link FriendData} pending list). A gift message (kind gift)
 * tells the friend in both cases. Gifts never count as "obtained from the game" (no noteObtained: set rewards
 * stay pull-only). Each card carries CUSTOM_DATA tcgshop_gift_from (the giver's name, shown in the tooltip while it
 * sits in an inventory; a General Binder files plain cards by id, so the mark goes once filed).
 */
public final class Gifts {
    private Gifts() {}

    public static final String GIFT_FROM = "tcgshop_gift_from";

    static void handle(ServerPlayer p, CompoundTag d) {
        if (!d.hasUUID("to")) return;
        List<String> ids = new ArrayList<>();
        ListTag l = d.getList("ids", Tag.TAG_STRING);
        for (int i = 0; i < l.size() && i < 32; i++) ids.add(l.getString(i));
        gift(p, d.getUUID("to"), ids);
    }

    /** Validates and sends a gift. Returns true when it was sent. */
    static boolean gift(ServerPlayer p, UUID to, List<String> ids) {
        MinecraftServer server = p.getServer();
        var cfg = FriendSocial.cfg();
        if (to.equals(p.getUUID())) { FriendSocial.notice(p, "error", "tcgshop.social.n.self"); return false; }
        if (!SocialServer.areFriends(server, p.getUUID(), to)) { FriendSocial.notice(p, "error", "tcgshop.social.n.friends_needed"); return false; }
        if (ids.isEmpty() || ids.size() > cfg.phoneTradeMaxCards) { FriendSocial.notice(p, "error", "tcgshop.social.n.too_many"); return false; }
        long day = FriendSocial.day(server);
        FriendData fd = FriendData.get(server);
        if (fd.left(p.getUUID(), FriendData.GIFTS, day, cfg.giftsPerDay) <= 0) { FriendSocial.notice(p, "error", "tcgshop.social.n.cap_gifts", cfg.giftsPerDay); return false; }
        boolean online = server.getPlayerList().getPlayer(to) != null;
        if (!online && fd.pendingCount(to) + ids.size() > FriendData.MAX_PENDING) { FriendSocial.notice(p, "error", "tcgshop.social.n.gift_full"); return false; }
        BinderData b = CollectionService.ownedBinder(p);
        if (b == null) { FriendSocial.notice(p, "error", "tcgshop.social.n.no_binder"); return false; }
        Map<String, Integer> want = new LinkedHashMap<>();
        for (String id : ids) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            if (rl == null || !CardInfo.isCard(rl)) { FriendSocial.notice(p, "error", "tcgshop.social.n.bad_card"); return false; }
            want.merge(id, 1, Integer::sum);
        }
        for (Map.Entry<String, Integer> e : want.entrySet()) {
            ItemStack probe = BinderSlots.stackFor(e.getKey(), 1);
            if (b.count(e.getKey()) < e.getValue() || probe.isEmpty()) { FriendSocial.notice(p, "error", "tcgshop.social.n.not_owned"); return false; }
            if (dev.tcgshop.entity.CollectorTheft.isHot(server, probe)) { FriendSocial.notice(p, "error", "tcgshop.collector_theft.hot"); return false; }
        }
        // take everything (same tick; checked above, re-checked by remove's return value)
        Map<String, Integer> taken = new LinkedHashMap<>();
        for (Map.Entry<String, Integer> e : want.entrySet()) {
            int got = b.remove(e.getKey(), e.getValue());
            if (got > 0) taken.put(e.getKey(), got);
            if (got < e.getValue()) {
                taken.forEach(b::add);
                FriendSocial.notice(p, "error", "tcgshop.social.n.not_owned");
                return false;
            }
        }
        BinderSlots.sync(p);
        fd.tryUse(p.getUUID(), FriendData.GIFTS, day, Integer.MAX_VALUE);
        String fromName = p.getGameProfile().getName();
        List<ItemStack> cards = new ArrayList<>();
        long value = 0;
        for (Map.Entry<String, Integer> e : taken.entrySet())
            for (int i = 0; i < e.getValue(); i++) {
                ItemStack st = mark(BinderSlots.stackFor(e.getKey(), 1), fromName);
                value += Math.max(0, PriceService.priceCd(st));
                cards.add(st);
            }
        String toName = SocialServer.nameOf(server, to);
        if (online) deliver(server.getPlayerList().getPlayer(to), cards);
        else for (ItemStack st : cards) fd.addPending(to, new FriendData.Pending(fromName, p.getUUID(), st));
        // the message (stored either way: the friend reads it whenever they are back)
        CompoundTag extra = new CompoundTag();
        extra.put("st", cards.get(0).copyWithCount(1).save(server.registryAccess()));
        extra.putInt("n", cards.size());
        ListTag idl = new ListTag();
        for (ItemStack st : cards) idl.add(StringTag.valueOf(CardInfo.id(st).toString()));
        extra.put("ids", idl);
        extra.putBoolean("pending", !online);
        extra.putUUID("from", p.getUUID());
        PhoneMessages.sendFull(server, to, PhoneMessages.SENDER_PLAYER, fromName, p.getUUID(), "",
                Component.translatable("tcgshop.msg.share.gift_body", fromName, cards.size(), cards.get(0).getHoverName()), false, "gift", extra);
        // log
        CompoundTag h = new CompoundTag();
        h.putString("k", "gift_sent");
        h.putString("c", CardInfo.id(cards.get(0)).toString());
        h.putInt("q", cards.size());
        h.putLong("p", value);
        h.putString("w", toName);
        SocialServer.addHistory(server, p.getUUID(), h);
        CompoundTag h2 = h.copy();
        h2.putString("k", "gift_got");
        h2.putString("w", fromName);
        SocialServer.addHistory(server, to, h2);
        CompoundTag lg = new CompoundTag();
        lg.putString("k", "gift");
        lg.putUUID("a", p.getUUID());
        lg.putUUID("b", to);
        lg.putString("an", fromName);
        lg.putString("bn", toName);
        lg.put("ga", idl.copy());
        lg.putLong("va", value);
        lg.putLong("day", day);
        lg.putLong("t", System.currentTimeMillis());
        fd.log(lg);
        TcgShop.LOGGER.info("Gift: {} -> {} ({}): {} ({})", fromName, toName, online ? "online" : "pending", idl, value);
        FriendSocial.notice(p, "success", online ? "tcgshop.social.n.gift_sent" : "tcgshop.social.n.gift_sent_offline", toName, cards.size());
        p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.6f, 1.4f);
        CardAdvancements.grant(p, "social_gift_first");
        return true;
    }

    /** One copy with the giver's name (tooltip only). */
    static ItemStack mark(ItemStack st, String fromName) {
        if (st.isEmpty()) return st;
        CustomData.update(DataComponents.CUSTOM_DATA, st, tag -> tag.putString(GIFT_FROM, fromName));
        return st;
    }

    /** Gives received cards: General / Personal Binder, else the inventory (else dropped at the feet). */
    static void deliver(ServerPlayer to, List<ItemStack> cards) {
        if (to == null || cards.isEmpty()) return;
        List<ItemStack> list = new ArrayList<>();
        for (ItemStack st : cards) list.add(st.copy());
        if (!CollectionService.store(to, list))
            for (ItemStack st : list) if (!to.getInventory().add(st) && !st.isEmpty()) to.drop(st, false);
        to.inventoryMenu.broadcastChanges();
        to.playNotifySound(SoundEvents.NOTE_BLOCK_CHIME.value(), SoundSource.PLAYERS, 0.7f, 1.6f);
    }

    /** Join: hands over the gifts that waited while the player was offline. */
    static void onJoin(ServerPlayer p) {
        FriendData fd = FriendData.get(p.getServer());
        if (fd.pendingCount(p.getUUID()) == 0) return;
        List<FriendData.Pending> list = fd.drainPending(p.getUUID());
        List<ItemStack> cards = new ArrayList<>();
        for (FriendData.Pending g : list) cards.add(g.stack());
        deliver(p, cards);
        FriendSocial.notice(p, "success", "tcgshop.social.n.gifts_waiting", cards.size());
        TcgShop.LOGGER.info("Gift: delivered {} pending card(s) to {}", cards.size(), p.getName().getString());
    }
}
