package dev.tcgshop.shop;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonWild;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F5): the Pokémon Repeller (50,000,000 at the Furniture Seller / phone Furniture app, category "shop"). Keeps
 * WILD Cobblemon Pokémon out of the shop and its surroundings. Cobblemon is optional: wild Pokémon are recognised by the
 * entity type id {@code cobblemon:pokemon} and reflection ({@link CobblemonWild}); without Cobblemon the machine still
 * exists, can be bought and placed, and says it has nothing to do.
 * <ul>
 *   <li><b>Where:</b> placed inside a shop its placer owns or is a partner of ({@link #placeProblem}); it works only while
 *       that is true. <b>One per shop:</b> a second one can't be placed where one is loaded; if two still end up in the
 *       same shop only the oldest works and the other shows "spare".</li>
 *   <li><b>Area:</b> the shop's zone plus {@link CleanConfig#repellerMargin} blocks around it (default 16) in every
 *       direction.</li>
 *   <li><b>Shooing (every 0.5 s):</b> each wild Pokémon in the area is sent walking away from the shop (navigation
 *       target past the area's edge plus a gentle outward nudge, with purple sparks). One still inside the shop itself
 *       after {@link #STUCK_INSIDE_TICKS}, or still anywhere in the area after {@link #STUCK_AREA_TICKS}, is stuck: it is
 *       despawned with a puff (never killed, so no drops and no experience).</li>
 *   <li><b>Spawns:</b> a wild Pokémon that appears in the area (a natural spawn, or one loading with its chunk) is checked
 *       on the next tick (so its owner / tags / battle state are settled) and removed right away.</li>
 *   <li><b>Never touched</b> ({@link CobblemonWild#isRepellable}): owned / player / NPC Pokémon, sent-out and battle
 *       Pokémon, Pokémon in a battle, ridden or leashed ones, anything with a name tag or nickname, and the mod's own
 *       Pokémon (event actors, mascots, ranch residents, mansion Pokémon, the tutorial Meowth: every "tcgshop*" tag).</li>
 * </ul>
 */
public final class PokemonRepeller {
    public static final int STATE_ACTIVE = 0, STATE_NO_SHOP = 1, STATE_SPARE = 2, STATE_DORMANT = 3, STATE_NO_COBBLEMON = 4, STATE_DISABLED = 5;
    /** A wild Pokémon still inside the shop zone this many game ticks (8 s) after the repeller first saw it there is despawned. */
    static final long STUCK_INSIDE_TICKS = 160L;
    /** A wild Pokémon still anywhere in the protected area this many game ticks (30 s) is despawned. */
    static final long STUCK_AREA_TICKS = 600L;
    /** A SEEN entry not refreshed for this many game ticks (5 s) left the area (or despawned) and is forgotten. */
    private static final long STALE_TICKS = 100L;
    /** After a failure the machine waits this long (wall clock) before it is evaluated again. */
    private static final long RETRY_MS = 60_000L;
    /** Most fresh Pokémon queued for the next-tick spawn check (a huge chunk load just checks the first ones; the sweep does the rest). */
    private static final int FRESH_MAX = 512;

    public static final PokemonRepellerBlock BLOCK = Registry.register(BuiltInRegistries.BLOCK, id(),
            new PokemonRepellerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_PURPLE).strength(2.5f, 1200f).sound(SoundType.METAL)
                    .noOcclusion().pushReaction(PushReaction.BLOCK).lightLevel(s -> s.getValue(PokemonRepellerBlock.ACTIVE) ? 9 : 2)));
    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM, id(),
            new PokemonRepellerBlock.RepellerItem(BLOCK, new Item.Properties().stacksTo(1).rarity(Rarity.EPIC)));
    public static final BlockEntityType<PokemonRepellerBlock.RepellerEntity> BE = Registry.register(BuiltInRegistries.BLOCK_ENTITY_TYPE, id(),
            BlockEntityType.Builder.of(PokemonRepellerBlock.RepellerEntity::new, BLOCK).build(null));

    /** Loaded repellers (server thread only), tracked from the block entity's setLevel / setRemoved. */
    private static final Set<PokemonRepellerBlock.RepellerEntity> SERVER = Collections.newSetFromMap(new IdentityHashMap<>());
    /**
     * 1.5.0: the tick's copy of SERVER (same order as a fresh copy), rebuilt only after SERVER changed instead of a new
     * list every tick. Never mutated in place, so a repeller (un)tracked during the loop is still safe and seen next tick.
     */
    private static PokemonRepellerBlock.RepellerEntity[] serverSnap = new PokemonRepellerBlock.RepellerEntity[0];
    private static boolean serverDirty;
    /**
     * Wild Pokémon seen in a protected area: uuid -> {first seen in the area, first seen inside the shop (0 = not), last seen},
     * in overworld game ticks (they stop while the game is paused, frozen or stalled, so a pause never judges them stuck).
     */
    private static final Map<UUID, long[]> SEEN = new HashMap<>();
    /** Pokémon entities that just joined a level, checked on the next tick. */
    private static final List<Entity> FRESH = new ArrayList<>();
    private static int ticks;

    private PokemonRepeller() {}

    private static ResourceLocation id() {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "pokemon_repeller");
    }

    /** From CleanBlocks.init (TcgShop.init): registers the machine (class load) and its server hooks. */
    public static void init() {
        ServerEvents.TICK_END.register(PokemonRepeller::tick);
        ServerEvents.ENTITY_LOAD.register((entity, world) -> {
            if (SERVER.isEmpty() || FRESH.size() >= FRESH_MAX || !CleanConfig.INSTANCE.repellerEnabled) return;
            if (CobblemonWild.isPokemon(entity)) FRESH.add(entity);
        });
        ServerEvents.STOPPED.register(s -> {
            SERVER.clear();
            serverSnap = new PokemonRepellerBlock.RepellerEntity[0]; // 1.5.0: the tick copy must not keep the stopped world alive
            serverDirty = false;
            SEEN.clear();
            FRESH.clear();
        });
    }

    // ------------------------------------------------------------------ catalog / price

    /** Is this the repeller (sold by the Furniture Seller / phone app at {@link #price})? */
    public static boolean isCatalog(ResourceLocation id) {
        return id != null && id.equals(id());
    }

    /** The repeller's price (CleanConfig.repellerPrice; a fixed itemPrices entry in tcgshop-economy.json overrides it). */
    public static long price() {
        return CleanConfig.INSTANCE.repellerPrice;
    }

    // ------------------------------------------------------------------ tracking

    static void track(PokemonRepellerBlock.RepellerEntity be) {
        if (SERVER.add(be)) serverDirty = true; // 1.5.0: the tick copy is rebuilt
    }

    static void untrack(PokemonRepellerBlock.RepellerEntity be) {
        if (SERVER.remove(be)) serverDirty = true;
        if (SERVER.isEmpty()) serverSnap = new PokemonRepellerBlock.RepellerEntity[0]; // 1.5.0: don't keep removed ones (and their level) alive
    }

    // ------------------------------------------------------------------ placing

    /** Why the repeller can't be placed there (null = it can). */
    @Nullable
    static Component placeProblem(ServerLevel w, BlockPos pos, ServerPlayer p) {
        ShopZones.Zone z = ShopZones.get(w).at(pos); // active shops only
        if (z == null) return Component.translatable("tcgshop.repeller.need_shop").withStyle(ChatFormatting.RED);
        if (!z.canManage(p.getUUID()) && !(p.isCreative() && p.hasPermissions(2)))
            return Component.translatable("tcgshop.repeller.not_yours").withStyle(ChatFormatting.RED);
        for (PokemonRepellerBlock.RepellerEntity o : SERVER)
            if (!o.isRemoved() && o.getLevel() == w && z.contains(o.getBlockPos()))
                return Component.translatable("tcgshop.repeller.one_per_shop").withStyle(ChatFormatting.RED);
        return null;
    }

    static void placed(ServerLevel w, PokemonRepellerBlock.RepellerEntity be, @Nullable LivingEntity placer) {
        if (placer != null) {
            be.owner = placer.getUUID();
            be.ownerName = placer.getName().getString();
            // a creative op placing it in a shop they don't manage: it works for that shop's owner
            ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
            if (z != null && !z.canManage(placer.getUUID())) {
                be.owner = z.owner;
                be.ownerName = z.ownerName == null ? "" : z.ownerName;
            }
        }
        be.placedAt = System.currentTimeMillis();
        be.state = -1;
        be.lastEval = 0;
        be.retryAt = 0;
        be.setChanged();
        if (placer instanceof ServerPlayer sp) {
            Component msg = !CleanConfig.INSTANCE.repellerEnabled // same order as state(): disabled, then no Cobblemon
                    ? Component.translatable("tcgshop.repeller.status_disabled").withStyle(ChatFormatting.GRAY)
                    : !CobblemonWild.available()
                    ? Component.translatable("tcgshop.repeller.placed_idle").withStyle(ChatFormatting.YELLOW)
                    : Component.translatable("tcgshop.repeller.placed", CleanConfig.INSTANCE.repellerMargin).withStyle(ChatFormatting.LIGHT_PURPLE);
            sp.displayClientMessage(msg, false);
        }
        w.playSound(null, be.getBlockPos(), SoundEvents.BEACON_POWER_SELECT, SoundSource.BLOCKS, 0.6f, 1.4f);
    }

    // ------------------------------------------------------------------ state

    private static int state(ServerLevel w, PokemonRepellerBlock.RepellerEntity be, @Nullable ShopZones.Zone z) {
        if (z == null) { // ShopZones.at sees active shops only: a dormant one (core picked up) is in dormant()
            for (ShopZones.Zone d : ShopZones.get(w).dormant())
                if (d.contains(be.getBlockPos()) && be.owner != null && d.canManage(be.owner)) return STATE_DORMANT;
            return STATE_NO_SHOP;
        }
        if (be.owner == null || !z.canManage(be.owner)) return STATE_NO_SHOP;
        if (z.dormant) return STATE_DORMANT;
        if (primary(w, z) != be) return STATE_SPARE;
        if (!CleanConfig.INSTANCE.repellerEnabled) return STATE_DISABLED;
        if (CobblemonWild.type() == null) return STATE_NO_COBBLEMON;
        return STATE_ACTIVE;
    }

    /** The repeller that works in z: the oldest eligible one loaded there. */
    private static PokemonRepellerBlock.RepellerEntity primary(ServerLevel w, ShopZones.Zone z) {
        PokemonRepellerBlock.RepellerEntity best = null;
        for (PokemonRepellerBlock.RepellerEntity o : SERVER) {
            if (o.isRemoved() || o.getLevel() != w || o.owner == null || !z.contains(o.getBlockPos()) || !z.canManage(o.owner)) continue;
            if (best == null || o.placedAt < best.placedAt
                    || (o.placedAt == best.placedAt && o.getBlockPos().asLong() < best.getBlockPos().asLong())) best = o;
        }
        return best;
    }

    /** A click on the machine: its status. */
    static void status(ServerPlayer p, PokemonRepellerBlock.RepellerEntity be) {
        if (!(be.getLevel() instanceof ServerLevel w)) return;
        ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
        Component msg = switch (state(w, be, z)) {
            case STATE_NO_SHOP -> Component.translatable("tcgshop.repeller.status_no_shop", be.ownerName).withStyle(ChatFormatting.RED);
            case STATE_SPARE -> Component.translatable("tcgshop.repeller.status_spare").withStyle(ChatFormatting.YELLOW);
            case STATE_DORMANT -> Component.translatable("tcgshop.repeller.status_dormant").withStyle(ChatFormatting.YELLOW);
            case STATE_DISABLED -> Component.translatable("tcgshop.repeller.status_disabled").withStyle(ChatFormatting.GRAY);
            case STATE_NO_COBBLEMON -> Component.translatable("tcgshop.repeller.status_no_cobblemon").withStyle(ChatFormatting.GRAY);
            default -> Component.translatable("tcgshop.repeller.status", CleanConfig.INSTANCE.repellerMargin, be.shooed, be.removed)
                    .withStyle(ChatFormatting.LIGHT_PURPLE);
        };
        p.displayClientMessage(msg, true);
    }

    // ------------------------------------------------------------------ server tick

    /** 1.5.0: SERVER as the tick walks it: copied only when the set changed (was a new ArrayList every tick). */
    private static PokemonRepellerBlock.RepellerEntity[] tickCopy() {
        if (serverDirty) {
            serverSnap = SERVER.toArray(new PokemonRepellerBlock.RepellerEntity[0]);
            serverDirty = false;
        }
        return serverSnap;
    }

    /** 1.5.0, for the selftest: the tick copy equals a fresh copy of SERVER (same entries, same order). */
    static boolean tickCopyMatches() {
        return java.util.Arrays.asList(tickCopy()).equals(new ArrayList<>(SERVER));
    }

    private static void tick(MinecraftServer server) {
        if (!FRESH.isEmpty()) checkFresh(server);
        if (SERVER.isEmpty()) {
            if (!SEEN.isEmpty()) SEEN.clear();
            return;
        }
        ticks++;
        boolean sweep = ticks % 10 == 0;
        long now = System.currentTimeMillis();
        long gt = server.overworld().getGameTime();
        // forget the ones that left the area (or despawned) BEFORE judging anyone, so a stale entry is restarted, not judged
        if (sweep && !SEEN.isEmpty()) SEEN.values().removeIf(t -> gt - t[2] > STALE_TICKS || gt < t[2]);
        for (PokemonRepellerBlock.RepellerEntity be : tickCopy()) {
            if (be.isRemoved() || !(be.getLevel() instanceof ServerLevel w) || w.getServer() != server) continue;
            // back-off after a failure (kept apart from the rollback guard below; a rolled-back clock ends it early)
            if (be.retryAt != 0) {
                if (now < be.retryAt && be.retryAt - now <= RETRY_MS) continue;
                be.retryAt = 0;
                be.lastEval = 0;
            }
            try {
                if (now - be.lastEval >= 1000 || now < be.lastEval) {
                    be.lastEval = now;
                    evaluate(w, be);
                }
                if (sweep && be.state == STATE_ACTIVE && be.area != null) sweep(w, be, gt);
            } catch (Exception e) {
                be.state = -1;
                be.area = null;
                be.retryAt = now + RETRY_MS; // don't retry (and log) the same failure every tick
                TcgShop.LOGGER.error("[repeller] Pokémon repeller at {} failed; retrying in 60 s", be.getBlockPos(), e);
            }
        }
    }

    /** Every second: the machine's state, its shop and protected area; the ACTIVE light follows. */
    private static void evaluate(ServerLevel w, PokemonRepellerBlock.RepellerEntity be) {
        ShopZones.Zone z = ShopZones.get(w).at(be.getBlockPos());
        int st = state(w, be, z);
        be.state = st;
        if (st == STATE_ACTIVE && z != null) {
            be.zoneId = z.id;
            be.area = z.box().inflate(Math.max(0, CleanConfig.INSTANCE.repellerMargin));
        } else {
            be.zoneId = null;
            be.area = null;
        }
        BlockState s = w.getBlockState(be.getBlockPos());
        boolean on = st == STATE_ACTIVE;
        if (s.is(BLOCK) && s.getValue(PokemonRepellerBlock.ACTIVE) != on) {
            w.setBlock(be.getBlockPos(), s.setValue(PokemonRepellerBlock.ACTIVE, on), 3);
            if (on) w.playSound(null, be.getBlockPos(), SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 0.5f, 1.6f);
        }
    }

    /** Every 0.5 s: shoo every wild Pokémon in the protected area, despawn the stuck ones. */
    private static void sweep(ServerLevel w, PokemonRepellerBlock.RepellerEntity be, long now) { // now = overworld game ticks
        ShopZones.Zone z = be.zoneId == null ? null : ShopZones.get(w).byId(be.zoneId);
        if (z == null) return;
        AABB area = be.area;
        List<Entity> mons = w.getEntities((Entity) null, area, CobblemonWild::isRepellable);
        boolean changed = false;
        for (Entity e : mons) {
            boolean inShop = z.contains(e.blockPosition());
            long[] t = SEEN.get(e.getUUID());
            if (t == null) {
                SEEN.put(e.getUUID(), t = new long[]{now, inShop ? now : 0, now});
                be.shooed++;
                changed = true;
            }
            t[2] = now;
            if (inShop && t[1] == 0) t[1] = now;
            else if (!inShop) t[1] = 0;
            if ((t[1] != 0 && now - t[1] >= STUCK_INSIDE_TICKS) || now - t[0] >= STUCK_AREA_TICKS) {
                despawn(w, e);
                SEEN.remove(e.getUUID());
                be.removed++;
                changed = true;
            } else shoo(w, e, z.box(), area, inShop);
        }
        if (changed) be.setChanged();
    }

    /** Sends the Pokémon walking out of the area: a navigation target past its edge plus a gentle outward nudge. */
    private static void shoo(ServerLevel w, Entity e, AABB shop, AABB area, boolean inShop) {
        Vec3 c = shop.getCenter(), p = e.position();
        double dx = p.x - c.x, dz = p.z - c.z, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.3) {
            double a = w.random.nextDouble() * Math.PI * 2;
            dx = Math.cos(a);
            dz = Math.sin(a);
        } else {
            dx /= len;
            dz /= len;
        }
        // distance along (dx, dz) to the area's edge, then 4 blocks more
        double tx = dx > 1e-4 ? (area.maxX - p.x) / dx : dx < -1e-4 ? (area.minX - p.x) / dx : Double.MAX_VALUE;
        double tz = dz > 1e-4 ? (area.maxZ - p.z) / dz : dz < -1e-4 ? (area.minZ - p.z) / dz : Double.MAX_VALUE;
        double dist = Math.max(0, Math.min(tx, tz)) + 4;
        if (e instanceof Mob m) m.getNavigation().moveTo(p.x + dx * dist, p.y, p.z + dz * dist, inShop ? 1.4 : 1.2);
        if (e.onGround() || e.isInWater() || e.isNoGravity()) {
            double k = inShop ? 0.18 : 0.1;
            e.push(dx * k, 0, dz * k);
            e.hurtMarked = true; // send the new motion to clients
        }
        if (w.random.nextInt(3) == 0)
            w.sendParticles(ParticleTypes.WITCH, p.x, p.y + e.getBbHeight() * 0.6, p.z, 3, e.getBbWidth() * 0.4, 0.2, e.getBbWidth() * 0.4, 0.01);
    }

    /** Gentle removal: a puff and a soft sound, no death (no drops, no experience). */
    private static void despawn(ServerLevel w, Entity e) {
        Vec3 p = e.position();
        w.sendParticles(ParticleTypes.POOF, p.x, p.y + e.getBbHeight() * 0.5, p.z, 10, e.getBbWidth() * 0.4, e.getBbHeight() * 0.3, e.getBbWidth() * 0.4, 0.02);
        w.sendParticles(ParticleTypes.WITCH, p.x, p.y + e.getBbHeight() * 0.5, p.z, 8, e.getBbWidth() * 0.4, e.getBbHeight() * 0.3, e.getBbWidth() * 0.4, 0.02);
        w.playSound(null, BlockPos.containing(p), SoundEvents.CHORUS_FRUIT_TELEPORT, SoundSource.NEUTRAL, 0.35f, 1.5f);
        e.discard();
    }

    /** Next tick after they joined a level: wild Pokémon that appeared inside an active repeller's area are removed. */
    private static void checkFresh(MinecraftServer server) {
        List<Entity> list = new ArrayList<>(FRESH);
        FRESH.clear();
        for (Entity e : list) {
            if (e.isRemoved() || !(e.level() instanceof ServerLevel w) || w.getServer() != server) continue;
            PokemonRepellerBlock.RepellerEntity be = guarding(w, e.position());
            if (be == null || !CobblemonWild.isRepellable(e)) continue;
            despawn(w, e);
            SEEN.remove(e.getUUID());
            be.removed++;
            be.setChanged();
        }
    }

    /** The active repeller whose protected area contains that point, or null. */
    @Nullable
    private static PokemonRepellerBlock.RepellerEntity guarding(ServerLevel w, Vec3 at) {
        for (PokemonRepellerBlock.RepellerEntity be : SERVER)
            if (!be.isRemoved() && be.getLevel() == w && be.state == STATE_ACTIVE && be.area != null && be.area.contains(at)) return be;
        return null;
    }
}
