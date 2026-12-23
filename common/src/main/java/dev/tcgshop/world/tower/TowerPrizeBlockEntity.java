package dev.tcgshop.world.tower;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.9.0 (Phase 5): the vault card of a TCG Tower. card = the prize shown in the case (one copy is handed out per
 * claim; in first_only mode the case is emptied by the first claim). towerId ties it to its {@link TowerState.Tower}.
 * Synced to clients for the renderer.
 */
public class TowerPrizeBlockEntity extends BlockEntity {
    private ItemStack card = ItemStack.EMPTY;
    private String towerId = "";

    public TowerPrizeBlockEntity(BlockPos pos, BlockState state) {
        super(TowerBlocks.PRIZE_BE, pos, state);
    }

    public ItemStack card() { return card; }

    public String towerId() { return towerId; }

    public void setup(String towerId, ItemStack card) {
        this.towerId = towerId == null ? "" : towerId;
        this.card = card == null ? ItemStack.EMPTY : card.copyWithCount(1);
        sync();
    }

    public void clearCard() {
        card = ItemStack.EMPTY;
        sync();
    }

    private void sync() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putString("Tower", towerId);
        if (!card.isEmpty()) nbt.put("Card", card.save(lookup));
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        towerId = nbt.getString("Tower");
        card = nbt.contains("Card") ? ItemStack.parse(lookup, nbt.getCompound("Card")).orElse(ItemStack.EMPTY) : ItemStack.EMPTY;
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider lookup) {
        CompoundTag n = new CompoundTag();
        if (!card.isEmpty()) n.put("Card", card.save(lookup));
        n.putString("Tower", towerId);
        return n;
    }
}
