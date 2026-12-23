package dev.tcgshop.compat;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): what the mod needs to know about one Pokémon of a player's party (species, types, ability, level,
 * shiny; plus IV total, legendary/mythical labels and the tradeable flag for the Pokémon trader), by reflection on
 * Cobblemon's Pokemon (getters javap-checked on 1.7.3 and 1.8.4). Everything returns null / empty on any failure.
 */
public final class CobblemonMonInfo {
    private CobblemonMonInfo() {}

    public record Info(String species, List<String> types, String ability, int level, boolean shiny) {}

    /** 2.0.0: Info plus the trader's valuation inputs. ivTotal 0..186; legendary covers the "legendary", "mythical" and "ultra_beast" labels. */
    public record Details(UUID uuid, Info info, int ivTotal, boolean legendary, boolean tradeable) {}

    private static final Map<Class<?>, Map<String, Method>> METHODS = new HashMap<>();

    @Nullable
    public static Info info(ServerPlayer p, UUID mon) {
        Details d = details(p, mon);
        return d == null ? null : d.info();
    }

    @Nullable
    public static Details details(ServerPlayer p, UUID mon) {
        if (p == null || mon == null) return null;
        for (Details d : party(p)) if (d.uuid().equals(mon)) return d;
        return null;
    }

    /** The whole party (empty without Cobblemon). */
    public static List<Details> party(ServerPlayer p) {
        List<Details> out = new ArrayList<>();
        if (p == null || !CobblemonSpawn.available()) return out;
        Object party;
        try {
            Class<?> ext = Class.forName("com.cobblemon.mod.common.util.PlayerExtensionsKt");
            party = ext.getMethod("party", ServerPlayer.class).invoke(null, p);
        } catch (Throwable e) {
            return out;
        }
        if (!(party instanceof Iterable<?> it)) return out;
        for (Object pk : it) {
            if (pk == null) continue;
            Details d = read(pk);
            if (d != null) out.add(d);
        }
        return out;
    }

    @Nullable
    private static Details read(Object pk) {
        try {
            if (!(call(pk, "getUuid") instanceof UUID id)) return null;
            String species = CobblemonHooks.speciesId(pk);
            List<String> types = new ArrayList<>();
            if (call(pk, "getTypes") instanceof Iterable<?> ts) for (Object t : ts) {
                Object n = call(t, "getName");
                if (n != null) types.add(n.toString().toLowerCase(Locale.ROOT));
            }
            Object ab = call(pk, "getAbility");
            Object abName = ab == null ? null : call(ab, "getName");
            int level = call(pk, "getLevel") instanceof Integer i ? i : 1;
            boolean shiny = Boolean.TRUE.equals(call(pk, "getShiny"));
            Object ivs = call(pk, "getIvs");
            int iv = ivs != null && call(ivs, "total") instanceof Integer t ? t : 0;
            Object sp = call(pk, "getSpecies");
            boolean legendary = false;
            if (sp != null && call(sp, "getLabels") instanceof Set<?> labels)
                for (Object l : labels) {
                    String s = String.valueOf(l).toLowerCase(Locale.ROOT);
                    if (s.equals("legendary") || s.equals("mythical") || s.equals("ultra_beast")) legendary = true;
                }
            Object tr = call(pk, "getTradeable");
            boolean tradeable = tr == null || Boolean.TRUE.equals(tr);
            return new Details(id, new Info(species, List.copyOf(types), abName == null ? "" : abName.toString().toLowerCase(Locale.ROOT), level, shiny),
                    Math.max(0, Math.min(186, iv)), legendary, tradeable);
        } catch (Throwable e) {
            return null;
        }
    }

    /** Cached no-arg/n-arg public method call; null on any failure. */
    @Nullable
    static synchronized Object call(Object target, String name) {
        try {
            Map<String, Method> byName = METHODS.computeIfAbsent(target.getClass(), k -> new HashMap<>());
            Method m = byName.get(name);
            if (m == null && !byName.containsKey(name)) {
                for (Method x : target.getClass().getMethods()) if (x.getName().equals(name) && x.getParameterCount() == 0) { m = x; break; }
                byName.put(name, m);
            }
            return m == null ? null : m.invoke(target);
        } catch (Throwable e) {
            return null;
        }
    }
}
