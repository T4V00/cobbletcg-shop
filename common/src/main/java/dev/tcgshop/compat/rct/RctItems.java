package dev.tcgshop.compat.rct;

import com.mojang.serialization.Codec;
import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.component.CustomModelData;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.2.0: the Gym Leader Card (tcgshop:gym_leader_card), one item for the 32 leaders. Components:
 * tcgshop:gym_leader = the trainer id; tcgshop:gym_leader_meta = {player, day, hard}; minecraft:custom_model_data =
 * the leader index 1..32 (models/item/gym_leader_card.json overrides -> models/item/leader_cards/&lt;id&gt;.json).
 * It is a trophy, not a masterball card: it never goes into binders, displays or the card economy.
 */
public final class RctItems {
    private RctItems() {}

    public static final DataComponentType<String> GYM_LEADER = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "gym_leader"),
            DataComponentType.<String>builder().persistent(Codec.STRING).networkSynchronized(ByteBufCodecs.STRING_UTF8).build());

    public static final DataComponentType<CompoundTag> GYM_LEADER_META = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "gym_leader_meta"),
            DataComponentType.<CompoundTag>builder().persistent(CompoundTag.CODEC).networkSynchronized(ByteBufCodecs.COMPOUND_TAG).build());

    public static final Item GYM_LEADER_CARD = Registry.register(BuiltInRegistries.ITEM,
            ResourceKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "gym_leader_card")),
            new GymLeaderCardItem(new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()));

    /** Forces the static registration above (called from TcgItems.init). */
    public static void init() {}

    /** A leader's card. player / day may be null / 0 (creative stacks): the tooltip then skips the "won by" line. */
    public static ItemStack card(RctGyms.Leader l, @Nullable String player, long day, boolean hard) {
        ItemStack st = new ItemStack(GYM_LEADER_CARD);
        st.set(GYM_LEADER, l.trainerId());
        st.set(DataComponents.CUSTOM_MODEL_DATA, new CustomModelData(l.index()));
        CompoundTag meta = new CompoundTag();
        if (player != null && !player.isEmpty()) meta.putString("player", player);
        if (day > 0) meta.putLong("day", day);
        meta.putBoolean("hard", hard);
        st.set(GYM_LEADER_META, meta);
        return st;
    }

    @Nullable
    public static RctGyms.Leader leaderOf(ItemStack st) {
        if (st == null || st.isEmpty() || !st.is(GYM_LEADER_CARD)) return null;
        return RctGyms.byId(st.get(GYM_LEADER));
    }

    /** Creative tab: the 32 leader cards in gym order. */
    public static List<ItemStack> creativeStacks() {
        List<ItemStack> out = new ArrayList<>();
        for (RctGyms.Leader l : RctGyms.leaders()) out.add(card(l, null, 0, true));
        return out;
    }
}
