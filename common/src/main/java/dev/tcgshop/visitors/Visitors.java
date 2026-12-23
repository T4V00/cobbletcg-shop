package dev.tcgshop.visitors;

import com.mojang.brigadier.arguments.StringArgumentType;
import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.events.EffectTypes;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopZones;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 2.0.0 (Phase 6) visiting NPCs and the "npc" event effect. Registers config, payloads, the effect type, the
 * scheduler and a test command. Visits (Retired Pro, Card Artist, Kid with a binder) are records in the SavedData
 * {@code tcgshop_visitors}; their entities are never saved (noSave types) and are respawned here while a visit lasts and
 * a player is near. Work is spread out: maintenance every 100 ticks over the (few) visits, the visit roll every
 * {@code checkSeconds} over the online players only; nothing scans entities or blocks per tick.
 */
public final class Visitors {
    private Visitors() {}

    public static final String RETIRED_PRO = "retired_pro", CARD_ARTIST = "card_artist", BINDER_KID = "binder_kid", OFFICER = "officer";
    public static final List<String> KINDS = List.of(RETIRED_PRO, CARD_ARTIST, BINDER_KID);

    /** A pending offer a player must confirm (Card Artist signing, Kid trade-up). In memory only; 60 s to answer. */
    public record Offer(long nonce, String kind, int entityId, long until, CompoundTag data) {}

    private static final Map<UUID, Offer> OFFERS = new HashMap<>();
    private static long nonceSeq = 1;
    private static boolean registered;

    public static void register() {
        if (registered) return;
        registered = true;
        VisitorsConfig.load();
        EffectTypes.register("npc", dev.tcgshop.events.effect.NpcEffect::new);
        Net.INSTANCE.s2c(VisitorPayloads.Open.ID, VisitorPayloads.Open.CODEC);
        Net.INSTANCE.c2s(VisitorPayloads.Act.ID, VisitorPayloads.Act.CODEC);
        Net.INSTANCE.receive(VisitorPayloads.Act.ID, (p, player) -> player.server.execute(() -> handleAct(player, p.data())));
        ServerEvents.TICK_END.register(Visitors::tick);
        ServerEvents.STOPPED.register(s -> { OFFERS.clear(); PelipperCourier.clear(); });
        PlayerEvents.LEAVE.register(pl -> OFFERS.remove(pl.getUUID()));
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgvisitor").requires(src -> src.hasPermission(2))
                .then(Commands.argument("kind", StringArgumentType.word()).suggests((c, b) -> {
                    for (String k : KINDS) b.suggest(k);
                    b.suggest(OFFICER);
                    b.suggest("pelipper");
                    return b.buildFuture();
                }).executes(ctx -> {
                    ServerPlayer p = ctx.getSource().getPlayerOrException();
                    String k = StringArgumentType.getString(ctx, "kind");
                    boolean ok = debugSpawn(p, k);
                    if (ok) ctx.getSource().sendSuccess(() -> Component.literal("[visitors] " + k + " sent"), false);
                    else ctx.getSource().sendFailure(Component.literal("[visitors] could not send " + k));
                    return ok ? 1 : 0;
                }))));
    }

    // ------------------------------------------------------------------ SavedData

    /** One visit: an NPC of a kind at a spot until a world time (overworld game time). */
    public static final class Visit {
        public long id, until, seed, eventUid = -1;
        public String kind = "";
        @Nullable public UUID owner, entity;
        public String dim = "minecraft:overworld";
        public BlockPos pos = BlockPos.ZERO;

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putLong("id", id);
            c.putString("k", kind);
            if (owner != null) c.putUUID("o", owner);
            if (entity != null) c.putUUID("e", entity);
            c.putString("d", dim);
            c.putLong("p", pos.asLong());
            c.putLong("u", until);
            c.putLong("s", seed);
            c.putLong("ev", eventUid);
            return c;
        }

        static Visit read(CompoundTag c) {
            Visit v = new Visit();
            v.id = c.getLong("id");
            v.kind = c.getString("k");
            v.owner = c.hasUUID("o") ? c.getUUID("o") : null;
            v.entity = c.hasUUID("e") ? c.getUUID("e") : null;
            v.dim = c.getString("d");
            v.pos = BlockPos.of(c.getLong("p"));
            v.until = c.getLong("u");
            v.seed = c.getLong("s");
            v.eventUid = c.contains("ev") ? c.getLong("ev") : -1;
            return v;
        }
    }

    /** tcgshop_visitors: visits plus per-player counters (cooldowns, daily caps, weekly recipes). */
    public static final class Data extends SavedData {
        private static final Factory<Data> TYPE = new Factory<>(Data::new, Data::load, null);
        final List<Visit> visits = new ArrayList<>();
        final Map<UUID, CompoundTag> players = new HashMap<>();
        long nextId = 1;

        public static Data get(MinecraftServer s) {
            return s.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_visitors");
        }

        public CompoundTag player(UUID id) {
            return players.computeIfAbsent(id, k -> new CompoundTag());
        }

        @Nullable
        public Visit visit(long id) {
            for (Visit v : visits) if (v.id == id) return v;
            return null;
        }

        public List<Visit> visits() { return visits; }

        /** Count of today's uses of a daily counter ("sign", "kid"...): 0 when the stored day is another one. */
        public int today(UUID p, String key, long day) {
            CompoundTag t = player(p);
            return t.getLong(key + "Day") == day ? t.getInt(key + "N") : 0;
        }

        public void bump(UUID p, String key, long day) {
            CompoundTag t = player(p);
            int n = t.getLong(key + "Day") == day ? t.getInt(key + "N") : 0;
            t.putLong(key + "Day", day);
            t.putInt(key + "N", n + 1);
            setDirty();
        }

        private static Data load(CompoundTag nbt, HolderLookup.Provider lookup) {
            Data d = new Data();
            d.nextId = Math.max(1, nbt.getLong("next"));
            ListTag l = nbt.getList("visits", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) d.visits.add(Visit.read(l.getCompound(i)));
            CompoundTag ps = nbt.getCompound("players");
            for (String k : ps.getAllKeys()) {
                try { d.players.put(UUID.fromString(k), ps.getCompound(k).copy()); } catch (IllegalArgumentException ignored) {}
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
            nbt.putLong("next", nextId);
            ListTag l = new ListTag();
            for (Visit v : visits) l.add(v.write());
            nbt.put("visits", l);
            CompoundTag ps = new CompoundTag();
            for (Map.Entry<UUID, CompoundTag> e : players.entrySet()) ps.put(e.getKey().toString(), e.getValue().copy());
            nbt.put("players", ps);
            return nbt;
        }
    }

    public static long now(MinecraftServer s) {
        return s.overworld().getGameTime();
    }

    // ------------------------------------------------------------------ tick

    private static void tick(MinecraftServer s) {
        PelipperCourier.tick(s);
        int t = s.getTickCount();
        if (t % 100 == 37) maintain(s);
        VisitorsConfig cfg = VisitorsConfig.INSTANCE;
        if (cfg.enabled && t % (cfg.checkSeconds * 20) == 53) roll(s);
        if (t % 200 == 11 && !OFFERS.isEmpty()) {
            long now = now(s);
            OFFERS.values().removeIf(o -> o.until() < now);
        }
    }

    /** Ends expired visits, respawns missing NPCs of live visits when a player is near (chunks loaded). */
    private static void maintain(MinecraftServer s) {
        Data d = Data.get(s);
        if (d.visits.isEmpty()) return;
        long now = now(s);
        boolean dirty = false;
        for (Iterator<Visit> it = d.visits.iterator(); it.hasNext(); ) {
            Visit v = it.next();
            ServerLevel w = level(s, v.dim);
            Entity e = w == null || v.entity == null ? null : w.getEntity(v.entity);
            if (dev.tcgshop.entity.NpcAttention.talking(e)) continue; // 2.4.0: a visit never ends mid-conversation (checked again in 5 s)
            boolean eventGone = v.eventUid >= 0 && dev.tcgshop.events.EventManager.instance(v.eventUid) == null;
            if (w == null || now >= v.until || eventGone) {
                if (e instanceof VisitorMob m) m.leaveSoon();
                else if (e != null) e.discard();
                it.remove();
                dirty = true;
                continue;
            }
            if (e != null && e.isAlive()) continue;
            if (!w.hasChunkAt(v.pos) || w.getNearestPlayer(v.pos.getX() + 0.5, v.pos.getY(), v.pos.getZ() + 0.5, 48, true) == null) continue;
            VisitorMob m = spawnEntity(w, v);
            if (m != null) {
                v.entity = m.getUUID();
                dirty = true;
            }
        }
        if (dirty) d.setDirty();
    }

    /** The visit roll: each online player may get one visitor (one visit per player at once). */
    private static void roll(MinecraftServer s) {
        VisitorsConfig cfg = VisitorsConfig.INSTANCE;
        Data d = Data.get(s);
        if (d.visits.size() >= cfg.maxVisits) return;
        long day = PhoneMessages.day(s);
        if (day < 1) return; // never on the first day of a world
        double per = cfg.checkSeconds * 20 / 24000.0;
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            if (p.isSpectator() || !p.isAlive() || hasVisit(d, p.getUUID())) continue;
            for (String kind : KINDS) {
                double chance = Math.min(1, chancePerDay(kind) * per);
                if (chance <= 0 || p.getRandom().nextDouble() >= chance) continue;
                if (!eligible(s, d, p, kind, day)) continue;
                if (startNear(p, kind) != null) {
                    d.player(p.getUUID()).putLong("last_" + kind, day);
                    d.setDirty();
                    break;
                }
            }
            if (d.visits.size() >= cfg.maxVisits) return;
        }
    }

    private static double chancePerDay(String kind) {
        VisitorsConfig c = VisitorsConfig.INSTANCE;
        return switch (kind) {
            case RETIRED_PRO -> c.retiredProChancePerDay;
            case CARD_ARTIST -> c.cardArtistChancePerDay;
            case BINDER_KID -> c.binderKidChancePerDay;
            default -> 0;
        };
    }

    /** Cooldown and the NPC's own cap (weekly recipe, daily signings / trades). */
    static boolean eligible(MinecraftServer s, Data d, ServerPlayer p, String kind, long day) {
        VisitorsConfig c = VisitorsConfig.INSTANCE;
        CompoundTag t = d.player(p.getUUID());
        if (t.contains("last_" + kind) && day - t.getLong("last_" + kind) < c.visitCooldownDays) return false;
        return switch (kind) {
            case RETIRED_PRO -> RetiredPro.recipesThisWeek(d, p.getUUID(), day) < c.proRecipesPerWeek;
            case CARD_ARTIST -> d.today(p.getUUID(), "sign", day) < c.signsPerDay;
            case BINDER_KID -> d.today(p.getUUID(), "kid", day) < c.kidTradesPerDay;
            default -> false;
        };
    }

    private static boolean hasVisit(Data d, UUID p) {
        for (Visit v : d.visits) if (p.equals(v.owner) && v.eventUid < 0) return true;
        return false;
    }

    // ------------------------------------------------------------------ visits

    /** Starts a visit for that player: at their shop when they are within 64 blocks of it, else next to them. */
    @Nullable
    public static Visit startNear(ServerPlayer p, String kind) {
        ServerLevel w = p.serverLevel();
        Vec3 spot = null;
        ShopZones.Zone best = null;
        double bestD = 64 * 64;
        for (ShopZones.Zone z : ShopZones.get(w).all()) {
            if (!z.canManage(p.getUUID())) continue;
            double dd = z.core.getCenter().distanceToSqr(p.position());
            if (dd < bestD) { bestD = dd; best = z; }
        }
        if (best != null && ShopLife.zoneLoaded(w, best)) spot = ShopLife.arrivalSpot(w, best);
        if (spot == null) {
            BlockPos g = groundNear(w, p.position(), 5, 12);
            if (g != null) spot = Vec3.atBottomCenterOf(g);
        }
        if (spot == null) return null;
        Visit v = start(w, kind, p.getUUID(), BlockPos.containing(spot), VisitorsConfig.INSTANCE.visitTicks, -1);
        if (v != null) p.displayClientMessage(Component.translatable("tcgshop.visitor." + kind + ".arrived").withStyle(ChatFormatting.GOLD), false);
        return v;
    }

    /** Event visit ("npc" effect): at the shop's arrival spot, tied to the event (ends with it). */
    @Nullable
    public static Visit startForEvent(ServerLevel w, ShopZones.Zone z, String kind, int stayTicks, long eventUid) {
        Vec3 spot = ShopLife.arrivalSpot(w, z);
        if (spot == null) return null;
        return start(w, kind, z.owner, BlockPos.containing(spot), stayTicks, eventUid);
    }

    @Nullable
    static Visit start(ServerLevel w, String kind, @Nullable UUID owner, BlockPos at, int ticks, long eventUid) {
        if (!KINDS.contains(kind)) return null;
        MinecraftServer s = w.getServer();
        Data d = Data.get(s);
        if (d.visits.size() >= Math.max(1, VisitorsConfig.INSTANCE.maxVisits) && eventUid < 0) return null;
        Visit v = new Visit();
        v.id = d.nextId++;
        v.kind = kind;
        v.owner = owner;
        v.dim = w.dimension().location().toString();
        v.pos = at.immutable();
        v.until = now(s) + Math.max(200, ticks);
        v.seed = w.random.nextLong();
        v.eventUid = eventUid;
        VisitorMob m = spawnEntity(w, v);
        if (m == null) { d.nextId--; return null; }
        v.entity = m.getUUID();
        d.visits.add(v);
        d.setDirty();
        TcgShop.LOGGER.info("[visitors] {} visits at {} ({})", kind, at.toShortString(), v.dim);
        return v;
    }

    @Nullable
    private static VisitorMob spawnEntity(ServerLevel w, Visit v) {
        EntityType<? extends VisitorMob> type = switch (v.kind) {
            case RETIRED_PRO -> TcgEntities.RETIRED_PRO;
            case CARD_ARTIST -> TcgEntities.CARD_ARTIST;
            case BINDER_KID -> TcgEntities.BINDER_KID;
            default -> null;
        };
        if (type == null) return null;
        VisitorMob m = type.create(w);
        if (m == null) return null;
        m.setup(v.id, v.pos, v.seed);
        m.moveTo(v.pos.getX() + 0.5, v.pos.getY(), v.pos.getZ() + 0.5, w.random.nextFloat() * 360f, 0f);
        if (!w.addFreshEntity(m)) return null;
        w.sendParticles(ParticleTypes.CLOUD, m.getX(), m.getY() + 0.5, m.getZ(), 8, 0.3, 0.4, 0.3, 0.02);
        return m;
    }

    /** Is this NPC still the live entity of a running visit? */
    static boolean stillVisiting(ServerLevel w, VisitorMob m) {
        Visit v = Data.get(w.getServer()).visit(m.visitId);
        return v != null && now(w.getServer()) < v.until && (v.entity == null || v.entity.equals(m.getUUID()));
    }

    /** Ends a visit now (the NPC says goodbye and leaves). */
    public static void endVisit(MinecraftServer s, long visitId) {
        Data d = Data.get(s);
        Visit v = d.visit(visitId);
        if (v == null) return;
        d.visits.remove(v);
        d.setDirty();
        ServerLevel w = level(s, v.dim);
        Entity e = w == null || v.entity == null ? null : w.getEntity(v.entity);
        if (e instanceof VisitorMob m) m.leaveSoon();
    }

    /**
     * 2.1.1 (Closing Bell, entity.ClosingBell): this visitor was rung out: its visit ends now without the goodbye scene
     * (the NPC walks away on its own and is not respawned), and a pending offer it made is dropped.
     */
    /** 2.1.1 (Closing Bell): the player this visitor's visit belongs to, or null (no visit / nobody's). */
    @Nullable
    public static UUID visitOwner(MinecraftServer s, VisitorMob m) {
        Visit v = Data.get(s).visit(m.visitId);
        return v == null ? null : v.owner;
    }

    public static void releaseForBell(MinecraftServer s, VisitorMob m) {
        Data d = Data.get(s);
        Visit v = d.visit(m.visitId);
        if (v != null) {
            d.visits.remove(v);
            d.setDirty();
        }
        int id = m.getId();
        OFFERS.values().removeIf(o -> o.entityId() == id);
    }

    /** Ends every visit of that event (NpcEffect.end). */
    public static void endEventVisits(MinecraftServer s, long eventUid) {
        Data d = Data.get(s);
        List<Long> ids = new ArrayList<>();
        for (Visit v : d.visits) if (v.eventUid == eventUid) ids.add(v.id);
        for (long id : ids) endVisit(s, id);
    }

    @Nullable
    private static ServerLevel level(MinecraftServer s, String dim) {
        ResourceLocation id = ResourceLocation.tryParse(dim);
        return id == null ? null : s.getLevel(ResourceKey.create(Registries.DIMENSION, id));
    }

    /** A free standing spot on the ground minD..maxD blocks from c (few tries), or null. */
    @Nullable
    public static BlockPos groundNear(ServerLevel w, Vec3 c, int minD, int maxD) {
        for (int attempt = 0; attempt < 12; attempt++) {
            double ang = w.random.nextDouble() * Math.PI * 2;
            int dist = minD + w.random.nextInt(Math.max(1, maxD - minD));
            int x = (int) Math.floor(c.x + Math.cos(ang) * dist), z = (int) Math.floor(c.z + Math.sin(ang) * dist);
            if (!w.hasChunkAt(new BlockPos(x, (int) c.y, z))) continue;
            int y = w.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos pos = new BlockPos(x, y, z);
            if (Math.abs(y - c.y) > 8 || ShopZones.isShopRoof(w, pos)) continue;
            if (w.getBlockState(pos.below()).isRedstoneConductor(w, pos.below()) && w.isEmptyBlock(pos) && w.isEmptyBlock(pos.above())) return pos;
        }
        return null;
    }

    // ------------------------------------------------------------------ offers (confirm on the client, re-checked here)

    /** Stores an offer and sends it to the client (ConfirmScreen). */
    static void offer(ServerPlayer p, VisitorMob npc, String kind, CompoundTag shown, CompoundTag data) {
        long nonce = nonceSeq++;
        OFFERS.put(p.getUUID(), new Offer(nonce, kind, npc.getId(), now(p.getServer()) + dev.tcgshop.entity.NpcTalkRules.MAX_SCREEN, data)); // 2.4.0: was 60 s; the visitor waits while you read
        if (!Net.INSTANCE.canSend(p, VisitorPayloads.Open.ID)) return;
        CompoundTag d = shown.copy();
        d.putString("k", kind);
        d.putLong("n", nonce);
        Net.INSTANCE.send(p, new VisitorPayloads.Open(d));
    }

    private static void handleAct(ServerPlayer p, CompoundTag d) {
        Offer o = OFFERS.get(p.getUUID());
        if (o == null || o.nonce() != d.getLong("n")) return;
        OFFERS.remove(p.getUUID());
        if (o.until() < now(p.getServer())) {
            p.displayClientMessage(Component.translatable("tcgshop.visitor.offer_expired").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        Entity e = p.serverLevel().getEntity(o.entityId());
        if (!(e instanceof VisitorMob npc) || !npc.isAlive() || npc.distanceToSqr(p) > 10 * 10) {
            p.displayClientMessage(Component.translatable("tcgshop.visitor.too_far").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        boolean accept = "accept".equals(d.getString("a"));
        switch (o.kind()) {
            case CARD_ARTIST -> CardArtist.answer(npc, p, o.data(), accept);
            case BINDER_KID -> BinderKid.answer(npc, p, o.data(), accept);
            default -> {}
        }
    }

    // ------------------------------------------------------------------ test command

    private static boolean debugSpawn(ServerPlayer p, String kind) {
        if (OFFICER.equals(kind)) {
            ShopZones.Zone z = ShopZones.get(p.serverLevel()).at(p.blockPosition());
            if (z == null) return false;
            return Officers.spawnPatrol(p.serverLevel(), z, VisitorsConfig.INSTANCE.officerStaySeconds * 20) > 0;
        }
        if ("pelipper".equals(kind)) return PelipperCourier.flyTo(p.serverLevel(), p.position(), p.getUUID(), true);
        if (!KINDS.contains(kind)) return false;
        Visit v = startNear(p, kind);
        if (v != null) {
            Data d = Data.get(p.getServer());
            d.player(p.getUUID()).putLong("last_" + kind, PhoneMessages.day(p.getServer()));
            d.setDirty();
        }
        return v != null;
    }
}
