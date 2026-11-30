package dev.tcgshop.lategame.walloffame;

import com.mojang.serialization.MapCodec;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C3b item 44) Wall of Fame frame: a wall panel (FACING = where its front looks) with three velvet niches that only
 * accept Grade 10 slabs (grade 10.0, any grading brand). Only its owner (the player who placed it) puts slabs in
 * (right-click with the slab; the niche under the cursor, or the first free one) and takes them out (right-click with
 * an empty hand on a niche); anybody else sees who it belongs to. Only the owner (or a creative player) can break it;
 * its slabs then drop. Reputation: WallOfFame.repBonus (ShopLife).
 */
public class WallOfFameBlock extends BaseEntityBlock {
    public static final MapCodec<WallOfFameBlock> CODEC = simpleCodec(WallOfFameBlock::new);
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    private static final VoxelShape N = box(0, 1, 13, 16, 15, 16), S = box(0, 1, 0, 16, 15, 3), W = box(13, 1, 0, 16, 15, 16), E = box(0, 1, 0, 3, 15, 16);

    public WallOfFameBlock(Properties settings) {
        super(settings);
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> b) {
        b.add(FACING);
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction face = ctx.getClickedFace();
        return defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : ctx.getHorizontalDirection().getOpposite());
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new WallOfFameBlockEntity(pos, state);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext ctx) {
        return switch (state.getValue(FACING)) {
            case SOUTH -> S;
            case WEST -> W;
            case EAST -> E;
            default -> N;
        };
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        if (world instanceof ServerLevel && placer instanceof ServerPlayer sp && world.getBlockEntity(pos) instanceof WallOfFameBlockEntity be) {
            be.owner = sp.getUUID();
            be.ownerName = sp.getGameProfile().getName();
            be.changed();
            sp.displayClientMessage(Component.translatable("tcgshop.wall.placed").withStyle(ChatFormatting.GOLD), false);
        }
    }

    /** Niche under the hit point, 0-2 from the viewer's left. */
    static int slotAt(BlockState state, BlockPos pos, Vec3 hit) {
        double fx = hit.x - pos.getX(), fz = hit.z - pos.getZ();
        double u = switch (state.getValue(FACING)) {
            case SOUTH -> fx;
            case WEST -> fz;
            case EAST -> 1 - fz;
            default -> 1 - fx;
        };
        return Math.max(0, Math.min(WallOfFameBlockEntity.SLOTS - 1, (int) Math.floor(u * WallOfFameBlockEntity.SLOTS)));
    }

    private static boolean owns(Player p, WallOfFameBlockEntity be) {
        return be.owner == null || be.owner.equals(p.getUUID());
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!CardInfo.isCard(stack)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(world.getBlockEntity(pos) instanceof WallOfFameBlockEntity be)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return ItemInteractionResult.SUCCESS;
        if (!owns(sp, be)) {
            sp.displayClientMessage(Component.translatable("tcgshop.wall.not_owner", be.ownerName).withStyle(ChatFormatting.RED), true);
            return ItemInteractionResult.CONSUME;
        }
        if (Grading.grade(stack) < 100) {
            sp.displayClientMessage(Component.translatable("tcgshop.wall.only_tens").withStyle(ChatFormatting.RED), true);
            return ItemInteractionResult.CONSUME;
        }
        int slot = slotAt(state, pos, hit.getLocation());
        if (!be.slabs.get(slot).isEmpty()) {
            slot = -1;
            for (int i = 0; i < WallOfFameBlockEntity.SLOTS; i++) if (be.slabs.get(i).isEmpty()) { slot = i; break; }
        }
        if (slot < 0) {
            sp.displayClientMessage(Component.translatable("tcgshop.wall.full").withStyle(ChatFormatting.YELLOW), true);
            return ItemInteractionResult.CONSUME;
        }
        be.slabs.set(slot, stack.split(1));
        be.changed();
        sw.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 0.9f);
        sw.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1.2f);
        Vec3 c = pos.getCenter();
        sw.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.2, c.z, 14, 0.35, 0.3, 0.35, 0.02);
        ItemStack in = be.slabs.get(slot);
        sp.displayClientMessage(Component.translatable("tcgshop.wall.added", in.getHoverName(), be.count(), WallOfFameBlockEntity.SLOTS,
                PriceService.format(PriceService.priceCd(in))).withStyle(ChatFormatting.GOLD), true);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level world, BlockPos pos, Player player, BlockHitResult hit) {
        if (!(world.getBlockEntity(pos) instanceof WallOfFameBlockEntity be)) return InteractionResult.PASS;
        if (!(world instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (!owns(sp, be)) {
            sp.displayClientMessage(Component.translatable("tcgshop.wall.of", be.ownerName, be.count()).withStyle(ChatFormatting.GOLD), true);
            return InteractionResult.CONSUME;
        }
        int slot = slotAt(state, pos, hit.getLocation());
        ItemStack out = be.slabs.get(slot);
        if (out.isEmpty()) {
            sp.displayClientMessage(Component.translatable("tcgshop.wall.hint").withStyle(ChatFormatting.GRAY), true);
            return InteractionResult.CONSUME;
        }
        be.slabs.set(slot, ItemStack.EMPTY);
        be.changed();
        sp.getInventory().placeItemBackInInventory(out);
        sw.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f);
        return InteractionResult.CONSUME;
    }

    @Override
    protected float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        if (player.isCreative()) return super.getDestroyProgress(state, player, world, pos);
        if (world.getBlockEntity(pos) instanceof WallOfFameBlockEntity be && !owns(player, be)) return 0;
        return super.getDestroyProgress(state, player, world, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            if (world.getBlockEntity(pos) instanceof WallOfFameBlockEntity be) {
                for (int i = 0; i < WallOfFameBlockEntity.SLOTS; i++)
                    if (!be.slabs.get(i).isEmpty()) Containers.dropItemStack(world, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, be.slabs.get(i).copy());
            }
            if (world instanceof ServerLevel sw) WallOfFame.remove(sw, pos);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }
}
