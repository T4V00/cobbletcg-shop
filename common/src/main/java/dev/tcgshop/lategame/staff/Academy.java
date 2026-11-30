package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.Iterator;
import java.util.Set;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4b item 46) Staff training academy (Empire system "academy"): sends one employee of a shop (cashier, guard,
 * janitor or the card expert) on a course to its next level (1-5) for StaffConfig.trainPrice[level - 1], taking
 * trainDays[level - 1] in-game days; up to academySeats courses run at once per shop. The employee keeps working while
 * studying; when the course ends (checked every 5 s, StaffHub) the level is theirs for good while they work for you.
 * Effect: work speed + trainWorkPerLevel per level (StaffHub.workBonus, through StaffRaises.workFactor: cashiers walk and
 * ring up faster, guards chase faster, janitors walk and clean faster); for the card expert each level adds detection
 * chance and sight range instead (CardExpert). An employee who leaves loses their level (StaffRaises.forget hook).
 */
public final class Academy implements EmpireSystem {
    public static final String ID = "academy";

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 56; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:enchanted_book"; }
    @Override public boolean enabled() { return c().academyEnabled; }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            t.put("staff", StaffHub.staffList(s, z, zs));
            t.putInt("busy", zs == null ? 0 : zs.courses.size());
            t.putLong("spent", zs == null ? 0 : zs.academySpent);
        });
        out.putLongArray("price", c().trainPrice.clone());
        out.putIntArray("days", c().trainDays.clone());
        out.putDouble("per", c().trainWorkPerLevel);
        out.putInt("seats", c().academySeats);
        out.putDouble("detPer", c().expertDetectPerLevel);
        out.putInt("sightPer", c().expertSightPerLevel);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.academy.name";
        if (!c().academyEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null || !"train".equals(a.getString("op"))) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        String key = a.getString("key");
        if (!StaffHub.hiredKeys(z, zs).contains(key)) {
            PhoneApps.notice(p, "error", title, "tcgshop.academy.err.gone");
            Empire.send(p);
            return;
        }
        for (StaffState.Course k : zs.courses) if (k.key().equals(key)) { Empire.send(p); return; }
        int lv = StaffHub.level(zs, key);
        if (lv >= StaffConfig.LEVELS) { Empire.send(p); return; }
        if (zs.courses.size() >= c().academySeats) {
            PhoneApps.notice(p, "error", title, "tcgshop.academy.err.seats", c().academySeats);
            return;
        }
        long price = c().trainPrice[lv];
        if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
        long end = StaffHub.now(s) + (long) c().trainDays[lv] * StaffHub.DAY;
        zs.courses.add(new StaffState.Course(key, lv + 1, end));
        zs.academySpent = EmpireKit.sat(zs.academySpent, price);
        st.setDirty();
        String name = key.substring(key.indexOf(':') + 1);
        PhoneApps.notice(p, "success", title, "tcgshop.academy.started", name, lv + 1, c().trainDays[lv], PriceService.format(price));
        p.playNotifySound(SoundEvents.BOOK_PAGE_TURN, SoundSource.PLAYERS, 0.9f, 1f);
        TcgShop.LOGGER.info("[academy] {} sent {} to level {} at {} for {}", p.getGameProfile().getName(), key, lv + 1, z.id, price);
        Empire.send(p);
    }

    /** Every 5 s: courses that ended give their level (if the employee still works there) and tell the owner. */
    static void finishCourses(MinecraftServer s) {
        long now = StaffHub.now(s);
        StaffState st = StaffState.get(s);
        StaffHub.forEach(s, (w, z, zs) -> {
            if (zs.courses.isEmpty()) return;
            Set<String> hired = null;
            for (Iterator<StaffState.Course> it = zs.courses.iterator(); it.hasNext(); ) {
                StaffState.Course k = it.next();
                if (k.end() > now) continue;
                it.remove();
                st.setDirty();
                if (hired == null) hired = StaffHub.hiredKeys(z, zs);
                if (!hired.contains(k.key())) continue;
                zs.levels.merge(k.key(), k.level(), Math::max);
                StaffHub.tell(s, z.owner, "tcgshop.empire.sys.academy.name", "tcgshop.academy.done", k.key().substring(k.key().indexOf(':') + 1), k.level());
            }
        });
    }
}
