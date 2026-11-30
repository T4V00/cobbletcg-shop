package dev.tcgshop.lategame.empire;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * 1.3 Empire save data (Overworld, data/tcgshop_empire.dat), versioned with "v". Per player: whether and when the late
 * game was reached, the Empire systems unlocked and one free-form compound per system (Empire.data). A world without
 * the file has nobody in the late game; unknown system ids are kept untouched (a newer build's systems survive an
 * older one).
 */
public final class EmpireState extends SavedData {
    public static final int VERSION = 1;

    static final class Player {
        boolean reached;
        long reachedDay = -1;
        long reachedCapital;
        final Set<String> unlocked = new LinkedHashSet<>();
        final CompoundTag systems = new CompoundTag();

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putBoolean("reached", reached);
            c.putLong("day", reachedDay);
            c.putLong("cap", reachedCapital);
            ListTag l = new ListTag();
            for (String id : unlocked) l.add(StringTag.valueOf(id));
            c.put("unlocked", l);
            c.put("systems", systems.copy());
            return c;
        }

        static Player read(CompoundTag c) {
            Player p = new Player();
            p.reached = c.getBoolean("reached");
            p.reachedDay = c.contains("day") ? c.getLong("day") : -1;
            p.reachedCapital = c.getLong("cap");
            ListTag l = c.getList("unlocked", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) p.unlocked.add(l.getString(i));
            CompoundTag s = c.getCompound("systems");
            for (String k : s.getAllKeys()) p.systems.put(k, s.get(k).copy());
            return p;
        }
    }

    private static final Factory<EmpireState> TYPE = new Factory<>(EmpireState::new, EmpireState::load, null);
    private final Map<UUID, Player> players = new HashMap<>();

    private EmpireState() {}

    public static EmpireState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_empire");
    }

    Player of(UUID id) {
        return players.computeIfAbsent(id, k -> new Player());
    }

    /** Read-only lookup (no empty record created). */
    Player peek(UUID id) {
        return players.get(id);
    }

    /** Every player record (1.3 C2: daily processing of the Empire systems, offline players included). */
    Map<UUID, Player> players() {
        return players;
    }

    private static EmpireState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        EmpireState s = new EmpireState();
        CompoundTag p = nbt.getCompound("players");
        for (String k : p.getAllKeys()) {
            try {
                s.players.put(UUID.fromString(k), Player.read(p.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag p = new CompoundTag();
        players.forEach((k, v) -> p.put(k.toString(), v.write()));
        nbt.put("players", p);
        return nbt;
    }
}
