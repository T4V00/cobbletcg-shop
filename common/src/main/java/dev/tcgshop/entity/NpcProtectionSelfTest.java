package dev.tcgshop.entity;

import dev.tcgshop.TcgShop;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.2 selftest step "npc_protection" (D9): a zombie next to a customer and an employee never targets or damages them.
 * The zombie also gets a "attack any living thing" target goal (like an aggressive modded mob) and is hit by the employee
 * (revenge goal), and must still leave both alone for 200 ticks. Plus the rule table (pets, the mod's own NPCs,
 * villagers, the config switch) and the removed "monsters hunt Scalpers" goal.
 */
public final class NpcProtectionSelfTest {
    private NpcProtectionSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void run(ServerLevel w, BlockPos near) {
        BlockPos origin = near.offset(-14, 28, 14);
        List<Entity> spawned = new ArrayList<>();
        List<BlockPos> floor = new ArrayList<>();
        List<BlockState> prev = new ArrayList<>();
        try {
            for (int dx = -4; dx <= 4; dx++)
                for (int dz = -4; dz <= 4; dz++) {
                    BlockPos p = origin.offset(dx, 0, dz);
                    floor.add(p);
                    prev.add(w.getBlockState(p));
                    w.setBlockAndUpdate(p, Blocks.STONE.defaultBlockState());
                }
            CustomerEntity customer = TcgEntities.CUSTOMER.create(w);
            EmployeeEntity employee = TcgEntities.EMPLOYEE.create(w);
            Zombie zombie = EntityType.ZOMBIE.create(w);
            Zombie plain = EntityType.ZOMBIE.create(w);
            Villager villager = EntityType.VILLAGER.create(w);
            Wolf pet = EntityType.WOLF.create(w), wild = EntityType.WOLF.create(w);
            check(customer != null && employee != null && zombie != null && plain != null && villager != null && pet != null && wild != null, "entity types");
            pet.setOwnerUUID(UUID.randomUUID());

            // --- the rules
            check(NpcProtection.refuses(zombie, customer) && NpcProtection.refuses(zombie, employee), "a zombie may attack the NPCs");
            check(NpcProtection.refuses(wild, customer), "a wild wolf may attack an NPC");
            check(!NpcProtection.refuses(pet, customer), "a player's pet is restricted");
            check(!NpcProtection.refuses(employee, customer) && !NpcProtection.refuses(zombie, villager), "the rule reaches beyond foreign mobs vs NPCs");
            boolean was = NpcProtection.enabled;
            NpcProtection.enabled = false;
            boolean off = NpcProtection.refuses(zombie, customer);
            NpcProtection.enabled = was;
            check(!off, "npcsIgnoredByMobs = false is ignored");

            // --- before 1.2 every monster got a "hunt Scalpers" target goal when it loaded: no more
            int goalsBefore = ((dev.tcgshop.mixin.MobEntityAccessor) plain).tcgshop$targetSelector().getAvailableGoals().size();
            plain.moveTo(origin.getX() + 3.5, origin.getY() + 1, origin.getZ() - 3.5, 0, 0);
            w.addFreshEntity(plain);
            spawned.add(plain);
            check(((dev.tcgshop.mixin.MobEntityAccessor) plain).tcgshop$targetSelector().getAvailableGoals().size() == goalsBefore, "monsters still get extra target goals");
            plain.discard();

            // --- in the world: zombie, customer and employee side by side
            customer.moveTo(origin.getX() + 0.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
            employee.moveTo(origin.getX() + 2.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
            zombie.moveTo(origin.getX() + 1.5, origin.getY() + 1, origin.getZ() + 2.5, 0, 0);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN)); // no burning in the sun
            var reinf = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SPAWN_REINFORCEMENTS_CHANCE);
            if (reinf != null) reinf.setBaseValue(0);
            customer.setNoAi(true); // they stand still next to the zombie (their own AI would walk to a shop / home)
            employee.setNoAi(true);
            for (Entity e : new Entity[]{customer, employee, zombie}) { w.addFreshEntity(e); spawned.add(e); }
            // like an aggressive modded mob: attack any living thing around
            ((dev.tcgshop.mixin.MobEntityAccessor) zombie).tcgshop$targetSelector()
                    .addGoal(1, new NearestAttackableTargetGoal<>(zombie, LivingEntity.class, false));
            float hc = customer.getHealth(), he = employee.getHealth();

            // direct calls: setTarget, canAttack, melee and projectile damage, revenge
            zombie.setTarget(customer);
            check(zombie.getTarget() == null, "setTarget accepted an NPC");
            check(!zombie.canAttack(customer) && !zombie.canAttack(employee), "canAttack allows an NPC");
            check(!customer.hurt(w.damageSources().mobAttack(zombie), 4f) && !employee.hurt(w.damageSources().mobProjectile(zombie, zombie), 4f),
                    "a mob's damage reached an NPC");
            check(customer.getHealth() == hc && employee.getHealth() == he, "NPC health dropped");
            zombie.hurt(w.damageSources().mobAttack(employee), 0.5f); // the employee hits it: revenge must not pick him
            // mobs whose setTarget override reacts before super (scream / speed boost, anger sound): filtered at their head too
            net.minecraft.world.entity.monster.EnderMan ender = EntityType.ENDERMAN.create(w);
            net.minecraft.world.entity.monster.ZombifiedPiglin zp = EntityType.ZOMBIFIED_PIGLIN.create(w);
            check(ender != null && zp != null, "entity types (enderman, zombified piglin)");
            ender.setTarget(customer);
            zp.setTarget(employee);
            check(ender.getTarget() == null && !ender.isCreepy() && zp.getTarget() == null, "an enderman / zombified piglin reacted to an NPC target");
            ender.discard();
            zp.discard();
            // the NPCs' own hurt() overrides drop a mob's hit before their side effects (a seated customer would get up and leave)
            check(!customer.hurt(w.damageSources().mobProjectile(zombie, zombie), 3f), "Customer.hurt let a mob's arrow through");

            int sawTarget = 0;
            for (int t = 0; t < 200; t++) {
                w.tickNonPassenger(zombie);
                LivingEntity target = zombie.getTarget();
                if (target == customer || target == employee) sawTarget++;
                check(customer.isAlive() && employee.isAlive(), "an NPC died next to a zombie");
            }
            check(sawTarget == 0, "the zombie targeted an NPC on " + sawTarget + " ticks");
            check(customer.getHealth() == hc && employee.getHealth() == he, "the zombie damaged an NPC (" + customer.getHealth() + "/" + hc + ", " + employee.getHealth() + "/" + he + ")");
            check(customer.getLastHurtByMob() != zombie && employee.getLastHurtByMob() != zombie, "the zombie hit an NPC");
            // the mod's own fights still work: an employee may still pick the zombie (guards fight mobs)
            employee.setTarget(zombie);
            check(employee.getTarget() == zombie, "the mod's NPCs can no longer target mobs");
            employee.setTarget(null);
            TcgShop.LOGGER.info("[selftest] npc_protection: zombie (any-target goal + revenge) left a customer and an employee alone for 200 ticks; pets / NPC fights unaffected");
        } finally {
            for (Entity e : spawned) if (!e.isRemoved()) e.discard();
            for (int i = 0; i < floor.size(); i++) w.setBlockAndUpdate(floor.get(i), prev.get(i));
        }
    }
}
