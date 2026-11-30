package dev.tcgshop.collection;

import dev.masterball.api.card.CardInfo;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.4.0 (O, B4) selftest "sync_caches" (/tcgshop debug selftest): the collection sync and Binder slot shortcuts give what
 * the old code gave.
 * <ul>
 *   <li>sync deltas: for random edits of counts maps (0 and negative values included) and fresh sets, the full snapshot
 *       plus the delta equals the full current state (CollectionDelta, used by the server and the client alike);</li>
 *   <li>Personal Binder pocket ids: the cached id resolution of storedCopies equals the old one-card-stack path for every
 *       card item, its legacy-namespace id, and ids that are not cards;</li>
 *   <li>BinderSlots.View: random peeks, takes (highest slot first and in any order) and finds equal the old per-call
 *       lookups (the id list sorted again on every call);</li>
 *   <li>zone sync coalescing: a server-wide zone sync is due for every online player and a player's own flush sends it.</li>
 * </ul>
 */
public final class SyncSelfTest {
    private SyncSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("sync_caches: " + what);
    }

    public static String run(MinecraftServer server) {
        int deltas = deltas();
        int pockets = pockets();
        int views = views();
        String zones = zones(server);
        return deltas + " delta round trips, " + pockets + " pocket ids, " + views + " Binder view steps, " + zones;
    }

    private static int deltas() {
        Random r = new Random(1404);
        int n = 0;
        for (int round = 0; round < 200; round++) {
            Map<String, Integer> old = new HashMap<>();
            Set<String> oldFresh = new HashSet<>();
            int size = r.nextInt(round % 10 == 0 ? 2 : 300);
            for (int i = 0; i < size; i++) old.put("masterball:t/cards/c" + r.nextInt(600), r.nextInt(7) - 1);
            for (int i = 0; i < size / 3; i++) oldFresh.add("masterball:t/cards/c" + r.nextInt(600));
            Map<String, Integer> cur = new HashMap<>(old);
            Set<String> curFresh = new HashSet<>(oldFresh);
            int edits = r.nextInt(round % 7 == 0 ? 1 : 40);
            for (int e = 0; e < edits; e++) {
                String k = "masterball:t/cards/c" + r.nextInt(600);
                switch (r.nextInt(4)) {
                    case 0 -> cur.remove(k);
                    case 1 -> cur.put(k, r.nextInt(7) - 1);
                    case 2 -> curFresh.add(k);
                    default -> curFresh.remove(k);
                }
            }
            Map<String, Integer> put = new HashMap<>();
            List<String> removed = new ArrayList<>(), added = new ArrayList<>(), gone = new ArrayList<>();
            boolean changed = CollectionDelta.diff(old, cur, put, removed);
            check(changed == !old.equals(cur), "map diff says changed=" + changed + " for equal=" + old.equals(cur));
            Map<String, Integer> back = new HashMap<>(old);
            CollectionDelta.apply(back, put, removed);
            check(back.equals(cur), "snapshot + delta != current counts (round " + round + ")");
            boolean freshChanged = CollectionDelta.diff(oldFresh, curFresh, added, gone);
            check(freshChanged == !oldFresh.equals(curFresh), "set diff change flag");
            Set<String> fb = new HashSet<>(oldFresh);
            CollectionDelta.apply(fb, added, gone);
            check(fb.equals(curFresh), "snapshot + delta != current fresh (round " + round + ")");
            n++;
        }
        // specials: same stacks and counts in the same order, or not
        List<Item> cards = dev.masterball.api.item.CardItems.cards();
        if (cards.size() >= 2) {
            List<ItemStack> a = List.of(new ItemStack(cards.get(0)), new ItemStack(cards.get(1)));
            List<ItemStack> b = List.of(new ItemStack(cards.get(0)), new ItemStack(cards.get(1)));
            List<ItemStack> swapped = List.of(new ItemStack(cards.get(1)), new ItemStack(cards.get(0)));
            check(CollectionDelta.sameSpecials(a, List.of(1, 2), b, List.of(1, 2)), "equal specials seen as changed");
            check(!CollectionDelta.sameSpecials(a, List.of(1, 2), b, List.of(1, 3)), "special count change missed");
            check(!CollectionDelta.sameSpecials(a, List.of(1, 2), swapped, List.of(1, 2)), "special order change missed");
            n++;
        }
        return n;
    }

    private static int pockets() {
        List<String> ids = new ArrayList<>();
        for (Item it : dev.masterball.api.item.CardItems.cards()) {
            String id = BuiltInRegistries.ITEM.getKey(it).toString();
            ids.add(id);
            ids.add(CardInfo.LEGACY_NS + id.substring(id.indexOf(':'))); // legacy namespace resolves to the current card
        }
        ids.addAll(List.of("", "not an id!!", "minecraft:air", "minecraft:stone", "masterball:gapex/cards/x001", "masterball:nope/cards/zz",
                "cobbletcg:nope/cards/zz", "wish:masterball:x"));
        for (String id : ids) {
            String old = CollectionService.pocketIdOld(id);
            check(old.equals(CollectionService.pocketIdUncached(id)), "pocket id of " + id + ": " + CollectionService.pocketIdUncached(id) + " instead of " + old);
            check(old.equals(CollectionService.pocketId(id)) && old.equals(CollectionService.pocketId(id)), "cached pocket id of " + id);
        }
        return ids.size();
    }

    /** The old BinderSlots behaviour on a binder, one lookup at a time (ids sorted again on every call). */
    private static ItemStack oldPeek(BinderData b, int slot) {
        List<String> ids = BinderSlots.ids(b.counts);
        int i = slot - BinderSlots.BASE;
        String id = i >= 0 && i < ids.size() ? ids.get(i) : null;
        return id == null ? ItemStack.EMPTY : BinderSlots.stackFor(id, b.count(id));
    }

    private static ItemStack oldTake(BinderData b, int slot, int n) {
        List<String> ids = BinderSlots.ids(b.counts);
        int i = slot - BinderSlots.BASE;
        String id = i >= 0 && i < ids.size() ? ids.get(i) : null;
        if (id == null) return ItemStack.EMPTY;
        return BinderSlots.stackFor(id, b.remove(id, Math.max(1, n)));
    }

    private static int oldFind(BinderData b, ItemStack want) {
        if (!CardInfo.isCard(want)) return -1;
        String id = CardInfo.id(want).toString();
        if (b.count(id) <= 0) return -1;
        return BinderSlots.BASE + BinderSlots.ids(b.counts).indexOf(id);
    }

    private static int views() {
        List<Item> cards = dev.masterball.api.item.CardItems.cards();
        if (cards.isEmpty()) return 0;
        Random r = new Random(7);
        int steps = 0;
        for (int round = 0; round < 40; round++) {
            Map<String, Integer> counts = new HashMap<>();
            int size = 1 + r.nextInt(120);
            for (int i = 0; i < size; i++) counts.put(BuiltInRegistries.ITEM.getKey(cards.get(r.nextInt(cards.size()))).toString(), 1 + r.nextInt(3));
            BinderData a = new BinderData(UUID.randomUUID(), "a", counts, Set.of()), b = new BinderData(UUID.randomUUID(), "b", counts, Set.of());
            BinderSlots.View v = BinderSlots.View.of(a);
            check(v.binderSize() == BinderSlots.ids(b.counts).size(), "view size");
            boolean descending = round % 2 == 0;
            int slot = BinderSlots.BASE + BinderSlots.ids(b.counts).size() + 1;
            for (int k = 0; k < 60; k++) {
                if (descending) slot = Math.max(BinderSlots.BASE - 1, slot - r.nextInt(3));
                else slot = BinderSlots.BASE + r.nextInt(BinderSlots.ids(b.counts).size() + 2) - (r.nextInt(10) == 0 ? 1 : 0);
                if (slot < BinderSlots.BASE) slot = BinderSlots.BASE + 999_999; // out of range
                ItemStack pv = v.peek(slot), po = oldPeek(b, slot);
                check(ItemStack.matches(pv, po), "peek " + slot + ": " + pv + " vs " + po);
                ItemStack want = new ItemStack(cards.get(r.nextInt(cards.size())));
                check(v.find(want) == oldFind(b, want), "find " + want);
                int n = 1 + r.nextInt(3);
                ItemStack tv = v.take(slot, n), to = oldTake(b, slot, n);
                check(ItemStack.matches(tv, to), "take " + slot + ": " + tv + " vs " + to);
                check(a.counts.equals(b.counts), "binder contents differ after take " + slot);
                check(v.binderSize() == BinderSlots.ids(b.counts).size(), "view size after take");
                steps++;
            }
        }
        return steps;
    }

    private static String zones(MinecraftServer server) {
        List<ServerPlayer> players = server.getPlayerList().getPlayers();
        if (players.isEmpty()) return "zone flush skipped (no player online)";
        dev.tcgshop.shop.ShopServer.syncZones(server);
        for (ServerPlayer p : players) check(dev.tcgshop.shop.ShopServer.zonesPending(p), "server-wide zone sync not due for " + p.getName().getString());
        ServerPlayer first = players.get(0);
        dev.tcgshop.shop.ShopServer.flushZones(first);
        check(!dev.tcgshop.shop.ShopServer.zonesPending(first), "a player's flush left the zone sync due");
        for (ServerPlayer p : players) dev.tcgshop.shop.ShopServer.syncZones(p); // send the rest now (as the tick end would)
        for (ServerPlayer p : players) check(!dev.tcgshop.shop.ShopServer.zonesPending(p), "a player's own sync left the zone sync due");
        return "zone flush ok (" + players.size() + " players)";
    }
}
