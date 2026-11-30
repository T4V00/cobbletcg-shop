package dev.tcgshop.lategame.invest;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.MarketModel;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C6 item 26) investments in fictional card companies (Empire system "invest"). Eight companies, each tied to one
 * card set: its share price = investBasePrice x (the set's market multiplier, the same wave that moves that set's card
 * prices in MarketModel, plus the company's own noise) ^ investBeta x the week's event (crash x0.5, scandal x0.25, boom
 * x1.8, or none), so prices rise and fall with the in-game market and can lose most of their value. Prices are the same
 * for every player and change once per market day (the same day index as card prices: game time / marketDayTicks, which
 * sleeping or /time set does not move), so the next price is unknown until the day changes. Buying spends the amount chosen (the
 * investFee is taken from it), selling pays the shares' value minus the fee. Positions pay a daily dividend into the
 * investments till. Your shares and the till count in the Ranking capital.
 * <p>
 * Save: Empire.data(player, "invest") = {v, day, sh: long[8] shares, cost: long[8] money put in, till, divs (all
 * dividends), real (realised profit)}.
 */
public final class Investments implements EmpireSystem {
    public static final String ID = "invest";
    public static final int COUNT = 8;
    static final String TITLE = "tcgshop.empire.sys.invest.name";
    /** The set each company follows (sets known by the mod; an unknown set still has its market wave). */
    static final String[] SETS = {"baseset", "mew151", "prismaticevolutions", "crising", "drivals", "eskies", "mew151", "prismaticevolutions"};

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 83; }
    @Override public long defaultUnlockPrice() { return 300_000_000L; }
    @Override public String icon() { return "minecraft:writable_book"; }
    @Override public boolean enabled() { return c().investEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 151) daily(s); });
    }

    // ---------------------------------------------------------------- prices

    private static double hash(long seed, int company, long week) {
        long h = seed ^ (company * 0x9E3779B97F4A7C15L) ^ (week * 0xC2B2AE3D27D4EB4FL) ^ 0x1D8E4E27C47D124FL;
        h ^= (h >>> 33);
        h *= 0xFF51AFD7ED558CCDL;
        h ^= (h >>> 33);
        h *= 0xC4CEB9FE1A85EC53L;
        h ^= (h >>> 33);
        return (h >>> 11) * 0x1.0p-53;
    }

    /** Event of that company in that week: 0 none, 1 crash, 2 scandal, 3 boom. */
    static int event(int company, long week) {
        double r = hash(PriceService.marketSeed(), company, week);
        if (r < c().investCrashChance) return 1;
        if (r < c().investCrashChance + c().investScandalChance) return 2;
        if (r < c().investCrashChance + c().investScandalChance + c().investBoomChance) return 3;
        return 0;
    }

    private static final double[] EVENT_MULT = {1.0, 0.5, 0.25, 1.8};

    /** Share price on an integer market day. */
    static double priceOnDay(int i, long day) {
        double vol = Math.max(0.5, PriceService.marketVolatility());
        double m = MarketModel.multiplier(PriceService.marketSeed(), SETS[i], "corp#" + i, 2, day, vol);
        double p = c().investBasePrice[i] * Math.exp(c().investBeta[i] * Math.log(m)) * EVENT_MULT[event(i, Math.floorDiv(day, 7))];
        return Math.max(1, p);
    }

    /**
     * Share price now: the price of the current market day, held for the whole day. (Interpolating toward the next day's
     * price would show its direction early and let players buy low and sell high without risk.)
     */
    public static double price(MinecraftServer s, int i) {
        return priceOnDay(i, PriceService.marketDay());
    }

    // ---------------------------------------------------------------- holdings

    static long[] arr(CompoundTag d, String k) {
        long[] a = d.getLongArray(k);
        return a.length == COUNT ? a : java.util.Arrays.copyOf(a, COUNT);
    }

    public static long value(MinecraftServer s, UUID player) {
        CompoundTag d = Empire.peekData(s, player, ID);
        if (d == null) return 0;
        long[] sh = arr(d, "sh");
        long v = d.getLong("till");
        for (int i = 0; i < COUNT; i++) if (sh[i] > 0) v = EmpireKit.sat(v, EmpireKit.mul(sh[i], price(s, i)));
        return v;
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        return value(server, player);
    }

    private static void daily(MinecraftServer s) {
        long today = EmpireKit.today(s);
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            long[] sh = arr(d, "sh");
            long div = 0;
            for (int i = 0; i < COUNT; i++)
                if (sh[i] > 0 && c().investDividend[i] > 0) div = EmpireKit.sat(div, EmpireKit.mul(EmpireKit.mul(sh[i], price(s, i)), c().investDividend[i] * days));
            if (div > 0) {
                d.putLong("till", EmpireKit.sat(d.getLong("till"), div));
                d.putLong("divs", EmpireKit.sat(d.getLong("divs"), div));
            }
            Empire.dirty(s);
        });
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long day = PriceService.marketDay();
        long[] now = new long[COUNT], ev = new long[COUNT];
        net.minecraft.nbt.ListTag hist = new net.minecraft.nbt.ListTag();
        for (int i = 0; i < COUNT; i++) {
            now[i] = Math.round(price(s, i));
            ev[i] = event(i, Math.floorDiv(day, 7));
            long[] h = new long[14];
            for (int k = 0; k < 14; k++) h[k] = Math.round(priceOnDay(i, day - 13 + k));
            hist.add(new net.minecraft.nbt.LongArrayTag(h));
        }
        out.putLongArray("price", now);
        out.putLongArray("event", ev);
        out.put("hist", hist);
        net.minecraft.nbt.ListTag sets = new net.minecraft.nbt.ListTag();
        for (String st : SETS) sets.add(net.minecraft.nbt.StringTag.valueOf(st));
        out.put("sets", sets);
        out.putLongArray("sh", arr(d, "sh"));
        out.putLongArray("cost", arr(d, "cost"));
        out.putLong("till", d.getLong("till"));
        out.putLong("divs", d.getLong("divs"));
        out.putLong("real", d.getLong("real"));
        out.putLongArray("amounts", c().investAmounts.clone());
        out.putLong("fee", Math.round(c().investFee * 1000));
        long[] dv = new long[COUNT];
        for (int i = 0; i < COUNT; i++) dv[i] = Math.round(c().investDividend[i] * 100_000);
        out.putLongArray("div", dv);
        long[] beta = new long[COUNT];
        for (int i = 0; i < COUNT; i++) beta[i] = Math.round(c().investBeta[i] * 100);
        out.putLongArray("beta", beta);
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putLong("total", value(s, p.getUUID()));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        if (!d.contains("day")) d.putLong("day", EmpireKit.today(s));
        int i = a.getInt("c");
        long[] sh = arr(d, "sh"), cost = arr(d, "cost");
        switch (a.getString("op")) {
            case "buy" -> {
                if (!c().investEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                long amount = a.getLong("amount");
                boolean ok = false;
                for (long v : c().investAmounts) ok |= v == amount;
                if (i < 0 || i >= COUNT || !ok) return;
                double price = price(s, i);
                long net = amount - EmpireKit.mul(amount, c().investFee);
                long n = (long) Math.floor(net / price);
                if (n <= 0) return;
                if (!EmpireKit.hold(p, amount, TITLE)) return; // money that may come back (a sale): not a shop cost
                sh[i] = EmpireKit.sat(sh[i], n);
                cost[i] = EmpireKit.sat(cost[i], amount);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.invest.bought", n, PhoneApps.KEY_ARG + "tcgshop.invest.corp." + i,
                        PriceService.format(Math.round(price)), PriceService.format(amount));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
            case "sell" -> {
                int pct = a.getInt("pct");
                if (i < 0 || i >= COUNT || sh[i] <= 0 || (pct != 25 && pct != 50 && pct != 100)) return;
                long n = pct == 100 ? sh[i] : Math.max(1, sh[i] * pct / 100);
                double price = price(s, i);
                long gross = EmpireKit.mul(n, price);
                long pay = gross - EmpireKit.mul(gross, c().investFee);
                if (!EmpireKit.pay(p, pay)) return;
                long basis = sh[i] == 0 ? 0 : (long) ((double) cost[i] * n / sh[i]);
                sh[i] -= n;
                cost[i] = sh[i] == 0 ? 0 : Math.max(0, cost[i] - basis);
                long profit = pay - basis;
                d.putLong("real", d.getLong("real") + profit);
                if (profit < 0) EmpireKit.addCost(s, p.getUUID(), -profit); // a realised loss is a cost of the business
                PhoneApps.notice(p, profit >= 0 ? "success" : "info", TITLE, "tcgshop.invest.sold", n, PhoneApps.KEY_ARG + "tcgshop.invest.corp." + i,
                        PriceService.format(pay), (profit < 0 ? "-" : "+") + PriceService.format(Math.abs(profit)));
                TcgShop.LOGGER.info("[invest] {} sold {} shares of {} for {} ({} profit)", p.getGameProfile().getName(), n, i, pay, profit);
            }
            case "collect" -> {
                long t = d.getLong("till");
                if (t <= 0 || !EmpireKit.pay(p, t)) return;
                d.putLong("till", 0);
                PhoneApps.notice(p, "success", TITLE, "tcgshop.invest.collected", PriceService.format(t));
            }
            default -> { return; }
        }
        d.putLongArray("sh", sh);
        d.putLongArray("cost", cost);
        Empire.dirty(s);
        Empire.send(p);
    }
}
