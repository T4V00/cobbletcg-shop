package dev.tcgshop.theft;

import dev.tcgshop.compat.TrainerBattle;
import dev.tcgshop.entity.CollectorHunt;
import dev.tcgshop.entity.LcsGuardEntity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.world.npcshop.NpcShopState;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): the village card shop guards' brain ({@link LcsGuardEntity} calls {@link #think} every 10 ticks).
 * <ul>
 *   <li>Open case of its shop: chase the thief while within follow range (updates the case's lastNear; the escape timers run
 *       in ShopTheft), pause while the thief battles a guard (Cobblemon stand-down).</li>
 *   <li>No case: attack Wanted players within wantedAggroRange of its post, otherwise walk back to its post.</li>
 * </ul>
 * Loaded guards are indexed per shop in memory (no entity scans); their block edits are kept per shop (the guards are never
 * saved) and put back when the case closes, or handed to PendingRestores on server stop.
 */
public final class LcsGuards {
    private LcsGuards() {}

    /** Stand-down teams: level-less sets (TrainerBattle.teamFromPool adds the level). Original competitive sets. */
    static final List<String> POOL = List.of(
            "arcanine nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=flareblitz,extremespeed,wildcharge,closecombat|atk,spe",
            "lucario nature=jolly ability=justified held_item=cobblemon:life_orb moves=closecombat,meteormash,extremespeed,swordsdance|atk,spe",
            "machamp nature=adamant ability=noguard held_item=cobblemon:assault_vest moves=dynamicpunch,knockoff,stoneedge,bulletpunch|atk,hp",
            "houndoom nature=timid ability=flashfire held_item=cobblemon:life_orb moves=darkpulse,flamethrower,sludgebomb,nastyplot|spa,spe",
            "granbull nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=playrough,earthquake,closecombat,thunderwave|atk,hp",
            "luxray nature=adamant ability=intimidate held_item=cobblemon:choice_band moves=wildcharge,crunch,icefang,superpower|atk,spe",
            "mabosstiff nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=crunch,psychicfangs,firefang,wildcharge|atk,hp",
            "gallade nature=jolly ability=sharpness held_item=cobblemon:life_orb moves=sacredsword,psychocut,leafblade,swordsdance|atk,spe",
            "corviknight nature=impish ability=pressure held_item=cobblemon:leftovers moves=bravebird,bodypress,roost,bulkup|hp,def",
            "pawmot nature=jolly ability=ironfist held_item=cobblemon:focus_sash moves=doubleshock,closecombat,machpunch,icepunch|atk,spe");

    /** Speech line counts (tcgshop.theft.line.<cat>.<n>). */
    static final Map<String, Integer> LINES = Map.of("alarm", 4, "chase", 5, "wanted", 3, "stand_down", 3, "won", 3,
            "post", 3, "reinforce", 3);

    private static final Map<String, List<LcsGuardEntity>> LOADED = new HashMap<>();
    private static final Map<String, List<CollectorHunt.Edit>> EDITS = new HashMap<>();
    private static final Map<String, ResourceKey<Level>> EDIT_LEVEL = new HashMap<>();

    static void register() {
        dev.masterball.api.platform.event.ServerEvents.STOPPING.register(LcsGuards::stopping);
    }

    // ------------------------------------------------------------------ spawning

    /**
     * Spawns a guard of that shop at `at` (its post) and returns it. Does NOT call NpcShopState.addGuard (the caller does;
     * reinforcements do it here in {@link #reinforce}).
     */
    public static LcsGuardEntity spawn(ServerLevel w, NpcShopState.Shop shop, BlockPos at, boolean crossbow) {
        return spawnAt(w, shop.id, at, crossbow);
    }

    static LcsGuardEntity spawnAt(ServerLevel w, String shopId, BlockPos at, boolean crossbow) {
        LcsGuardEntity g = TcgEntities.LCS_GUARD.create(w);
        if (g == null) throw new IllegalStateException("lcs_guard entity type missing");
        g.setup(shopId, at, crossbow);
        g.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, w.random.nextFloat() * 360f, 0);
        w.addFreshEntity(g);
        track(g);
        return g;
    }

    /**
     * Reinforcements for a robbed shop: reinforceCount more guards at the shop's reinforce spot, up to maxGuards loaded in
     * all. Returns how many came.
     */
    static int reinforce(MinecraftServer s, TheftCase.Case c) {
        String shopId = c.shopId();
        ServerLevel w = TheftCase.level(s, c.dim);
        if (shopId == null || w == null) return 0;
        NpcShopState.Shop shop;
        try { shop = NpcShopState.get(w).byId(shopId); } catch (Throwable t) { return 0; }
        if (shop == null) return 0;
        BlockPos at = shop.reinforce != null ? shop.reinforce : shop.door;
        if (at == null || !w.isLoaded(at)) return 0;
        TheftConfig cfg = TheftConfig.INSTANCE;
        int n = Math.min(cfg.reinforceCount, cfg.maxGuards - loaded(shopId).size());
        int made = 0;
        for (int i = 0; i < n; i++) {
            BlockPos p = at.offset(i % 2 == 0 ? 0 : 1, 0, i / 2);
            LcsGuardEntity g = spawnAt(w, shopId, p, false);
            g.reinforcement = true;
            try { NpcShopState.get(w).addGuard(shopId, g.getUUID()); } catch (Throwable ignored) {}
            w.sendParticles(ParticleTypes.CLOUD, g.getX(), g.getY() + 0.5, g.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
            if (made == 0) speak(g, "reinforce");
            made++;
        }
        if (made > 0) {
            ServerPlayer p = s.getPlayerList().getPlayer(c.thief);
            if (p != null) p.displayClientMessage(Component.translatable("tcgshop.theft.reinforcements", made).withStyle(ChatFormatting.RED), false);
        }
        if (made > 0) dev.tcgshop.visitors.Officers.onLcsReinforce(w, at, shopId); // 2.0.0 (Phase 6): an officer joins the reinforcements
        return made;
    }

    // ------------------------------------------------------------------ index

    public static void track(LcsGuardEntity g) {
        if (g.shopId.isEmpty()) return;
        List<LcsGuardEntity> l = LOADED.computeIfAbsent(g.shopId, k -> new ArrayList<>());
        if (!l.contains(g)) l.add(g);
    }

    public static void untrack(LcsGuardEntity g) {
        List<LcsGuardEntity> l = LOADED.get(g.shopId);
        if (l == null) return;
        l.remove(g);
        if (l.isEmpty()) LOADED.remove(g.shopId);
    }

    /** Loaded, living guards of that shop (pruned on read). */
    static List<LcsGuardEntity> loaded(String shopId) {
        List<LcsGuardEntity> l = LOADED.get(shopId);
        if (l == null) return List.of();
        l.removeIf(g -> g.isRemoved() || !g.isAlive());
        if (l.isEmpty()) {
            LOADED.remove(shopId);
            return List.of();
        }
        return l;
    }

    /** Loaded guards of that shop still in the fight (alive, not stood down, not leaving). */
    static List<LcsGuardEntity> active(String shopId) {
        List<LcsGuardEntity> out = new ArrayList<>();
        for (LcsGuardEntity g : loaded(shopId)) if (!g.standDown && g.leaveTicks < 0) out.add(g);
        return out;
    }

    /** The shared block-edit list of that guard's shop (put back when the case closes). */
    public static List<CollectorHunt.Edit> edits(LcsGuardEntity g) {
        if (g.level() instanceof ServerLevel w) EDIT_LEVEL.putIfAbsent(g.shopId, w.dimension());
        return EDITS.computeIfAbsent(g.shopId, k -> new ArrayList<>());
    }

    // ------------------------------------------------------------------ brain

    /** Every 10 ticks per guard. */
    public static void think(LcsGuardEntity g, ServerLevel w) {
        MinecraftServer s = w.getServer();
        TheftConfig cfg = TheftConfig.INSTANCE;
        long now = s.overworld().getGameTime();
        TheftCase st = TheftCase.get(s);
        TheftCase.Case c = g.shopId.isEmpty() ? null : st.get(TheftCase.shopVictim(g.shopId));
        if (c != null && !g.standDown) {
            ServerPlayer thief = s.getPlayerList().getPlayer(c.thief);
            double follow = cfg.guardFollowRange;
            boolean reach = thief != null && thief.level() == w && thief.isAlive() && !thief.isSpectator() && g.distanceToSqr(thief) <= follow * follow;
            c.lastSeen = now;
            if (reach) {
                c.lastNear = now;
                boolean battling = TrainerBattle.active(thief.getUUID());
                g.chasingThief = true;
                g.setAngry(true);
                if (battling || thief.isCreative()) {
                    if (g.getTarget() != null) g.setTarget(null);
                    g.getNavigation().stop();
                } else {
                    if (g.getTarget() != thief) {
                        if (g.getTarget() == null) speak(g, "alarm");
                        g.setTarget(thief);
                    }
                    if (g.getRandom().nextInt(40) == 0) speak(g, "chase");
                }
            } else {
                g.chasingThief = false;
                if (g.getTarget() != null) g.setTarget(null);
            }
            return;
        }
        if (c == null && (g.standDown || g.chasingThief)) g.resetHunt();
        g.chasingThief = false;
        // Wanted on sight, near the post
        BlockPos post = g.post != null ? g.post : g.blockPosition();
        int range = cfg.wantedAggroRange;
        LivingEntity cur = g.getTarget();
        if (cur != null) {
            boolean keep = cur instanceof ServerPlayer p && p.isAlive() && !p.isSpectator() && !p.isCreative() && p.level() == w
                    && p.blockPosition().distSqr(post) <= (double) (range + 8) * (range + 8) && Wanted.isWanted(s, p.getUUID());
            if (!keep) g.setTarget(null);
        }
        if (g.getTarget() == null && range > 0 && !g.standDown && (g.tickCount / 10) % 2 == 0
                && !(g instanceof dev.tcgshop.entity.OfficerEntity o && o.patrolMode())) { // 2.0.0: patrol officers ignore Wanted players
            double r2 = (double) range * range;
            for (ServerPlayer p : w.players()) {
                if (p.isSpectator() || p.isCreative() || !p.isAlive() || p.blockPosition().distSqr(post) > r2) continue;
                if (!Wanted.isWanted(s, p.getUUID())) continue;
                g.setTarget(p);
                speak(g, "wanted");
                break;
            }
        }
        g.setAngry(g.getTarget() != null);
        if (g.getTarget() != null) return;
        // back to the post
        double d2 = g.distanceToSqr(post.getX() + 0.5, post.getY(), post.getZ() + 0.5);
        if (d2 > 48 * 48) {
            if (g.reinforcement) g.leaveTicks = 1; // a reinforcement far away just goes back to the station
            else if (w.isLoaded(post)) g.teleportTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5);
        } else if (d2 > 2.5 * 2.5 && g.getNavigation().isDone() && g.tickCount >= g.postRepathAt) {
            // 1.9.0: a post it cannot reach is retried every 3 s, not every 10 ticks (a partial path is "done" at once)
            net.minecraft.world.level.pathfinder.Path path = g.getNavigation().createPath(post, 0);
            if (path != null) g.getNavigation().moveTo(path, 0.8);
            if (path == null || !path.canReach()) g.postRepathAt = g.tickCount + 60;
        } else if (d2 <= 2.5 * 2.5 && g.getRandom().nextInt(400) == 0) {
            speak(g, "post");
        }
    }

    /** A reinforcement goes back to the station (or any guard past its time): it vanishes, its shop forgets it. */
    public static void leave(LcsGuardEntity g) {
        if (g.level() instanceof ServerLevel w) {
            try { NpcShopState.get(w).removeGuard(g.shopId, g.getUUID()); } catch (Throwable ignored) {}
            w.sendParticles(ParticleTypes.POOF, g.getX(), g.getY() + 1, g.getZ(), 12, 0.3, 0.6, 0.3, 0.02);
        }
        g.discard();
    }

    /** The case of that shop closed: block edits go back, guards stop, reinforcements leave. */
    static void caseClosed(MinecraftServer s, String victim, @Nullable ServerLevel w) {
        String shopId = victim.startsWith(TheftCase.SHOP) ? victim.substring(TheftCase.SHOP.length()) : null;
        if (shopId == null) return;
        List<CollectorHunt.Edit> edits = EDITS.remove(shopId);
        ResourceKey<Level> dim = EDIT_LEVEL.remove(shopId);
        ServerLevel ew = dim != null ? s.getLevel(dim) : w;
        if (edits != null && ew != null) CollectorHunt.restoreEdits(ew, edits, null);
        for (LcsGuardEntity g : new ArrayList<>(loaded(shopId))) {
            g.setTarget(null);
            g.resetHunt();
            g.setAngry(false);
            if (g.reinforcement) g.leaveTicks = 100;
        }
    }

    private static void stopping(MinecraftServer s) {
        // the guards are never saved: what they broke or placed goes to PendingRestores (saved with the dimension)
        for (Map.Entry<String, List<CollectorHunt.Edit>> e : EDITS.entrySet()) {
            ResourceKey<Level> dim = EDIT_LEVEL.get(e.getKey());
            ServerLevel w = dim == null ? null : s.getLevel(dim);
            if (w != null) CollectorHunt.deferEdits(w, e.getValue());
        }
        EDITS.clear();
        EDIT_LEVEL.clear();
        LOADED.clear();
    }

    // ------------------------------------------------------------------ Cobblemon stand-down

    /** Right-click on a guard. */
    public static void interact(LcsGuardEntity g, ServerPlayer p) {
        MinecraftServer s = p.getServer();
        if (s == null) return;
        TheftConfig cfg = TheftConfig.INSTANCE;
        TheftCase.Case c = g.shopId.isEmpty() ? null : TheftCase.get(s).get(TheftCase.shopVictim(g.shopId));
        if (c == null || !c.thief.equals(p.getUUID())) {
            if (g.tickCount % 20 == 0 || p.getRandom().nextInt(3) == 0) speak(g, Wanted.isWanted(s, p.getUUID()) ? "wanted" : "post");
            return;
        }
        if (g.standDown) {
            p.displayClientMessage(Component.translatable("tcgshop.theft.already_down").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (!cfg.standDownEnabled || !TrainerBattle.available()) {
            p.displayClientMessage(Component.translatable("tcgshop.theft.no_battle").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        long now = s.overworld().getGameTime();
        Long until = g.retryAfter.get(p.getUUID());
        if (until != null && until > now) {
            p.displayClientMessage(Component.translatable("tcgshop.theft.retry", (until - now + 19) / 20).withStyle(ChatFormatting.GRAY), true);
            return;
        }
        int level = Math.max(1, Math.min(100, TrainerBattle.bestPartyLevel(p) + cfg.standDownLevelBonus));
        List<String> team = TrainerBattle.teamFromPool(POOL, g.getRandom(), cfg.standDownTeamSize, level);
        UUID gid = g.getUUID();
        String name = g.guardName.isEmpty() ? "Guard" : g.guardName;
        String err = TrainerBattle.start(p, g, name, team, cfg.standDownAiSkill, TrainerBattle.WALK_AWAY,
                (server, player, r, reason) -> battleEnded(server, player, gid, r == TrainerBattle.Result.WIN));
        if (err == null) {
            g.setTarget(null);
            g.getNavigation().stop();
            p.displayClientMessage(Component.translatable("tcgshop.theft.battle_start", g.getDisplayName()).withStyle(ChatFormatting.YELLOW), false);
            return;
        }
        String key = switch (err) {
            case TrainerBattle.ERR_NO_POKEMON -> "tcgshop.trainer_battle.no_pokemon";
            case TrainerBattle.ERR_BUSY -> "tcgshop.trainer_battle.busy";
            default -> "tcgshop.trainer_battle.failed";
        };
        p.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), true);
    }

    private static void battleEnded(MinecraftServer s, UUID player, UUID guardId, boolean won) {
        LcsGuardEntity g = null;
        for (ServerLevel w : s.getAllLevels()) if (w.getEntity(guardId) instanceof LcsGuardEntity lg && lg.isAlive()) { g = lg; break; }
        ServerPlayer p = s.getPlayerList().getPlayer(player);
        if (!won) {
            if (g != null) {
                g.retryAfter.put(player, s.overworld().getGameTime() + TheftConfig.INSTANCE.standDownRetrySeconds * 20L);
                speak(g, "won");
            }
            if (p != null) p.displayClientMessage(Component.translatable("tcgshop.theft.battle_lost").withStyle(ChatFormatting.RED), false);
            return;
        }
        if (g == null) return;
        TheftCase.Case c = TheftCase.get(s).get(TheftCase.shopVictim(g.shopId));
        g.standDown = true;
        g.setTarget(null);
        g.setAngry(false);
        speak(g, "stand_down");
        if (p != null) p.displayClientMessage(Component.translatable("tcgshop.theft.battle_won", g.getDisplayName()).withStyle(ChatFormatting.GREEN), false);
        if (c != null && c.thief.equals(player)) {
            c.guardsStood++;
            TheftCase.get(s).setDirty();
            ShopTheft.checkDefeated(s, c);
        }
    }

    static void speak(LcsGuardEntity g, String cat) {
        int n = Math.max(1, LINES.getOrDefault(cat, 1));
        NpcLines.speak(g, Component.translatable("tcgshop.theft.line." + cat + "." + g.getRandom().nextInt(n)));
    }
}
