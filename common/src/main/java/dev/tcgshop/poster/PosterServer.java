package dev.tcgshop.poster;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.TcgBlocks;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: poster server logic. Use (zone manager, or anyone outside shops, as before 2.0) sends {@code poster_open};
 * {@code poster_edit} is validated here (distance, block, permission, enums / sizes / names via
 * {@link PosterData#parseEdit}, free space and zone of every new cell) and applied on the server thread. Multiblock:
 * the master is the bottom cell on the viewer's left; {@code poster_part} cells grow to the viewer's right
 * ({@link #right}) and up, only into air (or the poster's own parts). Old saves: a pre-2.0 {@code DecorEntity} at a
 * poster becomes a {@link PosterBlockEntity} (pack art, same set) the first time the block ticks or is used.
 */
public final class PosterServer {
    private PosterServer() {}

    /** True while this class removes its own parts (no chain break of the master). Server thread only. */
    static boolean quiet;
    private static final Map<UUID, Long> LAST_EDIT = new HashMap<>();
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        Net.INSTANCE.s2c(PosterPayloads.Open.ID, PosterPayloads.Open.CODEC);
        Net.INSTANCE.c2s(PosterPayloads.Edit.ID, PosterPayloads.Edit.CODEC);
        Net.INSTANCE.receive(PosterPayloads.Edit.ID, (p, player) -> player.server.execute(() -> edit(player, p.data())));
        PlayerEvents.LEAVE.register(p -> LAST_EDIT.remove(p.getUUID()));
    }

    /** The viewer's right on a wall poster whose front faces {@code facing}. */
    public static Direction right(Direction facing) {
        return facing.getCounterClockWise();
    }

    /** Cell (dx to the right, dy up) of a poster whose master is {@code master}. */
    public static BlockPos cell(BlockPos master, Direction facing, int dx, int dy) {
        return master.relative(right(facing), dx).above(dy);
    }

    // ------------------------------------------------------------------ use / open

    public static boolean canEdit(ServerLevel level, BlockPos pos, Player player) {
        ShopZones.Zone z = ShopZones.get(level).at(pos);
        return z == null || z.canManage(player.getUUID());
    }

    /** Right-click on the master (or one of its parts): open the editor if allowed. Server side. */
    public static void use(Level level, BlockPos master, Player player) {
        if (!(level instanceof ServerLevel sw) || !(player instanceof ServerPlayer sp)) return;
        if (!canEdit(sw, master, player)) {
            sp.displayClientMessage(Component.translatable("tcgshop.poster.err.not_yours"), true);
            return;
        }
        PosterBlockEntity be = upgradeLegacy(sw, master);
        if (be == null || !Net.INSTANCE.canSend(sp, PosterPayloads.Open.ID)) return;
        CompoundTag d = new CompoundTag();
        d.putLong("pos", master.asLong());
        d.put("d", be.data.toTag());
        Net.INSTANCE.send(sp, new PosterPayloads.Open(d));
    }

    /**
     * The poster's block entity, upgrading an old {@code DecorEntity} (pre-2.0 save) to a {@link PosterBlockEntity}
     * showing the same pack art. Null when the block is not a poster.
     */
    @Nullable
    public static PosterBlockEntity upgradeLegacy(Level level, BlockPos pos) {
        BlockState st = level.getBlockState(pos);
        if (!st.is(TcgBlocks.POSTER)) return null;
        BlockEntity be = level.getBlockEntity(pos);
        if (be instanceof PosterBlockEntity p) return p;
        String set = be instanceof DecorBlocks.DecorEntity d ? d.set : PosterData.DEFAULT_SET;
        if (be != null) level.removeBlockEntity(pos);
        PosterBlockEntity p = new PosterBlockEntity(pos, st);
        p.data.kind = "pack";
        p.data.set = set == null || set.isEmpty() ? PosterData.DEFAULT_SET : set;
        level.setBlockEntity(p);
        p.sync();
        // clients that already have the chunk keep the old DecorEntity (the vanilla data packet is ignored on a type
        // mismatch): tell them to swap it (no screen opens)
        if (level instanceof ServerLevel sw) {
            CompoundTag d = new CompoundTag();
            d.putLong("pos", pos.asLong());
            d.put("d", p.data.toTag());
            d.putBoolean("refresh", true);
            for (ServerPlayer sp : sw.getChunkSource().chunkMap.getPlayers(new net.minecraft.world.level.ChunkPos(pos), false))
                if (Net.INSTANCE.canSend(sp, PosterPayloads.Open.ID)) Net.INSTANCE.send(sp, new PosterPayloads.Open(d));
        }
        return p;
    }

    // ------------------------------------------------------------------ edit

    static void edit(ServerPlayer player, CompoundTag in) {
        long now = player.serverLevel().getGameTime();
        Long last = LAST_EDIT.get(player.getUUID());
        if (last != null && now - last < 5) return; // 0.25 s between edits
        LAST_EDIT.put(player.getUUID(), now);
        BlockPos pos = BlockPos.of(in.getLong("pos"));
        ServerLevel level = player.serverLevel();
        if (!level.isLoaded(pos) || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 8 * 8) return;
        BlockState st = level.getBlockState(pos);
        if (!st.is(TcgBlocks.POSTER) || !(level.getBlockEntity(pos) instanceof PosterBlockEntity be)) return;
        if (!canEdit(level, pos, player)) {
            player.displayClientMessage(Component.translatable("tcgshop.poster.err.not_yours"), true);
            return;
        }
        String[] err = new String[1];
        PosterData next = PosterData.parseEdit(in.getCompound("d"), err);
        if (next == null) {
            player.displayClientMessage(Component.translatable("tcgshop.poster.err." + err[0]), true);
            return;
        }
        String problem = apply(level, pos, be, next, player);
        if (problem != null) {
            player.displayClientMessage(Component.translatable("tcgshop.poster.err." + problem), true);
            return;
        }
        level.playSound(null, pos, SoundEvents.PAINTING_PLACE, SoundSource.BLOCKS, 0.7f, 1.2f);
        player.displayClientMessage(Component.translatable("tcgshop.poster.saved"), true);
        CardAdvancements.grant(player, "poster_first");
    }

    /**
     * Applies a validated edit: resizes the multiblock (all new cells must be air or this poster's parts, and editable
     * by the player when one is given) and stores the data. Null = done, else a lang key suffix (nothing changed).
     */
    @Nullable
    public static String apply(ServerLevel level, BlockPos master, PosterBlockEntity be, PosterData next, @Nullable Player player) {
        BlockState st = level.getBlockState(master);
        if (!st.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return "invalid";
        Direction facing = st.getValue(BlockStateProperties.HORIZONTAL_FACING);
        int ow = be.data.w, oh = be.data.h;
        // 1) check every new cell first (nothing is placed when one fails)
        for (int dx = 0; dx < next.w; dx++)
            for (int dy = 0; dy < next.h; dy++) {
                if (dx == 0 && dy == 0) continue;
                BlockPos c = cell(master, facing, dx, dy);
                if (!level.isLoaded(c) || level.isOutsideBuildHeight(c)) return "no_space";
                BlockState cs = level.getBlockState(c);
                boolean own = isOwnPart(cs, c, master);
                if (!own && !cs.isAir()) return "no_space";
                if (!own && player != null && !canEdit(level, c, player)) return "not_yours";
            }
        // 2) remove the cells no longer used, then place the new ones
        quiet = true;
        try {
            for (int dx = 0; dx < ow; dx++)
                for (int dy = 0; dy < oh; dy++) {
                    if ((dx == 0 && dy == 0) || (dx < next.w && dy < next.h)) continue;
                    BlockPos c = cell(master, facing, dx, dy);
                    if (isOwnPart(level.getBlockState(c), c, master)) level.setBlock(c, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            for (int dx = 0; dx < next.w; dx++)
                for (int dy = 0; dy < next.h; dy++) {
                    if (dx == 0 && dy == 0) continue;
                    BlockPos c = cell(master, facing, dx, dy);
                    BlockState part = PosterBlocks.PART.defaultBlockState().setValue(PosterPartBlock.FACING, facing)
                            .setValue(PosterPartBlock.PX, dx).setValue(PosterPartBlock.PY, dy);
                    if (!level.getBlockState(c).equals(part)) level.setBlock(c, part, Block.UPDATE_ALL);
                }
        } finally {
            quiet = false;
        }
        CompoundTag t = next.toTag();
        be.data.load(t);
        be.sync();
        return null;
    }

    /** Is the block at {@code c} a part pointing back to {@code master}? */
    public static boolean isOwnPart(BlockState cs, BlockPos c, BlockPos master) {
        return cs.is(PosterBlocks.PART) && PosterPartBlock.master(c, cs).equals(master);
    }

    /** Does the poster at {@code master} (still) cover the part at {@code c}? */
    static boolean covers(Level level, BlockPos master, BlockPos c, BlockState cs) {
        if (!(level.getBlockEntity(master) instanceof PosterBlockEntity be)) return false;
        return cs.getValue(PosterPartBlock.PX) < be.data.w && cs.getValue(PosterPartBlock.PY) < be.data.h
                && level.getBlockState(master).getValue(BlockStateProperties.HORIZONTAL_FACING) == cs.getValue(PosterPartBlock.FACING);
    }

    /** The master was removed (broken, exploded, replaced): its parts go too. Call before the block entity is dropped. */
    public static void onMasterRemoved(Level level, BlockPos master, BlockState state) {
        if (level.isClientSide || !state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
        if (!(level.getBlockEntity(master) instanceof PosterBlockEntity be)) return;
        Direction facing = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        quiet = true;
        try {
            for (int dx = 0; dx < be.data.w; dx++)
                for (int dy = 0; dy < be.data.h; dy++) {
                    if (dx == 0 && dy == 0) continue;
                    BlockPos c = cell(master, facing, dx, dy);
                    if (isOwnPart(level.getBlockState(c), c, master)) level.setBlock(c, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
        } finally {
            quiet = false;
        }
    }

    /** Logs and ignores a failure of the legacy upgrade ticker (never crashes a chunk tick). */
    public static void upgradeLater(ServerLevel level, BlockPos pos) {
        level.getServer().execute(() -> {
            try {
                if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof DecorBlocks.DecorEntity) upgradeLegacy(level, pos);
            } catch (RuntimeException e) {
                TcgShop.LOGGER.warn("[posters] could not upgrade the old poster at {}", pos, e);
            }
        });
    }
}
