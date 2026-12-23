package dev.tcgshop.world.sanctuary;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.AABB;

/** 2.6.0: the one Sanctuary of a world (overworld data/tcgshop_sanctuary.dat): where it is and how much of it is solved. */
public final class SanctuaryState extends SavedData {
    private static final Factory<SanctuaryState> TYPE = new Factory<>(SanctuaryState::new, SanctuaryState::load, null);

    /** Chosen (x and z are final; the height is known once the ground is loaded). */
    public boolean chosen;
    /** The local 0,0,0 of the plan. */
    public BlockPos origin = BlockPos.ZERO;
    public int ground;
    public boolean placed, built, released, guardBeaten;
    public long seed;
    /** Solved locks, one bit each. */
    public int solved;

    public static SanctuaryState get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_sanctuary");
    }

    public AABB box() {
        return new AABB(origin.getX(), origin.getY(), origin.getZ(), origin.getX() + SanctuaryPlan.W, Math.max(ground + 9, origin.getY() + SanctuaryPlan.H), origin.getZ() + SanctuaryPlan.D);
    }

    /** Protected: the rooms, and above them only the small house with the stair. */
    public boolean guards(BlockPos p) {
        if (!placed) return false;
        int x = p.getX() - origin.getX(), y = p.getY() - origin.getY(), z = p.getZ() - origin.getZ();
        if (x < 0 || z < 0 || x >= SanctuaryPlan.W || z >= SanctuaryPlan.D || y < 0) return false;
        return y < SanctuaryPlan.H || x >= 24 && x <= 36 && z <= 10 && p.getY() < ground + 9;
    }

    public boolean has(int lock) { return (solved >> lock & 1) != 0; }

    @Override
    public CompoundTag save(CompoundTag t, HolderLookup.Provider r) {
        t.putBoolean("chosen", chosen);
        t.putLong("origin", origin.asLong());
        t.putInt("ground", ground);
        t.putBoolean("placed", placed);
        t.putBoolean("built", built);
        t.putBoolean("released", released);
        t.putBoolean("guard", guardBeaten);
        t.putLong("seed", seed);
        t.putInt("solved", solved);
        return t;
    }

    static SanctuaryState load(CompoundTag t, HolderLookup.Provider r) {
        SanctuaryState s = new SanctuaryState();
        s.chosen = t.getBoolean("chosen");
        s.origin = BlockPos.of(t.getLong("origin"));
        s.ground = t.getInt("ground");
        s.placed = t.getBoolean("placed");
        s.built = t.getBoolean("built");
        s.released = t.getBoolean("released");
        s.guardBeaten = t.getBoolean("guard");
        s.seed = t.getLong("seed");
        s.solved = t.getInt("solved");
        return s;
    }
}
