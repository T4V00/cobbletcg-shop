package dev.tcgshop.world.plan;

import dev.tcgshop.folk.TownsfolkEntity;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.world.design.StructureDesign;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.locale.Language;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/**
 * 2.7.0: every plan has a name, a price and a design; every plan available here is really built and compared with its
 * design, block by block, and its resident moves in; the motion sensor gives and drops its signal.
 */
public final class PlanSelfTest {
    private PlanSelfTest() {}

    private static void check(boolean ok, String msg) { if (!ok) throw new IllegalStateException(msg); }

    public static String run(ServerLevel w, BlockPos at) {
        int built = 0, blocks = 0;
        BlockPos high = new BlockPos(at.getX(), 220, at.getZ());
        for (BuildingPlans.Plan p : BuildingPlans.ALL) {
            Language l = Language.getInstance();
            check(l.has("item.tcgshop.plan_" + p.id()) && l.has("item.tcgshop.plan_" + p.id() + ".tip"), p.id() + " has no name");
            StructureDesign d = p.design();
            check(d != null, p.id() + " has no design");
            check(ShopServer.priceOf(new ItemStack(BuildingPlans.ITEMS.get(p.id())), 1.0) > 1, p.id() + " has no price");
            check(BuildingPlans.goods().contains(BuildingPlans.ITEMS.get(p.id())) == p.available(), p.id() + " is sold when it should not be, or the other way around");
            if (!p.available()) continue;
            for (String s : d.unknown) // Cobblemon blocks are missing in a test server without it
                check(!s.startsWith("minecraft:") && !dev.masterball.api.platform.Platform.INSTANCE.isModLoaded(s.substring(0, s.indexOf(':'))), p.id() + ": unknown block " + s);
            check(PlanService.buildNow(w, p, high, UUID.randomUUID(), 4000), p.id() + " was not finished");
            int wrong = 0;
            String first = "";
            for (int i = 0; i + 3 < d.blocks.length; i += 4) {
                BlockState want = d.state(d.blocks[i + 3], Direction.SOUTH);
                BlockPos q = d.world(high, Direction.SOUTH, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]);
                blocks++;
                if (!w.getBlockState(q).is(want.getBlock()) && wrong++ == 0) first = want + " is " + w.getBlockState(q);
            }
            check(wrong == 0, p.id() + ": " + wrong + " blocks are not what the plan says (" + first + ")");
            AABB box = new AABB(high).inflate(40, 45, 40);
            check(p.resident() == null || !w.getEntitiesOfClass(TownsfolkEntity.class, box).isEmpty(), p.id() + ": nobody moved in");
            for (TownsfolkEntity e : w.getEntitiesOfClass(TownsfolkEntity.class, box)) e.discard();
            for (int i = d.blocks.length - 4; i >= 0; i -= 4)
                w.setBlock(d.world(high, Direction.SOUTH, d.blocks[i], d.blocks[i + 1], d.blocks[i + 2]), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS);
            for (int x = 0; x < d.w; x++) for (int z = 0; z < d.d; z++) for (int y = -PlanService.DEPTH; y < 0; y++) { // its foundations too
                BlockPos q = d.world(high, Direction.SOUTH, x, y, z);
                if (d.foundation >= 0 && w.getBlockState(q).is(d.state(d.foundation, Direction.SOUTH).getBlock())) w.setBlock(q, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, box).forEach(net.minecraft.world.entity.Entity::discard);
            built++;
        }
        for (BlockPos q : BlockPos.betweenClosed(high.offset(-22, -PlanService.DEPTH, -22), high.offset(22, 40, 22)))
            check(w.getBlockState(q).isAir(), "the test left " + w.getBlockState(q) + " at " + q);
        BlockPos s = high.above(4);
        BlockState st = BuildingPlans.SENSOR.defaultBlockState().setValue(MotionSensorBlock.FACING, Direction.SOUTH);
        w.setBlock(s.north(), Blocks.STONE.defaultBlockState(), 3);
        w.setBlock(s, st, 3);
        check(!MotionSensorBlock.sees(w, st, s), "the sensor sees somebody in an empty place");
        Villager v = EntityType.VILLAGER.create(w);
        v.setNoAi(true);
        v.setNoGravity(true);
        v.moveTo(s.getX() + 0.5, s.getY() - 2, s.getZ() + 2.5, 0, 0);
        w.addFreshEntity(v);
        st.tick(w, s, w.random);
        check(w.getBlockState(s).getValue(MotionSensorBlock.POWERED) && w.hasNeighborSignal(s.below()), "no signal with somebody in front");
        check(w.getSignal(s, Direction.SOUTH) == 15 && w.getDirectSignalTo(s.north()) == 15, "the wall behind the sensor gets no power");
        BlockState foes = st.setValue(MotionSensorBlock.MODE, MotionSensorBlock.Mode.FOES);
        check(!MotionSensorBlock.sees(w, foes, s), "a villager is not a monster");
        v.discard();
        w.getBlockState(s).tick(w, s, w.random);
        check(!w.getBlockState(s).getValue(MotionSensorBlock.POWERED), "the signal stays on");
        w.removeBlock(s, false);
        w.removeBlock(s.north(), false);
        return built + " of " + BuildingPlans.ALL.size() + " plans built (" + blocks + " blocks checked), sensor fine";
    }
}
