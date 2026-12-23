package dev.tcgshop.progress;

import dev.tcgshop.progress.Objectives.Data;
import dev.tcgshop.progress.Objectives.Objective;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

/**
 * 2.2.0: the pure rules of the progression (no Minecraft state), shared by the server tracker and the selftest:
 * chapter completion, the current chapter, the next objective, which objectives may complete now, one evaluation pass
 * (2.3.0: the pace grade is gone).
 */
public final class ProgressLogic {
    private ProgressLogic() {}

    /** Done or skipped (a skipped objective counts as done for its chapter and the end goal). */
    public static boolean satisfied(ProgressState.P d, Objective o, Predicate<Objective> skipped) {
        return d.done.contains(o.id()) || skipped.test(o);
    }

    public static boolean requiresDone(Data data, ProgressState.P d, Objective o, Predicate<Objective> skipped) {
        for (String r : o.requires()) {
            Objective dep = data.find(r);
            if (dep != null && !satisfied(d, dep, skipped)) return false;
        }
        return true;
    }

    /** A chapter is complete once stored, or when every required objective in it is done or skipped. */
    public static boolean chapterComplete(Data data, ProgressState.P d, int chapter, Predicate<Objective> skipped) {
        if (d.chapters.contains(chapter)) return true;
        for (Objective o : data.objectives())
            if (o.chapter() == chapter && !o.optional() && !satisfied(d, o, skipped)) return false;
        return true;
    }

    /** Lowest unfinished chapter (1..N), or N + 1 once every chapter is complete. */
    public static int currentChapter(Data data, ProgressState.P d, Predicate<Objective> skipped) {
        int n = data.chapterCount();
        for (int c = 1; c <= n; c++) if (!chapterComplete(data, d, c, skipped)) return c;
        return n + 1;
    }

    /** 2.2.2: flag set once a player went through the beat_don migration. */
    public static final String MIG_BEAT_DON = "mig:beat_don";
    /** 2.2.2: flag of a player whose end goal reward was already paid before the migration reopened it (no second payment). */
    public static final String LEGEND_PAID = "legend_paid";

    /**
     * 2.2.2: beating Don Cobbledome became the true end goal (required objective beat_don in the last chapter). A save
     * that stored that chapter (and maybe the end goal) before the objective existed gets the chapter and the end goal
     * reopened once, so it also has to pass Don; the old end goal reward is remembered as paid. Returns true when the
     * player's data changed (the flag is always set the first time).
     */
    public static boolean migrateBeatDon(Data data, ProgressState.P d, Predicate<Objective> skipped) {
        if (d.flags.contains(MIG_BEAT_DON)) return false;
        d.flags.add(MIG_BEAT_DON);
        Objective o = data.find("beat_don");
        if (o == null || o.optional() || satisfied(d, o, skipped) || !d.chapters.contains(o.chapter())) return true;
        d.chapters.remove(o.chapter());
        if (d.done.remove(data.endGoal().id())) d.flags.add(LEGEND_PAID);
        return true;
    }

    public static boolean endReached(Data data, ProgressState.P d) {
        return d.done.contains(data.endGoal().id());
    }

    /** May this objective complete now (unlocked chapter, requirements met, not done, not skipped)? */
    public static boolean open(Data data, ProgressState.P d, Objective o, int current, Predicate<Objective> skipped) {
        if (d.done.contains(o.id()) || skipped.test(o)) return false;
        if (o.chapter() > current) return false;
        return requiresDone(data, d, o, skipped);
    }

    /**
     * The objective the HUD shows: the pinned one if still open; else the first open required objective of the current
     * chapter; else the first unfinished required one there (blocked by a requirement); after the last chapter, the
     * first open optional objective (free play); "" when everything is done.
     */
    public static String next(Data data, ProgressState.P d, Predicate<Objective> skipped) {
        int cur = currentChapter(data, d, skipped);
        if (d.pinned != null && !d.pinned.isEmpty()) {
            Objective pin = data.find(d.pinned);
            if (pin != null && open(data, d, pin, cur, skipped)) return pin.id();
        }
        if (cur <= data.chapterCount()) {
            for (Objective o : data.inChapter(cur)) if (!o.optional() && open(data, d, o, cur, skipped)) return o.id();
            for (Objective o : data.inChapter(cur)) if (!o.optional() && !satisfied(d, o, skipped)) return o.id();
            for (Objective o : data.inChapter(cur)) if (open(data, d, o, cur, skipped)) return o.id();
            return "";
        }
        for (Objective o : data.objectives()) if (open(data, d, o, cur, skipped)) return o.id();
        return "";
    }

    /** Result of one evaluation pass. */
    public record Pass(List<Objective> completed, List<Integer> chapters, boolean endGoal) {
        public boolean changed() { return !completed.isEmpty() || !chapters.isEmpty() || endGoal; }
    }

    /**
     * Completes every open objective whose metric reached its target, then the chapters that became complete, repeating
     * while a chapter unlocks more; then the end goal (exactly once). Mutates {@code d}.
     */
    public static Pass evaluate(Data data, ProgressState.P d, Predicate<Objective> skipped, ToLongFunction<Objective> metric) {
        List<Objective> completed = new ArrayList<>();
        List<Integer> chapters = new ArrayList<>();
        boolean end = false;
        int n = data.chapterCount();
        for (int guard = 0; guard < n + 2; guard++) {
            boolean changed = false;
            // objectives completed in this round can satisfy "requires" of later ones in the same round (file order)
            for (int round = 0; round < 4; round++) {
                boolean any = false;
                int cur = currentChapter(data, d, skipped);
                for (Objective o : data.objectives()) {
                    if (!open(data, d, o, cur, skipped)) continue;
                    if (metric.applyAsLong(o) >= o.target()) {
                        d.done.add(o.id());
                        completed.add(o);
                        any = true;
                    }
                }
                if (!any) break;
                changed = true;
            }
            for (int c = 1; c <= n; c++) {
                if (!d.chapters.contains(c) && chapterComplete(data, d, c, skipped)) {
                    d.chapters.add(c);
                    chapters.add(c);
                    changed = true;
                }
            }
            if (!changed) break;
        }
        if (!endReached(data, d) && !data.chapters().isEmpty() && d.chapters.containsAll(data.endGoal().requiresChapters())) {
            d.done.add(data.endGoal().id());
            end = true;
        }
        return new Pass(completed, chapters, end);
    }
}
