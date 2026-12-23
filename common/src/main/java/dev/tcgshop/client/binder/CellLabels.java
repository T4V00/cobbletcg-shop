package dev.tcgshop.client.binder;

import java.util.Locale;

/**
 * 1.5.0: the General Binder cell labels ("x3" on owned duplicates, "007" on missing cards), shared strings for the common
 * values instead of a concatenation or a String.format per cell per frame. Same text as before. Pure Java (no client
 * classes): GuiCacheSelfTest compares them with the old formatting on a server.
 */
public final class CellLabels {
    private CellLabels() {}

    private static final int CACHED = 1000;
    private static final String[] COUNT = new String[CACHED], NUMBER = new String[CACHED];

    /** "x" + count. */
    public static String count(int count) {
        if (count < 0 || count >= CACHED) return "x" + count;
        String s = COUNT[count];
        if (s == null) COUNT[count] = s = "x" + count;
        return s;
    }

    /** The card number padded to 3 digits, or "?" when it has none (negative). */
    public static String number(int number) {
        if (number < 0) return "?";
        if (number >= CACHED) return numberUncached(number);
        String s = NUMBER[number];
        if (s == null) NUMBER[number] = s = numberUncached(number);
        return s;
    }

    public static String numberUncached(int number) {
        return number < 0 ? "?" : String.format(Locale.ROOT, "%03d", number);
    }
}
