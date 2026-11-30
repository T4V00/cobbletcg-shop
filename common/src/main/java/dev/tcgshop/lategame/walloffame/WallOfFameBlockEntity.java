package dev.tcgshop.lategame.walloffame;

import dev.tcgshop.lategame.cards.CardItems;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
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
 * 1.3 (C3b item 44) contents of a Wall of Fame frame: its owner (the player who placed it) and up to {@link #SLOTS}
 * Grade 10 slabs, left to right as seen from the front. Synced to clients for the renderer and the owner-only breaking.
 */
public class WallOfFameBlockEntity extends BlockEntity {
    public static final int SLOTS = 3;

    @Nullable UUID owner;
    String ownerName = "";
    final NonNullList<ItemStack> slabs = NonNullList.withSize(SLOTS, ItemStack.EMPTY);

    public WallOfFameBlockEntity(BlockPos pos, BlockState state) {
        super(CardItems.WALL_OF_FAME_BE, pos, state);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public ItemStack slab(int i) {
        return i < 0 || i >= SLOTS ? ItemStack.EMPTY : slabs.get(i);
    }

    public int count() {
        int n = 0;
        for (ItemStack s : slabs) if (!s.isEmpty()) n++;
        return n;
    }

    /** Saves, re-syncs the clients and updates the server-wide registry. */
    void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            if (level instanceof net.minecraft.server.level.ServerLevel sw) WallOfFame.update(sw, worldPosition, this);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putInt("v", 1);
        if (owner != null) nbt.putUUID("owner", owner);
        nbt.putString("ownerName", ownerName);
        for (int i = 0; i < SLOTS; i++) if (!slabs.get(i).isEmpty()) nbt.put("s" + i, slabs.get(i).save(lookup));
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        owner = nbt.hasUUID("owner") ? nbt.getUUID("owner") : null;
        ownerName = nbt.getString("ownerName");
        for (int i = 0; i < SLOTS; i++)
            slabs.set(i, nbt.contains("s" + i) ? ItemStack.parse(lookup, nbt.getCompound("s" + i)).orElse(ItemStack.EMPTY) : ItemStack.EMPTY);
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
