package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.StaffRaises;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4b item 49) Night shift (Empire system "nightshift"): a one-time licence per shop (nightLicence), then the owner
 * turns the shift on or off. Every night it is on (checked every 5 s from day time 12000, just before the day shift
 * ends at 12500, until dawn), the shop's till pays {@link #cost}: nightStaffWage per hired employee + lighting (nightLightBase +
 * nightLightPerBlock x size x size). Paid = the shift runs that night until dawn ({@link #running}):
 * <ul>
 *   <li>cashiers stay on shift (ShopServer.onShift: they do not go home, take payments and keep their upgrades);</li>
 *   <li>customer arrivals x nightArrivals (ShopLife.spawnCustomers, StaffHub.arrivalMult);</li>
 *   <li>nightOwlShare of the arrivals are night owls (CustomerEntity.makeNightOwl: + nightOwlBrowses products looked at,
 *       + nightOwlTip checkout tip chance).</li>
 * </ul>
 * Not enough money in the till = no shift that night (one notice). A closed shop pays nothing and runs no shift. The
 * cost is paid like the daily wages (it leaves the till and counts in the shop's wages total).
 */
public final class NightShift implements EmpireSystem {
    public static final String ID = "nightshift";

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    /** Night (day number) a shop could not pay, so the notice is sent once (memory only). */
    private static final Map<UUID, Long> FAILED = new HashMap<>();

    static void clear() {
        FAILED.clear();
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 59; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:lantern"; }
    @Override public boolean enabled() { return c().nightEnabled; }

    /** Day time from which tonight's shift is paid (the day shift ends at 12500). */
    static final long PAY_FROM = 12000;

    static long dayNumber(ServerLevel w) {
        return Math.floorDiv(w.getDayTime(), 24000L);
    }

    /** One night's cost of that shop: staff + lighting. */
    static long cost(ShopZones.Zone z) {
        long staff = EmpireKit.mul(c().nightStaffWage, StaffRaises.staff(z).size());
        long area = (long) z.size() * z.size();
        long light = EmpireKit.sat(c().nightLightBase, EmpireKit.mul(c().nightLightPerBlock, area));
        return EmpireKit.sat(staff, light);
    }

    static boolean running(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs) {
        if (!c().nightEnabled || !zs.nightLicence || !zs.nightOn || z.closed || ShopServer.isDayShift(w)) return false;
        return zs.nightPaidDay == dayNumber(w);
    }

    /** Every 5 s: shops whose night shift is on and not yet paid tonight pay it from the till. */
    static void nightfall(MinecraftServer s) {
        if (!c().nightEnabled) return;
        StaffState st = StaffState.get(s);
        StaffHub.forEach(s, (w, z, zs) -> {
            // paid from day time 12000 (just before the day shift ends at 12500) so the cashiers never leave in between
            if (!zs.nightLicence || !zs.nightOn || z.closed || z.dormant || Math.floorMod(w.getDayTime(), 24000L) < PAY_FROM) return;
            long day = dayNumber(w);
            if (zs.nightPaidDay == day) return;
            long cost = cost(z);
            if (z.balance < cost) {
                Long f = FAILED.get(z.id);
                if (f == null || f != day) {
                    FAILED.put(z.id, day);
                    StaffHub.tell(s, z.owner, "tcgshop.empire.sys.nightshift.name", "tcgshop.night.no_money", PriceService.format(cost), PriceService.format(Math.max(0, z.balance)));
                }
                return;
            }
            z.balance -= cost;
            z.wagesPaid += cost;
            zs.nightPaidDay = day;
            zs.nightSpent = EmpireKit.sat(zs.nightSpent, cost);
            zs.nights++;
            st.setDirty();
            ShopZones.get(w).setDirty();
            for (ServerPlayer m : ShopZones.onlineManagers(s, z))
                m.displayClientMessage(net.minecraft.network.chat.Component.translatable("tcgshop.night.started", PriceService.format(cost))
                        .withStyle(net.minecraft.ChatFormatting.DARK_AQUA), false);
            if (z.cashierCount() > 0 && ShopServer.entitiesLoaded(w, z)) ShopServer.spawnMissingCashiers(w, z);
            ShopServer.syncZones(s);
        });
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            t.putBoolean("lic", zs != null && zs.nightLicence);
            t.putBoolean("on", zs != null && zs.nightOn);
            t.putLong("cost", cost(z));
            t.putLong("till", Math.max(0, z.balance));
            t.putInt("staff", StaffRaises.staff(z).size());
            t.putInt("size", z.size());
            ServerLevel w = StaffHub.levelOf(s, z);
            t.putBoolean("tonight", w != null && zs != null && running(w, z, zs));
            t.putBoolean("night", w != null && !ShopServer.isDayShift(w));
            t.putInt("nights", zs == null ? 0 : zs.nights);
            t.putLong("spent", zs == null ? 0 : zs.nightSpent);
        });
        out.putLong("licence", c().nightLicence);
        out.putLong("wage", c().nightStaffWage);
        out.putLong("lightBase", c().nightLightBase);
        out.putLong("lightPer", c().nightLightPerBlock);
        out.putDouble("arrivals", c().nightArrivals);
        out.putDouble("owls", c().nightOwlShare);
        out.putInt("owlBrowses", c().nightOwlBrowses);
        out.putDouble("owlTip", c().nightOwlTip);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.nightshift.name";
        if (!c().nightEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        switch (a.getString("op")) {
            case "licence" -> {
                if (zs.nightLicence) break;
                long price = c().nightLicence;
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.nightLicence = true;
                zs.nightOn = true;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.night.licensed", PriceService.format(price), PriceService.format(cost(z)));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                TcgShop.LOGGER.info("[nightshift] {} bought a night licence for {} for {}", p.getGameProfile().getName(), z.id, price);
            }
            case "toggle" -> {
                if (!zs.nightLicence) break;
                zs.nightOn = a.getBoolean("on");
                st.setDirty();
                ShopServer.syncZones(s);
            }
            default -> {}
        }
        Empire.send(p);
    }
}
