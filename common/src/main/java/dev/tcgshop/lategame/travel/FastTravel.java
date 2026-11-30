package dev.tcgshop.lategame.travel;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.island.PrivateIsland;
import dev.tcgshop.lategame.life.LifeBlocks;
import dev.tcgshop.lategame.life.LifeState;
import dev.tcgshop.lategame.membership.Membership;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.luxury.house.MansionState;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.ShopZones;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C6 item 24) fast travel network (Empire system "travel"): a paid shuttle from wherever you are to any of your
 * active shops, your MasterBall Mansion and your private island. Trip price = (travelBase + travelPerBlock x horizontal
 * distance, + travelCrossDim to another dimension) x the network level's multiplier [Shuttle bus, Helicopter, Private
 * jet], minus the VIP membership's travel discount (the island's helipad makes trips there free). Boarding takes the
 * level's boarding seconds: moving more than 2 blocks away or taking damage cancels it; the price is charged when you
 * leave, then the level's cooldown starts. You arrive next to the shop's Shuttle stop if one stands inside it, otherwise
 * on a free spot near its core (mansion: inside the gate; island: the plaza). Not while in a duel or riding.
 * <p>
 * Save: Empire.data(player, "travel") = {v, lvl, next (game time), trips, spent, stops: {zone id: [x, y, z]}}.
 */
public final class FastTravel implements EmpireSystem {
    public static final String ID = "travel";
    static final String TITLE = "tcgshop.empire.sys.travel.name";
    public static final int LEVELS = 3;

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 81; }
    @Override public long defaultUnlockPrice() { return 150_000_000L; }
    @Override public String icon() { return "tcgshop:shuttle_stop"; }
    @Override public boolean enabled() { return c().travelEnabled; }

    /** A boarding in progress. */
    private record Pending(Dest dest, Vec3 start, float health, long price, int[] ticks) {}

    /** A destination: kind (shop / mansion / island), level, target block and the zone id for shops. */
    record Dest(String kind, @Nullable UUID zone, ServerLevel level, BlockPos target, boolean stop) {}

    private static final Map<UUID, Pending> PENDING = new HashMap<>();

    public static void register() {
        ServerEvents.TICK_END.register(FastTravel::tick);
        PlayerEvents.LEAVE.register(p -> PENDING.remove(p.getUUID()));
        ServerEvents.STOPPED.register(s -> PENDING.clear());
    }

    static int level(CompoundTag d) {
        return Math.max(0, Math.min(LEVELS - 1, d.getInt("lvl")));
    }

    // ---------------------------------------------------------------- shuttle stops

    /** LifeDecorBlock: a Shuttle stop placed inside one of your shops becomes its arrival point. */
    public static void onStopPlaced(ServerLevel w, BlockPos pos, ServerPlayer p) {
        ShopZones.Zone z = ShopZones.get(w).at(pos);
        if (z == null || !z.owner.equals(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.travel.stop.not_shop").withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        if (!Empire.unlocked(p.getServer(), p.getUUID(), ID)) {
            p.displayClientMessage(Component.translatable("tcgshop.travel.stop.locked").withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        CompoundTag stops = d.getCompound("stops");
        stops.putIntArray(z.id.toString(), new int[]{pos.getX(), pos.getY(), pos.getZ()});
        d.put("stops", stops);
        Empire.dirty(p.getServer());
        p.displayClientMessage(Component.translatable("tcgshop.travel.stop.set").withStyle(ChatFormatting.GREEN), false);
    }

    /**
     * The shop's Shuttle stop, checked against the block in the world (a stop that is gone is forgotten). With verify
     * false (the panel sync) a stop in an unloaded chunk is trusted as recorded, so syncing never loads far-away shops;
     * departures call it with verify true.
     */
    @Nullable
    private static BlockPos stopOf(MinecraftServer s, UUID player, ServerLevel w, ShopZones.Zone z, boolean verify) {
        CompoundTag d = Empire.peekData(s, player, ID);
        if (d == null) return null;
        int[] a = d.getCompound("stops").getIntArray(z.id.toString());
        if (a.length < 3) return null;
        BlockPos p = new BlockPos(a[0], a[1], a[2]);
        if (!verify && !w.isLoaded(p)) return p;
        if (!w.getBlockState(p).is(LifeBlocks.SHUTTLE_STOP) || ShopZones.get(w).at(p) != z) {
            d.getCompound("stops").remove(z.id.toString());
            Empire.dirty(s);
            return null;
        }
        return p;
    }

    // ---------------------------------------------------------------- destinations and prices

    @Nullable
    static Dest dest(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        String kind = a.getString("kind");
        switch (kind) {
            case "shop" -> {
                ShopZones.Zone z = ShopPeak.ownShop(p, a);
                ServerLevel w = z == null ? null : ShopPeak.levelOf(s, z);
                if (w == null) return null;
                BlockPos stop = stopOf(s, p.getUUID(), w, z, true);
                return new Dest(kind, z.id, w, stop != null ? stop : z.core, stop != null);
            }
            case "mansion" -> {
                for (ServerLevel w : s.getAllLevels())
                    for (MansionState.Record r : MansionState.get(w).all())
                        if (r.owner.equals(p.getUUID()) && r.done) return new Dest(kind, null, w, r.plan().world(50, 0, 4), false);
                return null;
            }
            case "island" -> {
                LifeState.Island is = LifeState.get(s).island(p.getUUID());
                if (is == null || !is.done) return null;
                ResourceLocation dl = ResourceLocation.tryParse(is.dim);
                ServerLevel w = dl == null ? null : s.getLevel(ResourceKey.create(Registries.DIMENSION, dl));
                return w == null ? null : new Dest(kind, null, w, PrivateIsland.arrival(is), false);
            }
            default -> {
                return null;
            }
        }
    }

    static long price(ServerPlayer p, ServerLevel to, BlockPos target, String kind, int lvl) {
        if (kind.equals("island") && PrivateIsland.helipad(p.getServer(), p.getUUID())) return 0;
        boolean cross = p.serverLevel() != to;
        double dist = cross ? 0 : Math.sqrt(Math.pow(p.getX() - target.getX() - 0.5, 2) + Math.pow(p.getZ() - target.getZ() - 0.5, 2));
        long raw = EmpireKit.sat(EmpireKit.sat(c().travelBase, EmpireKit.mul(c().travelPerBlock, dist)), cross ? c().travelCrossDim : 0);
        double m = c().travelLevelMult[lvl] * (1 - Membership.travelDiscount(p.getServer(), p.getUUID()));
        return EmpireKit.mul(raw, Math.max(0, m));
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        int lvl = level(d);
        out.putInt("lvl", lvl);
        out.putLongArray("lvlPrice", c().travelLevelPrice.clone());
        long[] mult = new long[LEVELS];
        for (int i = 0; i < LEVELS; i++) mult[i] = Math.round(c().travelLevelMult[i] * 100);
        out.putLongArray("lvlMult", mult);
        out.putIntArray("cool", c().travelCooldown.clone());
        out.putIntArray("board", c().travelBoarding.clone());
        out.putLong("next", d.getLong("next"));
        out.putLong("now", ShopPeak.now(s));
        out.putInt("trips", d.getInt("trips"));
        out.putLong("spent", d.getLong("spent"));
        out.putLong("stopPrice", c().travelStopPrice);
        out.putLong("disc", Math.round(Membership.travelDiscount(s, p.getUUID()) * 100));
        out.putBoolean("boarding", PENDING.containsKey(p.getUUID()));
        ListTag l = new ListTag();
        for (ServerLevel w : s.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all()) {
                if (!z.owner.equals(p.getUUID())) continue;
                CompoundTag t = new CompoundTag();
                t.putString("kind", "shop");
                t.putUUID("id", z.id);
                t.putString("tier", z.tierInfo().key);
                t.putInt("x", z.core.getX());
                t.putInt("z", z.core.getZ());
                t.putString("dim", w.dimension().location().getPath());
                BlockPos stop = stopOf(s, p.getUUID(), w, z, false);
                t.putBoolean("stop", stop != null);
                t.putLong("price", price(p, w, stop != null ? stop : z.core, "shop", lvl));
                l.add(t);
            }
        for (String k : new String[]{"mansion", "island"}) {
            CompoundTag a = new CompoundTag();
            a.putString("kind", k);
            Dest dd = dest(p, a);
            if (dd == null) continue;
            CompoundTag t = new CompoundTag();
            t.putString("kind", k);
            t.putInt("x", dd.target().getX());
            t.putInt("z", dd.target().getZ());
            t.putString("dim", dd.level().dimension().location().getPath());
            t.putLong("price", price(p, dd.level(), dd.target(), k, lvl));
            l.add(t);
        }
        out.put("dests", l);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        switch (a.getString("op")) {
            case "go" -> {
                if (!c().travelEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                long now = ShopPeak.now(s);
                if (PENDING.containsKey(p.getUUID())) return;
                if (d.getLong("next") > now) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.travel.err.cooldown", Math.max(1, (d.getLong("next") - now + 19) / 20));
                    break;
                }
                if (p.isPassenger() || PtcgDuels.busy(p.getUUID()) || p.isSleeping()) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.travel.err.busy");
                    break;
                }
                Dest dest = dest(p, a);
                if (dest == null) { Empire.send(p); return; }
                int lvl = level(d);
                long price = price(p, dest.level(), dest.target(), dest.kind(), lvl);
                if (a.getLong("seen") != price) {
                    // the price follows your position: a few blocks walked since the panel was drawn are tolerated (up to 5%)
                    long seen = a.getLong("seen");
                    if (seen <= 0 && price > 0 || Math.abs(seen - price) > Math.max(1, price / 20)) {
                        PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                        break;
                    }
                }
                if (EmpireKit.wallet(p) < price) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.empire.err.money", PriceService.format(price));
                    break;
                }
                int secs = c().travelBoarding[lvl];
                PENDING.put(p.getUUID(), new Pending(dest, p.position(), p.getHealth(), price, new int[]{secs * 20}));
                PhoneApps.notice(p, "info", TITLE, "tcgshop.travel.boarding", PhoneApps.KEY_ARG + "tcgshop.travel.level." + lvl, secs, PriceService.format(price));
            }
            case "upgrade" -> {
                int lvl = level(d);
                if (lvl >= LEVELS - 1) return;
                long price = c().travelLevelPrice[lvl + 1];
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                d.putInt("lvl", lvl + 1);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.travel.upgraded", PhoneApps.KEY_ARG + "tcgshop.travel.level." + (lvl + 1), PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
            }
            case "stop" -> {
                long price = c().travelStopPrice;
                if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, TITLE)) return;
                p.getInventory().placeItemBackInInventory(new net.minecraft.world.item.ItemStack(LifeBlocks.SHUTTLE_STOP_ITEM));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.travel.stop_bought", PriceService.format(price));
            }
            case "cancel" -> {
                if (PENDING.remove(p.getUUID()) != null) PhoneApps.notice(p, "info", TITLE, "tcgshop.travel.cancelled");
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    private static void tick(MinecraftServer s) {
        if (PENDING.isEmpty()) return;
        for (Map.Entry<UUID, Pending> e : new HashMap<>(PENDING).entrySet()) {
            ServerPlayer p = s.getPlayerList().getPlayer(e.getKey());
            Pending pd = e.getValue();
            if (p == null) { PENDING.remove(e.getKey()); continue; }
            if (p.position().distanceToSqr(pd.start()) > 4 || p.getHealth() < pd.health() - 0.01f || p.isPassenger()) {
                PENDING.remove(e.getKey());
                PhoneApps.notice(p, "error", TITLE, "tcgshop.travel.cancelled_moved");
                continue;
            }
            if (s.getTickCount() % 10 == 0)
                p.serverLevel().sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 0.2, p.getZ(), 6, 0.6, 0.1, 0.6, 0.01);
            if (--pd.ticks()[0] > 0) continue;
            PENDING.remove(e.getKey());
            depart(p, pd);
        }
    }

    private static void depart(ServerPlayer p, Pending pd) {
        MinecraftServer s = p.getServer();
        Dest dest = pd.dest();
        Vec3 spot = safeSpot(dest.level(), dest.target(), dest.stop() || !dest.kind().equals("shop") ? 1 : 2);
        if (spot == null) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.travel.err.no_spot");
            return;
        }
        if (pd.price() > 0 && !EmpireKit.charge(p, pd.price(), TITLE)) return;
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        int lvl = level(d);
        d.putLong("next", ShopPeak.now(s) + c().travelCooldown[lvl] * 20L);
        d.putInt("trips", d.getInt("trips") + 1);
        d.putLong("spent", EmpireKit.sat(d.getLong("spent"), pd.price()));
        Empire.dirty(s);
        p.serverLevel().sendParticles(ParticleTypes.POOF, p.getX(), p.getY() + 1, p.getZ(), 20, 0.4, 0.6, 0.4, 0.02);
        p.teleportTo(dest.level(), spot.x, spot.y, spot.z, p.getYRot(), p.getXRot());
        p.fallDistance = 0;
        dest.level().playSound(null, BlockPos.containing(spot), lvl == 0 ? SoundEvents.MINECART_RIDING : SoundEvents.ELYTRA_FLYING, SoundSource.PLAYERS, 0.4f, 1.2f);
        dest.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, spot.x, spot.y + 1, spot.z, 12, 0.5, 0.6, 0.5, 0.02);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.travel.arrived", PriceService.format(pd.price()));
        TcgShop.LOGGER.info("[travel] {} travelled to {} {} for {}", p.getGameProfile().getName(), dest.kind(), dest.target(), pd.price());
        Empire.send(p);
    }

    /** A free spot (2 blocks of air, solid ground, no fluid) near target: rings of growing radius from minR, y -4..+6. */
    @Nullable
    static Vec3 safeSpot(ServerLevel w, BlockPos target, int minR) {
        for (int r = minR; r <= 8; r++)
            for (int dy : new int[]{0, 1, -1, 2, -2, 3, -3, 4, 5, 6, -4})
                for (int dx = -r; dx <= r; dx++)
                    for (int dz = -r; dz <= r; dz++) {
                        if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                        BlockPos feet = target.offset(dx, dy, dz);
                        if (free(w, feet) && free(w, feet.above()) && solid(w, feet.below())) return new Vec3(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5);
                    }
        return null;
    }

    private static boolean free(ServerLevel w, BlockPos p) {
        return w.getBlockState(p).getCollisionShape(w, p).isEmpty() && w.getFluidState(p).isEmpty();
    }

    private static boolean solid(ServerLevel w, BlockPos p) {
        return !w.getBlockState(p).getCollisionShape(w, p).isEmpty() && w.getFluidState(p).isEmpty();
    }

    /** Dimension key helper for other systems. */
    static ResourceKey<Level> dim(String id) {
        ResourceLocation dl = ResourceLocation.tryParse(id);
        return dl == null ? Level.OVERWORLD : ResourceKey.create(Registries.DIMENSION, dl);
    }
}
