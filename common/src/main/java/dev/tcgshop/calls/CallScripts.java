package dev.tcgshop.calls;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 2.2.0: server mirror of assets/tcgshop/calls/scripts.json (the client owns the lines; the server only needs the valid
 * ids), the four professors and the pure helpers that pick a professor and an advice script. No Minecraft state here, so
 * the selftest can check it without a world.
 */
public final class CallScripts {
    private CallScripts() {}

    /** Professors by region (Prof. Oak = Kanto, the fallback). */
    public static final List<String> PROFS = List.of("oak", "elm", "birch", "rowan");
    public static final List<String> REGIONS = List.of("kanto", "johto", "hoenn", "sinnoh");

    /** Advice scripts for the common blockers (see {@link #stuckScript}). */
    public static final List<String> STUCK = List.of("stuck_generic", "stuck_shop_tier", "stuck_money", "stuck_gyms",
            "stuck_badges", "stuck_duels", "stuck_collection", "stuck_catch");

    /** Every valid script id (scripts.json must define each one; the selftest checks both directions). */
    public static final Set<String> IDS;

    static {
        Set<String> s = new LinkedHashSet<>();
        s.add("intro");
        s.add("checkin");
        for (int i = 1; i <= 6; i++) s.add("chapter_" + i + "_done");
        s.add("end_goal");
        s.addAll(STUCK);
        s.add("first_shop");
        s.add("first_rct_badge");
        for (String r : REGIONS) s.add("region_complete_" + r);
        s.add("netherite_shop");
        s.add("hard_gym_beaten");
        s.add("vevent_announce");
        s.add("vevent_won");
        s.add("catch_card_first");
        s.addAll(dev.tcgshop.story.StoryLogic.SCRIPTS); // 2.3.0 (story): Prof. Oak's story calls
        s.add("react"); // 2.3.0 (story phase 3): the partner's short reaction call (partners.PartnerReactions#react)
        s.add("scene"); // 2.4.0: a branching conversation (scene.SceneRunner; args: owner, scene id)
        IDS = java.util.Collections.unmodifiableSet(s);
    }

    public static boolean valid(String id) {
        return id != null && IDS.contains(id);
    }

    /** The professor of a region ("" or unknown = Prof. Oak). */
    public static String profFor(String region) {
        int i = region == null ? -1 : REGIONS.indexOf(region.toLowerCase(Locale.ROOT));
        return PROFS.get(Math.max(0, i));
    }

    /** "auto" or empty = the region's professor; a known professor id is kept. */
    public static String resolveProf(String wanted, String region) {
        if (wanted != null && PROFS.contains(wanted)) return wanted;
        return profFor(region);
    }

    /**
     * The advice script for a player stuck on this objective id (the progress part's ids; matched by keywords so new
     * objectives still get a fitting call).
     */
    public static String stuckScript(String nextObjective) {
        String id = nextObjective == null ? "" : nextObjective.toLowerCase(Locale.ROOT);
        if (id.isEmpty()) return "stuck_generic";
        if (id.contains("rct") || id.contains("kanto") || id.contains("johto") || id.contains("hoenn") || id.contains("sinnoh")
                || id.contains("brock") || id.contains("leader") || id.contains("gym_cv") || id.contains("cobbleverse") || id.startsWith("hard")) return "stuck_gyms";
        if (id.contains("badge") || id.contains("tcg_gym") || id.contains("gym")) return "stuck_badges";
        if (id.contains("tier") || id.contains("shop") || id.contains("netherite") || id.contains("mission")) return "stuck_shop_tier";
        if (id.contains("money") || id.contains("balance") || id.contains("cash") || id.contains("rich") || id.contains("dollar")) return "stuck_money";
        if (id.contains("duel") || id.contains("league") || id.contains("rating") || id.contains("vevent") || id.contains("event")) return "stuck_duels";
        if (id.contains("catch") || id.contains("caught") || id.contains("species") || id.contains("pokemon")) return "stuck_catch";
        if (id.contains("card") || id.contains("collect") || id.contains("unique") || id.contains("grade") || id.contains("pack")) return "stuck_collection";
        return "stuck_generic";
    }

    /** Clamped call priority: 0 advice, 1 progress, 2 milestone. */
    public static int priority(int p) {
        return Math.max(0, Math.min(2, p));
    }
}
