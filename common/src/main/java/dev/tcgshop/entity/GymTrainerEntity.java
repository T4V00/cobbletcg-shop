package dev.tcgshop.entity;

import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/**
 * 1.9.0 (Phase 5b): a TCG Gym trainer (2..3 per gym, beaten before the leader). Same behaviour as
 * {@link GymLeaderEntity} (spawned by the gym handler, never saved, invulnerable); only the role label and skin set differ.
 */
public class GymTrainerEntity extends GymLeaderEntity {
    public GymTrainerEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    /** Last segment = NpcSkins role ("card_expert" set). */
    @Override public String roleKey() { return "tcgshop.tcg_gym.role.trainer.card_expert"; }
}
