package dev.tcgshop.lategame.franchise;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C2 item 1) Franchises: virtual branch shops run by NPC managers (no structure). Each branch has a location tier
 * (EmpireConfig.franchisePrices / franchiseDailyIncome), a price policy (budget / fair / premium: income multiplier and
 * daily volatility), a manager (trainee / veteran / star: efficiency and a daily wage, a share of the location price) and
 * a level (1..franchiseMaxLevel, +franchiseLevelBonus income per level).
 * <p>
 * Once per in-game day (offline owners too, up to maxCatchUpDays at once) every branch earns
 * base x manager x policy x level x (1 +/- volatility) x Empire income bonus - wage into its till; the till never goes
 * below 0 and holds at most franchiseTillDays days of base x level income. The owner collects the tills from the Empire
 * app. Selling a branch pays franchiseSellRefund of its invested money (price + upgrades) plus its till. The branches
 * count in the Ranking capital (sale value + tills) and the Ranking shows how many you own.
 * <p>
 * Save: Empire.data(player, "franchises") = {day, next, earned, list:[{id, name, loc, lvl, pol, mgr, till, inv, last, born}]}.
 */
public final class Franchises implements EmpireSystem {
    public static final String ID = "franchises";
    public static final int LOCATIONS = 5, POLICIES = 3, MANAGERS = 3;
    /** Fictional town names given to new branches. */
    static final String[] TOWNS = {"Maplebrook", "Rivenford", "Sunhollow", "Copperbay", "Ashgrove", "Westmere", "Brightwater", "Stonereach",
            "Lumen Heights", "Harborview", "Fernwick", "Goldcrest", "Mistvale", "Redcliff", "Silverpine", "Thornbury", "Oakmoor", "Duskport",
            "Elmstead", "Frostgate", "Amberly", "Coralton", "Highmarsh", "Kestrel Bay", "Larkspur", "Northwind", "Pinecrest", "Quarry Hill",
            "Saltmere", "Violet Downs"};

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 10; }
    @Override public long defaultUnlockPrice() { return 250_000_000L; }
    @Override public String icon() { return "minecraft:bell"; }
    @Override public boolean enabled() { return c().franchisesEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 37) tick(s); });
    }

    // ---------------------------------------------------------------- economics

    static int clampIdx(int v, int n) {
        return Math.max(0, Math.min(n - 1, v));
    }

    static long price(int loc) {
        return c().franchisePrices[clampIdx(loc, LOCATIONS)];
    }

    static double levelMult(int lvl) {
        return 1 + c().franchiseLevelBonus * (Math.max(1, lvl) - 1);
    }

    static long wage(int loc, int mgr) {
        return EmpireKit.mul(price(loc), c().franchiseManagerWage[clampIdx(mgr, MANAGERS)]);
    }

    static long hireFee(int loc, int mgr) {
        return EmpireKit.mul(wage(loc, mgr), c().franchiseHireDays);
    }

    /** Cost of the upgrade from lvl to lvl + 1. */
    static long upgradeCost(int loc, int lvl) {
        return EmpireKit.mul(price(loc), c().franchiseUpgradeCost * Math.max(1, lvl));
    }

    static long tillCap(int loc, int lvl) {
        return EmpireKit.mul(c().franchiseDailyIncome[clampIdx(loc, LOCATIONS)], levelMult(lvl) * c().franchiseTillDays);
    }

    /** Expected gross income of one day without the random swing. */
    static long expectedGross(CompoundTag f, double mult) {
        int loc = clampIdx(f.getInt("loc"), LOCATIONS);
        return EmpireKit.mul(c().franchiseDailyIncome[loc], c().franchiseManagerEfficiency[clampIdx(f.getInt("mgr"), MANAGERS)]
                * c().franchisePolicyIncome[clampIdx(f.getInt("pol"), POLICIES)] * levelMult(f.getInt("lvl")) * mult);
    }

    // ---------------------------------------------------------------- daily processing

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server);
        long seed = server.overworld().getSeed();
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            double mult = EmpireKit.incomeMult(server, uuid, EmpireKit.Income.FRANCHISE);
            ListTag l = d.getList("list", Tag.TAG_COMPOUND);
            long dayTotal = 0;
            for (int k = 0; k < days; k++) {
                long day = today - days + 1 + k;
                for (int i = 0; i < l.size(); i++) {
                    CompoundTag f = l.getCompound(i);
                    long net = runDay(f, mult, seed, uuid, day);
                    if (k == days - 1) dayTotal += net;
                }
            }
            if (!l.isEmpty() && c().dailyNotices) {
                ServerPlayer p = server.getPlayerList().getPlayer(uuid);
                if (p != null) PhoneApps.notice(p, dayTotal >= 0 ? "info" : "error", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.daily",
                        (dayTotal < 0 ? "-" : "") + PriceService.format(Math.abs(dayTotal)), l.size());
            }
        });
    }

    /** One day of one branch: returns its net result (into the till, which stays within 0..cap). */
    static long runDay(CompoundTag f, double mult, long seed, UUID owner, long day) {
        int loc = clampIdx(f.getInt("loc"), LOCATIONS), pol = clampIdx(f.getInt("pol"), POLICIES);
        Random r = new Random(seed ^ owner.getLeastSignificantBits() * 31 ^ (f.getInt("id") * 0x9E3779B97F4A7C15L) ^ day * 0xC2B2AE3D27D4EB4FL);
        double swing = 1 + c().franchisePolicyVolatility[pol] * (2 * r.nextDouble() - 1);
        long gross = EmpireKit.mul(expectedGross(f, mult), swing);
        long net = gross - wage(loc, f.getInt("mgr"));
        long till = f.getLong("till"), cap = tillCap(loc, f.getInt("lvl"));
        long before = till;
        if (net > 0) till = till >= cap ? till : Math.min(cap, EmpireKit.sat(till, net));
        else till = Math.max(0, till + net);
        f.putLong("till", till);
        f.putLong("last", net);
        if (till > before) f.putLong("earned", EmpireKit.sat(f.getLong("earned"), till - before));
        return net;
    }

    // ---------------------------------------------------------------- queries (Ranking, prestige)

    @Nullable
    private static CompoundTag peek(MinecraftServer server, UUID player) {
        return Empire.peekData(server, player, ID);
    }

    public static int count(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        return d == null ? 0 : d.getList("list", Tag.TAG_COMPOUND).size();
    }

    /** Expected net income per day of all the player's branches (no random swing). */
    public static long expectedDaily(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return 0;
        double mult = EmpireKit.incomeMult(server, player, EmpireKit.Income.FRANCHISE);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long v = 0;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag f = l.getCompound(i);
            v += expectedGross(f, mult) - wage(f.getInt("loc"), f.getInt("mgr"));
        }
        return v;
    }

    /** Money invested in the player's branches (prices + upgrades). */
    public static long invested(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return 0;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long v = 0;
        for (int i = 0; i < l.size(); i++) v = EmpireKit.sat(v, l.getCompound(i).getLong("inv"));
        return v;
    }

    public static long tills(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return 0;
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long v = 0;
        for (int i = 0; i < l.size(); i++) v = EmpireKit.sat(v, l.getCompound(i).getLong("till"));
        return v;
    }

    /** Prestige: removes every branch (the caller pays the sale). */
    public static void clear(MinecraftServer server, UUID player) {
        CompoundTag d = peek(server, player);
        if (d == null) return;
        d.put("list", new ListTag());
        Empire.dirty(server);
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        return EmpireKit.sat(EmpireKit.mul(invested(server, player), c().franchiseSellRefund), tills(server, player));
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        double mult = EmpireKit.incomeMult(server, p.getUUID(), EmpireKit.Income.FRANCHISE);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND), o = new ListTag();
        long tills = 0, daily = 0;
        for (int i = 0; i < l.size(); i++) {
            CompoundTag f = l.getCompound(i).copy();
            int loc = f.getInt("loc"), lvl = f.getInt("lvl");
            long exp = expectedGross(f, mult) - wage(loc, f.getInt("mgr"));
            f.putLong("exp", exp);
            f.putLong("wage", wage(loc, f.getInt("mgr")));
            f.putLong("cap", tillCap(loc, lvl));
            f.putLong("up", lvl >= c().franchiseMaxLevel ? -1 : upgradeCost(loc, lvl));
            f.putLong("sell", EmpireKit.sat(EmpireKit.mul(f.getLong("inv"), c().franchiseSellRefund), f.getLong("till")));
            long[] hire = new long[MANAGERS];
            for (int m = 0; m < MANAGERS; m++) hire[m] = hireFee(loc, m);
            f.putLongArray("hire", hire);
            tills = EmpireKit.sat(tills, f.getLong("till"));
            daily += exp;
            o.add(f);
        }
        out.put("list", o);
        out.putInt("max", c().franchiseMax);
        out.putInt("maxLvl", c().franchiseMaxLevel);
        out.putLongArray("prices", c().franchisePrices.clone());
        out.putLongArray("income", c().franchiseDailyIncome.clone());
        out.putLong("tills", tills);
        out.putLong("daily", daily);
        out.putDouble("mult", mult);
        out.putLong("earned", d.getLong("earned"));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (!d.contains("list")) d.put("list", l);
        String op = a.getString("op");
        CompoundTag f = find(l, a.getInt("fid"));
        switch (op) {
            case "open" -> {
                int loc = a.getInt("loc");
                if (loc < 0 || loc >= LOCATIONS) return;
                if (l.size() >= c().franchiseMax) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.err.max", c().franchiseMax);
                    break;
                }
                long price = price(loc);
                if (!seen(p, a, price) || !EmpireKit.charge(p, price, "tcgshop.empire.sys.franchises.name")) break;
                int id = d.getInt("next") + 1;
                d.putInt("next", id);
                CompoundTag n = new CompoundTag();
                n.putInt("id", id);
                n.putString("name", TOWNS[Math.floorMod((int) (p.getUUID().getMostSignificantBits() >>> 7) + id * 7, TOWNS.length)]);
                n.putInt("loc", loc);
                n.putInt("lvl", 1);
                n.putInt("pol", 1);
                n.putInt("mgr", 0);
                n.putLong("inv", price);
                n.putLong("born", EmpireKit.today(server));
                l.add(n);
                if (!d.contains("day")) d.putLong("day", EmpireKit.today(server));
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.opened", n.getString("name"),
                        PhoneApps.KEY_ARG + "tcgshop.franchise.loc." + loc, PriceService.format(price));
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
                TcgShop.LOGGER.info("[empire] {} opened franchise {} (location {}) for {}", p.getGameProfile().getName(), id, loc, price);
            }
            case "collect" -> {
                long total = 0;
                for (int i = 0; i < l.size(); i++) total = EmpireKit.sat(total, l.getCompound(i).getLong("till"));
                if (total <= 0) break;
                if (!EmpireKit.pay(p, total)) break;
                for (int i = 0; i < l.size(); i++) l.getCompound(i).putLong("till", 0);
                d.putLong("earned", EmpireKit.sat(d.getLong("earned"), total));
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.collected", PriceService.format(total));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            case "upgrade" -> {
                if (f == null || f.getInt("lvl") >= c().franchiseMaxLevel) break;
                long cost = upgradeCost(f.getInt("loc"), f.getInt("lvl"));
                if (!seen(p, a, cost) || !EmpireKit.charge(p, cost, "tcgshop.empire.sys.franchises.name")) break;
                f.putInt("lvl", f.getInt("lvl") + 1);
                f.putLong("inv", EmpireKit.sat(f.getLong("inv"), cost));
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.upgraded", f.getString("name"), f.getInt("lvl"));
            }
            case "policy" -> {
                if (f == null) break;
                f.putInt("pol", clampIdx(a.getInt("v"), POLICIES));
            }
            case "manager" -> {
                int m = a.getInt("v");
                if (f == null || m < 0 || m >= MANAGERS || m == f.getInt("mgr")) break;
                long fee = hireFee(f.getInt("loc"), m);
                if (!seen(p, a, fee) || !EmpireKit.charge(p, fee, "tcgshop.empire.sys.franchises.name")) break;
                f.putInt("mgr", m);
                PhoneApps.notice(p, "success", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.hired",
                        PhoneApps.KEY_ARG + "tcgshop.franchise.mgr." + m, f.getString("name"));
            }
            case "sell" -> {
                if (f == null) break;
                long value = EmpireKit.sat(EmpireKit.mul(f.getLong("inv"), c().franchiseSellRefund), f.getLong("till"));
                if (!seen(p, a, value) || !EmpireKit.pay(p, value)) break;
                for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == f.getInt("id")) { l.remove(i); break; }
                PhoneApps.notice(p, "info", "tcgshop.empire.sys.franchises.name", "tcgshop.franchise.sold", f.getString("name"), PriceService.format(value));
                TcgShop.LOGGER.info("[empire] {} sold franchise {} for {}", p.getGameProfile().getName(), f.getInt("id"), value);
            }
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }

    /** The price the player saw ("seen") must still be the current one (config reloaded, level changed...). */
    static boolean seen(ServerPlayer p, CompoundTag a, long price) {
        if (a.getLong("seen") == price) return true;
        PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
        return false;
    }

    @Nullable
    private static CompoundTag find(ListTag l, int id) {
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getInt("id") == id) return l.getCompound(i);
        return null;
    }
}
