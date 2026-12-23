package dev.tcgshop.visitors;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.TempPokemon;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.0.0 (Phase 6): the Pelipper Courier. Purely visual (no item moves with it): when a phone order is dropped off
 * because no courier could reach the buyer (2.4.0, delivery.Deliveries; before, at every phone order) or a Pokémon delivery shipment arrives, a Pelipper (a real Cobblemon entity, made like the event actors: uncatchable,
 * invulnerable, unbattleable, temporary = never saved, purged on load) flies in, hovers over the player, drops a
 * "package" puff and flies off. Nothing without Cobblemon or without the actor save hook (ActorModule.ready()).
 * Flights are a short in-memory list moved every tick (normally empty).
 */
public final class PelipperCourier {
    private PelipperCourier() {}

    public static final String SPECIES = "pelipper";
    static final int ARRIVE = 50, HOVER = 50, DEPART = 50;

    private static final class Flight {
        final ResourceKey<Level> dim;
        final UUID entity;
        @Nullable final UUID player;
        final Vec3 from;
        Vec3 at;
        int age;

        Flight(ResourceKey<Level> dim, UUID entity, @Nullable UUID player, Vec3 from, Vec3 at) {
            this.dim = dim;
            this.entity = entity;
            this.player = player;
            this.from = from;
            this.at = at;
        }
    }

    private static final List<Flight> FLIGHTS = new ArrayList<>();
    private static final Map<UUID, Long> LAST = new HashMap<>();
    private static boolean warned;

    /** A Pokémon delivery shipment arrived: the Pelipper visits the owner if online (at = null: wherever they are). */
    public static void onShipmentArrived(MinecraftServer s, UUID owner, @Nullable BlockPos at) {
        if (s == null || owner == null) return;
        ServerPlayer p = s.getPlayerList().getPlayer(owner);
        if (p == null) return;
        Vec3 to = at == null || at.equals(BlockPos.ZERO) ? p.position() : Vec3.atBottomCenterOf(at);
        if (flyTo(p.serverLevel(), to, owner, false))
            p.displayClientMessage(Component.translatable("tcgshop.visitor.pelipper.shipment").withStyle(ChatFormatting.AQUA), true);
    }

    /** Starts a flight to that spot (following the player while it lasts). force = ignore the cooldown (test command). */
    public static boolean flyTo(ServerLevel w, Vec3 to, @Nullable UUID player, boolean force) {
        if (!VisitorsConfig.INSTANCE.pelipperCourier || !dev.tcgshop.events.actor.ActorModule.ready()) return false;
        long now = w.getServer().overworld().getGameTime();
        if (player != null && !force) {
            Long last = LAST.get(player);
            if (last != null && now - last >= 0 && now - last < VisitorsConfig.INSTANCE.pelipperCooldownSeconds * 20L) return false;
        }
        if (FLIGHTS.size() >= 16) return false;
        try {
            Entity e = CobblemonActors.create(w, SPECIES, 30);
            if (e == null) return false;
            double ang = w.random.nextDouble() * Math.PI * 2;
            Vec3 from = to.add(Math.cos(ang) * 18, 14, Math.sin(ang) * 18);
            e.moveTo(from.x, from.y, from.z, 0, 0);
            e.setInvulnerable(true);
            e.setNoGravity(true);
            if (e instanceof Mob m) { m.setNoAi(true); m.setPersistenceRequired(); }
            CobblemonActors.setUnbattleable(e, true);
            CobblemonActors.noSpawnCap(e);
            TempPokemon.mark(e); // before adding: never saved, purged on load
            if (!w.addFreshEntity(e)) { TempPokemon.release(e); return false; }
            FLIGHTS.add(new Flight(w.dimension(), e.getUUID(), player, from, to.add(0, 2.6, 0)));
            if (player != null) LAST.put(player, now);
            return true;
        } catch (Throwable t) {
            if (!warned) {
                warned = true;
                TcgShop.LOGGER.warn("[visitors] Pelipper Courier disabled: {}", t.toString());
            }
            return false;
        }
    }

    /** Every server tick (Visitors.tick); nothing to do when no flight is running. */
    static void tick(MinecraftServer s) {
        if (FLIGHTS.isEmpty()) return;
        for (Iterator<Flight> it = FLIGHTS.iterator(); it.hasNext(); ) {
            Flight f = it.next();
            ServerLevel w = s.getLevel(f.dim);
            Entity e = w == null ? null : w.getEntity(f.entity);
            if (e == null || e.isRemoved()) { it.remove(); continue; }
            f.age++;
            if (f.player != null && f.age < ARRIVE + HOVER) {
                ServerPlayer p = s.getPlayerList().getPlayer(f.player);
                if (p != null && p.level() == w) f.at = p.position().add(0, 2.6, 0);
            }
            Vec3 pos;
            if (f.age <= ARRIVE) pos = lerp(f.from, f.at, ease(f.age / (double) ARRIVE));
            else if (f.age <= ARRIVE + HOVER) {
                pos = f.at.add(0, Math.sin(f.age * 0.25) * 0.15, 0);
                if (f.age == ARRIVE + HOVER / 2) drop(w, e);
            } else {
                double t = (f.age - ARRIVE - HOVER) / (double) DEPART;
                pos = lerp(f.at, f.at.add(f.at.subtract(f.from).multiply(1, 0, 1).normalize().scale(20)).add(0, 14, 0), ease(t));
            }
            Vec3 d = pos.subtract(e.position());
            float yaw = d.horizontalDistanceSqr() > 1e-4 ? (float) (Math.toDegrees(Math.atan2(d.z, d.x)) - 90.0) : e.getYRot();
            e.moveTo(pos.x, pos.y, pos.z, yaw, 0);
            e.setYHeadRot(yaw);
            if (f.age >= ARRIVE + HOVER + DEPART) {
                w.sendParticles(ParticleTypes.CLOUD, e.getX(), e.getY() + 0.5, e.getZ(), 10, 0.4, 0.4, 0.4, 0.02);
                TempPokemon.release(e);
                e.discard();
                it.remove();
            }
        }
    }

    private static void drop(ServerLevel w, Entity e) {
        CobblemonActors.cry(e);
        w.sendParticles(ParticleTypes.HAPPY_VILLAGER, e.getX(), e.getY() - 0.5, e.getZ(), 12, 0.4, 0.4, 0.4, 0.05);
        w.sendParticles(ParticleTypes.SPLASH, e.getX(), e.getY() - 0.2, e.getZ(), 16, 0.4, 0.2, 0.4, 0.1);
        w.playSound(null, e.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.8f, 0.8f);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return new Vec3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t);
    }

    private static double ease(double t) {
        double x = Math.max(0, Math.min(1, t));
        return x * x * (3 - 2 * x);
    }

    /** Server stop: the entities are never saved, only the list is cleared. */
    static void clear() {
        FLIGHTS.clear();
        LAST.clear();
    }
}
