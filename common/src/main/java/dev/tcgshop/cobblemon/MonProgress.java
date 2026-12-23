package dev.tcgshop.cobblemon;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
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
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): Cobblemon progress (overworld SavedData "tcgshop_mon_progress"): per player the species caught
 * (normalized keys, see {@link #norm}), the starter promo flag and the daily counters (trader trades, Pickup packs);
 * the shop helpers (zone id -> helper) and the per-shop lure counters.
 */
public final class MonProgress extends SavedData {
    private static final Factory<MonProgress> TYPE = new Factory<>(MonProgress::new, MonProgress::fromNbt, null);
    /** Hard cap of species stored per player (there are ~1025). */
    public static final int MAX_SPECIES = 2048;

    public static final class Player {
        public final Set<String> caught = new LinkedHashSet<>();
        public boolean promoGiven;
        public long tradeDay = -1, pickupDay = -1;
        public int tradesToday, pickupsToday;
    }

    /** A party Pokémon helping at one shop (snapshot taken when assigned; checked again while the owner is online). */
    public static final class Helper {
        public UUID owner, mon, zone;
        public String species = "", ability = "", name = "";
        public List<String> types = new ArrayList<>();
        public int level = 1;
        public boolean shiny;

        public boolean hasType(String t) { return types.contains(t); }

        CompoundTag save() {
            CompoundTag c = new CompoundTag();
            c.putUUID("owner", owner);
            c.putUUID("mon", mon);
            c.putUUID("zone", zone);
            c.putString("species", species);
            c.putString("ability", ability);
            c.putString("name", name);
            ListTag l = new ListTag();
            for (String t : types) l.add(StringTag.valueOf(t));
            c.put("types", l);
            c.putInt("level", level);
            c.putBoolean("shiny", shiny);
            return c;
        }

        @Nullable
        static Helper read(CompoundTag c) {
            if (!c.hasUUID("owner") || !c.hasUUID("mon") || !c.hasUUID("zone")) return null;
            Helper h = new Helper();
            h.owner = c.getUUID("owner");
            h.mon = c.getUUID("mon");
            h.zone = c.getUUID("zone");
            h.species = c.getString("species");
            h.ability = c.getString("ability");
            h.name = c.getString("name");
            for (Tag t : c.getList("types", Tag.TAG_STRING)) h.types.add(t.getAsString());
            h.level = c.getInt("level");
            h.shiny = c.getBoolean("shiny");
            return h;
        }
    }

    private final Map<UUID, Player> players = new HashMap<>();
    /** zone id -> helper (one per shop). */
    final Map<UUID, Helper> helpers = new LinkedHashMap<>();
    /** zone id -> {day, lures that day}. */
    final Map<UUID, long[]> lures = new HashMap<>();

    public static MonProgress get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_mon_progress");
    }

    /** Species key used everywhere here: lowercase letters and digits only ("Mr. Mime" / "mr_mime" / "mrmime" -> "mrmime"). */
    public static String norm(@Nullable String species) {
        if (species == null) return "";
        String s = species.toLowerCase(Locale.ROOT);
        int c = s.indexOf(':');
        if (c >= 0) s = s.substring(c + 1);
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= 'a' && ch <= 'z') || (ch >= '0' && ch <= '9')) b.append(ch);
        }
        return b.toString();
    }

    public Player of(UUID id) { return players.computeIfAbsent(id, k -> new Player()); }

    @Nullable
    public Player peek(UUID id) { return players.get(id); }

    // ------------------------------------------------------------------ contract API

    public static boolean caught(MinecraftServer s, UUID p, String species) {
        if (s == null || p == null) return false;
        Player pl = get(s).peek(p);
        return pl != null && pl.caught.contains(norm(species));
    }

    public static Set<String> caughtSpecies(MinecraftServer s, UUID p) {
        if (s == null || p == null) return Set.of();
        Player pl = get(s).peek(p);
        return pl == null ? Set.of() : Collections.unmodifiableSet(new LinkedHashSet<>(pl.caught));
    }

    /** Records a species; true if it is new for that player. */
    public boolean addCaught(UUID p, String species) {
        String k = norm(species);
        if (k.isEmpty()) return false;
        Player pl = of(p);
        if (pl.caught.size() >= MAX_SPECIES || !pl.caught.add(k)) return false;
        setDirty();
        return true;
    }

    // ------------------------------------------------------------------ save

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag ps = new CompoundTag();
        for (Map.Entry<UUID, Player> e : players.entrySet()) {
            Player p = e.getValue();
            CompoundTag c = new CompoundTag();
            ListTag l = new ListTag();
            for (String s : p.caught) l.add(StringTag.valueOf(s));
            c.put("caught", l);
            c.putBoolean("promo", p.promoGiven);
            c.putLong("tradeDay", p.tradeDay);
            c.putInt("trades", p.tradesToday);
            c.putLong("pickupDay", p.pickupDay);
            c.putInt("pickups", p.pickupsToday);
            ps.put(e.getKey().toString(), c);
        }
        nbt.put("players", ps);
        ListTag hs = new ListTag();
        for (Helper h : helpers.values()) hs.add(h.save());
        nbt.put("helpers", hs);
        CompoundTag lu = new CompoundTag();
        for (Map.Entry<UUID, long[]> e : lures.entrySet()) {
            CompoundTag c = new CompoundTag();
            c.putLong("day", e.getValue()[0]);
            c.putLong("n", e.getValue()[1]);
            lu.put(e.getKey().toString(), c);
        }
        nbt.put("lures", lu);
        return nbt;
    }

    static MonProgress fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        MonProgress m = new MonProgress();
        CompoundTag ps = nbt.getCompound("players");
        for (String k : ps.getAllKeys()) {
            UUID id;
            try {
                id = UUID.fromString(k);
            } catch (IllegalArgumentException e) {
                continue;
            }
            CompoundTag c = ps.getCompound(k);
            Player p = m.of(id);
            for (Tag t : c.getList("caught", Tag.TAG_STRING)) if (p.caught.size() < MAX_SPECIES) p.caught.add(norm(t.getAsString()));
            p.promoGiven = c.getBoolean("promo");
            p.tradeDay = c.contains("tradeDay") ? c.getLong("tradeDay") : -1;
            p.tradesToday = c.getInt("trades");
            p.pickupDay = c.contains("pickupDay") ? c.getLong("pickupDay") : -1;
            p.pickupsToday = c.getInt("pickups");
        }
        for (Tag t : nbt.getList("helpers", Tag.TAG_COMPOUND)) {
            Helper h = Helper.read((CompoundTag) t);
            if (h != null) m.helpers.put(h.zone, h);
        }
        CompoundTag lu = nbt.getCompound("lures");
        for (String k : lu.getAllKeys()) {
            try {
                CompoundTag c = lu.getCompound(k);
                m.lures.put(UUID.fromString(k), new long[]{c.getLong("day"), c.getLong("n")});
            } catch (IllegalArgumentException ignored) {}
        }
        return m;
    }
}
