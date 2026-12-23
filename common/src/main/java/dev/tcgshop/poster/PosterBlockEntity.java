package dev.tcgshop.poster;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 2.0.0: the poster's master block entity (block {@code tcgshop:poster}); its {@link PosterData} says what is shown and
 * the size of the multiblock ({@code poster_part} cells grow to the viewer's right and up). Synced to clients with the
 * vanilla block entity packet. {@link #renderKey} / {@link #renderVersion} are client-side caches for the renderer.
 */
public class PosterBlockEntity extends BlockEntity {
    public final PosterData data = new PosterData();
    /** Client: bumped on every load, so render caches keyed on it rebuild (no per-frame string building). */
    public int renderVersion;
    /** Client: the renderer's cached atlas keys (model portrait / silhouette) and aspects for {@link #renderVersion}. */
    public String renderKey, renderAlt;
    public java.util.Set<String> renderAspects = java.util.Set.of();
    public boolean renderHasModel;
    public int renderKeyVersion = -1, renderKeyEpoch = -1;
    /** Client: cached dex plate text (silhouettes) and its width. */
    public Object renderPlate;
    public int renderPlateWidth;

    public PosterBlockEntity(BlockPos pos, BlockState state) {
        super(PosterBlocks.BE, pos, state);
    }

    public void sync() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        data.save(nbt);
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        data.load(nbt);
        renderVersion++;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) { return saveWithoutMetadata(lookup); }
}
