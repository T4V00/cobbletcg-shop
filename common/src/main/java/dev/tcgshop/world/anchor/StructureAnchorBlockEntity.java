package dev.tcgshop.world.anchor;

import dev.tcgshop.TcgShop;
import dev.tcgshop.world.VillageShops;
import dev.tcgshop.world.design.StructureDesign;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): the anchor's data (NBT: Kind, Folder, Design, Facing, Seed) and its server timer. Every 40 ticks
 * (phase offset by the position hash, so anchors never all run on the same tick) it looks for the nearest non-spectator
 * player within 96 blocks and calls the kind's handler. Only ticks while its chunk ticks (a player is near anyway).
 */
public class StructureAnchorBlockEntity extends BlockEntity {
    public static final int PERIOD = 40;
    public static final double RANGE = 96;

    private String kind = "", folder = "", design = "";
    private Direction facing = Direction.SOUTH;
    private long seed;

    public StructureAnchorBlockEntity(BlockPos pos, BlockState state) {
        super(VillageShops.ANCHOR_BE, pos, state);
    }

    /** Filled by the structure piece when it places the anchor (worldgen; the level may still be a WorldGenRegion). */
    public void init(String kind, String folder, String design, Direction facing, long seed) {
        this.kind = kind;
        this.folder = folder;
        this.design = design;
        this.facing = facing.getAxis().isHorizontal() ? facing : Direction.SOUTH;
        this.seed = seed;
        setChanged();
    }

    public String kind() { return kind; }
    public String folder() { return folder; }
    public String designId() { return design; }
    public Direction facing() { return facing; }
    public long seed() { return seed; }

    /** Unique per level: "&lt;dimension path&gt;_&lt;packed position, base 36&gt;" (NpcShopState / TowerState keys). */
    public String structureId() {
        String dim = level != null ? level.dimension().location().getPath() : "overworld";
        return dim + "_" + Long.toString(getBlockPos().asLong(), 36);
    }

    @Nullable
    public StructureDesign design() {
        return StructureDesign.get(folder, design);
    }

    void serverTick(ServerLevel level, BlockPos pos) {
        if ((level.getGameTime() + (pos.hashCode() & 0x7fffffff)) % PERIOD != 0 || kind.isEmpty()) return;
        AnchorHandler h = StructureAnchors.handler(kind);
        if (h == null) return;
        Player near = level.getNearestPlayer(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, RANGE, EntitySelector.NO_SPECTATORS);
        ServerPlayer sp = near instanceof ServerPlayer s ? s : null;
        double d2 = sp == null ? Double.MAX_VALUE : sp.distanceToSqr(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5);
        try {
            h.tick(level, pos, this, sp, d2);
        } catch (RuntimeException e) {
            TcgShop.LOGGER.error("[anchor] {} handler failed at {}", kind, pos, e);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putString("Kind", kind);
        nbt.putString("Folder", folder);
        nbt.putString("Design", design);
        nbt.putString("Facing", facing.getName());
        nbt.putLong("Seed", seed);
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        kind = nbt.getString("Kind");
        folder = nbt.getString("Folder");
        design = nbt.getString("Design");
        Direction f = Direction.byName(nbt.getString("Facing"));
        facing = f != null && f.getAxis().isHorizontal() ? f : Direction.SOUTH;
        seed = nbt.getLong("Seed");
    }
}
