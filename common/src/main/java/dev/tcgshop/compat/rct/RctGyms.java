package dev.tcgshop.compat.rct;

import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.2.0: the 32 Cobbleverse gym leaders (Radical Cobblemon Trainers, datapack COBBLEVERSE-RCT-DP-v21) as a static table,
 * so every part of the mod can name them without rctmod installed. Order inside a region = the datapack's requiredDefeats
 * chain; levelCap = the highest level in the leader's ORIGINAL team (RCT derives the player level cap from it, so the
 * Hard Mode teams keep exactly that level). badgeItem = the leader's own badge from its RCT loot table.
 * The list index + 1 is the Gym Leader Card's custom_model_data.
 */
public final class RctGyms {
    private RctGyms() {}

    /** type = the gym's Pokémon type (lower case); badgeItem = "cobbleversebadges:&lt;region&gt;_&lt;name&gt;_badge". */
    public record Leader(String trainerId, String region, int order, int levelCap, String type, String badgeItem) {
        /** 1..32, the card's custom_model_data. */
        public int index() {
            return LEADERS.indexOf(this) + 1;
        }

        /** Lang key of the display name (tcgshop.leader.&lt;id&gt;); ".title" is appended for the title. */
        public String nameKey() {
            return "tcgshop.leader." + trainerId;
        }

        public String titleKey() {
            return nameKey() + ".title";
        }
    }

    private static Leader l(String id, String region, int order, int cap, String type, String badge) {
        return new Leader(id, region, order, cap, type, "cobbleversebadges:" + badge);
    }

    private static final List<Leader> LEADERS = List.of(
            l("kanto_brock", "kanto", 1, 20, "rock", "kanto_boulder_badge"),
            l("kanto_misty", "kanto", 2, 25, "water", "kanto_cascade_badge"),
            l("kanto_ltsurge", "kanto", 3, 35, "electric", "kanto_thunder_badge"),
            l("kanto_erika", "kanto", 4, 40, "grass", "kanto_rainbow_badge"),
            l("kanto_koga", "kanto", 5, 50, "poison", "kanto_soul_badge"),
            l("kanto_sabrina", "kanto", 6, 55, "psychic", "kanto_marsh_badge"),
            l("kanto_blaine", "kanto", 7, 60, "fire", "kanto_volcano_badge"),
            l("kanto_giovanni", "kanto", 8, 70, "ground", "kanto_earth_badge"),
            l("johto_valerio", "johto", 1, 20, "flying", "johto_zephyr_badge"),
            l("johto_raffaello", "johto", 2, 30, "bug", "johto_hive_badge"),
            l("johto_chiara", "johto", 3, 35, "normal", "johto_plain_badge"),
            l("johto_angelo", "johto", 4, 45, "ghost", "johto_fog_badge"),
            l("johto_furio", "johto", 5, 50, "fighting", "johto_storm_badge"),
            l("johto_jasmine", "johto", 6, 60, "steel", "johto_mineral_badge"),
            l("johto_alfredo", "johto", 7, 65, "ice", "johto_glacier_badge"),
            l("johto_sandra", "johto", 8, 70, "dragon", "johto_rising_badge"),
            l("hoenn_petra", "hoenn", 1, 21, "rock", "hoenn_stone_badge"),
            l("hoenn_rudi", "hoenn", 2, 30, "fighting", "hoenn_knuckle_badge"),
            l("hoenn_walter", "hoenn", 3, 36, "electric", "hoenn_dynamo_badge"),
            l("hoenn_fiammetta", "hoenn", 4, 42, "fire", "hoenn_heat_badge"),
            l("hoenn_norman", "hoenn", 5, 50, "normal", "hoenn_balance_badge"),
            l("hoenn_alice", "hoenn", 6, 56, "flying", "hoenn_feather_badge"),
            l("hoenn_tell", "hoenn", 7, 62, "psychic", "hoenn_mind_badge"),
            l("hoenn_adriano", "hoenn", 8, 70, "water", "hoenn_rain_badge"),
            l("sinnoh_pedro", "sinnoh", 1, 30, "rock", "sinnoh_coal_badge"),
            l("sinnoh_gardenia", "sinnoh", 2, 36, "grass", "sinnoh_forest_badge"),
            l("sinnoh_marzia", "sinnoh", 3, 43, "fighting", "sinnoh_cobble_badge"),
            l("sinnoh_omar", "sinnoh", 4, 49, "water", "sinnoh_fen_badge"),
            l("sinnoh_fannie", "sinnoh", 5, 55, "ghost", "sinnoh_relic_badge"),
            l("sinnoh_ferruccio", "sinnoh", 6, 60, "steel", "sinnoh_mine_badge"),
            l("sinnoh_bianca", "sinnoh", 7, 67, "ice", "sinnoh_icicle_badge"),
            l("sinnoh_corrado", "sinnoh", 8, 75, "electric", "sinnoh_beacon_badge"));

    private static final Map<String, Leader> BY_ID = new LinkedHashMap<>();

    static {
        for (Leader x : LEADERS) BY_ID.put(x.trainerId(), x);
    }

    /** The 32, in region order (kanto, johto, hoenn, sinnoh) then gym order. Works without rctmod. */
    public static List<Leader> leaders() {
        return LEADERS;
    }

    @Nullable
    public static Leader byId(@Nullable String trainerId) {
        return trainerId == null ? null : BY_ID.get(trainerId);
    }

    /** custom_model_data 1..32 -> leader (null outside the range). */
    @Nullable
    public static Leader byIndex(int index) {
        return index >= 1 && index <= LEADERS.size() ? LEADERS.get(index - 1) : null;
    }

    public static boolean isLeader(@Nullable String trainerId) {
        return trainerId != null && BY_ID.containsKey(trainerId);
    }

    /** rctmod + rctapi loaded and every reflective handle resolved. */
    public static boolean available() {
        return RctReflect.available();
    }

    /** Hard mode is switched on in config/tcgshop-hardgyms.json and RCT is usable. */
    public static boolean hardModeOn() {
        return HardGymsConfig.INSTANCE.enabled && available();
    }

    /** RCT's defeated trainer ids of this player that are one of the 32 leaders (empty when rctmod is absent). */
    public static Set<String> defeated(ServerPlayer p) {
        if (p == null || !available()) return Collections.emptySet();
        Set<String> out = new LinkedHashSet<>();
        for (String id : RctReflect.defeatedIds(p)) if (isLeader(id)) out.add(id);
        return out;
    }
}
