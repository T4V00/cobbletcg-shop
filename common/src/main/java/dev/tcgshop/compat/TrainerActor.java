package dev.tcgshop.compat;

import com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor;
import com.cobblemon.mod.common.api.battles.model.ai.BattleAI;
import com.cobblemon.mod.common.battles.actor.TrainerBattleActor;
import com.cobblemon.mod.common.battles.pokemon.BattlePokemon;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/**
 * 2.7.3: a Cobblemon trainer with a body. Cobblemon sends a trainer's Pokémon out from its actor's entity: without one the first
 * Pokémon never comes out, its slot stays empty and there is nobody to fight. Only loaded by {@link TrainerBattle#start}
 * (compiled against the outlines in src/stubs, so the mod still loads without Cobblemon).
 */
public final class TrainerActor extends TrainerBattleActor implements EntityBackedBattleActor<LivingEntity> {
    private final LivingEntity npc;
    private final Vec3 pos;

    @SuppressWarnings("unchecked")
    public TrainerActor(String name, LivingEntity npc, List<?> team, Object ai) {
        super(name, npc.getUUID(), (List<BattlePokemon>) team, (BattleAI) ai);
        this.npc = npc;
        this.pos = npc.position();
    }

    @Override public LivingEntity getEntity() { return npc; }

    @Override public Vec3 getInitialPos() { return pos; }
}
