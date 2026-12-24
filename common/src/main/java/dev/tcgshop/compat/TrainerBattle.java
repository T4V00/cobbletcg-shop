package dev.tcgshop.compat;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Array;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 1.9.0 (Phase 5): a REAL Cobblemon trainer battle against any of our NPCs, pulled out of the 1.1 MayorBattle (which now
 * delegates here and behaves the same). All via reflection (no compile-time dependency).
 *
 * Cobblemon's BattleBuilder.pvn needs one of Cobblemon's own NPC entities, so the battle is put together the same way
 * pvn does it, with a trainer actor that has no entity:
 * <pre>
 *   player side : PlayerBattleActor(player uuid, party.toBattleTeam(false, false, null))
 *   NPC side    : TrainerBattleActor(name, npc uuid, [BattlePokemon.safeCopyOf(p) for its team], StrongBattleAI(skill))
 *   BattleRegistry.startBattle(BattleFormat.GEN_9_SINGLES, BattleSide(player), BattleSide(npc), false)
 * </pre>
 * Team specs are PokemonProperties strings with the level inside ("garchomp level=62 min_perfect_ivs=6 uncatchable=yes
 * nature=jolly moves=...") plus an optional "|atk,spe" suffix: 252 EVs in those two stats and 4 in HP (or Speed). A set
 * Cobblemon cannot parse falls back to the plain species at that level, so one unknown move or item never stops the battle.
 *
 * Outcome, checked every 10 ticks: the battle ended with the player among the winners = WIN. Anything else is a LOSS:
 * the player lost ("lost"), forfeited or fled with Pokémon still standing ("forfeit"), disconnected ("gone"), walked more
 * than walkAwayBlocks from the NPC or changed dimension ("walked"; we stop the battle), or the battle ran for over 30
 * minutes ("timeout"). A server restart mid-battle loses the in-memory session (the caller decides what that means).
 */
public final class TrainerBattle {
    private TrainerBattle() {}

    public enum Result { WIN, LOSS }

    /** Called once per battle when it is over (reason: lost, forfeit, walked, timeout, gone). */
    public interface End {
        void onEnd(MinecraftServer server, UUID player, Result r, String reason);
    }

    public static final String ERR_NO_POKEMON = "no_pokemon", ERR_BUSY = "busy", ERR_FAILED = "failed";
    /** Default walk-away distance. */
    public static final int WALK_AWAY = 32;

    /** team: the player's BattlePokemon (to tell a forfeit / flight, with Pokémon still standing, from a real loss). */
    private record Session(UUID player, UUID npc, Object battle, @Nullable UUID battleId, long start, End end, @Nullable Object team,
                           int walkAway) {}

    private static final Map<UUID, Session> SESSIONS = new HashMap<>();
    private static boolean warned, registered;
    /** Longest battle before it counts as walking away (30 min). */
    static final long MAX_TICKS = 20L * 60 * 30;

    /** Idempotent (MayorBattle.register and other users may all call it). */
    public static void register() {
        if (registered) return;
        registered = true;
        ServerEvents.TICK_END.register(TrainerBattle::tick);
        ServerEvents.STOPPING.register(s -> SESSIONS.clear());
    }

    public static boolean available() {
        return CobblemonBattles.available();
    }

    public static boolean active(UUID player) {
        return SESSIONS.containsKey(player);
    }

    /** Best level in the player's party (0 if it cannot be read). */
    public static int bestPartyLevel(ServerPlayer p) {
        int best = 0;
        for (CobblemonParty.Mon m : CobblemonParty.list(p)) best = Math.max(best, m.level());
        return best;
    }

    // ------------------------------------------------------------------ team specs (pure; the theft selftest checks them)

    /** One parsed spec: the PokemonProperties text (no EV suffix), its species, its level (50 if absent) and the EV stats. */
    public record Spec(String props, String species, int level, List<String> evs) {}

    public static Spec parseSpec(String spec) {
        String s = spec == null ? "" : spec.trim();
        int bar = s.indexOf('|');
        String props = (bar < 0 ? s : s.substring(0, bar)).trim();
        List<String> evs = new ArrayList<>();
        if (bar >= 0) for (String e : s.substring(bar + 1).split(",")) if (!e.isBlank()) evs.add(e.trim().toLowerCase(Locale.ROOT));
        int sp = props.indexOf(' ');
        String species = sp < 0 ? props : props.substring(0, sp);
        int level = 50;
        for (String tok : props.split(" ")) {
            if (!tok.startsWith("level=")) continue;
            try { level = Integer.parseInt(tok.substring(6)); } catch (NumberFormatException ignored) {}
        }
        return new Spec(props, species, Math.max(1, Math.min(100, level)), evs);
    }

    /**
     * `size` different sets from a pool of level-less specs ("arcanine nature=adamant moves=...|atk,spe"), each given
     * " level=N min_perfect_ivs=6 uncatchable=yes" right after the species (level clamped to 1..100).
     */
    public static List<String> teamFromPool(List<String> pool, RandomSource r, int size, int level) {
        List<String> left = new ArrayList<>(pool);
        List<String> out = new ArrayList<>();
        int lv = Math.max(1, Math.min(100, level));
        while (out.size() < size && !left.isEmpty()) {
            String s = left.remove(r.nextInt(left.size())).trim();
            int bar = s.indexOf('|');
            String props = bar < 0 ? s : s.substring(0, bar), suffix = bar < 0 ? "" : s.substring(bar);
            int sp = props.indexOf(' ');
            String species = sp < 0 ? props : props.substring(0, sp), rest = sp < 0 ? "" : props.substring(sp);
            out.add(species + " level=" + lv + " min_perfect_ivs=6 uncatchable=yes" + rest + suffix);
        }
        return out;
    }

    /**
     * A Radical Cobblemon Trainers team (rctapi TrainerModel of that trainer id) as specs at that level, when "rctmod" is
     * loaded. Reflection only; null when the mod is absent, the id is unknown or its API changed.
     */
    @Nullable
    public static List<String> rctTeam(String trainerId, int level) {
        if (trainerId == null || trainerId.isEmpty() || !Platform.INSTANCE.isModLoaded("rctmod")) return null;
        try {
            Object mod = Class.forName("com.gitlab.srcmc.rctmod.api.RCTMod").getMethod("getInstance").invoke(null);
            Object mgr = mod.getClass().getMethod("getTrainerManager").invoke(mod);
            Object data = mgr.getClass().getMethod("getData", String.class).invoke(mgr, trainerId);
            if (data == null) return null;
            Object team = data.getClass().getMethod("getTrainerTeam").invoke(data);
            if (team == null) return null;
            List<?> mons = (List<?>) team.getClass().getMethod("getTeam").invoke(team);
            if (mons == null || mons.isEmpty()) return null;
            int lv = Math.max(1, Math.min(100, level));
            List<String> out = new ArrayList<>();
            for (Object m : mons) {
                String species = bare(str(m, "getSpecies"));
                if (species.isEmpty()) continue;
                StringBuilder b = new StringBuilder(species).append(" level=").append(lv).append(" min_perfect_ivs=6 uncatchable=yes");
                String nature = bare(str(m, "getNature")), ability = bare(str(m, "getAbility"));
                if (!nature.isEmpty()) b.append(" nature=").append(nature);
                if (!ability.isEmpty()) b.append(" ability=").append(ability.replace("_", ""));
                Object items = m.getClass().getMethod("getHeldItems").invoke(m);
                if (items instanceof String[] arr && arr.length > 0 && arr[0] != null && !arr[0].isEmpty())
                    b.append(" held_item=").append(arr[0].contains(":") ? arr[0] : "cobblemon:" + arr[0]);
                Object moves = m.getClass().getMethod("getMoveset").invoke(m);
                if (moves instanceof Iterable<?> it) {
                    List<String> ms = new ArrayList<>();
                    for (Object mv : it) if (mv != null && ms.size() < 4) ms.add(bare(mv.toString()).replace("_", "").replace(" ", ""));
                    if (!ms.isEmpty()) b.append(" moves=").append(String.join(",", ms));
                }
                String evs = topEvs(m.getClass().getMethod("getEVs").invoke(m));
                if (!evs.isEmpty()) b.append('|').append(evs);
                out.add(b.toString());
            }
            return out.isEmpty() ? null : out;
        } catch (Throwable e) {
            return null;
        }
    }

    private static String str(Object o, String getter) {
        try {
            Object v = o.getClass().getMethod(getter).invoke(o);
            return v == null ? "" : v.toString();
        } catch (Throwable e) {
            return "";
        }
    }

    /** "cobblemon:garchomp" -> "garchomp" (lower case). */
    private static String bare(String s) {
        if (s == null) return "";
        int c = s.indexOf(':');
        return (c < 0 ? s : s.substring(c + 1)).trim().toLowerCase(Locale.ROOT);
    }

    /** The two stats with the most EVs as "atk,spe" (rctapi StatsModel), or "". */
    private static String topEvs(@Nullable Object stats) {
        if (stats == null) return "";
        String[] names = {"hp", "atk", "def", "spa", "spd", "spe"}, getters = {"getHP", "getAtk", "getDef", "getSpA", "getSpD", "getSpe"};
        int[] v = new int[6];
        for (int i = 0; i < 6; i++) {
            try { v[i] = ((Number) stats.getClass().getMethod(getters[i]).invoke(stats)).intValue(); } catch (Throwable e) { v[i] = 0; }
        }
        int a = -1, b = -1;
        for (int i = 0; i < 6; i++) {
            if (v[i] <= 0) continue;
            if (a < 0 || v[i] > v[a]) { b = a; a = i; }
            else if (b < 0 || v[i] > v[b]) b = i;
        }
        if (a < 0) return "";
        return b < 0 ? names[a] : names[a] + "," + names[b];
    }

    // ------------------------------------------------------------------ start

    /** {@link #start(ServerPlayer, Entity, String, List, int, int, End)} with the default walk-away distance (32 blocks). */
    @Nullable
    public static String start(ServerPlayer p, Entity npc, String trainerName, List<String> teamSpecs, int aiSkill, End end) {
        return start(p, npc, trainerName, teamSpecs, aiSkill, WALK_AWAY, end);
    }

    /**
     * Starts the battle. Returns null when it started, otherwise ERR_NO_POKEMON (no Pokémon able to fight), ERR_BUSY
     * (already in a battle) or ERR_FAILED (Cobblemon refused it, its API changed or no set could be built).
     */
    @Nullable
    public static String start(ServerPlayer p, Entity npc, String trainerName, List<String> teamSpecs, int aiSkill, int walkAwayBlocks, End end) {
        if (!CobblemonBattles.available()) return ERR_FAILED;
        if (SESSIONS.containsKey(p.getUUID())) return ERR_BUSY;
        try {
            Class<?> ext = Class.forName("com.cobblemon.mod.common.util.PlayerExtensionsKt");
            Object party = ext.getMethod("party", ServerPlayer.class).invoke(null, p);
            int usable = 0;
            for (Object pk : (Iterable<?>) party) if (pk != null && !(boolean) pk.getClass().getMethod("isFainted").invoke(pk)) usable++;
            if (usable == 0) return ERR_NO_POKEMON;
            Class<?> registry = Class.forName("com.cobblemon.mod.common.battles.BattleRegistry");
            Object inBattle = registry.getMethod("getBattleByParticipatingPlayer", ServerPlayer.class).invoke(null, p);
            if (inBattle != null) return ERR_BUSY;

            Object team = party.getClass().getMethod("toBattleTeam", boolean.class, boolean.class, UUID.class).invoke(party, false, false, null);
            Class<?> playerActorC = Class.forName("com.cobblemon.mod.common.battles.actor.PlayerBattleActor");
            Object playerActor = playerActorC.getConstructor(UUID.class, List.class).newInstance(p.getUUID(), team);

            List<Object> npcTeam = buildTeam(teamSpecs);
            if (npcTeam.isEmpty()) return ERR_FAILED;
            Object ai = Class.forName("com.cobblemon.mod.common.battles.ai.StrongBattleAI").getConstructor(int.class)
                    .newInstance(Math.max(0, Math.min(5, aiSkill)));
            if (!(npc instanceof LivingEntity body)) return ERR_FAILED;
            Object npcActor = new TrainerActor(trainerName, body, npcTeam, ai); // 2.7.3: with a body, or its Pokémon never come out

            Class<?> actorC = Class.forName("com.cobblemon.mod.common.api.battles.model.actor.BattleActor");
            Class<?> sideC = Class.forName("com.cobblemon.mod.common.battles.BattleSide");
            Object side1 = side(sideC, actorC, playerActor), side2 = side(sideC, actorC, npcActor);
            Class<?> formatC = Class.forName("com.cobblemon.mod.common.battles.BattleFormat");
            Object fc = formatC.getField("Companion").get(null);
            Object format = fc.getClass().getMethod("getGEN_9_SINGLES").invoke(fc);
            Method startM = registry.getMethod("startBattle", formatC, sideC, sideC, boolean.class);
            Object result = startM.invoke(null, format, side1, side2, false);
            if (result == null || !result.getClass().getSimpleName().equals("SuccessfulBattleStart")) {
                TcgShop.LOGGER.warn("[trainer] Cobblemon refused the battle against {}: {}", trainerName, result);
                return ERR_FAILED;
            }
            Object battle = result.getClass().getMethod("getBattle").invoke(result);
            UUID id = null;
            try { id = (UUID) battle.getClass().getMethod("getBattleId").invoke(battle); } catch (Throwable ignored) {}
            SESSIONS.put(p.getUUID(), new Session(p.getUUID(), npc.getUUID(), battle, id, p.serverLevel().getGameTime(), end, team,
                    Math.max(8, walkAwayBlocks)));
            TcgShop.LOGGER.info("[trainer] {} battles {} ({} Pokémon)", p.getGameProfile().getName(), trainerName, npcTeam.size());
            return null;
        } catch (Throwable e) {
            if (!warned) {
                warned = true;
                TcgShop.LOGGER.warn("Could not start a Cobblemon trainer battle: {}", e.toString());
            }
            return ERR_FAILED;
        }
    }

    /** Selftest: null when Cobblemon finds that NPC behind its trainer (asked the way Cobblemon asks), else what is wrong. */
    @Nullable
    public static String bodyCheck(LivingEntity npc) {
        try {
            Object ai = Class.forName("com.cobblemon.mod.common.battles.ai.StrongBattleAI").getConstructor(int.class).newInstance(1);
            Object actor = new TrainerActor("test", npc, new ArrayList<>(), ai);
            Class<?> backed = Class.forName("com.cobblemon.mod.common.api.battles.model.actor.EntityBackedBattleActor");
            if (!backed.isInstance(actor)) return "no entity";
            if (backed.getMethod("getEntity").invoke(actor) != npc) return "another entity";
            return npc.position().equals(backed.getMethod("getInitialPos").invoke(actor)) ? null : "another position";
        } catch (Throwable e) {
            return e.toString();
        }
    }

    private static Object side(Class<?> sideC, Class<?> actorC, Object actor) throws Exception {
        Object arr = Array.newInstance(actorC, 1);
        Array.set(arr, 0, actor);
        return sideC.getConstructor(arr.getClass()).newInstance(arr);
    }

    /** The BattlePokemon of these specs (each set falls back to the bare species at its level if Cobblemon can't parse it). */
    private static List<Object> buildTeam(List<String> specs) throws Exception {
        Class<?> propsC = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonProperties");
        Object companion = propsC.getField("Companion").get(null);
        Method parse = companion.getClass().getMethod("parse", String.class);
        Method create = propsC.getMethod("create");
        Class<?> bpC = Class.forName("com.cobblemon.mod.common.battles.pokemon.BattlePokemon");
        Object bpComp = bpC.getField("Companion").get(null);
        Method safeCopy = null;
        for (Method m : bpComp.getClass().getMethods()) if (m.getName().equals("safeCopyOf") && m.getParameterCount() == 1) safeCopy = m;
        if (safeCopy == null) return List.of();
        List<Object> out = new ArrayList<>();
        for (String raw : specs) {
            Spec sp = parseSpec(raw);
            if (sp.species().isEmpty()) continue;
            Object pk;
            try {
                pk = create.invoke(parse.invoke(companion, sp.props()));
            } catch (Throwable e) {
                pk = null;
            }
            if (pk == null) {
                try {
                    pk = create.invoke(parse.invoke(companion, sp.species() + " level=" + sp.level() + " uncatchable=yes"));
                } catch (Throwable e) {
                    continue;
                }
            }
            if (!sp.evs().isEmpty()) evs(pk, sp.evs());
            try { pk.getClass().getMethod("heal").invoke(pk); } catch (Throwable ignored) {}
            out.add(safeCopy.invoke(bpComp, pk));
        }
        return out;
    }

    /** 252 EVs in the two listed stats and 4 in HP (or Speed if HP is one of them). Best effort. */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void evs(Object pk, List<String> stats) {
        try {
            Class statsC = Class.forName("com.cobblemon.mod.common.api.pokemon.stats.Stats");
            Class<?> statI = Class.forName("com.cobblemon.mod.common.api.pokemon.stats.Stat");
            Method set = pk.getClass().getMethod("setEV", statI, int.class);
            List<String> names = new ArrayList<>();
            for (String s : stats) names.add(statName(s));
            for (String n : names) set.invoke(pk, Enum.valueOf(statsC, n), 252);
            set.invoke(pk, Enum.valueOf(statsC, names.contains("HP") ? "SPEED" : "HP"), 4);
        } catch (Throwable ignored) {
        }
    }

    /** Cobblemon Stats enum name of a short stat id (anything unknown = SPEED, as in 1.1). */
    static String statName(String s) {
        return switch (s.trim()) {
            case "hp" -> "HP";
            case "atk" -> "ATTACK";
            case "def" -> "DEFENCE";
            case "spa" -> "SPECIAL_ATTACK";
            case "spd" -> "SPECIAL_DEFENCE";
            default -> "SPEED";
        };
    }

    // ------------------------------------------------------------------ outcome

    private static void tick(MinecraftServer server) {
        if (SESSIONS.isEmpty() || server.getTickCount() % 10 != 3) return;
        Iterator<Map.Entry<UUID, Session>> it = SESSIONS.entrySet().iterator();
        List<Runnable> done = new ArrayList<>();
        while (it.hasNext()) {
            Session s = it.next().getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(s.player);
            boolean ended = bool(s.battle, "getEnded");
            boolean live = !ended && alive(s);
            if (live) {
                Entity m = find(server, s.npc);
                long age = server.overworld().getGameTime() - s.start;
                String why = null;
                if (p == null) why = "gone";
                else if (m == null || m.level() != p.level() || m.distanceToSqr(p) > sq(s.walkAway)) why = "walked";
                else if (age > MAX_TICKS || age < 0) why = "timeout";
                if (why == null) continue;
                stop(s.battle);
                String fw = why;
                it.remove();
                done.add(() -> s.end.onEnd(server, s.player, Result.LOSS, fw));
                continue;
            }
            boolean won = playerWon(s.battle, s.player);
            // lost with Pokémon still able to fight: the player forfeited or fled, it was no knock-out
            String reason = !won && anyStanding(s.team) ? "forfeit" : "lost";
            it.remove();
            done.add(() -> s.end.onEnd(server, s.player, won ? Result.WIN : Result.LOSS, reason));
        }
        for (Runnable r : done) {
            try { r.run(); } catch (Throwable t) { TcgShop.LOGGER.warn("[trainer] battle end: {}", t.toString()); }
        }
    }

    /** Is the battle still in Cobblemon's registry? (If the id can't be read, assume yes while it hasn't ended.) */
    private static boolean alive(Session s) {
        if (s.battleId == null) return true;
        try {
            Class<?> registry = Class.forName("com.cobblemon.mod.common.battles.BattleRegistry");
            return registry.getMethod("getBattle", UUID.class).invoke(null, s.battleId) != null;
        } catch (Throwable e) {
            return true;
        }
    }

    /** Does any of these BattlePokemon still have HP? (false if it cannot be read) */
    static boolean anyStanding(@Nullable Object team) {
        if (!(team instanceof Iterable<?> list)) return false;
        try {
            for (Object bp : list) {
                if (bp == null) continue;
                Object hp = bp.getClass().getMethod("getHealth").invoke(bp);
                if (hp instanceof Number n && n.intValue() > 0) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static boolean playerWon(Object battle, UUID player) {
        try {
            Object winners = battle.getClass().getMethod("getWinners").invoke(battle);
            for (Object a : (Iterable<?>) winners) {
                Object id = a.getClass().getMethod("getUuid").invoke(a);
                if (player.equals(id)) return true;
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static void stop(Object battle) {
        try { battle.getClass().getMethod("stop").invoke(battle); } catch (Throwable e) { TcgShop.LOGGER.warn("[trainer] could not stop the battle: {}", e.toString()); }
    }

    private static boolean bool(Object o, String m) {
        try { return (boolean) o.getClass().getMethod(m).invoke(o); } catch (Throwable e) { return false; }
    }

    @Nullable
    private static Entity find(MinecraftServer server, UUID id) {
        for (ServerLevel w : server.getAllLevels()) {
            Entity e = w.getEntity(id);
            if (e != null && e.isAlive()) return e;
        }
        return null;
    }

    private static double sq(double v) { return v * v; }
}
