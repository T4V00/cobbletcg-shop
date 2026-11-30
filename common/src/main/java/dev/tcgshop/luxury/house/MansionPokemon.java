package dev.tcgshop.luxury.house;

import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.CobblemonActors;
import dev.tcgshop.luxury.LuxuryConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Resident Pokémon of the estate (only with Cobblemon, via reflection through {@link CobblemonActors}):
 *  · created as wild "uncatchable=yes", invulnerable, unbattleable (tracked data UNBATTLEABLE, which Cobblemon
 *    stores in NBT as "Unbattleable") and persistent (MobEntity.setPersistent: PokemonEntity.checkDespawn does not
 *    despawn persistent ones);
 *  · they ARE saved with the world (unlike event actors) and carry the {@link #TAG} tag;
 *  · our own hook on THROWN_POKEBALL_HIT: any Poké Ball thrown at a resident is cancelled;
 *  · on load (ENTITY_LOAD) everything is reapplied in case some version doesn't save some data;
 *  · every 5 s, if a loaded resident wanders farther from home than its radius, it returns (they don't leave the estate).
 * Snorlax stays still (no AI) sleeping on the lawn; the rest wander a bit within their radius.
 * <p>
 * 1.4.0 (M): one random LEGENDARY resident per estate (config mansionLegendary). The species is picked once, from the
 * estate's seed, among Cobblemon's species labelled legendary / mythical (read reflectively) or, failing that, the
 * config list mansionLegendaries; it is stored in {@link MansionState.Record#legendary}, so it never rerolls on a
 * reload. It lives in the shrine of the 1.4.0 design (or an open lawn of an older estate), with the same resident rules,
 * and the owner is told which legendary moved in. Estates built before 1.4.0 get theirs the first time their shrine
 * spot is loaded.
 */
public final class MansionPokemon {
    public static final String TAG = "tcgshop_mansion_mon";
    public static final String STILL_TAG = "tcgshop_mansion_still";
    /** Extra tag of the estate's legendary resident. */
    public static final String LEGEND_TAG = "tcgshop_mansion_legend";
    /** Huge species that would not fit around the shrine (left out even when Cobblemon labels them legendary). */
    private static final Set<String> TOO_BIG = Set.of("eternatus");
    private static final long SALT = 0x4C4547454E44L; // "LEGEND"
    private static boolean hookTried;
    /** Estates whose legendary could not be created this session (bad species...): not retried every 5 s. */
    private static final Set<UUID> FAILED = new HashSet<>();

    private MansionPokemon() {}

    public static boolean isResident(Entity e) {
        return e.getTags().contains(TAG);
    }

    /** Cobblemon hook (once per JVM): they cannot be caught. Does nothing without Cobblemon. */
    static synchronized void installHooks() {
        if (hookTried || !CobblemonActors.available()) return;
        hookTried = true;
        try {
            Class<?> events = Class.forName("com.cobblemon.mod.common.api.events.CobblemonEvents");
            Class<?> prio = Class.forName("com.cobblemon.mod.common.api.Priority");
            Object highest = prio.getField("HIGHEST").get(null);
            Method cancel = Class.forName("com.cobblemon.mod.common.api.events.Cancelable").getMethod("cancel");
            Method getHit = Class.forName("com.cobblemon.mod.common.api.events.pokeball.ThrownPokeballHitEvent").getMethod("getPokemon");
            Object obs = events.getField("THROWN_POKEBALL_HIT").get(null);
            Method sub = obs.getClass().getMethod("subscribe", prio, Consumer.class);
            Consumer<Object> handler = ev -> {
                try {
                    if (getHit.invoke(ev) instanceof Entity e && isResident(e)) cancel.invoke(ev);
                } catch (Throwable ignored) {}
            };
            sub.invoke(obs, highest, handler);
        } catch (Throwable e) {
            TcgShop.LOGGER.warn("[mansion] could not hook THROWN_POKEBALL_HIT ({}); residents are still uncatchable=yes", e.toString());
        }
    }

    /** Reapplies the rules to a resident loaded from disk. */
    static void onLoad(Entity e) {
        if (!isResident(e)) return;
        apply(e, e.getTags().contains(STILL_TAG));
    }

    private static void apply(Entity e, boolean still) {
        e.setInvulnerable(true);
        if (e instanceof Mob mob) {
            mob.setPersistenceRequired();
            if (still) mob.setNoAi(true);
        }
        CobblemonActors.setUnbattleable(e, true);
        CobblemonActors.noSpawnCap(e);
    }

    /** Spawns the estate's residents. Returns how many appeared (0 without Cobblemon or if disabled). */
    static int spawn(ServerLevel world, MansionState.Record rec, MansionDesign design, MansionPlan plan) {
        if (!CobblemonActors.available()) return 0;
        installHooks();
        int n = 0;
        for (MansionDesign.ResidentSpec r : design.residents) {
            try {
                Entity e = CobblemonActors.create(world, r.species(), r.level());
                if (e == null) continue;
                Vec3 v = plan.center(r.x(), r.y(), r.z());
                float yaw = plan.facing.getOpposite().toYRot() + (world.getRandom().nextFloat() - 0.5f) * 90f;
                e.moveTo(v.x, v.y, v.z, yaw, 0);
                e.addTag(TAG);
                if (r.still()) e.addTag(STILL_TAG);
                apply(e, r.still());
                if (!world.addFreshEntity(e)) continue;
                rec.residents.add(new MansionState.Resident(e.getUUID(), r.species(), v.x, v.y, v.z, r.radius()));
                n++;
            } catch (Throwable t) {
                TcgShop.LOGGER.warn("[mansion] could not spawn resident {}: {}", r.species(), t.toString());
            }
        }
        return n;
    }

    /**
     * Rebuild with another design generation: every resident's home moves to the spot the new design gives its species
     * (in order, for repeated species) and the legendary's to the new shrine. Loaded residents walk / teleport there with
     * the usual "too far from home" rule.
     */
    static void remapHomes(MansionState.Record rec, MansionDesign design, MansionPlan plan) {
        boolean[] used = new boolean[design.residents.size()];
        for (int i = 0; i < rec.residents.size(); i++) {
            MansionState.Resident r = rec.residents.get(i);
            if (r.uuid().equals(rec.legendaryId)) {
                // the target design's shrine (rec.designVersion still holds the old generation until the build ends)
                double[] s = MansionDesign.legendarySpot(MansionDesign.VERSION);
                Vec3 v = plan.center(s[0], s[1], s[2]);
                rec.residents.set(i, new MansionState.Resident(r.uuid(), r.species(), v.x, v.y, v.z, MansionDesign.LEGENDARY_RADIUS));
                continue;
            }
            for (int k = 0; k < design.residents.size(); k++) {
                MansionDesign.ResidentSpec s = design.residents.get(k);
                if (used[k] || !s.species().equalsIgnoreCase(r.species())) continue;
                used[k] = true;
                Vec3 v = plan.center(s.x(), s.y(), s.z());
                rec.residents.set(i, new MansionState.Resident(r.uuid(), r.species(), v.x, v.y, v.z, s.radius()));
                break;
            }
        }
    }

    // ------------------------------------------------------------------ the legendary

    /** Default list (Gen 1-9 legendaries, Cobblemon species names) for config mansionLegendaries. */
    public static List<String> defaultLegendaries() {
        return List.of("articuno", "zapdos", "moltres", "mewtwo", "raikou", "entei", "suicune", "lugia", "hooh",
                "regirock", "regice", "registeel", "latias", "latios", "kyogre", "groudon", "rayquaza", "uxie", "mesprit",
                "azelf", "dialga", "palkia", "heatran", "regigigas", "giratina", "cresselia", "cobalion", "terrakion",
                "virizion", "tornadus", "thundurus", "reshiram", "zekrom", "landorus", "kyurem", "xerneas", "yveltal",
                "zygarde", "typenull", "silvally", "tapukoko", "tapulele", "tapubulu", "tapufini", "solgaleo", "lunala",
                "necrozma", "zacian", "zamazenta", "kubfu", "urshifu", "regieleki", "regidrago", "glastrier", "spectrier",
                "calyrex", "enamorus", "wochien", "chienpao", "tinglu", "chiyu", "koraidon", "miraidon", "okidogi",
                "munkidori", "fezandipiti", "ogerpon", "terapagos");
    }

    /**
     * The deterministic pick: the same seed and the same candidate list always give the same species. The list is
     * sorted and de-duplicated first, so the order it was read in never matters.
     */
    public static String pick(long seed, Collection<String> candidates) {
        List<String> list = new ArrayList<>(new TreeSet<>(candidates));
        if (list.isEmpty()) return "";
        return list.get(new java.util.Random(seed ^ SALT).nextInt(list.size()));
    }

    /** The species an estate with that seed gets now (Cobblemon labels or the config list). "" if there is none. */
    static String pickFor(long seed) {
        return pick(seed, candidates());
    }

    /** Legendary candidates: Cobblemon's legendary / mythical species (if readable and enabled), else the config list. */
    static List<String> candidates() {
        LuxuryConfig c = LuxuryConfig.INSTANCE;
        TreeSet<String> out = new TreeSet<>();
        if (c.mansionLegendaryFromLabels && CobblemonActors.available()) out.addAll(labelled());
        if (out.isEmpty()) {
            for (String s : c.mansionLegendaries) {
                String n = CobblemonActors.normalize(s);
                if (n.isEmpty()) continue;
                if (CobblemonActors.available() && !CobblemonActors.speciesOk(n)) continue; // not in this Cobblemon
                out.add(n);
            }
        }
        out.removeAll(TOO_BIG);
        return new ArrayList<>(out);
    }

    private static List<String> labelledCache;

    /** Implemented Cobblemon species carrying the "legendary" or "mythical" label (cached; empty if unreadable). */
    private static synchronized List<String> labelled() {
        if (labelledCache != null) return labelledCache;
        List<String> out = new ArrayList<>();
        try {
            Class<?> ps = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Object holder = null;
            try {
                holder = ps.getField("INSTANCE").get(null);
            } catch (NoSuchFieldException ignored) {}
            Method impl = ps.getMethod("getImplemented");
            Object list = impl.invoke(java.lang.reflect.Modifier.isStatic(impl.getModifiers()) ? null : holder);
            if (list instanceof Iterable<?> it) {
                for (Object sp : it) {
                    Object labels = sp.getClass().getMethod("getLabels").invoke(sp);
                    if (!(labels instanceof Collection<?> ls)) continue;
                    boolean legend = false;
                    for (Object l : ls) {
                        String s = String.valueOf(l).toLowerCase(Locale.ROOT);
                        if (s.equals("legendary") || s.equals("mythical")) legend = true;
                    }
                    if (!legend) continue;
                    Object name = sp.getClass().getMethod("getName").invoke(sp);
                    if (name != null) out.add(CobblemonActors.normalize(name.toString()));
                }
            }
        } catch (Throwable t) {
            TcgShop.LOGGER.info("[mansion] Cobblemon species labels not readable ({}); using mansionLegendaries", t.toString());
            out.clear();
        }
        labelledCache = out;
        return out;
    }

    /** World spot of the estate's legendary (the shrine of the 1.4.0 design, an open lawn of older ones). */
    static Vec3 legendaryHome(MansionState.Record rec, MansionPlan plan) {
        double[] s = MansionDesign.legendarySpot(rec.designVersion);
        return plan.center(s[0], s[1], s[2]);
    }

    /**
     * Spawns the estate's legendary if it has none yet (picking and storing the species the first time). Needs
     * Cobblemon, config mansionLegendary and the shrine's chunk loaded. true if it appeared now.
     */
    static boolean spawnLegendary(ServerLevel world, MansionState.Record rec) {
        LuxuryConfig c = LuxuryConfig.INSTANCE;
        if (!c.mansionLegendary || rec.legendaryId != null || !CobblemonActors.available() || FAILED.contains(rec.id)) return false;
        MansionPlan plan = rec.plan();
        Vec3 home = legendaryHome(rec, plan);
        if (!world.hasChunkAt(BlockPos.containing(home))) return false;
        MansionState st = MansionState.get(world);
        if (rec.legendary == null || rec.legendary.isEmpty()) {
            rec.legendary = pickFor(rec.seed);
            st.setDirty();
            if (rec.legendary.isEmpty()) {
                FAILED.add(rec.id);
                TcgShop.LOGGER.warn("[mansion] no legendary species available for {}'s estate", rec.ownerName);
                return false;
            }
        }
        installHooks();
        try {
            Entity e = CobblemonActors.create(world, rec.legendary, c.mansionLegendaryLevel);
            if (e == null) {
                FAILED.add(rec.id);
                TcgShop.LOGGER.warn("[mansion] could not create the legendary {} for {}'s estate", rec.legendary, rec.ownerName);
                return false;
            }
            e.moveTo(home.x, home.y, home.z, plan.facing.getOpposite().toYRot(), 0);
            e.addTag(TAG);
            e.addTag(LEGEND_TAG);
            apply(e, false);
            if (!world.addFreshEntity(e)) {
                FAILED.add(rec.id);
                return false;
            }
            rec.legendaryId = e.getUUID();
            rec.residents.add(new MansionState.Resident(e.getUUID(), rec.legendary, home.x, home.y, home.z, MansionDesign.LEGENDARY_RADIUS));
            st.setDirty();
            TcgShop.LOGGER.info("[mansion] the legendary {} moved into {}'s estate", rec.legendary, rec.ownerName);
            tell(world.getServer(), rec);
            return true;
        } catch (Throwable t) {
            FAILED.add(rec.id);
            TcgShop.LOGGER.warn("[mansion] could not spawn the legendary of {}'s estate: {}", rec.ownerName, t.toString());
            return false;
        }
    }

    /** The species' Cobblemon name (translated on the client) with a capitalised fallback. */
    public static MutableComponent speciesName(String species) {
        String s = species == null ? "" : species;
        String fallback = s.isEmpty() ? "?" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
        return Component.translatableWithFallback("cobblemon.species." + s + ".name", fallback);
    }

    /** Tells the owner (if online) which legendary moved in; older estates also hear about the rebuild. */
    private static void tell(MinecraftServer server, MansionState.Record rec) {
        if (rec.legendaryTold || rec.legendaryId == null) return;
        ServerPlayer owner = server.getPlayerList().getPlayer(rec.owner);
        if (owner == null) return;
        rec.legendaryTold = true;
        boolean old = rec.designVersion < MansionDesign.VERSION; // older estates have no shrine: it lives on the lawn
        owner.displayClientMessage(Component.translatable(old ? "tcgshop.mansion.legendary_arrived_old" : "tcgshop.mansion.legendary_arrived", speciesName(rec.legendary).withStyle(ChatFormatting.GOLD))
                .withStyle(ChatFormatting.LIGHT_PURPLE), false);
        if (old)
            owner.displayClientMessage(Component.translatable("tcgshop.mansion.rebuild_hint").withStyle(ChatFormatting.YELLOW), false);
        owner.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8f, 0.8f);
    }

    private static int clock;

    /**
     * Every 100 ticks: loaded residents that wandered too far go back to their spot; finished estates without a
     * legendary get one once its spot is loaded; owners who were offline when theirs arrived are told.
     */
    static void tick(MinecraftServer server) {
        if (++clock % 100 != 0) return;
        boolean legends = LuxuryConfig.INSTANCE.mansionLegendary && CobblemonActors.available();
        for (ServerLevel w : server.getAllLevels()) {
            MansionState st = MansionState.get(w);
            if (st.all().isEmpty()) continue;
            for (MansionState.Record rec : st.all()) {
                for (MansionState.Resident r : rec.residents) {
                    Entity e = w.getEntity(r.uuid());
                    if (e == null || e.isRemoved() || e.isPassenger()) continue;
                    double max = Math.max(2, r.radius());
                    if (e.distanceToSqr(r.x(), r.y(), r.z()) > max * max) {
                        if (e instanceof Mob mob) mob.getNavigation().stop();
                        e.teleportTo(r.x(), r.y(), r.z());
                    }
                }
                if (!rec.done || MansionBuilder.running(rec)) continue;
                if (legends && rec.legendaryId == null) spawnLegendary(w, rec);
                else if (rec.legendaryId != null && !rec.legendaryTold) {
                    tell(server, rec);
                    if (rec.legendaryTold) st.setDirty();
                }
            }
        }
    }

    /** Server stop: forget this session's failures (a config fix + restart retries them). */
    static void clear() {
        FAILED.clear();
        synchronized (MansionPokemon.class) {
            labelledCache = null;
        }
    }
}
