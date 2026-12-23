package dev.tcgshop.cobblemon;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.Cobblemon18Items;
import dev.tcgshop.compat.CobblemonHooks;
import dev.tcgshop.compat.CobblemonMonInfo;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.entity.MonTraderEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.trade.TradeMeter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 selftest "cobblemon_hooks": no crash when Cobblemon / its hooks are absent (every reflective entry point is
 * called and must fail soft), MonProgress caught set + NBT round trip, caught bonus math, lure chance per period (exact
 * formula + a 20,000-trial roll), trader fairness (random offers are always FAIR or refused, never unfair; value rises with
 * level / IVs / shiny / legendary), the Psychic grading reroll never lowers a grade and only touches marked
 * RandomSources, helper effects by type / ability, 1.8 items gated (empty below 1.8 or when disabled), the mon_trader
 * entity type and the three advancements.
 */
public final class CobblemonHooksSelfTest {
    private CobblemonHooksSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        absent(world, bad);
        progress(world, bad);
        bonus(bad);
        lures(bad);
        trader(bad);
        psychic(bad);
        helpers(bad);
        items18(bad);
        entity(world, base, bad);
        for (String a : List.of("mon_caught_bonus", "mon_helper", "mon_lure"))
            if (world.getServer().getAdvancements().get(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, a)) == null) bad.add("advancement " + a + " missing");
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] cobblemon_hooks FAIL: {}", b);
        return bad.isEmpty() ? "OK (cobblemon=" + CobblemonSpawn.available() + ", hooks=" + CobblemonHooks.active() + ", 1.8 items=" + Cobblemon18Items.available() + ")"
                : "FAIL " + bad.size() + " (first: " + bad.get(0) + ")";
    }

    /** Every reflective entry point with a fake player id / no Cobblemon: must not throw. */
    private static void absent(ServerLevel world, List<String> bad) {
        try {
            CobblemonHooks.register(); // idempotent
            CobblemonHooks.active();
            if (CobblemonMonInfo.party(null).size() != 0) bad.add("party(null) not empty");
            if (CobblemonMonInfo.info(null, UUID.randomUUID()) != null) bad.add("info(null) not null");
            CobblemonHooks.speciesId(new Object());
            ShopHelpers.guardSpots(world, null, world.random);
            CaughtBonus.mult(null, ItemStack.EMPTY);
            Cobblemon18Items.wholesalerGoods();
            Cobblemon18Items.prizePool(world.random, 3);
            MonTrades.cardsOf("pikachu");
        } catch (Throwable t) {
            bad.add("absent path threw " + t);
        }
    }

    private static void progress(ServerLevel world, List<String> bad) {
        if (!"mrmime".equals(MonProgress.norm("Mr. Mime")) || !"hooh".equals(MonProgress.norm("ho-oh")) || !"farfetchd".equals(MonProgress.norm("cobblemon:farfetch’d")))
            bad.add("norm() wrong");
        MonProgress mp = new MonProgress();
        UUID p = UUID.randomUUID();
        if (!mp.addCaught(p, "Pikachu") || mp.addCaught(p, "pikachu")) bad.add("addCaught new/dup wrong");
        MonProgress.Helper h = new MonProgress.Helper();
        h.owner = p;
        h.mon = UUID.randomUUID();
        h.zone = UUID.randomUUID();
        h.species = "abra";
        h.types.add("psychic");
        h.ability = "synchronize";
        mp.helpers.put(h.zone, h);
        mp.lures.put(h.zone, new long[]{5, 2});
        mp.of(p).promoGiven = true;
        CompoundTag nbt = mp.save(new CompoundTag(), world.registryAccess());
        MonProgress back = MonProgress.fromNbt(nbt, world.registryAccess());
        MonProgress.Player bp = back.peek(p);
        if (bp == null || !bp.caught.contains("pikachu") || !bp.promoGiven) bad.add("progress round trip (player)");
        MonProgress.Helper bh = back.helpers.get(h.zone);
        if (bh == null || !bh.hasType("psychic") || !bh.mon.equals(h.mon)) bad.add("progress round trip (helper)");
        long[] lu = back.lures.get(h.zone);
        if (lu == null || lu[0] != 5 || lu[1] != 2) bad.add("progress round trip (lures)");
        if (MonProgress.caught(world.getServer(), UUID.randomUUID(), "pikachu")) bad.add("unknown player has a caught species");
    }

    private static void bonus(List<String> bad) {
        if (Math.abs(CaughtBonus.multFor(true, 0.05) - 1.05) > 1e-9) bad.add("caught bonus 5% != 1.05");
        if (CaughtBonus.multFor(false, 0.05) != 1) bad.add("not caught must be x1");
        if (CaughtBonus.multFor(true, 7) != 2) bad.add("bonus not clamped to +100%");
        if (CaughtBonus.multFor(true, -1) != 1) bad.add("negative bonus not clamped");
        // the sale math: offer x mult, floored once by sellSlots
        long offer = 1_000;
        if ((long) Math.floor(offer * CaughtBonus.multFor(true, 0.05)) != 1_050) bad.add("sale with bonus != 1050");
    }

    private static void lures(List<String> bad) {
        double p = CardLures.periodChance(0.25, CardLures.PERIOD);
        double expect = 1 - Math.pow(0.75, CardLures.PERIOD / 72000.0);
        if (Math.abs(p - expect) > 1e-12) bad.add("lure period chance " + p);
        if (CardLures.periodChance(0, CardLures.PERIOD) != 0) bad.add("lure chance 0 must be 0");
        if (CardLures.periodChance(2, 72000) != 1) bad.add("lure chance >1/h over an hour must be 1");
        // over one hour (20 periods) the chance of at least one lure matches lureChancePerHour
        RandomSource r = RandomSource.create(42);
        int periods = 72000 / CardLures.PERIOD, hits = 0, trials = 20_000;
        for (int t = 0; t < trials; t++) {
            boolean any = false;
            for (int i = 0; i < periods && !any; i++) any = r.nextDouble() < p;
            if (any) hits++;
        }
        double rate = hits / (double) trials;
        if (Math.abs(rate - 0.25) > 0.02) bad.add("lure roll per hour " + rate + " (expected ~0.25)");
    }

    private static void trader(List<String> bad) {
        long v1 = MonTrades.valueWith(1500, 8, 6, 10, 90, false, false);
        if (MonTrades.valueWith(1500, 8, 6, 50, 90, false, false) <= v1) bad.add("value not rising with level");
        if (MonTrades.valueWith(1500, 8, 6, 10, 180, false, false) <= v1) bad.add("value not rising with IVs");
        if (MonTrades.valueWith(1500, 8, 6, 10, 90, true, false) != Math.round(1500 * (1 + 10 / 25.0) * (1 + 90 / 186.0) * 8)) bad.add("shiny mult");
        if (MonTrades.valueWith(1500, 8, 6, 10, 90, false, true) <= v1) bad.add("value not rising for legendary");
        RandomSource r = RandomSource.create(7);
        int fair = 0, refused = 0;
        for (int it = 0; it < 2_000; it++) {
            long value = 200 + r.nextInt(200_000);
            int n = 5 + r.nextInt(300);
            long[] prices = new long[n];
            for (int i = 0; i < n; i++) prices[i] = 1 + (long) Math.floor(Math.pow(r.nextDouble(), 3) * value * 1.05);
            List<Integer> picks = MonTrades.pickFair(value, prices, 5);
            if (picks.isEmpty()) { refused++; continue; }
            long sum = 0;
            java.util.Set<Integer> seen = new java.util.HashSet<>();
            for (int i : picks) {
                sum += prices[i];
                if (!seen.add(i)) bad.add("trader picked a card twice");
            }
            if (picks.size() > 5) bad.add("trader offered more than 5 cards");
            if (TradeMeter.verdict(value, sum, 0) != TradeMeter.Verdict.FAIR) { bad.add("unfair offer value=" + value + " sum=" + sum); break; }
            fair++;
        }
        if (fair < 1_000) bad.add("too few fair offers: " + fair + " fair, " + refused + " refused");
        if (!MonTrades.pickFair(0, new long[]{1, 2}, 5).isEmpty() || !MonTrades.pickFair(100, new long[0], 5).isEmpty()) bad.add("degenerate input not refused");
    }

    private static void psychic(List<String> bad) {
        ResourceLocation card = ResourceLocation.fromNamespaceAndPath("masterball", "sviolet/cards/sv1_001");
        RandomSource marked = RandomSource.create(1), plain = RandomSource.create(1);
        try {
            ShopHelpers.markPsychicForTest(marked, true);
            if (!ShopHelpers.psychicActive(marked) || ShopHelpers.psychicActive(plain)) bad.add("psychic identity map wrong");
            for (int i = 0; i < 2_000; i++) {
                int g = 10 + (i % 91);
                if (ShopHelpers.gradeRoll(marked, card, g) < g) { bad.add("psychic reroll lowered a grade"); break; }
                if (ShopHelpers.gradeRoll(plain, card, g) != g) { bad.add("unmarked RandomSource changed"); break; }
            }
            int g = Grading.roll(plain, card);
            if (g < 10 || g > 100) bad.add("Grading.roll out of range " + g);
        } finally {
            ShopHelpers.markPsychicForTest(marked, false);
        }
    }

    private static void helpers(List<String> bad) {
        if (!ShopHelpers.effectsOf(List.of("normal"), "pickup").equals(List.of("pickup"))) bad.add("pickup effect");
        if (!ShopHelpers.effectsOf(List.of("psychic", "fairy"), "trace").equals(List.of("psychic"))) bad.add("psychic effect");
        if (!ShopHelpers.effectsOf(List.of("dark"), "").equals(List.of("guard"))) bad.add("dark guard effect");
        if (!ShopHelpers.effectsOf(List.of("fighting", "psychic"), "pickup").equals(List.of("pickup", "psychic", "guard"))) bad.add("combined effects");
        if (!ShopHelpers.effectsOf(List.of("water"), "torrent").isEmpty()) bad.add("water should do nothing");
    }

    private static void items18(List<String> bad) {
        boolean ver18 = CobblemonSpawn.available() && BuiltInRegistries.ITEM.containsKey(ResourceLocation.fromNamespaceAndPath("cobblemon", "tm_machine"));
        boolean prev = MonConfig.INSTANCE.cobblemon18Items;
        try {
            MonConfig.INSTANCE.cobblemon18Items = false;
            if (Cobblemon18Items.available() || !Cobblemon18Items.wholesalerGoods().isEmpty() || !Cobblemon18Items.prizePool(RandomSource.create(1), 3).isEmpty())
                bad.add("1.8 items not gated by config");
            MonConfig.INSTANCE.cobblemon18Items = true;
            List<ItemStack> goods = Cobblemon18Items.wholesalerGoods();
            if (!ver18 && !goods.isEmpty()) bad.add("1.8 items offered below Cobblemon 1.8");
            if (ver18) {
                if (goods.isEmpty()) bad.add("1.8 items missing on Cobblemon 1.8");
                for (ItemStack st : goods) if (st.isEmpty()) bad.add("empty 1.8 good");
                if (Cobblemon18Items.prizePool(RandomSource.create(1), 3).size() != 3) bad.add("prize pool size");
            }
        } finally {
            MonConfig.INSTANCE.cobblemon18Items = prev;
        }
    }

    private static void entity(ServerLevel world, BlockPos base, List<String> bad) {
        MonTraderEntity e = TcgEntities.MON_TRADER.create(world);
        if (e == null) { bad.add("mon_trader not creatable"); return; }
        if (!e.roleKey().endsWith(".trader")) bad.add("mon_trader skin role");
        e.discard();
    }
}
