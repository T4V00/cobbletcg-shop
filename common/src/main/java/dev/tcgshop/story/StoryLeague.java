package dev.tcgshop.story;

import org.jetbrains.annotations.Nullable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.3.0: the Elite Four and the Champion of each Cobbleverse region (Radical Cobblemon Trainers, datapack
 * COBBLEVERSE-RCT-DP-v21: data/rctmod/trainers/&lt;id&gt;.json). Pure table, so the story can name them without rctmod.
 * compat/rct/HardGyms records a win against one of them as the Progress flags "rcte4:&lt;region&gt;:&lt;id&gt;" (Elite Four)
 * and "rctchamp:&lt;region&gt;" (Champion).
 */
public final class StoryLeague {
    private StoryLeague() {}

    public static final List<String> REGIONS = List.of("kanto", "johto", "hoenn", "sinnoh");
    public static final int ELITE_FOUR = 4;
    public static final String E4_FLAG = "rcte4:", CHAMP_FLAG = "rctchamp:";

    /** trainerId, region, champion. */
    public record Member(String trainerId, String region, boolean champion) {}

    private static final Map<String, Member> BY_ID = new LinkedHashMap<>();

    private static void add(String region, boolean champion, String... ids) {
        for (String id : ids) BY_ID.put(id, new Member(id, region, champion));
    }

    static {
        add("kanto", false, "kanto_league_lorelei", "kanto_league_bruno", "kanto_league_agatha", "kanto_league_lance");
        add("kanto", true, "kanto_champion_blue");
        add("johto", false, "johto_league_pino", "johto_league_koga", "johto_league_bruno", "johto_league_karen");
        add("johto", true, "johto_champion_lance");
        add("hoenn", false, "hoenn_league_fosco", "hoenn_league_frida", "hoenn_league_ester", "hoenn_league_drake");
        add("hoenn", true, "hoenn_champion_rocco");
        add("sinnoh", false, "sinnoh_league_aaron", "sinnoh_league_terrie", "sinnoh_league_vulcano", "sinnoh_league_luciano");
        add("sinnoh", true, "sinnoh_champion_camilla");
    }

    public static @Nullable Member byId(@Nullable String trainerId) {
        return trainerId == null ? null : BY_ID.get(trainerId);
    }

    public static List<Member> all() {
        return List.copyOf(BY_ID.values());
    }

    /** The Progress flag(s) a win against this trainer records (none for an unknown id). */
    public static List<String> flags(@Nullable String trainerId) {
        Member m = byId(trainerId);
        if (m == null) return List.of();
        return m.champion() ? List.of(CHAMP_FLAG + m.region()) : List.of(E4_FLAG + m.region() + ":" + m.trainerId());
    }

    /** The region's champion trainer id ("" for an unknown region). */
    public static String champion(String region) {
        for (Member m : BY_ID.values()) if (m.champion() && m.region().equals(region)) return m.trainerId();
        return "";
    }
}
