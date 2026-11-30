package dev.tcgshop.shop;

import dev.masterball.api.platform.Net;
import dev.tcgshop.EconomyConfig;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.phone.PhonePayloads;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F4) shop sales history: every sale a shop makes and every purchase it makes from sellers, per shop (zone id),
 * newest last, at most {@link EconomyConfig#salesHistoryMax} entries per shop (the oldest are dropped). Saved with the
 * world (overworld data "tcgshop_sales_history").
 * <p>
 * What is logged:
 * <ul>
 *   <li>sales to customer NPCs ({@link ShopServer#payFromNpc}: checkout at the register, deals accepted by the owner, a
 *       cashier closing a haggler, drone deliveries; checkout tips are added to that sale with {@link #addTip});</li>
 *   <li>direct buys by players from a display ({@link ShopServer#buyDirect}; not the owner's / partners' own buys);</li>
 *   <li>buys: cards bought from seller customers (SELL deals) and stock bought from the store / Wholesaler while the
 *       player stands inside a shop they manage.</li>
 * </ul>
 * Not logged: quick-sell, the Wandering Collector and other traders (they pay the player, not a shop) and vending
 * machines (their own till, not the shop's).
 * <p>
 * Who rang a sale up ("clerk"): {@link #CLERK_CASHIER} (by name; at night through a night shift), {@link #CLERK_MANAGER}
 * (the general manager), {@link #CLERK_OWNER} / {@link #CLERK_PARTNER} (by name), {@link #CLERK_SELF} (a player bought
 * directly from a display) or {@link #CLERK_DRONE} (delivery drones).
 * <p>
 * The phone's Shop app «History» tab asks for one page at a time (phone action "sales_history": zone, kind, period,
 * page) and gets it back as PhonePayloads.Apps k = "sales_history" with the filtered totals; nothing is sent otherwise.
 */
public final class SalesHistory extends SavedData {
    private static final Factory<SalesHistory> TYPE = new Factory<>(SalesHistory::new, SalesHistory::fromNbt, null);

    public static final int SALE = 0, BUY = 1;
    public static final String CLERK_CASHIER = "cashier", CLERK_NIGHT = "night", CLERK_MANAGER = "manager", CLERK_OWNER = "owner",
            CLERK_PARTNER = "partner", CLERK_SELF = "self", CLERK_DRONE = "drone", CLERK_SHOP = "shop";
    /** Entries per page sent to the phone. */
    public static final int PAGE = 40;

    /**
     * One history line. time = real epoch ms; day = in-game day (overworld); item = registry id; grade = slab grade (0 =
     * raw); party = buyer (sale) or seller (buy) name ("" = an unnamed customer / the supplier); via = how (register,
     * deal, haggle, direct, delivery, seller, supplier).
     */
    public static final class Entry {
        public long time, day, price;
        public int kind, grade, qty;
        public String item = "", party = "", clerkKind = "", clerkName = "", via = "";

        CompoundTag toNbt() {
            CompoundTag c = new CompoundTag();
            c.putLong("t", time);
            c.putLong("d", day);
            c.putByte("k", (byte) kind);
            c.putString("i", item);
            if (grade > 0) c.putInt("g", grade);
            if (qty != 1) c.putInt("q", qty);
            c.putLong("p", price);
            if (!party.isEmpty()) c.putString("b", party);
            if (!clerkKind.isEmpty()) c.putString("ck", clerkKind);
            if (!clerkName.isEmpty()) c.putString("cn", clerkName);
            if (!via.isEmpty()) c.putString("v", via);
            return c;
        }

        static Entry fromNbt(CompoundTag c) {
            Entry e = new Entry();
            e.time = c.getLong("t");
            e.day = c.getLong("d");
            e.kind = c.getByte("k") == BUY ? BUY : SALE;
            e.item = c.getString("i");
            e.grade = c.getInt("g");
            e.qty = c.contains("q") ? Math.max(1, c.getInt("q")) : 1;
            e.price = Math.max(0, c.getLong("p"));
            e.party = c.getString("b");
            e.clerkKind = c.getString("ck");
            e.clerkName = c.getString("cn");
            e.via = c.getString("v");
            return e;
        }
    }

    private final Map<UUID, ArrayDeque<Entry>> shops = new HashMap<>();

    public static SalesHistory get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_sales_history");
    }

    // ---------------------------------------------------------------- context of the next NPC sale

    /**
     * Who buys and who rings up the next {@link ShopServer#payFromNpc} (set right before it, consumed by it). A null
     * clerk kind = worked out from the shop's staff at the register ({@link #resolveClerk}).
     */
    private static String nextBuyer = "", nextClerkKind, nextClerkName = "", nextVia = "";

    public static void prepare(String buyer, @Nullable String clerkKind, String clerkName, String via) {
        nextBuyer = buyer == null ? "" : buyer;
        nextClerkKind = clerkKind;
        nextClerkName = clerkName == null ? "" : clerkName;
        nextVia = via == null ? "" : via;
    }

    /** Drops a prepared context that no sale used (e.g. the display was emptied, the shop closed). */
    public static void clearContext() {
        prepare("", null, "", "");
    }

    /** ShopServer.payFromNpc: logs that NPC sale with the prepared context (then clears it). effects = false: no entity lookups. */
    static void onNpcSale(ServerLevel world, ShopZones.Zone z, ItemStack bought, long earned, BlockPos at, boolean effects) {
        String buyer = nextBuyer, ck = nextClerkKind, cn = nextClerkName, via = nextVia.isEmpty() ? "register" : nextVia;
        clearContext();
        try {
            if (ck == null) {
                String[] c = effects ? resolveClerk(world, z, at) : new String[]{CLERK_SHOP, ""};
                ck = c[0];
                cn = c[1];
            }
            log(world.getServer(), z, SALE, bought, earned, buyer, ck, cn, via);
        } catch (RuntimeException e) {
            dev.tcgshop.TcgShop.LOGGER.warn("[sales history] could not log a sale in {}", z.id, e);
        }
    }

    /**
     * Who takes payments at the register near `at` right now, in the order ShopServer.cashierOnDuty checks: a cashier
     * on shift (the closest one to the register; at night = night shift), the general manager, then an owner / partner
     * standing by a register. {kind, name}.
     */
    public static String[] resolveClerk(ServerLevel world, ShopZones.Zone z, BlockPos at) {
        boolean down = dev.tcgshop.events.EventManager.mods(z).registerDown;
        if ((z.cashier || z.cashier2) && ShopServer.onShift(world, z) && !down) {
            String kind = ShopServer.isDayShift(world) ? CLERK_CASHIER : CLERK_NIGHT;
            dev.tcgshop.entity.EmployeeEntity best = null;
            double bd = Double.MAX_VALUE;
            for (dev.tcgshop.entity.EmployeeEntity e : world.getEntitiesOfClass(dev.tcgshop.entity.EmployeeEntity.class, new AABB(at).inflate(8, 4, 8),
                    e -> !e.isGuard() && z.id.equals(e.zoneId()))) {
                double d = e.distanceToSqr(at.getCenter());
                if (d < bd) { bd = d; best = e; }
            }
            if (best != null) return new String[]{kind, best.getName().getString()};
            for (int s = 0; s < 5; s++) if (z.hasCashier(s)) return new String[]{kind, z.cashierNameOf(s)};
            return new String[]{kind, ""};
        }
        if (!down && dev.tcgshop.lategame.staff.StaffHub.managerOnDuty(world, z)) {
            for (dev.tcgshop.lategame.staff.LateStaffEntity e : world.getEntitiesOfClass(dev.tcgshop.lategame.staff.LateStaffEntity.class,
                    new AABB(at).inflate(16, 6, 16), e -> e.role() == dev.tcgshop.lategame.staff.LateStaffEntity.MANAGER))
                if (e.hasCustomName()) return new String[]{CLERK_MANAGER, e.getName().getString()};
            return new String[]{CLERK_MANAGER, ""};
        }
        for (ServerPlayer p : ShopZones.onlineManagers(world.getServer(), z))
            if (p.serverLevel() == world && z.contains(p.blockPosition()) && p.blockPosition().closerThan(at, 9))
                return new String[]{p.getUUID().equals(z.owner) ? CLERK_OWNER : CLERK_PARTNER, p.getGameProfile().getName()};
        for (ServerPlayer p : ShopZones.onlineManagers(world.getServer(), z))
            if (p.serverLevel() == world && z.contains(p.blockPosition()))
                return new String[]{p.getUUID().equals(z.owner) ? CLERK_OWNER : CLERK_PARTNER, p.getGameProfile().getName()};
        return new String[]{CLERK_SHOP, ""};
    }

    /** The clerk kind of a player managing z: owner or partner. */
    public static String managerKind(ShopZones.Zone z, ServerPlayer p) {
        return p.getUUID().equals(z.owner) ? CLERK_OWNER : CLERK_PARTNER;
    }

    // ---------------------------------------------------------------- logging

    /** Logs one sale (kind SALE) or buy (kind BUY) of `item` (its count = quantity) for `price` in total. */
    public static void log(MinecraftServer server, ShopZones.Zone z, int kind, ItemStack item, long price, String party, String clerkKind,
                           String clerkName, String via) {
        if (server == null || z == null || item == null || item.isEmpty()) return;
        Entry e = new Entry();
        e.time = System.currentTimeMillis();
        e.day = server.overworld().getDayTime() / 24000L;
        e.kind = kind == BUY ? BUY : SALE;
        e.item = BuiltInRegistries.ITEM.getKey(item.getItem()).toString();
        e.grade = Grading.grade(item);
        e.qty = Math.max(1, item.getCount());
        e.price = Math.max(0, price);
        e.party = party == null ? "" : party;
        e.clerkKind = clerkKind == null ? "" : clerkKind;
        e.clerkName = clerkName == null ? "" : clerkName;
        e.via = via == null ? "" : via;
        SalesHistory h = get(server);
        ArrayDeque<Entry> q = h.shops.computeIfAbsent(z.id, u -> new ArrayDeque<>());
        q.addLast(e);
        int max = Math.max(1, EconomyConfig.INSTANCE.salesHistoryMax);
        while (q.size() > max) q.pollFirst();
        h.setDirty();
    }

    /** A checkout tip paid on top of the sale just logged for z (same customer, a moment ago): added to that line. */
    public static void addTip(MinecraftServer server, ShopZones.Zone z, long tip) {
        if (server == null || z == null || tip <= 0) return;
        ArrayDeque<Entry> q = get(server).shops.get(z.id);
        Entry last = q == null ? null : q.peekLast();
        if (last == null || last.kind != SALE || System.currentTimeMillis() - last.time > 5000) return;
        last.price = dev.tcgshop.lategame.EmpireKit.sat(last.price, tip);
        get(server).setDirty();
    }

    /** Everything z logged (oldest first; do not modify). Empty if nothing. */
    public static List<Entry> of(MinecraftServer server, UUID zone) {
        ArrayDeque<Entry> q = server == null || zone == null ? null : get(server).shops.get(zone);
        return q == null ? List.of() : new ArrayList<>(q);
    }

    // ---------------------------------------------------------------- phone

    private static final Map<UUID, Long> LAST_REQUEST = new HashMap<>();

    /**
     * Phone action "sales_history": {zone, kind ("all" | "sales" | "buys"), period ("all" | "today" | "week"), page}. Only
     * the owner and partners get an answer. Rate-limited (one every 150 ms per player).
     */
    public static void request(ServerPlayer p, CompoundTag d) {
        if (p == null || !d.hasUUID("zone") || !Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        long now = System.currentTimeMillis();
        Long last = LAST_REQUEST.get(p.getUUID());
        if (last != null && now - last < 150) return;
        LAST_REQUEST.put(p.getUUID(), now);
        UUID zid = d.getUUID("zone");
        ShopZones.Zone z = null;
        for (ServerLevel w : p.getServer().getAllLevels()) {
            z = ShopZones.get(w).byIdAny(zid);
            if (z != null) break;
        }
        if (z == null || !z.canManage(p.getUUID())) return;
        Net.INSTANCE.send(p, new PhonePayloads.Apps(page(p.getServer(), z, d.getString("kind"), d.getString("period"), d.getInt("page"))));
    }

    public static void forget(UUID player) {
        LAST_REQUEST.remove(player);
    }

    /** Builds the answer: the filtered totals and one page of lines (newest first). */
    static CompoundTag page(MinecraftServer server, ShopZones.Zone z, String kind, String period, int page) {
        long today = server.overworld().getDayTime() / 24000L;
        long fromDay = "today".equals(period) ? today : "week".equals(period) ? today - 6 : Long.MIN_VALUE;
        int only = "sales".equals(kind) ? SALE : "buys".equals(kind) ? BUY : -1;
        List<Entry> all = of(server, z.id);
        List<Entry> sel = new ArrayList<>();
        long revenue = 0, spent = 0, best = 0;
        int sales = 0, buys = 0;
        Entry bestE = null;
        for (int i = all.size() - 1; i >= 0; i--) {
            Entry e = all.get(i);
            if (e.day < fromDay || (only >= 0 && e.kind != only)) continue;
            sel.add(e);
            if (e.kind == SALE) {
                sales++;
                revenue = dev.tcgshop.lategame.EmpireKit.sat(revenue, e.price);
                if (bestE == null || e.price > best) { best = e.price; bestE = e; }
            } else {
                buys++;
                spent = dev.tcgshop.lategame.EmpireKit.sat(spent, e.price);
            }
        }
        int pages = Math.max(1, (sel.size() + PAGE - 1) / PAGE);
        page = Math.max(0, Math.min(pages - 1, page));
        CompoundTag out = new CompoundTag();
        out.putString("k", "sales_history");
        out.putUUID("zone", z.id);
        out.putString("kind", only == SALE ? "sales" : only == BUY ? "buys" : "all");
        out.putString("period", fromDay == Long.MIN_VALUE ? "all" : fromDay == today ? "today" : "week");
        out.putInt("page", page);
        out.putInt("pages", pages);
        out.putInt("total", sel.size());
        out.putInt("stored", all.size());
        out.putInt("max", Math.max(1, EconomyConfig.INSTANCE.salesHistoryMax));
        out.putLong("day", today);
        out.putLong("now", System.currentTimeMillis());
        out.putLong("revenue", revenue);
        out.putLong("spent", spent);
        out.putInt("sales", sales);
        out.putInt("buys", buys);
        out.putLong("avg", sales == 0 ? 0 : revenue / sales);
        out.putLong("avgBuy", buys == 0 ? 0 : spent / buys);
        if (bestE != null) out.put("best", bestE.toNbt());
        ListTag l = new ListTag();
        for (int i = page * PAGE; i < Math.min(sel.size(), (page + 1) * PAGE); i++) l.add(sel.get(i).toNbt());
        out.put("list", l);
        return out;
    }

    // ---------------------------------------------------------------- pruning

    /** Ticks between two {@link #prune} passes (5 min). */
    private static final int PRUNE_EVERY = 6000;

    /** Server tick end: every {@link #PRUNE_EVERY} ticks drops the history of shops that no longer exist. */
    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % PRUNE_EVERY == 0 && server.getTickCount() > 0) prune(server);
    }

    /**
     * Drops the lines of shops no level knows any more (deleted or abandoned for good). Dormant shops are kept (byIdAny
     * finds them), so a restored shop keeps its history.
     */
    public static void prune(MinecraftServer server) {
        SalesHistory h = get(server);
        if (h.shops.isEmpty()) return;
        java.util.Set<UUID> known = new java.util.HashSet<>();
        for (ServerLevel w : server.getAllLevels()) for (ShopZones.Zone z : ShopZones.get(w).allAndDormant()) known.add(z.id);
        if (h.shops.keySet().retainAll(known)) h.setDirty();
    }

    // ---------------------------------------------------------------- save

    private static SalesHistory fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        SalesHistory s = new SalesHistory();
        CompoundTag o = nbt.getCompound("shops");
        for (String k : o.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException ex) {
                continue;
            }
            ListTag l = o.getList(k, Tag.TAG_COMPOUND);
            ArrayDeque<Entry> q = new ArrayDeque<>();
            for (int i = 0; i < l.size(); i++) q.addLast(Entry.fromNbt(l.getCompound(i)));
            if (!q.isEmpty()) s.shops.put(id, q);
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        int max = Math.max(1, EconomyConfig.INSTANCE.salesHistoryMax);
        CompoundTag o = new CompoundTag();
        for (Iterator<Map.Entry<UUID, ArrayDeque<Entry>>> it = shops.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<UUID, ArrayDeque<Entry>> me = it.next();
            ArrayDeque<Entry> q = me.getValue();
            while (q.size() > max) q.pollFirst(); // a lowered salesHistoryMax trims old shops too
            if (q.isEmpty()) { it.remove(); continue; }
            ListTag l = new ListTag();
            for (Entry e : q) l.add(e.toNbt());
            o.put(me.getKey().toString(), l);
        }
        nbt.put("shops", o);
        return nbt;
    }
}
