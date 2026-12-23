package dev.tcgshop.shop.sealed;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** 1.7.0: a placed sealed product's {kind, set} (synced to clients for the tinted model). */
public class SealedBlockEntity extends BlockEntity {
    public String kind = SealedKind.ETB.key;
    public String set = "mew151";
    /** 1.7.0: set when the block goes away without giving the product back (opened, creative break); not saved. */
    public boolean noDrop;

    public SealedBlockEntity(BlockPos pos, BlockState state) {
        super(SealedProducts.BE, pos, state);
    }

    /** The product this block holds (EMPTY if the kind is unknown). */
    public ItemStack stack() {
        SealedKind k = SealedKind.byKey(kind);
        return k == null || set.isEmpty() ? ItemStack.EMPTY : SealedProducts.of(k, set);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putString("Kind", kind);
        nbt.putString("Set", set);
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        if (nbt.contains("Kind")) kind = nbt.getString("Kind");
        if (nbt.contains("Set")) set = nbt.getString("Set");
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }
}
