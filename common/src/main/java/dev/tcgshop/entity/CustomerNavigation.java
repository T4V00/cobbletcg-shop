package dev.tcgshop.entity;

import dev.tcgshop.shop.RegisterSpots;
import dev.tcgshop.shop.ShopZones;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

/**
 * 1.2 (checkout update): the customers' ground navigation. Same as vanilla, except that inside their shop they never plan
 * a path that stands on the cash register, on shop furniture (displays, play tables, theft detectors) or on a counter top
 * next to a register ({@link RegisterSpots#noStand}). Before, the register's low collision box (11 px, under the 1.125
 * block jump height) and a 1-block counter both counted as walkable steps, so the shortest way to the queue spot was often
 * over the register or along the counter.
 */
public class CustomerNavigation extends GroundPathNavigation {
    public CustomerNavigation(Mob mob, Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(int maxVisitedNodes) {
        this.nodeEvaluator = new ShopNodeEvaluator();
        this.nodeEvaluator.setCanPassDoors(true);
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }

    /** Walk nodes that refuse the "no stand" cells of the customer's shop. */
    public static class ShopNodeEvaluator extends WalkNodeEvaluator {
        private List<RegisterSpots.RegInfo> regs = List.of();
        private ShopZones.Zone zone;
        private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

        @Override
        public void prepare(PathNavigationRegion level, Mob mob) {
            super.prepare(level, mob);
            regs = List.of();
            zone = null;
            if (mob instanceof CustomerEntity c && c.zoneId() != null && mob.level() instanceof ServerLevel sw) {
                zone = ShopZones.get(sw).byId(c.zoneId());
                if (zone != null) regs = RegisterSpots.registers(sw, zone);
            }
        }

        @Override
        public void done() {
            super.done();
            regs = List.of();
            zone = null;
        }

        @Override
        public PathType getPathType(PathfindingContext context, int x, int y, int z) {
            PathType t = super.getPathType(context, x, y, z);
            if (zone == null || (t != PathType.WALKABLE && t != PathType.OPEN)) return t;
            if (!zone.contains(probe.set(x, y, z))) return t;
            return RegisterSpots.noStand(context.level(), probe, x, y, z, regs) ? PathType.BLOCKED : t;
        }
    }
}
