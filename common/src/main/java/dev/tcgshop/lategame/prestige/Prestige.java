package dev.tcgshop.lategame.prestige;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireConfig;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.contracts.Contracts;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.franchise.Franchises;
import dev.tcgshop.lategame.nobility.NobleTitles;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 1.3 (C2 item 5) Prestige: sell your empire for a permanent bonus and a title. Needs an empire value (money invested in
 * franchises + signing fees of running contracts) of at least prestigeRequirement x prestigeGrowth^level and costs
 * prestigeFee x prestigeGrowth^level. Selling pays prestigeSaleShare of the franchises' invested money plus their tills,
 * then the fee is charged; every franchise and contract is gone. Vending machines, Don Cobbledome pieces, noble titles and
 * milestones stay. Each level adds prestigeIncomeBonus to all Empire income (EmpireKit.incomeMult) and gives the next
 * prestige rank title (tcgshop.prestige.rank.N, shown next to the noble title above the player's name).
 * Save: Empire.data(player, "prestige") = {lvl, days[]}.
 */
public final class Prestige implements EmpireSystem {
    public static final String ID = "prestige";
    /** Rank titles with their own name (levels above use the last one). */
    public static final int RANK_NAMES = 10;

    private static EmpireConfig c() {
        return EmpireConfig.INSTANCE;
    }

    @Override public String id() { return ID; }
    @Override public int order() { return 50; }
    @Override public long defaultUnlockPrice() { return 2_000_000_000L; }
    @Override public String icon() { return "minecraft:nether_star"; }
    @Override public boolean enabled() { return c().prestigeEnabled; }

    public static int level(MinecraftServer server, UUID player) {
        CompoundTag d = Empire.peekData(server, player, ID);
        return d == null ? 0 : Math.max(0, d.getInt("lvl"));
    }

    public static double incomeBonus(MinecraftServer server, UUID player) {
        return level(server, player) * c().prestigeIncomeBonus;
    }

    static long scaled(long base, int lvl) {
        return EmpireKit.mul(base, Math.pow(c().prestigeGrowth, lvl));
    }

    public static long requirement(int lvl) {
        return scaled(c().prestigeRequirement, lvl);
    }

    public static long fee(int lvl) {
        return scaled(c().prestigeFee, lvl);
    }

    /** What counts for the requirement: franchise investment + fees of running contracts. */
    public static long empireValue(MinecraftServer server, UUID player) {
        return EmpireKit.sat(Franchises.invested(server, player), Contracts.runningFees(server, player));
    }

    static long saleValue(MinecraftServer server, UUID player) {
        return EmpireKit.sat(EmpireKit.mul(Franchises.invested(server, player), c().prestigeSaleShare), Franchises.tills(server, player));
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer server = p.getServer();
        int lvl = level(server, p.getUUID());
        out.putInt("lvl", lvl);
        out.putInt("max", c().prestigeMaxLevel);
        out.putLong("value", empireValue(server, p.getUUID()));
        out.putLong("need", requirement(lvl));
        out.putLong("fee", fee(lvl));
        out.putLong("sale", saleValue(server, p.getUUID()));
        out.putDouble("bonus", c().prestigeIncomeBonus);
        out.putInt("franchises", Franchises.count(server, p.getUUID()));
        out.putInt("contracts", Contracts.count(server, p.getUUID()));
        out.putLong("wallet", EmpireKit.wallet(p));
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        if (!a.getString("op").equals("prestige")) return;
        MinecraftServer server = p.getServer();
        UUID id = p.getUUID();
        int lvl = level(server, id);
        if (lvl >= c().prestigeMaxLevel) { Empire.send(p); return; }
        long need = requirement(lvl), fee = fee(lvl), value = empireValue(server, id), sale = saleValue(server, id);
        if (a.getLong("seen") != fee) {
            PhoneApps.notice(p, "error", "tcgshop.empire.title", "tcgshop.empire.err.price_changed", PriceService.format(fee));
            Empire.send(p);
            return;
        }
        if (value < need) {
            PhoneApps.notice(p, "error", "tcgshop.empire.sys.prestige.name", "tcgshop.prestige.err.value", PriceService.format(need));
            Empire.send(p);
            return;
        }
        if (EmpireKit.wallet(p) + sale < fee) {
            PhoneApps.notice(p, "error", "tcgshop.empire.sys.prestige.name", "tcgshop.empire.err.money", PriceService.format(fee - sale));
            return;
        }
        if (!EmpireKit.pay(p, sale)) return;
        if (!EmpireKit.charge(p, fee, "tcgshop.empire.sys.prestige.name")) return; // cannot fail after the check above (wallet + sale >= fee)
        Franchises.clear(server, id);
        Contracts.clear(server, id);
        CompoundTag d = Empire.data(server, id, ID);
        d.putInt("lvl", lvl + 1);
        long[] days = java.util.Arrays.copyOf(d.getLongArray("days"), lvl + 1);
        days[lvl] = EmpireKit.today(server);
        d.putLongArray("days", days);
        Empire.dirty(server);
        Component rank = Component.translatable("tcgshop.prestige.rank." + Math.min(lvl + 1, RANK_NAMES));
        PhoneApps.notice(p, "success", "tcgshop.empire.sys.prestige.name", "tcgshop.prestige.done", lvl + 1,
                PhoneApps.KEY_ARG + "tcgshop.prestige.rank." + Math.min(lvl + 1, RANK_NAMES), PriceService.format(sale), PriceService.format(fee));
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
        TcgShop.LOGGER.info("[empire] {} reached prestige {} (sale {}, fee {})", p.getGameProfile().getName(), lvl + 1, sale, fee);
        if (c().announcePrestige)
            EmpireKit.broadcast(server, Component.translatable("tcgshop.prestige.announce", p.getDisplayName(), lvl + 1, rank)
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        NobleTitles.broadcast(p);
        Empire.send(p);
    }
}
