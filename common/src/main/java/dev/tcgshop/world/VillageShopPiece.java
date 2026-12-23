package dev.tcgshop.world;

import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.design.StructureDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;

/**
 * 1.9.0 (Phase 5): the generic design piece (piece type tcgshop:design_piece) that builds a {@link StructureDesign} during
 * world generation: the village card shops, and the TCG Tower and TCG Gym shells.
 * <p>
 * It only places static blocks (no block entities except the one anchor): the "clear" cells become air, the static
 * blocks go in, the columns under the y = 0 layer are filled with the design's foundation block down to solid ground,
 * and {@code tcgshop:npc_shop_anchor} goes in the anchor cell with its block entity filled (folder, design, kind, facing,
 * seed). Displays, signs and NPCs come later from the anchor's handler (hydration on the first visit), so nothing
 * multi-block crosses a chunk border inside a WorldGenRegion. Each chunk only writes the cells inside its own box, so the
 * building comes out the same whatever order the chunks generate in. If another structure covers the footprint
 * ({@link VillageAdjacentPlacement#overlapsAnyStructure}) nothing is built at all.
 */
public class VillageShopPiece extends StructurePiece {
    /** Deepest foundation column (blocks below y = 0); deeper holes are left to the terrain adaptation. */
    static final int MAX_FOUNDATION = 24;
    /** Clients updated, no neighbor shape updates (a WorldGenRegion ignores them anyway; a live level gets the same result). */
    static final int FLAGS = net.minecraft.world.level.block.Block.UPDATE_CLIENTS | net.minecraft.world.level.block.Block.UPDATE_KNOWN_SHAPE;

    private final String folder, designId, anchorKind;
    private final BlockPos anchor;
    private final Direction facing;
    private final long seed;

    public VillageShopPiece(String folder, String designId, String anchorKind, BlockPos anchor, Direction facing, long seed) {
        super(VillageShops.DESIGN_PIECE, 0, boxFor(folder, designId, anchor, facing));
        this.folder = folder;
        this.designId = designId;
        this.anchorKind = anchorKind;
        this.anchor = anchor.immutable();
        this.facing = facing.getAxis().isHorizontal() ? facing : Direction.SOUTH;
        this.seed = seed;
    }

    public VillageShopPiece(CompoundTag nbt) {
        super(VillageShops.DESIGN_PIECE, nbt);
        this.folder = nbt.getString("Folder");
        this.designId = nbt.getString("Design");
        this.anchorKind = nbt.getString("Kind");
        this.anchor = BlockPos.of(nbt.getLong("Anchor"));
        Direction f = Direction.byName(nbt.getString("Facing"));
        this.facing = f != null && f.getAxis().isHorizontal() ? f : Direction.SOUTH;
        this.seed = nbt.getLong("Seed");
    }

    private static BoundingBox boxFor(String folder, String designId, BlockPos anchor, Direction facing) {
        StructureDesign d = StructureDesign.get(folder, designId);
        return d != null ? d.boundingBox(anchor, facing) : new BoundingBox(anchor);
    }

    @Override
    protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag nbt) {
        nbt.putString("Folder", folder);
        nbt.putString("Design", designId);
        nbt.putString("Kind", anchorKind);
        nbt.putLong("Anchor", anchor.asLong());
        nbt.putString("Facing", facing.getName());
        nbt.putLong("Seed", seed);
    }

    public String folder() { return folder; }
    public String designId() { return designId; }
    public String anchorKind() { return anchorKind; }
    public BlockPos anchor() { return anchor; }
    public Direction facing() { return facing; }
    public long seed() { return seed; }

    /** Is this start the one holding this piece (same anchor)? */
    private boolean isMine(StructureStart st) {
        for (StructurePiece pc : st.getPieces())
            if (pc == this || (pc instanceof VillageShopPiece v && v.anchor.equals(anchor))) return true;
        return false;
    }

    @Override
    public void postProcess(WorldGenLevel world, StructureManager structureManager, ChunkGenerator chunkGenerator, RandomSource random,
                            BoundingBox box, ChunkPos chunkPos, BlockPos pivot) {
        StructureDesign d = StructureDesign.get(folder, designId);
        if (d == null) return;
        // never cut through a village, a gym, a Pokecenter or any other structure (same answer in every chunk)
        if (VillageAdjacentPlacement.overlapsAnyStructure(world, structureManager, boundingBox, this::isMine)) return;
        place(world, box, d, anchor, facing, anchorKind, seed, MAX_FOUNDATION);
    }

    /**
     * Builds design `d` with its anchor at `anchor`, only writing inside `clip` (the chunk being generated; use
     * BoundingBox.infinite() in a live level). Returns the number of static blocks written.
     */
    public static int place(WorldGenLevel world, BoundingBox clip, StructureDesign d, BlockPos anchor, Direction facing, String anchorKind,
                            long seed, int maxFoundation) {
        BlockState air = Blocks.AIR.defaultBlockState();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int[] c = d.clear;
        for (int i = 0; i + 2 < c.length; i += 3) {
            BlockPos q = d.world(anchor, facing, c[i], c[i + 1], c[i + 2]);
            if (clip.isInside(q) && !world.getBlockState(q).isAir()) world.setBlock(q, air, FLAGS);
        }
        int n = 0;
        int[] b = d.blocks;
        for (int i = 0; i + 3 < b.length; i += 4) {
            BlockPos q = d.world(anchor, facing, b[i], b[i + 1], b[i + 2]);
            if (!clip.isInside(q)) continue;
            world.setBlock(q, d.state(b[i + 3], facing), FLAGS);
            n++;
        }
        // foundation: fill each column under the y = 0 layer down to solid ground
        if (d.foundation >= 0 && maxFoundation > 0) {
            BlockState f = d.state(d.foundation, facing);
            int minY = world.getMinBuildHeight();
            for (int x = 0; x < d.w; x++) {
                for (int z = 0; z < d.d; z++) {
                    BlockPos top = d.world(anchor, facing, x, d.ay, z);
                    if (!clip.isInside(top.getX(), clip.minY(), top.getZ())) continue;
                    for (int k = 1; k <= maxFoundation && top.getY() - k > minY; k++) {
                        p.set(top.getX(), top.getY() - k, top.getZ());
                        BlockState s = world.getBlockState(p);
                        if (!(s.isAir() || s.canBeReplaced() || !s.getFluidState().isEmpty())) break;
                        world.setBlock(p, f, FLAGS);
                    }
                }
            }
        }
        // the anchor (one block entity) in the sub-floor
        BlockPos a = d.world(anchor, facing, d.ax, d.ay, d.az);
        if (clip.isInside(a)) {
            world.setBlock(a, VillageShops.ANCHOR.defaultBlockState(), FLAGS);
            if (world.getBlockEntity(a) instanceof StructureAnchorBlockEntity be) be.init(anchorKind, d.folder, d.id, facing, seed);
        }
        return n;
    }
}
