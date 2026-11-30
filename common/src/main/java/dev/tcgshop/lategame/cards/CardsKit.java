package dev.tcgshop.lategame.cards;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.grading.GradingService;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3b) helpers shared by the card-chase systems (master sets, pop bounties, bounty board, ultimate challenge):
 * the sets in play and their top cards, card stacks by id, slab values, scout-made slabs, the target cards a player can
 * ask for (main hand, wishlist, missing top cards) and the "claims" box of a system's data (items waiting for their
 * owner, saved as item NBT, collected from the Empire panel).
 */
public final class CardsKit {
    private CardsKit() {}

    private static List<String> setsCache;
    private static final Map<String, String> TOP = new HashMap<>();
    private static int topRevision = -1;

    /** Card sets in play (not removed, at least minCards cards), sorted by name. */
    public static List<String> sets(int minCards) {
        if (setsCache == null) {
            List<String> l = new ArrayList<>();
            for (Map.Entry<String, Set<String>> e : CardAdvancements.setCards().entrySet()) {
                if (CardCatalog.REMOVED_SETS.contains(e.getKey()) || CardCatalog.set(e.getKey()) == null) continue;
                l.add(e.getKey());
            }
            l.sort((a, b) -> setName(a).compareToIgnoreCase(setName(b)));
            setsCache = Collections.unmodifiableList(l);
        }
        if (minCards <= 1) return setsCache;
        List<String> out = new ArrayList<>();
        for (String s : setsCache) if (cards(s).size() >= minCards) out.add(s);
        return out;
    }

    /** Non-removed card ids of a set (empty if unknown). */
    public static Set<String> cards(String set) {
        Set<String> s = CardAdvancements.setCards().get(set);
        if (s == null) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String id : s) if (!CardCatalog.isRemovedId(id)) out.add(id);
        return out;
    }

    public static String setName(String set) {
        CardCatalog.SetInfo s = CardCatalog.set(set);
        return s == null ? set : s.name();
    }

    /**
     * Top card of a set: its most valuable card at the standard print (reference price without the market trend, so
     * it does not change from day to day; recomputed when new prices are loaded).
     */
    @Nullable
    public static String topCard(String set) {
        if (topRevision != PriceService.revision()) {
            TOP.clear();
            topRevision = PriceService.revision();
        }
        return TOP.computeIfAbsent(set, s -> {
            String best = null;
            double bestUsd = -1;
            for (String id : cards(s)) {
                ResourceLocation rl = ResourceLocation.tryParse(id);
                if (rl == null || CardInfo.item(rl) == null) continue;
                double usd = PriceService.baseUsd(rl, Rarity.of(rl));
                if (usd > bestUsd || (usd == bestUsd && best != null && id.compareTo(best) < 0)) {
                    bestUsd = usd;
                    best = id;
                }
            }
            return best == null ? "" : best;
        });
    }

    /** One standard copy of that card (EMPTY if the id is unknown). */
    public static ItemStack stack(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
        Item it = rl == null ? null : CardInfo.item(rl);
        return it == null || !CardInfo.isCard(rl) ? ItemStack.EMPTY : new ItemStack(it);
    }

    /** Market value today of the card at that grade (tenths; 0 = raw), standard print. */
    public static long value(String id, int grade) {
        ItemStack st = stack(id);
        if (st.isEmpty()) return 0;
        return PriceService.priceCd(grade > 0 ? Grading.apply(st, Math.min(100, grade), 0) : st);
    }

    /** A fresh CobbleGrade slab of that card at minGrade or better (rolled with the owner's tables; minGrade if it never got there). */
    public static ItemStack scoutSlab(MinecraftServer server, String id, int minGrade, RandomSource r) {
        ItemStack st = stack(id);
        if (st.isEmpty()) return ItemStack.EMPTY;
        ResourceLocation rl = CardInfo.id(st);
        int g = Math.max(10, Math.min(100, minGrade));
        int best = 0;
        for (int i = 0; i < 40 && best < g; i++) best = Math.max(best, Grading.roll(r, rl));
        return Grading.apply(st, best >= g ? best : g, GradingService.nextCert(server));
    }

    /**
     * The card the player holds: the main hand if it is a card, otherwise the off hand (the phone is used from the main
     * hand, so a card in the off hand is the usual way while the phone is open). The live stack, never a copy.
     */
    public static ItemStack held(ServerPlayer p) {
        ItemStack m = p.getMainHandItem();
        if (CardInfo.isCard(m)) return m;
        ItemStack o = p.getOffhandItem();
        return CardInfo.isCard(o) ? o : m;
    }

    /** Does that stack satisfy "card id at minGrade or better" (0 = any undamaged copy; never a stolen or counterfeit card)? */
    public static boolean matches(ItemStack st, String id, int minGrade) {
        if (st.isEmpty() || !CardInfo.isCard(st) || !CardInfo.id(st).toString().equals(id)) return false;
        if (Grading.isDamaged(st) || dev.tcgshop.entity.CollectorTheft.isStolen(st)
                || dev.tcgshop.lategame.staff.Counterfeits.is(st)) return false; // 1.3: a fake never passes as the real card
        return minGrade <= 0 || Grading.grade(st) >= minGrade;
    }

    /**
     * Target cards the player can post a bounty / hunt for: the card in the main hand, then their wishlist, then the
     * top cards of the ultimate challenge they have no Grade 10 of (each id once, at most max). Each entry: id, name,
     * src (0 hand, 1 wishlist, 2 ultimate).
     */
    public static ListTag targets(ServerPlayer p, int max) {
        ListTag out = new ListTag();
        Set<String> seen = new java.util.HashSet<>();
        ItemStack hand = held(p);
        if (CardInfo.isCard(hand)) add(out, seen, CardInfo.id(hand).toString(), 0);
        List<String> wish = new ArrayList<>(CollectionService.playerData(p).wishlist);
        Collections.sort(wish);
        for (String w : wish) {
            if (out.size() >= max) break;
            add(out, seen, w, 1);
        }
        if (out.size() < max) {
            Set<String> tens = tens(p);
            for (String set : sets(1)) {
                if (out.size() >= max) break;
                String top = topCard(set);
                if (top != null && !top.isEmpty() && !tens.contains(top)) add(out, seen, top, 2);
            }
        }
        return out;
    }

    private static void add(ListTag out, Set<String> seen, String id, int src) {
        if (!seen.add(id)) return;
        ItemStack st = stack(id);
        if (st.isEmpty()) return;
        CompoundTag t = new CompoundTag();
        t.putString("id", id);
        t.putString("name", st.getHoverName().getString());
        t.putString("set", setName(CardInfo.setId(CardInfo.id(st))));
        t.putInt("src", src);
        out.add(t);
    }

    private record Tens(int tick, Set<String> ids) {}

    private static final Map<java.util.UUID, Tens> TENS = new HashMap<>();

    /** Ids of the cards the player owns a Grade 10 slab of (scanned once per server tick: one Empire sync asks several times). */
    public static Set<String> tens(ServerPlayer p) {
        int now = p.getServer().getTickCount();
        Tens c = TENS.get(p.getUUID());
        if (c != null && c.tick() == now) return c.ids();
        Set<String> out = new java.util.HashSet<>();
        CollectionService.forEachOwned(p, st -> {
            if (Grading.grade(st) >= 100) out.add(CardInfo.id(st).toString());
        });
        if (TENS.size() > 256) TENS.clear();
        TENS.put(p.getUUID(), new Tens(now, out));
        return out;
    }

    // ---------------------------------------------------------------- claims box

    /** Puts an item in the system data's claims box. */
    public static void addClaim(CompoundTag d, ItemStack st, HolderLookup.Provider lookup) {
        if (st.isEmpty()) return;
        ListTag l = d.getList("claims", Tag.TAG_COMPOUND);
        l.add(st.save(lookup));
        d.put("claims", l);
    }

    public static List<ItemStack> claims(CompoundTag d, HolderLookup.Provider lookup) {
        List<ItemStack> out = new ArrayList<>();
        ListTag l = d.getList("claims", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) ItemStack.parse(lookup, l.getCompound(i)).ifPresent(out::add);
        return out;
    }

    /** Gives every claimed item to the player (inventory, or dropped at their feet when it is full). Returns how many. */
    public static int collectClaims(ServerPlayer p, CompoundTag d) {
        List<ItemStack> l = claims(d, p.registryAccess());
        d.remove("claims");
        for (ItemStack st : l) p.getInventory().placeItemBackInInventory(st.copy());
        return l.size();
    }

    /** Claims as sync data (item NBT + value) for a panel. */
    public static ListTag claimsSync(ServerPlayer p, CompoundTag d) {
        ListTag out = new ListTag();
        for (ItemStack st : claims(d, p.registryAccess())) {
            CompoundTag t = new CompoundTag();
            t.put("item", st.save(p.registryAccess()));
            t.putLong("value", PriceService.priceCd(st));
            out.add(t);
        }
        return out;
    }

    /** Market value of the claims box (Ranking capital). */
    public static long claimsValue(MinecraftServer server, CompoundTag d) {
        long v = 0;
        for (ItemStack st : claims(d, server.registryAccess())) v = EmpireKit.sat(v, PriceService.priceCd(st));
        return v;
    }

    /** Pays money owed to the player ("owed" of the data) when they are online. True = something was paid. */
    public static boolean payOwed(ServerPlayer p, CompoundTag d) {
        long owed = d.getLong("owed");
        if (owed <= 0 || !EmpireKit.pay(p, owed)) return false;
        d.remove("owed");
        return true;
    }
}
