package dev.tcgshop.duel.quests;

import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 1.8.0 (Phase 4, item 18): customers who play an exhibition match at a shop's Play Table pay a small appearance fee
 * each into that shop's register. Called by PlayTables when an exhibition finishes (one hook line, owned by the AI agent).
 * At most DAILY_CAP paid exhibitions per shop and real day (in memory: a restart at worst allows a few more).
 */
public final class TableFees {
    private TableFees() {}

    /** 1.8.0: fee per customer before the shop tier bonus (+10 % per tier rank, Paper 0 ... Netherite 11). */
    public static long FEE = 150;
    public static int DAILY_CAP = 20;

    private static final Map<UUID, long[]> PAID = new HashMap<>(); // zone -> {real day, count}

    public static long fee(int tier, int customers) {
        return Math.round(FEE * (1 + 0.1 * Math.max(0, tier))) * Math.max(0, customers);
    }

    /** 1.8.0: an exhibition with that many customers finished at that table of that shop. Returns what was paid. */
    public static long exhibition(ServerLevel w, UUID zoneId, BlockPos table, int customers) {
        if (FEE <= 0 || customers <= 0) return 0;
        ShopZones zones = ShopZones.get(w);
        ShopZones.Zone z = zones.byId(zoneId);
        if (z == null || z.closed) return 0;
        long day = QuestDefs.today();
        long[] c = PAID.computeIfAbsent(zoneId, k -> new long[]{day, 0});
        if (c[0] != day) { c[0] = day; c[1] = 0; }
        if (c[1] >= DAILY_CAP) return 0;
        c[1]++;
        long fee = fee(z.tier, customers);
        z.balance += fee;
        z.revenue += fee;
        zones.setDirty();
        for (ServerPlayer o : ShopZones.onlineManagers(w.getServer(), z))
            if (o.level() == w && o.blockPosition().distSqr(table) < 96 * 96)
                o.displayClientMessage(Component.translatable("tcgshop.quests.table_fee", customers, PriceService.format(fee)).withStyle(ChatFormatting.GOLD), true);
        return fee;
    }
}
