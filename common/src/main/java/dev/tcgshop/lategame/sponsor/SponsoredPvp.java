package dev.tcgshop.lategame.sponsor;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.CompeteConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.compete.CompeteHub;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.PtcgDuels;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C5 item 21) Sponsored PvP (Empire system "sponsorpvp"):
 * <ul>
 *   <li><b>Stakes</b>: put one of CompeteConfig.sponsorStakes on your next player-vs-player match (League or friendly
 *       challenge; hooked tournament matches do not count). The money is held from the wallet. When the match ends and
 *       your opponent staked too, the smaller stake is matched: the winner gets both matched stakes minus
 *       sponsorHouseCut, each player gets back the unmatched part. Stakes cannot be placed or taken back while the
 *       player is in a match or in the League queue (and do not expire then). A draw / aborted match, a match without a matching
 *       stake, and a stake older than sponsorStakeHours are refunded.</li>
 *   <li><b>Prize pools</b>: fund one of sponsorPools. sponsorPoolFee is the organiser's fee; the rest becomes
 *       sponsorPrizes prizes, each paid to the winner of a League PvP match (anyone but you; PvP house bonus minimum
 *       length; at most sponsorPrizesPerWinner per winner) and announced. After sponsorPoolDays the rest is refunded.
 *       While it runs, your shops get sponsorRep reputation (factor "sponsor"). One pool per player.</li>
 * </ul>
 * Save: Empire.data(player, "sponsorpvp").
 */
public final class SponsoredPvp implements EmpireSystem {
    public static final String ID = "sponsorpvp";

    private static CompeteConfig c() {
        return CompeteConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 72; }
    @Override public long defaultUnlockPrice() { return 500_000_000L; }
    @Override public String icon() { return "minecraft:gold_ingot"; }
    @Override public boolean enabled() { return c().sponsorEnabled; }

    static boolean poolRunning(CompoundTag d, long now) {
        return d.getInt("left") > 0 && d.getLong("until") > now;
    }

    public static int repBonus(MinecraftServer s, UUID owner) {
        if (!c().sponsorEnabled) return 0;
        CompoundTag d = Empire.peekData(s, owner, ID);
        if (d == null || !poolRunning(d, CompeteHub.now(s))) return 0;
        return c().sponsorRep[Math.max(0, Math.min(c().sponsorRep.length - 1, d.getInt("size")))];
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long now = CompeteHub.now(s);
        out.putLong("now", now);
        out.putLong("wallet", EmpireKit.wallet(p));
        out.putLongArray("stakes", c().sponsorStakes.clone());
        out.putInt("cut", (int) Math.round(c().sponsorHouseCut * 100));
        out.putInt("stakeHours", c().sponsorStakeHours);
        out.putLong("stake", d.getLong("stake"));
        out.putLong("stakeUntil", d.getLong("stakeAt") + c().sponsorStakeHours * ShopPeak.HOUR);
        out.putLongArray("pools", c().sponsorPools.clone());
        out.putInt("fee", (int) Math.round(c().sponsorPoolFee * 100));
        out.putInt("prizes", c().sponsorPrizes);
        out.putInt("poolDays", c().sponsorPoolDays);
        out.putInt("perWinner", c().sponsorPrizesPerWinner);
        out.putIntArray("rep", c().sponsorRep.clone());
        boolean run = poolRunning(d, now);
        out.putBoolean("pool", run);
        if (run) {
            out.putInt("size", d.getInt("size"));
            out.putInt("left", d.getInt("left"));
            out.putLong("prize", d.getLong("prize"));
            out.putLong("until", d.getLong("until"));
        }
        out.putLong("won", d.getLong("won"));
        out.putLong("lost", d.getLong("lost"));
        out.putInt("paidPrizes", d.getInt("paidPrizes"));
        // pools running on the server (so players see what they can win)
        List<CompoundTag> others = new ArrayList<>();
        Empire.forEachUnlocked(s, ID, (u, od) -> {
            if (!poolRunning(od, now)) return;
            CompoundTag t = new CompoundTag();
            t.putString("n", od.getString("name"));
            t.putLong("prize", od.getLong("prize"));
            t.putInt("left", od.getInt("left"));
            t.putBoolean("me", u.equals(p.getUUID()));
            others.add(t);
        });
        net.minecraft.nbt.ListTag l = new net.minecraft.nbt.ListTag();
        l.addAll(others);
        out.put("running", l);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.sponsorpvp.name";
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        long now = CompeteHub.now(s);
        switch (a.getString("op")) {
            case "stake" -> {
                if (!c().sponsorEnabled) { PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled"); return; }
                int i = a.getInt("i");
                if (i < 0 || i >= c().sponsorStakes.length) return;
                if (d.getLong("stake") > 0) { PhoneApps.notice(p, "error", title, "tcgshop.sponsor.err.staked"); return; }
                if (PtcgDuels.busy(p.getUUID())) { PhoneApps.notice(p, "error", title, "tcgshop.sponsor.err.busy"); return; } // stakes lock while a match runs
                long amt = c().sponsorStakes[i];
                if (!ShopPeak.seen(p, a, amt) || !EmpireKit.hold(p, amt, title)) return;
                d.putLong("stake", amt);
                d.putLong("stakeAt", now);
                Empire.dirty(s);
                PhoneApps.notice(p, "success", title, "tcgshop.sponsor.staked", PriceService.format(amt), c().sponsorStakeHours);
                p.playNotifySound(SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 1f, 1f);
            }
            case "unstake" -> {
                long amt = d.getLong("stake");
                if (amt <= 0) return;
                if (PtcgDuels.busy(p.getUUID())) { PhoneApps.notice(p, "error", title, "tcgshop.sponsor.err.busy"); return; } // no way out of a running match
                d.putLong("stake", 0);
                Empire.dirty(s);
                CompeteHub.payout(s, p.getUUID(), amt, title, "tcgshop.sponsor.refunded", PriceService.format(amt));
            }
            case "fund" -> {
                if (!c().sponsorEnabled) { PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled"); return; }
                int i = a.getInt("i");
                if (i < 0 || i >= c().sponsorPools.length) return;
                if (poolRunning(d, now)) { PhoneApps.notice(p, "error", title, "tcgshop.sponsor.err.pool"); return; }
                long amt = c().sponsorPools[i];
                if (!ShopPeak.seen(p, a, amt) || !EmpireKit.hold(p, amt, title)) return;
                closePool(s, p.getUUID(), d); // what an ended pool still holds goes back first
                long fee = EmpireKit.mul(amt, c().sponsorPoolFee);
                EmpireKit.addCost(s, p.getUUID(), fee);
                long prize = (amt - fee) / c().sponsorPrizes;
                d.putInt("size", i);
                d.putLong("prize", prize);
                d.putInt("left", c().sponsorPrizes);
                d.putLong("until", now + (long) c().sponsorPoolDays * ShopPeak.DAY);
                d.putString("name", p.getGameProfile().getName());
                d.put("winners", new CompoundTag());
                long rest = amt - fee - prize * c().sponsorPrizes; // rounding leftover goes back at the end
                d.putLong("dust", rest);
                Empire.dirty(s);
                PhoneApps.notice(p, "success", title, "tcgshop.sponsor.funded", PriceService.format(amt), c().sponsorPrizes, PriceService.format(prize));
                EmpireKit.broadcast(s, Component.translatable("tcgshop.sponsor.announce_pool", p.getDisplayName(), c().sponsorPrizes, PriceService.format(prize))
                        .withStyle(ChatFormatting.GOLD));
                TcgShop.LOGGER.info("[sponsor] {} funded a pool of {} ({} prizes of {})", p.getGameProfile().getName(), amt, c().sponsorPrizes, prize);
            }
            default -> { return; }
        }
        Empire.send(p);
    }

    // ---------------------------------------------------------------- match ends

    public static void onMatch(PtcgDuels.MatchEnd e) {
        if (e.hooked() || e.ai()) return;
        MinecraftServer s = e.server();
        UUID a = e.players()[0], b = e.players()[1];
        if (a == null || b == null) return;
        stakes(s, e, a, b);
        if (e.ranked() && e.winnerSeat() >= 0 && e.turns() >= PtcgDuels.PVP_HOUSE_BONUS_MIN_TURNS && e.minutes() >= PtcgDuels.PVP_HOUSE_BONUS_MIN_MINUTES)
            prize(s, e.players()[e.winnerSeat()], e.names()[e.winnerSeat()]);
    }

    @Nullable
    private static CompoundTag stakeOf(MinecraftServer s, UUID u) {
        if (!Empire.unlocked(s, u, ID)) return null;
        CompoundTag d = Empire.data(s, u, ID);
        return d.getLong("stake") > 0 ? d : null;
    }

    private static void stakes(MinecraftServer s, PtcgDuels.MatchEnd e, UUID a, UUID b) {
        CompoundTag da = stakeOf(s, a), db = stakeOf(s, b);
        if (da == null && db == null) return;
        String title = "tcgshop.empire.sys.sponsorpvp.name";
        if (da == null || db == null || e.winnerSeat() < 0) { // nothing to match (or no winner): the stakes stay for the next match / go back
            CompoundTag only = da != null ? da : db;
            UUID who = da != null ? a : b;
            if (e.winnerSeat() < 0) {
                for (UUID u : new UUID[]{a, b}) {
                    CompoundTag d = u.equals(a) ? da : db;
                    if (d == null) continue;
                    long amt = d.getLong("stake");
                    d.putLong("stake", 0);
                    CompeteHub.payout(s, u, amt, title, "tcgshop.sponsor.void", PriceService.format(amt));
                }
            } else {
                long amt = only.getLong("stake");
                only.putLong("stake", 0);
                CompeteHub.payout(s, who, amt, title, "tcgshop.sponsor.unmatched", PriceService.format(amt));
            }
            Empire.dirty(s);
            return;
        }
        long sa = da.getLong("stake"), sb = db.getLong("stake"), m = Math.min(sa, sb);
        int ws = e.winnerSeat();
        UUID winner = ws == 0 ? a : b, loser = ws == 0 ? b : a;
        CompoundTag dw = ws == 0 ? da : db, dl = ws == 0 ? db : da;
        long sw = ws == 0 ? sa : sb, sl = ws == 0 ? sb : sa;
        long pot = EmpireKit.mul(EmpireKit.sat(m, m), 1 - c().sponsorHouseCut);
        da.putLong("stake", 0);
        db.putLong("stake", 0);
        dw.putLong("won", EmpireKit.sat(dw.getLong("won"), pot - m));
        dl.putLong("lost", EmpireKit.sat(dl.getLong("lost"), m));
        Empire.dirty(s);
        EmpireKit.addCost(s, loser, m);
        CompeteHub.payout(s, winner, EmpireKit.sat(sw - m, pot), title, "tcgshop.sponsor.won", PriceService.format(pot), e.names()[1 - ws]);
        CompeteHub.payout(s, loser, sl - m, title, "tcgshop.sponsor.lost", PriceService.format(m), e.names()[ws]);
        TcgShop.LOGGER.info("[sponsor] stake match {} beat {}: pot {} (matched {})", e.names()[ws], e.names()[1 - ws], pot, m);
    }

    /** Pays one prize of the oldest running pool (not the winner's own) to the winner of a League PvP match. */
    private static void prize(MinecraftServer s, UUID winner, String winnerName) {
        if (!c().sponsorEnabled) return;
        long now = CompeteHub.now(s);
        UUID[] best = {null};
        CompoundTag[] bd = {null};
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            if (u.equals(winner) || !poolRunning(d, now)) return;
            if (d.getCompound("winners").getInt(winner.toString()) >= c().sponsorPrizesPerWinner) return;
            if (bd[0] == null || d.getLong("until") < bd[0].getLong("until")) {
                best[0] = u;
                bd[0] = d;
            }
        });
        if (bd[0] == null) return;
        CompoundTag d = bd[0];
        long prize = d.getLong("prize");
        d.putInt("left", d.getInt("left") - 1);
        d.putInt("paidPrizes", d.getInt("paidPrizes") + 1);
        CompoundTag w = d.getCompound("winners");
        w.putInt(winner.toString(), w.getInt(winner.toString()) + 1);
        d.put("winners", w);
        Empire.dirty(s);
        EmpireKit.addCost(s, best[0], prize);
        String sponsor = d.getString("name");
        CompeteHub.payout(s, winner, prize, "tcgshop.empire.sys.sponsorpvp.name", "tcgshop.sponsor.prize_won", PriceService.format(prize), sponsor);
        EmpireKit.broadcast(s, Component.translatable("tcgshop.sponsor.announce_prize", winnerName, PriceService.format(prize), sponsor).withStyle(ChatFormatting.GOLD));
        CompeteHub.tell(s, best[0], "info", "tcgshop.empire.sys.sponsorpvp.name", "tcgshop.sponsor.prize_paid", winnerName, PriceService.format(prize), d.getInt("left"));
    }

    // ---------------------------------------------------------------- expiry

    public static void process(MinecraftServer s) {
        long now = CompeteHub.now(s);
        String title = "tcgshop.empire.sys.sponsorpvp.name";
        Empire.forEachUnlocked(s, ID, (u, d) -> {
            long stake = d.getLong("stake");
            if (stake > 0 && !PtcgDuels.busy(u) && d.getLong("stakeAt") + c().sponsorStakeHours * ShopPeak.HOUR <= now) {
                d.putLong("stake", 0);
                Empire.dirty(s);
                CompeteHub.payout(s, u, stake, title, "tcgshop.sponsor.expired", PriceService.format(stake));
            }
            if (d.contains("until") && d.getLong("until") <= now) closePool(s, u, d);
        });
    }

    /** Refunds what an ended pool still holds (prizes not won and the rounding rest). */
    private static void closePool(MinecraftServer s, UUID u, CompoundTag d) {
        if (d.getInt("left") <= 0 && d.getLong("dust") <= 0) return;
        long back = EmpireKit.sat(EmpireKit.mul(d.getLong("prize"), Math.max(0, d.getInt("left"))), Math.max(0, d.getLong("dust")));
        d.putInt("left", 0);
        d.putLong("dust", 0);
        Empire.dirty(s);
        CompeteHub.payout(s, u, back, "tcgshop.empire.sys.sponsorpvp.name", "tcgshop.sponsor.pool_over", PriceService.format(back));
    }
}
