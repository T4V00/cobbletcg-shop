package dev.tcgshop.compat.rct;

import com.google.gson.Gson;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 2.2.0: every reflective handle into Radical Cobblemon Trainers (rctmod 0.19.2 + rctapi 0.16.2; the NeoForge builds
 * use the same com.gitlab.srcmc.* names), resolved ONCE. Only RCT's own class/method/field names are used (they are
 * not obfuscated, so they are the same on both loaders); no Minecraft method is ever looked up by name. Anything
 * missing -> {@link #available()} = false with a single warning, and Hard Mode stays inactive.
 */
final class RctReflect {
    private RctReflect() {}

    private static final String MOD = "com.gitlab.srcmc.rctmod.api.";
    private static final String API = "com.gitlab.srcmc.rctapi.api.";

    private static boolean resolved, ok;
    private static String failure = "";

    // rctmod
    private static Method rctGetInstance, getTrainerManager, mgrGetDataById, mgrGetDataByPlayer, mgrIsLoading, playerDefeatedIds;
    private static Method dataGetTrainerTeam, dataGetDialog;
    private static Field fTrainerTeam, fMaxTrainerDefeats;
    static Class<?> cTrainerTeam;
    private static Method teamGetBattleFormat;
    @Nullable private static Gson rctGson;
    // rctapi
    private static Method modelGetTeam, pokemonGetLevel;
    private static Method apiGetInstance, apiGetRegistry, apiGetEventContext, regRegisterNPC, regUnregister, regReregister, regGetById, npcGetEntity, npcSetEntity;
    private static Method ctxRegister, eventGetValue;
    private static Object evStarted, evEnded;
    private static Class<?> cListener, cTrainerNPC, cTrainerPlayer;
    private static Method bsWinners, bsLosers, bsEndForced, bsBattle, bsP1, bsP2, tpGetPlayer;
    @Nullable private static Method textTranslatable;

    static synchronized boolean available() {
        if (!resolved) resolve();
        return ok;
    }

    static String failure() {
        available();
        return failure;
    }

    private static void resolve() {
        resolved = true;
        if (!Platform.INSTANCE.isModLoaded("rctmod")) {
            failure = "rctmod not installed";
            return;
        }
        try {
            Class<?> rct = Class.forName(MOD + "RCTMod");
            rctGetInstance = rct.getMethod("getInstance");
            getTrainerManager = rct.getMethod("getTrainerManager");
            Class<?> mgr = Class.forName(MOD + "service.TrainerManager");
            mgrGetDataById = mgr.getMethod("getData", String.class);
            mgrIsLoading = mgr.getMethod("isLoading");
            for (Method m : mgr.getMethods()) {
                if (m.getName().equals("getData") && m.getParameterCount() == 1 && m.getParameterTypes()[0].isAssignableFrom(ServerPlayer.class))
                    mgrGetDataByPlayer = m;
            }
            if (mgrGetDataByPlayer == null) throw new NoSuchMethodException("TrainerManager.getData(Player)");
            playerDefeatedIds = Class.forName(MOD + "data.save.TrainerPlayerData").getMethod("getDefeatedTrainerIds");

            Class<?> data = Class.forName(MOD + "data.pack.TrainerMobData");
            dataGetTrainerTeam = data.getMethod("getTrainerTeam");
            dataGetDialog = data.getMethod("getDialog");
            fTrainerTeam = data.getDeclaredField("trainerTeam");
            fTrainerTeam.setAccessible(true);
            fMaxTrainerDefeats = data.getDeclaredField("maxTrainerDefeats");
            fMaxTrainerDefeats.setAccessible(true);
            if (fMaxTrainerDefeats.getType() != int.class) throw new NoSuchFieldException("maxTrainerDefeats is not an int");
            cTrainerTeam = Class.forName(MOD + "data.pack.TrainerTeam");
            if (!fTrainerTeam.getType().isAssignableFrom(cTrainerTeam)) throw new NoSuchFieldException("trainerTeam type changed");
            teamGetBattleFormat = cTrainerTeam.getMethod("getBattleFormat");
            try {
                Field g = Class.forName(MOD + "utils.JsonUtils").getField("GSON");
                rctGson = (Gson) g.get(null);
            } catch (Throwable ignored) {
                rctGson = null; // fall back to RCTApi.gsonBuilder() below
            }

            Class<?> model = Class.forName(API + "models.TrainerModel");
            modelGetTeam = model.getMethod("getTeam");
            pokemonGetLevel = Class.forName(API + "models.PokemonModel").getMethod("getLevel");
            Class<?> api = Class.forName(API + "RCTApi");
            apiGetInstance = api.getMethod("getInstance", String.class);
            apiGetRegistry = api.getMethod("getTrainerRegistry");
            apiGetEventContext = api.getMethod("getEventContext");
            Class<?> reg = Class.forName(API + "trainer.TrainerRegistry");
            regRegisterNPC = reg.getMethod("registerNPC", String.class, model);
            regGetById = reg.getMethod("getById", String.class);
            regUnregister = reg.getMethod("unregisterById", String.class);
            regReregister = null; // 2.4.1: registerNPC(String, TrainerNPC): puts the old trainer back
            for (Method m : reg.getMethods())
                if (m.getName().equals("registerNPC") && m.getParameterCount() == 2 && m.getParameterTypes()[1] != model) regReregister = m;
            cTrainerNPC = Class.forName(API + "trainer.TrainerNPC");
            npcGetEntity = cTrainerNPC.getMethod("getEntity");
            for (Method m : cTrainerNPC.getMethods())
                if (m.getName().equals("setEntity") && m.getParameterCount() == 1) npcSetEntity = m;
            if (npcSetEntity == null) throw new NoSuchMethodException("TrainerNPC.setEntity");
            cTrainerPlayer = Class.forName(API + "trainer.TrainerPlayer");
            tpGetPlayer = cTrainerPlayer.getMethod("getPlayer");

            Class<?> ctx = Class.forName(API + "events.EventContext");
            Class<?> type = Class.forName(API + "events.EventType");
            cListener = Class.forName(API + "events.EventListener");
            ctxRegister = ctx.getMethod("register", type, cListener);
            eventGetValue = Class.forName(API + "events.Event").getMethod("getValue");
            Class<?> events = Class.forName(API + "events.Events");
            evStarted = events.getField("BATTLE_STARTED").get(null);
            evEnded = events.getField("BATTLE_ENDED").get(null);
            Class<?> bs = Class.forName(API + "battle.BattleState");
            bsWinners = bs.getMethod("getWinners");
            bsLosers = bs.getMethod("getLosers");
            bsEndForced = bs.getMethod("isEndForced");
            bsBattle = bs.getMethod("getBattle");
            bsP1 = bs.getMethod("getParticipants1");
            bsP2 = bs.getMethod("getParticipants2");
            try {
                textTranslatable = Class.forName(API + "util.Text").getMethod("translatable", String.class);
            } catch (Throwable ignored) {
                textTranslatable = null; // no Hard Mode dialog line, everything else works
            }
            ok = true;
        } catch (Throwable t) {
            failure = t.getClass().getSimpleName() + ": " + t.getMessage();
            TcgShop.LOGGER.warn("[tcgshop] Hard Mode gyms disabled: Radical Cobblemon Trainers API changed ({})", failure);
        }
    }

    // ------------------------------------------------------------------ rctmod

    @Nullable
    static Object trainerManager() {
        try {
            Object mod = rctGetInstance.invoke(null);
            return mod == null ? null : getTrainerManager.invoke(mod);
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean isLoading(Object mgr) {
        try {
            return (Boolean) mgrIsLoading.invoke(mgr);
        } catch (Throwable t) {
            return true;
        }
    }

    /** TrainerMobData of that id (null: unknown id / not loaded). */
    @Nullable
    static Object mobData(Object mgr, String trainerId) {
        try {
            return mgrGetDataById.invoke(mgr, trainerId);
        } catch (Throwable t) {
            return null;
        }
    }

    static Set<String> defeatedIds(ServerPlayer p) {
        try {
            Object mgr = trainerManager();
            if (mgr == null) return Collections.emptySet();
            Object pd = mgrGetDataByPlayer.invoke(mgr, p);
            Object ids = pd == null ? null : playerDefeatedIds.invoke(pd);
            if (ids instanceof Set<?> s) {
                java.util.LinkedHashSet<String> out = new java.util.LinkedHashSet<>();
                for (Object o : s) if (o != null) out.add(o.toString());
                return out;
            }
        } catch (Throwable ignored) {
            // fall through
        }
        return Collections.emptySet();
    }

    @Nullable
    static Object team(Object mobData) throws ReflectiveOperationException {
        return fTrainerTeam.get(mobData);
    }

    static void setTeam(Object mobData, Object team) throws ReflectiveOperationException {
        fTrainerTeam.set(mobData, team);
    }

    static int maxDefeats(Object mobData) throws ReflectiveOperationException {
        return fMaxTrainerDefeats.getInt(mobData);
    }

    static void setMaxDefeats(Object mobData, int v) throws ReflectiveOperationException {
        fMaxTrainerDefeats.setInt(mobData, v);
    }

    /** TrainerMobData#getDialog(): a mutable HashMap after RCT's onLoad (null / immutable maps are left alone). */
    @Nullable
    @SuppressWarnings("unchecked")
    static Map<String, Object> dialog(Object mobData) {
        try {
            return (Map<String, Object>) dataGetDialog.invoke(mobData);
        } catch (Throwable t) {
            return null;
        }
    }

    /** An rctapi Text[] {Text.translatable(key)} for a dialog entry, or null. */
    @Nullable
    static Object dialogLine(String key) {
        if (textTranslatable == null) return null;
        try {
            Object text = textTranslatable.invoke(null, key);
            Object arr = java.lang.reflect.Array.newInstance(text.getClass(), 1);
            java.lang.reflect.Array.set(arr, 0, text);
            return arr;
        } catch (Throwable t) {
            return null;
        }
    }

    static String battleFormat(Object team) {
        try {
            Object f = teamGetBattleFormat.invoke(team);
            return f == null ? "" : f.toString();
        } catch (Throwable t) {
            return "";
        }
    }

    /** Highest level in an RCT team (TrainerModel#getTeam -> PokemonModel#getLevel); 0 if unreadable. */
    static int maxLevel(Object team) {
        int best = 0;
        try {
            List<?> mons = (List<?>) modelGetTeam.invoke(team);
            if (mons != null) for (Object m : mons) best = Math.max(best, (Integer) pokemonGetLevel.invoke(m));
        } catch (Throwable ignored) {
            // 0
        }
        return best;
    }

    static int teamSize(Object team) {
        try {
            List<?> mons = (List<?>) modelGetTeam.invoke(team);
            return mons == null ? 0 : mons.size();
        } catch (Throwable t) {
            return 0;
        }
    }

    /** Parses a TrainerTeam with the Gson rctmod itself uses for data/rctmod/trainers (its Text / JTO adapters). */
    static Object parseTeam(String json) {
        Gson g = rctGson;
        if (g == null) {
            try {
                Object api = apiGetInstance.invoke(null, "rctmod");
                g = ((com.google.gson.GsonBuilder) api.getClass().getMethod("gsonBuilder").invoke(api)).create();
                rctGson = g;
            } catch (Throwable t) {
                throw new IllegalStateException("no RCT Gson", t);
            }
        }
        return g.fromJson(json, cTrainerTeam);
    }

    // ------------------------------------------------------------------ rctapi

    @Nullable
    static Object api() {
        try {
            return apiGetInstance.invoke(null, "rctmod");
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    static Object registry() {
        try {
            Object api = api();
            return api == null ? null : apiGetRegistry.invoke(api);
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    static Object trainerById(Object registry, String id) {
        try {
            return regGetById.invoke(registry, id);
        } catch (Throwable t) {
            return null;
        }
    }

    /**
     * registry.registerNPC(id, team) and carries the old TrainerNPC's entity over (what rctmod does on reload).
     * Returns the new TrainerNPC. Throws when RCT reports conversion errors (unknown species, move, item...); RCT has
     * then already registered the faulty NPC, so the caller must register the original team again.
     */
    static Object registerNpc(Object registry, String id, Object team) throws Throwable {
        Object old = trainerById(registry, id);
        Object npc;
        // 2.4.1: RCT API 0.16 refuses an id that is already registered ("trainer already registered"): the old one goes first
        if (old != null) regUnregister.invoke(registry, id);
        try {
            npc = regRegisterNPC.invoke(registry, id, team);
        } catch (java.lang.reflect.InvocationTargetException e) {
            if (old != null && regReregister != null && trainerById(registry, id) == null) regReregister.invoke(registry, id, old); // never leave the gym empty
            throw e.getCause() == null ? e : e.getCause();
        }
        if (npc == null) npc = trainerById(registry, id);
        if (old != null && npc != null && cTrainerNPC.isInstance(old)) {
            try {
                Object ent = npcGetEntity.invoke(old);
                if (ent instanceof LivingEntity) npcSetEntity.invoke(npc, ent);
            } catch (Throwable ignored) {
                // RCT sets the entity again at the next battle start
            }
        }
        return npc;
    }

    static boolean isNpc(@Nullable Object trainer) {
        return trainer != null && cTrainerNPC.isInstance(trainer);
    }

    /** The RCT entity of a TrainerNPC (a TrainerMob), or null. */
    @Nullable
    static Object npcEntity(Object npc) {
        try {
            return npcGetEntity.invoke(npc);
        } catch (Throwable t) {
            return null;
        }
    }

    /** TrainerMob#getTrainerId() of an entity, or null. */
    @Nullable
    static String mobTrainerId(@Nullable Object entity) {
        if (entity == null) return null;
        try {
            Object r = entity.getClass().getMethod("getTrainerId").invoke(entity);
            return r == null ? null : r.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    @Nullable
    static ServerPlayer player(@Nullable Object trainer) {
        if (trainer == null || !cTrainerPlayer.isInstance(trainer)) return null;
        try {
            return (ServerPlayer) tpGetPlayer.invoke(trainer);
        } catch (Throwable t) {
            return null;
        }
    }

    // ------------------------------------------------------------------ battle events

    /** A snapshot of an rctapi BattleState (lists of trainers, forced flag, the Cobblemon battle). */
    record Battle(List<?> winners, List<?> losers, List<?> side1, List<?> side2, boolean forced, @Nullable Object battle) {}

    @SuppressWarnings("unchecked")
    @Nullable
    static Battle battle(Object state) {
        try {
            return new Battle((List<?>) orEmpty(bsWinners.invoke(state)), (List<?>) orEmpty(bsLosers.invoke(state)),
                    (List<?>) orEmpty(bsP1.invoke(state)), (List<?>) orEmpty(bsP2.invoke(state)),
                    (Boolean) bsEndForced.invoke(state), bsBattle.invoke(state));
        } catch (Throwable t) {
            return null;
        }
    }

    private static Object orEmpty(Object o) {
        return o == null ? List.of() : o;
    }

    /**
     * Registers a BATTLE_STARTED or BATTLE_ENDED listener on rctmod's rctapi event context (an EventListener proxy;
     * the handler receives the BattleState). False when it could not be registered.
     */
    static boolean listen(boolean ended, Consumer<Object> handler) {
        try {
            Object api = api();
            if (api == null) return false;
            Object ctx = apiGetEventContext.invoke(api);
            InvocationHandler h = (proxy, method, args) -> switch (method.getName()) {
                case "notify" -> {
                    try {
                        handler.accept(eventGetValue.invoke(args[0]));
                    } catch (Throwable t) {
                        TcgShop.LOGGER.warn("[tcgshop] Hard Mode gyms: battle event failed", t);
                    }
                    yield null;
                }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "tcgshop-hardgyms-" + (ended ? "ended" : "started");
                default -> null;
            };
            Object listener = Proxy.newProxyInstance(cListener.getClassLoader(), new Class<?>[]{cListener}, h);
            ctxRegister.invoke(ctx, ended ? evEnded : evStarted, listener);
            return true;
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("[tcgshop] Hard Mode gyms: could not listen to RCT battles", t);
            return false;
        }
    }
}
