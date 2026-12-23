package dev.tcgshop.lategame.staff;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.StaffRaises;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4b) late-game staff: the hooks the shop code calls (StaffRaises, ShopServer, ShopLife, CustomerEntity) and the
 * shared server loop of the systems of this block: {@link Academy} (item 46), {@link Happiness} (47),
 * {@link GeneralManager} (48), {@link NightShift} (49), {@link Drones} (50) and {@link CardExpert} with the counterfeit
 * sellers (54). Every hook returns the neutral value (1 / 0 / false) for a shop that bought nothing, so a world without
 * these systems plays exactly as before; each effect also stops while its system is turned off in config/tcgshop-staff.json.
 * Save data: {@link StaffState}.
 */
public final class StaffHub {
    private StaffHub() {}

    public static final long DAY = ShopPeak.DAY;
    public static final String ROLE_EXPERT = "expert";

    @Nullable private static MinecraftServer server;

    /** 2.2.0: the running server (null between worlds); status-info writers without a level use it. */
    @Nullable
    public static MinecraftServer server() {
        return server;
    }

    static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    public static void register() {
        ServerEvents.STARTED.register(s -> server = s);
        ServerEvents.STOPPED.register(s -> {
            server = null;
            GeneralManager.clear();
            NightShift.clear();
            Drones.clear();
        });
        ServerEvents.TICK_END.register(StaffHub::tick);
    }

    private static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        try {
            if (t % 20 == 7) Drones.tick(s);
            if (t % 100 == 41) {
                Academy.finishCourses(s);
                NightShift.nightfall(s);
                ensureNpcs(s);
            }
            if (t % (c().managerRoundSeconds * 20) == 13) GeneralManager.rounds(s);
            if (t % (c().droneOrderSeconds * 20) == 29) Drones.orders(s);
        } catch (Exception e) {
            TcgShop.LOGGER.error("[staff] late-game staff tick failed", e);
        }
    }

    public static long now(MinecraftServer s) {
        return ShopPeak.now(s);
    }

    /** The shop's record if it has one (needs the running server; null otherwise). */
    @Nullable
    static StaffState.ZoneStaff peek(@Nullable ShopZones.Zone z) {
        MinecraftServer s = server;
        return s == null || z == null ? null : StaffState.get(s).peek(z.id);
    }

    /** Runs the action for every active shop of every dimension that has a staff record. */
    static void forEach(MinecraftServer s, ShopAction a) {
        StaffState st = StaffState.get(s);
        if (st.all().isEmpty()) return;
        for (ServerLevel w : s.getAllLevels())
            for (ShopZones.Zone z : new ArrayList<>(ShopZones.get(w).all())) {
                StaffState.ZoneStaff zs = st.peek(z.id);
                if (zs != null) a.run(w, z, zs);
            }
    }

    interface ShopAction {
        void run(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs);
    }

    // ---------------------------------------------------------------- StaffRaises hooks

    /** Academy level of that employee key (role:name), 0 without one. */
    static int level(@Nullable StaffState.ZoneStaff zs, String key) {
        if (zs == null || zs.levels.isEmpty()) return 0;
        Integer v = zs.levels.get(key);
        return v == null ? 0 : v;
    }

    /** Work speed multiplier of that employee: academy level, break room, uniforms and a running bonus (1 = none). */
    public static double workBonus(@Nullable ShopZones.Zone z, String role, String name) {
        StaffState.ZoneStaff zs = peek(z);
        if (zs == null) return 1;
        double b = 0;
        if (c().academyEnabled) b += level(zs, StaffRaises.key(role, name)) * c().trainWorkPerLevel;
        if (c().happinessEnabled) b += Happiness.workShare(zs, server);
        return 1 + b;
    }

    /** Extra morale every paid day (break room). */
    public static int moraleBoost(@Nullable ShopZones.Zone z) {
        StaffState.ZoneStaff zs = peek(z);
        return zs != null && c().happinessEnabled && zs.breakRoom ? c().breakRoomMorale : 0;
    }

    /** Days every raise request comes later (break room, uniforms). */
    public static int raiseDelayDays(@Nullable ShopZones.Zone z) {
        StaffState.ZoneStaff zs = peek(z);
        if (zs == null || !c().happinessEnabled) return 0;
        return (zs.breakRoom ? c().breakRoomRaiseDays : 0) + (zs.uniform >= 0 ? c().uniformRaiseDays[zs.uniform] : 0);
    }

    /** Percentage points every raise request is smaller (break room, uniforms). */
    public static int raiseCut(@Nullable ShopZones.Zone z) {
        StaffState.ZoneStaff zs = peek(z);
        if (zs == null || !c().happinessEnabled) return 0;
        return (zs.breakRoom ? c().breakRoomRaiseCut : 0) + (zs.uniform >= 0 ? c().uniformRaiseCut[zs.uniform] : 0);
    }

    /** An employee left (fired, quit, fell): its academy level and course go with them (unless someone hired still has that name). */
    public static void forget(MinecraftServer s, ShopZones.Zone z, String role, String name) {
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.peek(z.id);
        if (zs == null) return;
        String k = StaffRaises.key(role, name);
        for (StaffRaises.Staff x : StaffRaises.staff(z)) if (x.key().equals(k)) return;
        boolean changed = zs.levels.remove(k) != null;
        changed |= zs.courses.removeIf(c -> c.key().equals(k));
        if (changed) st.setDirty();
    }

    // ---------------------------------------------------------------- shop hooks

    /** Is a night shift running at that shop now (paid for tonight)? */
    public static boolean nightShift(ServerLevel w, @Nullable ShopZones.Zone z) {
        StaffState.ZoneStaff zs = peek(z);
        return zs != null && NightShift.running(w, z, zs);
    }

    /** Does the general manager take payments at the register (it runs the shop now)? */
    public static boolean managerOnDuty(ServerLevel w, @Nullable ShopZones.Zone z) {
        return managerRuns(w, z);
    }

    /** Does the general manager run the shop now (contract paid, open, loaded, nobody of yours around)? */
    public static boolean managerRuns(ServerLevel w, @Nullable ShopZones.Zone z) {
        StaffState.ZoneStaff zs = peek(z);
        return zs != null && GeneralManager.runs(w, z, zs);
    }

    /** Customer arrival multiplier (night shift at night). */
    public static double arrivalMult(ServerLevel w, ShopZones.Zone z) {
        return nightShift(w, z) ? c().nightArrivals : 1.0;
    }

    public static double nightOwlTip() {
        return c().nightOwlTip;
    }

    /**
     * A customer is about to walk in (CustomerEntity.spawn, before it is added). special = an event visitor or a unique
     * customer (left alone). Night owls (night shift), deal customers shopping normally while the manager runs the shop,
     * and counterfeit sellers.
     */
    public static void onCustomerSpawn(ServerLevel w, ShopZones.Zone z, CustomerEntity c, boolean special) {
        if (special) return;
        CustomerEntity.Type t = c.type();
        if (t != CustomerEntity.Type.THIEF && nightShift(w, z) && w.random.nextDouble() < c().nightOwlShare) c.makeNightOwl(c().nightOwlBrowses);
        if (managerRuns(w, z)) {
            c.shopLikeRegular();
            return;
        }
        if (t == CustomerEntity.Type.SELLER && c().counterfeitsEnabled && c().counterfeitChance > 0) {
            // 2.2.0: Netherite-only (default) replaces the late-game rule; the late-game check only runs when it matters
            ShopTier best = c().counterfeitNetheriteOnly ? ShopZones.highestOwned(w.getServer(), z.owner) : null;
            boolean late = !c().counterfeitNetheriteOnly && c().counterfeitLateGameOnly && Empire.reached(w.getServer(), z.owner);
            if (!counterfeitAllowed(best, late, c())) return;
            long market = c.singleCardOffer();
            if (market >= c().counterfeitMinValue && w.random.nextDouble() < c().counterfeitChance) c.makeCounterfeit(c().counterfeitPriceMult);
        }
    }

    /**
     * 2.2.0: may counterfeit sellers visit this owner? Pure: bestTier = the best tier among the owner's shops (null = none),
     * lateGame = the owner reached the late game. Netherite-only (default) wins over the late-game rule.
     */
    public static boolean counterfeitAllowed(@Nullable ShopTier bestTier, boolean lateGame, StaffConfig cfg) {
        if (cfg == null || !cfg.counterfeitsEnabled || cfg.counterfeitChance <= 0) return false;
        if (cfg.counterfeitNetheriteOnly) return bestTier == ShopTier.NETHERITE;
        return !cfg.counterfeitLateGameOnly || lateGame;
    }

    /**
     * 2.2.0: should upgrading one of this owner's shops to Netherite warn about counterfeiters? Only while the Netherite rule is
     * on and counterfeits can happen, and only for the owner's first Netherite shop (after that nothing changes).
     */
    public static boolean netheriteWarnNeeded(MinecraftServer server, UUID owner) {
        StaffConfig cfg = c();
        if (!cfg.counterfeitsEnabled || cfg.counterfeitChance <= 0 || !cfg.counterfeitNetheriteOnly) return false;
        return ShopZones.highestOwned(server, owner) != ShopTier.NETHERITE;
    }

    /** You bought a counterfeit (CustomerEntity.acceptDeal): the card is already marked; record and tell. */
    public static void onCounterfeitBought(ServerLevel w, ShopZones.Zone z, ServerPlayer buyer, ItemStack card, long price, String seller) {
        MinecraftServer s = w.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        zs.fakesBought++;
        zs.fakeLoss = EmpireKit.sat(zs.fakeLoss, price);
        st.setDirty();
        boolean expert = CardExpert.active(s, zs);
        buyer.displayClientMessage(Component.translatable(expert ? "tcgshop.fake.bought_missed" : "tcgshop.fake.bought", card.getHoverName(), seller,
                PriceService.format(price)).withStyle(ChatFormatting.RED), false);
        PhoneApps.notice(buyer, "error", "tcgshop.fake.title", expert ? "tcgshop.fake.bought_missed" : "tcgshop.fake.bought", card.getHoverName().getString(),
                seller, PriceService.format(price));
        TcgShop.LOGGER.info("[cardexpert] {} bought a counterfeit {} for {} at {}", buyer.getGameProfile().getName(), card.getHoverName().getString(), price, z.id);
    }

    // ---------------------------------------------------------------- NPCs

    private static void ensureNpcs(MinecraftServer s) {
        forEach(s, (w, z, zs) -> {
            if (z.dormant) return;
            boolean gm = GeneralManager.active(s, zs), ex = CardExpert.active(s, zs);
            if (!gm && !ex) return;
            if (!dev.tcgshop.shop.ShopServer.entitiesLoaded(w, z)) return;
            List<LateStaffEntity> here = w.getEntitiesOfClass(LateStaffEntity.class, z.box().inflate(48), e -> z.id.equals(e.zoneId()) && e.isAlive());
            if (gm && here.stream().noneMatch(e -> e.role() == LateStaffEntity.MANAGER)) LateStaffEntity.spawnFor(w, z, LateStaffEntity.MANAGER, zs.managerName);
            if (ex && here.stream().noneMatch(e -> e.role() == LateStaffEntity.EXPERT)) LateStaffEntity.spawnFor(w, z, LateStaffEntity.EXPERT, zs.expertName);
        });
    }

    /** Is the NPC of that role still wanted at that shop (its contract is active)? */
    static boolean npcWanted(MinecraftServer s, ShopZones.Zone z, int role) {
        StaffState.ZoneStaff zs = StaffState.get(s).peek(z.id);
        if (zs == null || z.dormant) return false;
        return role == LateStaffEntity.MANAGER ? GeneralManager.active(s, zs) : CardExpert.active(s, zs);
    }

    // ---------------------------------------------------------------- shared helpers of the systems

    /** Charges the wallet for a purchase of that shop (counted as a cost of your shops, like every Empire purchase). */
    static boolean pay(ServerPlayer p, long price, String titleKey) {
        return EmpireKit.charge(p, price, titleKey);
    }

    /** Tells the owner (phone notice when online, inbox message otherwise). */
    static void tell(MinecraftServer s, UUID owner, String titleKey, String key, Object... args) {
        ServerPlayer o = s.getPlayerList().getPlayer(owner);
        if (o != null) PhoneApps.notice(o, "info", titleKey, key, args);
        else EmpireKit.message(s, owner, Component.translatable(key, args));
    }

    /** "hired staff" list of a shop for the panels: [{key, role, name, lv}] (+ the card expert). */
    static ListTag staffList(MinecraftServer s, ShopZones.Zone z, @Nullable StaffState.ZoneStaff zs) {
        ListTag l = new ListTag();
        for (StaffRaises.Staff x : StaffRaises.staff(z)) l.add(staffTag(x.key(), x.role(), x.name(), zs, z));
        if (zs != null && zs.expert && !zs.expertName.isEmpty())
            l.add(staffTag(StaffRaises.key(ROLE_EXPERT, zs.expertName), ROLE_EXPERT, zs.expertName, zs, z));
        return l;
    }

    private static CompoundTag staffTag(String key, String role, String name, @Nullable StaffState.ZoneStaff zs, ShopZones.Zone z) {
        CompoundTag t = new CompoundTag();
        t.putString("key", key);
        t.putString("role", role);
        t.putString("name", name);
        t.putInt("lv", level(zs, key));
        StaffRaises.Mood m = z.staffMood.get(key);
        t.putInt("mo", m == null ? 100 : m.morale);
        if (zs != null) for (StaffState.Course k : zs.courses) if (k.key().equals(key)) { t.putLong("end", k.end()); t.putInt("to", k.level()); }
        return t;
    }

    /** Every employee key hired at the shop right now (staff + card expert). */
    static java.util.Set<String> hiredKeys(ShopZones.Zone z, @Nullable StaffState.ZoneStaff zs) {
        java.util.Set<String> out = new java.util.HashSet<>();
        for (StaffRaises.Staff x : StaffRaises.staff(z)) out.add(x.key());
        if (zs != null && zs.expert && !zs.expertName.isEmpty()) out.add(StaffRaises.key(ROLE_EXPERT, zs.expertName));
        return out;
    }

    /** Level of a ServerLevel's shop with that id (any dimension, active only). */
    @Nullable
    static ServerLevel levelOf(MinecraftServer s, ShopZones.Zone z) {
        return ShopPeak.levelOf(s, z);
    }

    static Map<UUID, StaffState.ZoneStaff> all(MinecraftServer s) {
        return StaffState.get(s).all();
    }
}
