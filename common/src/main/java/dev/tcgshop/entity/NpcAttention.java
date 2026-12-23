package dev.tcgshop.entity;

import dev.tcgshop.network.NpcTalkPayload;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * 2.1.0: any mod NPC ({@link TcgNpc}) you right-click stops walking and keeps looking at you.
 * 2.4.0: and it stays for as long as a screen that came from it is open. The client says so once per second
 * ({@link NpcTalkPayload}, client side in dev.tcgshop.client.NpcTalkClient); the rules (times, distances, who is
 * believed) are in {@link NpcTalkRules}.
 * <p>
 * Movement is stopped for every class by mixin.MobAttentionMixin (Mob#interact HEAD and Mob#serverAiStep TAIL). What
 * makes an NPC leave without walking (life timers, end of a visit or shift, patience, teleports home) asks
 * {@link #talking(Entity)} in each class.
 * <p>
 * Several players can talk to the same NPC (it looks at the last one who did something, and is free when the last of
 * them is done); a player talks to one NPC at a time. Never holds an NPC that is busy: one with an attack target, a
 * hunting {@link Hunter}, riding or leashed, in a Pokémon battle or a scripted duel, rung out with the Closing Bell.
 * A plain right-click (no screen) also gives way to {@link TcgNpc#holdsForTalk()} and to water.
 * Server thread only; an NPC nobody talks to costs one isEmpty / one WeakHashMap lookup per tick.
 */
public final class NpcAttention {
    private static final Map<Mob, Map<UUID, NpcTalkRules.Talk>> TALKS = new WeakHashMap<>();
    /** Client side only: told about every right-click on a mod NPC (set by the client entry point). */
    public static Consumer<Mob> clientClick = m -> {};

    private NpcAttention() {}

    public static void register() {
        Net.INSTANCE.c2s(NpcTalkPayload.ID, NpcTalkPayload.CODEC);
        Net.INSTANCE.receive(NpcTalkPayload.ID, (p, player) -> player.server.execute(() -> beat(player, p.entityId(), p.open())));
        PlayerEvents.LEAVE.register(NpcAttention::forget);
        ServerEvents.STOPPED.register(s -> TALKS.clear());
    }

    /** The player right-clicked the NPC (main hand, server side): start or refresh the hold. */
    public static void focus(Mob mob, Player player) {
        if (mob.level().isClientSide || !(mob instanceof TcgNpc) || player.isSpectator()) return;
        talk(mob, player).click(mob.level().getGameTime());
    }

    /** 2.4.0: the NPC opens a screen for a player who did not click it (a scalper's offer, the duelist's table). */
    public static void invite(Mob mob, Player player) {
        if (mob.level().isClientSide || !(mob instanceof TcgNpc)) return;
        talk(mob, player).invite(mob.level().getGameTime());
    }

    private static NpcTalkRules.Talk talk(Mob mob, Player player) {
        UUID id = player.getUUID();
        TALKS.entrySet().removeIf(e -> e.getKey() != mob && e.getValue().remove(id) != null && e.getValue().isEmpty()); // one NPC per player
        return TALKS.computeIfAbsent(mob, m -> new HashMap<>(2)).computeIfAbsent(id, u -> new NpcTalkRules.Talk(mob.level().getGameTime()));
    }

    /** 2.4.0: the client's word that a screen of this NPC is open / was closed. Only for an NPC the player really dealt with. */
    private static void beat(ServerPlayer player, int entityId, boolean open) {
        if (TALKS.isEmpty() || !(player.level().getEntity(entityId) instanceof Mob mob)) return;
        Map<UUID, NpcTalkRules.Talk> m = TALKS.get(mob);
        NpcTalkRules.Talk t = m == null ? null : m.get(player.getUUID());
        if (t == null) return;
        long now = mob.level().getGameTime();
        if (!open) t.close(now);
        else if (present(mob, player)) t.beat(now);
    }

    private static boolean present(Mob mob, Player p) {
        return p != null && p.isAlive() && !p.isSpectator() && p.level() == mob.level()
                && p.distanceToSqr(mob) <= NpcTalkRules.SCREEN_RANGE * NpcTalkRules.SCREEN_RANGE;
    }

    private static void forget(ServerPlayer p) {
        if (!TALKS.isEmpty()) TALKS.values().removeIf(m -> m.remove(p.getUUID()) != null && m.isEmpty());
    }

    /** Stops holding this NPC (e.g. a script that needs it to walk right now). */
    public static void release(Mob mob) {
        if (!TALKS.isEmpty()) TALKS.remove(mob);
    }

    /** Standing still for someone right now. */
    public static boolean isHeld(Mob mob) { return holder(mob) != null; }

    /**
     * 2.4.0: somebody has (or is just getting) a screen of this NPC open. While true its class must not discard it, end
     * its visit or shift, run out its patience or teleport it. Server side; false on the client.
     */
    public static boolean talking(Entity e) {
        if (TALKS.isEmpty() || !(e instanceof Mob mob) || e.level().isClientSide) return false;
        Map<UUID, NpcTalkRules.Talk> m = TALKS.get(mob);
        if (m == null || !mob.isAlive()) return false;
        long now = mob.level().getGameTime();
        for (Map.Entry<UUID, NpcTalkRules.Talk> t : m.entrySet())
            if (t.getValue().talking(now) && present(mob, mob.level().getPlayerByUUID(t.getKey()))) return true;
        return false;
    }

    /** 2.4.0: a window of this NPC is open right now (unlike {@link #talking}, a click alone does not count). */
    public static boolean screenOpen(Entity e) {
        if (TALKS.isEmpty() || !(e instanceof Mob mob) || e.level().isClientSide) return false;
        Map<UUID, NpcTalkRules.Talk> m = TALKS.get(mob);
        if (m == null) return false;
        long now = mob.level().getGameTime();
        for (NpcTalkRules.Talk t : m.values()) if (t.screen(now)) return true;
        return false;
    }

    /** 2.4.0: {@link #talking(Entity)} for managers that only keep the NPC's UUID. */
    public static boolean talking(UUID npc) {
        if (TALKS.isEmpty() || npc == null) return false;
        for (Mob m : TALKS.keySet()) if (npc.equals(m.getUUID())) return talking(m);
        return false;
    }

    /** The player it stands still for: the last one who did something, or null. */
    private static Player holder(Mob mob) {
        if (TALKS.isEmpty()) return null;
        Map<UUID, NpcTalkRules.Talk> m = TALKS.get(mob);
        if (m == null || busy(mob)) return null;
        long now = mob.level().getGameTime();
        boolean plain = !mob.isInWater() && !mob.isInLava() && (!(mob instanceof TcgNpc n) || n.holdsForTalk());
        Player best = null;
        long last = Long.MIN_VALUE;
        for (Map.Entry<UUID, NpcTalkRules.Talk> e : m.entrySet()) {
            NpcTalkRules.Talk t = e.getValue();
            Player p = mob.level().getPlayerByUUID(e.getKey());
            if (!present(mob, p) || t.contact() < last && best != null) continue;
            if (t.screen(now) || plain && t.click(now, p.distanceToSqr(mob))) {
                best = p;
                last = t.contact();
            }
        }
        return best;
    }

    /** End of Mob#serverAiStep (server side): keeps a held NPC still and facing its player. */
    public static void tick(Mob mob) {
        if (TALKS.isEmpty()) return;
        Map<UUID, NpcTalkRules.Talk> m = TALKS.get(mob);
        if (m == null) return;
        long now = mob.level().getGameTime();
        m.values().removeIf(t -> t.over(now));
        if (m.isEmpty()) {
            TALKS.remove(mob);
            return;
        }
        Player p = holder(mob);
        if (p == null) return;
        // stand still this tick (travel() runs after serverAiStep with these inputs)
        mob.getNavigation().stop();
        mob.xxa = 0;
        mob.zza = 0;
        mob.setSpeed(0);
        if (!mob.isInWater() && !mob.isInLava()) mob.setJumping(false); // 2.4.0: in water it keeps afloat
        Vec3 v = mob.getDeltaMovement();
        if (v.x != 0 || v.z != 0) mob.setDeltaMovement(0, v.y, 0); // 2.4.0: a push, a hit or a current does not carry it away
        // face the player: look control for the next ticks, and the head/body turned now
        mob.getLookControl().setLookAt(p, 30f, 30f);
        double dx = p.getX() - mob.getX(), dz = p.getZ() - mob.getZ();
        double dy = p.getEyeY() - mob.getEyeY();
        float yaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f;
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        mob.setYHeadRot(Mth.approachDegrees(mob.getYHeadRot(), yaw, 30f));
        mob.setXRot(Mth.approachDegrees(mob.getXRot(), pitch, 20f));
        float body = Mth.approachDegrees(mob.yBodyRot, yaw, 15f);
        mob.setYBodyRot(body);
        mob.setYRot(body);
    }

    /** Something more urgent than a conversation. */
    private static boolean busy(Mob mob) {
        if (ClosingBell.isLeaving(mob)) return true; // 2.1.1: rung out with the Closing Bell: keeps walking away
        if (!mob.isAlive() || mob.getTarget() != null || mob.isPassenger() || mob.isVehicle() || mob.isLeashed()) return true;
        if (mob instanceof Hunter h && h.isHunting()) return true;
        return dev.tcgshop.compat.CobblemonBattles.isFighting(mob) || dev.tcgshop.compat.NpcPokemonDuel.busy(mob);
    }
}
