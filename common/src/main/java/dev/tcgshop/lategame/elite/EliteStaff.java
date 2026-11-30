package dev.tcgshop.lategame.elite;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.PeakState;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4a item 13) Elite staff (Empire system "elite"): per shop, an elite version of each staff role, hired once
 * (PeakConfig.eliteHire, which includes the first eliteBlockDays days of wages) and then paid in advance
 * (eliteWage x eliteBlockDays per click, at most eliteMaxDays ahead). An elite works while its wage is paid AND the shop
 * has a normal employee of that role (it leads them):
 * <ul>
 *   <li>master cashier: checkout time x eliteCashierService and + eliteCashierTip tip chance;</li>
 *   <li>ex-cop guard: thief arrivals x eliteGuardThieves, every theft is noticed, grabbed thieves never slip free;</li>
 *   <li>chef janitor: cleaning time x eliteJanitorClean, walking speed x eliteJanitorSpeed, + eliteJanitorPass grime
 *       and smell removed per mopping pass.</li>
 * </ul>
 * The effects are read by ShopPeak (CustomerEntity, EmployeeEntity, JanitorEntity, ShopLife). Save: PeakState zones.
 */
public final class EliteStaff implements EmpireSystem {
    public static final String ID = "elite";
    public static final int ROLES = PeakState.ROLES;

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 50; }
    @Override public long defaultUnlockPrice() { return 2_000_000_000L; }
    @Override public String icon() { return "minecraft:golden_helmet"; }
    @Override public boolean enabled() { return c().eliteEnabled; }

    static long block(int r) {
        return EmpireKit.mul(c().eliteWage[r], c().eliteBlockDays);
    }

    static long hirePrice(int r) {
        return EmpireKit.sat(c().eliteHire[r], block(r));
    }

    static boolean hasStaff(ShopZones.Zone z, int r) {
        return switch (r) {
            case 0 -> z.cashier || z.cashier2;
            case 1 -> z.guard;
            default -> z.janitorCount() > 0;
        };
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        PeakState st = PeakState.get(p.getServer());
        ShopPeak.writeShops(p, out, (z, t) -> {
            PeakState.ZonePeak zp = st.peek(z.id);
            int[] staff = new int[ROLES];
            for (int r = 0; r < ROLES; r++) staff[r] = hasStaff(z, r) ? 1 : 0;
            t.putIntArray("staff", staff);
            t.putInt("hired", zp == null ? 0 : zp.eliteHired);
            t.putLongArray("until", zp == null ? new long[ROLES] : zp.eliteUntil.clone());
        });
        long[] hire = new long[ROLES], ext = new long[ROLES];
        for (int r = 0; r < ROLES; r++) { hire[r] = hirePrice(r); ext[r] = block(r); }
        out.putLongArray("hire", hire);
        out.putLongArray("ext", ext);
        out.putLongArray("wage", c().eliteWage.clone());
        out.putInt("days", c().eliteBlockDays);
        out.putInt("maxDays", c().eliteMaxDays);
        out.putDouble("svc", c().eliteCashierService);
        out.putDouble("tip", c().eliteCashierTip);
        out.putDouble("thief", c().eliteGuardThieves);
        out.putDouble("clean", c().eliteJanitorClean);
        out.putDouble("speed", c().eliteJanitorSpeed);
        out.putInt("pass", c().eliteJanitorPass);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.elite.name";
        if (!c().eliteEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        int r = a.getInt("role");
        if (z == null || r < 0 || r >= ROLES) { Empire.send(p); return; }
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        long now = ShopPeak.now(p.getServer());
        String role = PhoneApps.KEY_ARG + "tcgshop.elite.role." + r;
        switch (a.getString("op")) {
            case "hire" -> {
                if ((zp.eliteHired & (1 << r)) != 0) { Empire.send(p); return; }
                if (!hasStaff(z, r)) {
                    PhoneApps.notice(p, "error", title, "tcgshop.elite.err.staff." + r);
                    return;
                }
                long price = hirePrice(r);
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.eliteHired |= 1 << r;
                zp.eliteUntil[r] = now + (long) c().eliteBlockDays * ShopPeak.DAY;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.elite.hired", role, PriceService.format(price), c().eliteBlockDays);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                TcgShop.LOGGER.info("[elite] {} hired elite role {} at {} for {}", p.getGameProfile().getName(), r, z.id, price);
            }
            case "extend" -> {
                if ((zp.eliteHired & (1 << r)) == 0) { Empire.send(p); return; }
                long until = ShopPeak.extend(now, zp.eliteUntil[r], c().eliteBlockDays, c().eliteMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.peak.err.max_days", c().eliteMaxDays);
                    return;
                }
                long price = block(r);
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.eliteUntil[r] = until;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.elite.extended", role, ShopPeak.daysLeft(now, until), PriceService.format(price));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.2f);
            }
            default -> {}
        }
        Empire.send(p);
    }
}
