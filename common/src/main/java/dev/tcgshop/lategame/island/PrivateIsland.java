package dev.tcgshop.lategame.island;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.life.LifeState;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 68) the private island (Empire system "island"). Paid once (islandPrice), it is built around you while
 * you stand on the ocean in the overworld (IslandDesign: a round island of radius 52 with a beach, palms, a lighthouse,
 * a dock and a 53 x 53 plaza; at least islandWaterShare of its footprint must be water at sea level, inside the world
 * border, outside spawn protection, away from shops, mansions and other islands). The build places islandBlocksPerTick
 * blocks a tick and resumes after a restart.
 * <p>
 * A shop of yours whose core stands on your island is a whales-only luxury shop: only whales arrive (no other types and no
 * unique customers), arrivals x islandArrivals (x the upgrades) and whales accept prices up to islandCeiling (+ the
 * resort's extra) times their usual ceiling. Upgrades [Yacht marina, Helipad, Five-star resort] raise those; the helipad
 * makes fast travel to the island free. The island counts in the Ranking capital (islandAssetShare of the money put in).
 * <p>
 * Save: LifeState.islands (the island and its build progress) and Empire.data(player, "island") = {v, up (bit mask), inv}.
 */
public final class PrivateIsland implements EmpireSystem {
    public static final String ID = "island";
    public static final int UPGRADES = 3, HELIPAD = 1;
    static final String TITLE = "tcgshop.empire.sys.island.name";
    private static final Map<Long, IslandDesign> DESIGNS = new HashMap<>();
    private static final Map<Long, List<IslandDesign.Deco>> DECOR = new HashMap<>();

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 88; }
    @Override public long defaultUnlockPrice() { return 5_000_000_000L; }
    @Override public String icon() { return "minecraft:oak_boat"; }
    @Override public boolean enabled() { return c().islandEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(PrivateIsland::buildTick);
        ServerEvents.STOPPED.register(s -> { DESIGNS.clear(); DECOR.clear(); });
    }

    // ---------------------------------------------------------------- hooks (shop code)

    @Nullable
    static LifeState.Island islandOf(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (s == null || z == null) return null;
        LifeState.Island is = LifeState.get(s).island(z.owner);
        if (is == null || !is.done) return null;
        ServerLevel w = dev.tcgshop.lategame.peak.ShopPeak.levelOf(s, z);
        return w != null && is.contains(w.dimension().location().toString(), z.core) ? is : null;
    }

    /** Is that shop on its owner's island (only whales come)? */
    public static boolean whalesOnly(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        return islandOf(s, z) != null;
    }

    static int ups(MinecraftServer s, UUID owner) {
        CompoundTag d = Empire.peekData(s, owner, ID);
        return d == null ? 0 : d.getInt("up");
    }

    public static double arrivalMult(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (islandOf(s, z) == null) return 1;
        double m = c().islandArrivals;
        int up = ups(s, z.owner);
        for (int i = 0; i < UPGRADES; i++) if ((up & (1 << i)) != 0) m *= c().islandUpgradeArrivals[i];
        return m;
    }

    /** Multiplier of the whales' price ceiling at that shop. */
    public static double whaleCeiling(@Nullable MinecraftServer s, @Nullable ShopZones.Zone z) {
        if (islandOf(s, z) == null) return 1;
        double m = c().islandCeiling;
        int up = ups(s, z.owner);
        for (int i = 0; i < UPGRADES; i++) if ((up & (1 << i)) != 0) m += c().islandUpgradeCeiling[i];
        return m;
    }

    public static boolean helipad(MinecraftServer s, UUID owner) {
        return (ups(s, owner) & (1 << HELIPAD)) != 0;
    }

    /** Fast travel arrival: the plaza centre. */
    public static BlockPos arrival(LifeState.Island is) {
        return is.center.offset(0, IslandDesign.PLAZA_Y + 1, 4);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : EmpireKit.mul(d.getLong("inv"), c().islandAssetShare);
    }

    // ---------------------------------------------------------------- building

    static IslandDesign design(long seed) {
        return DESIGNS.computeIfAbsent(seed, IslandDesign::new);
    }

    /** Why an island can't be built here (null = it can). */
    @Nullable
    static Component check(ServerPlayer p) {
        ServerLevel w = p.serverLevel();
        if (w.dimension() != Level.OVERWORLD) return Component.translatable("tcgshop.island.err.dim");
        MinecraftServer s = p.getServer();
        int sea = w.getSeaLevel() - 1;
        BlockPos c0 = new BlockPos(p.getBlockX(), sea, p.getBlockZ());
        int R = IslandDesign.R;
        if (Math.abs(p.getY() - sea) > 12) return Component.translatable("tcgshop.island.err.height");
        int water = 0, total = 0;
        for (int dx = -R; dx <= R; dx += 6)
            for (int dz = -R; dz <= R; dz += 6) {
                if (dx * dx + dz * dz > R * R) continue;
                BlockPos q = c0.offset(dx, 0, dz);
                total++;
                if (!w.getWorldBorder().isWithinBounds(q) || !w.mayInteract(p, q)) return Component.translatable("tcgshop.island.err.border");
                if (w.getFluidState(q).is(FluidTags.WATER) && w.getBlockState(q.above()).isAir()) water++;
            }
        if (water < total * c().islandWaterShare) return Component.translatable("tcgshop.island.err.water", Math.round(c().islandWaterShare * 100), Math.round(water * 100.0 / Math.max(1, total)));
        int radius = s.getSpawnProtectionRadius();
        BlockPos spawn = w.getSharedSpawnPos();
        if (radius > 0 && Math.abs(spawn.getX() - c0.getX()) < radius + R && Math.abs(spawn.getZ() - c0.getZ()) < radius + R)
            return Component.translatable("tcgshop.island.err.border");
        AABB box = new AABB(c0.getX() - R - 4, sea - 64, c0.getZ() - R - 4, c0.getX() + R + 5, sea + 64, c0.getZ() + R + 5);
        for (ShopZones.Zone z : ShopZones.get(w).all()) if (z.box().intersects(box)) return Component.translatable("tcgshop.island.err.overlap");
        if (MansionState.get(w).overlapping(box) != null) return Component.translatable("tcgshop.island.err.overlap");
        for (LifeState.Island o : LifeState.get(s).islands) {
            if (!o.dim.equals(w.dimension().location().toString())) continue;
            long dx = o.center.getX() - c0.getX(), dz = o.center.getZ() - c0.getZ();
            if (dx * dx + dz * dz < (long) (o.radius + R + 16) * (o.radius + R + 16)) return Component.translatable("tcgshop.island.err.overlap");
        }
        return null;
    }

    private static void buildTick(MinecraftServer s) {
        LifeState st = LifeState.get(s);
        if (st.islands.isEmpty()) return;
        for (LifeState.Island is : st.islands) {
            if (is.done) continue;
            ServerLevel w = s.getLevel(Level.OVERWORLD);
            if (w == null || !is.dim.equals(w.dimension().location().toString())) continue;
            try {
                if (step(w, is)) st.setDirty();
            } catch (Exception e) {
                TcgShop.LOGGER.error("[island] build step failed at {}", is.center, e);
                is.done = true;
                st.setDirty();
            }
            return; // one island at a time
        }
    }

    /** Places up to islandBlocksPerTick blocks; true = progress was made. */
    static boolean step(ServerLevel w, LifeState.Island is) {
        IslandDesign d = design(is.seed);
        int budget = c().islandBlocksPerTick, cols = IslandDesign.columns();
        int start = is.progress;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        while (budget > 0 && is.progress < cols) {
            int i = is.progress++;
            int dx = i % IslandDesign.SIDE - IslandDesign.R, dz = i / IslandDesign.SIDE - IslandDesign.R;
            int top = d.surface(dx, dz);
            if (top == Integer.MIN_VALUE) continue;
            int x = is.center.getX() + dx, z = is.center.getZ() + dz, y0 = is.center.getY();
            for (int y = top; y >= -48; y--) {
                m.set(x, y0 + y, z);
                BlockState cur = w.getBlockState(m);
                if (y <= 0 && !cur.isAir() && cur.getFluidState().isEmpty() && cur.isSolidRender(w, m) && !cur.is(Blocks.KELP_PLANT)) break;
                w.setBlock(m, d.column(dx, dz, y, top), 2);
                budget--;
            }
            for (int y = top + 1; y <= top + 10; y++) {
                m.set(x, y0 + y, z);
                if (!w.getBlockState(m).isAir()) {
                    w.setBlock(m, Blocks.AIR.defaultBlockState(), 2);
                    budget--;
                }
            }
        }
        if (is.progress >= cols) {
            List<IslandDesign.Deco> deco = DECOR.computeIfAbsent(is.seed, k -> d.decor());
            while (budget > 0 && is.progress < cols + deco.size()) {
                IslandDesign.Deco e = deco.get(is.progress++ - cols);
                w.setBlock(is.center.offset(e.at()), e.state(), 3);
                budget--;
            }
            if (is.progress >= cols + deco.size()) {
                is.done = true;
                ServerPlayer p = w.getServer().getPlayerList().getPlayer(is.owner);
                if (p != null) {
                    PhoneApps.notice(p, "success", TITLE, "tcgshop.island.done");
                    p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 1f);
                }
                EmpireKit.broadcast(w.getServer(), Component.translatable("tcgshop.island.announce", is.ownerName).withStyle(ChatFormatting.AQUA));
                TcgShop.LOGGER.info("[island] island of {} finished at {}", is.ownerName, is.center);
            }
        }
        return is.progress != start;
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        LifeState.Island is = LifeState.get(s).island(p.getUUID());
        out.putBoolean("has", is != null);
        if (is != null) {
            out.putBoolean("done", is.done);
            out.putInt("x", is.center.getX());
            out.putInt("z", is.center.getZ());
            int total = IslandDesign.columns();
            out.putInt("pct", is.done ? 100 : (int) Math.min(99, is.progress * 100L / Math.max(1, total + 1500)));
        }
        out.putInt("up", d.getInt("up"));
        out.putLong("price", c().islandPrice);
        out.putLongArray("upPrice", c().islandUpgradePrice.clone());
        long[] ua = new long[UPGRADES], uc = new long[UPGRADES];
        for (int i = 0; i < UPGRADES; i++) {
            ua[i] = Math.round(c().islandUpgradeArrivals[i] * 100);
            uc[i] = Math.round(c().islandUpgradeCeiling[i] * 100);
        }
        out.putLongArray("upArr", ua);
        out.putLongArray("upCeil", uc);
        out.putLong("arr", Math.round(c().islandArrivals * 100));
        out.putLong("ceil", Math.round(c().islandCeiling * 100));
        out.putLong("water", Math.round(c().islandWaterShare * 100));
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putBoolean("shopOn", false);
        if (is != null && is.done)
            for (ServerLevel w : s.getAllLevels())
                for (ShopZones.Zone z : ShopZones.get(w).all())
                    if (z.owner.equals(p.getUUID()) && is.contains(w.dimension().location().toString(), z.core)) out.putBoolean("shopOn", true);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        LifeState st = LifeState.get(s);
        switch (a.getString("op")) {
            case "build" -> {
                if (!c().islandEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                if (st.island(p.getUUID()) != null) return;
                Component why = check(p);
                if (why != null) {
                    p.displayClientMessage(why.copy().withStyle(ChatFormatting.RED), false);
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.island.err.here");
                    break;
                }
                long price = c().islandPrice;
                if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                LifeState.Island is = new LifeState.Island();
                is.owner = p.getUUID();
                is.ownerName = p.getGameProfile().getName();
                is.dim = p.serverLevel().dimension().location().toString();
                is.center = new BlockPos(p.getBlockX(), p.serverLevel().getSeaLevel() - 1, p.getBlockZ());
                is.radius = IslandDesign.R;
                is.seed = p.getRandom().nextLong();
                st.islands.add(is);
                st.setDirty();
                d.putLong("inv", EmpireKit.sat(d.getLong("inv"), price));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.island.building", PriceService.format(price));
                p.displayClientMessage(Component.translatable("tcgshop.island.building_chat").withStyle(ChatFormatting.AQUA), false);
                TcgShop.LOGGER.info("[island] {} bought an island at {} for {}", is.ownerName, is.center, price);
            }
            case "upgrade" -> {
                int u = a.getInt("u");
                if (u < 0 || u >= UPGRADES || (d.getInt("up") & (1 << u)) != 0) return;
                LifeState.Island is = st.island(p.getUUID());
                if (is == null || !is.done) return;
                long price = c().islandUpgradePrice[u];
                if (!dev.tcgshop.lategame.peak.ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                d.putInt("up", d.getInt("up") | (1 << u));
                d.putLong("inv", EmpireKit.sat(d.getLong("inv"), price));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.island.upgraded", PhoneApps.KEY_ARG + "tcgshop.island.up." + u, PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }
}
