package dev.tcgshop.shop;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.EmployeeEntity;
import dev.tcgshop.entity.JanitorEntity;
import dev.tcgshop.entity.TcgEntities;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Wolf;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * 1.2 group B selftest "staff_access", on a small floating shop floor near spawn (everything is removed again):
 *  · partners: saved / loaded with the zone, canManage for the owner and partners only, a partner equal to the owner is
 *    dropped on load, old zones load with none;
 *  · staff caps: five cashier posts (extra cashiers only after both registers, removal moves the last extra cashier into the
 *    freed post), five guards, janitors saved; the tier caps (top tiers allow 5 cashiers and 5 guards); a pre-1.2 zone
 *    loads exactly as before; the maxGuards migration default;
 *  · the hostile-mob rules (zombies and creepers yes; villagers, tamed wolves, named mobs and the mod's NPCs no);
 *  · in the world: a guard kills a zombie in the shop and leaves a villager alone; five cashiers with a single register all
 *    get a post and stay; a janitor cleans a dropping and a graffiti and mops grime and smell down.
 */
public final class StaffAccessSelfTest {
    private StaffAccessSelfTest() {}

    public static void run(ServerLevel w, BlockPos near) {
        pureChecks(w);
        BlockPos origin = near.offset(0, 115, 0);
        ShopZones zones = ShopZones.get(w);
        // a selftest zone left behind by an interrupted earlier run would take over this spot (ShopZones.at finds it first)
        for (ShopZones.Zone stale : new ArrayList<>(zones.all())) if (stale.ownerName.startsWith("selftest") && stale.core.equals(origin)) zones.remove(stale);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest-staff12", origin, ShopTier.DIAMOND.rank());
        zones.add(z);
        List<Entity> spawned = new ArrayList<>();
        long dayTime = w.getDayTime();
        w.setDayTime(dayTime - Math.floorMod(dayTime, 24000L) + 1000); // cashiers only work the day shift
        try {
            clear(w, origin, 12); // a leftover from an interrupted earlier run
            floor(w, origin, 12);
            String mobs = w.getDifficulty() == Difficulty.PEACEFUL ? "skipped (peaceful)" : guardVsMobs(w, z, origin, spawned);
            int cashiers = cashierPosts(w, z, origin, spawned);
            String janitor = janitorRun(w, z, origin, spawned);
            String lucky = luckyMopRun(w, z, origin);
            TcgShop.LOGGER.info("[selftest] staff_access: guard vs zombie {}; {} cashiers at 1 register; janitor {}; lucky mop {}", mobs, cashiers, janitor, lucky);
        } finally {
            for (Entity e : spawned) if (!e.isRemoved()) e.discard();
            for (EmployeeEntity e : w.getEntitiesOfClass(EmployeeEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()))) e.discard();
            for (JanitorEntity e : w.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()))) e.discard();
            int[] jl = SecurityLedger.zone(w.getServer(), z.id).janitor;
            jl[0] = 0;
            jl[1] = 0;
            zones.remove(z); // first: a zone or blocks left up here would break later runs and the other selftests' roof checks
            clear(w, origin, 12);
            z.poops.clear();
            z.graffiti.clear();
            for (Entity e : w.getEntities((Entity) null, z.box().inflate(6), e -> e instanceof net.minecraft.world.entity.item.ItemEntity
                    || e instanceof net.minecraft.world.entity.ExperienceOrb)) e.discard(); // the zombie's drops
            zones.remove(z);
            w.setDayTime(dayTime);
        }
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    // ------------------------------------------------------------------ without a world

    private static void pureChecks(ServerLevel w) {
        UUID owner = UUID.randomUUID(), partner = UUID.randomUUID(), stranger = UUID.randomUUID();
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.STONE.rank());
        // partners
        check(z.canManage(owner) && !z.canManage(partner) && !z.canManage(null), "owner-only before partners");
        z.partners.put(partner, "Partner");
        check(z.canManage(partner) && z.isPartner(partner) && !z.isPartner(owner) && !z.canManage(stranger), "partner permission");
        ShopZones.Zone r = ShopZones.Zone.read(z.write());
        check(r.canManage(partner) && "Partner".equals(r.partners.get(partner)) && !r.canManage(stranger), "partners not saved");
        net.minecraft.nbt.CompoundTag bad = z.write();
        net.minecraft.nbt.CompoundTag pc = new net.minecraft.nbt.CompoundTag();
        pc.putUUID("id", owner);
        pc.putString("name", "x");
        bad.getCompound("ext").getList("partners", 10).add(pc);
        check(ShopZones.Zone.read(bad).partners.size() == 1, "the owner must never be loaded as a partner");
        // a pre-1.2 zone saves and loads as before (no new keys)
        ShopZones.Zone old = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.STONE.rank());
        old.cashier = true;
        old.cashier2 = true;
        old.guard = true;
        net.minecraft.nbt.CompoundTag ox = old.write().getCompound("ext");
        check(!ox.contains("cashiers_extra") && !ox.contains("janitor_names") && !ox.contains("partners") && !ox.contains("guards_extra"), "a pre-1.2 shop saves new keys");
        ShopZones.Zone or = ShopZones.Zone.read(old.write());
        check(or.cashierCount() == 2 && or.guardCount() == 1 && or.janitorCount() == 0 && or.partners.isEmpty(), "a pre-1.2 shop loads differently");
        // cashier posts: 0, 1, then 2-4
        ShopZones.Zone c = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.NETHERITE.rank());
        for (int i = 0; i < 5; i++) check(c.addCashier("C" + i) == i, "cashier slot " + i);
        check(c.addCashier("C5") == -1 && c.cashierCount() == 5 && c.lastCashierSlot() == 4, "more than five cashiers");
        ShopZones.Zone cr = ShopZones.Zone.read(c.write());
        check(cr.cashierCount() == 5 && "C4".equals(cr.cashierNameOf(4)), "cashiers not saved");
        check("C0".equals(cr.removeCashier(0)) && cr.cashierCount() == 4 && "C4".equals(cr.cashierNameOf(0)) && cr.hasCashier(0) && !cr.hasCashier(4),
                "removing a register cashier must move the last extra one into the post");
        check("C2".equals(cr.removeCashier(2)) && cr.cashierCount() == 3 && "C3".equals(cr.cashierNameOf(2)), "removing an extra cashier must shift");
        ShopZones.Zone only2 = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.STONE.rank());
        only2.cashier2 = true;
        check(ShopZones.Zone.read(only2.write()).cashierCount() == 1 && only2.addCashier("A") == 0, "a shop with only the second register");
        // five guards
        ShopZones.Zone g = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.NETHERITE.rank());
        for (int i = 0; i < 5; i++) check(g.addGuard("G" + i) == i, "guard slot " + i);
        check(g.addGuard("G5") == -1 && ShopZones.Zone.read(g.write()).guardCount() == 5 && "G4".equals(ShopZones.Zone.read(g.write()).guardNameOf(4)), "five guards");
        // janitors
        g.janitors.add("J0");
        g.janitors.add("J1");
        check(ShopZones.Zone.read(g.write()).janitorCount() == 2, "janitors not saved");
        // tier caps: the top tiers allow 5 of each (with the default config)
        EconomyConfig cfg = EconomyConfig.INSTANCE;
        check(ShopServer.guardCap(g) == Math.min(5, cfg.maxGuards) && ShopServer.cashierCap(g) == Math.min(5, cfg.maxCashiers), "top tier staff caps");
        check(ShopServer.guardCap(z) <= 3 && ShopServer.cashierCap(z) <= 2 && ShopServer.janitorCap(z) <= 2, "low tier staff caps");
        check(ShopServer.dailyWages(g) == ShopServer.GUARD_WAGE * 5 + ShopServer.JANITOR_WAGE * 2, "wages of 5 guards + 2 janitors");
        check(JanitorUpgrades.reach(new int[]{0, 3}, 24) > JanitorUpgrades.reach(new int[]{0, 0}, 24)
                && JanitorUpgrades.cleanTicks(new int[]{3, 0}) < JanitorUpgrades.cleanTicks(new int[]{0, 0}), "janitor upgrades do nothing");
        // hostile mob rules
        Zombie zombie = EntityType.ZOMBIE.create(w);
        Mob creeper = EntityType.CREEPER.create(w);
        Villager villager = EntityType.VILLAGER.create(w);
        Wolf wolf = EntityType.WOLF.create(w);
        CustomerEntity customer = TcgEntities.CUSTOMER.create(w);
        check(zombie != null && creeper != null && villager != null && wolf != null && customer != null, "entity types");
        check(EmployeeEntity.isHostileMob(zombie) && EmployeeEntity.isHostileMob(creeper), "zombies and creepers are hostile");
        check(!EmployeeEntity.isHostileMob(villager) && !EmployeeEntity.isHostileMob(wolf) && !EmployeeEntity.isHostileMob(customer), "villagers, wolves and customers are not hostile");
        wolf.setTame(true, false);
        check(!EmployeeEntity.isHostileMob(wolf), "a tamed wolf is not hostile");
        zombie.setCustomName(Component.literal("Steve the pet zombie"));
        check(!EmployeeEntity.isHostileMob(zombie), "a named mob is left alone");
        // 1.2 review: neutral mobs are left alone while calm (provoking one pulls its whole group into the shop)
        Mob enderman = EntityType.ENDERMAN.create(w), zpig = EntityType.ZOMBIFIED_PIGLIN.create(w), piglin = EntityType.PIGLIN.create(w);
        check(enderman != null && zpig != null && piglin != null, "entity types");
        check(!EmployeeEntity.isHostileMob(enderman) && !EmployeeEntity.isHostileMob(zpig) && !EmployeeEntity.isHostileMob(piglin), "calm neutral mobs are not hostile");
        for (Entity e : new Entity[]{zombie, creeper, villager, wolf, customer, enderman, zpig, piglin}) e.discard();
        // 1.2 review: a save with too many janitors loads at most 5; janitorCap reaches maxJanitors at the top tiers
        ShopZones.Zone many = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.NETHERITE.rank());
        for (int i = 0; i < 8; i++) many.janitors.add("J" + i);
        check(ShopZones.Zone.read(many.write()).janitorCount() == 5, "a save with 8 janitors must load 5");
        int mj = cfg.maxJanitors, mp = cfg.maxPartners;
        try {
            cfg.maxJanitors = 5;
            check(ShopServer.janitorCap(many) == 5 && ShopServer.janitorCap(z) <= 2, "janitorCap must reach maxJanitors=5 at the top tiers only");
            // maxPartners = 0 suspends the stored partners' rights (the owner keeps them)
            ShopZones.Zone pz = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", BlockPos.ZERO, ShopTier.STONE.rank());
            pz.partners.put(partner, "Partner");
            cfg.maxPartners = 0;
            check(!pz.canManage(partner) && !pz.isPartner(partner) && pz.canManage(owner), "partners must lose their rights with maxPartners = 0");
            cfg.maxPartners = Math.max(1, mp);
            check(pz.canManage(partner), "partners must get their rights back when maxPartners is raised again");
        } finally {
            cfg.maxJanitors = mj;
            cfg.maxPartners = mp;
        }
    }

    // ------------------------------------------------------------------ guards vs mobs

    /** A guard, a zombie 5 blocks away (with a helmet: no burning in the sun) and a villager. Returns a summary. */
    private static String guardVsMobs(ServerLevel w, ShopZones.Zone z, BlockPos origin, List<Entity> spawned) {
        z.guard = true;
        z.guardName = "Guard";
        try {
            EmployeeEntity.spawnFor(w, z, false, 0);
            EmployeeEntity guard = w.getEntitiesOfClass(EmployeeEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()) && e.isGuard()).stream().findFirst().orElse(null);
            check(guard != null, "no guard spawned");
            spawned.add(guard);
            Zombie zombie = EntityType.ZOMBIE.create(w);
            check(zombie != null, "entity types");
            zombie.moveTo(origin.getX() + 5.5, origin.getY() + 1, origin.getZ() + 0.5, 0, 0);
            zombie.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN)); // no burning in the sun (never wears out)
            var reinf = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.SPAWN_REINFORCEMENTS_CHANCE);
            if (reinf != null) reinf.setBaseValue(0);
            w.addFreshEntity(zombie);
            spawned.add(zombie);
            int killed = -1;
            for (int t = 0; t < 1600; t++) {
                if (!guard.isRemoved()) w.tickNonPassenger(guard);
                if (!zombie.isRemoved() && zombie.isAlive()) w.tickNonPassenger(zombie);
                if (!zombie.isAlive()) { killed = t; break; }
                check(!guard.isRemoved() && guard.isAlive(), "the guard died fighting a zombie");
            }
            check(killed >= 0, "the guard never killed the zombie (" + zombie.getHealth() + " hp left, guard at " + guard.blockPosition().toShortString() + ")");
            check(z.box().inflate(12).contains(guard.position()), "the guard left its beat");
            // then a villager right next to it: never attacked
            Villager villager = EntityType.VILLAGER.create(w);
            check(villager != null, "entity types");
            villager.moveTo(guard.getX() + 1.5, guard.getY(), guard.getZ(), 0, 0);
            villager.setNoAi(true); // stays next to the guard instead of wandering off the floating floor
            w.addFreshEntity(villager);
            spawned.add(villager);
            for (int t = 0; t < 200; t++) {
                w.tickNonPassenger(guard);
                w.tickNonPassenger(villager);
            }
            // (its health may drop on its own: it can wander off the floating floor; what matters is who hit it)
            check(villager.isAlive() && villager.getLastHurtByMob() != guard, "the guard hurt a villager");
            villager.discard();
            // 1.2 review: a zombie it can never reach (walled in on every side) must not keep the guard busy forever
            BlockPos cage = origin.offset(-6, 1, 6);
            for (int dx = -1; dx <= 1; dx++)
                for (int dz = -1; dz <= 1; dz++)
                    for (int dy = 0; dy <= 2; dy++)
                        if (dx != 0 || dz != 0 || dy == 2) w.setBlockAndUpdate(cage.offset(dx, dy, dz), Blocks.STONE.defaultBlockState());
            Zombie caged = EntityType.ZOMBIE.create(w);
            check(caged != null, "entity types");
            caged.moveTo(cage.getX() + 0.5, cage.getY(), cage.getZ() + 0.5, 0, 0);
            caged.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
            w.addFreshEntity(caged);
            spawned.add(caged);
            boolean everBusy = false;
            for (int t = 0; t < 150; t++) {
                w.tickNonPassenger(guard);
                if (guard.fightingMob()) everBusy = true;
            }
            check(caged.isAlive() && !guard.fightingMob(), "the guard is stuck on a walled-in zombie");
            caged.discard();
            return "killed in " + killed + " ticks, villager untouched, walled-in zombie given up" + (everBusy ? " after a try" : " at once");
        } finally {
            z.guard = false;
            for (EmployeeEntity e : w.getEntitiesOfClass(EmployeeEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()))) e.discard();
        }
    }

    // ------------------------------------------------------------------ five cashiers

    /** Five cashiers and a single register: every post is spawned and none is discarded as invalid / duplicate. */
    private static int cashierPosts(ServerLevel w, ShopZones.Zone z, BlockPos origin, List<Entity> spawned) {
        BlockPos reg = origin.offset(0, 1, -3);
        w.setBlockAndUpdate(reg, TcgBlocks.CASH_REGISTER.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, net.minecraft.core.Direction.SOUTH));
        check(ShopServer.cashierCap(z) == Math.min(5, EconomyConfig.INSTANCE.maxCashiers), "a Diamond shop must allow the configured cashiers");
        for (int i = 0; i < 5; i++) z.addCashier("Cashier " + i);
        try {
            ShopServer.spawnMissingCashiers(w, z);
            List<EmployeeEntity> list = w.getEntitiesOfClass(EmployeeEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()) && !e.isGuard());
            spawned.addAll(list);
            check(list.size() == 5, "expected 5 cashiers, got " + list.size());
            for (int t = 0; t < 220; t++) for (EmployeeEntity e : list) if (!e.isRemoved()) w.tickNonPassenger(e);
            int alive = (int) list.stream().filter(e -> !e.isRemoved()).count();
            check(alive == 5, "cashiers discarded: " + (5 - alive) + " (posts " + list.stream().map(EmployeeEntity::slot).toList() + ")");
            return alive;
        } finally {
            while (z.cashierCount() > 0) z.removeCashier(z.lastCashierSlot());
            for (EmployeeEntity e : w.getEntitiesOfClass(EmployeeEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId()))) e.discard();
            w.removeBlock(reg, false);
        }
    }

    // ------------------------------------------------------------------ janitor

    /** A dropping, a graffiti, grime and smell: the janitor cleans all of it. Returns a summary. */
    private static String janitorRun(ServerLevel w, ShopZones.Zone z, BlockPos origin, List<Entity> spawned) {
        // a wall for the graffiti
        for (int dz = -2; dz <= 2; dz++)
            for (int dy = 1; dy <= 3; dy++) w.setBlockAndUpdate(origin.offset(-5, dy, dz), Blocks.STONE_BRICKS.defaultBlockState());
        BlockPos poop = Cleanliness.placePoop(w, z, origin.offset(4, 1, 4), true);
        BlockPos tag = Cleanliness.placeGraffiti(w, z, origin.offset(-4, 1, 0), w.random);
        check(poop != null && tag != null, "could not set up the mess (poop " + poop + ", graffiti " + tag + ")");
        z.naturalPoops.add(poop.asLong()); // a natural dropping: still, the janitor never rolls the lucky mop
        double luckyBefore = CleanConfig.INSTANCE.luckyMopChance;
        CleanConfig.INSTANCE.luckyMopChance = 1.0;
        z.grime = 20;
        z.smell = 15;
        z.janitors.add("Janitor");
        JanitorEntity.spawnFor(w, z, 0);
        JanitorEntity j = w.getEntitiesOfClass(JanitorEntity.class, z.box().inflate(16), e -> z.id.equals(e.zoneId())).stream().findFirst().orElse(null);
        check(j != null, "no janitor spawned");
        spawned.add(j);
        int messesAt = -1, cleanAt = -1;
        for (int t = 0; t < 4000; t++) {
            w.tickNonPassenger(j);
            check(!j.isRemoved(), "the janitor was discarded");
            if (messesAt < 0 && z.poops.isEmpty() && z.graffiti.isEmpty()) messesAt = t;
            if (messesAt >= 0 && z.grime < 20 && z.smell < 15) { cleanAt = t; break; }
        }
        check(messesAt >= 0, "the janitor left messes: poops " + z.poops.size() + ", graffiti " + z.graffiti.size() + " (" + j.debugState() + ")");
        check(cleanAt >= 0, "the janitor never mopped grime / smell (grime " + z.grime + ", smell " + z.smell + ")");
        check(!w.getBlockState(poop).is(CleanBlocks.POOP) && !w.getBlockState(tag).is(CleanBlocks.GRAFFITI), "the mess blocks are still there");
        CleanConfig.INSTANCE.luckyMopChance = luckyBefore;
        check(packsAround(w, z) == 0, "the janitor's cleaning rolled the lucky mop");
        check(!z.naturalPoops.contains(poop.asLong()), "a cleaned dropping is still remembered as natural");
        String out = "cleaned " + j.cleaned() + " messes in " + messesAt + " ticks, grime 20->" + z.grime + " smell 15->" + z.smell + " by tick " + cleanAt;
        z.janitors.clear();
        z.grime = 0;
        z.smell = 0;
        return out;
    }

    // ------------------------------------------------------------------ lucky mop

    /** Packs lying around the test shop. */
    private static int packsAround(ServerLevel w, ShopZones.Zone z) {
        return w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, z.box().inflate(4),
                e -> dev.masterball.api.card.CardInfo.isPack(e.getItem())).size();
    }

    /**
     * The player's mop roll: natural droppings are saved as such; a natural one pops a pack (chance forced to 1), a placed
     * one (commands / events / tests) never does, and chance 0 turns it off.
     */
    private static String luckyMopRun(ServerLevel w, ShopZones.Zone z, BlockPos origin) {
        double before = CleanConfig.INSTANCE.luckyMopChance;
        try {
            BlockPos a = Cleanliness.placePoop(w, z, origin.offset(2, 1, -6), false);
            check(a != null, "could not place a dropping");
            z.naturalPoops.add(a.asLong());
            ShopZones.Zone r = ShopZones.Zone.read(z.write());
            check(r.naturalPoops.contains(a.asLong()), "natural droppings not saved");
            check(CleanConfig.INSTANCE.luckyMopChance > 0 && CleanConfig.INSTANCE.luckyMopChance <= 0.05, "lucky mop default chance");
            CleanConfig.INSTANCE.luckyMopChance = 1.0;
            check(Cleanliness.luckyMop(w, a, false, w.random).isEmpty(), "a placed (not natural) dropping rolled the lucky mop");
            CleanConfig.INSTANCE.luckyMopChance = 0;
            check(Cleanliness.luckyMop(w, a, true, w.random).isEmpty(), "the lucky mop rolled with chance 0");
            CleanConfig.INSTANCE.luckyMopChance = 1.0;
            ItemStack pack = Cleanliness.luckyMop(w, a, true, w.random);
            check(!pack.isEmpty() && dev.masterball.api.card.CardInfo.isPack(pack), "a natural dropping did not pop a pack at chance 1");
            check(packsAround(w, z) == 1, "the lucky pack was not dropped in the world");
            Cleanliness.removePoop(w, z, a);
            check(!z.naturalPoops.contains(a.asLong()), "removePoop must forget the natural mark");
            return "pack " + pack.getHoverName().getString();
        } finally {
            CleanConfig.INSTANCE.luckyMopChance = before;
            for (var e : w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, z.box().inflate(4), e -> true)) e.discard();
        }
    }

    private static void floor(ServerLevel w, BlockPos o, int r) {
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) w.setBlockAndUpdate(o.offset(dx, 0, dz), Blocks.STONE.defaultBlockState());
    }

    private static void clear(ServerLevel w, BlockPos o, int r) {
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++)
                for (int dy = 0; dy <= 4; dy++) w.setBlockAndUpdate(o.offset(dx, dy, dz), Blocks.AIR.defaultBlockState());
    }
}
