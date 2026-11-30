package dev.tcgshop.lategame.life;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6) world-wide save data of the "lifestyle and Cobblemon" systems (Overworld, data/tcgshop_life.dat, versioned
 * with "v"): the lottery (current draw, its tickets, the jackpot and the last result), the Pokémon the ranch and the
 * mascots keep in the world ({@link Mon}: entity uuid, home and species, see LifeMons) and the private islands
 * ({@link Island}: owner, centre, build progress). Everything that belongs to one player (habitats, memberships,
 * shares, donations, couriers, upgrades...) lives in that system's Empire compound. A world without the file has none
 * of it; unknown keys are ignored and missing ones read as empty.
 */
public final class LifeState extends SavedData {
    public static final int VERSION = 1;

    /** A Pokémon kept in the world for a system (ranch resident, shop mascot). */
    public static final class Mon {
        @Nullable public UUID entity;
        public String dim = "minecraft:overworld";
        public double x, y, z;
        public int radius = 6;
        public String species = "";
        public int level = 20;

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            if (entity != null) c.putUUID("e", entity);
            c.putString("dim", dim);
            c.putDouble("x", x);
            c.putDouble("y", y);
            c.putDouble("z", z);
            c.putInt("r", radius);
            c.putString("sp", species);
            c.putInt("lv", level);
            return c;
        }

        static Mon read(CompoundTag c) {
            Mon m = new Mon();
            if (c.hasUUID("e")) m.entity = c.getUUID("e");
            m.dim = c.getString("dim");
            m.x = c.getDouble("x");
            m.y = c.getDouble("y");
            m.z = c.getDouble("z");
            m.radius = Math.max(1, c.getInt("r"));
            m.species = c.getString("sp");
            m.level = Math.max(1, Math.min(100, c.getInt("lv")));
            return m;
        }
    }

    /** A private island: owner, centre (sea level), radius and how far its construction got. */
    public static final class Island {
        public UUID owner;
        public String ownerName = "";
        public String dim = "minecraft:overworld";
        public BlockPos center = BlockPos.ZERO;
        public int radius;
        public long seed;
        /** Next column index of the build (done when it reaches the design's column count). */
        public int progress;
        public boolean done;

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putUUID("o", owner);
            c.putString("on", ownerName);
            c.putString("dim", dim);
            c.putIntArray("c", new int[]{center.getX(), center.getY(), center.getZ()});
            c.putInt("r", radius);
            c.putLong("seed", seed);
            c.putInt("p", progress);
            c.putBoolean("done", done);
            return c;
        }

        @Nullable
        static Island read(CompoundTag c) {
            int[] p = c.getIntArray("c");
            if (!c.hasUUID("o") || p.length < 3) return null;
            Island i = new Island();
            i.owner = c.getUUID("o");
            i.ownerName = c.getString("on");
            i.dim = c.getString("dim");
            i.center = new BlockPos(p[0], p[1], p[2]);
            i.radius = Math.max(8, c.getInt("r"));
            i.seed = c.getLong("seed");
            i.progress = Math.max(0, c.getInt("p"));
            i.done = c.getBoolean("done");
            return i;
        }

        public boolean contains(String dimension, BlockPos pos) {
            if (!dim.equals(dimension)) return false;
            long dx = pos.getX() - center.getX(), dz = pos.getZ() - center.getZ();
            return dx * dx + dz * dz <= (long) radius * radius;
        }
    }

    private static final Factory<LifeState> TYPE = new Factory<>(LifeState::new, LifeState::load, null);

    // ---------------------------------------------------------------- lottery
    /** Number of the running draw (from 1) and the phone day it is drawn. 0 = not started yet. */
    public int drawNo;
    public long drawDay;
    /** Jackpot of the running draw (seed + rollover + ticket share). */
    public long pot;
    /** Tickets of the running draw per player: all of them, and how many were paid (the rest were free membership tickets). */
    public final Map<UUID, Integer> tickets = new LinkedHashMap<>();
    public final Map<UUID, Integer> paidTickets = new HashMap<>();
    /** Players whose free membership tickets of this draw were already given. */
    public final List<UUID> freeGiven = new ArrayList<>();
    /** Last result: draw number, winner name ("" = an NPC ticket won and the jackpot rolled over) and the amount. */
    public int lastNo;
    public String lastWinner = "";
    public long lastAmount;

    // ---------------------------------------------------------------- Pokémon and islands
    public final Map<String, Mon> mons = new HashMap<>();
    public final List<Island> islands = new ArrayList<>();

    private LifeState() {}

    public static LifeState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_life");
    }

    @Nullable
    public Island island(UUID owner) {
        for (Island i : islands) if (i.owner.equals(owner)) return i;
        return null;
    }

    private static LifeState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        LifeState s = new LifeState();
        CompoundTag lo = nbt.getCompound("lottery");
        s.drawNo = Math.max(0, lo.getInt("no"));
        s.drawDay = lo.getLong("day");
        s.pot = Math.max(0, lo.getLong("pot"));
        CompoundTag t = lo.getCompound("tickets"), pt = lo.getCompound("paid");
        for (String k : t.getAllKeys()) {
            try {
                int n = t.getInt(k);
                if (n > 0) s.tickets.put(UUID.fromString(k), n);
            } catch (IllegalArgumentException ignored) {
            }
        }
        for (String k : pt.getAllKeys()) {
            try {
                int n = pt.getInt(k);
                if (n > 0) s.paidTickets.put(UUID.fromString(k), n);
            } catch (IllegalArgumentException ignored) {
            }
        }
        ListTag fg = lo.getList("free", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < fg.size(); i++) {
            int[] a = fg.getIntArray(i);
            if (a.length == 4) s.freeGiven.add(net.minecraft.core.UUIDUtil.uuidFromIntArray(a));
        }
        s.lastNo = lo.getInt("lastNo");
        s.lastWinner = lo.getString("lastWinner");
        s.lastAmount = lo.getLong("lastAmount");
        CompoundTag m = nbt.getCompound("mons");
        for (String k : m.getAllKeys()) s.mons.put(k, Mon.read(m.getCompound(k)));
        ListTag il = nbt.getList("islands", Tag.TAG_COMPOUND);
        for (int i = 0; i < il.size(); i++) {
            Island is = Island.read(il.getCompound(i));
            if (is != null) s.islands.add(is);
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag lo = new CompoundTag();
        lo.putInt("no", drawNo);
        lo.putLong("day", drawDay);
        lo.putLong("pot", pot);
        CompoundTag t = new CompoundTag(), pt = new CompoundTag();
        tickets.forEach((k, v) -> { if (v > 0) t.putInt(k.toString(), v); });
        paidTickets.forEach((k, v) -> { if (v > 0) pt.putInt(k.toString(), v); });
        lo.put("tickets", t);
        lo.put("paid", pt);
        ListTag fg = new ListTag();
        for (UUID u : freeGiven) fg.add(net.minecraft.nbt.NbtUtils.createUUID(u));
        lo.put("free", fg);
        lo.putInt("lastNo", lastNo);
        lo.putString("lastWinner", lastWinner);
        lo.putLong("lastAmount", lastAmount);
        nbt.put("lottery", lo);
        CompoundTag m = new CompoundTag();
        mons.forEach((k, v) -> m.put(k, v.write()));
        nbt.put("mons", m);
        ListTag il = new ListTag();
        for (Island i : islands) il.add(i.write());
        nbt.put("islands", il);
        return nbt;
    }
}
