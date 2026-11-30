package dev.tcgshop.shop;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 staff raise requests. Every employee (cashier, guard, janitor) has a record in its shop ({@link ShopZones.Zone#staffMood},
 * keyed by role + name): the day it was first seen, its permanent raise (% of the base wage), morale (0-100), declines in
 * a row and the pending request. Once per paid day ({@link #daily}, from ShopServer.payWages) the records are synced with
 * the hired staff, morale recovers a little, overdue requests expire (= declined) and, when nobody in that shop is waiting
 * for an answer, the employee whose turn has come asks for a raise: a Messages app notice (kind {@link #KIND}) to the owner
 * and to every partner, with Accept / Decline / Counter-offer. Any of them can answer; the answer closes every copy.
 * <ul>
 *   <li>Size ({@link #askPct}): raiseBasePct + seniority (+1 per 14 days, up to +4) + tier (+1 per 3 ranks) + revenue (+1/+2
 *   when the shop's daily revenue since the last request is 5x / 20x that wage) + skill (+0..3 from the role's upgrades),
 *   capped by raiseMaxPct and by what is left under raiseMaxTotalPct.</li>
 *   <li>Frequency ({@link #intervalDays}): raiseIntervalDays minus up to 2 days for skill and 1 after 30 days of seniority,
 *   never under raiseMinIntervalDays.</li>
 *   <li>Accept: the raise is added for good (wages = base x (100 + raise) / 100), morale +15, declines reset.</li>
 *   <li>Decline / ignored: morale -raiseDeclineMorale, one more decline in a row; from the raiseQuitAfterDeclines-th one,
 *   raiseQuitChance x (declines - threshold + 1) to quit (at most 90 %). Below raiseSlowMorale they work slower
 *   ({@link #workFactor}).</li>
 *   <li>Counter-offer: half the raise (rounded up); success chance raiseCounterBaseChance + charisma bonus. Success = that raise
 *   (morale +5); refused = a decline with half the morale loss.</li>
 * </ul>
 * Records are keyed by role + name: new hires get a name no other employee of that role in the shop uses ({@link #uniqueName}),
 * and every fire / quit / death path drops the record at once ({@link #forget}), so a new hire never inherits an old raise.
 * Overdue requests expire every day, open or closed, paid or not ({@link #expireOverdue}, from ShopServer.payWages), and an
 * answer after the last day counts as ignored.
 */
public final class StaffRaises {
    private StaffRaises() {}

    public static final String KIND = "raise_request";
    public static final String ROLE_CASHIER = "cashier", ROLE_GUARD = "guard", ROLE_JANITOR = "janitor";
    public static final String SENDER = "tcgshop.msg.sender.staff";
    /** Message states (extra "st"): "" pending, then one of these. */
    public static final String ST_ACCEPTED = "accepted", ST_DECLINED = "declined", ST_COUNTERED = "countered", ST_COUNTER_REFUSED = "counter_refused",
            ST_QUIT = "quit", ST_EXPIRED = "expired", ST_GONE = "gone";

    /** One employee's record. */
    public static final class Mood {
        public long hiredDay;
        /** Permanent raise, % of the base wage. */
        public int bonusPct;
        public int morale = 100;
        /** Declined (or ignored) requests in a row. */
        public int declines;
        public long nextAskDay = -1;
        /** Pending request: % asked (0 = none), its id (the messages carry it) and the last day to answer. */
        public int pendingPct;
        public long pendingId;
        public long pendingExp;
        /** Shop revenue and day at the last request (daily revenue since then sizes the next one). */
        public long revMark, markDay;
        public int asks;

        public boolean pending() { return pendingPct > 0 && pendingId != 0; }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putLong("hd", hiredDay);
            c.putInt("bp", bonusPct);
            c.putInt("mo", morale);
            c.putInt("de", declines);
            c.putLong("na", nextAskDay);
            if (pending()) {
                c.putInt("pp", pendingPct);
                c.putLong("pid", pendingId);
                c.putLong("pex", pendingExp);
            }
            c.putLong("rm", revMark);
            c.putLong("md", markDay);
            c.putInt("as", asks);
            return c;
        }

        static Mood read(CompoundTag c) {
            Mood m = new Mood();
            m.hiredDay = c.getLong("hd");
            m.bonusPct = Math.max(0, Math.min(500, c.getInt("bp")));
            m.morale = c.contains("mo") ? Math.max(0, Math.min(100, c.getInt("mo"))) : 100;
            m.declines = Math.max(0, c.getInt("de"));
            m.nextAskDay = c.contains("na") ? c.getLong("na") : -1;
            m.pendingPct = Math.max(0, c.getInt("pp"));
            m.pendingId = c.getLong("pid");
            m.pendingExp = c.getLong("pex");
            m.revMark = c.getLong("rm");
            m.markDay = c.getLong("md");
            m.asks = c.getInt("as");
            return m;
        }
    }

    /** The tunables (EconomyConfig raise* keys); the selftest builds its own. */
    public record Params(int intervalDays, int minIntervalDays, int basePct, int maxPct, int maxTotalPct, int declineMorale,
                         int moraleRecovery, int slowMorale, double minWorkFactor, double quitChance, int quitAfter,
                         double counterBase, double counterCharisma, int answerDays) {
        public static Params of(EconomyConfig c) {
            return new Params(c.raiseIntervalDays, c.raiseMinIntervalDays, c.raiseBasePct, c.raiseMaxPct, c.raiseMaxTotalPct, c.raiseDeclineMorale,
                    c.raiseMoraleRecoveryPerDay, c.raiseSlowMorale, c.raiseMinWorkFactor, c.raiseQuitChance, c.raiseQuitAfterDeclines,
                    c.raiseCounterBaseChance, c.raiseCounterCharismaBonus, c.raiseAnswerDays);
        }
    }

    public static Params params() { return Params.of(EconomyConfig.INSTANCE); }

    public static String key(String role, String name) { return role + ":" + (name == null ? "" : name); }

    // ------------------------------------------------------------------ pure math

    /**
     * Raise asked, in % of the base wage (0 = nothing left to ask under the total cap). skill / maxSkill = the role's
     * upgrade levels; dailyRevenue = shop revenue per day since the last request.
     */
    public static int askPct(long tenureDays, int tierRank, long dailyRevenue, long baseWage, int skill, int maxSkill, int currentBonus, Params p) {
        int left = p.maxTotalPct() - Math.max(0, currentBonus);
        if (left <= 0) return 0;
        int pct = p.basePct();
        pct += (int) Math.min(4, Math.max(0, tenureDays) / 14);
        pct += Math.max(0, Math.min(11, tierRank)) / 3;
        if (baseWage > 0 && dailyRevenue >= baseWage * 20) pct += 2;
        else if (baseWage > 0 && dailyRevenue >= baseWage * 5) pct += 1;
        pct += (int) Math.round(3.0 * Math.max(0, Math.min(skill, maxSkill)) / Math.max(1, maxSkill));
        pct = Math.max(1, Math.min(p.maxPct(), pct));
        return Math.min(pct, left);
    }

    /** Days until the next request: skilled and senior staff ask a little more often. */
    public static int intervalDays(long tenureDays, int skill, int maxSkill, Params p) {
        int d = p.intervalDays() - (int) Math.round(2.0 * Math.max(0, Math.min(skill, maxSkill)) / Math.max(1, maxSkill)) - (tenureDays >= 30 ? 1 : 0);
        return Math.max(p.minIntervalDays(), d);
    }

    /** Daily wage with that permanent raise. */
    public static long wageOf(long base, int bonusPct) {
        return base + Math.round(base * Math.max(0, bonusPct) / 100.0);
    }

    /** The counter-offer: half the raise, rounded up (at least 1 %). */
    public static int counterPct(int asked) {
        return Math.max(1, (asked + 1) / 2);
    }

    /** Success chance of a counter-offer at that charisma level (1-20). */
    public static double counterChance(int charisma, Params p) {
        double t = (Math.max(1, Math.min(Charisma.MAX_LEVEL, charisma)) - 1) / (double) (Charisma.MAX_LEVEL - 1);
        return Math.max(0, Math.min(0.95, p.counterBase() + p.counterCharisma() * t));
    }

    /** Work speed factor from morale: 1 from raiseSlowMorale up, down to minWorkFactor at 0. */
    public static double workFactor(int morale, Params p) {
        if (morale >= p.slowMorale() || p.slowMorale() <= 0) return 1;
        double t = Math.max(0, morale) / (double) p.slowMorale();
        return p.minWorkFactor() + (1 - p.minWorkFactor()) * t;
    }

    /** Chance to quit on a decline with that many declines in a row (counting this one). */
    public static double quitChance(int declines, Params p) {
        if (declines < p.quitAfter()) return 0;
        return Math.min(0.9, p.quitChance() * (declines - p.quitAfter() + 1));
    }

    /** Accepts a raise of pct: added for good (capped by the total), morale up, declines reset. */
    public static void accept(Mood m, int pct, long day, int interval, Params p, int moraleGain) {
        // never above the total cap (a raise given before the cap was lowered is kept, not cut)
        m.bonusPct = Math.max(m.bonusPct, Math.min(p.maxTotalPct(), m.bonusPct + Math.max(0, pct)));
        m.morale = Math.min(100, m.morale + moraleGain);
        m.declines = 0;
        clearPending(m);
        m.nextAskDay = day + interval;
    }

    /** A decline (or an ignored request, or a refused counter-offer with moraleScale 0.5). Returns true if they quit (roll in [0,1)). */
    public static boolean decline(Mood m, long day, int interval, Params p, double roll, double moraleScale) {
        m.morale = Math.max(0, m.morale - (int) Math.round(p.declineMorale() * moraleScale));
        m.declines++;
        clearPending(m);
        m.nextAskDay = day + interval;
        return roll < quitChance(m.declines, p);
    }

    private static void clearPending(Mood m) {
        m.pendingPct = 0;
        m.pendingId = 0;
        m.pendingExp = 0;
    }

    // ------------------------------------------------------------------ the shop's staff

    /** One hired employee: role and name. */
    public record Staff(String role, String name) {
        public String key() { return StaffRaises.key(role, name); }
    }

    /** Everyone hired in that shop right now. */
    public static List<Staff> staff(ShopZones.Zone z) {
        List<Staff> out = new ArrayList<>();
        for (int s = 0; s < 5; s++) if (z.hasCashier(s)) out.add(new Staff(ROLE_CASHIER, z.cashierNameOf(s)));
        for (int s = 0; s < z.guardCount(); s++) out.add(new Staff(ROLE_GUARD, z.guardNameOf(s)));
        for (String n : z.janitors) out.add(new Staff(ROLE_JANITOR, n));
        return out;
    }

    public static long baseWage(String role) {
        return switch (role) {
            case ROLE_GUARD -> ShopServer.GUARD_WAGE;
            case ROLE_JANITOR -> ShopServer.JANITOR_WAGE;
            default -> ShopServer.CASHIER_WAGE;
        };
    }

    /** That employee's permanent raise (0 without a record). */
    public static int bonus(ShopZones.Zone z, String role, String name) {
        Mood m = z.staffMood.get(key(role, name));
        return m == null ? 0 : m.bonusPct;
    }

    /** One day's wages of the whole staff, with every accepted raise (ShopServer.dailyWages). */
    public static long dailyWages(ShopZones.Zone z) {
        long t = 0;
        for (Staff s : staff(z)) t += wageOf(baseWage(s.role()), bonus(z, s.role(), s.name()));
        return t;
    }

    /** Each hired employee's daily wage ("w"), permanent raise ("b", %) and morale ("mo"), keyed by {@link #key}: the phone's staff app. */
    public static CompoundTag payTag(ShopZones.Zone z) {
        CompoundTag t = new CompoundTag();
        for (Staff s : staff(z)) {
            Mood m = z.staffMood.get(s.key());
            CompoundTag c = new CompoundTag();
            int b = m == null ? 0 : m.bonusPct;
            c.putLong("w", wageOf(baseWage(s.role()), b));
            c.putInt("b", b);
            c.putInt("mo", m == null ? 100 : m.morale);
            t.put(s.key(), c);
        }
        return t;
    }

    /**
     * Work speed of that employee (1 = normal; lower with low morale). Cheap: one map lookup. 1.3 (C4b): x the late-game
     * staff bonuses (academy level, break room, uniforms, bonus; lategame.staff.StaffHub.workBonus, 1 without them).
     */
    public static double workFactor(@Nullable ShopZones.Zone z, String role, String name) {
        if (z == null) return 1;
        double bonus = dev.tcgshop.lategame.staff.StaffHub.workBonus(z, role, name);
        if (z.staffMood.isEmpty()) return bonus;
        Mood m = z.staffMood.get(key(role, name));
        return (m == null ? 1 : workFactor(m.morale, params())) * bonus;
    }

    /** Upgrade levels of that role in that shop and their maximum sum. */
    static int[] skill(MinecraftServer server, ShopZones.Zone z, String role) {
        int[] lv;
        int max;
        switch (role) {
            case ROLE_GUARD -> { lv = GuardUpgrades.levels(server, z.id); max = 4 * GuardUpgrades.MAX_LEVEL; }
            case ROLE_JANITOR -> { lv = JanitorUpgrades.levels(server, z.id); max = 2 * JanitorUpgrades.MAX_LEVEL; }
            default -> {
                lv = CashierUpgrades.levels(server, z.id);
                max = 0;
                for (CashierUpgrades.Stat s : CashierUpgrades.Stat.values()) max += CashierUpgrades.maxLevel(s);
            }
        }
        int sum = 0;
        if (lv != null) for (int v : lv) sum += Math.max(0, v);
        return new int[]{Math.min(sum, max), max};
    }

    // ------------------------------------------------------------------ daily step

    /**
     * Once per paid day (ShopServer.payWages, the shop is open and the wages were paid): records synced with the staff,
     * morale recovery, overdue requests expire, and maybe one new request. Returns true if anything changed.
     */
    public static boolean daily(MinecraftServer server, ShopZones.Zone z, long day, net.minecraft.util.RandomSource rnd) {
        Params p = params();
        boolean changed = false;
        List<Staff> staff = staff(z);
        Map<String, Staff> present = new LinkedHashMap<>();
        for (Staff s : staff) present.putIfAbsent(s.key(), s);
        // gone (fired, quit, unpaid): drop the record and close its request
        for (var it = z.staffMood.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (present.containsKey(e.getKey())) continue;
            if (e.getValue().pending()) closeMessages(server, z, e.getValue().pendingId, ST_GONE, "", 0);
            it.remove();
            changed = true;
        }
        for (Staff s : present.values()) {
            Mood m = z.staffMood.get(s.key());
            if (m == null) {
                m = new Mood();
                m.hiredDay = day;
                m.markDay = day;
                m.revMark = z.revenue;
                int[] sk = skill(server, z, s.role());
                m.nextAskDay = day + intervalDays(0, sk[0], sk[1], p);
                z.staffMood.put(s.key(), m);
                changed = true;
                continue;
            }
            if (m.morale < 100 && p.moraleRecovery() > 0) { m.morale = Math.min(100, m.morale + p.moraleRecovery()); changed = true; }
            int extra = dev.tcgshop.lategame.staff.StaffHub.moraleBoost(z); // 1.3 (C4b): staff break room
            if (m.morale < 100 && extra > 0) { m.morale = Math.min(100, m.morale + extra); changed = true; }
        }
        if (expireOverdue(server, z, day, rnd)) changed = true;
        if (!EconomyConfig.INSTANCE.staffRaises) return changed;
        for (Mood m : z.staffMood.values()) if (m.pending()) return changed; // one open request per shop at a time
        Staff who = null;
        Mood best = null;
        int delay = dev.tcgshop.lategame.staff.StaffHub.raiseDelayDays(z); // 1.3 (C4b): happy staff ask later (break room, uniforms)
        for (Staff s : present.values()) {
            Mood m = z.staffMood.get(s.key());
            if (m == null || m.nextAskDay + delay > day) continue;
            if (best == null || m.nextAskDay < best.nextAskDay) { best = m; who = s; }
        }
        if (who == null) return changed;
        ask(server, z, who, best, day, rnd, p);
        return true;
    }

    /**
     * Overdue requests (day past their last day to answer) expire = ignored, which counts as a decline. Runs every day from
     * ShopServer.payWages whether the shop is open or closed and whether the wages were paid, so the server agrees with the
     * phone (which shows the request as expired once its day has passed). Returns true if anything changed.
     */
    public static boolean expireOverdue(MinecraftServer server, ShopZones.Zone z, long day, net.minecraft.util.RandomSource rnd) {
        if (z.staffMood.isEmpty()) return false;
        Params p = params();
        boolean changed = false;
        for (Staff s : staff(z)) {
            Mood m = z.staffMood.get(s.key());
            if (m == null || !m.pending() || day <= m.pendingExp) continue;
            expire(server, z, s, m, day, rnd, p);
            changed = true;
        }
        for (var it = z.staffMood.entrySet().iterator(); it.hasNext(); ) { // a request of someone no longer hired
            Mood m = it.next().getValue();
            if (!m.pending() || day <= m.pendingExp) continue;
            closeMessages(server, z, m.pendingId, ST_GONE, "", 0);
            it.remove();
            changed = true;
        }
        if (changed) ShopZones.markDirty(server, z);
        return changed;
    }

    /**
     * A random name for a new hire of that role that no employee of that role in the shop has (and no leftover record
     * uses), so raise records stay per employee. Falls back to a numbered name after a few tries.
     */
    public static String uniqueName(ShopZones.Zone z, String role, net.minecraft.util.RandomSource rnd) {
        String name = dev.tcgshop.entity.NpcIdentity.randomName(rnd);
        for (int i = 0; i < 24 && taken(z, role, name); i++) name = dev.tcgshop.entity.NpcIdentity.randomName(rnd);
        String base = name;
        for (int n = 2; taken(z, role, name) && n < 100; n++) name = base + " " + n;
        return name;
    }

    static boolean taken(ShopZones.Zone z, String role, String name) {
        if (z.staffMood.containsKey(key(role, name))) return true;
        for (Staff s : staff(z)) if (s.role().equals(role) && s.name().equals(name)) return true;
        return false;
    }

    /**
     * That employee left (fired, unpaid, killed, quit): drops its record and closes its open request, unless another hired
     * employee of that role still has that name (old saves). Call after removing them from the zone.
     */
    public static void forget(MinecraftServer server, ShopZones.Zone z, String role, String name) {
        if (name == null) return;
        dev.tcgshop.lategame.staff.StaffHub.forget(server, z, role, name); // 1.3 (C4b): academy levels go with them
        String k = key(role, name);
        Mood m = z.staffMood.get(k);
        if (m == null) return;
        for (Staff s : staff(z)) if (s.key().equals(k)) return;
        if (m.pending()) closeMessages(server, z, m.pendingId, ST_GONE, "", 0);
        z.staffMood.remove(k);
        ShopZones.markDirty(server, z);
    }

    /** Sends the request of that employee (also used by the selftest). */
    static void ask(MinecraftServer server, ShopZones.Zone z, Staff s, Mood m, long day, net.minecraft.util.RandomSource rnd, Params p) {
        int[] sk = skill(server, z, s.role());
        long tenure = Math.max(0, day - m.hiredDay);
        long since = Math.max(1, day - m.markDay);
        long dailyRev = Math.max(0, z.revenue - m.revMark) / since;
        long base = baseWage(s.role());
        int pct = askPct(tenure, z.tier, dailyRev, base, sk[0], sk[1], m.bonusPct, p);
        if (pct > 1) pct = Math.max(1, pct - dev.tcgshop.lategame.staff.StaffHub.raiseCut(z)); // 1.3 (C4b): happy staff ask for less
        m.revMark = z.revenue;
        m.markDay = day;
        if (pct <= 0) { // at the cap: nothing more to ask
            m.nextAskDay = day + intervalDays(tenure, sk[0], sk[1], p);
            return;
        }
        m.pendingPct = pct;
        long id;
        do id = rnd.nextLong(); while (id == 0);
        m.pendingId = id;
        m.pendingExp = day + p.answerDays();
        m.asks++;
        long cur = wageOf(base, m.bonusPct), next = wageOf(base, Math.min(p.maxTotalPct(), m.bonusPct + pct));
        int cpct = counterPct(pct);
        long counterWage = wageOf(base, Math.min(p.maxTotalPct(), m.bonusPct + cpct));
        for (UUID to : managers(z)) {
            CompoundTag x = new CompoundTag();
            x.putUUID("z", z.id);
            x.putString("role", s.role());
            x.putString("name", s.name());
            x.putInt("pct", pct);
            x.putInt("cpct", cpct);
            x.putLong("old", cur);
            x.putLong("new", next);
            x.putLong("cnew", counterWage);
            x.putLong("rid", id);
            x.putLong("exp", m.pendingExp);
            x.putInt("morale", m.morale);
            x.putInt("days", (int) Math.min(Integer.MAX_VALUE, tenure));
            x.putInt("cch", (int) Math.round(100 * counterChance(Charisma.level(server, to), p)));
            x.putString("st", "");
            PhoneMessages.sendFull(server, to, SENDER, "", null, "",
                    Component.translatable("tcgshop.raise.msg.body", s.name(), Component.translatable("tcgshop.raise.role." + s.role()),
                            z.ownerName, pct, PriceService.format(cur), PriceService.format(next)), false, KIND, x);
        }
    }

    /** An ignored request: a decline (maybe they quit). Returns true if they quit. */
    private static boolean expire(MinecraftServer server, ShopZones.Zone z, Staff s, Mood m, long day, net.minecraft.util.RandomSource rnd, Params p) {
        long rid = m.pendingId;
        int[] sk = skill(server, z, s.role());
        boolean quits = decline(m, day, intervalDays(day - m.hiredDay, sk[0], sk[1], p), p, rnd.nextDouble(), 1.0);
        closeMessages(server, z, rid, quits ? ST_QUIT : ST_EXPIRED, "", 0);
        if (quits) quit(server, z, s);
        tell(server, z, Component.translatable(quits ? "tcgshop.raise.chat.quit" : "tcgshop.raise.chat.expired", s.name()), quits);
        return quits;
    }

    /** Owner first, then every partner (while partners are on). */
    static List<UUID> managers(ShopZones.Zone z) {
        List<UUID> out = new ArrayList<>();
        out.add(z.owner);
        if (ShopZones.Zone.partnersOn()) for (UUID u : z.partners.keySet()) if (!out.contains(u)) out.add(u);
        return out;
    }

    // ------------------------------------------------------------------ answers

    /** Phone actions raise_accept / raise_decline / raise_counter (id = the message). */
    public static void handle(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        String action = a.startsWith("raise_") ? a.substring(6) : "";
        String res = answer(p.getServer(), p.getUUID(), p.getGameProfile().getName(), Charisma.level(p.getServer(), p.getUUID()),
                d.getLong("id"), action, p.getRandom().nextDouble());
        switch (res) {
            case "" -> {}
            case "denied" -> PhoneApps.notice(p, "error", "tcgshop.raise.notice.denied.title", "tcgshop.raise.notice.denied");
            case "stale" -> PhoneApps.notice(p, "info", "tcgshop.raise.notice.stale.title", "tcgshop.raise.notice.stale");
            default -> PhoneApps.notice(p, res.equals(ST_ACCEPTED) || res.equals(ST_COUNTERED) ? "success" : "info",
                    "tcgshop.raise.notice." + res + ".title", "tcgshop.raise.notice." + res);
        }
    }

    /**
     * Applies an answer. Returns the new state (ST_*), "stale" (already answered / no longer valid), "denied" (not a
     * manager of that shop) or "" (unknown message). roll = uniform [0,1) for the counter-offer and the quit chance.
     */
    public static String answer(MinecraftServer server, UUID who, String whoName, int charisma, long msgId, String action, double roll) {
        PhoneMessages.Msg msg = PhoneMessages.find(server, who, msgId);
        if (msg == null || !KIND.equals(msg.kind)) return "";
        if (!msg.extra.getString("st").isEmpty()) return "stale";
        if (!msg.extra.hasUUID("z")) return "stale";
        long rid = msg.extra.getLong("rid");
        ShopZones.Zone z = findZone(server, msg.extra.getUUID("z"));
        if (z == null) {
            msg.extra.putString("st", ST_GONE);
            PhoneMessages.changed(server, who);
            return "stale";
        }
        if (!z.canManage(who)) {
            if (!who.equals(z.owner) && !z.partners.containsKey(who)) { // removed partner: their copy is closed for good
                msg.extra.putString("st", ST_GONE);
                PhoneMessages.changed(server, who);
            }
            return "denied";
        }
        Staff s = new Staff(msg.extra.getString("role"), msg.extra.getString("name"));
        Mood m = z.staffMood.get(s.key());
        boolean hired = staff(z).contains(s);
        if (m == null || !hired || !m.pending() || m.pendingId != rid) {
            closeMessages(server, z, rid, ST_GONE, "", 0);
            return "stale";
        }
        Params p = params();
        long day = PhoneMessages.day(server);
        if (day > m.pendingExp) { // answered too late: ignored, like ShopServer.payWages' daily expiry
            boolean quits = expire(server, z, s, m, day, net.minecraft.util.RandomSource.create(Double.doubleToLongBits(roll)), p);
            ShopZones.markDirty(server, z);
            ShopServer.syncZones(server);
            return quits ? ST_QUIT : ST_EXPIRED;
        }
        int[] sk = skill(server, z, s.role());
        int interval = intervalDays(Math.max(0, day - m.hiredDay), sk[0], sk[1], p);
        int asked = m.pendingPct;
        String st;
        int finalPct = 0;
        switch (action) {
            case "accept" -> {
                accept(m, asked, day, interval, p, 15);
                st = ST_ACCEPTED;
                finalPct = asked;
            }
            case "decline" -> st = decline(m, day, interval, p, roll, 1.0) ? ST_QUIT : ST_DECLINED;
            case "counter" -> {
                int c = counterPct(asked);
                // one roll decides both: the counter succeeds below its chance; above it, the rest of [chance, 1) maps onto the quit roll
                double ch = counterChance(charisma, p);
                if (roll < ch) {
                    accept(m, c, day, interval, p, 5);
                    st = ST_COUNTERED;
                    finalPct = c;
                } else {
                    double q = ch >= 1 ? 1 : (roll - ch) / (1 - ch);
                    st = decline(m, day, interval, p, q, 0.5) ? ST_QUIT : ST_COUNTER_REFUSED;
                }
            }
            default -> { return ""; }
        }
        closeMessages(server, z, rid, st, whoName, finalPct);
        if (st.equals(ST_QUIT)) quit(server, z, s);
        ShopZones.markDirty(server, z);
        ShopServer.syncZones(server);
        tell(server, z, Component.translatable("tcgshop.raise.chat." + st, s.name(), whoName, finalPct), st.equals(ST_QUIT));
        return st;
    }

    /** Marks every copy of that request (owner's and partners' inboxes) with its final state. */
    static void closeMessages(MinecraftServer server, ShopZones.Zone z, long rid, String st, String by, int finalPct) {
        if (rid == 0) return;
        List<UUID> people = managers(z);
        for (UUID u : z.partners.keySet()) if (!people.contains(u)) people.add(u); // partners suspended by the config too
        for (UUID u : people) {
            boolean any = false;
            for (PhoneMessages.Msg m : PhoneMessages.inbox(server, u)) {
                if (!KIND.equals(m.kind) || m.extra.getLong("rid") != rid || !m.extra.getString("st").isEmpty()) continue;
                m.extra.putString("st", st);
                if (!by.isEmpty()) m.extra.putString("by", by);
                if (finalPct > 0) m.extra.putInt("fin", finalPct);
                any = true;
            }
            if (any) PhoneMessages.changed(server, u);
        }
    }

    /**
     * 1.3 (C5): that employee leaves the shop for good (poached by Don Cobbledome, lategame.rivalry). false = nobody of
     * that role and name works there now.
     */
    public static boolean leave(MinecraftServer server, ShopZones.Zone z, String role, String name) {
        for (Staff s : staff(z)) {
            if (!s.role().equals(role) || !s.name().equals(name)) continue;
            quit(server, z, s);
            ShopServer.syncZones(server);
            return true;
        }
        return false;
    }

    /** That employee leaves the shop (repeated declines). */
    static void quit(MinecraftServer server, ShopZones.Zone z, Staff s) {
        ServerLevel world = levelOf(server, z);
        switch (s.role()) {
            case ROLE_CASHIER -> {
                for (int slot = 0; slot < 5; slot++) {
                    if (!z.hasCashier(slot) || !z.cashierNameOf(slot).equals(s.name())) continue;
                    boolean shifts = slot < 2 && z.extraCashiers > 0;
                    z.removeCashier(slot);
                    if (world != null) {
                        dev.tcgshop.entity.EmployeeEntity.removeFor(world, z, true, -1); // the others are respawned on their posts
                        if (shifts || z.cashierCount() > 0) if (ShopServer.onShift(world, z) && !z.closed && !z.dormant) ShopServer.spawnMissingCashiers(world, z);
                    }
                    break;
                }
            }
            case ROLE_GUARD -> {
                for (int slot = 0; slot < z.guardCount(); slot++) {
                    if (!z.guardNameOf(slot).equals(s.name())) continue;
                    z.removeGuard(slot);
                    if (world != null) {
                        dev.tcgshop.entity.EmployeeEntity.removeFor(world, z, false, slot);
                        dev.tcgshop.entity.EmployeeEntity.shiftGuardSlots(world, z, slot);
                    }
                    break;
                }
            }
            default -> {
                int i = z.janitors.indexOf(s.name());
                if (i >= 0) {
                    z.janitors.remove(i);
                    if (world != null) { // only that janitor leaves; the ones after it move down one slot (like guards)
                        dev.tcgshop.entity.JanitorEntity.removeFor(world, z, i);
                        dev.tcgshop.entity.JanitorEntity.shiftSlots(world, z, i);
                    }
                }
            }
        }
        z.staffMood.remove(s.key());
        ShopZones.markDirty(server, z);
    }

    private static void tell(MinecraftServer server, ShopZones.Zone z, Component c, boolean bad) {
        for (ServerPlayer p : ShopZones.onlineManagers(server, z)) p.displayClientMessage(c.copy().withStyle(bad ? ChatFormatting.RED : ChatFormatting.YELLOW), false);
    }

    @Nullable
    static ShopZones.Zone findZone(MinecraftServer server, UUID id) {
        for (ServerLevel w : server.getAllLevels()) {
            ShopZones.Zone z = ShopZones.get(w).byIdAny(id);
            if (z != null) return z;
        }
        return null;
    }

    @Nullable
    private static ServerLevel levelOf(MinecraftServer server, ShopZones.Zone z) {
        for (ServerLevel w : server.getAllLevels()) if (ShopZones.get(w).byIdAny(z.id) == z) return w;
        return null;
    }
}
