package dev.tcgshop.world.tower;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.CardSales;
import dev.tcgshop.world.TrashLoot;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 1.9.0 (Phase 5): TCG Tower rewards. First clear of a floor: TowerConfig.floorRewards CD + one sealed pack
 * (advancement tower_floor_1 on the first floor). All five floors: advancement tower_conqueror and the
 * playmat:tower_conqueror cosmetic. The vault card: a SIR / hyper / gold star card worth prizeMinValue..prizeMaxValue,
 * seeded per tower; candidates are computed once per window and cached (one scan of the card registry).
 */
public final class TowerRewards {
    private TowerRewards() {}

    public static final String COSMETIC = "playmat:tower_conqueror";

    private record Cand(ResourceLocation id, long value) {}

    private static List<Cand> cands;
    private static long candMin = -1, candMax = -1;

    /** Pays the first clear of a floor. Returns what was given, for the chat line. */
    static void floorCleared(ServerPlayer p, int floor, boolean allNow) {
        TowerConfig c = TowerConfig.INSTANCE;
        long money = c.floorRewards[Math.max(0, Math.min(4, floor - 1))];
        List<Component> got = new ArrayList<>();
        if (money > 0 && CobbleDollarsBridge.add(p, money)) got.add(Component.literal(PriceService.format(money)).withStyle(ChatFormatting.GOLD));
        ItemStack pack = TrashLoot.randomPack(p.getRandom());
        if (!pack.isEmpty()) {
            got.add(pack.getHoverName().copy().withStyle(ChatFormatting.LIGHT_PURPLE));
            ItemStack give = pack.copy();
            if (!p.getInventory().add(give)) p.drop(give, false);
        }
        if (floor == 1) CardAdvancements.grant(p, "tower_floor_1");
        p.displayClientMessage(Component.translatable("tcgshop.tower.floor_cleared", floor).withStyle(ChatFormatting.GREEN), false);
        if (!got.isEmpty()) p.displayClientMessage(Component.translatable("tcgshop.tower.rewards", join(got)).withStyle(ChatFormatting.YELLOW), false);
        p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8f, 1.1f);
        if (allNow) {
            CardAdvancements.grant(p, "tower_conqueror");
            Cosmetics.grant(p, COSMETIC);
            p.displayClientMessage(Component.translatable("tcgshop.tower.conquered").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
        }
    }

    private static MutableComponent join(List<Component> l) {
        MutableComponent out = Component.empty();
        for (int i = 0; i < l.size(); i++) {
            if (i > 0) out.append(Component.literal(", ").withStyle(ChatFormatting.GRAY));
            out.append(l.get(i));
        }
        return out;
    }

    // ------------------------------------------------------------------ the vault card

    /** The vault card of a tower (deterministic for a seed while prices stay the same), or EMPTY when no card qualifies. */
    public static ItemStack rollPrize(long seed) {
        TowerConfig c = TowerConfig.INSTANCE;
        List<Cand> l = candidates(c.prizeMinValue, c.prizeMaxValue);
        if (l.isEmpty()) return ItemStack.EMPTY;
        RandomSource r = RandomSource.create(seed ^ 0x70E3_5A1DL);
        Cand pick = l.get(r.nextInt(l.size()));
        return new ItemStack(BuiltInRegistries.ITEM.get(pick.id()));
    }

    /** Chase rarities first; when none is priced in the window, any card in the window; then the dearest card under the cap. */
    static synchronized List<Cand> candidates(long min, long max) {
        if (cands != null && candMin == min && candMax == max) return cands;
        List<Cand> chase = new ArrayList<>(), any = new ArrayList<>();
        Cand best = null;
        long t0 = System.nanoTime();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
            if (!CardInfo.isCard(id)) continue;
            Rarity rar = Rarity.of(id);
            boolean isChase = rar == Rarity.GOLD_STAR || rar.family == Rarity.Family.SPECIAL_ILLUSTRATION_RARE || rar.family == Rarity.Family.HYPER_RARE;
            if (!isChase && !chase.isEmpty()) continue; // 1.9.0: once a chase card qualifies, skip pricing the rest
            long v = CardSales.unitValue(new ItemStack(BuiltInRegistries.ITEM.get(id)));
            if (v >= min && v <= max) (isChase ? chase : any).add(new Cand(id, v));
            else if (v <= max && (best == null || v > best.value())) best = new Cand(id, v);
        }
        List<Cand> out = !chase.isEmpty() ? chase : !any.isEmpty() ? any : best == null ? List.of() : List.of(best);
        TcgShop.LOGGER.info("[tower] vault card pool: {} cards ({} chase) in {} ms", out.size(), chase.size(), (System.nanoTime() - t0) / 1_000_000);
        cands = List.copyOf(out);
        candMin = min;
        candMax = max;
        return cands;
    }

    /** Server stop / reload: prices may change. */
    static synchronized void clearCache() {
        cands = null;
    }

    @Nullable
    static Long valueOf(ItemStack card) {
        return card.isEmpty() ? null : CardSales.unitValue(card);
    }
}
