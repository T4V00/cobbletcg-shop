package dev.tcgshop.lategame.vending;

import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 1.3 (C2 item 3) registration of the village vending machine ("vending_machine": block + item). Static registrations
 * run when {@link #init()} loads the class (LateGame.init). No loot table: the block gives its linked item back itself
 * (VendingMachineBlock.playerWillDestroy). Light: 6 at looks 0-1, 10 from neon up.
 */
public final class VendingBlocks {
    private VendingBlocks() {}

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "vending_machine");
    public static final VendingMachineBlock BLOCK;
    public static final VendingMachineItem ITEM;

    static {
        BLOCK = Registry.register(BuiltInRegistries.BLOCK, ID, new VendingMachineBlock(BlockBehaviour.Properties.of().mapColor(MapColor.METAL)
                .strength(3.5f, 1200f).sound(SoundType.METAL).noOcclusion().noLootTable().pushReaction(PushReaction.BLOCK)
                .lightLevel(s -> s.getValue(VendingMachineBlock.LOOKS) >= 2 ? 10 : 6)));
        ITEM = Registry.register(BuiltInRegistries.ITEM, ID, new VendingMachineItem(BLOCK, new Item.Properties().stacksTo(1).fireResistant()
                .rarity(net.minecraft.world.item.Rarity.EPIC)));
    }

    public static void init() {
        // class load = registration
    }
}
