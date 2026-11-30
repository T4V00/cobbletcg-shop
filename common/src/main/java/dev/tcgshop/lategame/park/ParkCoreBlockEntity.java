package dev.tcgshop.lategame.park;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) a park structure's ticket booth: who owns it, which structure of the park it is (id in ParkData's list) and
 * what the animation needs (synced to clients, refreshed by ParkSim every few seconds while loaded): running, broken,
 * riders occupancy 0-1, the lights upgrade level and the owner's name (the gate's sign).
 */
public class ParkCoreBlockEntity extends BlockEntity {
    @Nullable UUID owner;
    int structId;
    String ownerName = "";
    boolean running, broken;
    float occupancy;
    int lights;
    /** Set when a creative player breaks it: no item drops. Not saved. */
    boolean noDrop;
    /** Client: animation state (angle / phase), kept between frames by the renderer. */
    public double clientPhase, clientSpeed;
    public long clientLastNanos;
    /** Client: when the renderer last spawned particles for it (C7 part 2: fountain jets, flume splash). */
    public long clientFx;

    public ParkCoreBlockEntity(BlockPos pos, BlockState state) {
        super(ParkBlocks.CORE_BE, pos, state);
    }

    @Nullable public UUID owner() { return owner; }

    public int structId() { return structId; }

    public String ownerName() { return ownerName; }

    public boolean running() { return running; }

    public boolean broken() { return broken; }

    public float occupancy() { return occupancy; }

    public int lights() { return lights; }

    void bind(UUID owner, String ownerName, int id) {
        this.owner = owner;
        this.ownerName = ownerName == null ? "" : ownerName;
        this.structId = id;
        changed();
    }

    /** Server: new animation state; sent to clients only when something visible changed. */
    void update(boolean running, boolean broken, float occupancy, int lights, String ownerName) {
        float occ = Math.round(Math.max(0, Math.min(1, occupancy)) * 20) / 20f;
        if (running == this.running && broken == this.broken && occ == this.occupancy && lights == this.lights && this.ownerName.equals(ownerName)) return;
        this.running = running;
        this.broken = broken;
        this.occupancy = occ;
        this.lights = lights;
        this.ownerName = ownerName == null ? "" : ownerName;
        changed();
    }

    private void changed() {
        setChanged();
        if (level != null && !level.isClientSide) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.saveAdditional(nbt, lookup);
        nbt.putInt("v", 1);
        if (owner != null) nbt.putUUID("owner", owner);
        nbt.putInt("sid", structId);
        nbt.putString("ownerName", ownerName);
        nbt.putBoolean("run", running);
        nbt.putBoolean("broken", broken);
        nbt.putFloat("occ", occupancy);
        nbt.putInt("lights", lights);
    }

    @Override
    protected void loadAdditional(CompoundTag nbt, HolderLookup.Provider lookup) {
        super.loadAdditional(nbt, lookup);
        owner = nbt.hasUUID("owner") ? nbt.getUUID("owner") : null;
        structId = nbt.getInt("sid");
        ownerName = nbt.getString("ownerName");
        running = nbt.getBoolean("run");
        broken = nbt.getBoolean("broken");
        occupancy = nbt.getFloat("occ");
        lights = nbt.getInt("lights");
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
