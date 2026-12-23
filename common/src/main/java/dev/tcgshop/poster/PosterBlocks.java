package dev.tcgshop.poster;

import dev.tcgshop.TcgShop;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/**
 * 2.0.0 (Phase 6): poster registrations. Static registrations run when {@link #register()} loads the class
 * (TcgShop.init, after ShopLife): the {@code poster} block entity type (valid block: the existing
 * {@code TcgBlocks.POSTER}, which keeps its id, item and price; {@code DECOR_BE} still lists it for old saves) and the
 * item-less {@code poster_part} cell of 2x1..3x3 posters. {@link PosterServer#register()} adds the payloads.
 */
public final class PosterBlocks {
    private PosterBlocks() {}

    public static final BlockEntityType<PosterBlockEntity> BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id("poster"),
            BlockEntityType.Builder.of(PosterBlockEntity::new, TcgBlocks.POSTER).build(null));

    public static final PosterPartBlock PART = Registry.register(BuiltInRegistries.BLOCK, id("poster_part"), new PosterPartBlock(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOL).strength(0.5f).sound(SoundType.WOOL).noCollission().noOcclusion().noLootTable()
            .pushReaction(PushReaction.DESTROY)));

    static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    /** Class load = registration; then the payloads and events. */
    public static void register() {
        PosterServer.register();
    }
}
