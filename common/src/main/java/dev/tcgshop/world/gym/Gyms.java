package dev.tcgshop.world.gym;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.GymLeaderEntity;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.ptcg.PtcgDuels;
import dev.tcgshop.shop.TcgBlocks;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.anchor.StructureAnchors;
import dev.tcgshop.world.design.StructureDesign;
import dev.tcgshop.world.protect.ProtectedBoxes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5b): TCG Gyms, server side.
 * <ul>
 *   <li>Worldgen: structure type tcgshop:tcg_gym ({@link GymStructure}), 15 structures tcg_gym_&lt;type&gt; in the set
 *   tcgshop:tcg_gyms and the tag tcgshop:tcg_gyms; the building is the design tcgshop_gym/gym_&lt;type&gt;.</li>
 *   <li>Anchor handler (kind "gym", every 40 ticks per gym, only while its chunk is loaded): registers the gym in
 *   {@link GymState} on the first visit (protected box, kind GYM), spawns the leader and the 2..3 trainers when a player
 *   comes within {@link GymConfig#spawnRadius}, removes them after {@link GymConfig#despawnSeconds} with nobody within 96
 *   blocks (never during a gym match), and marks the gym as found by the player who walks in.</li>
 *   <li>NPC clicks ({@link #onNpcUse}): trainers offer one game; the leader offers his best-of-3 once every trainer of
 *   that gym is beaten (cooldown after a loss); with all 15 badges any leader offers the Champion of Champions.</li>
 *   <li>Phone "Gyms" app (PhonePayloads.Apps k = "gyms"), /tcggym accept|decline|continue|abandon.</li>
 * </ul>
 */
public final class Gyms {
    private Gyms() {}

    public static final String FOLDER = "tcgshop_gym", ANCHOR_KIND = "gym", SENDER = "tcgshop.tcg_gym.sender";
    /** NPC line counts (tcgshop.tcg_gym.line.trainer.&lt;cat&gt;.&lt;n&gt;; leaders: tcgshop.tcg_gym.line.&lt;type&gt;.&lt;cat&gt;). */
    public static final Map<String, Integer> TRAINER_LINES = Map.of("greet", 2, "offer", 2, "won", 2, "lost", 2, "beaten", 2);
    public static final List<String> LEADER_CATS = List.of("greet", "offer", "won", "lost");

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, path);
    }

    public static final StructureType<GymStructure> STRUCTURE_TYPE = Registry.register(BuiltInRegistries.STRUCTURE_TYPE, id("tcg_gym"),
            (StructureType<GymStructure>) () -> GymStructure.CODEC);
    public static final TagKey<Structure> GYMS_TAG = TagKey.create(Registries.STRUCTURE, id("tcg_gyms"));

    public static ResourceKey<Structure> structureKey(String type) {
        return ResourceKey.create(Registries.STRUCTURE, id("tcg_gym_" + type));
    }

    public static String designId(String type) { return "gym_" + type; }

    /** A gym whose chunk is (or was) loaded: resolved markers and its NPCs (runtime only). */
    static final class Live {
        final String id, type;
        final ResourceKey<Level> dim;
        final BlockPos leaderPos;
        final Direction leaderFacing;
        final List<BlockPos> trainerPos = new ArrayList<>(), tables = new ArrayList<>();
        final List<Direction> trainerFacing = new ArrayList<>();
        final List<String> trainerNames = new ArrayList<>();
        final List<Integer> trainerSkins = new ArrayList<>();
        @Nullable UUID leader;
        UUID[] trainers = new UUID[0];
        long lastNear;
        boolean spawned;

        Live(String id, String type, ResourceKey<Level> dim, BlockPos leaderPos, Direction leaderFacing) {
            this.id = id;
            this.type = type;
            this.dim = dim;
            this.leaderPos = leaderPos;
            this.leaderFacing = leaderFacing;
        }
    }

    private static final Map<String, Live> LIVE = new HashMap<>();
    private static final Map<ResourceKey<Level>, String> DIM_KEYS = new IdentityHashMap<>();

    static String dimKey(ResourceKey<Level> dim) {
        return DIM_KEYS.computeIfAbsent(dim, k -> k.location().toString());
    }

    public static void register() {
        GymConfig.load();
        GymItems.init();
        StructureAnchors.register(ANCHOR_KIND, Gyms::tickAnchor);
        ProtectedBoxes.register(ProtectedBoxes.Kind.GYM, (level, area, out) -> {
            for (GymState.Gym g : GymState.get(level.getServer()).gymsIn(dimKey(level.dimension())))
                if (g.box.intersects(area)) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.GYM, g.id, g.box));
        });
        ServerEvents.TICK_END.register(GymMatch::tick);
        ServerEvents.STOPPED.register(s -> { LIVE.clear(); GymMatch.clear(); });
        PlayerEvents.JOIN.register(p -> p.server.execute(() -> GymMatch.payOwed(p)));
        PlayerEvents.LEAVE.register(p -> GymMatch.forget(p.getServer(), p.getUUID())); // 1.9.0: server for the leader-run penalty
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcggym")
                .then(Commands.literal("accept").executes(ctx -> { GymMatch.answer(ctx.getSource().getPlayerOrException(), true); return 1; }))
                .then(Commands.literal("decline").executes(ctx -> { GymMatch.answer(ctx.getSource().getPlayerOrException(), false); return 1; }))
                .then(Commands.literal("continue").executes(ctx -> { GymMatch.resume(ctx.getSource().getPlayerOrException()); return 1; }))
                .then(Commands.literal("abandon").executes(ctx -> { GymMatch.abandon(ctx.getSource().getPlayerOrException()); return 1; }))));
    }

    // ------------------------------------------------------------------ anchor handler

    private static void tickAnchor(ServerLevel level, BlockPos anchor, StructureAnchorBlockEntity be, @Nullable ServerPlayer nearest, double distSq) {
        String design = be.designId();
        if (design == null || !design.startsWith("gym_")) return;
        String type = design.substring(4);
        GymLeaders.Leader l = GymLeaders.byType(type);
        if (l == null) return;
        String id = be.structureId();
        Live live = LIVE.get(id);
        if (live == null) {
            StructureDesign d = be.design();
            if (d == null) return;
            Direction f = be.facing();
            GymState.get(level.getServer()).addGym(new GymState.Gym(id, dimKey(level.dimension()), type, anchor, f, d.box(anchor, f)));
            live = resolve(level, id, type, d, anchor, f);
            if (live == null) return;
            LIVE.put(id, live);
        }
        long now = level.getGameTime();
        if (nearest != null) live.lastNear = now;
        GymConfig c = GymConfig.INSTANCE;
        if (c.enabled && nearest != null && distSq <= (double) c.spawnRadius * c.spawnRadius) {
            ensureNpcs(level, live, l);
            GymState.Gym g = GymState.get(level.getServer()).gym(id);
            if (g != null && g.box.inflate(3).contains(nearest.position())) found(nearest, g, l);
        } else if (live.spawned && now - live.lastNear > c.despawnSeconds * 20L && !GymMatch.gymBusy(id)) despawn(level, live);
    }

    @Nullable
    private static Live resolve(ServerLevel level, String id, String type, StructureDesign d, BlockPos anchor, Direction f) {
        List<StructureDesign.Marker> leaders = d.markers("leader");
        if (leaders.isEmpty()) return null;
        Live live = new Live(id, type, level.dimension(), d.markerPos(anchor, f, leaders.get(0)), d.markerFacing(f, leaders.get(0)));
        List<StructureDesign.Marker> trainers = new ArrayList<>(d.markers("trainer"));
        trainers.sort((a, b) -> a.kind().compareTo(b.kind()));
        RandomSource r = RandomSource.create(id.hashCode() * 31L + 11);
        for (StructureDesign.Marker m : trainers) {
            live.trainerPos.add(d.markerPos(anchor, f, m));
            live.trainerFacing.add(d.markerFacing(f, m));
            NpcIdentity.Sex sex = NpcIdentity.randomSex(r);
            live.trainerNames.add(NpcIdentity.randomName(r, sex));
            live.trainerSkins.add(NpcIdentity.randomSkin(r, sex));
        }
        live.trainers = new UUID[trainers.size()];
        for (StructureDesign.Marker m : d.markers("table")) live.tables.add(d.markerPos(anchor, f, m));
        return live;
    }

    private static void ensureNpcs(ServerLevel level, Live live, GymLeaders.Leader l) {
        if (!alive(level, live.leader)) {
            GymLeaderEntity e = TcgEntities.GYM_LEADER.create(level);
            if (e != null) {
                RandomSource r = RandomSource.create(l.type().hashCode() * 977L);
                e.setup(live.id, live.type, -1, l.name(), NpcIdentity.randomSkin(r, l.female() ? NpcIdentity.Sex.FEMALE : NpcIdentity.Sex.MALE));
                place(level, e, live.leaderPos, live.leaderFacing);
                live.leader = e.getUUID();
            }
        }
        for (int i = 0; i < live.trainers.length; i++) {
            if (alive(level, live.trainers[i])) continue;
            GymLeaderEntity e = TcgEntities.GYM_TRAINER.create(level);
            if (e == null) continue;
            e.setup(live.id, live.type, i, live.trainerNames.get(i), live.trainerSkins.get(i));
            place(level, e, live.trainerPos.get(i), live.trainerFacing.get(i));
            live.trainers[i] = e.getUUID();
        }
        if (!live.spawned) PtcgDuels.warmUp(); // 1.9.0: someone came close: load the engine before the first click
        live.spawned = true;
    }

    private static void place(ServerLevel level, Entity e, BlockPos pos, Direction facing) {
        float yaw = facing.toYRot();
        e.moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, yaw, 0);
        e.setYHeadRot(yaw);
        e.setYBodyRot(yaw);
        level.addFreshEntity(e);
    }

    private static boolean alive(ServerLevel level, @Nullable UUID u) {
        if (u == null) return false;
        Entity e = level.getEntity(u);
        return e != null && e.isAlive();
    }

    private static void despawn(ServerLevel level, Live live) {
        discard(level, live.leader);
        live.leader = null;
        for (int i = 0; i < live.trainers.length; i++) {
            discard(level, live.trainers[i]);
            live.trainers[i] = null;
        }
        live.spawned = false;
    }

    private static void discard(ServerLevel level, @Nullable UUID u) {
        if (u == null) return;
        Entity e = level.getEntity(u);
        if (e != null) e.discard();
    }

    /**
     * 2.2.1: forgets the gym {@code structureId} (op staging rebuilds): despawns its live NPCs and drops the runtime
     * entry and the saved record (protected box included), so the anchor hydrates the new building from scratch.
     * Returns true when there was something to forget.
     */
    public static boolean forget(ServerLevel level, String structureId) {
        Live live = LIVE.remove(structureId);
        if (live != null) {
            ServerLevel l = level.getServer().getLevel(live.dim);
            despawn(l != null ? l : level, live);
        }
        return GymState.get(level.getServer()).removeGym(structureId) || live != null;
    }

    /**
     * 2.2.1: clears the way for a staged gym build over {@code area} in that level: forgets the gym of the new anchor
     * ({@code structureId}) and every saved gym whose box intersects the area, then removes any gym NPC entity left in
     * it by an earlier build. Returns how many gyms were forgotten.
     */
    public static int clearForBuild(ServerLevel level, String structureId, AABB area) {
        int n = forget(level, structureId) ? 1 : 0;
        List<String> hit = new ArrayList<>();
        for (GymState.Gym g : GymState.get(level.getServer()).gymsIn(dimKey(level.dimension())))
            if (g.box.intersects(area)) hit.add(g.id);
        for (String id : hit) if (forget(level, id)) n++;
        for (GymLeaderEntity e : level.getEntitiesOfClass(GymLeaderEntity.class, area.inflate(2))) e.discard();
        return n;
    }

    /** Used by the NPCs' self-check: does its gym still list it? */
    public static boolean isLiveNpc(String gymId, UUID npc) {
        Live l = LIVE.get(gymId);
        if (l == null) return false;
        if (npc.equals(l.leader)) return true;
        for (UUID t : l.trainers) if (npc.equals(t)) return true;
        return false;
    }

    private static void found(ServerPlayer p, GymState.Gym g, GymLeaders.Leader l) {
        GymState st = GymState.get(p.getServer());
        if (!st.of(p.getUUID()).found.add(g.id)) return;
        st.setDirty();
        p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.found", Component.translatable(l.gymKey()).withStyle(ChatFormatting.GOLD),
                Component.literal(l.name()).withStyle(ChatFormatting.AQUA)).withStyle(ChatFormatting.YELLOW), false);
        if (GymConfig.INSTANCE.xaeroWaypoints && Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) {
            CompoundTag d = new CompoundTag();
            d.putString("k", "gyms_wp");
            BlockPos c = g.center();
            d.putInt("x", c.getX());
            d.putInt("y", c.getY());
            d.putInt("z", c.getZ());
            d.putString("type", l.type());
            d.putString("dim", g.dim);
            Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
        }
    }

    // ------------------------------------------------------------------ NPC interaction

    public static void onNpcUse(ServerPlayer p, GymLeaderEntity npc) {
        Live live = LIVE.get(npc.gymId());
        GymLeaders.Leader l = GymLeaders.byType(npc.gymType());
        if (live == null || l == null) return;
        if (!GymConfig.INSTANCE.enabled) { GymMatch.msg(p, "tcgshop.tcg_gym.disabled", ChatFormatting.GRAY); return; }
        if (p.distanceToSqr(npc) > 8 * 8) {
            p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.too_far").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        if (GymMatch.active(p.getUUID()) || PtcgDuels.busy(p.getUUID())) {
            p.displayClientMessage(Component.translatable("tcgshop.ptcg.challenge.busy_self").withStyle(ChatFormatting.RED), true);
            return;
        }
        GymState st = GymState.get(p.getServer());
        GymState.Player ps = st.of(p.getUUID());
        GymState.Gym g = st.gym(live.id);
        if (g != null) found(p, g, l);
        int idx = npc.trainerIndex();
        if (idx >= 0) {
            if (ps.beaten.contains(live.id + "#" + idx)) {
                speak(npc, "beaten", idx);
                GymMatch.msg(p, trainersLeft(ps, live.id) == 0 ? "tcgshop.tcg_gym.leader_ready" : "tcgshop.tcg_gym.trainer_done", ChatFormatting.GRAY);
                return;
            }
            speak(npc, "offer", idx);
            GymMatch.offer(p, live.id, live.type, GymMatch.Kind.TRAINER, idx, npc.getName().getString());
            return;
        }
        if (ps.badges.contains(l.type())) {
            if (ps.badges.size() >= GymLeaders.ALL.size()) {
                speak(npc, "offer", -1);
                GymMatch.offer(p, live.id, live.type, GymMatch.Kind.CHAMPION, 0, l.name());
            } else p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.has_badge", ps.badges.size(), GymLeaders.ALL.size())
                    .withStyle(ChatFormatting.GRAY), false);
            return;
        }
        int left = trainersLeft(ps, live.id);
        if (left > 0) {
            speak(npc, "greet", -1);
            p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.trainers_first", left).withStyle(ChatFormatting.GOLD), false);
            return;
        }
        Long until = ps.retryUntil.get(l.type());
        long now = System.currentTimeMillis();
        if (until != null && until > now) {
            p.displayClientMessage(Component.translatable("tcgshop.tcg_gym.retry", (until - now + 59_999) / 60_000).withStyle(ChatFormatting.GRAY), false);
            return;
        }
        speak(npc, "offer", -1);
        GymMatch.offer(p, live.id, live.type, GymMatch.Kind.LEADER, 0, l.name());
    }

    /** Trainers of that gym the player has not beaten yet (0 when the gym is not loaded). */
    static int trainersLeft(GymState.Player ps, String gymId) {
        Live live = LIVE.get(gymId);
        if (live == null) return 0;
        int left = 0;
        for (int i = 0; i < live.trainers.length; i++) if (!ps.beaten.contains(gymId + "#" + i)) left++;
        return left;
    }

    /**
     * The play table a gym game uses: index 0 = the arena, i = trainer i-1's table (the arena when the design has
     * fewer tables). Null (phone screen) when the player is not standing near it or the table was removed.
     */
    @Nullable
    static BlockPos tableFor(ServerPlayer p, String gymId, int index) {
        Live live = LIVE.get(gymId);
        if (live == null || live.tables.isEmpty() || p.level().dimension() != live.dim) return null;
        BlockPos t = live.tables.get(index < live.tables.size() ? index : 0);
        if (p.distanceToSqr(t.getX() + 0.5, t.getY(), t.getZ() + 0.5) > 16 * 16) return null;
        if (!p.serverLevel().isLoaded(t) || !p.serverLevel().getBlockState(t).is(TcgBlocks.PLAY_TABLE)) return null;
        return t;
    }

    /** An NPC line for that player's gym NPC (index -1 = the leader). cat: greet, offer, won (NPC won), lost, beaten. */
    static void say(ServerPlayer p, String gymId, int index, String cat) {
        Live live = LIVE.get(gymId);
        if (live == null) return;
        UUID u = index < 0 ? live.leader : index < live.trainers.length ? live.trainers[index] : null;
        Entity e = u == null ? null : p.serverLevel().getEntity(u);
        if (e instanceof GymLeaderEntity npc) speak(npc, cat, index);
    }

    private static void speak(GymLeaderEntity npc, String cat, int index) {
        if (index < 0) {
            if (cat.equals("beaten")) cat = "won";
            NpcLines.speak(npc, Component.translatable("tcgshop.tcg_gym.line." + npc.gymType() + "." + cat));
        } else {
            int n = TRAINER_LINES.getOrDefault(cat, 1);
            NpcLines.speak(npc, Component.translatable("tcgshop.tcg_gym.line.trainer." + cat + "." + npc.getRandom().nextInt(n)));
        }
    }

    // ------------------------------------------------------------------ phone app

    /** Phone actions starting with "gyms" (PhoneApps.handle). */
    public static void handlePhone(ServerPlayer p, CompoundTag d) {
        if (d.getString("a").equals("gyms")) sendPhone(p);
    }

    /** Gyms app sync: every leader with badge / found / retry state, the gyms found and the champion flag. */
    public static void sendPhone(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        MinecraftServer server = p.getServer();
        GymState st = GymState.get(server);
        GymState.Player ps = st.peek(p.getUUID());
        CompoundTag out = new CompoundTag();
        out.putString("k", "gyms");
        out.putBoolean("enabled", GymConfig.INSTANCE.enabled);
        out.putBoolean("champion", ps != null && ps.champion);
        long now = System.currentTimeMillis();
        ListTag leaders = new ListTag();
        for (GymLeaders.Leader l : GymLeaders.ALL) {
            CompoundTag c = new CompoundTag();
            c.putString("type", l.type());
            c.putString("name", l.name());
            c.putInt("color", l.color());
            c.putInt("trim", l.trim());
            c.putString("format", l.deckForGame(0).format());
            c.putBoolean("badge", ps != null && ps.badges.contains(l.type()));
            Long until = ps == null ? null : ps.retryUntil.get(l.type());
            if (until != null && until > now) c.putInt("retry", (int) ((until - now + 59_999) / 60_000));
            leaders.add(c);
        }
        out.put("leaders", leaders);
        ListTag found = new ListTag();
        if (ps != null) for (String gid : ps.found) {
            GymState.Gym g = st.gym(gid);
            if (g == null) continue;
            CompoundTag c = new CompoundTag();
            c.putString("type", g.type);
            BlockPos ctr = g.center();
            c.putInt("x", ctr.getX());
            c.putInt("z", ctr.getZ());
            c.putString("dim", g.dim);
            found.add(c);
            if (found.size() >= 64) break;
        }
        out.put("found", found);
        ListTag badges = new ListTag();
        if (ps != null) for (String b : ps.badges) badges.add(StringTag.valueOf(b));
        out.put("badges", badges);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(out));
    }

    // ------------------------------------------------------------------ selftest helpers

    static int liveCount() { return LIVE.size(); }
}
