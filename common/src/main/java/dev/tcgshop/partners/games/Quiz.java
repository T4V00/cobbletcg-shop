package dev.tcgshop.partners.games;

import net.minecraft.nbt.CompoundTag;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Random;

/** 2.4.0 (partner games): one attempt at a partner's quiz: 5 of their questions with shuffled answers. No Minecraft state. */
public final class Quiz {
    public static final int QUESTIONS = 5, ANSWERS = 4;

    /** The day it belongs to, the question indexes, and per question the answers as shown (0 = the right one). */
    public final long day;
    public final int[] questions;
    public final int[][] order;
    /** Per answered question: right or not. */
    public final boolean[] right;
    public int at;

    private Quiz(long day, int[] questions, int[][] order, boolean[] right, int at) {
        this.day = day;
        this.questions = questions;
        this.order = order;
        this.right = right;
        this.at = at;
    }

    /** A new attempt, or null when the partner has too few questions. */
    public static Quiz create(long day, int total, long seed) {
        if (total < QUESTIONS) return null;
        Random r = new Random(seed);
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < total; i++) all.add(i);
        Collections.shuffle(all, r);
        int[] qs = new int[QUESTIONS];
        int[][] order = new int[QUESTIONS][];
        for (int i = 0; i < QUESTIONS; i++) {
            qs[i] = all.get(i);
            List<Integer> a = new ArrayList<>(List.of(0, 1, 2, 3));
            Collections.shuffle(a, r);
            order[i] = a.stream().mapToInt(Integer::intValue).toArray();
        }
        return new Quiz(day, qs, order, new boolean[QUESTIONS], 0);
    }

    public boolean over() {
        return at >= QUESTIONS;
    }

    /** Answers the current question with the shown position; false when there is none or the position is not valid. */
    public boolean answer(int position) {
        if (over() || position < 0 || position >= ANSWERS) return false;
        right[at] = order[at][position] == 0;
        at++;
        return true;
    }

    public int correct() {
        int n = 0;
        for (int i = 0; i < at; i++) if (right[i]) n++;
        return n;
    }

    public int percent() {
        return correct() * 100 / QUESTIONS;
    }

    /** Bond points for a new best score: 1 to max, one for every started 30 points of improvement (0 = no new best). */
    public static int points(int best, int now, int max) {
        return now <= best ? 0 : Math.min(max, 1 + (now - best - 1) / 30);
    }

    public CompoundTag save() {
        CompoundTag t = new CompoundTag();
        t.putLong("day", day);
        t.putIntArray("qs", questions.clone());
        for (int i = 0; i < QUESTIONS; i++) t.putIntArray("o" + i, order[i].clone());
        byte[] r = new byte[QUESTIONS];
        for (int i = 0; i < QUESTIONS; i++) r[i] = (byte) (right[i] ? 1 : 0);
        t.putByteArray("r", r);
        t.putInt("at", at);
        return t;
    }

    /** null = damaged data or a question the partner no longer has. */
    public static Quiz load(CompoundTag t, int total) {
        int[] qs = t.getIntArray("qs");
        byte[] r = t.getByteArray("r");
        int at = t.getInt("at");
        if (qs.length != QUESTIONS || r.length != QUESTIONS || at < 0 || at > QUESTIONS) return null;
        int[][] order = new int[QUESTIONS][];
        boolean[] right = new boolean[QUESTIONS];
        for (int i = 0; i < QUESTIONS; i++) {
            if (qs[i] < 0 || qs[i] >= total) return null;
            order[i] = t.getIntArray("o" + i).clone();
            int[] sorted = order[i].clone();
            Arrays.sort(sorted);
            if (!Arrays.equals(sorted, new int[]{0, 1, 2, 3})) return null;
            right[i] = r[i] == 1;
        }
        return new Quiz(t.getLong("day"), qs.clone(), order, right, at);
    }
}
