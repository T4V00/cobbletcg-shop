package dev.tcgshop.lategame.highroller;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.LifeConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.life.LifeBlocks;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C6 item 28) the high-roller room (Empire system "highroller"): High-roller table blocks (bought here) make a
 * casino room; within highRollerRange blocks of a placed table the panel plays
 * <ul>
 *   <li><b>Baccarat</b> (punto banco): real drawing rules with cards from an endless 8-deck shoe (every rank equally
 *       likely). Player pays 1:1, banker 1:1 minus baccaratCommission, tie baccaratTiePays:1; player and banker bets
 *       are returned on a tie;</li>
 *   <li><b>Sic Bo big / small</b>: three dice, small = 4-10, big = 11-17, any triple loses; pays 1:1 (house edge
 *       2.78%).</li>
 * </ul>
 * Bets must be one of the highRollerStakes amounts (checked by the server) and at most highRollerMaxBet. The stake is
 * taken first; what is lost counts as a cost of your shops (Ranking profit). The lottery (Lottery) is sold from the same panel. Save:
 * Empire.data(player, "highroller") = {v, wag (total wagered), net (won - lost), last: {g, ...}}.
 */
public final class HighRoller implements EmpireSystem {
    public static final String ID = "highroller";
    static final String TITLE = "tcgshop.empire.sys.highroller.name";

    private static LifeConfig c() {
        return LifeConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 85; }
    @Override public long defaultUnlockPrice() { return 1_000_000_000L; }
    @Override public String icon() { return "tcgshop:high_roller_table"; }
    @Override public boolean enabled() { return c().highRollerEnabled || c().lotteryEnabled; }

    /** Is a High-roller table within range of the player? */
    static boolean nearTable(ServerPlayer p) {
        ServerLevel w = p.serverLevel();
        int r = c().highRollerRange;
        BlockPos at = p.blockPosition();
        for (BlockPos q : BlockPos.betweenClosed(at.offset(-r, -3, -r), at.offset(r, 3, r)))
            if (w.getBlockState(q).is(LifeBlocks.HIGH_ROLLER_TABLE)) return true;
        return false;
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        out.putBoolean("on", c().highRollerEnabled);
        out.putBoolean("near", nearTable(p));
        out.putLongArray("stakes", c().highRollerStakes.clone());
        out.putLong("maxBet", c().highRollerMaxBet);
        out.putLong("tablePrice", c().highRollerTablePrice);
        out.putInt("range", c().highRollerRange);
        out.putLong("comm", Math.round(c().baccaratCommission * 100));
        out.putInt("tie", c().baccaratTiePays);
        out.putLong("wag", d.getLong("wag"));
        out.putLong("net", d.getLong("net"));
        if (d.contains("last")) out.put("last", d.getCompound("last").copy());
        out.putLong("wallet", EmpireKit.wallet(p));
        Lottery.write(s, p.getUUID(), out);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        MinecraftServer s = p.getServer();
        CompoundTag d = Empire.data(s, p.getUUID(), ID);
        d.putInt("v", 1);
        String op = a.getString("op");
        switch (op) {
            case "table" -> {
                long price = c().highRollerTablePrice;
                if (!c().highRollerEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                if (a.getLong("seen") != price) {
                    PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(price));
                    break;
                }
                if (!EmpireKit.charge(p, price, TITLE)) return;
                p.getInventory().placeItemBackInInventory(new ItemStack(LifeBlocks.HIGH_ROLLER_TABLE_ITEM));
                PhoneApps.notice(p, "success", TITLE, "tcgshop.highroller.table_bought", PriceService.format(price));
            }
            case "bac", "sicbo" -> {
                if (!c().highRollerEnabled) { PhoneApps.notice(p, "error", TITLE, "tcgshop.cards.err.disabled"); break; }
                long bet = a.getLong("bet");
                int side = a.getInt("side");
                boolean stake = false;
                for (long v : c().highRollerStakes) stake |= v == bet;
                if (bet <= 0 || !stake || side < 0 || side > (op.equals("bac") ? 2 : 1)) return;
                if (bet > c().highRollerMaxBet) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.highroller.err.max", PriceService.format(c().highRollerMaxBet));
                    break;
                }
                if (!nearTable(p)) {
                    PhoneApps.notice(p, "error", TITLE, "tcgshop.highroller.err.table", c().highRollerRange);
                    break;
                }
                if (!EmpireKit.hold(p, bet, TITLE)) return;
                CompoundTag last = new CompoundTag();
                long back = op.equals("bac") ? baccarat(p.getRandom(), side, bet, last) : sicBo(p.getRandom(), side, bet, last);
                last.putLong("bet", bet);
                last.putInt("side", side);
                last.putLong("back", back);
                d.put("last", last);
                d.putLong("wag", EmpireKit.sat(d.getLong("wag"), bet));
                d.putLong("net", d.getLong("net") + back - bet);
                if (back > 0) EmpireKit.pay(p, back);
                if (back < bet) EmpireKit.addCost(s, p.getUUID(), bet - back);
                p.playNotifySound(back > bet ? SoundEvents.PLAYER_LEVELUP : back == bet ? SoundEvents.UI_BUTTON_CLICK.value() : SoundEvents.VILLAGER_NO,
                        SoundSource.PLAYERS, 0.7f, back > bet ? 1.5f : 1f);
                if (back >= 10 * bet && bet >= 1_000_000_000L)
                    TcgShop.LOGGER.info("[highroller] {} won {} on a bet of {}", p.getGameProfile().getName(), back, bet);
            }
            case "lot" -> {
                int n = a.getInt("n");
                if (n <= 0 || n > 1000) return;
                Lottery.buy(p, n, a.getLong("seen"));
            }
            default -> { return; }
        }
        Empire.dirty(s);
        Empire.send(p);
    }

    private static int card(RandomSource r) {
        int rank = 1 + r.nextInt(13);
        return rank;
    }

    private static int value(int rank) {
        return rank >= 10 ? 0 : rank;
    }

    /** One coup of punto banco; returns what is paid back (stake included). side 0 player, 1 banker, 2 tie. */
    static long baccarat(RandomSource r, int side, long bet, CompoundTag out) {
        int[] pc = {card(r), card(r), 0}, bc = {card(r), card(r), 0};
        int pt = (value(pc[0]) + value(pc[1])) % 10, bt = (value(bc[0]) + value(bc[1])) % 10;
        int pn = 2, bn = 2;
        if (pt < 8 && bt < 8) { // no natural
            int third = -1;
            if (pt <= 5) {
                pc[2] = card(r);
                pn = 3;
                third = value(pc[2]);
                pt = (pt + third) % 10;
            }
            boolean draw;
            if (third < 0) draw = bt <= 5;
            else draw = switch (bt) {
                case 0, 1, 2 -> true;
                case 3 -> third != 8;
                case 4 -> third >= 2 && third <= 7;
                case 5 -> third >= 4 && third <= 7;
                case 6 -> third == 6 || third == 7;
                default -> false;
            };
            if (draw) {
                bc[2] = card(r);
                bn = 3;
                bt = (bt + value(bc[2])) % 10;
            }
        }
        int res = pt > bt ? 0 : bt > pt ? 1 : 2;
        out.putInt("g", 0);
        out.putIntArray("pc", java.util.Arrays.copyOf(pc, pn));
        out.putIntArray("bc", java.util.Arrays.copyOf(bc, bn));
        out.putInt("pt", pt);
        out.putInt("bt", bt);
        out.putInt("res", res);
        if (res == 2) return side == 2 ? EmpireKit.sat(bet, EmpireKit.mul(bet, c().baccaratTiePays)) : bet;
        if (res != side) return 0;
        return side == 0 ? EmpireKit.sat(bet, bet) : EmpireKit.sat(bet, EmpireKit.mul(bet, 1 - c().baccaratCommission));
    }

    /** Sic Bo big / small; side 0 small, 1 big. */
    static long sicBo(RandomSource r, int side, long bet, CompoundTag out) {
        int[] dice = {1 + r.nextInt(6), 1 + r.nextInt(6), 1 + r.nextInt(6)};
        int sum = dice[0] + dice[1] + dice[2];
        boolean triple = dice[0] == dice[1] && dice[1] == dice[2];
        int res = triple ? 2 : sum <= 10 ? 0 : 1;
        out.putInt("g", 1);
        out.putIntArray("dice", dice);
        out.putInt("sum", sum);
        out.putInt("res", res);
        return res == side ? EmpireKit.sat(bet, bet) : 0;
    }
}
