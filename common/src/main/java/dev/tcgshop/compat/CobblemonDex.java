package dev.tcgshop.compat;

import dev.tcgshop.TcgShop;
import dev.tcgshop.cobblemon.MonProgress;
import dev.tcgshop.partners.games.Mon;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.4.0 (partner games): the species table of the installed Cobblemon (types, generation, evolution stage, size) for the
 * partner puzzles, by reflection on PokemonSpecies / Species (getters javap-checked on 1.7.3). Server side; read once and
 * kept until {@link #invalidate}. Without Cobblemon, or when a getter is missing, the table is empty and the puzzles
 * that need it are not offered.
 */
public final class CobblemonDex {
    private CobblemonDex() {}

    private static volatile @Nullable Map<String, Mon> table;
    private static volatile List<Mon> playable = List.of();
    private static boolean warned;

    /** Data packs were reloaded or the server stopped. */
    public static synchronized void invalidate() {
        table = null;
        playable = List.of();
    }

    /** A species by id, spelled in any way MonProgress.norm accepts ("mr-mime", "cobblemon:mrmime"); null = unknown. */
    public static @Nullable Mon find(String species) {
        return all().get(MonProgress.norm(species));
    }

    /** The species players can meet (Cobblemon's "implemented" flag), in National Dex order. */
    public static List<Mon> playable() {
        all();
        return playable;
    }

    /** Every species of the National Dex, implemented or not. */
    public static Map<String, Mon> all() {
        Map<String, Mon> t = table;
        return t != null ? t : read();
    }

    private static synchronized Map<String, Mon> read() {
        if (table != null) return table;
        if (!CobblemonSpawn.available()) return table = Map.of();
        Map<String, Mon> out = new LinkedHashMap<>();
        List<Mon> can = new ArrayList<>();
        try {
            Object all = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies").getMethod("getSpecies").invoke(null);
            for (Object sp : (Iterable<?>) all) {
                Mon m = mon(sp);
                if (m == null || out.putIfAbsent(m.id(), m) != null) continue;
                if (Boolean.TRUE.equals(CobblemonMonInfo.call(sp, "getImplemented"))) can.add(m);
            }
        } catch (Throwable e) {
            if (!warned) {
                warned = true;
                TcgShop.LOGGER.warn("2.4.0: no species data from Cobblemon ({}): only the card price puzzle is offered", e.toString());
            }
        }
        if (out.isEmpty()) return out; // the species may not be loaded yet: asked again next time
        can.sort(Comparator.comparingInt(Mon::dex));
        playable = List.copyOf(can);
        return table = Collections.unmodifiableMap(out);
    }

    private static @Nullable Mon mon(Object sp) {
        String id = MonProgress.norm(path(sp));
        if (id.isEmpty() || !(CobblemonMonInfo.call(sp, "getNationalPokedexNumber") instanceof Integer dex) || dex <= 0) return null;
        String t1 = type(CobblemonMonInfo.call(sp, "getPrimaryType")), t2 = type(CobblemonMonInfo.call(sp, "getSecondaryType"));
        if (t1.isEmpty()) return null;
        int stage = 1;
        for (Object s = previous(sp); s != null && stage < 4; s = previous(s)) stage++;
        return new Mon(id, dex, t1, t2.equals(t1) ? "" : t2, Mon.genOf(dex), stage, number(sp, "getHeight"), number(sp, "getWeight"));
    }

    private static String path(Object species) {
        return CobblemonMonInfo.call(species, "getResourceIdentifier") instanceof net.minecraft.resources.ResourceLocation r ? r.getPath() : "";
    }

    private static @Nullable Object previous(Object species) {
        Object pre = CobblemonMonInfo.call(species, "getPreEvolution");
        return pre == null ? null : CobblemonMonInfo.call(pre, "getSpecies");
    }

    private static String type(@Nullable Object t) {
        Object n = t == null ? null : CobblemonMonInfo.call(t, "getName");
        return n == null ? "" : n.toString().toLowerCase(java.util.Locale.ROOT);
    }

    private static int number(Object sp, String getter) {
        return CobblemonMonInfo.call(sp, getter) instanceof Number n ? Math.max(0, Math.round(n.floatValue())) : 0;
    }
}
