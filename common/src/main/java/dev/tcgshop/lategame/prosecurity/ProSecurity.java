package dev.tcgshop.lategame.prosecurity;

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
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C4a item 15) Pro security (Empire system "prosecurity"), per shop:
 * <ul>
 *   <li>security cameras, levels 1-3 (PeakConfig.cameraPrice): thief arrivals x (1 - cameraThieves x level) and the
 *       guard notices a quiet thief + cameraSpot x level more often;</li>
 *   <li>laser grid (laserPrice): every theft trips the alarm (glow + slowness, like a theft detector) and a grabbed
 *       thief's chance to slip free is x laserSlip;</li>
 *   <li>armoured vault (vaultPrice): armed robbers and heist crews only grab vaultExtraItems of their extra items;</li>
 *   <li>theft insurance: cover bought insuranceDays days at a time (premium = max(insuranceMin, insuranceRate x the
 *       shop's stock value), at most insuranceMaxDays ahead). While insured, every thief that escapes pays
 *       insuranceCover of what it took into the shop's claims till, collected here.</li>
 * </ul>
 * The effects are read by ShopPeak (ShopLife.thiefWeight, CustomerEntity.steal / tryDetain / escapeWithLoot).
 */
public final class ProSecurity implements EmpireSystem {
    public static final String ID = "prosecurity";

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 54; }
    @Override public long defaultUnlockPrice() { return 1_500_000_000L; }
    @Override public String icon() { return "minecraft:observer"; }
    @Override public boolean enabled() { return c().securityEnabled; }

    static long premium(ShopZones.Zone z) {
        return Math.max(c().insuranceMin, EmpireKit.mul(Math.max(0, z.stockValue), c().insuranceRate));
    }

    /** Claims waiting in the tills count in the Ranking capital (they are the player's money). */
    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        long v = 0;
        PeakState st = PeakState.get(server);
        for (var w : server.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).allAndDormant()) {
                if (!z.owner.equals(player)) continue;
                PeakState.ZonePeak zp = st.peek(z.id);
                if (zp != null) v = EmpireKit.sat(v, zp.claims);
            }
        return v;
    }

    /** Claims waiting in the tills of the player's dormant (closed down) shops, which the shop picker does not list. */
    static long dormantClaims(MinecraftServer server, UUID player, boolean take) {
        long v = 0;
        PeakState st = PeakState.get(server);
        for (var w : server.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).dormant()) {
                if (!z.owner.equals(player)) continue;
                PeakState.ZonePeak zp = st.peek(z.id);
                if (zp == null || zp.claims <= 0) continue;
                v = EmpireKit.sat(v, zp.claims);
                if (take) zp.claims = 0;
            }
        if (take && v > 0) st.setDirty();
        return v;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        PeakState st = PeakState.get(p.getServer());
        out.putLong("dormantClaims", dormantClaims(p.getServer(), p.getUUID(), false));
        ShopPeak.writeShops(p, out, (z, t) -> {
            PeakState.ZonePeak zp = st.peek(z.id);
            t.putInt("cam", zp == null ? 0 : zp.cameras);
            t.putBoolean("las", zp != null && zp.lasers);
            t.putBoolean("vau", zp != null && zp.vault);
            t.putLong("ins", zp == null ? 0 : zp.insuredUntil);
            t.putLong("claims", zp == null ? 0 : zp.claims);
            t.putLong("claimsTotal", zp == null ? 0 : zp.claimsTotal);
            t.putLong("premium", premium(z));
            t.putLong("stock", Math.max(0, z.stockValue));
            t.putBoolean("guard", z.guard);
        });
        out.putLongArray("camPrice", c().cameraPrice.clone());
        out.putLong("laserPrice", c().laserPrice);
        out.putLong("vaultPrice", c().vaultPrice);
        out.putInt("camThief", (int) Math.round(c().cameraThieves * 100));
        out.putInt("camSpot", (int) Math.round(c().cameraSpot * 100));
        out.putInt("laserSlip", (int) Math.round(c().laserSlip * 100));
        out.putInt("vaultExtra", (int) Math.round(c().vaultExtraItems * 100));
        out.putInt("insDays", c().insuranceDays);
        out.putInt("insMax", c().insuranceMaxDays);
        out.putInt("insCover", (int) Math.round(c().insuranceCover * 100));
        out.putDouble("insRate", c().insuranceRate);
        out.putLong("insMin", c().insuranceMin);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.prosecurity.name";
        if (a.getString("op").equals("collect_dormant")) { // the claims of dormant shops: always allowed, it is the player's money
            long v = dormantClaims(p.getServer(), p.getUUID(), false);
            if (v > 0 && EmpireKit.pay(p, v)) {
                dormantClaims(p.getServer(), p.getUUID(), true);
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.collected", PriceService.format(v));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.0f);
            }
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        String op = a.getString("op");
        if (op.equals("collect")) { // always allowed: it is the player's money
            long v = zp.claims;
            if (v > 0 && EmpireKit.pay(p, v)) {
                zp.claims = 0;
                st.setDirty();
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.collected", PriceService.format(v));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.0f);
            }
            Empire.send(p);
            return;
        }
        if (!c().securityEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        switch (op) {
            case "camera" -> {
                if (zp.cameras >= 3) { Empire.send(p); return; }
                long price = c().cameraPrice[zp.cameras];
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.cameras++;
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.camera_done", zp.cameras, PriceService.format(price));
            }
            case "laser" -> {
                if (zp.lasers) { Empire.send(p); return; }
                if (!ShopPeak.seen(p, a, c().laserPrice) || !ShopPeak.pay(p, z, c().laserPrice, title)) return;
                zp.lasers = true;
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.laser_done", PriceService.format(c().laserPrice));
            }
            case "vault" -> {
                if (zp.vault) { Empire.send(p); return; }
                if (!ShopPeak.seen(p, a, c().vaultPrice) || !ShopPeak.pay(p, z, c().vaultPrice, title)) return;
                zp.vault = true;
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.vault_done", PriceService.format(c().vaultPrice));
            }
            case "insure" -> {
                long now = ShopPeak.now(p.getServer());
                long until = ShopPeak.extend(now, zp.insuredUntil, c().insuranceDays, c().insuranceMaxDays);
                if (until < 0) {
                    PhoneApps.notice(p, "error", title, "tcgshop.peak.err.max_days", c().insuranceMaxDays);
                    return;
                }
                long price = premium(z);
                if (!ShopPeak.seen(p, a, price) || !ShopPeak.pay(p, z, price, title)) return;
                zp.insuredUntil = until;
                PhoneApps.notice(p, "success", title, "tcgshop.prosec.insured", ShopPeak.daysLeft(now, until), PriceService.format(price));
            }
            default -> { return; }
        }
        st.setDirty();
        p.playNotifySound(SoundEvents.IRON_DOOR_CLOSE, SoundSource.PLAYERS, 0.8f, 1.3f);
        TcgShop.LOGGER.info("[prosecurity] {} bought {} for shop {}", p.getGameProfile().getName(), op, z.id);
        Empire.send(p);
    }
}
