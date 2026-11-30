package dev.tcgshop.lategame.peak;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.PeakConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a) "shop at its peak": the hooks the shop code calls (ShopLife, CustomerEntity, EmployeeEntity,
 * JanitorEntity) and the helpers shared by the systems of this block (lategame.elite, marketing, prosecurity, luxury,
 * vip, halloffame, giantcards, celebrate). Every hook returns the neutral value (1 / 0 / false) for a shop that bought
 * nothing, so a world without these systems plays exactly as before. Each effect also stops while its system is turned
 * off in config/tcgshop-peak.json.
 */
public final class ShopPeak {
    private ShopPeak() {}

    public static final long HOUR = 1000, DAY = 24000;

    private static PeakConfig c() {
        return PeakConfig.INSTANCE;
    }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 60 == 23) waves(s); });
    }

    /** Overworld game time, the clock of every duration of these systems. */
    public static long now(MinecraftServer server) {
        return server.overworld().getGameTime();
    }

    @Nullable
    static PeakState.ZonePeak peek(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        if (server == null || z == null) return null;
        return PeakState.get(server).peek(z.id);
    }

    // ---------------------------------------------------------------- shop lookups

    /** The active (not dormant) shop with that id in any dimension. */
    @Nullable
    public static ShopZones.Zone find(MinecraftServer server, UUID id) {
        for (ServerLevel w : server.getAllLevels()) {
            ShopZones.Zone z = ShopZones.get(w).byId(id);
            if (z != null) return z;
        }
        return null;
    }

    @Nullable
    public static ServerLevel levelOf(MinecraftServer server, ShopZones.Zone z) {
        for (ServerLevel w : server.getAllLevels()) if (ShopZones.get(w).byId(z.id) == z) return w;
        return null;
    }

    /** The player's own active shop with that id (null = not theirs / gone). */
    @Nullable
    public static ShopZones.Zone ownShop(ServerPlayer p, CompoundTag a) {
        if (!a.hasUUID("zone")) return null;
        ShopZones.Zone z = find(p.getServer(), a.getUUID("zone"));
        return z != null && z.owner.equals(p.getUUID()) ? z : null;
    }

    /**
     * Writes the player's active shops as "shops": [{id, tier, x, z, dim, ...extra}] for the panels' shop picker
     * (extra = the system's own fields of that shop).
     */
    public static void writeShops(ServerPlayer p, CompoundTag out, @Nullable BiConsumer<ShopZones.Zone, CompoundTag> extra) {
        ListTag l = new ListTag();
        for (ServerLevel w : p.getServer().getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all()) {
                if (!z.owner.equals(p.getUUID())) continue;
                CompoundTag t = new CompoundTag();
                t.putUUID("id", z.id);
                t.putString("tier", z.tierInfo().key);
                t.putInt("rank", z.tier);
                t.putInt("x", z.core.getX());
                t.putInt("z", z.core.getZ());
                String dim = w.dimension().location().getPath();
                t.putString("dim", dim);
                if (extra != null) extra.accept(z, t);
                l.add(t);
            }
        out.put("shops", l);
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putLong("now", now(p.getServer()));
    }

    /** The paid price must be the one the player saw (a reloaded config is never charged silently). */
    public static boolean seen(ServerPlayer p, CompoundTag a, long price) {
        if (a.getLong("seen") == price) return true;
        PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
        Empire.send(p);
        return false;
    }

    /** Charges the wallet and adds the amount to the shop's invested total. */
    public static boolean pay(ServerPlayer p, ShopZones.Zone z, long price, String titleKey) {
        if (!EmpireKit.charge(p, price, titleKey)) return false;
        PeakState st = PeakState.get(p.getServer());
        PeakState.ZonePeak zp = st.zone(z.id);
        zp.invested = EmpireKit.sat(zp.invested, price);
        st.setDirty();
        return true;
    }

    /**
     * Extends a prepaid period by one full block: from max(now, until) by days. Returns the new end, or -1 if a whole
     * block would go beyond now + maxDays (every caller charges a full block, so a partial one is never sold).
     */
    public static long extend(long now, long until, int days, int maxDays) {
        long end = Math.max(now, until) + (long) days * DAY;
        return end > now + (long) maxDays * DAY ? -1 : end;
    }

    /** Days (rounded up) a prepaid period has left at now; 0 = over. */
    public static int daysLeft(long now, long until) {
        return until <= now ? 0 : (int) Math.ceil((until - now) / (double) DAY);
    }

    // ---------------------------------------------------------------- elite staff

    /** Is elite role r (0 cashier, 1 guard, 2 janitor) working at that shop now? */
    public static boolean elite(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z, int r) {
        if (!c().eliteEnabled) return false;
        PeakState.ZonePeak zp = peek(server, z);
        if (zp == null || (zp.eliteHired & (1 << r)) == 0 || zp.eliteUntil[r] <= now(server)) return false;
        return switch (r) {
            case 0 -> z.cashier || z.cashier2;
            case 1 -> z.guard;
            default -> z.janitorCount() > 0;
        };
    }

    /** Checkout time multiplier of the shop's cashiers (master cashier). */
    public static double cashierService(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return elite(server, z, 0) ? c().eliteCashierService : 1.0;
    }

    /** Extra checkout tip chance (master cashier). */
    public static double cashierTip(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return elite(server, z, 0) ? c().eliteCashierTip : 0;
    }

    /** Janitors' cleaning time multiplier (chef janitor). */
    public static double janitorClean(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return elite(server, z, 2) ? c().eliteJanitorClean : 1.0;
    }

    public static double janitorSpeed(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return elite(server, z, 2) ? c().eliteJanitorSpeed : 1.0;
    }

    /** Extra grime / smell per mopping pass (chef janitor). */
    public static int janitorPass(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return elite(server, z, 2) ? c().eliteJanitorPass : 0;
    }

    // ---------------------------------------------------------------- security

    static int cameras(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        PeakState.ZonePeak zp = c().securityEnabled ? peek(server, z) : null;
        return zp == null ? 0 : zp.cameras;
    }

    /** Thief arrival weight multiplier: ex-cop guard and security cameras. */
    public static double thiefMult(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        double m = elite(server, z, 1) ? c().eliteGuardThieves : 1.0;
        int cam = cameras(server, z);
        if (cam > 0) m *= Math.max(0, 1 - cam * c().cameraThieves);
        return m;
    }

    /** The guard's chance to notice a theft of that tier: an ex-cop sees everything; cameras add cameraSpot a level. */
    public static double spotChance(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z, double base) {
        if (elite(server, z, 1)) return 1.0;
        int cam = cameras(server, z);
        return cam > 0 ? Math.min(1.0, base + cam * c().cameraSpot) : base;
    }

    /** Does the laser grid trip the alarm on every theft? */
    public static boolean lasers(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        PeakState.ZonePeak zp = c().securityEnabled ? peek(server, z) : null;
        return zp != null && zp.lasers;
    }

    /** Chance a grabbed thief slips free: 0 with an ex-cop guard, x laserSlip with lasers. */
    public static double slipChance(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z, double base) {
        if (elite(server, z, 1)) return 0;
        return lasers(server, z) ? base * c().laserSlip : base;
    }

    /** Does the shop have an armoured vault (security system on)? Only armed thieves are held back by it. */
    public static boolean vault(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        PeakState.ZonePeak zp = c().securityEnabled ? peek(server, z) : null;
        return zp != null && zp.vault;
    }

    /**
     * With an armoured vault: how many of `extra` further grabs an armed thief still makes (vaultExtraItems, rounded
     * down). For a robber extra = its extra items, for a heist crew = the filled display slots it would empty.
     */
    public static int vaultLimit(int extra) {
        return extra <= 0 ? 0 : (int) Math.floor(extra * c().vaultExtraItems);
    }

    /**
     * A thief escaped with goods worth value (market): the theft insurance pays its cover into the claims till.
     * Returns the amount the insurance covered (0 = not insured).
     */
    public static long onTheftLoss(ServerLevel world, ShopZones.Zone z, long value) {
        if (!c().securityEnabled || value <= 0) return 0;
        MinecraftServer server = world.getServer();
        PeakState st = PeakState.get(server);
        PeakState.ZonePeak zp = st.peek(z.id);
        if (zp == null || zp.insuredUntil <= now(server)) return 0;
        long pay = EmpireKit.mul(value, c().insuranceCover);
        if (pay <= 0) return 0;
        zp.claims = EmpireKit.sat(zp.claims, pay);
        zp.claimsTotal = EmpireKit.sat(zp.claimsTotal, pay);
        st.setDirty();
        ServerPlayer owner = server.getPlayerList().getPlayer(z.owner);
        if (owner != null) PhoneApps.notice(owner, "info", "tcgshop.empire.sys.prosecurity.name", "tcgshop.prosec.claim", PriceService.format(pay));
        else EmpireKit.message(server, z.owner, net.minecraft.network.chat.Component.translatable("tcgshop.prosec.claim", PriceService.format(pay)));
        TcgShop.LOGGER.info("[prosecurity] insurance claim of {} for shop {}", pay, z.id);
        return pay;
    }

    // ---------------------------------------------------------------- customers

    /** Is a marketing campaign running at that shop? (-1 = none) */
    public static int campaign(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        PeakState.ZonePeak zp = c().marketingEnabled ? peek(server, z) : null;
        return zp == null || zp.campaign < 0 || zp.campaignUntil <= now(server) ? -1 : zp.campaign;
    }

    /** Customer arrival multiplier: a running campaign and a celebration's buzz. */
    public static double arrivalMult(ServerLevel world, ShopZones.Zone z) {
        MinecraftServer server = world.getServer();
        PeakState.ZonePeak zp = peek(server, z);
        if (zp == null) return 1.0;
        double m = 1.0;
        int cp = campaign(server, z);
        if (cp >= 0) m *= c().campaignArrivals[cp];
        if (c().celebrateEnabled && zp.buzz > 0 && zp.buzzUntil > now(server)) m *= 1 + zp.buzz;
        return m;
    }

    /** Is the shop's VIP lounge working (built, upkeep paid, a VIP sofa inside)? */
    public static boolean vip(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        if (!c().vipEnabled) return false;
        PeakState.ZonePeak zp = peek(server, z);
        return zp != null && zp.vipBuilt && zp.vipUntil > now(server) && z.factors.getOrDefault("m_vip", 0) > 0;
    }

    /** Weight multiplier of whales among arrivals: campaign and VIP lounge. */
    public static double whaleMult(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        double m = 1.0;
        int cp = campaign(server, z);
        if (cp >= 0) m *= c().campaignWhales[cp];
        if (vip(server, z)) m *= c().vipWhaleArrivals;
        return m;
    }

    public static int vipBrowses(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return vip(server, z) ? c().vipWhaleBrowses : 0;
    }

    public static double vipCeiling(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return vip(server, z) ? c().vipWhaleCeiling : 1.0;
    }

    public static double vipTip(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return vip(server, z) ? c().vipWhaleTip : 0;
    }

    public static double vipTipPct(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        return vip(server, z) ? c().vipWhaleTipPct : 0;
    }

    // ---------------------------------------------------------------- decoration and reputation (ShopLife.recompute)

    /** Extra decoration points of a placed block state (a gold-plated register). */
    public static int statePoints(BlockState s) {
        return dev.tcgshop.lategame.luxury.LuxuryThemes.statePoints(s);
    }

    /** Is it a VIP sofa (counted into the zone's hidden factor "m_vip")? */
    public static boolean vipSofa(BlockState s) {
        return s.is(PeakBlocks.VIP_SOFA);
    }

    /** Decoration points of the shop's active luxury theme. */
    public static int themePoints(@Nullable MinecraftServer server, @Nullable ShopZones.Zone z) {
        if (!c().luxuryEnabled) return 0;
        PeakState.ZonePeak zp = peek(server, z);
        return zp == null || zp.theme < 0 ? 0 : c().themePoints[zp.theme];
    }

    /**
     * Reputation of the owner's Hall of Fame statue (factor "halloffame", every shop) and of the giant card statues in
     * this shop (factor "giantcards"); puts the factors and returns their sum.
     */
    public static int repFactors(ServerLevel world, ShopZones.Zone z, Map<String, Integer> factors) {
        int hof = dev.tcgshop.lategame.halloffame.HallOfFame.repBonus(world.getServer(), z.owner);
        if (hof != 0) factors.put("halloffame", hof);
        int giant = dev.tcgshop.lategame.giantcards.GiantCards.repBonus(world, z);
        if (giant != 0) factors.put("giantcards", giant);
        return hof + giant;
    }

    // ---------------------------------------------------------------- campaign waves

    private static void waves(MinecraftServer server) {
        PeakState st = PeakState.get(server);
        if (st.zones.isEmpty() || !c().marketingEnabled) return;
        long now = now(server);
        for (Map.Entry<UUID, PeakState.ZonePeak> e : st.zones.entrySet()) {
            PeakState.ZonePeak zp = e.getValue();
            if (zp.waveLeft <= 0) continue;
            if (zp.campaign < 0 || zp.campaignUntil <= now) {
                zp.waveLeft = 0;
                st.setDirty();
                continue;
            }
            ShopZones.Zone z = find(server, e.getKey());
            if (z == null || z.closed) continue;
            ServerLevel w = levelOf(server, z);
            if (w == null || ShopZones.presentManager(w, z, 96) == null) continue;
            boolean whale = w.random.nextDouble() < 0.08 * (zp.campaign + 1);
            if (ShopLife.forceSpawnCustomer(w, z, whale ? "WHALE" : "REGULAR")) {
                zp.waveLeft--;
                st.setDirty();
            }
        }
    }
}
