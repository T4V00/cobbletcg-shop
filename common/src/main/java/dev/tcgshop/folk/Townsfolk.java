package dev.tcgshop.folk;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.entity.EngineerEntity;
import dev.tcgshop.entity.TcgEntities;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** 2.7.0: brings the neighbours: a handful around players in a village, now and then somebody on the road. */
public final class Townsfolk {
    private Townsfolk() {}

    private static final int CHECK = 400, GIFTS_PER_DAY = 5;
    private static final Map<UUID, long[]> GIFTS = new HashMap<>();

    public static void register() {
        FolkConfig.load();
        ServerEvents.TICK_END.register(Townsfolk::tick);
        ServerEvents.STOPPED.register(s -> GIFTS.clear());
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgfolk").requires(s -> s.hasPermission(2))
                .then(Commands.argument("who", StringArgumentType.word()).suggests((c, b) -> {
                    for (FolkRole k : FolkRole.values()) b.suggest(k.key);
                    return b.buildFuture();
                }).executes(c -> {
                    ServerPlayer p = c.getSource().getPlayerOrException();
                    return spawn(p.serverLevel(), EngineerEntity.ground(p.serverLevel(), p.position(), 3, 6), FolkRole.byKey(StringArgumentType.getString(c, "who"))) == null ? 0 : 1;
                }))));
    }

    private static void tick(MinecraftServer s) {
        FolkConfig c = FolkConfig.INSTANCE;
        if (!c.enabled || s.getTickCount() % CHECK != 137) return;
        for (ServerPlayer p : List.copyOf(s.getPlayerList().getPlayers())) {
            if (p.isSpectator() || p.level().dimension() != Level.OVERWORLD) continue;
            ServerLevel w = p.serverLevel();
            RandomSource r = w.random;
            List<TownsfolkEntity> near = w.getEntitiesOfClass(TownsfolkEntity.class, p.getBoundingBox().inflate(80, 32, 80), e -> !e.settled());
            boolean village = EngineerEntity.nearVillage(w, p.blockPosition());
            int max = village ? w.isNight() ? Math.max(1, c.perVillage / 3) : c.perVillage : 1;
            if (near.size() >= max || !village && r.nextDouble() >= c.roadPerDay * CHECK / 24_000) continue;
            List<FolkRole> pool = new ArrayList<>();
            for (FolkRole k : FolkRole.values()) {
                if (!village && !k.road || w.isNight() && !k.armed) continue; // at night only the armed ones are out
                if (near.stream().noneMatch(e -> e.role() == k)) pool.add(k);
            }
            if (!pool.isEmpty()) spawn(w, EngineerEntity.ground(w, p.position(), 18, 44), pool.get(r.nextInt(pool.size())));
        }
    }

    @Nullable
    static TownsfolkEntity spawn(ServerLevel w, @Nullable BlockPos b, FolkRole role) {
        if (b == null || !w.isPositionEntityTicking(b)) return null;
        TownsfolkEntity e = TcgEntities.TOWNSFOLK.create(w);
        if (e == null) return null;
        e.setup(role);
        e.moveTo(b.getX() + 0.5, b.getY(), b.getZ() + 0.5, w.random.nextFloat() * 360, 0);
        return w.addFreshEntity(e) ? e : null;
    }

    /** Somebody moves into a building that was just finished (world.plan.PlanService). */
    public static void moveIn(ServerLevel w, BlockPos at, String role) {
        TownsfolkEntity e = TcgEntities.TOWNSFOLK.create(w);
        if (e == null) return;
        e.setup(FolkRole.byKey(role));
        e.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 180, 0);
        e.settle(at);
        w.addFreshEntity(e);
    }

    /** At most a few gifts a day for one player, whoever they come from. */
    static boolean mayGift(ServerPlayer p, long day) {
        long[] g = GIFTS.computeIfAbsent(p.getUUID(), k -> new long[2]);
        if (g[0] != day) {
            g[0] = day;
            g[1] = 0;
        }
        return ++g[1] <= GIFTS_PER_DAY;
    }
}
