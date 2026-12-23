package dev.tcgshop.cobblemon;

import dev.masterball.api.card.Rarity;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonHooks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): the starter promo. The first starter chosen (or, failing that, the first capture) gives ONE card of
 * that species, stamped CUSTOM_DATA "tcgshop_starter_promo" = species; once per player ever (MonProgress.promoGiven, set
 * before the card is given). Not noted as obtained/pulled. Nothing when no card of that species exists.
 */
public final class StarterPromo {
    private StarterPromo() {}

    public static final String KEY = "tcgshop_starter_promo";
    /** Promo picks stay affordable: cards above this market value are skipped when cheaper ones exist. */
    private static final long MAX_PROMO_CD = 25_000;

    static void onCapture(CobblemonHooks.Capture c) {
        if (!MonConfig.INSTANCE.starterPromo || c.player() == null) return;
        give(c.player(), c.species());
    }

    /** true when the promo was given now. */
    static boolean give(ServerPlayer p, String species) {
        MonProgress mp = MonProgress.get(p.getServer());
        MonProgress.Player pl = mp.of(p.getUUID());
        if (pl.promoGiven) return false;
        ItemStack card = pick(species, p.getRandom());
        if (card.isEmpty()) return false;
        pl.promoGiven = true;
        mp.setDirty();
        CompoundTag tag = new CompoundTag();
        tag.putString(KEY, MonProgress.norm(species));
        CustomData.update(DataComponents.CUSTOM_DATA, card, t -> t.merge(tag));
        p.getInventory().placeItemBackInInventory(card.copy());
        p.displayClientMessage(Component.translatable("tcgshop.mon.promo.got", card.getHoverName()).withStyle(ChatFormatting.GOLD), false);
        TcgShop.LOGGER.info("[mon] starter promo for {}: {}", p.getGameProfile().getName(), BuiltInRegistries.ITEM.getKey(card.getItem()));
        return true;
    }

    /** A holo-or-better card of the species under MAX_PROMO_CD if any, else the cheapest one; EMPTY if none. */
    static ItemStack pick(String species, RandomSource r) {
        List<Item> all = MonTrades.cardsOf(species);
        if (all.isEmpty()) return ItemStack.EMPTY;
        List<Item> nice = new ArrayList<>();
        Item cheapest = null;
        long best = Long.MAX_VALUE;
        for (Item it : all) {
            long pc = MonTrades.price(it);
            if (pc < best) { best = pc; cheapest = it; }
            Rarity ra = Rarity.of(BuiltInRegistries.ITEM.getKey(it));
            if (pc <= MAX_PROMO_CD && ra.rank >= Rarity.HOLO_RARE.rank && !ra.isPocket()) nice.add(it);
        }
        Item it = !nice.isEmpty() ? nice.get(r.nextInt(nice.size())) : cheapest;
        return it == null ? ItemStack.EMPTY : new ItemStack(it);
    }

    public static boolean isPromo(@Nullable ItemStack st) {
        if (st == null || st.isEmpty()) return false;
        CustomData d = st.get(DataComponents.CUSTOM_DATA);
        return d != null && d.contains(KEY);
    }
}
