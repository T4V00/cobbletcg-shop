package dev.tcgshop.entity;

import dev.tcgshop.visitors.VisitorMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** 2.0.0 (Phase 6): visiting NPC "retired_pro"; behaviour in {@link dev.tcgshop.visitors.RetiredPro}, visit lifecycle in VisitorMob / Visitors. */
public class RetiredProEntity extends VisitorMob {
    public RetiredProEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    @Override public String kind() { return "retired_pro"; }

    @Override
    protected void talk(ServerPlayer p) {
        dev.tcgshop.visitors.RetiredPro.talk(this, p);
    }
}
