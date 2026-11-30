package dev.tcgshop.lategame.halloffame;

import dev.tcgshop.lategame.peak.PeakBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a item 18) a Hall of Fame statue: its owner (the player who placed it), the finish (0 natural colours,
 * 1 gold, 2 bronze, 3 marble) and the pose (0 victory, 1 proud, 2 showing a card). Synced to clients for the renderer.
 */
public class HofStatueBlockEntity extends BlockEntity {
    public static final int FINISHES = 4, POSES = 3;

    @Nullable UUID owner;
    String ownerName = "";
    int finish = 1, pose;

    public HofStatueBlockEntity(BlockPos pos, BlockState state) {
        super(PeakBlocks.HOF_STATUE_BE, pos, state);
    }

    @Nullable
    public UUID owner() {
        return owner;
    }

    public String ownerName() {
        return ownerName;
    }

    public int finish() {
        return finish;
    }

    public int pose() {
        return pose;
    }

    void changed() {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putInt("v", 1);
        if (owner != null) nbt.putUUID("owner", owner);
        nbt.putString("ownerName", ownerName);
        nbt.putInt("finish", finish);
        nbt.putInt("pose", pose);
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        owner = nbt.hasUUID("owner") ? nbt.getUUID("owner") : null;
        ownerName = nbt.getString("ownerName");
        finish = nbt.contains("finish") ? Math.floorMod(nbt.getInt("finish"), FINISHES) : 1;
        pose = Math.floorMod(nbt.getInt("pose"), POSES);
    }

    /** The dropped statue stays bound to its owner (loot table copies minecraft:custom_data from here). */
    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (owner == null) return;
        CompoundTag t = new CompoundTag();
        t.putUUID(HallOfFame.BOUND, owner);
        t.putString(HallOfFame.BOUND_NAME, ownerName);
        b.set(DataComponents.CUSTOM_DATA, CustomData.of(t));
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
