package dev.tcgshop.shop;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F5): the Pokémon Repeller block (model and textures: tools/gen_repeller_assets.py). The block only holds the
 * machine's saved state ({@link RepellerEntity}: placer, placing time, counters) and shows it (ACTIVE lights the coils and
 * animates the emitter orb; client-side particles while active; a click tells its status). All the logic (one per shop,
 * shooing / despawning wild Pokémon, blocking new spawns) lives in {@link PokemonRepeller}, driven by the server tick.
 */
public class PokemonRepellerBlock extends BaseEntityBlock {
    public static final MapCodec<PokemonRepellerBlock> CODEC = simpleCodec(PokemonRepellerBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    private static final VoxelShape SHAPE = Shapes.or(Block.box(1, 0, 1, 15, 3, 15), Block.box(3.5, 3, 3.5, 12.5, 11, 12.5),
            Block.box(4, 11, 4, 12, 16, 12));

    public PokemonRepellerBlock(Properties settings) {
        super(settings);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(ACTIVE, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FACING, ACTIVE); }

    @Override
    protected RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return SHAPE; }

    /** Faces the player who places it. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return defaultBlockState().setValue(FACING, ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new RepellerEntity(pos, state); }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world instanceof ServerLevel w && w.getBlockEntity(pos) instanceof RepellerEntity be) PokemonRepeller.placed(w, be, placer);
    }

    /** A click (empty hand or any item that does nothing here): its status, for anyone. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (world.getBlockEntity(pos) instanceof RepellerEntity be && player instanceof ServerPlayer sp) PokemonRepeller.status(sp, be);
        return InteractionResult.SUCCESS;
    }

    /** Working animation (client): purple sparks rising from the orb and a slow ring of portal particles. */
    @Override
    public void animateTick(BlockState state, Level world, BlockPos pos, RandomSource r) {
        if (!state.getValue(ACTIVE)) return;
        double x = pos.getX() + 0.5, y = pos.getY() + 0.85, z = pos.getZ() + 0.5;
        world.addParticle(ParticleTypes.WITCH, x + (r.nextDouble() - 0.5) * 0.35, y + r.nextDouble() * 0.2, z + (r.nextDouble() - 0.5) * 0.35, 0, 0.02, 0);
        if (r.nextInt(3) == 0) {
            double a = r.nextDouble() * Math.PI * 2;
            world.addParticle(ParticleTypes.PORTAL, x + Math.cos(a) * 0.6, y - 0.4, z + Math.sin(a) * 0.6, -Math.cos(a) * 0.3, 0.05, -Math.sin(a) * 0.3);
        }
    }

    // ------------------------------------------------------------------ block entity

    /** What the machine remembers (saved) plus its server-side working state (not saved). */
    public static class RepellerEntity extends BlockEntity {
        /** Who placed it (it only works in a shop this player owns or is a partner of). */
        @Nullable UUID owner;
        String ownerName = "";
        /** Wall-clock time it was placed (the oldest repeller of a shop is the one that works). */
        long placedAt;
        /** Wild Pokémon shooed out / despawned (or kept from spawning) by this machine (curiosity; saved). */
        int shooed, removed;

        // ---- server only, not saved: the last evaluated state, its shop and the protected area (zone + margin)
        transient int state = -1;
        @Nullable transient UUID zoneId;
        @Nullable transient AABB area;
        transient long lastEval;
        /** Wall-clock time until which a failed machine is left alone (0 = not backing off). */
        transient long retryAt;

        public RepellerEntity(BlockPos pos, BlockState state) { super(PokemonRepeller.BE, pos, state); }

        @Override
        public void setLevel(Level level) {
            super.setLevel(level);
            if (!level.isClientSide) PokemonRepeller.track(this);
        }

        @Override
        public void setRemoved() {
            super.setRemoved();
            if (level != null && !level.isClientSide) PokemonRepeller.untrack(this);
        }

        @Override
        public void clearRemoved() {
            super.clearRemoved();
            if (level != null && !level.isClientSide) PokemonRepeller.track(this);
        }

        @Override
        protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.saveAdditional(nbt, lookup);
            if (owner != null) nbt.putUUID("Owner", owner);
            nbt.putString("OwnerName", ownerName);
            nbt.putLong("PlacedAt", placedAt);
            nbt.putInt("Shooed", shooed);
            nbt.putInt("Removed", removed);
        }

        @Override
        protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
            super.loadAdditional(nbt, lookup);
            owner = nbt.hasUUID("Owner") ? nbt.getUUID("Owner") : null;
            ownerName = nbt.getString("OwnerName");
            placedAt = nbt.getLong("PlacedAt");
            shooed = Math.max(0, nbt.getInt("Shooed"));
            removed = Math.max(0, nbt.getInt("Removed"));
        }
    }

    // ------------------------------------------------------------------ item

    /** The item: placement is checked on the server (inside a shop you manage, one repeller per shop). */
    public static class RepellerItem extends BlockItem {
        public RepellerItem(Block block, Item.Properties settings) { super(block, settings); }

        @Override
        public InteractionResult place(BlockPlaceContext ctx) {
            if (ctx.getLevel() instanceof ServerLevel w && ctx.getPlayer() instanceof ServerPlayer sp) {
                Component why = PokemonRepeller.placeProblem(w, ctx.getClickedPos(), sp);
                if (why != null) {
                    sp.displayClientMessage(why, true);
                    return InteractionResult.FAIL;
                }
            }
            return super.place(ctx);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
            // no number: the margin is the server's config, not this client's
            tooltip.add(Component.translatable("block.tcgshop.pokemon_repeller.tip").withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.translatable("block.tcgshop.pokemon_repeller.tip2").withStyle(ChatFormatting.DARK_GRAY));
        }
    }
}
