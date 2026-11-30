package dev.tcgshop.lategame.staff;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4b) save data of the late-game staff systems (Overworld, data/tcgshop_staff.dat, versioned with "v"), per shop
 * (zone id): academy levels and running courses, happiness purchases, the general manager's contract and policy, the
 * night-shift licence and the night it was paid for, the drone hub with its deliveries in flight, and the card
 * expert's contract and record. Times are overworld game time (ticks). A world without the file has none of it; missing
 * keys read as "nothing bought", unknown keys of a newer build are dropped by an older one.
 */
public final class StaffState extends SavedData {
    public static final int VERSION = 1;

    /** A course: employee key (role:name), target level and the game time it ends. */
    public record Course(String key, int level, long end) {}

    /** A phone order in flight: what, price and fee, distance, direction, and the game times of departure / delivery / return. */
    public static final class Delivery {
        public ItemStack item = ItemStack.EMPTY;
        public long price, fee;
        public int distance;
        public double angle;
        public long depart, arrive, back;
        public boolean paid;
        /** Memory only: the drone of the return leg was already shown near the shop. */
        public boolean returnShown;

        CompoundTag write(HolderLookup.Provider lookup) {
            CompoundTag c = new CompoundTag();
            if (!item.isEmpty()) c.put("item", item.save(lookup));
            c.putLong("p", price);
            c.putLong("f", fee);
            c.putInt("d", distance);
            c.putDouble("a", angle);
            c.putLong("t0", depart);
            c.putLong("t1", arrive);
            c.putLong("t2", back);
            c.putBoolean("pd", paid);
            return c;
        }

        static Delivery read(CompoundTag c, HolderLookup.Provider lookup) {
            Delivery d = new Delivery();
            d.item = c.contains("item") ? ItemStack.parse(lookup, c.get("item")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
            d.price = Math.max(0, c.getLong("p"));
            d.fee = Math.max(0, c.getLong("f"));
            d.distance = Math.max(0, c.getInt("d"));
            d.angle = c.getDouble("a");
            d.depart = c.getLong("t0");
            d.arrive = c.getLong("t1");
            d.back = c.getLong("t2");
            d.paid = c.getBoolean("pd");
            return d;
        }
    }

    /** Everything bought for one shop. */
    public static final class ZoneStaff {
        // academy
        public final Map<String, Integer> levels = new LinkedHashMap<>();
        public final List<Course> courses = new ArrayList<>();
        public long academySpent;
        // happiness
        public boolean breakRoom;
        /** Uniform set (-1 = none, 0 smart, 1 premium, 2 designer). */
        public int uniform = -1;
        public long bonusUntil;
        public int bonuses;
        // general manager
        public boolean manager;
        public long managerUntil;
        /** Price policy: index into StaffConfig.managerMarkups, -1 = off. */
        public int policy = 1;
        public boolean fillEmpty;
        public String managerName = "";
        public long restocked, repriced;
        // night shift
        public boolean nightLicence, nightOn;
        /** Day number (dayTime / 24000) whose night was paid (-1 = none). */
        public long nightPaidDay = -1;
        public long nightSpent;
        public int nights;
        // drones
        public boolean droneHub;
        public int drones, rangeLevel, speedLevel;
        public boolean dronesOn = true;
        public final List<Delivery> flights = new ArrayList<>();
        public long delivered, droneEarned;
        // card expert
        public boolean expert;
        public long expertUntil;
        public String expertName = "";
        public int caught, fakesBought;
        public long savedValue, fakeLoss;

        public boolean empty() {
            return levels.isEmpty() && courses.isEmpty() && !breakRoom && uniform < 0 && !manager && !nightLicence && !droneHub && !expert && fakesBought == 0
                    && caught == 0 && delivered == 0 && academySpent == 0 && nightSpent == 0 && bonuses == 0;
        }

        CompoundTag write(HolderLookup.Provider lookup) {
            CompoundTag c = new CompoundTag();
            CompoundTag lv = new CompoundTag();
            levels.forEach(lv::putInt);
            c.put("lv", lv);
            ListTag cl = new ListTag();
            for (Course k : courses) {
                CompoundTag t = new CompoundTag();
                t.putString("k", k.key());
                t.putInt("l", k.level());
                t.putLong("e", k.end());
                cl.add(t);
            }
            c.put("courses", cl);
            c.putLong("as", academySpent);
            c.putBoolean("br", breakRoom);
            c.putInt("un", uniform);
            c.putLong("bu", bonusUntil);
            c.putInt("bn", bonuses);
            c.putBoolean("gm", manager);
            c.putLong("gu", managerUntil);
            c.putInt("po", policy);
            c.putBoolean("fe", fillEmpty);
            c.putString("gn", managerName);
            c.putLong("rs", restocked);
            c.putLong("rp", repriced);
            c.putBoolean("nl", nightLicence);
            c.putBoolean("no", nightOn);
            c.putLong("nd", nightPaidDay);
            c.putLong("ns", nightSpent);
            c.putInt("nn", nights);
            c.putBoolean("dh", droneHub);
            c.putInt("dn", drones);
            c.putInt("dr", rangeLevel);
            c.putInt("ds", speedLevel);
            c.putBoolean("do", dronesOn);
            ListTag fl = new ListTag();
            for (Delivery d : flights) fl.add(d.write(lookup));
            c.put("fl", fl);
            c.putLong("dd", delivered);
            c.putLong("de", droneEarned);
            c.putBoolean("ex", expert);
            c.putLong("eu", expertUntil);
            c.putString("en", expertName);
            c.putInt("ec", caught);
            c.putInt("fb", fakesBought);
            c.putLong("sv", savedValue);
            c.putLong("fl$", fakeLoss);
            return c;
        }

        static ZoneStaff read(CompoundTag c, HolderLookup.Provider lookup) {
            ZoneStaff z = new ZoneStaff();
            CompoundTag lv = c.getCompound("lv");
            for (String k : lv.getAllKeys()) z.levels.put(k, Math.max(0, Math.min(dev.tcgshop.lategame.StaffConfig.LEVELS, lv.getInt(k))));
            ListTag cl = c.getList("courses", Tag.TAG_COMPOUND);
            for (int i = 0; i < cl.size(); i++) {
                CompoundTag t = cl.getCompound(i);
                if (!t.getString("k").isEmpty()) z.courses.add(new Course(t.getString("k"), Math.max(1, Math.min(dev.tcgshop.lategame.StaffConfig.LEVELS, t.getInt("l"))), t.getLong("e")));
            }
            z.academySpent = Math.max(0, c.getLong("as"));
            z.breakRoom = c.getBoolean("br");
            z.uniform = c.contains("un") ? Math.max(-1, Math.min(2, c.getInt("un"))) : -1;
            z.bonusUntil = c.getLong("bu");
            z.bonuses = Math.max(0, c.getInt("bn"));
            z.manager = c.getBoolean("gm");
            z.managerUntil = c.getLong("gu");
            z.policy = c.contains("po") ? Math.max(-1, Math.min(7, c.getInt("po"))) : 1;
            z.fillEmpty = c.getBoolean("fe");
            z.managerName = c.getString("gn");
            z.restocked = Math.max(0, c.getLong("rs"));
            z.repriced = Math.max(0, c.getLong("rp"));
            z.nightLicence = c.getBoolean("nl");
            z.nightOn = c.getBoolean("no");
            z.nightPaidDay = c.contains("nd") ? c.getLong("nd") : -1;
            z.nightSpent = Math.max(0, c.getLong("ns"));
            z.nights = Math.max(0, c.getInt("nn"));
            z.droneHub = c.getBoolean("dh");
            z.drones = Math.max(0, Math.min(32, c.getInt("dn")));
            z.rangeLevel = Math.max(0, Math.min(4, c.getInt("dr")));
            z.speedLevel = Math.max(0, Math.min(4, c.getInt("ds")));
            z.dronesOn = !c.contains("do") || c.getBoolean("do");
            ListTag fl = c.getList("fl", Tag.TAG_COMPOUND);
            for (int i = 0; i < fl.size(); i++) z.flights.add(Delivery.read(fl.getCompound(i), lookup));
            z.delivered = Math.max(0, c.getLong("dd"));
            z.droneEarned = Math.max(0, c.getLong("de"));
            z.expert = c.getBoolean("ex");
            z.expertUntil = c.getLong("eu");
            z.expertName = c.getString("en");
            z.caught = Math.max(0, c.getInt("ec"));
            z.fakesBought = Math.max(0, c.getInt("fb"));
            z.savedValue = Math.max(0, c.getLong("sv"));
            z.fakeLoss = Math.max(0, c.getLong("fl$"));
            return z;
        }
    }

    private static final Factory<StaffState> TYPE = new Factory<>(StaffState::new, StaffState::load, null);
    final Map<UUID, ZoneStaff> zones = new HashMap<>();

    private StaffState() {}

    public static StaffState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_staff");
    }

    /** The shop's record (created empty). Call setDirty after changing it. */
    public ZoneStaff zone(UUID id) {
        return zones.computeIfAbsent(id, k -> new ZoneStaff());
    }

    /** Read-only lookup (no empty record created). */
    @Nullable
    public ZoneStaff peek(@Nullable UUID id) {
        return id == null ? null : zones.get(id);
    }

    public Map<UUID, ZoneStaff> all() {
        return zones;
    }

    private static StaffState load(CompoundTag nbt, HolderLookup.Provider lookup) {
        StaffState s = new StaffState();
        CompoundTag z = nbt.getCompound("zones");
        for (String k : z.getAllKeys()) {
            try {
                s.zones.put(UUID.fromString(k), ZoneStaff.read(z.getCompound(k), lookup));
            } catch (IllegalArgumentException ignored) {
            }
        }
        return s;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        nbt.putInt("v", VERSION);
        CompoundTag z = new CompoundTag();
        zones.forEach((k, v) -> { if (!v.empty()) z.put(k.toString(), v.write(lookup)); });
        nbt.put("zones", z);
        return nbt;
    }
}
