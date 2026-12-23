package dev.tcgshop.client.binder;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.network.BinderActionPayload;
import dev.tcgshop.network.CollectionSyncPayload;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Client-side copy of the General Binder (sent by the server). */
public final class ClientCollection {
    public static Map<String, Integer> counts = new HashMap<>();
    /** 1.0: print variants and graded cards (full stacks) and how many copies of each. */
    public static List<net.minecraft.world.item.ItemStack> specials = new ArrayList<>();
    public static List<Integer> specialCounts = new ArrayList<>();
    /** Does the player have a General Binder of their own? (false = only a Personal Binder, e.g. the starter one) */
    public static boolean hasGeneral = true;
    public static Set<String> fresh = new HashSet<>();
    public static long totalObtained, packsOpened, packsRuined, godPacks, credited;
    /** 1.1: set completion reward (CobbleDollars and Master Balls) as configured on the server. */
    public static long rewardMoney, rewardBalls;
    public static List<String> unlockedStyles = new ArrayList<>();
    public static Set<String> wishlist = new HashSet<>();
    public static List<String> titles = new ArrayList<>();
    public static String title = "";
    /** player uuid -> chosen title ("species|tier"), to show it above their name. */
    public static Map<String, String> playerTitles = new HashMap<>();

    private static final Set<String> pendingSeen = new HashSet<>();
    private static long lastSeenFlush;

    private ClientCollection() {}

    /** 1.2: bumped on every collection / owned-counts sync (the trade pickers' filter cache, CardFilterBar). */
    public static int revision;

    /**
     * 1.4.0 (O, A6-02): the new ids exactly as the server last sent them (before this client's own markSeen), so a delta
     * gives the same {@link #fresh} a full sync would (server set minus the ids still waiting in pendingSeen).
     */
    private static Set<String> serverFresh = new HashSet<>();

    public static void apply(CollectionSyncPayload p) {
        revision++;
        // 2.0.0: "recently obtained" times (counts that went up since the previous sync of this session)
        boolean hadSync = synced;
        Map<String, Integer> beforeCounts = counts, beforeSpecials = specialBySig;
        // 1.4.0 (O, A6-08): the payload's own collections are adopted (the server sends snapshots; decoding makes new ones)
        counts = p.counts();
        serverFresh = new HashSet<>(p.fresh());
        fresh = new HashSet<>(serverFresh);
        fresh.removeAll(pendingSeen);
        applyStats(p.stats());
        wishlist = new HashSet<>(p.wishlist());
        titles = p.titles();
        title = p.title();
        setSpecials(p.specials(), p.specialCounts());
        RecentObtained.onSync(beforeCounts, counts, hadSync); // 2.0.0
        if (hadSync) noteSpecials(beforeSpecials);
        synced = true;
        hasGeneral = p.hasGeneral();
    }

    /** 2.0.0: special copies (keys "#" + signature) that went up since the previous sync. */
    private static void noteSpecials(Map<String, Integer> before) {
        if (specialBySig == before) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<String, Integer> e : specialBySig.entrySet()) {
            Integer old = before.get(e.getKey());
            if (e.getValue() != null && e.getValue() > 0 && (old == null || e.getValue() > old)) RecentObtained.note("#" + e.getKey(), now);
        }
    }

    /**
     * 1.4.0 (O, A6-02): what changed since the last sync, applied on top of what this client holds: the same state a full
     * {@link #apply} of the server's current collection gives. Every collection is a new instance again (identity-keyed
     * screen caches), and revision moves exactly as with a full sync.
     */
    public static void applyDelta(dev.tcgshop.network.CollectionDeltaPayload p) {
        revision++;
        RecentObtained.onDelta(counts, p.put()); // 2.0.0: before the counts change
        Map<String, Integer> beforeSpecials = specialBySig;
        Map<String, Integer> c = new HashMap<>(counts);
        dev.tcgshop.collection.CollectionDelta.apply(c, p.put(), p.removed());
        counts = c;
        dev.tcgshop.collection.CollectionDelta.apply(serverFresh, p.freshAdded(), p.freshRemoved());
        fresh = new HashSet<>(serverFresh);
        fresh.removeAll(pendingSeen);
        applyStats(p.stats());
        wishlist = p.wishlist() != null ? new HashSet<>(p.wishlist()) : new HashSet<>(wishlist);
        titles = p.titles() != null ? p.titles() : new ArrayList<>(titles);
        title = p.title();
        if (p.specials() != null && p.specialCounts() != null) {
            setSpecials(p.specials(), p.specialCounts());
            if (synced) noteSpecials(beforeSpecials); // 2.0.0
        } else {
            specials = new ArrayList<>(specials);
            specialCounts = new ArrayList<>(specialCounts);
        }
        synced = true;
        hasGeneral = p.hasGeneral();
    }

    private static void applyStats(List<Long> s) {
        totalObtained = s.size() > 0 ? s.get(0) : 0;
        packsOpened = s.size() > 1 ? s.get(1) : 0;
        packsRuined = s.size() > 2 ? s.get(2) : 0;
        godPacks = s.size() > 3 ? s.get(3) : 0;
        credited = s.size() > 4 ? s.get(4) : 0;
        rewardMoney = s.size() > 5 ? s.get(5) : 0;
        rewardBalls = s.size() > 6 ? s.get(6) : 0;
    }

    private static void setSpecials(List<net.minecraft.world.item.ItemStack> list, List<Integer> listCounts) {
        specials = list;
        specialCounts = listCounts;
        while (specialCounts.size() < specials.size()) specialCounts.add(1);
        Map<String, Integer> bySig = new HashMap<>();
        for (int i = 0; i < specials.size(); i++)
            bySig.merge(dev.tcgshop.collection.BinderData.signature(specials.get(i)), specialCounts.get(i), Integer::sum);
        specialBySig = bySig;
    }

    /** Copies per special-card signature (built once per sync: count() is called for every cell every frame). */
    private static Map<String, Integer> specialBySig = new HashMap<>();

    /** 1.2: has the server sent the collection at least once this session? */
    public static boolean synced;

    /**
     * 1.2: copies per base card id in the player's OWN binders (General + Personal), from OwnedCountsPayload: not the
     * binder open on screen, so the badge always matches the server's count.
     */
    private static Map<String, Integer> owned = new HashMap<>();

    public static void applyOwned(dev.tcgshop.network.OwnedCountsPayload p) {
        owned = p.counts(); // 1.4.0 (O, A6-08): adopted (a server snapshot or a freshly decoded map)
        revision++;
    }

    /** 1.4.0 (O, A6-02): owned counts changed since the last sync (a new map, as a full sync gives). */
    public static void applyOwnedDelta(dev.tcgshop.network.OwnedCountsDeltaPayload p) {
        Map<String, Integer> o = new HashMap<>(owned);
        dev.tcgshop.collection.CollectionDelta.apply(o, p.put(), p.removed());
        owned = o;
        revision++;
    }

    /** 1.2: copies of a card (base id, any print variant or grade) kept in the player's own binders. */
    public static int ownedStored(String baseId) {
        return owned.getOrDefault(baseId, 0);
    }

    /**
     * 1.2: leaving a server: forgets its collection so another server never shows it (until its own sync arrives).
     * 1.4.0 (X): render thread only (screens read this state every frame): TcgShopClient runs it through mc.execute on
     * DISCONNECT and again on JOIN, in case the disconnect dropped the queued task.
     */
    public static void reset() {
        revision++;
        counts = new HashMap<>();
        specials = new ArrayList<>();
        specialCounts = new ArrayList<>();
        specialBySig = new HashMap<>();
        owned = new HashMap<>();
        fresh = new HashSet<>();
        serverFresh = new HashSet<>();
        pendingSeen.clear();
        synced = false;
    }

    /** Changes whenever the set of special cards or their copies change (screens use it to rebuild their layout). */
    public static int specialsHash() { return specialBySig.hashCode(); }

    /** Copies of a card: id of a plain card, or "#" + signature of a special card (see BinderData.signature). */
    public static int count(String id) {
        if (id.startsWith("#")) return specialBySig.getOrDefault(id.substring(1), 0);
        return counts.getOrDefault(id, 0);
    }

    /** Marks a new card as seen: removes the notification (sent to the server in batches). The binder decides when. */
    public static void markSeen(String id) {
        if (fresh.remove(id)) pendingSeen.add(id);
    }

    public static void tick() {
        RecentObtained.tick(); // 2.0.0: throttled background save
        long now = System.currentTimeMillis();
        if (!pendingSeen.isEmpty() && now - lastSeenFlush > 500) {
            lastSeenFlush = now;
            // 1.4.0 (X): joins a copy of the pending ids and catches send failures (leaving a server): never throws
            if (net.minecraft.client.Minecraft.getInstance().getConnection() == null) return; // disconnecting: keep them
            dev.tcgshop.collection.SeenBatch.flush(pendingSeen, ids ->
                    ClientPlatform.INSTANCE.send(new BinderActionPayload(BinderActionPayload.MARK_SEEN, ids, 0)));
        }
    }

    /** Sends the pending seen cards right away (when closing the binder or leaving «New»), without waiting for the batch. */
    public static void flushSeen() {
        if (pendingSeen.isEmpty()) return;
        if (net.minecraft.client.Minecraft.getInstance().getConnection() == null) return; // disconnecting
        // 1.4.0 (X): a copy is joined; on a send failure (no connection) the server keeps them marked as new
        if (dev.tcgshop.collection.SeenBatch.flush(pendingSeen, ids ->
                ClientPlatform.INSTANCE.send(new BinderActionPayload(BinderActionPayload.MARK_SEEN, ids, 0))))
            lastSeenFlush = System.currentTimeMillis();
    }

    public static void action(int action, String arg, int amount) {
        ClientPlatform.INSTANCE.send(new BinderActionPayload(action, arg, amount));
    }
}
