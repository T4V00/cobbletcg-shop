package dev.tcgshop.cobblemon;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * 2.0.0 (Phase 6): card lures. A holo (or better) card of species X on one of a shop's displays may lure a wild,
 * catchable X near the shop (CobblemonSpawn.spawnWild). Cheap by design: every {@link #PERIOD} ticks each loaded shop
 * of an online owner first rolls the per-period chance (from lureChancePerHour); only a successful roll scans that shop's
 * displays (the loaded chunks' block entities, like ShopLife). Caps: lureMaxPerShopPerDay (in-game day, saved),
 * lureMaxAlivePerShop; an uncaught lure leaves after lureDespawnMinutes (tag {@link #TAG}; orphans after a restart are
 * removed when they load).
 */
public final class CardLures {
    private CardLures() {}

    public static final String TAG = "tcgshop_lure";
    /** 3 minutes. */
    static final int PERIOD = 3600;

    private record Lure(ResourceKey<Level> dim, UUID entity, UUID zone, long until) {}

    private static final Map<UUID, Lure> LIVE = new HashMap<>();

    /** Chance per period from a chance per hour (1 - (1 - p)^(period/hour)); values above 1/hour mean several tries per hour. Pure. */
    public static double periodChance(double perHour, int periodTicks) {
        if (perHour <= 0) return 0;
        double frac = periodTicks / 72000.0;
        if (perHour >= 1) return Math.min(1, perHour * frac);
        return 1 - Math.pow(1 - perHour, frac);
    }

    /** 2.0.0: highest level a lured Pokémon can have. */
    private static final int LURE_MAX_LEVEL = 50;

    static void tick(MinecraftServer s) {
        purge(s);
        int t = s.getTickCount();
        if (t % 200 == 97) expire(s);
        if (t % PERIOD != 61) return;
        MonConfig c = MonConfig.INSTANCE;
        if (c.lureChancePerHour <= 0 || c.lureMaxPerShopPerDay <= 0 || c.lureMaxAlivePerShop <= 0 || !CobblemonSpawn.available()) return;
        double p = periodChance(c.lureChancePerHour, PERIOD);
        for (ServerLevel w : s.getAllLevels()) {
            for (ShopZones.Zone z : ShopZones.get(w).all()) {
                if (w.random.nextDouble() >= p) continue; // roll first: the scan below only runs on a hit
                ServerPlayer owner = s.getPlayerList().getPlayer(z.owner);
                if (owner == null || !w.isPositionEntityTicking(z.core)) continue;
                try {
                    tryLure(s, w, z, owner, c);
                } catch (Throwable e) {
                    TcgShop.LOGGER.warn("[mon] lure failed: {}", e.toString());
                }
            }
        }
    }

    private static void tryLure(MinecraftServer s, ServerLevel w, ShopZones.Zone z, ServerPlayer owner, MonConfig c) {
        int alive = 0;
        for (Lure l : LIVE.values()) if (l.zone().equals(z.id)) alive++;
        if (alive >= c.lureMaxAlivePerShop) return;
        MonProgress mp = MonProgress.get(s);
        long day = PhoneMessages.day(s);
        long[] cnt = mp.lures.computeIfAbsent(z.id, k -> new long[]{day, 0});
        if (cnt[0] != day) { cnt[0] = day; cnt[1] = 0; }
        if (cnt[1] >= c.lureMaxPerShopPerDay) return;
        List<String> species = new ArrayList<>(holoSpecies(w, z));
        if (species.isEmpty()) return;
        String sp = species.get(w.random.nextInt(species.size()));
        if (!CobblemonActors.speciesOk(sp)) return;
        if (CobblemonActors.speciesSpecial(sp)) return; // 2.0.0: never lure legendaries / mythicals / Ultra Beasts
        Vec3 core = new Vec3(z.core.getX() + 0.5, z.core.getY() + 1, z.core.getZ() + 0.5);
        Vec3 at = CobblemonSpawn.freeSpotNear(w, core, new Vec3(w.random.nextDouble() - 0.5, 0, w.random.nextDouble() - 0.5));
        if (at == null) return;
        // 2.0.0: capped (LURE_MAX_LEVEL) instead of following the owner's strongest Pokémon up to 100
        int level = Math.max(3, Math.min(LURE_MAX_LEVEL, bestLevel(owner) - 5 + w.random.nextInt(6)));
        Entity e = CobblemonSpawn.spawnWild(w, at, w.random.nextFloat() * 360f, sp + " level=" + level, null);
        if (e == null) return;
        e.addTag(TAG);
        CobblemonActors.noSpawnCap(e);
        LIVE.put(e.getUUID(), new Lure(w.dimension(), e.getUUID(), z.id, s.getTickCount() + c.lureDespawnMinutes * 1200L));
        cnt[1]++;
        mp.setDirty();
        CardAdvancements.grant(owner, "mon_lure");
        owner.displayClientMessage(Component.translatable("tcgshop.mon.lure.spawned",
                Component.translatable("cobblemon.species." + sp + ".name")).withStyle(ChatFormatting.AQUA), false);
    }

    /** Species (Cobblemon ids from the species table) of the holo-or-better cards on the shop's displays. */
    static Set<String> holoSpecies(ServerLevel w, ShopZones.Zone z) {
        Set<String> out = new LinkedHashSet<>();
        int half = z.size() / 2;
        int cx0 = (z.core.getX() - half) >> 4, cx1 = (z.core.getX() + half) >> 4, cz0 = (z.core.getZ() - half) >> 4, cz1 = (z.core.getZ() + half) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!(be instanceof ShopDisplayBlockEntity d) || d.isHome() || !z.contains(be.getBlockPos())) continue;
                    for (int i = 0; i < d.getContainerSize(); i++) {
                        ItemStack st = d.getItem(i);
                        if (!isHolo(st)) continue;
                        String sp = Titles.speciesOf(st);
                        if (sp != null && out.size() < 64) out.add(MonProgress.norm(sp)); // 2.0.0: Cobblemon ids are letters+digits ("ho-oh" -> "hooh")
                    }
                }
            }
        return out;
    }

    public static boolean isHolo(ItemStack st) {
        if (!CardInfo.isCard(st)) return false;
        Rarity r = Rarity.of(st);
        return r.rank >= Rarity.HOLO_RARE.rank && !r.isPocket();
    }

    private static int bestLevel(ServerPlayer p) {
        int best = 0;
        for (CobblemonParty.Mon m : CobblemonParty.list(p)) best = Math.max(best, m.level());
        return best > 0 ? best : 15;
    }

    /** Uncaught lures leave after their time (only when loaded and not battling). */
    private static void expire(MinecraftServer s) {
        if (LIVE.isEmpty()) return;
        long now = s.getTickCount();
        for (Iterator<Lure> it = LIVE.values().iterator(); it.hasNext(); ) {
            Lure l = it.next();
            ServerLevel w = s.getLevel(l.dim());
            Entity e = w == null ? null : w.getEntity(l.entity());
            if (e == null || e.isRemoved()) {
                if (now >= l.until()) it.remove(); // caught / unloaded: forget it once its time is over
                continue;
            }
            if (now >= l.until() && !CobblemonActors.isBattling(e)) {
                e.discard();
                it.remove();
            }
        }
    }

    /** ENTITY_LOAD: a lure from before a restart (not tracked) is removed on the next pass (never during the load). */
    static void onLoad(Entity e, ServerLevel w) {
        if (!e.getTags().contains(TAG) || LIVE.containsKey(e.getUUID()) || PURGE.size() >= 256) return;
        PURGE.add(new Object[]{w.dimension(), e.getUUID()});
    }

    private static final List<Object[]> PURGE = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private static void purge(MinecraftServer s) {
        if (PURGE.isEmpty()) return;
        for (Object[] o : PURGE) {
            ServerLevel w = s.getLevel((ResourceKey<Level>) o[0]);
            Entity e = w == null ? null : w.getEntity((UUID) o[1]);
            if (e != null && !LIVE.containsKey(e.getUUID())) e.discard();
        }
        PURGE.clear();
    }

    static void clear() {
        LIVE.clear();
        PURGE.clear();
    }

    static int liveCount() { return LIVE.size(); }
}
