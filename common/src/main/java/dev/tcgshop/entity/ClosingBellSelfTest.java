package dev.tcgshop.entity;

import dev.tcgshop.TcgShop;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.ShopServer;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.phys.Vec3;

/**
 * 2.1.1 selftest "closing_bell": the pure rules of the Closing Bell (which NPC classes listen, when a customer may not
 * be rung out, when a player "sees" it, the despawn decision with its 3 / 6 minute timeouts), the item, its recipe and
 * catalog price, and one live check: a Wholesaler sent away gets the leaving tag, loses its stroll goals, gets a far
 * target 64-96 blocks away and is never held by NpcAttention. Returns a summary.
 */
public final class ClosingBellSelfTest {
    private ClosingBellSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        classes(bad);
        customers(bad);
        sight(bad);
        despawn(bad);
        item(world, bad);
        live(world, base, bad);
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] closing_bell FAIL: {}", b);
        return bad.isEmpty() ? "OK" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static void classes(List<String> bad) {
        Class<?>[] yes = {CustomerEntity.class, dev.tcgshop.visitors.VisitorMob.class, RetiredProEntity.class, CardArtistEntity.class,
                BinderKidEntity.class, TraderEntity.class, WholesalerEntity.class, FurnitureSellerEntity.class, EngineerEntity.class,
                BeggarEntity.class, BlackMarketEntity.class, WanderingDuelistEntity.class, MonTraderEntity.class, PackChallengerEntity.class};
        Class<?>[] no = {EmployeeEntity.class, LcsGuardEntity.class, OfficerEntity.class, ShopkeeperEntity.class, TowerMasterEntity.class,
                GymLeaderEntity.class, GymTrainerEntity.class, MayorEntity.class, JanitorEntity.class, ChallengerEntity.class,
                RivalTaunterEntity.class, UniqueCollectorEntity.class, ScalperEntity.class, dev.tcgshop.lategame.staff.LateStaffEntity.class,
                dev.tcgshop.lategame.park.ParkNpcEntity.class, net.minecraft.world.entity.npc.Villager.class,
                net.minecraft.world.entity.npc.WanderingTrader.class, net.minecraft.world.entity.player.Player.class};
        for (Class<?> c : yes) if (!ClosingBell.eligibleClass(c)) bad.add("class " + c.getSimpleName() + " refused");
        for (Class<?> c : no) if (ClosingBell.eligibleClass(c)) bad.add("class " + c.getSimpleName() + " accepted");
        if (ClosingBell.eligibleClass(null)) bad.add("null class accepted");
    }

    private static void customers(List<String> bad) {
        String[] free = {"ENTER", "GO", "BROWSE", "LEAVE", "SIT_GO", "SIT", "LOOK"};
        for (String s : free) {
            if (ClosingBell.customerBlock(s, false, false, false) != null) bad.add("customer in " + s + " refused");
            if (ClosingBell.customerBlock(s, true, false, false) != null) bad.add("thief (nothing stolen) in " + s + " refused");
        }
        expect(bad, "paying", ClosingBell.customerBlock("CHECKOUT", false, false, false), "CHECKOUT");
        expect(bad, "deal", ClosingBell.customerBlock("WAIT_DEAL", false, false, false), "WAIT_DEAL");
        expect(bad, "thief", ClosingBell.customerBlock("FLEE", true, true, false), "fleeing thief");
        expect(bad, "thief", ClosingBell.customerBlock("FLEE", true, false, false), "fleeing thief without loot");
        expect(bad, "thief", ClosingBell.customerBlock("BROWSE", true, true, false), "thief carrying loot");
        expect(bad, "battle", ClosingBell.customerBlock("BROWSE", false, false, true), "customer in battle");
        expect(bad, "battle", ClosingBell.customerBlock("FLEE", true, true, true), "thief in battle");
        // 2.1.1: event visitors never listen; a leaving customer with its review still to write is "already" leaving
        expect(bad, "event", ClosingBell.customerBlock("BROWSE", false, false, false, true, false), "event visitor");
        expect(bad, "already", ClosingBell.customerBlock("LEAVE", false, false, false, false, false), "LEAVE before its review");
        if (ClosingBell.customerBlock("LEAVE", false, false, false, false, true) != null) bad.add("LEAVE after its review refused");
        if (ClosingBell.customerBlock("BROWSE", false, false, false, false, false) != null) bad.add("plain browsing customer refused");
        expect(bad, "paying", ClosingBell.customerBlock("CHECKOUT", false, false, false, true, false), "paying event visitor");
        // 2.1.1: only the shop's managers / the visit owner (or an op) may ring an NPC that belongs to someone
        if (!ClosingBell.ownerAllows(false, false, false)) bad.add("free roamer refused");
        if (ClosingBell.ownerAllows(true, false, false)) bad.add("someone else's NPC rung");
        if (!ClosingBell.ownerAllows(true, true, false)) bad.add("own NPC refused");
        if (!ClosingBell.ownerAllows(true, false, true)) bad.add("op refused");
    }

    private static void sight(List<String> bad) {
        // too close: always seen, whatever the angle / line of sight
        if (!ClosingBell.playerSees(10, 180, false)) bad.add("10 blocks behind a wall counts as unseen");
        if (!ClosingBell.playerSees(23.9, 120, false)) bad.add("23.9 blocks counts as unseen");
        // far from everyone: gone even when looked at
        if (ClosingBell.playerSees(48, 0, true)) bad.add("48 blocks in plain view counts as seen");
        if (ClosingBell.playerSees(80, 0, true)) bad.add("80 blocks counts as seen");
        // 24..48: in view and in line of sight only
        if (!ClosingBell.playerSees(30, 30, true)) bad.add("30 blocks, 30 deg, LOS counts as unseen");
        if (!ClosingBell.playerSees(30, 70, true)) bad.add("70 deg (edge) counts as unseen");
        if (ClosingBell.playerSees(30, 71, true)) bad.add("71 deg counts as seen");
        if (ClosingBell.playerSees(30, 30, false)) bad.add("no line of sight counts as seen");
        if (ClosingBell.playerSees(24, 170, true)) bad.add("behind the player at 24 counts as seen");
    }

    private static void despawn(List<String> bad) {
        long soft = ClosingBell.SOFT_TIMEOUT, hard = ClosingBell.HARD_TIMEOUT;
        if (soft != 20L * 60 * 3 || hard != 20L * 60 * 6) bad.add("timeouts " + soft + " / " + hard);
        if (ClosingBell.mayDespawn(100, false, false)) bad.add("despawned unseen before walking away");
        if (!ClosingBell.mayDespawn(100, true, false)) bad.add("walked away and unseen but kept");
        if (ClosingBell.mayDespawn(100, true, true)) bad.add("despawned while seen");
        if (ClosingBell.mayDespawn(soft + 20, true, true)) bad.add("despawned while seen after 3 min");
        if (!ClosingBell.mayDespawn(soft, false, false)) bad.add("stuck and unseen after 3 min but kept");
        if (ClosingBell.mayDespawn(soft - 1, false, false)) bad.add("stuck despawned before 3 min");
        if (!ClosingBell.mayDespawn(hard, false, true)) bad.add("kept past the 6 min cap");
        if (ClosingBell.MIN_DIST != 64 || ClosingBell.MAX_DIST != 96) bad.add("target range " + ClosingBell.MIN_DIST + ".." + ClosingBell.MAX_DIST);
        if (ClosingBell.COOLDOWN_TICKS != 60) bad.add("cooldown " + ClosingBell.COOLDOWN_TICKS);
    }

    private static void item(ServerLevel world, List<String> bad) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "closing_bell");
        if (BuiltInRegistries.ITEM.get(id) != TcgItems.CLOSING_BELL) bad.add("item closing_bell not registered");
        if (ShopServer.priceOf(new ItemStack(TcgItems.CLOSING_BELL), 1.0) <= 0) bad.add("closing_bell has no price");
        boolean sold = false;
        for (ResourceLocation g : dev.tcgshop.shop.FurnitureShop.catalogIds()) sold |= g.equals(id); // 2.4.0: Furniture Seller
        if (!sold) bad.add("closing_bell missing from the Furniture Seller's catalog");
        RecipeHolder<?> r = world.getServer().getRecipeManager().byKey(id).orElse(null);
        if (r == null) bad.add("recipe closing_bell not loaded");
        else if (!r.value().getResultItem(world.registryAccess()).is(TcgItems.CLOSING_BELL)) bad.add("recipe closing_bell makes the wrong item");
    }

    private static void live(ServerLevel world, BlockPos base, List<String> bad) {
        WholesalerEntity w = TcgEntities.WHOLESALER.create(world);
        if (w == null) { bad.add("could not create a Wholesaler"); return; }
        try {
            BlockPos at = base.above(2);
            w.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
            if (!world.addFreshEntity(w)) { bad.add("could not add the Wholesaler"); return; }
            int goalsBefore = ((dev.tcgshop.mixin.MobEntityAccessor) w).tcgshop$goalSelector().getAvailableGoals().size();
            if (ClosingBell.blockReason(w) != null) bad.add("idle Wholesaler blocked: " + ClosingBell.blockReason(w));
            Vec3 from = w.position().add(-3, 0, 0); // "the player" stands 3 blocks west: it must head east
            Vec3 target = ClosingBell.debugStart(world, w, from);
            if (!ClosingBell.isLeaving(w)) bad.add("no leaving tag");
            if (!"already".equals(ClosingBell.blockReason(w))) bad.add("rung twice not refused");
            boolean data = false;
            for (String t : w.getTags()) data |= t.startsWith("tcgshop.bell:");
            if (!data) bad.add("no saved bell data tag");
            int goalsAfter = ((dev.tcgshop.mixin.MobEntityAccessor) w).tcgshop$goalSelector().getAvailableGoals().size();
            if (goalsAfter >= goalsBefore || goalsAfter > 1) bad.add("goals not dropped (" + goalsBefore + " -> " + goalsAfter + ")");
            double dx = target.x - w.getX(), dz = target.z - w.getZ();
            double d = Math.sqrt(dx * dx + dz * dz);
            if (d < ClosingBell.MIN_DIST - 2 || d > ClosingBell.MAX_DIST + 2) bad.add("target " + Math.round(d) + " blocks away");
            if (dx <= 0) bad.add("target not away from the player (dx " + Math.round(dx) + ")");
            NpcAttention.release(w);
            if (world.players().isEmpty()) {
                if (!ClosingBell.isLeaving(w)) bad.add("lost the tag");
            } else {
                NpcAttention.focus(w, world.players().get(0));
                if (NpcAttention.isHeld(w)) bad.add("a leaving NPC was held by NpcAttention");
            }
            ClosingBell.drive(w); // must not throw (the path itself depends on the test world's terrain)
        } finally {
            w.discard();
        }
    }

    private static void expect(List<String> bad, String want, String got, String what) {
        if (!want.equals(got)) bad.add(what + ": " + got + " (want " + want + ")");
    }
}
