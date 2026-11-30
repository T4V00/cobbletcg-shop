package dev.tcgshop.lategame.park;

import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LateGameConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.phone.Ranking;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3f;

/**
 * 1.3 (C7) the phone's Park app, server side. Actions arrive as PhonePayloads.Act a = "park" (sync) or "park_*"
 * (PhoneApps.handle forwards them); the answer is PhonePayloads.Apps k = "park". Every paying action carries the
 * price the player saw and is refused if it changed (a reloaded config is never charged silently). Purchases are paid
 * from the wallet (EmpireKit.charge: counted as shop costs in the Ranking's profit) and added to the park's invested
 * money (Ranking capital share). Without the licence only "park" and "park_licence" (the Empire unlock of
 * "themepark") work.
 * <p>
 * C7 part 2 actions: "park_pup" (park upgrade level, invested), "park_theme" (themed zone level, needs its landmark
 * placed, invested), "park_fest" (start a festival: an expense, not invested; one at a time, after the cooldown) and
 * "park_price" for every stand type ("food", "souv" or "s&lt;index&gt;").
 */
public final class ParkNet {
    private ParkNet() {}

    private static final Map<UUID, Integer> LAST_ASK = new HashMap<>();
    /** Player -> game time until which the park border is shown to them. */
    private static final Map<UUID, Long> BORDER = new HashMap<>();
    private static final String TITLE = "tcgshop.park.title";

    static void clearRuntime() {
        LAST_ASK.clear();
        BORDER.clear();
    }

    static void forget(UUID player) {
        LAST_ASK.remove(player);
        BORDER.remove(player);
    }

    private static ParkConfig c() {
        return ParkConfig.INSTANCE;
    }

    private static boolean hasPhone(ServerPlayer p) {
        return p.getInventory().contains(st -> st.is(TcgItems.TCG_PHONE));
    }

    // ---------------------------------------------------------------- actions

    public static void handle(ServerPlayer p, CompoundTag d) {
        if (!hasPhone(p)) return;
        MinecraftServer server = p.getServer();
        String a = d.getString("a");
        if (a.equals("park")) {
            int now = server.getTickCount();
            Integer last = LAST_ASK.get(p.getUUID());
            if (last != null && now >= last && now - last < 10) return;
            LAST_ASK.put(p.getUUID(), now);
            send(p);
            return;
        }
        if (a.equals("park_licence")) {
            CompoundTag u = new CompoundTag();
            u.putString("a", "emp_unlock");
            u.putString("sys", ThemePark.ID);
            u.putLong("price", d.getLong("price"));
            Empire.handle(p, u);
            send(p);
            return;
        }
        if (!ThemePark.licensed(server, p.getUUID())) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.licence", PriceService.format(ThemePark.licencePrice()));
            send(p);
            return;
        }
        ParkData park = ThemePark.park(server, p.getUUID());
        try {
            switch (a) {
                case "park_zone" -> createZone(p, park, d.getLong("price"));
                case "park_move" -> moveZone(p, park);
                case "park_grow" -> growZone(p, park, d.getLong("price"));
                case "park_border" -> showBorder(p, park);
                case "park_buy" -> buy(p, park, d.getString("item"), d.getLong("price"));
                case "park_open" -> park.t.putBoolean("closed", !park.closed());
                case "park_collect" -> collect(p, park);
                case "park_deposit" -> deposit(p, park, d.getLong("amount"));
                case "park_ride" -> ride(p, park, d);
                case "park_staff" -> staff(p, park, d.getString("role"), d.getInt("delta"), d.getLong("price"));
                case "park_price" -> price(park, d.getString("which"), d.getLong("value"));
                case "park_pup" -> parkUpgrade(p, park, d.getInt("track"), d.getLong("price"));
                case "park_theme" -> theme(p, park, d.getInt("theme"), d.getLong("price"));
                case "park_fest" -> festival(p, park, d.getInt("fest"), d.getLong("price"));
                default -> {}
            }
        } finally {
            Empire.dirty(server);
            send(p);
        }
    }

    private static boolean seen(ServerPlayer p, long price, long seen) {
        if (price == seen) return true;
        PhoneApps.notice(p, "error", TITLE, "tcgshop.empire.err.price_changed", PriceService.format(price));
        return false;
    }

    private static AABB zoneBox(ServerLevel w, int x, int z, int side) {
        int minX = x - side / 2, minZ = z - side / 2;
        return new AABB(minX, w.getMinBuildHeight(), minZ, minX + side, w.getMaxBuildHeight(), minZ + side);
    }

    private static void createZone(ServerPlayer p, ParkData park, long seenPrice) {
        if (park.hasZone()) return;
        long price = c().zonePrices[0];
        if (!seen(p, price, seenPrice)) return;
        ServerLevel w = p.serverLevel();
        int x = p.getBlockX(), z = p.getBlockZ(), side = c().zoneSides[0];
        if (ShopZones.get(w).overlaps(zoneBox(w, x, z, side))) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.zone_shop"); return; }
        if (ParkIndex.overlapsOther(p.getServer(), p.getUUID(), ParkIndex.dimId(w), x, z, side)) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.zone_park"); return; }
        if (!EmpireKit.charge(p, price, TITLE)) return;
        park.invest(price);
        CompoundTag zt = new CompoundTag();
        zt.putString("dim", ParkIndex.dimId(w));
        zt.putInt("x", x);
        zt.putInt("z", z);
        zt.putInt("y", p.getBlockY());
        zt.putInt("lvl", 0);
        park.t.put("zone", zt);
        // paths and lamps already standing there count at once (ParkMarks)
        ParkIndex.Zone nz = new ParkIndex.Zone(p.getUUID(), zt.getString("dim"), x, z, p.getBlockY(), side);
        ParkMarks marks = ParkMarks.get(w);
        park.t.putInt("paths", marks.count("paths", nz));
        park.t.putInt("lamps", marks.count("lamps", nz));
        ParkIndex.invalidate();
        BORDER.put(p.getUUID(), w.getGameTime() + c().borderSeconds * 20L);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.zone_done", side, side);
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 1.2f);
        TcgShop.LOGGER.info("[park] {} created a park zone at {} {} ({})", p.getGameProfile().getName(), x, z, zt.getString("dim"));
    }

    private static void moveZone(ServerPlayer p, ParkData park) {
        if (!park.hasZone()) return;
        if (!park.list().isEmpty()) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.move_built"); return; }
        park.t.remove("zone");
        // no zone = nothing counts; the blocks stay and are counted again by the zone created next (ParkMarks)
        park.t.putInt("paths", 0);
        park.t.putInt("lamps", 0);
        ParkIndex.invalidate();
        PhoneApps.notice(p, "info", TITLE, "tcgshop.park.zone_removed");
    }

    private static void growZone(ServerPlayer p, ParkData park, long seenPrice) {
        if (!park.hasZone()) return;
        int lvl = park.zoneLevel();
        if (lvl + 1 >= c().zoneSides.length) return;
        long price = c().zonePrices[lvl + 1];
        if (!seen(p, price, seenPrice)) return;
        CompoundTag zt = park.zone();
        ServerLevel w = PSim.level(p.getServer(), zt.getString("dim"));
        if (w == null) return;
        int side = c().zoneSides[lvl + 1];
        if (ShopZones.get(w).overlaps(zoneBox(w, zt.getInt("x"), zt.getInt("z"), side))) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.zone_shop"); return; }
        if (ParkIndex.overlapsOther(p.getServer(), p.getUUID(), zt.getString("dim"), zt.getInt("x"), zt.getInt("z"), side)) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.zone_park");
            return;
        }
        if (!EmpireKit.charge(p, price, TITLE)) return;
        park.invest(price);
        int oldSide = c().zoneSides[lvl];
        zt.putInt("lvl", lvl + 1);
        // paths and lamps already standing in the added ring count at once (ParkMarks)
        ParkIndex.Zone before = new ParkIndex.Zone(p.getUUID(), zt.getString("dim"), zt.getInt("x"), zt.getInt("z"), zt.getInt("y"), oldSide);
        ParkIndex.Zone after = new ParkIndex.Zone(p.getUUID(), zt.getString("dim"), zt.getInt("x"), zt.getInt("z"), zt.getInt("y"), side);
        ParkMarks marks = ParkMarks.get(w);
        park.t.putInt("paths", park.paths() + marks.countAdded("paths", before, after));
        park.t.putInt("lamps", park.lamps() + marks.countAdded("lamps", before, after));
        ParkIndex.invalidate();
        if (p.level() == w) BORDER.put(p.getUUID(), w.getGameTime() + c().borderSeconds * 20L);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.zone_grown", side, side);
    }

    private static void showBorder(ServerPlayer p, ParkData park) {
        if (!park.hasZone()) return;
        BORDER.put(p.getUUID(), p.serverLevel().getGameTime() + c().borderSeconds * 20L);
    }

    /** Every 10 ticks: border particles near each player who asked for them (only that player sees them). */
    static void tickBorders(MinecraftServer server) {
        if (BORDER.isEmpty() || server.getTickCount() % 10 != 0) return;
        DustParticleOptions dust = new DustParticleOptions(new Vector3f(0.75f, 0.35f, 1f), 1.6f);
        BORDER.entrySet().removeIf(e -> {
            ServerPlayer sp = server.getPlayerList().getPlayer(e.getKey());
            if (sp == null || sp.serverLevel().getGameTime() > e.getValue()) return true;
            ParkIndex.Zone z = ParkIndex.of(server, sp.getUUID());
            if (z == null || !z.dim().equals(ParkIndex.dimId(sp.serverLevel()))) return true;
            double y = sp.getY() + 1;
            int px = sp.getBlockX(), pz = sp.getBlockZ();
            for (int i = -24; i <= 24; i += 2) {
                for (int edge = 0; edge < 4; edge++) {
                    double x, zz;
                    switch (edge) {
                        case 0 -> { x = z.minX(); zz = pz + i; }
                        case 1 -> { x = z.maxX() + 1; zz = pz + i; }
                        case 2 -> { x = px + i; zz = z.minZ(); }
                        default -> { x = px + i; zz = z.maxZ() + 1; }
                    }
                    if (edge < 2 && (zz < z.minZ() || zz > z.maxZ() + 1)) continue;
                    if (edge >= 2 && (x < z.minX() || x > z.maxX() + 1)) continue;
                    if (Math.abs(x - sp.getX()) > 32 || Math.abs(zz - sp.getZ()) > 32) continue;
                    sp.serverLevel().sendParticles(sp, dust, true, x, y, zz, 1, 0, 0.6, 0, 0);
                }
            }
            return false;
        });
    }

    private static void buy(ServerPlayer p, ParkData park, String item, long seenPrice) {
        Item it;
        int count = 1;
        long price;
        ParkKind k = ParkKind.byId(item);
        if (k != null) {
            it = ParkBlocks.ITEMS.get(k);
            price = k.price();
        } else if (item.equals("path")) {
            it = ParkBlocks.PATH_ITEM;
            price = c().pathBundlePrice;
            count = c().pathBundleCount;
        } else if (item.equals("lamp")) {
            it = ParkBlocks.LAMP_ITEM;
            price = c().lampBundlePrice;
            count = c().lampBundleCount;
        } else return;
        if (!seen(p, price, seenPrice)) return;
        if (!EmpireKit.charge(p, price, TITLE)) return;
        park.invest(price);
        ItemStack st = new ItemStack(it, count);
        if (!p.getInventory().add(st)) p.drop(st, false);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.bought", PhoneApps.KEY_ARG + it.getDescriptionId(), count, PriceService.format(price));
        p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.1f);
    }

    private static void collect(ServerPlayer p, ParkData park) {
        long till = park.till();
        if (till <= 0) return;
        if (!EmpireKit.pay(p, till)) return;
        park.t.putLong("till", 0);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.collected", PriceService.format(till));
        p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.3f);
    }

    private static void deposit(ServerPlayer p, ParkData park, long amount) {
        if (amount <= 0 || amount > LateGameConfig.MAX_PRICE) return;
        if (!EmpireKit.hold(p, amount, TITLE)) return;
        park.addTill(amount);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.deposited", PriceService.format(amount));
    }

    private static void ride(ServerPlayer p, ParkData park, CompoundTag d) {
        ParkData.Struct s = park.byId(d.getInt("sid"));
        if (s == null || s.kind() == null) return;
        ParkKind k = s.kind();
        switch (d.getString("op")) {
            case "hire" -> {
                if (!k.ride() || s.operator()) return;
                if (!seen(p, c().operatorHire, d.getLong("price")) || !EmpireKit.charge(p, c().operatorHire, TITLE)) return;
                park.invest(c().operatorHire);
                s.e.putBoolean("op", true);
            }
            case "fire" -> s.e.putBoolean("op", false);
            case "toggle" -> s.e.putBoolean("closed", !s.closedByOwner());
            case "repair" -> {
                if (!s.broken()) return;
                long cost = ParkData.manualRepairCost(s);
                if (!seen(p, cost, d.getLong("price")) || !EmpireKit.charge(p, cost, TITLE)) return;
                s.e.putBoolean("broken", false);
                s.e.remove("rep");
                s.setCond(Math.max(50, s.cond()));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.park.notice.repaired", PhoneApps.KEY_ARG + k.nameKey());
            }
            case "service" -> {
                long cost = ParkData.serviceCost(s);
                if (cost <= 0 || !seen(p, cost, d.getLong("price")) || !EmpireKit.charge(p, cost, TITLE)) return;
                s.setCond(100);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.park.serviced", PhoneApps.KEY_ARG + k.nameKey());
            }
            case "up" -> {
                int track = d.getInt("track");
                if (track < 0 || track >= ParkData.TRACKS || !k.ride()) return;
                long cost = ParkData.upgradePrice(s, track);
                if (cost <= 0 || !seen(p, cost, d.getLong("price")) || !EmpireKit.charge(p, cost, TITLE)) return;
                park.invest(cost);
                s.setLevel(track, s.level(track) + 1);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.park.upgraded", PhoneApps.KEY_ARG + "tcgshop.park.track." + track, s.level(track));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.3f);
            }
            case "ticket" -> {
                if (!k.ride()) return;
                s.e.putLong("tk", ParkData.clampPrice(d.getLong("value"), c().rideTicket[k.rideIndex]));
            }
            default -> {}
        }
        ServerLevel w = PSim.level(p.getServer(), s.dim());
        if (w != null) ParkSim.refreshStructure(w, park, s, p.getGameProfile().getName());
    }

    private static void staff(ServerPlayer p, ParkData park, String role, int delta, long seenPrice) {
        boolean mech = role.equals("mech");
        if (!mech && !role.equals("masc")) return;
        String key = mech ? "mech" : "masc";
        int now = mech ? park.mechanics() : park.mascots(), max = mech ? c().maxMechanics : c().maxMascots;
        if (delta > 0) {
            if (now >= max) return;
            long fee = mech ? c().mechanicHire : c().mascotHire;
            if (!seen(p, fee, seenPrice) || !EmpireKit.charge(p, fee, TITLE)) return;
            park.invest(fee);
            park.t.putInt(key, now + 1);
        } else if (delta < 0 && now > 0) park.t.putInt(key, now - 1);
    }

    private static void price(ParkData park, String which, long v) {
        switch (which) {
            case "entry" -> park.t.putLong("entry", Math.max(0, Math.min(ParkData.entryMax(), v)));
            case "food" -> park.t.putLong("food", ParkData.clampPrice(v, c().standPrice[0]));
            case "souv" -> park.t.putLong("souv", ParkData.clampPrice(v, c().standPrice[1]));
            default -> {
                if (!which.startsWith("s")) return;
                int i;
                try { i = Integer.parseInt(which.substring(1)); } catch (NumberFormatException e) { return; }
                if (i < 0 || i >= c().standPrice.length) return;
                park.t.putLong(ParkData.standKey(i), ParkData.clampPrice(v, c().standPrice[i]));
            }
        }
    }

    private static void parkUpgrade(ServerPlayer p, ParkData park, int track, long seenPrice) {
        if (track < 0 || track >= ParkConfig.PARK_UPGRADE_COUNT) return;
        long price = park.parkUpgradePrice(track);
        if (price <= 0 || !seen(p, price, seenPrice) || !EmpireKit.charge(p, price, TITLE)) return;
        park.invest(price);
        park.setParkUpgrade(track, park.parkUpgrade(track) + 1);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.pup_done", PhoneApps.KEY_ARG + "tcgshop.park.pup." + track, park.parkUpgrade(track));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.2f);
    }

    private static void theme(ServerPlayer p, ParkData park, int theme, long seenPrice) {
        if (theme < 0 || theme >= ParkKind.THEMES.length) return;
        ParkKind lm = ParkKind.landmarkOf(theme);
        if (!park.landmark(theme)) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.landmark", PhoneApps.KEY_ARG + (lm == null ? "" : lm.nameKey()));
            return;
        }
        long price = park.themePrice(theme);
        if (price <= 0 || !seen(p, price, seenPrice) || !EmpireKit.charge(p, price, TITLE)) return;
        park.invest(price);
        park.setThemeLevel(theme, park.themeLevel(theme) + 1);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.theme_done", PhoneApps.KEY_ARG + "tcgshop.park.theme." + ParkKind.THEMES[theme], park.themeLevel(theme));
        p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6f, 1.4f);
    }

    private static void festival(ServerPlayer p, ParkData park, int fest, long seenPrice) {
        if (fest < 0 || fest >= c().festivalPrices.length || !park.hasZone()) return;
        if (park.festival() >= 0) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.fest_running"); return; }
        if (park.festivalCooldown() > 0) {
            PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.fest_cooldown", String.format(java.util.Locale.ROOT, "%.1f", park.festivalCooldown() / 1000.0));
            return;
        }
        // a festival only brings visitors to an open, solvent park with stars (ParkSim.step): refuse instead of burning its price
        if (park.closed()) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.fest_closed"); return; }
        if (park.till() < c().tillFloor) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.fest_bankrupt"); return; }
        ServerLevel fw = PSim.level(p.getServer(), park.zone().getString("dim"));
        if (park.computeRating(fw != null && ThemePark.night(fw)) <= 0) { PhoneApps.notice(p, "error", TITLE, "tcgshop.park.err.fest_no_stars"); return; }
        long price = c().festivalPrices[fest];
        if (!seen(p, price, seenPrice) || !EmpireKit.charge(p, price, TITLE)) return;
        CompoundTag f = new CompoundTag();
        f.putInt("i", fest);
        f.putLong("left", c().festivalHours[fest] * 1000L);
        park.t.put("fest", f);
        PhoneApps.notice(p, "success", TITLE, "tcgshop.park.fest_started", PhoneApps.KEY_ARG + "tcgshop.park.fest." + fest, c().festivalHours[fest]);
        p.playNotifySound(SoundEvents.FIREWORK_ROCKET_LARGE_BLAST, SoundSource.PLAYERS, 0.8f, 1.0f);
        ServerLevel w = PSim.level(p.getServer(), park.zone().getString("dim"));
        if (w != null) {
            BlockPos c0 = new BlockPos(park.zone().getInt("x"), park.zone().getInt("y") + 12, park.zone().getInt("z"));
            if (w.isLoaded(c0)) w.sendParticles(net.minecraft.core.particles.ParticleTypes.FIREWORK, c0.getX() + 0.5, c0.getY(), c0.getZ() + 0.5, 120, 6, 4, 6, 0.15);
        }
    }

    // ---------------------------------------------------------------- sync

    public static void send(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        MinecraftServer server = p.getServer();
        CompoundTag d = new CompoundTag();
        d.putString("k", "park");
        d.putBoolean("enabled", c().enabled);
        boolean lic = ThemePark.licensed(server, p.getUUID());
        d.putBoolean("licensed", lic);
        d.putBoolean("reached", Empire.reached(server, p.getUUID()));
        d.putLong("price", ThemePark.licencePrice());
        d.putLong("threshold", LateGameConfig.INSTANCE.lateGameCapital);
        d.putLong("capital", Ranking.lastCapital(server, p.getUUID()));
        d.putLong("wallet", EmpireKit.wallet(p));
        d.put("cfg", tooltipConfig());
        if (lic) writePark(p, ThemePark.park(server, p.getUUID()), d);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
    }

    /** The server's numbers the park items' tooltips show (ParkStructureItem.clientCfg). */
    private static CompoundTag tooltipConfig() {
        ParkConfig c = c();
        CompoundTag t = new CompoundTag();
        long[] prices = new long[ParkKind.values().length];
        for (ParkKind k : ParkKind.values()) prices[k.ordinal()] = k.price();
        t.putLongArray("price", prices);
        t.putIntArray("cap", c.rideCapacity);
        t.putIntArray("cyc", c.rideCycleSeconds);
        t.putLongArray("tk", c.rideTicket);
        t.putIntArray("app", c.rideAppeal);
        t.putLongArray("stand", c.standPrice);
        t.putLong("rebuild", c.rebuildBlockPrice);
        long[] draw = new long[ParkKind.values().length];
        for (ParkKind k : ParkKind.values()) draw[k.ordinal()] = Math.round(k.draw() * 100);
        t.putLongArray("draw", draw);
        long[] decor = new long[c.decorRating.length];
        for (int i = 0; i < decor.length; i++) decor[i] = Math.round(c.decorRating[i] * 100);
        t.putLongArray("decor", decor);
        return t;
    }

    private static void writePark(ServerPlayer p, ParkData park, CompoundTag d) {
        ParkConfig c = c();
        d.putLong("createPrice", c.zonePrices[0]);
        d.putInt("firstSide", c.zoneSides[0]);
        if (park.hasZone()) {
            CompoundTag z = park.zone().copy();
            int lvl = park.zoneLevel();
            z.putInt("side", park.side());
            if (lvl + 1 < c.zoneSides.length) {
                z.putInt("nextSide", c.zoneSides[lvl + 1]);
                z.putLong("nextPrice", c.zonePrices[lvl + 1]);
            }
            d.put("zone", z);
        }
        ServerLevel w = park.hasZone() ? PSim.level(p.getServer(), park.zone().getString("dim")) : null;
        boolean night = w != null && ThemePark.night(w);
        d.putBoolean("night", night);
        for (String k : new String[]{"dV", "dI", "dC", "yV", "yI", "yC", "tV", "tI", "tC"}) d.putLong(k, park.t.getLong(k));
        d.putLong("till", park.till());
        d.putBoolean("closed", park.closed());
        d.putBoolean("bankrupt", park.t.getBoolean("bankrupt"));
        d.putBoolean("asleep", park.t.getBoolean("asleep"));
        double rating = park.computeRating(night);
        d.putDouble("rating", rating);
        d.putLong("entry", park.entryPrice());
        d.putLong("entryDef", c.entryTicket);
        d.putLong("entryMax", ParkData.entryMax());
        d.putLong("entryFair", Math.round(c.entryFair * (0.5 + 0.5 * rating / 5)));
        d.putDouble("entryFactor", park.entryFactor(rating));
        d.putDouble("visitorsHour", c.visitorsPerStarHour * rating * park.entryFactor(rating) * (night ? park.nightFactor() : 1)
                * dev.tcgshop.lategame.difficulty.Difficulty.active().income * park.visitorMult());
        writeExtras(park, d);
        d.putLong("food", park.standPrice(0));
        d.putLong("souv", park.standPrice(1));
        d.putLong("foodDef", c.standPrice[0]);
        d.putLong("souvDef", c.standPrice[1]);
        d.putDouble("foodShare", park.buyShare(0));
        d.putDouble("souvShare", park.buyShare(1));
        d.putInt("mech", park.mechanics());
        d.putInt("masc", park.mascots());
        d.putInt("maxMech", c.maxMechanics);
        d.putInt("maxMasc", c.maxMascots);
        d.putLong("mechHire", c.mechanicHire);
        d.putLong("mechWage", c.mechanicWage);
        d.putLong("mascHire", c.mascotHire);
        d.putLong("mascWage", c.mascotWage);
        d.putLong("opHire", c.operatorHire);
        d.putLong("opWage", c.operatorWage);
        d.putDouble("mascRating", c.mascotRating);
        d.putDouble("repairHours", c.repairHours);
        d.putLong("upkeep", park.dailyUpkeep());
        d.putLong("wages", park.dailyWages());
        d.putInt("paths", park.paths());
        d.putInt("lamps", park.lamps());
        d.putInt("pathTarget", c.pathTarget);
        d.putInt("lampTarget", c.lampTarget);
        d.putLong("invested", park.invested());
        d.putLong("asset", park.assetValue());
        d.putInt("maxLevel", c.upgradeMaxLevel);
        d.putDouble("offlineShare", c.offlineShare);
        d.putDouble("vps", c.visitorsPerStarHour);
        d.putDouble("rpv", c.ridesPerVisitor);
        ListTag l = new ListTag();
        for (ParkData.Struct s : park.structures()) {
            ParkKind k = s.kind();
            CompoundTag e = new CompoundTag();
            e.putInt("id", s.id());
            e.putString("k", k.id);
            BlockPos pos = s.pos();
            e.putInt("x", pos.getX());
            e.putInt("y", pos.getY());
            e.putInt("z", pos.getZ());
            e.putLong("inc", s.e.getLong("inc"));
            if (k.ride()) {
                e.putDouble("cond", s.cond());
                e.putBoolean("broken", s.broken());
                if (s.e.contains("rep")) e.putLong("rep", s.e.getLong("rep"));
                e.putBoolean("op", s.operator());
                e.putBoolean("closed", s.closedByOwner());
                e.putLong("tk", s.ticket());
                e.putLong("tkDef", c.rideTicket[k.rideIndex]);
                e.putDouble("pop", park.pop(s, night));
                e.putFloat("occ", s.e.getFloat("occ"));
                e.putDouble("q", s.e.getDouble("q"));
                e.putDouble("perHour", ParkData.perHour(s));
                e.putLong("riders", s.e.getLong("riders"));
                int[] lv = new int[ParkData.TRACKS];
                long[] up = new long[ParkData.TRACKS];
                for (int i = 0; i < ParkData.TRACKS; i++) { lv[i] = s.level(i); up[i] = ParkData.upgradePrice(s, i); }
                e.putIntArray("lv", lv);
                e.putLongArray("up", up);
                e.putLong("service", ParkData.serviceCost(s));
                e.putLong("repair", ParkData.manualRepairCost(s));
            }
            l.add(e);
        }
        d.put("list", l);
        ListTag shop = new ListTag();
        for (ParkKind k : ParkKind.values()) {
            CompoundTag e = new CompoundTag();
            e.putString("item", k.id);
            e.putLong("price", k.price());
            e.putInt("count", 1);
            e.putInt("placed", park.count(k));
            e.putInt("max", k.maxPerPark());
            shop.add(e);
        }
        for (String b : new String[]{"path", "lamp"}) {
            CompoundTag e = new CompoundTag();
            e.putString("item", b);
            e.putLong("price", b.equals("path") ? c.pathBundlePrice : c.lampBundlePrice);
            e.putInt("count", b.equals("path") ? c.pathBundleCount : c.lampBundleCount);
            e.putInt("placed", b.equals("path") ? park.paths() : park.lamps());
            e.putInt("max", 0);
            shop.add(e);
        }
        d.put("shop", shop);
    }

    /** C7 part 2 sync: stands, decorations, themed zones, park upgrades, festivals, events and the park multipliers. */
    private static void writeExtras(ParkData park, CompoundTag d) {
        ParkConfig c = c();
        d.putDouble("draw", park.draw());
        d.putDouble("vMult", park.visitorMult());
        d.putDouble("spend", park.spendMult());
        d.putDouble("allMult", park.incomeMult());
        d.putDouble("rideMult", park.rideIncomeMult());
        d.putDouble("decorRating", park.decorRating());
        d.putDouble("decorCap", c.decorRatingCap);
        ListTag stands = new ListTag();
        ParkKind[] sk = ParkKind.stands();
        for (int i = 0; i < sk.length && i < c.standPrice.length; i++) {
            CompoundTag e = new CompoundTag();
            e.putInt("i", i);
            e.putString("k", sk[i].id);
            e.putString("which", i == 0 ? "food" : i == 1 ? "souv" : "s" + i);
            e.putLong("price", park.standPrice(i));
            e.putLong("def", c.standPrice[i]);
            e.putDouble("share", park.buyShare(i));
            e.putInt("n", park.count(sk[i]));
            e.putDouble("perHour", c.standPerHour[i] * (i == ParkKind.STAND_HOTEL ? park.hotelCapMult() : 1));
            stands.add(e);
        }
        d.put("stands", stands);
        ListTag pup = new ListTag();
        for (int i = 0; i < ParkConfig.PARK_UPGRADE_COUNT; i++) {
            CompoundTag e = new CompoundTag();
            e.putInt("lv", park.parkUpgrade(i));
            e.putLong("price", park.parkUpgradePrice(i));
            e.putDouble("eff", c.parkUpgradeEffect[i]);
            pup.add(e);
        }
        d.put("pup", pup);
        d.putInt("pupMax", c.parkUpgradeMax);
        d.putDouble("showsRating", c.showsRating);
        ListTag th = new ListTag();
        for (int i = 0; i < ParkKind.THEMES.length; i++) {
            CompoundTag e = new CompoundTag();
            e.putString("id", ParkKind.THEMES[i]);
            e.putInt("lv", park.themeLevel(i));
            e.putLong("price", park.themePrice(i));
            e.putBoolean("landmark", park.landmark(i));
            ParkKind lm = ParkKind.landmarkOf(i);
            e.putString("lmk", lm == null ? "" : lm.id);
            ParkKind any = null;
            for (ParkKind k : ParkKind.values()) if (k.theme == i && k.landmark < 0) { any = k; break; }
            e.putDouble("mult", any == null ? 1 : park.themeMult(any));
            th.add(e);
        }
        d.put("themes", th);
        d.putInt("themeMax", c.themeMaxLevel);
        d.putDouble("themeEffect", c.themeEffect);
        ListTag fests = new ListTag();
        for (int i = 0; i < c.festivalPrices.length; i++) {
            CompoundTag e = new CompoundTag();
            e.putLong("price", c.festivalPrices[i]);
            e.putInt("hours", c.festivalHours[i]);
            e.putDouble("vis", c.festivalVisitors[i]);
            e.putDouble("spend", c.festivalSpend[i]);
            e.putInt("theme", c.festivalTheme[i]);
            e.putDouble("tm", c.festivalThemeMult[i]);
            fests.add(e);
        }
        d.put("fests", fests);
        d.putInt("fest", park.festival());
        d.putDouble("festLeft", park.festivalLeft() / 1000.0);
        d.putDouble("festCd", park.festivalCooldown() / 1000.0);
        d.putInt("ev", park.event());
        d.putDouble("evLeft", park.eventLeft() / 1000.0);
        d.putInt("lastEv", park.t.contains("lastEv") ? park.t.getInt("lastEv") : -1);
        d.putBoolean("randomEvents", c.randomEvents);
        d.putDouble("evChance", c.eventChancePerDay);
    }

    /** Short alias so the long ParkSim.level reads well above. */
    private static final class PSim {
        static ServerLevel level(MinecraftServer s, String dim) {
            return ParkSim.level(s, dim);
        }
    }
}
