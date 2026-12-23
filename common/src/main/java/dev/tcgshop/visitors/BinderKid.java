package dev.tcgshop.visitors;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CardPools;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.trade.TradeMeter;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.0.0 (Phase 6): the Kid with a binder offers trade-ups: one better card (rare or above, an unlocked set) for 2 or 3
 * of your commons/uncommons from your inventory, always FAIR by market value (TradeMeter band 95%..110%).
 * Flow: talk -> offer (confirmed on the client) -> {@link #answer}: on the server thread every slot must still hold the
 * same cards, the values are priced again and must still be fair, the daily cap is checked, then all cards are taken
 * and only then the kid's card is given (kidTradesPerDay; logged).
 */
public final class BinderKid {
    private BinderKid() {}

    public static final int MIN_CARDS = 2, MAX_CARDS = 3;
    /** Random cards the kid looks at for an offer (cheap: prices are memoized). */
    static final int SAMPLES = 300;
    /** 2.0.0: server-only salt of the offer seed (see talk). */
    private static final long SECRET = new java.security.SecureRandom().nextLong();

    /** A card from the player's inventory the kid would take (common family, plain copy). */
    static boolean tradable(MinecraftServer s, ItemStack st) {
        if (!CardInfo.isCard(st) || Rarity.of(st).family != Rarity.Family.COMMON) return false;
        if (SignedCards.isSigned(st) || dev.tcgshop.grading.Grading.grade(st) > 0 || dev.tcgshop.grading.Grading.isDamaged(st)) return false;
        if (dev.tcgshop.lategame.cards.CardExtras.isSpecial(st)) return false;
        return !dev.tcgshop.entity.CollectorTheft.isHot(s, st);
    }

    /**
     * Pure: which of these unit values (indices) to give for a card worth get, 2..3 of them, FAIR (95%..110%); duplicates
     * (preferred) first. null = no fair pick.
     */
    @Nullable
    public static List<Integer> plan(long[] values, boolean[] preferred, long get) {
        if (get <= 0 || values.length < MIN_CARDS) return null;
        List<Integer> picks = TradeMeter.autoFill(values, preferred, (long) Math.ceil(get * TradeMeter.FAIR_LOW - 1e-9), MAX_CARDS);
        if (picks.size() < MIN_CARDS || picks.size() > MAX_CARDS) return null;
        long sum = 0;
        for (int i : picks) sum += values[i];
        return TradeMeter.verdict(sum, get, 0) == TradeMeter.Verdict.FAIR ? picks : null;
    }

    public static void talk(VisitorMob npc, ServerPlayer p) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        Visitors.Data d = Visitors.Data.get(s);
        long day = PhoneMessages.day(s);
        if (d.today(p.getUUID(), "kid", day) >= VisitorsConfig.INSTANCE.kidTradesPerDay) {
            npc.say("done_today", 2);
            return;
        }
        // units: one entry per card copy (at most MAX_CARDS per slot)
        List<Integer> slots = new ArrayList<>();
        List<Long> vals = new ArrayList<>();
        Map<ResourceLocation, Integer> idCount = new HashMap<>();
        List<ItemStack> inv = p.getInventory().items;
        for (int i = 0; i < inv.size(); i++) {
            ItemStack st = inv.get(i);
            if (!tradable(s, st)) continue;
            long v = PriceService.priceCd(st.copyWithCount(1));
            if (v <= 0) continue;
            idCount.merge(CardInfo.id(st), st.getCount(), Integer::sum);
            for (int k = 0; k < Math.min(MAX_CARDS, st.getCount()); k++) { slots.add(i); vals.add(v); }
        }
        if (slots.size() < MIN_CARDS) {
            npc.say("need", 2);
            return;
        }
        long[] values = new long[vals.size()];
        boolean[] pref = new boolean[vals.size()];
        long top = 0;
        List<Long> sorted = new ArrayList<>(vals);
        sorted.sort(java.util.Comparator.reverseOrder());
        for (int i = 0; i < Math.min(MAX_CARDS, sorted.size()); i++) top += sorted.get(i);
        for (int i = 0; i < values.length; i++) {
            values[i] = vals.get(i);
            pref[i] = idCount.getOrDefault(CardInfo.id(inv.get(slots.get(i))), 0) > 1;
        }
        long maxGet = (long) Math.floor(top / TradeMeter.FAIR_LOW);
        if (maxGet < VisitorsConfig.INSTANCE.kidMinValue) {
            npc.say("need", 2);
            return;
        }
        // 2.0.0: the kid's pick is fixed per kid, player, day and trade (server-secret seed), so talking to it again
        // shows the same card instead of rerolling it
        int done = d.today(p.getUUID(), "kid", day);
        long seed = SECRET ^ npc.getUUID().getMostSignificantBits() * 0x9E3779B97F4A7C15L ^ npc.getUUID().getLeastSignificantBits() * 31
                ^ p.getUUID().getMostSignificantBits() * 0xBF58476D1CE4E5B9L ^ p.getUUID().getLeastSignificantBits() * 17
                ^ day * 1_000_003L ^ (long) done * 0x94D049BB133111EBL;
        RandomSource r = RandomSource.create(seed);
        List<Item> pool = CardPools.cards();
        if (pool.isEmpty()) return;
        for (int t = 0; t < SAMPLES; t++) {
            Item item = pool.get(r.nextInt(pool.size()));
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
            if (Rarity.of(id).family == Rarity.Family.COMMON || dev.tcgshop.shop.PackLock.locked(id)) continue;
            ItemStack get = new ItemStack(item);
            long gv = PriceService.priceCd(get);
            if (gv < VisitorsConfig.INSTANCE.kidMinValue || gv > maxGet) continue;
            List<Integer> picks = plan(values, pref, gv);
            if (picks == null) continue;
            offer(npc, p, slots, values, picks, get, gv);
            return;
        }
        npc.say("nothing", 2);
    }

    private static void offer(VisitorMob npc, ServerPlayer p, List<Integer> slots, long[] values, List<Integer> picks, ItemStack get, long gv) {
        CompoundTag shown = new CompoundTag(), data = new CompoundTag();
        ListTag give = new ListTag(), expected = new ListTag();
        int[] ps = new int[picks.size()];
        long sum = 0;
        for (int k = 0; k < picks.size(); k++) {
            int idx = picks.get(k);
            ps[k] = slots.get(idx);
            ItemStack one = p.getInventory().getItem(ps[k]).copyWithCount(1);
            give.add(one.save(p.registryAccess()));
            expected.add(one.save(p.registryAccess()));
            sum += values[idx];
        }
        shown.put("give", give);
        shown.put("get", get.save(p.registryAccess()));
        shown.putLong("giveValue", sum);
        shown.putLong("getValue", gv);
        data.putIntArray("slots", ps);
        data.put("items", expected);
        data.putString("get", BuiltInRegistries.ITEM.getKey(get.getItem()).toString());
        npc.setEmote(TcgNpc.EMOTE_DEAL);
        npc.say("offer", 3);
        Visitors.offer(p, npc, Visitors.BINDER_KID, shown, data);
    }

    /** The player's answer (server thread): re-validate both sides, then swap in one go. */
    static void answer(VisitorMob npc, ServerPlayer p, CompoundTag data, boolean accept) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        if (!accept) {
            npc.setEmote(TcgNpc.EMOTE_NONE);
            npc.say("decline", 2);
            return;
        }
        int[] ps = data.getIntArray("slots");
        ListTag items = data.getList("items", net.minecraft.nbt.Tag.TAG_COMPOUND);
        Item getItem = BuiltInRegistries.ITEM.get(ResourceLocation.parse(data.getString("get")));
        ItemStack get = new ItemStack(getItem);
        if (ps.length < MIN_CARDS || ps.length > MAX_CARDS || ps.length != items.size() || !CardInfo.isCard(get)) return;
        // same cards still there (a slot used twice needs two copies)
        Map<Integer, Integer> need = new HashMap<>();
        long give = 0;
        for (int k = 0; k < ps.length; k++) {
            int slot = ps[k];
            ItemStack exp = ItemStack.parse(p.registryAccess(), items.getCompound(k)).orElse(ItemStack.EMPTY);
            ItemStack cur = slot >= 0 && slot < p.getInventory().items.size() ? p.getInventory().getItem(slot) : ItemStack.EMPTY;
            if (exp.isEmpty() || cur.isEmpty() || !ItemStack.isSameItemSameComponents(cur, exp) || !tradable(s, cur)) { changed(p); return; }
            need.merge(slot, 1, Integer::sum);
            give += PriceService.priceCd(cur.copyWithCount(1));
        }
        for (Map.Entry<Integer, Integer> e : need.entrySet())
            if (p.getInventory().getItem(e.getKey()).getCount() < e.getValue()) { changed(p); return; }
        long gv = PriceService.priceCd(get);
        if (TradeMeter.verdict(give, gv, 0) != TradeMeter.Verdict.FAIR) {
            npc.say("prices", 2);
            return;
        }
        Visitors.Data d = Visitors.Data.get(s);
        long day = PhoneMessages.day(s);
        if (d.today(p.getUUID(), "kid", day) >= VisitorsConfig.INSTANCE.kidTradesPerDay) {
            npc.say("done_today", 2);
            return;
        }
        // take all first, then give (same tick, nothing in between)
        List<ItemStack> taken = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : need.entrySet()) taken.add(p.getInventory().removeItem(e.getKey(), e.getValue()));
        int got = 0;
        for (ItemStack t : taken) got += t.getCount();
        if (got != ps.length) { // cannot happen after the checks; put back what was taken
            for (ItemStack t : taken) if (!t.isEmpty()) p.getInventory().placeItemBackInInventory(t);
            changed(p);
            return;
        }
        p.getInventory().placeItemBackInInventory(get.copy());
        d.bump(p.getUUID(), "kid", day);
        npc.setEmote(TcgNpc.EMOTE_LOVE);
        npc.say("thanks", 3);
        p.displayClientMessage(Component.translatable("tcgshop.visitor.binder_kid.traded", ps.length, get.getHoverName()).withStyle(ChatFormatting.GREEN), false);
        TcgShop.LOGGER.info("[visitors] {} traded {} commons ({} CD) to the kid for {} ({} CD)", p.getGameProfile().getName(), ps.length, give,
                BuiltInRegistries.ITEM.getKey(getItem), gv);
    }

    private static void changed(ServerPlayer p) {
        p.displayClientMessage(Component.translatable("tcgshop.visitor.changed").withStyle(ChatFormatting.RED), false);
    }
}
