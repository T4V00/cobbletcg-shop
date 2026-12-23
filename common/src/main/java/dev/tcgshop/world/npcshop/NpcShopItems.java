package dev.tcgshop.world.npcshop;

import dev.tcgshop.TcgShop;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 1.9.0: the village card shops' items, registered when {@link #init()} loads the class (NpcShops.register):
 * "local_exclusive_pack" (use = open: 5 cards, odds by the stamped shop's archetype) and "loyalty_card" (stamps from
 * purchases in any village shop). Models and textures: tools/gen_npcshop_190_assets.py.
 */
public final class NpcShopItems {
    private NpcShopItems() {}

    public static final Item LOCAL_EXCLUSIVE_PACK = Registry.register(BuiltInRegistries.ITEM, id("local_exclusive_pack"),
            new LocalPackItem(new Item.Properties().stacksTo(16).rarity(Rarity.RARE)));
    public static final Item LOYALTY_CARD = Registry.register(BuiltInRegistries.ITEM, id("loyalty_card"),
            new LoyaltyCardItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON)));

    public static void init() {
        // class load = registration
    }

    /** Creative tab entries. */
    public static List<Item> items() {
        return List.of(LOCAL_EXCLUSIVE_PACK, LOYALTY_CARD);
    }

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    /** Local Exclusive Pack: right-click opens it. */
    public static class LocalPackItem extends Item {
        public LocalPackItem(Properties p) {
            super(p);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level world, Player player, InteractionHand hand) {
            ItemStack st = player.getItemInHand(hand);
            if (player instanceof ServerPlayer sp) ShopExclusives.openPack(sp, st);
            return InteractionResultHolder.sidedSuccess(st, world.isClientSide);
        }

        @Override
        public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable("tcgshop.lcs.pack.tip").withStyle(ChatFormatting.GRAY));
            if (ShopExclusives.stampOf(st) == null) tip.add(Component.translatable("tcgshop.lcs.pack.unstamped").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    /** Loyalty stamp card: shows its stamps. */
    public static class LoyaltyCardItem extends Item {
        public LoyaltyCardItem(Properties p) {
            super(p);
        }

        @Override
        public void appendHoverText(ItemStack st, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
            int max = NpcShopConfig.INSTANCE.loyaltyStamps;
            int n = Math.min(max, ShopExclusives.stamps(st));
            tip.add(Component.translatable("tcgshop.lcs.loyalty.tip", n, max).withStyle(ChatFormatting.AQUA));
            tip.add(Component.literal("●".repeat(n) + "○".repeat(Math.max(0, max - n))).withStyle(ChatFormatting.GOLD));
            tip.add(Component.translatable("tcgshop.lcs.loyalty.tip2").withStyle(ChatFormatting.GRAY));
        }
    }
}
