package dev.tcgshop.entity;

import dev.tcgshop.compat.CobblemonBattles;
import dev.tcgshop.compat.NpcPokemonDuel;
import dev.tcgshop.visitors.VisitorMob;
import dev.tcgshop.visitors.Visitors;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.DoorInteractGoal;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * 2.1.1: the Closing Bell (item.ClosingBellItem). Ring it at ONE visiting NPC (right-click) and it goes away: it drops
 * what it was doing (goals, targets, its shop stroll / visit / offer), picks a land point 64-96 blocks away from the
 * player (customers: away from their shop) and walks there, re-pathing every few seconds and picking a new point when
 * stuck. It despawns only where nobody sees it go: every player is >= 48 blocks away, or is >= 24 blocks away and it is
 * outside their view (> 70 degrees off their look vector or no line of sight). It has to have reached its point (or got
 * 32 blocks from where the bell rang) first; after 3 minutes the "not seen" rule alone is enough; after 6 minutes it goes
 * regardless.
 * <p>
 * Who listens ({@link #eligibleClass}): shop customers (not while paying, in an open deal, or as a thief who already
 * stole / is fleeing), the visitors (Retired Pro, Card Artist, Kid with a binder), the Wandering Collector (not while
 * hunting a thief), the Wholesaler, the Furniture Seller, the CREATive Engineer, the beggar, the black marketeer, the
 * Pokémon trader, the Pack Challenger (2.4.0, not mid-battle) and the Wandering Duelist (only while waiting at his table; his table and chairs are packed up). Never
 * staff, guards / officers, village shopkeepers, Tower masters, gym leaders / trainers, the Mayor, the Challenger, the
 * onboarding NPCs, scalpers or park NPCs.
 * <p>
 * The "leaving" state lives in the entity's vanilla scoreboard tags ({@link #TAG} plus one data tag), so it is saved in
 * the entity NBT and survives a reload (noSave types such as the visitors simply vanish on unload; their visit is already
 * closed). The in-memory walk state is rebuilt from the tag. Classes with their own tick logic call {@link #tick} right
 * after super.tick() and skip their logic while it returns true; customers drive it from their LEAVE state.
 */
public final class ClosingBell {
    /** Present while the NPC is leaving (fast check). */
    public static final String TAG = "tcgshop.bell";
    /** "tcgshop.bell:start:sx:sz:tx:ty:tz" (game time, start x/z, target). */
    private static final String DATA = "tcgshop.bell:";

    public static final int COOLDOWN_TICKS = 60;
    public static final int MIN_DIST = 64, MAX_DIST = 96;
    /** Farther than this from every player: gone even if looked at. */
    public static final double FAR_ALL = 48;
    /** Closer than this to any player: never despawns (unless the absolute cap). */
    public static final double NEAR_MIN = 24;
    public static final double VIEW_ANGLE = 70;
    /** Distance from the ring spot that counts as "walked away" (besides reaching the point). */
    public static final double TRAVELLED = 32;
    public static final long SOFT_TIMEOUT = 20L * 60 * 3, HARD_TIMEOUT = 20L * 60 * 6;
    private static final int REPATH = 60, STUCK_CHECK = 100;
    private static final double SPEED = 1.0;
    public static final int NPC_LINES = 4;

    private static final class Walk {
        long start, lastPath, lastStuckCheck;
        double sx, sz;
        Vec3 target;
        double lastDist = Double.MAX_VALUE;
        boolean reached;
        int stuck;
    }

    private static final Map<Mob, Walk> WALKS = new WeakHashMap<>();

    private ClosingBell() {}

    // ------------------------------------------------------------------ pure rules (selftest "closing_bell")

    /** Is this NPC class one the bell works on at all (other classes: the click goes on as usual)? */
    public static boolean eligibleClass(Class<?> c) {
        if (c == null) return false;
        // explicit refusals first (some of these extend eligible-looking bases)
        for (Class<?> no : List.<Class<?>>of(EmployeeEntity.class, LcsGuardEntity.class, ShopkeeperEntity.class, TowerMasterEntity.class,
                GymLeaderEntity.class, MayorEntity.class, JanitorEntity.class, ChallengerEntity.class, RivalTaunterEntity.class,
                UniqueCollectorEntity.class, ScalperEntity.class))
            if (no.isAssignableFrom(c)) return false;
        for (Class<?> yes : List.<Class<?>>of(CustomerEntity.class, VisitorMob.class, TraderEntity.class, WholesalerEntity.class,
                FurnitureSellerEntity.class, EngineerEntity.class, BeggarEntity.class, BlackMarketEntity.class,
                WanderingDuelistEntity.class, MonTraderEntity.class, PackChallengerEntity.class))
            if (yes.isAssignableFrom(c)) return true;
        return false;
    }

    /**
     * Why a customer cannot be rung out now (lang suffix of tcgshop.bell.busy.*), null = it can. state = its State name.
     * Thieves are left to the theft logic once they stole or run; paying (the register queue / being served) and an
     * open deal window are never interrupted.
     */
    @Nullable
    public static String customerBlock(String state, boolean thief, boolean carriesLoot, boolean inBattle) {
        if (inBattle) return "battle";
        if ("FLEE".equals(state) || (thief && carriesLoot)) return "thief";
        if ("CHECKOUT".equals(state)) return "paying";
        if ("WAIT_DEAL".equals(state)) return "deal";
        return null;
    }

    /**
     * 2.1.1: the full customer rule. Besides {@link #customerBlock(String, boolean, boolean, boolean)}: event visitors
     * (inspector, graded visitors, troublemakers) never listen (their score must reach the event), and a customer already
     * on its way out that has not written its review yet is "already" leaving (ringing it would erase that review).
     */
    @Nullable
    public static String customerBlock(String state, boolean thief, boolean carriesLoot, boolean inBattle, boolean eventVisitor, boolean reviewed) {
        String why = customerBlock(state, thief, carriesLoot, inBattle);
        if (why != null) return why;
        if (eventVisitor) return "event";
        if ("LEAVE".equals(state) && !reviewed) return "already";
        return null;
    }

    /**
     * 2.1.1: may this player ring an NPC that belongs to someone (a shop's customer / visitor, a personal visit, a
     * summoned seller)? hasOwner = it belongs to a player or shop; ringerManages = the ringer is that player or manages
     * that shop (owner / partner); op = server operator. Free roamers (no owner) listen to anyone.
     */
    public static boolean ownerAllows(boolean hasOwner, boolean ringerManages, boolean op) {
        return !hasOwner || ringerManages || op;
    }

    /** Does this one player see it? dist in blocks, angle = degrees between their look vector and the NPC, los = line of sight. */
    public static boolean playerSees(double dist, double angleDeg, boolean los) {
        if (dist < NEAR_MIN) return true;
        if (dist >= FAR_ALL) return false;
        if (angleDeg > VIEW_ANGLE) return false;
        return los;
    }

    /** The despawn decision: age in ticks since the bell, progressed = reached its point or walked TRAVELLED blocks. */
    public static boolean mayDespawn(long age, boolean progressed, boolean seen) {
        if (age >= HARD_TIMEOUT) return true;
        if (seen) return false;
        return progressed || age >= SOFT_TIMEOUT;
    }

    // ------------------------------------------------------------------ state

    public static boolean isLeaving(net.minecraft.world.entity.Entity e) {
        return e.getTags().contains(TAG);
    }

    /**
     * Why this NPC cannot be rung out right now (lang suffix of tcgshop.bell.busy.*), null = it can. Assumes
     * {@link #eligibleClass} already said yes.
     */
    @Nullable
    public static String blockReason(Mob m) {
        if (isLeaving(m)) return "already";
        if (!m.isAlive()) return "busy";
        if (CobblemonBattles.isFighting(m) || NpcPokemonDuel.busy(m)) return "battle";
        if (m instanceof PackChallengerEntity c && c.inBattle()) return "battle"; // 2.4.0
        if (NpcAttention.screenOpen(m)) return "busy"; // 2.4.0: someone has its window open
        if (m instanceof CustomerEntity c) return c.bellBlockReason();
        if (m instanceof Hunter h && h.isHunting()) return "hunting";
        if (m instanceof TraderEntity t && t.robber() != null) return "hunting";
        if (m instanceof WanderingDuelistEntity d && !d.bellEligible()) return "duel";
        return null;
    }

    /**
     * The bell rang at this NPC (server). Returns whether it is now leaving; otherwise tells the player why not.
     */
    public static boolean ring(ServerPlayer p, Mob m) {
        if (!(m.level() instanceof ServerLevel w)) return false;
        String why = blockReason(m);
        if (why == null) why = ownerBlock(w, p, m); // 2.1.1: someone else's customer / visit / seller: not yours to send away
        if (why != null) {
            p.displayClientMessage(Component.translatable("tcgshop.bell.busy." + why, m.getDisplayName()).withStyle(ChatFormatting.GRAY), true);
            return false;
        }
        Vec3 from = p.position();
        // the NPC's own way out first (goods back, deal window closed, visit / offers ended...)
        if (m instanceof CustomerEntity c) {
            if (!c.bellLeave()) {
                p.displayClientMessage(Component.translatable("tcgshop.bell.busy.busy", m.getDisplayName()).withStyle(ChatFormatting.GRAY), true);
                return false;
            }
            BlockPos core = c.bellShopCore();
            if (core != null) from = core.getCenter();
        } else if (m instanceof VisitorMob v) {
            Visitors.releaseForBell(w.getServer(), v);
            v.setEmote(TcgNpc.EMOTE_NONE);
        } else if (m instanceof TraderEntity t) {
            t.endShopVisit();
            // he may be inside the shop: keep opening doors on the way out (he has the door goal)
            if (t.getNavigation() instanceof net.minecraft.world.entity.ai.navigation.GroundPathNavigation nav) nav.setCanOpenDoors(true);
        } else if (m instanceof WanderingDuelistEntity d) {
            d.bellPackUp();
        } else if (m instanceof MonTraderEntity) {
            dev.tcgshop.cobblemon.MonTrades.endVisit(m.getUUID());
            var speed = m.getAttribute(Attributes.MOVEMENT_SPEED);
            if (speed != null && speed.getBaseValue() < 0.2) speed.setBaseValue(0.25); // he stands still by design
        }
        start(w, m, from, p);
        w.playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 0.6f, 1.7f);
        NpcLines.speak(m, Component.translatable("tcgshop.bell.npc." + m.getRandom().nextInt(NPC_LINES)));
        p.displayClientMessage(Component.translatable("tcgshop.bell.leaving", m.getDisplayName()).withStyle(ChatFormatting.GOLD), true);
        return true;
    }

    /**
     * 2.1.1: "not_yours" when the NPC belongs to another player or shop (see {@link #ownerAllows}), else null: a shop's
     * customer or the Pokémon trader at a shop (its managers), a player's visitor (the visit owner), a Furniture Seller /
     * Black Marketeer summoned for a player, the Wandering Collector lingering at a shop (its managers).
     */
    @Nullable
    static String ownerBlock(ServerLevel w, ServerPlayer p, Mob m) {
        java.util.UUID me = p.getUUID();
        java.util.UUID zone = null, player = null;
        if (m instanceof CustomerEntity c) zone = c.zoneId();
        else if (m instanceof TraderEntity t) zone = t.shopZone();
        else if (m instanceof MonTraderEntity) zone = dev.tcgshop.cobblemon.MonTrades.liveZone(m.getUUID());
        else if (m instanceof VisitorMob v) player = Visitors.visitOwner(w.getServer(), v);
        else if (m instanceof FurnitureSellerEntity f) player = f.forPlayer();
        else if (m instanceof BlackMarketEntity b) player = b.forPlayer();
        dev.tcgshop.shop.ShopZones.Zone z = zone == null ? null : dev.tcgshop.shop.ShopZones.get(w).byId(zone);
        boolean hasOwner = z != null || player != null;
        boolean manages = (z != null && z.canManage(me)) || me.equals(player);
        return ownerAllows(hasOwner, manages, p.hasPermissions(2)) ? null : "not_yours";
    }

    /** Puts the NPC in the leaving state: tag, goals and targets dropped, a far point away from {@code from}. */
    private static void start(ServerLevel w, Mob m, Vec3 from, @Nullable Player p) {
        NpcAttention.release(m);
        stripGoals(m);
        if (m.isPassenger() && !(m instanceof CustomerEntity)) m.stopRiding(); // customers stand up through their own leave()
        Vec3 dir = m.position().subtract(from).multiply(1, 0, 1);
        if (dir.lengthSqr() < 0.25 && p != null) dir = p.getLookAngle().multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(m.getRandom().nextDouble() - 0.5, 0, m.getRandom().nextDouble() - 0.5);
        Walk k = new Walk();
        k.start = w.getGameTime();
        k.sx = m.getX();
        k.sz = m.getZ();
        k.target = pickTarget(w, m, dir.normalize(), MIN_DIST + m.getRandom().nextInt(MAX_DIST - MIN_DIST + 1));
        k.lastPath = Long.MIN_VALUE / 2;
        k.lastStuckCheck = k.start;
        WALKS.put(m, k);
        m.addTag(TAG);
        writeData(m, k);
        m.getNavigation().stop();
    }

    /** Selftest only: puts it in the leaving state as if rung from {@code from} (no player); returns its target. */
    static Vec3 debugStart(ServerLevel w, Mob m, Vec3 from) {
        start(w, m, from, null);
        return WALKS.get(m).target;
    }

    /** Stops its goals (keeps floating and door opening) and its targets; no stroll restriction. */
    private static void stripGoals(Mob m) {
        m.setTarget(null);
        m.clearRestriction();
        var acc = (dev.tcgshop.mixin.MobEntityAccessor) m;
        acc.tcgshop$goalSelector().removeAllGoals(g -> !(g instanceof FloatGoal) && !(g instanceof DoorInteractGoal));
        acc.tcgshop$targetSelector().removeAllGoals(g -> true);
    }

    /** A land point about {@code dist} blocks along dir (turning a little when it is water / lava), or the plain point. */
    private static Vec3 pickTarget(ServerLevel w, Mob m, Vec3 dir, int dist) {
        RandomSource r = m.getRandom();
        Vec3 fallback = null;
        for (int attempt = 0; attempt < 10; attempt++) {
            double turn = attempt == 0 ? 0 : Math.toRadians((attempt % 2 == 0 ? 1 : -1) * (12 * ((attempt + 1) / 2) + r.nextInt(8)));
            double cos = Math.cos(turn), sin = Math.sin(turn);
            double dx = dir.x * cos - dir.z * sin, dz = dir.x * sin + dir.z * cos;
            int x = Mth.floor(m.getX() + dx * dist), z = Mth.floor(m.getZ() + dz * dist);
            BlockPos probe = new BlockPos(x, m.getBlockY(), z);
            if (!w.hasChunkAt(probe)) { // not loaded: cannot check, the partial paths still lead that way
                if (fallback == null) fallback = new Vec3(x + 0.5, m.getY(), z + 0.5);
                continue;
            }
            int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos ground = new BlockPos(x, y - 1, z);
            Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
            if (fallback == null) fallback = at;
            if (!w.getFluidState(ground).isEmpty() || !w.getFluidState(ground.above()).isEmpty()) continue;
            if (w.getBlockState(ground).isAir()) continue;
            return at;
        }
        return fallback != null ? fallback : m.position().add(dir.scale(dist));
    }

    private static void writeData(Mob m, Walk k) {
        m.getTags().removeIf(t -> t.startsWith(DATA));
        m.addTag(DATA + k.start + ":" + Mth.floor(k.sx) + ":" + Mth.floor(k.sz) + ":" + Mth.floor(k.target.x) + ":"
                + Mth.floor(k.target.y) + ":" + Mth.floor(k.target.z));
    }

    /** The walk state (rebuilt from the tags after a reload: goals stripped again, target kept). */
    private static Walk walk(ServerLevel w, Mob m) {
        Walk k = WALKS.get(m);
        if (k != null) return k;
        k = new Walk();
        k.start = w.getGameTime();
        k.sx = m.getX();
        k.sz = m.getZ();
        for (String t : m.getTags()) {
            if (!t.startsWith(DATA)) continue;
            try {
                String[] s = t.substring(DATA.length()).split(":");
                k.start = Math.min(w.getGameTime(), Long.parseLong(s[0]));
                k.sx = Integer.parseInt(s[1]) + 0.5;
                k.sz = Integer.parseInt(s[2]) + 0.5;
                k.target = new Vec3(Integer.parseInt(s[3]) + 0.5, Integer.parseInt(s[4]), Integer.parseInt(s[5]) + 0.5);
            } catch (RuntimeException ignored) {
                // a hand-edited tag: start over from here
            }
            break;
        }
        if (k.target == null) {
            Vec3 dir = new Vec3(m.getX() - k.sx, 0, m.getZ() - k.sz);
            if (dir.lengthSqr() < 1e-4) dir = new Vec3(m.getRandom().nextDouble() - 0.5, 0, m.getRandom().nextDouble() - 0.5);
            k.target = pickTarget(w, m, dir.normalize(), MIN_DIST);
        }
        k.lastPath = Long.MIN_VALUE / 2;
        k.lastStuckCheck = w.getGameTime();
        WALKS.put(m, k);
        stripGoals(m);
        writeData(m, k);
        return k;
    }

    // ------------------------------------------------------------------ ticking

    /**
     * For NPC classes with their own tick logic: call right after super.tick(); while it returns true the NPC is leaving
     * and its own logic must be skipped. Works every 5 ticks; may discard the NPC.
     */
    public static boolean tick(Mob m) {
        if (!isLeaving(m)) return false;
        if (!(m.level() instanceof ServerLevel)) return true;
        if ((m.tickCount + m.getId()) % 5 == 0) {
            drive(m);
            checkDespawn(m);
        }
        return true;
    }

    /** Walks it toward its far point (re-path every few seconds, new point when stuck, keeps going once there). */
    public static void drive(Mob m) {
        if (!(m.level() instanceof ServerLevel w) || !m.isAlive()) return;
        Walk k = walk(w, m);
        long now = w.getGameTime();
        NpcAttention.release(m);
        double dist = Math.sqrt(m.distanceToSqr(k.target.x, m.getY(), k.target.z));
        boolean retarget = false;
        Vec3 dir = new Vec3(k.target.x - m.getX(), 0, k.target.z - m.getZ());
        if (dist < 4) { // there: keep walking the same way (it only vanishes unseen)
            k.reached = true;
            retarget = true;
        } else if (now - k.lastStuckCheck >= STUCK_CHECK) {
            if (k.lastDist - dist < 1.5) { // no progress for 5 s: turn 60-150 degrees and try another point
                k.stuck++;
                double turn = Math.toRadians((m.getRandom().nextBoolean() ? 1 : -1) * (60 + m.getRandom().nextInt(91)));
                dir = new Vec3(dir.x * Math.cos(turn) - dir.z * Math.sin(turn), 0, dir.x * Math.sin(turn) + dir.z * Math.cos(turn));
                retarget = true;
            }
            k.lastDist = dist;
            k.lastStuckCheck = now;
        }
        if (retarget) {
            if (dir.lengthSqr() < 1e-4) dir = new Vec3(m.getX() - k.sx, 0, m.getZ() - k.sz);
            if (dir.lengthSqr() < 1e-4) dir = new Vec3(1, 0, 0);
            k.target = pickTarget(w, m, dir.normalize(), k.reached ? 32 : MIN_DIST / 2 + m.getRandom().nextInt(MIN_DIST / 2));
            k.lastDist = Double.MAX_VALUE;
            k.lastPath = Long.MIN_VALUE / 2;
            writeData(m, k);
        }
        if (now - k.lastPath >= REPATH || (m.getNavigation().isDone() && now - k.lastPath >= 10)) {
            m.getNavigation().moveTo(k.target.x, k.target.y, k.target.z, SPEED); // partial paths lead the way when it is far
            k.lastPath = now;
        }
    }

    /** Despawns it when the rules allow (checked about once a second). Returns whether it was removed. */
    public static boolean checkDespawn(Mob m) {
        if (!(m.level() instanceof ServerLevel w) || !m.isAlive()) return false;
        if ((m.tickCount + m.getId()) % 20 >= 5) return false;
        Walk k = walk(w, m);
        long age = w.getGameTime() - k.start;
        boolean seen = anyoneSees(w, m);
        double dx = m.getX() - k.sx, dz = m.getZ() - k.sz;
        boolean progressed = k.reached || dx * dx + dz * dz >= TRAVELLED * TRAVELLED;
        if (!mayDespawn(age, progressed, seen)) return false;
        if (seen) w.sendParticles(ParticleTypes.POOF, m.getX(), m.getY() + 1, m.getZ(), 10, 0.3, 0.5, 0.3, 0.02); // the 6-minute cap
        WALKS.remove(m);
        m.discard();
        return true;
    }

    private static boolean anyoneSees(ServerLevel w, Mob m) {
        Vec3 eye = m.getEyePosition();
        for (ServerPlayer p : w.players()) {
            if (p.isSpectator()) continue;
            double dist = Math.sqrt(p.distanceToSqr(m));
            if (dist >= FAR_ALL) continue;
            double angle = 180;
            Vec3 to = eye.subtract(p.getEyePosition());
            if (to.lengthSqr() > 1e-6) {
                double cos = Mth.clamp(p.getViewVector(1f).normalize().dot(to.normalize()), -1, 1);
                angle = Math.toDegrees(Math.acos(cos));
            }
            boolean los = dist < NEAR_MIN || (angle <= VIEW_ANGLE && p.hasLineOfSight(m));
            if (playerSees(dist, angle, los)) return true;
        }
        return false;
    }
}
