package dev.tcgshop.story;

import java.util.List;
import java.util.Locale;

/**
 * 2.3.0: the pure rules of the story mode (no Minecraft state, so {@link StorySelfTest} checks them without a world):
 * the on / off / undecided state machine, what the first phone open shows, whether an older save counts as "played
 * before the story existed", the act of a chapter and of the whole run, when the finale opens, and the HUD act keys.
 * <p>
 * Acts (ROADMAP_STORY.md §1): 0 prologue, 1 "A Fair Counter" (chapters 1-2), 2 "Word of Mouth" (3-4), 3 "Four Regions"
 * (5), 4 "The Long Game" (6 and free play), 5 the finale (Title Match open), 6 the epilogue (TCG Champion, Fair Market).
 */
public final class StoryLogic {
    private StoryLogic() {}

    /** Story mode of a player. UNDECIDED = never asked yet (new players: the prologue decides; older saves: What's New). */
    public static final int UNDECIDED = 0, ON = 1, OFF = 2;

    public static final int ACT_PROLOGUE = 0, ACT_COUNTER = 1, ACT_WORD = 2, ACT_REGIONS = 3, ACT_LONG_GAME = 4, ACT_FINALE = 5,
            ACT_EPILOGUE = 6;

    /** The update the What's New screen presents (stored per player once seen). */
    public static final String VERSION = "2.6.0";

    /** TCG Gym badges that make the League's credentials (all 15 gyms). */
    public static final int CREDENTIAL_BADGES = 15;

    /** What the client opens the first time the phone is used. */
    public enum Screen { NONE, PROLOGUE, PROLOGUE_LEGACY, WHATS_NEW }

    /**
     * Facts that mean a player already played before the story existed (read once, the first time the story sees them).
     * Any one of them is enough.
     */
    public record Signals(int objectivesDone, int progressFlags, int shopsOwned, long packsOpened, boolean phoneSeen,
                          boolean introHeard, boolean partnerChosen, int callsAnswered, boolean carriesPhone, int duelsWon) {}

    public static boolean legacy(Signals s) {
        if (s == null) return false;
        return s.objectivesDone() > 0 || s.progressFlags() > 0 || s.shopsOwned() > 0 || s.packsOpened() > 0 || s.phoneSeen()
                || s.introHeard() || s.partnerChosen() || s.callsAnswered() > 0 || s.carriesPhone() || s.duelsWon() > 0;
    }

    /** The screen of a phone open. enabled = the story system is switched on in the config. */
    public static Screen onPhoneOpen(boolean enabled, int mode, boolean legacy, boolean prologueSeen) {
        if (!enabled) return Screen.NONE;
        return switch (mode) {
            case UNDECIDED -> legacy ? Screen.WHATS_NEW : Screen.PROLOGUE;
            case ON -> prologueSeen ? Screen.NONE : legacy ? Screen.PROLOGUE_LEGACY : Screen.PROLOGUE;
            default -> Screen.NONE;
        };
    }

    /**
     * The mode after a client action: "prologue_done" / "start" / "on" turn the story on, "off" / "keep" turn it off,
     * anything else keeps it.
     */
    public static int apply(int mode, String op) {
        if (op == null) return mode;
        return switch (op.toLowerCase(Locale.ROOT)) {
            case "prologue_done", "start", "on" -> ON;
            case "off", "keep" -> OFF;
            default -> mode;
        };
    }

    /**
     * Story calls, partner calls, hangouts, gifts and reactions run: the story is on and its prologue was seen (or the
     * whole story system is switched off in the config: then everything behaves like before 2.3.0).
     */
    public static boolean active(boolean enabled, int mode, boolean prologueSeen) {
        return !enabled || (mode == ON && prologueSeen);
    }

    /** The act a chapter belongs to (chapter 7+ = every chapter done: still the long game until the finale). */
    public static int actOfChapter(int chapter) {
        if (chapter <= 2) return ACT_COUNTER;
        if (chapter <= 4) return ACT_WORD;
        if (chapter == 5) return ACT_REGIONS;
        return ACT_LONG_GAME;
    }

    /** The act of the run: champion = epilogue, finale open = finale, else the chapter's act. */
    public static int act(int chapter, boolean finaleOpen, boolean champion) {
        if (champion) return ACT_EPILOGUE;
        if (finaleOpen) return ACT_FINALE;
        return actOfChapter(chapter);
    }

    /** 2.6.0: Don Cobbledome can only be challenged on the day of his announcement: every chapter is done. */
    public static boolean willPlay(int chapter) {
        return chapter > 6;
    }

    /** The Title Match opens once he would play ({@link #willPlay}) and the player holds the fifteen badges. */
    public static boolean finaleOpen(boolean willPlay, int tcgBadges) {
        return willPlay && tcgBadges >= CREDENTIAL_BADGES;
    }

    /** Roman numeral of an act for the HUD ("" outside 1-4). */
    public static String roman(int act) {
        return switch (act) {
            case 1 -> "I";
            case 2 -> "II";
            case 3 -> "III";
            case 4 -> "IV";
            default -> "";
        };
    }

    /** Lang key of a chapter's story title in the objectives HUD ("Act I · A Fair Counter"). */
    public static String chapterKey(int chapter) {
        return "tcgshop.story.ch." + chapter;
    }

    public static String chapterDescKey(int chapter) {
        return "tcgshop.story.ch." + chapter + ".desc";
    }

    /** Lang key of an act's title (act 0-6). */
    public static String actKey(int act) {
        return "tcgshop.story.act." + Math.max(0, Math.min(ACT_EPILOGUE, act));
    }

    /** Story call script of a finished chapter (Prof. Oak frames it in the story), or of the end goal. */
    public static String chapterScript(int chapter, boolean endGoal) {
        return endGoal ? "story_end_goal" : "story_ch_" + Math.max(1, Math.min(6, chapter));
    }

    /** Every story call script id (scripts.json defines each; Prof. Oak is always the caller). */
    public static final List<String> SCRIPTS;

    static {
        java.util.List<String> s = new java.util.ArrayList<>();
        for (int i = 1; i <= 6; i++) s.add("story_ch_" + i);
        s.add("story_end_goal");
        for (String r : StoryLeague.REGIONS) s.add("story_league_" + r);
        s.add("story_credentials");
        s.add("story_dragon");
        s.add("story_wither");
        s.add("story_finale");
        s.add("story_champion");
        s.add("story_epilogue");
        s.add("story_don_call"); // 2.4.0
        for (String x : List.of("oak_first", "don_auction", "case_5", "proton", "giovanni", "case_10", "second_house", "sanctuary")) s.add("story_" + x); // 2.6.0
        s.add("story_prologue");
        s.add("story_prologue_legacy");
        SCRIPTS = List.copyOf(s);
    }

    private static final java.util.Set<String> PLOT = java.util.Set.of("story_oak_first", "story_don_auction", "story_case_5", "story_giovanni",
            "story_case_10", "story_credentials", "story_don_call", "story_finale", "don_finale", "story_champion", "story_epilogue", "story_second_house",
            "story_end_goal", "raffle_1", "raffle_2", "raffle_3");

    public static boolean storyScript(String script) {
        return script != null && script.startsWith("story_");
    }

    /** Beats whose condition is already true when the story starts are not replayed, except the ones the plot needs. */
    public static boolean replayOnStart(String beat) {
        return PLOT.contains(beat);
    }
}
