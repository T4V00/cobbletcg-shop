package dev.tcgshop.entity;

import dev.tcgshop.visitors.VisitorMob;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.level.Level;

/** 2.0.0 (Phase 6): visiting NPC "card_artist"; behaviour in {@link dev.tcgshop.visitors.CardArtist}, visit lifecycle in VisitorMob / Visitors. */
public class CardArtistEntity extends VisitorMob {
    public CardArtistEntity(EntityType<? extends PathfinderMob> type, Level world) {
        super(type, world);
    }

    @Override public String kind() { return "card_artist"; }

    @Override
    protected void talk(ServerPlayer p) {
        dev.tcgshop.visitors.CardArtist.talk(this, p);
    }
}
