package dev.tcgshop.entity;

import dev.tcgshop.visitors.VisitorMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** 2.0.0 (Phase 6): visiting NPC "binder_kid"; behaviour in {@link dev.tcgshop.visitors.BinderKid}, visit lifecycle in VisitorMob / Visitors. */
public class BinderKidEntity extends VisitorMob {
    public BinderKidEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    @Override public String kind() { return "binder_kid"; }

    @Override
    protected void talk(ServerPlayer p) {
        dev.tcgshop.visitors.BinderKid.talk(this, p);
    }
}
