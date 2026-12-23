package dev.tcgshop.shop.sealed;

import dev.masterball.api.card.CardCatalog;
import dev.tcgshop.TcgShop;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.Level;

/**
 * 1.7.0 (Phase 3, "a box of every set"): the Collector's Vault (one booster box of every set that had one, else that
 * set's top real product) and the Pack Vault (one sealed pack of every set, Pocket included). Priced by the economy
 * (PriceService.vaultCd) from {@link #contents}. 1.7.0: opening one gives what fits in the inventory; the rest stays in
 * the vault (DataComponents.CONTAINER) for the next right-click, and such an opened vault is no longer a product.
 */
public final class Vaults {
    private Vaults() {}

    /** Collector's Vault fallback order for sets without a booster box. */
    public static final SealedKind[] TOP_ORDER = {SealedKind.ETB, SealedKind.UPC, SealedKind.PREMIUM_COLLECTION, SealedKind.SPC,
            SealedKind.COLLECTION, SealedKind.BOOSTER_BUNDLE, SealedKind.TIN};

    public static final Item COLLECTORS_VAULT = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "collectors_vault"),
            new VaultItem(true, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC).fireResistant()));
    public static final Item PACK_VAULT = Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "pack_vault"),
            new VaultItem(false, new Item.Properties().stacksTo(1).rarity(Rarity.RARE).fireResistant()));

    static void init() {}

    /**
     * Contents of a vault, in catalog display order. collectors: per obtainable set a booster box if sold and its
     * trend-free price is at most PriceService.VAULT_ITEM_CAP_USD, else the first sold kind of {@link #TOP_ORDER} under
     * that cap; sets with neither are skipped (Pocket never has any). 1.7.0: trend-free prices, so the contents only
     * change with a price revision, and nothing above the cap goes in (the vault's price is its contents, uncapped).
     * Pack vault: one sealed pack of every obtainable set with a pack item, Pocket included.
     */
    public static List<ItemStack> contents(boolean collectors) {
        List<ItemStack> out = new ArrayList<>();
        for (CardCatalog.SetInfo s : CardCatalog.setsInDisplayOrder()) {
            String set = s.id();
            if (!CardCatalog.isObtainable(set) || dev.masterball.api.migrate.RemovedItems.isRemovedSet(set)) continue;
            if (!collectors) {
                Item pack = BoosterBox.sealedFor(set);
                if (pack != null) out.add(new ItemStack(pack));
                continue;
            }
            if (SealedProducts.boxSold(set) && PriceService.sealedUsd(set, PriceService.Sealed.BOX) <= PriceService.VAULT_ITEM_CAP_USD) {
                out.add(BoosterBox.of(set));
                continue;
            }
            for (SealedKind k : TOP_ORDER) {
                if (SealedProducts.sold(k, set) && PriceService.sealedUsd(set, k) <= PriceService.VAULT_ITEM_CAP_USD) {
                    out.add(SealedProducts.of(k, set));
                    break;
                }
            }
        }
        return out;
    }

    /** 1.7.0: an opened vault still holding what did not fit (not a product: no price, not sellable). */
    public static boolean isOpened(ItemStack st) {
        return st.has(DataComponents.CONTAINER);
    }

    /** 1.7.0: items (summed counts) left in an opened vault; 0 for a full one. */
    public static int itemsLeft(ItemStack st) {
        ItemContainerContents c = st.get(DataComponents.CONTAINER);
        return c == null ? 0 : c.nonEmptyStream().mapToInt(ItemStack::getCount).sum();
    }

    /**
     * 1.7.0: gives what fits in the player's inventory (a new vault: its contents; an opened one: what it still holds);
     * the rest is kept in the vault, which is consumed once empty.
     */
    static void open(ServerPlayer p, ItemStack vault, boolean collectors) {
        ItemContainerContents stored = vault.get(DataComponents.CONTAINER);
        boolean first = stored == null;
        List<ItemStack> todo = new ArrayList<>();
        if (first) todo.addAll(contents(collectors));
        else for (ItemStack st : stored.nonEmptyItemsCopy()) todo.add(st);
        if (todo.isEmpty()) {
            if (first) p.displayClientMessage(Component.translatable("tcgshop.sealed.cannot_open").withStyle(ChatFormatting.RED), true);
            else vault.consume(1, p); // an opened vault with nothing left
            return;
        }
        List<ItemStack> left = new ArrayList<>();
        int given = 0, leftCount = 0;
        for (ItemStack st : todo) {
            ItemStack c = st.copy();
            int before = c.getCount();
            p.getInventory().add(c); // shrinks c by what fit
            given += before - c.getCount();
            if (!c.isEmpty()) {
                left.add(c);
                leftCount += c.getCount();
            }
        }
        if (given == 0) {
            p.displayClientMessage(Component.translatable("tcgshop.vault.full").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (left.isEmpty()) {
            vault.consume(1, p);
            if (!first) vault.remove(DataComponents.CONTAINER); // creative: the vault is not consumed, make it a full one again
        } else {
            // ItemContainerContents holds at most 256 slots (a vault has ~221 entries at most): drop any excess
            while (left.size() > 256) p.getInventory().placeItemBackInInventory(left.remove(left.size() - 1));
            vault.set(DataComponents.CONTAINER, ItemContainerContents.fromItems(left));
        }
        if (first) {
            p.displayClientMessage(Component.translatable(collectors ? "tcgshop.vault.collectors.opened" : "tcgshop.vault.pack.opened", todo.size())
                    .withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD), false);
            p.level().playSound(null, p.blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.PLAYERS, 1f, 0.6f);
            p.level().playSound(null, p.blockPosition(), TcgSounds.PACK_OPEN, SoundSource.PLAYERS, 1f, 0.7f);
            p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.7f, 1.2f);
            TcgShop.LOGGER.info("[vault] {} opened a {} ({} items)", p.getGameProfile().getName(), collectors ? "collector's vault" : "pack vault", todo.size());
        } else {
            p.level().playSound(null, p.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.6f, 1f);
        }
        if (!left.isEmpty())
            p.displayClientMessage(Component.translatable("tcgshop.vault.partial", leftCount).withStyle(ChatFormatting.YELLOW), false);
    }

    /** 1.7.0: a vault item (right-click opens it). */
    public static class VaultItem extends Item {
        public final boolean collectors;

        public VaultItem(boolean collectors, Properties settings) {
            super(settings);
            this.collectors = collectors;
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
            tip.add(Component.translatable(collectors ? "tcgshop.vault.collectors.tip" : "tcgshop.vault.pack.tip").withStyle(ChatFormatting.GRAY));
            int left = itemsLeft(stack);
            if (isOpened(stack)) tip.add(Component.translatable("tcgshop.vault.tip.left", left).withStyle(ChatFormatting.YELLOW));
            tip.add(Component.translatable("tcgshop.vault.tip.open").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
            ItemStack st = user.getItemInHand(hand);
            if (!world.isClientSide && user instanceof ServerPlayer sp) open(sp, st, collectors);
            return InteractionResultHolder.sidedSuccess(st, world.isClientSide);
        }
    }
}
