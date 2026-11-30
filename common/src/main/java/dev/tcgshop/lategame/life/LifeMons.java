package dev.tcgshop.lategame.life;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.luxury.house.MansionPokemon;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6) real Pokémon the ranch (residents on the mansion lawn) and the shop mascots keep in the world, only with
 * Cobblemon installed (through CobblemonActors, by reflection). Each system declares every 10 s which Pokémon it wants
 * ({@link #sync}: key -> species, level, home, radius); this class keeps them:
 * <ul>
 *   <li>a wanted Pokémon whose home is loaded with ticking entities and whose entity is missing is spawned there (wild,
 *       uncatchable, invulnerable, cannot be battled, persistent; tags {@link #TAG}, a key tag and MansionPokemon.TAG,
 *       so the mansion's Poké Ball hook and its on-load rules protect it too);</li>
 *   <li>one that wandered further than its radius goes back home; one no longer wanted is removed (at once when
 *       loaded, otherwise when its chunk loads);</li>
 *   <li>on load, an entity with our tag that is not the current one of its key (a duplicate, a removed resident) is
 *       removed on the next tick.</li>
 * </ul>
 * Without Cobblemon nothing is spawned and the systems work without the visible Pokémon. Save: LifeState.mons.
 */
public final class LifeMons {
    private LifeMons() {}

    public static final String TAG = "tcgshop_life_mon";
    private static final String KEY_PREFIX = "tcgshop_lk:";
    private static final List<Object[]> PURGE = new ArrayList<>();

    /** What a system wants kept: species (Cobblemon id), level, home and radius. */
    public record Want(String species, int level, ResourceKey<Level> dim, Vec3 home, int radius) {}

    public static void register() {
        ServerEvents.ENTITY_LOAD.register((entity, world) -> {
            if (!entity.getTags().contains(TAG)) return;
            String key = keyOf(entity);
            LifeState.Mon m = key == null ? null : LifeState.get(world.getServer()).mons.get(key);
            if (m == null || !entity.getUUID().equals(m.entity)) PURGE.add(new Object[]{world.dimension(), entity.getUUID()});
        });
        ServerEvents.TICK_END.register(s -> {
            if (PURGE.isEmpty()) return;
            for (Object[] o : new ArrayList<>(PURGE)) {
                @SuppressWarnings("unchecked") ServerLevel w = s.getLevel((ResourceKey<Level>) o[0]);
                Entity e = w == null ? null : w.getEntity((UUID) o[1]);
                if (e != null) e.discard();
            }
            PURGE.clear();
        });
        ServerEvents.STOPPED.register(s -> PURGE.clear());
    }

    @Nullable
    private static String keyOf(Entity e) {
        for (String t : e.getTags()) if (t.startsWith(KEY_PREFIX)) return t.substring(KEY_PREFIX.length());
        return null;
    }

    /**
     * Brings the kept Pokémon of one system (key prefix, e.g. "ranch:") in line with what it wants now: records of that
     * prefix that are not wanted any more are removed, new ones added, changed ones (species / home) replaced; then
     * every wanted one is spawned / sent home as needed.
     */
    public static void sync(MinecraftServer server, String prefix, Map<String, Want> wanted) {
        LifeState st = LifeState.get(server);
        boolean dirty = false;
        for (Map.Entry<String, LifeState.Mon> e : new ArrayList<>(st.mons.entrySet())) {
            if (!e.getKey().startsWith(prefix)) continue;
            Want w = wanted.get(e.getKey());
            LifeState.Mon m = e.getValue();
            if (w == null || !w.species().equals(m.species) || !w.dim().location().toString().equals(m.dim) || w.home().distanceToSqr(m.x, m.y, m.z) > 4) {
                despawn(server, m);
                st.mons.remove(e.getKey());
                dirty = true;
            }
        }
        boolean cobblemon = CobblemonActors.available();
        for (Map.Entry<String, Want> e : wanted.entrySet()) {
            Want w = e.getValue();
            LifeState.Mon m = st.mons.get(e.getKey());
            if (m == null) {
                m = new LifeState.Mon();
                m.species = w.species();
                m.level = w.level();
                m.dim = w.dim().location().toString();
                m.x = w.home().x;
                m.y = w.home().y;
                m.z = w.home().z;
                m.radius = w.radius();
                st.mons.put(e.getKey(), m);
                dirty = true;
            }
            if (cobblemon && keep(server, e.getKey(), m)) dirty = true;
        }
        if (dirty) st.setDirty();
    }

    /** Spawns / sends home one kept Pokémon; true = its record changed. */
    private static boolean keep(MinecraftServer server, String key, LifeState.Mon m) {
        ResourceLocation dl = ResourceLocation.tryParse(m.dim);
        ServerLevel w = dl == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dl));
        if (w == null) return false;
        BlockPos home = BlockPos.containing(m.x, m.y, m.z);
        if (!w.isPositionEntityTicking(home)) return false;
        Entity e = m.entity == null ? null : w.getEntity(m.entity);
        if (e != null && !e.isRemoved()) {
            double max = Math.max(2, m.radius);
            if (!e.isPassenger() && e.distanceToSqr(m.x, m.y, m.z) > max * max) {
                Vec3 back = spot(w, m);
                if (back != null) {
                    if (e instanceof Mob mob) mob.getNavigation().stop();
                    e.teleportTo(back.x, back.y, back.z);
                }
            }
            return false;
        }
        if (!CobblemonActors.speciesOk(m.species)) return false;
        try {
            Entity n = CobblemonActors.create(w, m.species, m.level);
            if (n == null) return false;
            Vec3 free = spot(w, m);
            if (free == null) return false;
            n.moveTo(free.x, free.y, free.z, w.random.nextFloat() * 360f, 0);
            n.addTag(TAG);
            n.addTag(KEY_PREFIX + key);
            n.addTag(MansionPokemon.TAG);
            n.setInvulnerable(true);
            if (n instanceof Mob mob) mob.setPersistenceRequired();
            CobblemonActors.setUnbattleable(n, true);
            CobblemonActors.noSpawnCap(n);
            if (!w.addFreshEntity(n)) return false;
            m.entity = n.getUUID();
            return true;
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[life] could not spawn {} for {}: {}", m.species, key, t.toString());
            return false;
        }
    }

    /** A free spot next to the home (2 blocks of room on solid ground), the home itself if it is open (water too), or null. */
    @Nullable
    private static Vec3 spot(ServerLevel w, LifeState.Mon m) {
        Vec3 at = new Vec3(m.x, m.y, m.z);
        Vec3 free = CobblemonSpawn.freeSpotNear(w, at, new Vec3(w.random.nextDouble() - 0.5, 0, w.random.nextDouble() - 0.5));
        if (free != null) return free;
        BlockPos p = BlockPos.containing(at);
        return w.getBlockState(p).getCollisionShape(w, p).isEmpty() && w.getBlockState(p.above()).getCollisionShape(w, p.above()).isEmpty() ? at : null;
    }

    private static void despawn(MinecraftServer server, LifeState.Mon m) {
        if (m.entity == null) return;
        ResourceLocation dl = ResourceLocation.tryParse(m.dim);
        ServerLevel w = dl == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dl));
        Entity e = w == null ? null : w.getEntity(m.entity);
        if (e != null) e.discard();
    }

    /** Removes every kept Pokémon of that prefix (the system was turned off). */
    public static void clear(MinecraftServer server, String prefix) {
        sync(server, prefix, new HashMap<>());
    }
}
