package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.StaffRaises;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4b item 47) Staff happiness (Empire system "happiness"), per shop:
 * <ul>
 *   <li>break room (one-time): work + breakRoomWork, morale + breakRoomMorale every paid day (StaffRaises.daily), raise
 *       requests breakRoomRaiseDays later and breakRoomRaiseCut points smaller;</li>
 *   <li>uniforms (smart / premium / designer, one-time, a better set replaces the old one): work + uniformWork, raise
 *       requests uniformRaiseDays later and uniformRaiseCut points smaller;</li>
 *   <li>a cash bonus for the whole staff (bonusPerStaff x employees): morale + bonusMorale at once and work + bonusWork
 *       for bonusDays days (a new bonus restarts the period).</li>
 * </ul>
 * Work bonuses reach the employees through StaffHub.workBonus (StaffRaises.workFactor); the raise changes through the
 * StaffRaises hooks (raiseDelayDays, raiseCut, moraleBoost). The card expert is paid separately and is not part of it.
 */
public final class Happiness implements EmpireSystem {
    public static final String ID = "happiness";

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 57; }
    @Override public long defaultUnlockPrice() { return 750_000_000L; }
    @Override public String icon() { return "minecraft:cake"; }
    @Override public boolean enabled() { return c().happinessEnabled; }

    /** Work share added by break room, uniforms and a running bonus. */
    static double workShare(StaffState.ZoneStaff zs, @Nullable MinecraftServer s) {
        double b = 0;
        if (zs.breakRoom) b += c().breakRoomWork;
        if (zs.uniform >= 0) b += c().uniformWork[zs.uniform];
        if (s != null && zs.bonusUntil > StaffHub.now(s)) b += c().bonusWork;
        return b;
    }

    static long bonusPrice(ShopZones.Zone z) {
        return dev.tcgshop.lategame.EmpireKit.mul(c().bonusPerStaff, StaffRaises.staff(z).size());
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            List<StaffRaises.Staff> staff = StaffRaises.staff(z);
            int sum = 0, low = 100;
            for (StaffRaises.Staff x : staff) {
                StaffRaises.Mood m = z.staffMood.get(x.key());
                int mo = m == null ? 100 : m.morale;
                sum += mo;
                low = Math.min(low, mo);
            }
            t.putInt("n", staff.size());
            t.putInt("avg", staff.isEmpty() ? 100 : Math.round(sum / (float) staff.size()));
            t.putInt("low", low);
            t.putBoolean("room", zs != null && zs.breakRoom);
            t.putInt("uni", zs == null ? -1 : zs.uniform);
            t.putLong("bonusUntil", zs == null ? 0 : zs.bonusUntil);
            t.putLong("bonusPrice", bonusPrice(z));
            t.putDouble("work", zs == null || !c().happinessEnabled ? 0 : workShare(zs, s));
            t.putInt("delay", StaffHub.raiseDelayDays(z));
            t.putInt("cut", StaffHub.raiseCut(z));
        });
        out.putLong("roomPrice", c().breakRoomPrice);
        out.putDouble("roomWork", c().breakRoomWork);
        out.putInt("roomMorale", c().breakRoomMorale);
        out.putInt("roomDays", c().breakRoomRaiseDays);
        out.putInt("roomCut", c().breakRoomRaiseCut);
        out.putLongArray("uniPrice", c().uniformPrice.clone());
        double[] uw = c().uniformWork;
        int[] uwp = new int[uw.length];
        for (int i = 0; i < uw.length; i++) uwp[i] = (int) Math.round(uw[i] * 100);
        out.putIntArray("uniWork", uwp);
        out.putIntArray("uniDays", c().uniformRaiseDays.clone());
        out.putIntArray("uniCut", c().uniformRaiseCut.clone());
        out.putInt("bonusMorale", c().bonusMorale);
        out.putDouble("bonusWork", c().bonusWork);
        out.putInt("bonusDays", c().bonusDays);
        out.putLong("perStaff", c().bonusPerStaff);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.happiness.name";
        if (!c().happinessEnabled) {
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
            case "room" -> {
                if (zs.breakRoom) break;
                long price = c().breakRoomPrice;
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.breakRoom = true;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.happy.room_built", PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.1f);
                TcgShop.LOGGER.info("[happiness] {} built a break room at {} for {}", p.getGameProfile().getName(), z.id, price);
            }
            case "uniform" -> {
                int u = a.getInt("tier");
                if (u < 0 || u >= c().uniformPrice.length || u <= zs.uniform) break;
                long price = c().uniformPrice[u];
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                zs.uniform = u;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.happy.uniform_bought", PhoneApps.KEY_ARG + "tcgshop.happy.uniform." + u, PriceService.format(price));
                p.playNotifySound(SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.PLAYERS, 0.9f, 1f);
            }
            case "bonus" -> {
                List<StaffRaises.Staff> staff = StaffRaises.staff(z);
                if (staff.isEmpty()) {
                    PhoneApps.notice(p, "error", title, "tcgshop.happy.err.no_staff");
                    return;
                }
                long price = bonusPrice(z);
                if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
                for (StaffRaises.Staff x : staff) {
                    StaffRaises.Mood m = z.staffMood.get(x.key());
                    if (m != null) m.morale = Math.min(100, m.morale + c().bonusMorale);
                }
                ShopZones.markDirty(s, z);
                zs.bonusUntil = StaffHub.now(s) + (long) c().bonusDays * StaffHub.DAY;
                zs.bonuses++;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.happy.bonus_paid", staff.size(), PriceService.format(price), c().bonusDays);
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
            default -> {}
        }
        Empire.send(p);
    }
}
