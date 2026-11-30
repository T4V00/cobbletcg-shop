package dev.tcgshop.lategame.gangwar;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.Random;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C5 item 64) Gang wars against the thieves (Empire system "gangwar"). Once unlocked, the thieves who rob your
 * shops belong to a gang with a strength (0-100, starts at gangStartStrength): it grows by gangDailyGrowth a phone day
 * and gangGrowEscape per thief that escapes one of your shops with loot (whose market value, minus what theft insurance
 * already paid you, goes into the gang's stash), and shrinks by gangCaughtHit per thief caught (never below 1 that way:
 * only raids dismantle a gang). Thief arrivals at your shops are x
 * (gangThiefBase + gangThiefScale x strength / 100). Hire a private security company (patrol / task force / black ops,
 * gangBlockDays at a time, price max(base, Ranking capital x rate)); every day the best one with days left makes
 * gangRaids raids, each succeeding with chance power / (power + strength): - gangHit strength, gangRecover of the stash
 * paid back to you and gangBounty. A raid that brings it to 0 dismantles the gang: gangBossBounty plus the rest of the
 * stash, thief arrivals x gangBrokenThieves for gangBrokenDays days, then a new gang forms at gangRebuildStrength.
 * Save: Empire.data(player, "gangwar").
 */
public final class GangWars implements EmpireSystem {
    public static final String ID = "gangwar";
    public static final int COMPANIES = 3;

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 77; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "minecraft:iron_sword"; }
    @Override public boolean enabled() { return c().gangEnabled; }

    static long price(MinecraftServer s, UUID u, int i) {
        return CompeteHub.scaled(s, u, c().gangPriceBase[i], c().gangPriceRate[i]);
    }

    static long[] until(CompoundTag d) {
        long[] v = d.getLongArray("hired");
        return v.length == COMPANIES ? v : java.util.Arrays.copyOf(v, COMPANIES);
    }

    static int strength(CompoundTag d) {
        return d.contains("str") ? Math.max(0, Math.min(100, d.getInt("str"))) : c().gangStartStrength;
    }

    @Override
    public void onUnlock(ServerPlayer p) {
        CompoundTag d = Empire.data(p.getServer(), p.getUUID(), ID);
        d.putInt("v", 1);
        d.putInt("str", c().gangStartStrength);
        Empire.dirty(p.getServer());
    }

    // ---------------------------------------------------------------- hooks

    public static double thiefMult(MinecraftServer s, UUID owner) {
        if (!c().gangEnabled || !Empire.unlocked(s, owner, ID)) return 1;
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null) return 1;
        double m = c().gangThiefBase + c().gangThiefScale * strength(d) / 100.0;
        if (d.getLong("brokenUntil") > CompeteHub.now(s)) m *= c().gangBrokenThieves;
        return Math.max(0, m);
    }

    public static void onEscape(MinecraftServer s, UUID owner, long value) {
        if (!c().gangEnabled || !Empire.unlocked(s, owner, ID)) return;
        CompoundTag d = Empire.data(s, owner, ID);
        d.putLong("stash", EmpireKit.sat(d.getLong("stash"), Math.max(0, value)));
        d.putInt("str", Math.min(100, strength(d) + c().gangGrowEscape));
        Empire.dirty(s);
    }

    public static void onCaught(MinecraftServer s, UUID owner) {
        if (!c().gangEnabled || !Empire.unlocked(s, owner, ID)) return;
        CompoundTag d = Empire.data(s, owner, ID);
        d.putInt("str", Math.max(1, strength(d) - c().gangCaughtHit));
        d.putInt("caught", d.getInt("caught") + 1);
        Empire.dirty(s);
    }

    // ---------------------------------------------------------------- panel

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        UUID u = p.getUUID();
        CompoundTag d = Empire.data(s, u, ID);
        long now = CompeteHub.now(s);
        int str = strength(d);
        out.putInt("str", str);
        out.putLong("stash", d.getLong("stash"));
        out.putLong("now", now);
        out.putLong("brokenUntil", d.getLong("brokenUntil"));
        out.putInt("thieves", (int) Math.round(thiefMult(s, u) * 100));
        out.putLong("wallet", EmpireKit.wallet(p));
        long[] pr = new long[COMPANIES];
        for (int i = 0; i < COMPANIES; i++) pr[i] = price(s, u, i);
        out.putLongArray("price", pr);
        out.putLongArray("hired", until(d));
        out.putIntArray("raids", c().gangRaids.clone());
        out.putIntArray("power", c().gangPower.clone());
        long[] chance = new long[COMPANIES];
        for (int i = 0; i < COMPANIES; i++) chance[i] = Math.round(100.0 * c().gangPower[i] / (c().gangPower[i] + Math.max(1, str)));
        out.putLongArray("chance", chance);
        out.putIntArray("hit", c().gangHit.clone());
        long[] rec = new long[COMPANIES];
        for (int i = 0; i < COMPANIES; i++) rec[i] = Math.round(c().gangRecover[i] * 100);
        out.putLongArray("recover", rec);
        out.putLongArray("bounty", c().gangBounty.clone());
        out.putLong("boss", c().gangBossBounty);
        out.putInt("blockDays", c().gangBlockDays);
        out.putInt("raidsDone", d.getInt("raidsDone"));
        out.putInt("raidsWon", d.getInt("raidsWon"));
        out.putLong("recovered", d.getLong("recovered"));
        out.putInt("dismantled", d.getInt("dismantled"));
        out.putInt("caught", d.getInt("caught"));
        out.put("log", d.getList("log", Tag.TAG_COMPOUND).copy());
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!"hire".equals(a.getString("op"))) return;
        String title = "tcgshop.empire.sys.gangwar.name";
        if (!c().gangEnabled) { PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled"); return; }
        int i = a.getInt("i");
        if (i < 0 || i >= COMPANIES) return;
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long now = CompeteHub.now(s);
        long[] h = until(d);
        long end = ShopPeak.extend(now, h[i], c().gangBlockDays, c().gangMaxDays);
        if (end < 0) { PhoneApps.notice(p, "error", title, "tcgshop.rivalry.err.max", c().gangMaxDays); return; }
        long price = price(s, p.getUUID(), i);
        if (!ShopPeak.seen(p, a, price) || !EmpireKit.charge(p, price, title)) return;
        h[i] = end;
        d.putLongArray("hired", h);
        Empire.dirty(s);
        PhoneApps.notice(p, "success", title, "tcgshop.gang.hired", PhoneApps.KEY_ARG + "tcgshop.gang.co." + i, c().gangBlockDays);
        p.playNotifySound(SoundEvents.ARMOR_EQUIP_IRON.value(), SoundSource.PLAYERS, 1f, 1f);
        Empire.send(p);
    }

    // ---------------------------------------------------------------- daily raids

    public static void process(MinecraftServer s) {
        if (!c().gangEnabled) return;
        long today = EmpireKit.today(s), now = CompeteHub.now(s);
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            boolean first = !d.contains("day");
            int days = EmpireKit.daysToRun(d, today);
            if (days <= 0) {
                if (first) Empire.dirty(s);
                return;
            }
            Random r = new Random(s.overworld().getSeed() * 31 ^ today * 0xC2B2AE3D27D4EB4FL ^ u.getLeastSignificantBits());
            for (int k = 0; k < days; k++) day(s, u, d, r, now);
            Empire.dirty(s);
        });
    }

    private static void day(MinecraftServer s, UUID u, CompoundTag d, Random r, long now) {
        int str = Math.min(100, strength(d) + c().gangDailyGrowth);
        long[] h = until(d);
        int co = -1;
        for (int i = COMPANIES - 1; i >= 0; i--) if (h[i] > now) { co = i; break; }
        d.putInt("str", str);
        if (co < 0) return;
        int won = 0;
        long paid = 0;
        String title = "tcgshop.empire.sys.gangwar.name";
        for (int k = 0; k < c().gangRaids[co]; k++) {
            d.putInt("raidsDone", d.getInt("raidsDone") + 1);
            if (r.nextDouble() >= c().gangPower[co] / (double) (c().gangPower[co] + Math.max(1, str))) continue;
            won++;
            d.putInt("raidsWon", d.getInt("raidsWon") + 1);
            long stash = d.getLong("stash");
            long back = EmpireKit.mul(stash, c().gangRecover[co]);
            d.putLong("stash", stash - back);
            paid = EmpireKit.sat(paid, EmpireKit.sat(back, c().gangBounty[co]));
            d.putLong("recovered", EmpireKit.sat(d.getLong("recovered"), back));
            str = Math.max(0, str - c().gangHit[co]);
            d.putInt("str", str);
            if (str <= 0) { // dismantled
                long rest = d.getLong("stash");
                long boss = EmpireKit.sat(c().gangBossBounty, rest);
                d.putLong("recovered", EmpireKit.sat(d.getLong("recovered"), rest));
                d.putLong("stash", 0);
                d.putInt("str", c().gangRebuildStrength);
                d.putLong("brokenUntil", now + (long) c().gangBrokenDays * ShopPeak.DAY);
                d.putInt("dismantled", d.getInt("dismantled") + 1);
                log(s, d, "down", boss);
                CompeteHub.payout(s, u, boss, title, "tcgshop.gang.dismantled", PriceService.format(boss), c().gangBrokenDays);
                ServerPlayer sp = s.getPlayerList().getPlayer(u);
                EmpireKit.broadcast(s, Component.translatable("tcgshop.gang.announce", sp != null ? sp.getDisplayName() : Component.literal("?"))
                        .withStyle(ChatFormatting.DARK_AQUA));
                TcgShop.LOGGER.info("[gangwar] {} dismantled a thieves' gang", u);
                break;
            }
        }
        if (won > 0 || c().gangRaids[co] > 0) log(s, d, won > 0 ? "raid_ok" : "raid_fail", paid);
        if (paid > 0)
            CompeteHub.payout(s, u, paid, title, "tcgshop.gang.raids", PhoneApps.KEY_ARG + "tcgshop.gang.co." + co, won, c().gangRaids[co], PriceService.format(paid), d.getInt("str"));
        else if (c().gangRaids[co] > 0 && d.getInt("str") > 0)
            CompeteHub.tell(s, u, "info", title, "tcgshop.gang.raids_none", PhoneApps.KEY_ARG + "tcgshop.gang.co." + co, c().gangRaids[co], d.getInt("str"));
    }

    private static void log(MinecraftServer s, CompoundTag d, String key, long amount) {
        ListTag l = d.getList("log", Tag.TAG_COMPOUND);
        CompoundTag e = new CompoundTag();
        e.putString("k", key);
        e.putLong("day", EmpireKit.today(s));
        e.putLong("a", amount);
        l.add(0, e);
        while (l.size() > 8) l.remove(l.size() - 1);
        d.put("log", l);
    }
}
