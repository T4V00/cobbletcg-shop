package dev.tcgshop.partners.games;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;

/** 2.4.0 (partner games): everything one player has done with one partner's games, and the once-a-day rules (pure). */
public final class GameRecord {
    /** Answers not to repeat soon. */
    static final int RECENT = 16;
    private static final long NEVER = Long.MIN_VALUE;

    public int wins, plays, streak, best;
    public long lastWin = NEVER;
    /** The last daily puzzle (null = none yet); it stays after the end so its result can be looked at again. */
    public Round daily;
    /** The last quiz attempt (its day blocks another one) and the best score in percent. */
    public long quizDay = NEVER;
    public CompoundTag quiz = new CompoundTag();
    public int quizBest;
    /** Favours finished (= the index of the next one), the active one's counter and the day of the last completion. */
    public int favoursDone, favourProgress;
    public boolean favourActive;
    public long favourDay = NEVER;
    public final List<String> recent = new ArrayList<>();

    // ------------------------------------------------------------------ daily puzzle

    /** One attempt a day: the day's puzzle was already started. */
    public boolean startedToday(long today) {
        return daily != null && daily.day == today;
    }

    public void start(Round r) {
        daily = r;
        plays++;
        remember(r);
    }

    public void remember(Round r) {
        if (r.answer == null) return;
        recent.remove(r.answer.id());
        recent.add(r.answer.id());
        while (recent.size() > RECENT) recent.remove(0);
    }

    /** The daily puzzle ended: counts the win (consecutive days make the streak) or breaks the streak. */
    public void finish(boolean won, long day) {
        if (!won) {
            streak = 0;
            return;
        }
        if (lastWin == day) return; // never twice for one day
        streak = lastWin != NEVER && lastWin == day - 1 ? streak + 1 : 1;
        lastWin = day;
        best = Math.max(best, streak);
        wins++;
    }

    /** The streak as of today: a day without a win ends it. */
    public int streakOn(long today) {
        return lastWin != NEVER && today - lastWin <= 1 ? streak : 0;
    }

    // ------------------------------------------------------------------ quiz

    /** Saves a finished quiz; returns the bond points for a new best (0 = none). */
    public int quizDone(int percent, int maxPoints) {
        int pts = Quiz.points(quizBest, percent, maxPoints);
        quizBest = Math.max(quizBest, Math.min(100, percent));
        return pts;
    }

    // ------------------------------------------------------------------ favours

    /** The next favour may be asked for: none active, some left and none finished today. */
    public boolean canAsk(long today, int total) {
        return !favourActive && favoursDone < total && favourDay != today;
    }

    public void ask() {
        favourActive = true;
        favourProgress = 0;
    }

    /** Counts towards the active favour; returns whether the counter moved. */
    public boolean count(int amount, int need) {
        if (!favourActive || amount <= 0 || favourProgress >= need) return false;
        favourProgress = (int) Math.min(need, (long) favourProgress + amount);
        return true;
    }

    public void favourDone(long today) {
        favourActive = false;
        favourProgress = 0;
        favoursDone++;
        favourDay = today;
    }

    // ------------------------------------------------------------------ NBT

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putInt("wins", wins);
        t.putInt("plays", plays);
        t.putInt("streak", streak);
        t.putInt("best", best);
        t.putLong("lastWin", lastWin);
        if (daily != null) t.put("daily", daily.save());
        t.putLong("quizDay", quizDay);
        if (!quiz.isEmpty()) t.put("quiz", quiz.copy());
        t.putInt("quizBest", quizBest);
        t.putInt("favours", favoursDone);
        t.putInt("favourAt", favourProgress);
        t.putBoolean("favourOn", favourActive);
        t.putLong("favourDay", favourDay);
        ListTag l = new ListTag();
        for (String s : recent) l.add(StringTag.valueOf(s));
        t.put("recent", l);
        return t;
    }

    /** Missing or impossible values become safe ones. */
    public static GameRecord load(CompoundTag t) {
        GameRecord r = new GameRecord();
        r.wins = Math.max(0, t.getInt("wins"));
        r.plays = Math.max(r.wins, t.getInt("plays"));
        r.streak = Math.max(0, Math.min(r.wins, t.getInt("streak")));
        r.best = Math.max(r.streak, Math.min(r.wins, t.getInt("best")));
        r.lastWin = day(t, "lastWin");
        if (t.contains("daily", Tag.TAG_COMPOUND)) r.daily = Round.load(t.getCompound("daily"));
        r.quizDay = day(t, "quizDay");
        r.quiz = t.getCompound("quiz").copy();
        r.quizBest = Math.max(0, Math.min(100, t.getInt("quizBest")));
        r.favoursDone = Math.max(0, Math.min(100, t.getInt("favours")));
        r.favourProgress = Math.max(0, t.getInt("favourAt"));
        r.favourActive = t.getBoolean("favourOn");
        r.favourDay = day(t, "favourDay");
        for (Tag s : t.getList("recent", Tag.TAG_STRING)) if (r.recent.size() < RECENT) r.recent.add(s.getAsString());
        return r;
    }

    private static long day(CompoundTag t, String k) {
        return t.contains(k, Tag.TAG_ANY_NUMERIC) ? t.getLong(k) : NEVER;
    }
}
