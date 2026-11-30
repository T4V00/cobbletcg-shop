package dev.tcgshop.entity;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * 1.4.0 (O, B3): one entity query per shop, class and game tick for the NPC AI checks that only count or look for "any"
 * (customers ahead in the register line, cashiers already serving someone, guards already chasing something), instead of
 * one box query per NPC and check.
 * <p>
 * The snapshot covers the zone box grown by a margin larger than any box asked for, so an entity that walks during the
 * same tick can never cross from outside the snapshot into a box asked for. Every answer is then filtered exactly as
 * {@code Level.getEntitiesOfClass} filters: the entity's bounding box intersecting the asked box, the caller's predicate,
 * and not removed (discarded / unloaded entities leave the level at once). A customer or shop worker added to the level
 * (spawned or loaded with a chunk) drops every snapshot, so newcomers are seen at once too. Boxes that do not fit inside
 * the snapshot fall back to a normal query. Only order-independent callers use it (counts and "any" checks): a snapshot
 * keeps the entities in the order of the moment it was taken.
 * <p>
 * Each NPC asks at most once per tick, so an NPC asking a second time on the same snapshot means time moved on without
 * the game time changing (the selftests tick NPCs in a loop at a frozen game time): the snapshot is then taken again.
 */
public final class ZoneCrowd {
    private ZoneCrowd() {}

    /** Margins (blocks) around the zone box: customers (largest box asked: zone + 8) and staff (largest: zone + 32). */
    private static final double CUSTOMER_MARGIN = 16, STAFF_MARGIN = 40;

    private record Snap(ServerLevel level, long time, AABB box, List<? extends Entity> all, java.util.Set<Entity> askers) {}

    private static final Map<UUID, Snap> CUSTOMERS = new HashMap<>(), STAFF = new HashMap<>();

    public static void register() {
        ServerEvents.ENTITY_LOAD.register((entity, world) -> {
            if (entity instanceof CustomerEntity) CUSTOMERS.clear();
            else if (entity instanceof EmployeeEntity) STAFF.clear();
        });
        ServerEvents.STOPPED.register(server -> {
            clear();
            CustomerEntity.displaysChanged(); // drops the customers' display lists (they hold block entities of that world)
        });
    }

    /** Drops every snapshot (end of a level tick, server stop). */
    public static void clear() {
        if (!CUSTOMERS.isEmpty()) CUSTOMERS.clear();
        if (!STAFF.isEmpty()) STAFF.clear();
    }

    /** The customers whose bounding box intersects {@code box} and that pass {@code pred}, as getEntitiesOfClass gives them (any order). */
    public static List<CustomerEntity> customers(Entity asker, ServerLevel w, ShopZones.Zone z, AABB box, Predicate<? super CustomerEntity> pred) {
        return query(asker, w, z, CustomerEntity.class, CUSTOMERS, CUSTOMER_MARGIN, box, pred);
    }

    /** The shop workers (guards, cashiers) whose bounding box intersects {@code box} and that pass {@code pred} (any order). */
    public static List<EmployeeEntity> staff(Entity asker, ServerLevel w, ShopZones.Zone z, AABB box, Predicate<? super EmployeeEntity> pred) {
        return query(asker, w, z, EmployeeEntity.class, STAFF, STAFF_MARGIN, box, pred);
    }

    private static <T extends Entity> List<T> query(Entity asker, ServerLevel w, ShopZones.Zone z, Class<T> cls, Map<UUID, Snap> map, double margin,
                                                    AABB box, Predicate<? super T> pred) {
        long now = w.getGameTime();
        Snap s = map.get(z.id);
        AABB big = z.box().inflate(margin);
        if (!contains(big, box)) return w.getEntitiesOfClass(cls, box, pred);
        if (s == null || s.level() != w || s.time() != now || !s.box().equals(big) || s.askers().contains(asker)) {
            if (map.size() > 256) map.clear();
            s = new Snap(w, now, big, w.getEntitiesOfClass(cls, big, e -> true), java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()));
            map.put(z.id, s);
        }
        s.askers().add(asker);
        List<T> out = new ArrayList<>();
        for (Entity e : s.all()) {
            if (e.isRemoved() || !cls.isInstance(e) || !e.getBoundingBox().intersects(box)) continue;
            T t = cls.cast(e);
            if (pred.test(t)) out.add(t);
        }
        return out;
    }

    private static boolean contains(AABB outer, AABB inner) {
        return inner.minX >= outer.minX && inner.minY >= outer.minY && inner.minZ >= outer.minZ
                && inner.maxX <= outer.maxX && inner.maxY <= outer.maxY && inner.maxZ <= outer.maxZ;
    }

    /** For the selftest: how many snapshots are kept. */
    static int snapshots() { return CUSTOMERS.size() + STAFF.size(); }
}
