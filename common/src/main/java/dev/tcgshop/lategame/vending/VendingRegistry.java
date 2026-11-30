package dev.tcgshop.lategame.vending;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 3) every village vending machine of the world (Overworld, data/tcgshop_vending.dat, versioned with "v").
 * The stock lives here, not in the block: sales and break-ins run without the chunk being loaded. A machine is bought
 * unplaced (its item carries its id); placing the item links the record to that spot, breaking it unlinks it.
 * Stock keys: "p:&lt;pack item id&gt;" (a sealed pack) or "b:&lt;set id&gt;" (a sealed booster box of that set).
 */
public final class VendingRegistry extends SavedData {
    public static final int VERSION = 1;

    public static final class Machine {
        public UUID id = UUID.randomUUID();
        public UUID owner;
        public String ownerName = "";
        public String dim = "";
        public BlockPos pos = BlockPos.ZERO;
        public boolean placed;
        public int cap, sec, looks;
        public double markup = 1.5;
        public final Map<String, Integer> stock = new LinkedHashMap<>();
        public long earnings, sold, revenue, invested;
        public int thefts;
        public long lastDay = -1, born;

        public int units() {
            int n = 0;
            for (int v : stock.values()) n += Math.max(0, v);
            return n;
        }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putUUID("id", id);
            if (owner != null) c.putUUID("owner", owner);
            c.putString("on", ownerName);
            c.putString("dim", dim);
            c.putLong("pos", pos.asLong());
            c.putBoolean("placed", placed);
            c.putInt("cap", cap);
            c.putInt("sec", sec);
            c.putInt("looks", looks);
            c.putDouble("mk", markup);
            CompoundTag s = new CompoundTag();
            stock.forEach((k, v) -> { if (v > 0) s.putInt(k, v); });
            c.put("stock", s);
            c.putLong("earn", earnings);
            c.putLong("sold", sold);
            c.putLong("rev", revenue);
            c.putLong("inv", invested);
            c.putInt("thefts", thefts);
            c.putLong("last", lastDay);
            c.putLong("born", born);
            return c;
        }

        static Machine read(CompoundTag c) {
            Machine m = new Machine();
            if (c.hasUUID("id")) m.id = c.getUUID("id");
            if (c.hasUUID("owner")) m.owner = c.getUUID("owner");
            m.ownerName = c.getString("on");
            m.dim = c.getString("dim");
            m.pos = BlockPos.of(c.getLong("pos"));
            m.placed = c.getBoolean("placed");
            m.cap = Math.max(0, Math.min(4, c.getInt("cap")));
            m.sec = Math.max(0, Math.min(4, c.getInt("sec")));
            m.looks = Math.max(0, Math.min(4, c.getInt("looks")));
            m.markup = c.contains("mk") ? c.getDouble("mk") : 1.5;
            CompoundTag s = c.getCompound("stock");
            for (String k : s.getAllKeys()) if (s.getInt(k) > 0) m.stock.put(k, s.getInt(k));
            m.earnings = c.getLong("earn");
            m.sold = c.getLong("sold");
            m.revenue = c.getLong("rev");
            m.invested = c.getLong("inv");
            m.thefts = c.getInt("thefts");
            m.lastDay = c.contains("last") ? c.getLong("last") : -1;
            m.born = c.getLong("born");
            return m;
        }
    }

    private static final Factory<VendingRegistry> TYPE = new Factory<>(VendingRegistry::new, VendingRegistry::load, null);
    private final Map<UUID, Machine> machines = new LinkedHashMap<>();
    private final Map<String, UUID> byPos = new HashMap<>();

    private VendingRegistry() {}

    public static VendingRegistry get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_vending");
    }

    static String key(String dim, BlockPos pos) {
        return dim + "|" + pos.asLong();
    }

    public List<Machine> all() {
        return new ArrayList<>(machines.values());
    }

    public List<Machine> ownedBy(UUID owner) {
        List<Machine> out = new ArrayList<>();
        for (Machine m : machines.values()) if (owner.equals(m.owner)) out.add(m);
        return out;
    }

    @Nullable
    public Machine byId(UUID id) {
        return machines.get(id);
    }

    @Nullable
    public Machine at(String dim, BlockPos pos) {
        UUID id = byPos.get(key(dim, pos));
        return id == null ? null : machines.get(id);
    }

    public void add(Machine m) {
        machines.put(m.id, m);
        if (m.placed) byPos.put(key(m.dim, m.pos), m.id);
        setDirty();
    }

    public void place(Machine m, String dim, BlockPos pos) {
        if (m.placed) byPos.remove(key(m.dim, m.pos));
        else m.lastDay = -1; // days spent unplaced (in an inventory) roll no break-ins: the next tick starts from today
        m.dim = dim;
        m.pos = pos.immutable();
        m.placed = true;
        byPos.put(key(dim, pos), m.id);
        setDirty();
    }

    /** The block at that spot is gone: the machine keeps its stock and earnings, unplaced. */
    public void unplace(String dim, BlockPos pos) {
        UUID id = byPos.remove(key(dim, pos));
        Machine m = id == null ? null : machines.get(id);
        if (m != null) {
            m.placed = false;
            setDirty();
        }
    }

    private static VendingRegistry load(CompoundTag nbt, HolderLookup.Provider lookup) {
        VendingRegistry r = new VendingRegistry();
        CompoundTag ms = nbt.getCompound("machines");
        for (String k : ms.getAllKeys()) {
            Machine m = Machine.read(ms.getCompound(k));
            r.machines.put(m.id, m);
            if (m.placed) r.byPos.put(key(m.dim, m.pos), m.id);
        }
        return r;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag ms = new CompoundTag();
        for (Machine m : machines.values()) ms.put(m.id.toString(), m.write());
        nbt.put("machines", ms);
        return nbt;
    }
}
