package dev.tcgshop.partners.games;

import java.util.Arrays;

/** 2.4.0 (partner games): the clue rules of the guessing puzzles (pure). HIGHER = the answer is higher than the guess. */
public final class Clues {
    private Clues() {}

    public static final byte MISS = 0, PARTIAL = 1, MATCH = 2, HIGHER = 3, LOWER = 4;
    /** Cells of a Who's That row: type 1, type 2, generation, stage, height, weight. */
    public static final int CELLS = 6;

    public static byte[] compare(Mon guess, Mon answer) {
        return new byte[]{type(guess.t1(), answer.t1(), answer.t2()), type(guess.t2(), answer.t2(), answer.t1()),
                number(guess.gen(), answer.gen()), number(guess.stage(), answer.stage()),
                number(guess.height(), answer.height()), number(guess.weight(), answer.weight())};
    }

    /** Same slot = match (no second type on both counts too), the answer's other slot = partial. */
    static byte type(String guess, String same, String other) {
        if (guess.equals(same)) return MATCH;
        return !guess.isEmpty() && guess.equals(other) ? PARTIAL : MISS;
    }

    static byte number(int guess, int answer) {
        return guess == answer ? MATCH : answer > guess ? HIGHER : LOWER;
    }

    /**
     * Six Letters marks: right place = MATCH, elsewhere = PARTIAL, else MISS. A repeated letter is only marked as often as
     * the answer has it (exact places first, then left to right).
     */
    public static byte[] letters(String guess, String answer) {
        byte[] out = new byte[guess.length()];
        int[] left = new int[26];
        for (int i = 0; i < answer.length(); i++) {
            if (i < guess.length() && guess.charAt(i) == answer.charAt(i)) out[i] = MATCH;
            else {
                int c = answer.charAt(i) - 'a';
                if (c >= 0 && c < 26) left[c]++;
            }
        }
        for (int i = 0; i < guess.length(); i++) {
            int c = guess.charAt(i) - 'a';
            if (out[i] != MATCH && c >= 0 && c < 26 && left[c] > 0) {
                left[c]--;
                out[i] = PARTIAL;
            }
        }
        return out;
    }

    public static boolean all(byte[] marks, byte want) {
        for (byte b : marks) if (b != want) return false;
        return marks.length > 0;
    }

    public static int count(byte[] marks, byte what) {
        int n = 0;
        for (byte b : marks) if (b == what) n++;
        return n;
    }

    /** Marks from a save or a packet: the wanted length, unknown values become MISS. */
    public static byte[] clean(byte[] marks, int length) {
        byte[] out = marks == null ? new byte[length] : Arrays.copyOf(marks, length);
        for (int i = 0; i < out.length; i++) if (out[i] < MISS || out[i] > LOWER) out[i] = MISS;
        return out;
    }
}
