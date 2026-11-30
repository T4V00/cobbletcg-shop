package dev.tcgshop.lategame.labs;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.CollectorsConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3 item 8) Restoration lab: the player owns the Card Restorer (CobbleGrade app, «Restore» tab). With level L:
 * <ul>
 *   <li>fees x restorationLabFee x (1 - restorationLabLevelDiscount x (L - 1)) ({@link #fee}, GradingService.restore);</li>
 *   <li>time x (1 - restorationLabTimeCut x (L - 1)), at least restorationLabMinTime ({@link #ticks}, when the order is sent);</li>
 *   <li>a chance of min(restorationLabSecondRoll x L, restorationLabMaxSecondRoll) that a restored card is rolled a second
 *       time and keeps the better grade ({@link #secondRoll}, when the order is collected; never below the cracked grade);</li>
 *   <li>NPC restoration jobs every in-game day (LabKit): restorationLabNpcJobs x L x random, restorationLabNpcFee each,
 *       minus restorationLabUpkeep x L, into the lab's till.</li>
 * </ul>
 * Save: Empire.data(player, "restorelab") = LabKit fields + {jobs (NPC jobs done), own (own cards restored)}.
 */
public final class RestorationLab implements EmpireSystem {
    public static final String ID = "restorelab";

    private static CollectorsConfig c() {
        return CollectorsConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 32; }
    @Override public long defaultUnlockPrice() { return 600_000_000L; }
    @Override public String icon() { return "minecraft:brush"; }
    @Override public boolean enabled() { return c().restorationLabEnabled; }

    public static void register() {
        ServerEvents.TICK_END.register(s -> { if (s.getTickCount() % 200 == 83) tick(s); });
    }

    @Override
    public void onUnlock(ServerPlayer player) {
        CompoundTag d = Empire.data(player.getServer(), player.getUUID(), ID);
        d.putInt("lvl", 1);
        d.putLong("day", EmpireKit.today(player.getServer()));
        Empire.dirty(player.getServer());
    }

    // ---------------------------------------------------------------- bonuses (level 0 = no lab)

    public static double feeMult(int lvl) {
        if (lvl <= 0) return 1;
        return Math.max(0, c().restorationLabFee * (1 - c().restorationLabLevelDiscount * (lvl - 1)));
    }

    public static double timeMult(int lvl) {
        if (lvl <= 0) return 1;
        return Math.max(c().restorationLabMinTime, 1 - c().restorationLabTimeCut * (lvl - 1));
    }

    public static double secondChance(int lvl) {
        if (lvl <= 0) return 0;
        return Math.min(c().restorationLabMaxSecondRoll, c().restorationLabSecondRoll * lvl);
    }

    /** Lab level of that player (0 = not unlocked, or restorationLabEnabled is off). */
    public static int level(MinecraftServer server, UUID player) {
        if (!c().restorationLabEnabled || !Empire.unlocked(server, player, ID)) return 0;
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 1 : LabKit.level(d);
    }

    /** GradingService.restore: the order's total fee for that player. */
    public static long fee(ServerPlayer p, long fee) {
        int lvl = level(p.getServer(), p.getUUID());
        return lvl <= 0 ? fee : EmpireKit.mul(fee, feeMult(lvl));
    }

    /** GradingService.restore: the order's restoration time for that player. */
    public static long ticks(ServerPlayer p, long ticks) {
        int lvl = level(p.getServer(), p.getUUID());
        return lvl <= 0 ? ticks : Math.max(1, Math.round(ticks * timeMult(lvl)));
    }

    /**
     * GradingService.gradeOrder (restorations only): maybe rolls again and keeps the better result. crackedFrom keeps the
     * restorer's floor ("never below the cracked grade") for the second roll too.
     */
    public static int secondRoll(ServerPlayer p, ItemStack card, int crackedFrom, int g) {
        int lvl = level(p.getServer(), p.getUUID());
        if (lvl <= 0) return g;
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putLong("own", EmpireKit.sat(d.getLong("own"), 1));
        Empire.dirty(p.getServer());
        if (p.getRandom().nextDouble() >= secondChance(lvl)) return g;
        return Math.max(g, Grading.rollRestored(p.getRandom(), CardInfo.id(card), crackedFrom));
    }

    // ---------------------------------------------------------------- daily NPC jobs

    private static void tick(MinecraftServer server) {
        long today = EmpireKit.today(server), seed = server.overworld().getSeed();
        Empire.forEachUnlocked(server, ID, (uuid, d) -> {
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) return;
            Empire.dirty(server);
            for (int k = 0; k < days; k++) {
                long[] r = LabKit.runDay(d, c().restorationLabNpcJobs, c().restorationLabNpcFee, c().restorationLabUpkeep, 1.0, seed, uuid, today - days + 1 + k, 13);
                d.putLong("jobs", EmpireKit.sat(d.getLong("jobs"), r[0]));
            }
        });
    }

    @Override
    public long assetValue(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : LabKit.assetValue(d);
    }

    // ---------------------------------------------------------------- sync / actions

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        int lvl = LabKit.level(d);
        out.putInt("lvl", lvl);
        out.putInt("maxLvl", c().restorationLabMaxLevel);
        out.putLong("up", lvl >= c().restorationLabMaxLevel ? -1 : LabKit.upgradeCost(c().restorationLabUpgradeBase, c().restorationLabUpgradeGrowth, lvl));
        out.putDouble("feeMult", feeMult(lvl));
        out.putDouble("timeMult", timeMult(lvl));
        out.putDouble("second", secondChance(lvl));
        if (lvl < c().restorationLabMaxLevel) {
            out.putDouble("nFeeMult", feeMult(lvl + 1));
            out.putDouble("nTimeMult", timeMult(lvl + 1));
            out.putDouble("nSecond", secondChance(lvl + 1));
        }
        out.putLong("till", d.getLong("till"));
        out.putLong("cap", LabKit.tillCap(lvl, c().restorationLabNpcJobs, c().restorationLabNpcFee, c().restorationLabUpkeep, 1.0));
        out.putLong("exp", LabKit.expected(lvl, c().restorationLabNpcJobs, c().restorationLabNpcFee, c().restorationLabUpkeep, 1.0));
        out.putLong("jobsDay", (long) c().restorationLabNpcJobs * lvl);
        out.putLong("last", d.getLong("last"));
        out.putLong("earned", d.getLong("earned"));
        out.putLong("jobs", d.getLong("jobs"));
        out.putLong("own", d.getLong("own"));
        out.putInt("tillDays", c().labTillDays);
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer server = p.getServer();
        CompoundTag d = Empire.data(server, p.getUUID(), ID);
        int lvl = LabKit.level(d);
        String title = "tcgshop.empire.sys.restorelab.name";
        switch (a.getString("op")) {
            case "collect" -> {
                long till = d.getLong("till");
                if (till <= 0 || !EmpireKit.pay(p, till)) break;
                d.putLong("till", 0);
                PhoneApps.notice(p, "success", title, "tcgshop.lab.collected", PriceService.format(till));
                p.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.8f, 1.1f);
            }
            case "upgrade" -> {
                if (lvl >= c().restorationLabMaxLevel) break;
                long cost = LabKit.upgradeCost(c().restorationLabUpgradeBase, c().restorationLabUpgradeGrowth, lvl);
                if (a.getLong("seen") != cost) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(cost));
                    break;
                }
                if (!EmpireKit.charge(p, cost, title)) break;
                d.putInt("lvl", lvl + 1);
                d.putLong("inv", EmpireKit.sat(d.getLong("inv"), cost));
                PhoneApps.notice(p, "success", title, "tcgshop.lab.upgraded", lvl + 1);
                p.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7f, 1.3f);
            }
            default -> { return; }
        }
        Empire.dirty(server);
        Empire.send(p);
    }

    /** Client: this player's synced lab level bonuses, or null without the lab (see labs.client.LabClient). */
    @Nullable
    public static double[] clientMults(@Nullable CompoundTag data) {
        if (data == null || !data.contains("feeMult")) return null;
        return new double[]{data.getDouble("feeMult"), data.getDouble("timeMult"), data.getDouble("second")};
    }
}
