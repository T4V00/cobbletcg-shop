package dev.tcgshop.lategame.park;

import dev.tcgshop.lategame.empire.Empire;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) where the parks are (server side): every licensed player's park zone, rebuilt from the save data whenever a
 * zone changes ({@link #invalidate}) and on server start. Used for block placement checks, path / lamp counting,
 * protection and the crowd. A zone is a square of side ParkConfig.zoneSides[level] centred on (x, z), all heights.
 */
public final class ParkIndex {
    private ParkIndex() {}

    public record Zone(UUID owner, String dim, int x, int z, int y, int side) {
        public int minX() { return x - side / 2; }

        public int minZ() { return z - side / 2; }

        public int maxX() { return minX() + side - 1; }

        public int maxZ() { return minZ() + side - 1; }

        public boolean contains(int bx, int bz) {
            return bx >= minX() && bx <= maxX() && bz >= minZ() && bz <= maxZ();
        }

        public boolean contains(BlockPos p) {
            return contains(p.getX(), p.getZ());
        }

        public AABB box(int minY, int maxY) {
            return new AABB(minX(), minY, minZ(), maxX() + 1, maxY, maxZ() + 1);
        }

        public BlockPos centre() {
            return new BlockPos(x, y, z);
        }
    }

    @Nullable private static volatile List<Zone> zones;

    public static void invalidate() {
        zones = null;
    }

    public static String dimId(Level w) {
        return w.dimension().location().toString();
    }

    public static List<Zone> all(MinecraftServer server) {
        List<Zone> z = zones;
        if (z != null) return z;
        List<Zone> out = new ArrayList<>();
        if (ParkConfig.INSTANCE.enabled)
            Empire.forEachUnlocked(server, ThemePark.ID, (uuid, d) -> {
                Zone zz = zoneOf(uuid, d);
                if (zz != null) out.add(zz);
            });
        zones = out;
        return out;
    }

    @Nullable
    static Zone zoneOf(UUID owner, CompoundTag d) {
        ParkData p = new ParkData(d);
        if (!p.hasZone()) return null;
        CompoundTag z = p.zone();
        return new Zone(owner, z.getString("dim"), z.getInt("x"), z.getInt("z"), z.getInt("y"), p.side());
    }

    /** The park containing that position (server levels only), or null. */
    @Nullable
    public static Zone at(Level w, BlockPos pos) {
        MinecraftServer s = w.getServer();
        if (s == null || w.isClientSide) return null;
        String dim = dimId(w);
        for (Zone z : all(s)) if (z.dim.equals(dim) && z.contains(pos)) return z;
        return null;
    }

    @Nullable
    public static Zone of(MinecraftServer server, UUID owner) {
        for (Zone z : all(server)) if (z.owner.equals(owner)) return z;
        return null;
    }

    /** Does a square zone of that side at (x, z) overlap another player's park in that dimension? */
    public static boolean overlapsOther(MinecraftServer server, UUID self, String dim, int x, int z, int side) {
        Zone probe = new Zone(self, dim, x, z, 0, side);
        for (Zone o : all(server)) {
            if (o.owner.equals(self) || !o.dim.equals(dim)) continue;
            if (probe.minX() <= o.maxX() && probe.maxX() >= o.minX() && probe.minZ() <= o.maxZ() && probe.maxZ() >= o.minZ()) return true;
        }
        return false;
    }
}
