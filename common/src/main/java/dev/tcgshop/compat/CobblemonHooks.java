package dev.tcgshop.compat;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): Cobblemon gameplay events for the mod, by reflection only (no compile dependency; javap-checked on
 * Cobblemon 1.7.3 and 1.8.4, identical in both): CobblemonEvents.POKEMON_CAPTURED, EVOLUTION_COMPLETE, BATTLE_VICTORY and
 * STARTER_CHOSEN, subscribed like {@link CobblemonActors#installHooks} (Observable.subscribe(Priority, Consumer)) at
 * SERVER_STARTED. Listeners always run on the server thread. Anything missing: warn ONCE, stay inactive (no listener is
 * ever called, nothing else breaks).
 */
public final class CobblemonHooks {
    private CobblemonHooks() {}

    public record Capture(ServerPlayer player, String species, boolean shiny, int level) {}

    public record Evolution(ServerPlayer player, String from, String to, boolean shiny) {}

    public record Victory(ServerPlayer player, List<String> opponents, boolean wild, boolean npc, boolean pvp) {}

    private static final List<Consumer<Capture>> CAPTURE = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Capture>> STARTER = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Evolution>> EVOLUTION = new CopyOnWriteArrayList<>();
    private static final List<Consumer<Victory>> VICTORY = new CopyOnWriteArrayList<>();

    private static boolean registered, attempted, active;
    private static boolean warnedDispatch;

    /** Idempotent; installs at SERVER_STARTED. */
    public static synchronized void register() {
        if (registered) return;
        registered = true;
        ServerEvents.STARTED.register(s -> install());
    }

    public static boolean active() { return active; }

    public static void onCapture(Consumer<Capture> l) { if (l != null) CAPTURE.add(l); }

    public static void onEvolution(Consumer<Evolution> l) { if (l != null) EVOLUTION.add(l); }

    public static void onVictory(Consumer<Victory> l) { if (l != null) VICTORY.add(l); }

    /** 2.0.0: STARTER_CHOSEN (the starter given by Cobblemon's starter screen), reported like a capture. */
    public static void onStarter(Consumer<Capture> l) { if (l != null) STARTER.add(l); }

    // ------------------------------------------------------------------ install

    /** Subscribes once (Observables cannot unsubscribe here; a second server in the same JVM keeps the first hooks). */
    static synchronized void install() {
        if (attempted || !CobblemonSpawn.available()) return;
        attempted = true;
        try {
            Class<?> events = Class.forName("com.cobblemon.mod.common.api.events.CobblemonEvents");
            Class<?> prio = Class.forName("com.cobblemon.mod.common.api.Priority");
            Object lowest = prio.getField("LOWEST").get(null);
            // capture
            Class<?> capCls = Class.forName("com.cobblemon.mod.common.api.events.pokemon.PokemonCapturedEvent");
            Method capMon = capCls.getMethod("getPokemon"), capPlayer = capCls.getMethod("getPlayer");
            subscribe(events, "POKEMON_CAPTURED", prio, lowest, ev -> {
                Object pk = invoke(capMon, ev);
                if (invoke(capPlayer, ev) instanceof ServerPlayer p && pk != null)
                    fire(p, CAPTURE, new Capture(p, speciesId(pk), bool(pk, "getShiny"), level(pk)));
            });
            active = true;
            // evolution (owner = the Pokemon's owner player, null for wild ones)
            try {
                Class<?> evoCls = Class.forName("com.cobblemon.mod.common.api.events.pokemon.evolution.EvolutionCompleteEvent");
                Method evoNew = evoCls.getMethod("getPokemon"), evoOld = evoCls.getMethod("getSourcePokemon");
                subscribe(events, "EVOLUTION_COMPLETE", prio, lowest, ev -> {
                    Object to = invoke(evoNew, ev), from = invoke(evoOld, ev);
                    if (to == null) return;
                    if (call(to, "getOwnerPlayer") instanceof ServerPlayer p)
                        fire(p, EVOLUTION, new Evolution(p, from == null ? "" : speciesId(from), speciesId(to), bool(to, "getShiny")));
                });
            } catch (Throwable e) {
                TcgShop.LOGGER.warn("2.0.0: could not hook Cobblemon EVOLUTION_COMPLETE: {}", e.toString());
            }
            // battle victory: one Victory per winning player
            try {
                Class<?> winCls = Class.forName("com.cobblemon.mod.common.api.events.battles.BattleVictoryEvent");
                Method getBattle = winCls.getMethod("getBattle"), getWinners = winCls.getMethod("getWinners"), getLosers = winCls.getMethod("getLosers");
                subscribe(events, "BATTLE_VICTORY", prio, lowest, ev -> onVictoryEvent(invoke(getBattle, ev), invoke(getWinners, ev), invoke(getLosers, ev)));
            } catch (Throwable e) {
                TcgShop.LOGGER.warn("2.0.0: could not hook Cobblemon BATTLE_VICTORY: {}", e.toString());
            }
            // starter chosen
            try {
                Class<?> stCls = Class.forName("com.cobblemon.mod.common.api.events.starter.StarterChosenEvent");
                Method stPlayer = stCls.getMethod("getPlayer"), stMon = stCls.getMethod("getPokemon");
                subscribe(events, "STARTER_CHOSEN", prio, lowest, ev -> {
                    Object pk = invoke(stMon, ev);
                    if (invoke(stPlayer, ev) instanceof ServerPlayer p && pk != null)
                        fire(p, STARTER, new Capture(p, speciesId(pk), bool(pk, "getShiny"), level(pk)));
                });
            } catch (Throwable e) {
                TcgShop.LOGGER.warn("2.0.0: could not hook Cobblemon STARTER_CHOSEN: {}", e.toString());
            }
            TcgShop.LOGGER.info("2.0.0: Cobblemon gameplay hooks installed (capture, evolution, victory, starter)");
        } catch (Throwable e) {
            active = false;
            TcgShop.LOGGER.warn("2.0.0: Cobblemon gameplay hooks are OFF ({}): caught-species bonus, starter promo and party cries disabled", e.toString());
        }
    }

    private static void subscribe(Class<?> events, String field, Class<?> prio, Object priority, Consumer<Object> handler) throws Exception {
        Object obs = events.getField(field).get(null);
        Method sub = obs.getClass().getMethod("subscribe", prio, Consumer.class);
        sub.invoke(obs, priority, (Consumer<Object>) ev -> {
            try {
                handler.accept(ev);
            } catch (Throwable t) {
                if (!warnedDispatch) {
                    warnedDispatch = true;
                    TcgShop.LOGGER.warn("2.0.0: a Cobblemon hook ({}) failed: {}", field, t.toString());
                }
            }
        });
    }

    private static void onVictoryEvent(@Nullable Object battle, @Nullable Object winners, @Nullable Object losers) {
        if (VICTORY.isEmpty()) return; // 2.0.0: no consumer registered yet: skip the per-battle reflection
        if (battle == null || !(winners instanceof Iterable<?> ws)) return;
        boolean wild = bool(battle, "isPvW"), npc = bool(battle, "isPvN"), pvp = bool(battle, "isPvP");
        List<String> opp = new ArrayList<>();
        if (losers instanceof Iterable<?> ls) for (Object actor : ls) {
            if (!(call(actor, "getPokemonList") instanceof Iterable<?> mons)) continue;
            for (Object bp : mons) {
                Object pk = call(bp, "getOriginalPokemon");
                if (pk != null && opp.size() < 12) opp.add(speciesId(pk));
            }
        }
        MinecraftServer server = null;
        List<ServerPlayer> players = new ArrayList<>();
        if (call(battle, "getPlayers") instanceof Iterable<?> ps) for (Object o : ps) if (o instanceof ServerPlayer sp) { players.add(sp); server = sp.getServer(); }
        if (server == null) return;
        List<String> o = List.copyOf(opp);
        for (Object actor : ws) {
            if (!(call(actor, "getPlayerUUIDs") instanceof Iterable<?> ids)) continue;
            for (Object id : ids) {
                if (!(id instanceof UUID u)) continue;
                for (ServerPlayer p : players) if (p.getUUID().equals(u)) fire(p, VICTORY, new Victory(p, o, wild, npc, pvp));
            }
        }
    }

    /** Runs the listeners on the server thread (battles may end off-thread). */
    private static <T> void fire(ServerPlayer p, List<Consumer<T>> ls, T value) {
        if (ls.isEmpty()) return;
        MinecraftServer s = p.getServer();
        Runnable r = () -> {
            for (Consumer<T> l : ls) {
                try {
                    l.accept(value);
                } catch (Throwable t) {
                    TcgShop.LOGGER.warn("2.0.0: Cobblemon hook listener failed", t);
                }
            }
        };
        if (s == null || s.isSameThread()) r.run();
        else s.execute(r);
    }

    // ------------------------------------------------------------------ reflection helpers

    /** Cobblemon species id of a Pokemon object ("mrmime"), lowercase path of Species.getResourceIdentifier. */
    public static String speciesId(Object pokemon) {
        Object sp = call(pokemon, "getSpecies");
        if (sp == null) return "";
        Object rl = call(sp, "getResourceIdentifier");
        if (rl instanceof ResourceLocation r) return r.getPath().toLowerCase(Locale.ROOT);
        Object n = call(sp, "getName");
        return n == null ? "" : n.toString().toLowerCase(Locale.ROOT);
    }

    private static int level(Object pk) {
        return call(pk, "getLevel") instanceof Integer i ? i : 1;
    }

    private static boolean bool(Object o, String m) {
        return Boolean.TRUE.equals(call(o, m));
    }

    @Nullable
    private static Object invoke(Method m, Object target) {
        try {
            return m.invoke(target);
        } catch (Throwable e) {
            return null;
        }
    }

    @Nullable
    static Object call(@Nullable Object target, String name) {
        return target == null ? null : CobblemonMonInfo.call(target, name);
    }
}
