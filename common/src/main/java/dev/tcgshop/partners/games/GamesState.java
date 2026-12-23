package dev.tcgshop.partners.games;

import dev.tcgshop.TcgShop;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** 2.4.0 (partner games): the {@link GameRecord} per player and partner (overworld data/tcgshop_partner_games.dat). */
public final class GamesState extends SavedData {
    private static final Factory<GamesState> TYPE = new Factory<>(GamesState::new, GamesState::load, null);

    private final Map<UUID, Map<String, GameRecord>> players = new HashMap<>();

    public static GamesState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_partner_games");
    }

    /** The record to change (call {@link #setDirty} afterwards). */
    public GameRecord record(UUID player, String partner) {
        return players.computeIfAbsent(player, k -> new HashMap<>()).computeIfAbsent(partner, k -> new GameRecord());
    }

    /** The record if there is one (never creates it). */
    public @Nullable GameRecord find(UUID player, String partner) {
        return all(player).get(partner);
    }

    public Map<String, GameRecord> all(UUID player) {
        return players.getOrDefault(player, Map.of());
    }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider lookup) {
        CompoundTag all = new CompoundTag();
        players.forEach((id, m) -> {
            CompoundTag c = new CompoundTag();
            m.forEach((partner, r) -> c.put(partner, r.save()));
            all.put(id.toString(), c);
        });
        t.put("players", all);
        return t;
    }

    static GamesState load(CompoundTag t, HolderLookup.Provider lookup) {
        GamesState s = new GamesState();
        CompoundTag all = t.getCompound("players");
        for (String id : all.getAllKeys()) {
            CompoundTag c = all.getCompound(id);
            for (String partner : c.getAllKeys()) {
                try {
                    s.players.computeIfAbsent(UUID.fromString(id), k -> new HashMap<>()).put(partner, GameRecord.load(c.getCompound(partner)));
                } catch (RuntimeException e) {
                    TcgShop.LOGGER.warn("2.4.0 partner games: skipped the damaged record {} / {}: {}", id, partner, e.toString());
                }
            }
        }
        return s;
    }
}
