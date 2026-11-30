package dev.tcgshop.lategame.labs;

import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.lategame.EmpireKit;
import java.util.Random;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/**
 * 1.3 (C3 items 7-8) business side shared by your grading company and the restoration lab: a level (1..max), upgrades
 * (base x growth^(L-1)), NPC jobs per in-game day per level, a daily upkeep per level and a till.
 * <p>
 * Saved in the system's Empire compound: {lvl, till, inv (money spent on upgrades), earned, last (last day's net), day}.
 * A day: jobs = jobsPerLevel x level x demand x random 0.85-1.15 (rounded); net = jobs x fee - upkeep x level; the till
 * takes it (never below 0, at most labTillDays days of the expected net, and it stops filling at the cap).
 */
final class LabKit {
    private LabKit() {}

    static CollectorsConfig c() {
        return CollectorsConfig.INSTANCE;
    }

    static int level(CompoundTag d) {
        return Math.max(1, d.getInt("lvl"));
    }

    static long upgradeCost(long base, double growth, int lvl) {
        return EmpireKit.mul(base, Math.pow(growth, Math.max(0, lvl - 1)));
    }

    /** Expected net of one day (no random swing). */
    static long expected(int lvl, int jobsPerLevel, long fee, long upkeep, double demand) {
        long jobs = Math.round((double) jobsPerLevel * lvl * demand);
        return EmpireKit.mul(fee, jobs) - EmpireKit.mul(upkeep, lvl);
    }

    static long tillCap(int lvl, int jobsPerLevel, long fee, long upkeep, double demand) {
        return EmpireKit.mul(Math.max(0, expected(lvl, jobsPerLevel, fee, upkeep, demand)), c().labTillDays);
    }

    /** One day of NPC jobs into the till; returns {jobs, net}. */
    static long[] runDay(CompoundTag d, int jobsPerLevel, long fee, long upkeep, double demand, long seed, UUID owner, long day, int salt) {
        int lvl = level(d);
        Random r = new Random(seed ^ owner.getMostSignificantBits() * 17 ^ day * 0x9E3779B97F4A7C15L ^ salt);
        long jobs = Math.max(0, Math.round(jobsPerLevel * lvl * demand * (0.85 + 0.3 * r.nextDouble())));
        long net = EmpireKit.mul(fee, jobs) - EmpireKit.mul(upkeep, lvl);
        long till = d.getLong("till"), cap = tillCap(lvl, jobsPerLevel, fee, upkeep, demand), before = till;
        if (net > 0) till = till >= cap ? till : Math.min(cap, EmpireKit.sat(till, net));
        else till = Math.max(0, till + net);
        d.putLong("till", till);
        d.putLong("last", net);
        if (till > before) d.putLong("earned", EmpireKit.sat(d.getLong("earned"), till - before));
        return new long[]{jobs, net};
    }

    /** Ranking capital of a lab: labAssetShare of the upgrade money + the till. */
    static long assetValue(CompoundTag d) {
        return EmpireKit.sat(EmpireKit.mul(d.getLong("inv"), c().labAssetShare), d.getLong("till"));
    }
}
