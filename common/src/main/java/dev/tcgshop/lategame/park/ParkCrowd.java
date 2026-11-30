package dev.tcgshop.lategame.park;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) the visible park: while any player is within ParkConfig.crowdRange blocks of a park's centre (same
 * dimension, centre chunk loaded) ParkSim's step calls {@link #step} and the park is "active" for 30 s; its NPCs
 * (ParkNpcEntity) discard themselves when it is not. Each step: one operator per placed ride that has one hired (next to
 * its booth), the hired mechanics and mascots by the gate, and up to ParkConfig.maxTourists tourists, one per visitor of
 * the step, spawned outside the entrance gate with a plan of up to three running rides (picked by popularity), maybe a
 * stand, and the way out.
 */
public final class ParkCrowd {
    private ParkCrowd() {}

    /** Owner -> game time until which the park counts as active. */
    private static final Map<UUID, Long> ACTIVE = new HashMap<>();

    static boolean active(UUID owner, long now) {
        Long until = ACTIVE.get(owner);
        return until != null && now <= until;
    }

    static void step(ServerLevel w, UUID owner, ParkData p, int visitors) {
        ParkIndex.Zone z = ParkIndex.of(w.getServer(), owner);
        if (z == null || !z.dim().equals(ParkIndex.dimId(w))) return;
        BlockPos centre = z.centre();
        if (!w.isLoaded(centre)) return;
        int range = ParkConfig.INSTANCE.crowdRange;
        boolean near = false;
        for (ServerPlayer sp : w.players()) {
            double dx = sp.getX() - centre.getX(), dz = sp.getZ() - centre.getZ();
            if (dx * dx + dz * dz <= (double) range * range) { near = true; break; }
        }
        if (!near) { ACTIVE.remove(owner); return; }
        ACTIVE.put(owner, w.getGameTime() + 600);
        List<ParkNpcEntity> npcs = w.getEntitiesOfClass(ParkNpcEntity.class, z.box(w.getMinBuildHeight(), w.getMaxBuildHeight()).inflate(16),
                e -> owner.equals(e.owner) && e.isAlive());
        List<ParkData.Struct> all = p.structures();
        ParkData.Struct gate = null;
        for (ParkData.Struct s : all) if (s.kind() == ParkKind.GATE && w.isLoaded(s.pos())) gate = s;
        // operators
        for (ParkData.Struct s : all) {
            ParkKind k = s.kind();
            if (k == null || !k.ride() || !s.operator() || !w.isLoaded(s.pos())) continue;
            boolean have = false;
            for (ParkNpcEntity e : npcs) if (e.role() == ParkNpcEntity.OPERATOR && e.structId == s.id()) have = true;
            if (have) continue;
            BlockPos at = operatorSpot(w, s);
            if (at == null) continue;
            ParkNpcEntity e = ParkNpcEntity.create(w, owner, ParkNpcEntity.OPERATOR, at);
            e.structId = s.id();
            w.addFreshEntity(e);
        }
        for (ParkNpcEntity e : npcs) { // operators of rides that are gone or lost their operator
            if (e.role() != ParkNpcEntity.OPERATOR) continue;
            ParkData.Struct s = p.byId(e.structId);
            if (s == null || !s.operator()) e.discard();
        }
        BlockPos base = gate != null ? inside(w, gate) : ground(w, centre);
        if (base != null) {
            balance(w, owner, npcs, ParkNpcEntity.MECHANIC, p.mechanics(), base);
            balance(w, owner, npcs, ParkNpcEntity.MASCOT, p.mascots(), base);
        }
        // tourists
        if (gate == null || visitors <= 0) return;
        int tourists = 0;
        for (ParkNpcEntity e : npcs) if (e.role() == ParkNpcEntity.TOURIST) tourists++;
        int spawn = Math.min(visitors, Math.min(4, ParkConfig.INSTANCE.maxTourists - tourists));
        ParkDesign gd = ParkDesign.get(ParkKind.GATE);
        if (gd == null || spawn <= 0) return;
        BlockPos outside = ground(w, gd.queuePos(gate.pos(), gate.facing()));
        if (outside == null) return;
        boolean night = ThemePark.night(w);
        for (int i = 0; i < spawn; i++) {
            ParkNpcEntity e = ParkNpcEntity.create(w, owner, ParkNpcEntity.TOURIST, outside.offset(w.random.nextInt(3) - 1, 0, w.random.nextInt(3) - 1));
            plan(w, e, all, night, outside, w.random);
            if (!e.plan.isEmpty()) w.addFreshEntity(e);
        }
    }

    private static void balance(ServerLevel w, UUID owner, List<ParkNpcEntity> npcs, int role, int want, BlockPos at) {
        int have = 0;
        for (ParkNpcEntity e : npcs) {
            if (e.role() != role) continue;
            if (have >= want) e.discard();
            else have++;
        }
        for (; have < want; have++) w.addFreshEntity(ParkNpcEntity.create(w, owner, role, at));
    }

    /** Up to three running rides by popularity, maybe a stand, then out through the gate. */
    private static void plan(ServerLevel w, ParkNpcEntity e, List<ParkData.Struct> all, boolean night, BlockPos exit, RandomSource r) {
        List<ParkData.Struct> rides = new ArrayList<>(), stands = new ArrayList<>();
        for (ParkData.Struct s : all) {
            ParkKind k = s.kind();
            if (k == null || !w.isLoaded(s.pos())) continue;
            if (k.ride() && s.running()) rides.add(s);
            if (k.stand()) stands.add(s);
        }
        int n = rides.isEmpty() ? 0 : 1 + r.nextInt(3);
        for (int i = 0; i < n && !rides.isEmpty(); i++) {
            double sum = 0;
            for (ParkData.Struct s : rides) sum += Math.max(1, ParkData.popularity(s, night));
            double pick = r.nextDouble() * sum;
            ParkData.Struct chosen = rides.get(rides.size() - 1);
            for (ParkData.Struct s : rides) {
                pick -= Math.max(1, ParkData.popularity(s, night));
                if (pick <= 0) { chosen = s; break; }
            }
            rides.remove(chosen);
            ParkDesign d = ParkDesign.get(chosen.kind());
            if (d == null) continue;
            BlockPos q = ground(w, d.queuePos(chosen.pos(), chosen.facing()));
            if (q == null) continue;
            int ticks = ParkConfig.INSTANCE.rideCycleSeconds[chosen.kind().rideIndex] * 20;
            e.plan.add(new ParkNpcEntity.Stop(q, d.exitPos(chosen.pos(), chosen.facing()), chosen.id(), ticks, false, false));
            if (!stands.isEmpty() && r.nextInt(3) == 0) {
                ParkData.Struct s = stands.get(r.nextInt(stands.size()));
                ParkDesign sd = ParkDesign.get(s.kind());
                BlockPos sq = sd == null ? null : ground(w, sd.queuePos(s.pos(), s.facing()));
                if (sq != null) e.plan.add(new ParkNpcEntity.Stop(sq, null, s.id(), 0, true, false));
            }
        }
        if (n == 0 && !stands.isEmpty()) {
            ParkData.Struct s = stands.get(r.nextInt(stands.size()));
            ParkDesign sd = ParkDesign.get(s.kind());
            BlockPos sq = sd == null ? null : ground(w, sd.queuePos(s.pos(), s.facing()));
            if (sq != null) e.plan.add(new ParkNpcEntity.Stop(sq, null, s.id(), 0, true, false));
        }
        if (!e.plan.isEmpty()) e.plan.add(new ParkNpcEntity.Stop(exit, null, -1, 0, false, true));
    }

    @Nullable
    private static BlockPos operatorSpot(ServerLevel w, ParkData.Struct s) {
        ParkDesign d = ParkDesign.get(s.kind());
        if (d == null) return null;
        BlockPos side = ground(w, d.world(s.pos(), s.facing(), d.cx - 1, d.cy, d.cz));
        return side != null ? side : ground(w, d.queuePos(s.pos(), s.facing()));
    }

    /** A spot just inside the gate (its exit point). */
    @Nullable
    private static BlockPos inside(ServerLevel w, ParkData.Struct gate) {
        ParkDesign d = ParkDesign.get(ParkKind.GATE);
        return d == null ? null : ground(w, d.exitPos(gate.pos(), gate.facing()));
    }

    /** Booth of a broken ride of that park (for mechanics), or null. */
    @Nullable
    static BlockPos brokenRide(ServerLevel w, @Nullable UUID owner) {
        if (owner == null) return null;
        ParkData p = ThemePark.park(w.getServer(), owner);
        for (ParkData.Struct s : p.structures()) {
            if (!s.broken() || !w.isLoaded(s.pos())) continue;
            ParkDesign d = ParkDesign.get(s.kind());
            BlockPos q = d == null ? null : ground(w, d.queuePos(s.pos(), s.facing()));
            if (q != null) return q;
        }
        return null;
    }

    /** A random queue / exit spot of the park's attractions (mascots wander there). */
    @Nullable
    static BlockPos wanderSpot(ServerLevel w, @Nullable UUID owner, RandomSource r) {
        if (owner == null) return null;
        List<ParkData.Struct> all = ThemePark.park(w.getServer(), owner).structures();
        if (all.isEmpty()) return null;
        ParkData.Struct s = all.get(r.nextInt(all.size()));
        ParkDesign d = ParkDesign.get(s.kind());
        if (d == null || !w.isLoaded(s.pos())) return null;
        BlockPos q = r.nextBoolean() ? d.queuePos(s.pos(), s.facing()) : d.exitPos(s.pos(), s.facing());
        return ground(w, q.offset(r.nextInt(5) - 2, 0, r.nextInt(5) - 2));
    }

    /** A standable spot near p (same column, a few blocks up or down), or null. */
    @Nullable
    static BlockPos ground(ServerLevel w, BlockPos p) {
        if (!w.isLoaded(p)) return null;
        for (int dy = 3; dy >= -5; dy--) {
            BlockPos q = p.offset(0, dy, 0);
            BlockState below = w.getBlockState(q.below());
            if (below.isFaceSturdy(w, q.below(), net.minecraft.core.Direction.UP) || below.getBlock() instanceof net.minecraft.world.level.block.SlabBlock
                    || below.getBlock() instanceof net.minecraft.world.level.block.StairBlock) {
                if (w.getBlockState(q).getCollisionShape(w, q).isEmpty() && w.getBlockState(q.above()).getCollisionShape(w, q.above()).isEmpty()) return q;
            }
        }
        return null;
    }
}
