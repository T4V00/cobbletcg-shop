package dev.tcgshop.visitors;

import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.CustomerEntity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.OfficerEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * 2.0.0 (Phase 6): the Officer (entity.OfficerEntity, a village-guard subclass).
 * <ul>
 *   <li>{@link #onLcsReinforce}: one officer joins a robbed village card shop's reinforcements (theft.LcsGuards.reinforce)
 *       as one more guard of that shop (same chase, stand-down and return rules);</li>
 *   <li>{@link #onHeist}: your own shop's heist alarm (entity.ThiefTiers HEIST strike) brings officerHeistCount officers
 *       that go after the shop's thieves for officerStaySeconds;</li>
 *   <li>{@link #spawnPatrol}: the same patrol for the "npc" event effect.</li>
 * </ul>
 * Thieves are looked up every 10 ticks per officer inside the shop box + 32 blocks (a handful of officers at most).
 */
public final class Officers {
    private Officers() {}

    /** Most patrol officers alive at one shop. */
    static final int MAX_PER_SHOP = 4;

    public static void onLcsReinforce(ServerLevel w, BlockPos at, String shopId) {
        if (!VisitorsConfig.INSTANCE.officerOnLcsReinforce || shopId == null || shopId.isEmpty() || !w.isLoaded(at)) return;
        try {
            OfficerEntity o = TcgEntities.OFFICER.create(w);
            if (o == null) return;
            BlockPos p = at.offset(-1, 0, 0);
            o.setup(shopId, p, false);
            o.reinforcement = true;
            o.moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, w.random.nextFloat() * 360f, 0);
            if (!w.addFreshEntity(o)) return;
            dev.tcgshop.theft.LcsGuards.track(o);
            w.sendParticles(ParticleTypes.CLOUD, o.getX(), o.getY() + 0.5, o.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            w.playSound(null, p, SoundEvents.BELL_BLOCK, SoundSource.HOSTILE, 1.2f, 1.6f);
            NpcLines.speak(o, Component.translatable("tcgshop.visitor.officer.arrive." + w.random.nextInt(3)));
            TcgShop.LOGGER.info("[visitors] an officer joins the reinforcements of village shop {}", shopId);
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[visitors] officer reinforcement failed: {}", t.toString());
        }
    }

    public static void onHeist(ServerLevel w, ShopZones.Zone z) {
        if (!VisitorsConfig.INSTANCE.officerOnHeist || z == null) return;
        int n = spawnPatrol(w, z, VisitorsConfig.INSTANCE.officerStaySeconds * 20);
        if (n <= 0) return;
        for (ServerPlayer p : ShopZones.onlineManagers(w.getServer(), z))
            p.displayClientMessage(Component.translatable("tcgshop.visitor.officer.heist", n).withStyle(ChatFormatting.AQUA), false);
    }

    /** Patrol officers for that shop (heist or event). Returns how many came. */
    public static int spawnPatrol(ServerLevel w, ShopZones.Zone z, int ticks) {
        return spawnPatrol(w, z, ticks, VisitorsConfig.INSTANCE.officerHeistCount);
    }

    public static int spawnPatrol(ServerLevel w, ShopZones.Zone z, int ticks, int count) {
        if (z == null || count <= 0 || !ShopLife.zoneLoaded(w, z)) return 0;
        int have = w.getEntitiesOfClass(OfficerEntity.class, z.box().inflate(48), o -> o.isAlive() && z.id.equals(o.zoneId)).size();
        int want = Math.min(count, MAX_PER_SHOP - have);
        int made = 0;
        for (int i = 0; i < want; i++) {
            Vec3 spot = ShopLife.arrivalSpot(w, z);
            if (spot == null) break;
            OfficerEntity o = TcgEntities.OFFICER.create(w);
            if (o == null) break;
            BlockPos p = BlockPos.containing(spot);
            o.setup("", p, false);
            o.zoneId = z.id;
            o.patrolTicks = Math.max(200, ticks);
            o.moveTo(spot.x, spot.y, spot.z, w.random.nextFloat() * 360f, 0);
            if (!w.addFreshEntity(o)) break;
            w.sendParticles(ParticleTypes.CLOUD, o.getX(), o.getY() + 0.5, o.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            if (made == 0) {
                w.playSound(null, p, SoundEvents.BELL_BLOCK, SoundSource.NEUTRAL, 1.2f, 1.6f);
                NpcLines.speak(o, Component.translatable("tcgshop.visitor.officer.arrive." + w.random.nextInt(3)));
            }
            made++;
        }
        if (made > 0) TcgShop.LOGGER.info("[visitors] {} officer(s) patrol {}'s shop", made, z.ownerName);
        return made;
    }

    /** Patrol mode, every 10 ticks: chase the nearest living thief of that shop. */
    public static void patrolThink(OfficerEntity o, ServerLevel w) {
        ShopZones.Zone z = o.zoneId == null ? null : ShopZones.get(w).byId(o.zoneId);
        if (z == null) { dismiss(o, w); return; }
        if (o.getTarget() instanceof CustomerEntity c && c.isAlive() && !c.isRemoved()) {
            o.setAngry(true);
            return;
        }
        AABB box = z.box().inflate(32);
        CustomerEntity best = null;
        double bd = Double.MAX_VALUE;
        for (CustomerEntity c : w.getEntitiesOfClass(CustomerEntity.class, box, c -> c.isAlive() && c.type() == CustomerEntity.Type.THIEF)) {
            double dd = c.distanceToSqr(o);
            if (dd < bd) { bd = dd; best = c; }
        }
        if (best != null) {
            o.setTarget(best);
            o.setAngry(true);
            if (o.getRandom().nextInt(4) == 0) NpcLines.speak(o, Component.translatable("tcgshop.visitor.officer.chase." + o.getRandom().nextInt(3)));
        } else o.setAngry(false);
    }

    /** Leaves (patrol over, shop gone). */
    public static void dismiss(OfficerEntity o, ServerLevel w) {
        w.sendParticles(ParticleTypes.POOF, o.getX(), o.getY() + 1, o.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
        o.discard();
    }
}
