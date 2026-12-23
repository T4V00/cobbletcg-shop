package dev.tcgshop.story;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.6.0: the plates Don Cobbledome had engraved: every legendary, mythical and Ultra Beast in groups. The first capture of
 * a group brings a word from Prof. Oak and the partner; walking into one of their places does the same with Looker, whose
 * vans were there first. Places come from Legendary Monuments (any structure of that mod), the Cobbleverse structures, and
 * any other mod's structure whose name holds a known word. Without those mods only the captures speak.
 */
public final class Legends {
    private Legends() {}

    /** Group id -> species (Cobblemon ids). The order is the order of the plates on the wall. */
    public static final Map<String, List<String>> GROUPS;
    private static final Map<String, String> BY_SPECIES = new HashMap<>();
    /** Word in a structure's name -> group, the first match wins. */
    private static final Map<String, String> PLACES = new LinkedHashMap<>();
    public static final String MONUMENTS = "legendarymonuments";

    static {
        Map<String, List<String>> g = new LinkedHashMap<>();
        g.put("birds", List.of("articuno", "zapdos", "moltres"));
        g.put("mew", List.of("mewtwo", "mew"));
        g.put("beasts", List.of("raikou", "entei", "suicune"));
        g.put("tower", List.of("lugia", "hooh"));
        g.put("celebi", List.of("celebi"));
        g.put("regis", List.of("regirock", "regice", "registeel", "regigigas", "regieleki", "regidrago"));
        g.put("eon", List.of("latias", "latios"));
        g.put("weather", List.of("kyogre", "groudon", "rayquaza"));
        g.put("wish", List.of("jirachi", "deoxys"));
        g.put("lakes", List.of("uxie", "mesprit", "azelf"));
        g.put("creation", List.of("dialga", "palkia", "giratina"));
        g.put("arceus", List.of("arceus"));
        g.put("heatran", List.of("heatran"));
        g.put("dreams", List.of("cresselia", "darkrai"));
        g.put("sea", List.of("manaphy", "phione"));
        g.put("shaymin", List.of("shaymin"));
        g.put("victini", List.of("victini"));
        g.put("swords", List.of("cobalion", "terrakion", "virizion", "keldeo"));
        g.put("forces", List.of("tornadus", "thundurus", "landorus", "enamorus"));
        g.put("tao", List.of("reshiram", "zekrom", "kyurem"));
        g.put("song", List.of("meloetta", "genesect"));
        g.put("life", List.of("xerneas", "yveltal", "zygarde"));
        g.put("rings", List.of("hoopa", "diancie", "volcanion"));
        g.put("tapus", List.of("tapukoko", "tapulele", "tapubulu", "tapufini"));
        g.put("cosmos", List.of("cosmog", "cosmoem", "solgaleo", "lunala", "necrozma"));
        g.put("silvally", List.of("typenull", "silvally"));
        g.put("alola", List.of("magearna", "marshadow", "zeraora", "meltan", "melmetal"));
        g.put("beyond", List.of("nihilego", "buzzwole", "pheromosa", "xurkitree", "celesteela", "kartana", "guzzlord", "poipole", "naganadel", "stakataka", "blacephalon"));
        g.put("heroes", List.of("zacian", "zamazenta", "eternatus"));
        g.put("dojo", List.of("kubfu", "urshifu", "zarude"));
        g.put("crown", List.of("calyrex", "glastrier", "spectrier"));
        g.put("ruin", List.of("chienpao", "chiyu", "tinglu", "wochien"));
        g.put("paldea", List.of("koraidon", "miraidon"));
        g.put("masks", List.of("ogerpon", "okidogi", "munkidori", "fezandipiti", "pecharunt"));
        g.put("terapagos", List.of("terapagos"));
        GROUPS = java.util.Collections.unmodifiableMap(g);
        g.forEach((k, l) -> l.forEach(s -> BY_SPECIES.put(s, k)));

        String[][] w = {{"giratina", "creation"}, {"distortion", "creation"}, {"turnback", "creation"}, {"spear_pillar", "creation"}, {"dialga", "creation"},
                {"palkia", "creation"}, {"eternatus", "heroes"}, {"throneroom", "heroes"}, {"knight", "heroes"}, {"slumbering", "heroes"}, {"firescourge", "ruin"},
                {"grasswither", "ruin"}, {"groundblight", "ruin"}, {"icerend", "ruin"}, {"lake", "lakes"}, {"stark", "heatran"}, {"outskirt", "swords"},
                {"crown", "crown"}, {"frost_carrot", "crown"}, {"dawn_tower", "crown"}, {"dusk_tower", "crown"}, {"lugia", "tower"}, {"whirl", "tower"}, {"bell_tower", "tower"},
                {"tin_tower", "tower"}, {"burned", "beasts"}, {"burnt", "beasts"}, {"snowpoint", "regis"}, {"yveltal", "life"}, {"xerneas", "life"}, {"zygarde", "life"},
                {"tree_of_life", "life"}, {"reawakening", "swords"}, {"thalic", "tapus"}, {"amphitheater", "song"}, {"final_island", "eon"}, {"southern_island", "eon"},
                {"dragonspiral", "tao"}, {"regi", "regis"}, {"sky_pillar", "weather"}, {"cocoon", "life"}, {"shrine", "ruin"}};
        for (String[] a : w) PLACES.put(a[0], a[1]);
    }

    /** The group of a species ("cobblemon:ho_oh", "Ho-Oh" and "hooh" are the same), or null. */
    public static String group(String species) {
        if (species == null) return null;
        String s = species.toLowerCase(java.util.Locale.ROOT);
        return BY_SPECIES.get(s.substring(s.indexOf(':') + 1).replaceAll("[^a-z0-9]", ""));
    }

    /**
     * What a structure is to the story: a group, "rocket" (the Team Rocket tower), "unknown" (a monument nobody has a name
     * for yet) or null (none of our business).
     */
    public static String place(ResourceLocation id) {
        if (id == null || id.getNamespace().equals("minecraft") || id.getNamespace().equals("tcgshop")) return null;
        String p = id.getPath().toLowerCase(java.util.Locale.ROOT);
        if (p.contains("rocket")) return "rocket";
        boolean ours = id.getNamespace().equals(MONUMENTS), legend = ours || p.contains("legendary") || p.contains("mythical");
        for (Map.Entry<String, String> e : BY_SPECIES.entrySet()) if (e.getKey().length() > 3 && p.replace("_", "").contains(e.getKey())) return e.getValue();
        if (p.endsWith("/mew") || p.equals("mew")) return "mew";
        if (legend || id.getNamespace().equals("cobbleverse")) for (Map.Entry<String, String> e : PLACES.entrySet()) if (p.contains(e.getKey())) return e.getValue();
        return legend ? "unknown" : null;
    }

    public static Component name(String species) {
        return Component.translatable("cobblemon.species." + species + ".name");
    }

    /** The group's names on one line. */
    public static Component names(String group) {
        List<String> l = GROUPS.getOrDefault(group, List.of());
        var c = Component.empty();
        for (int i = 0; i < l.size() && i < 3; i++) c.append(i == 0 ? "" : ", ").append(name(l.get(i)));
        return c;
    }

    /** The n-th plate on the wall: up to three names and nobody behind it. */
    public static Component[] plate(int n) {
        List<String> l = new java.util.ArrayList<>(GROUPS.values()).get(n);
        Component[] out = {Component.empty(), Component.empty(), Component.empty(), Component.translatable("tcgshop.sanctuary.plate.empty")};
        for (int i = 0; i < 3 && i < l.size(); i++) out[l.size() == 1 ? 1 : i] = name(l.get(i));
        return out;
    }

    /** Story.scan: the story-relevant places the player is standing in. */
    static java.util.Set<String> placesAt(ServerPlayer p) {
        java.util.Set<String> out = new java.util.LinkedHashSet<>();
        var level = p.serverLevel();
        if (!level.isLoaded(p.blockPosition())) return out;
        var reg = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        for (var st : level.structureManager().getAllStructuresAt(p.blockPosition()).keySet()) {
            String g = place(reg.getKey(st));
            if (g == null || !level.structureManager().getStructureAt(p.blockPosition(), st).isValid()) continue;
            out.add(g);
        }
        return out;
    }
}
