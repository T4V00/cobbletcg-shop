package dev.tcgshop.client.phone;

import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;

/**
 * 1.5.0: the phone's per-frame texts (clock, compact numbers, collection percentage), built once per value instead of a
 * String.format (and a Component) every frame. Same strings as before. Pure Java plus chat components (no client
 * classes): GuiCacheSelfTest checks every value against the old formatting on a server.
 */
public final class PhoneFormat {
    private PhoneFormat() {}

    /*
     * Each cache slot holds one immutable entry (key and text together), so a selftest running on the integrated server
     * thread while the phone renders can only cause a miss, never a text paired with the wrong key.
     */
    private record Clock(long key, String text, Component bold) {}

    private record Compact(long v, String text) {}

    private record Percent(int have, int total, String text) {}

    private static volatile Clock clock;

    /** "HH:MM" of a time of day in ticks (0-23999, 0 = midnight), as the phone's status bar and home screen show it. */
    public static String clock(long time) {
        return clockEntry(time).text();
    }

    /** {@link #clock} as a bold literal (the status bar, the home screen and the wallpaper preview). */
    public static Component clockBold(long time) {
        return clockEntry(time).bold();
    }

    private static Clock clockEntry(long time) {
        long key = (time / 1000) * 60 + (time % 1000) * 60 / 1000; // the minute shown
        Clock c = clock;
        if (c == null || c.key() != key) {
            String s = clockUncached(time);
            clock = c = new Clock(key, s, Component.literal(s).withStyle(ChatFormatting.BOLD));
        }
        return c;
    }

    public static String clockUncached(long time) {
        return String.format(Locale.ROOT, "%02d:%02d", time / 1000, (time % 1000) * 60 / 1000);
    }

    /** Direct-mapped cache of {@link #compact}: a frame shows a handful of values (wallet, profit, tiles). */
    private static final int SLOTS = 64;
    private static final Compact[] COMPACT = new Compact[SLOTS];

    /** "1.2k" / "3.4M" / "999", with a leading "-" for negatives (the phone's compact numbers). */
    public static String compact(long v) {
        int slot = (int) ((v ^ (v >>> 29) ^ (v >>> 47)) & (SLOTS - 1));
        Compact e = COMPACT[slot];
        if (e == null || e.v() != v) COMPACT[slot] = e = new Compact(v, compactUncached(v));
        return e.text();
    }

    public static String compactUncached(long v) {
        long a = Math.abs(v);
        String s = a >= 1_000_000 ? String.format(Locale.ROOT, "%.1fM", a / 1e6) : a >= 1000 ? String.format(Locale.ROOT, "%.1fk", a / 1e3) : String.valueOf(a);
        return (v < 0 ? "-" : "") + s;
    }

    private static volatile Percent percent;

    /** "12.3%" of have / total (total > 0), the home screen's collection widget. */
    public static String percent(int have, int total) {
        Percent p = percent;
        if (p == null || p.have() != have || p.total() != total) percent = p = new Percent(have, total, percentUncached(have, total));
        return p.text();
    }

    public static String percentUncached(int have, int total) {
        return String.format(Locale.ROOT, "%.1f%%", have * 100f / total);
    }
}
