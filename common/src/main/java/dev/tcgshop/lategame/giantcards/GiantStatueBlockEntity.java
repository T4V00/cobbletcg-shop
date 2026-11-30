package dev.tcgshop.lategame.giantcards;

import dev.tcgshop.lategame.peak.PeakBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a item 40) a giant card statue pedestal: its owner and the mounted graded slab (empty = none). Synced to
 * clients for the renderer; changes update the server-wide registry (GiantCards).
 */
public class GiantStatueBlockEntity extends BlockEntity {
    @Nullable UUID owner;
    String ownerName = "";
    ItemStack slab = ItemStack.EMPTY;

    public GiantStatueBlockEntity(BlockPos pos, BlockState state) {
        super(PeakBlocks.GIANT_STATUE_BE, pos, state);
    }

    public ItemStack slab() {
        return slab;
    }

    void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            if (level instanceof net.minecraft.server.level.ServerLevel sw) GiantCards.update(sw, worldPosition, this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putInt("v", 1);
        if (owner != null) nbt.putUUID("owner", owner);
        nbt.putString("ownerName", ownerName);
        if (!slab.isEmpty()) nbt.put("slab", slab.save(lookup));
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        owner = nbt.hasUUID("owner") ? nbt.getUUID("owner") : null;
        ownerName = nbt.getString("ownerName");
        slab = nbt.contains("slab") ? ItemStack.parse(lookup, nbt.getCompound("slab")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        return saveWithoutMetadata(lookup);
    }

    @Nullable
    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
