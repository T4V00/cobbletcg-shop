package dev.tcgshop.ptcg.challenge;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.ChallengerEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.8.0: the Challenger's appearances. Like the Wandering Duelist (world/duelist/WanderingDuelists: a check every
 * 30 s during the day for each Overworld surface player outside shops) but four times rarer, with a longer cooldown,
 * and he only stands on open ground (no table: his best-of-3 is played on the phone). Never for a player who already
 * beat this week's challenger, never two within 256 blocks.
 */
public final class ChallengerSpawns {
    private static final int CHECK_EVERY = 600;
    /** Chance per check per player (the Wandering Duelist's default is 0.008). */
    public static final double CHANCE = 0.002;
    /** Per-player cooldown between appearances (server ticks): 2 hours. */
    private static final int COOLDOWN = 2 * 3600 * 20;
    private static final Map<UUID, Integer> LAST = new HashMap<>();

    private ChallengerSpawns() {}

    static void register() {
        ServerEvents.LEVEL_TICK_END.register(ChallengerSpawns::worldTick);
        ServerEvents.STOPPED.register(s -> LAST.clear());
    }

    private static void worldTick(ServerLevel w) {
        if (w.dimension() != Level.OVERWORLD || w.getGameTime() % CHECK_EVERY != 431) return;
        if (!w.isDay() || !CobbleDollarsBridge.isAvailable() || ChallengeRegistry.ladder().challengers().isEmpty()) return;
        List<ServerPlayer> players = new ArrayList<>(w.getPlayers(p -> !p.isSpectator() && !p.isCreative()));
        if (players.isEmpty()) return;
        java.util.Collections.shuffle(players, new java.util.Random(w.getGameTime()));
        int now = w.getServer().getTickCount();
        long wk = Challenges.week();
        for (ServerPlayer p : players) {
            Integer last = LAST.get(p.getUUID());
            if (last != null && now - last < COOLDOWN && now >= last) continue;
            if (w.random.nextDouble() >= CHANCE) continue;
            if (!w.canSeeSky(p.blockPosition()) || PtcgDuels.busy(p.getUUID()) || nearShop(w, p.blockPosition(), 24)) continue;
            ChallengeState.Player ps = ChallengeState.get(w.getServer()).peek(p.getUUID());
            if (ps != null && (ps.challengerWeek == wk || ps.run != null)) continue;
            if (trySpawn(w, p, false) != null) return; // at most one per check
        }
    }

    /** Spawns this week's challenger 14–28 blocks from the player (force = command: 4–10 blocks, no cooldown). */
    @Nullable
    public static ChallengerEntity trySpawn(ServerLevel w, ServerPlayer p, boolean force) {
        if (w.dimension() != Level.OVERWORLD) return null;
        ChallengerLadder.Entry e = ChallengeRegistry.ladder().forWeek(Challenges.week());
        if (e == null) return null;
        if (!w.getEntitiesOfClass(ChallengerEntity.class, p.getBoundingBox().inflate(force ? 32 : 256), x -> true).isEmpty()) return null;
        RandomSource r = w.random;
        for (int attempt = 0; attempt < 24; attempt++) {
            double ang = r.nextDouble() * Math.PI * 2;
            int dist = (force ? 4 : 14) + r.nextInt(force ? 7 : 15);
            int x = (int) Math.floor(p.getX() + Math.cos(ang) * dist), z = (int) Math.floor(p.getZ() + Math.sin(ang) * dist);
            BlockPos at = site(w, x, z, p.getY(), force);
            if (at == null) continue;
            ChallengerEntity c = TcgEntities.CHALLENGER.create(w);
            if (c == null) return null;
            c.setup(e, Challenges.week());
            c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) Math.toDegrees(Math.atan2(p.getZ() - at.getZ(), p.getX() - at.getX())) - 90f, 0f);
            if (!w.addFreshEntity(c)) return null;
            w.sendParticles(ParticleTypes.END_ROD, c.getX(), c.getY() + 1, c.getZ(), 20, 0.4, 0.8, 0.4, 0.02);
            w.playSound(null, at, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1f, 0.8f);
            LAST.put(p.getUUID(), w.getServer().getTickCount());
            p.displayClientMessage(Component.translatable("tcgshop.challenger.arrived", c.getName()).withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC), false);
            return c;
        }
        return null;
    }

    /** Open, solid, dry ground in a loaded and ticking chunk, not in or near a shop; null = not here. */
    @Nullable
    private static BlockPos site(ServerLevel w, int x, int z, double nearY, boolean force) {
        if (!w.hasChunk(x >> 4, z >> 4)) return null;
        int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos at = new BlockPos(x, y, z);
        if (Math.abs(y - nearY) > (force ? 6 : 10) || !w.isPositionEntityTicking(at) || !w.canSeeSky(at)) return null;
        if (w.getBiome(at).is(BiomeTags.IS_OCEAN) || w.getBiome(at).is(BiomeTags.IS_RIVER)) return null;
        BlockState ground = w.getBlockState(at.below());
        if (!ground.isRedstoneConductor(w, at.below()) || !ground.getFluidState().isEmpty()) return null;
        if (!w.getBlockState(at).getCollisionShape(w, at).isEmpty() || !w.getBlockState(at.above()).getCollisionShape(w, at.above()).isEmpty()) return null;
        if (!w.getFluidState(at).isEmpty()) return null;
        if (!force && nearShop(w, at, 16)) return null;
        return at;
    }

    private static boolean nearShop(ServerLevel w, BlockPos pos, int margin) {
        AABB b = new AABB(pos).inflate(8);
        for (ShopZones.Zone z : ShopZones.get(w).all()) if (z.box().inflate(margin).intersects(b)) return true;
        return false;
    }

    /** A line from the challenger near this player, if he is still around. */
    static void say(ServerPlayer p, String cat) {
        for (ChallengerEntity c : p.serverLevel().getEntitiesOfClass(ChallengerEntity.class, p.getBoundingBox().inflate(48), x -> x.isAlive())) {
            c.say(cat);
            return;
        }
    }
}
