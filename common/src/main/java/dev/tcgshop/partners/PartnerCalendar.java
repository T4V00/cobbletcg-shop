package dev.tcgshop.partners;

/**
 * 2.3.0 (partners phase 4): the in-game calendar of partner birthdays and bond anniversaries. Pure (no Minecraft state).
 * <p>
 * World day 0 is the 1st of January; a year has 12 months of {@code daysPerMonth} in-game days (CallsConfig
 * calendarDaysPerMonth, default 8, so a year is 96 in-game days = 32 hours of play). A partner's birthday (month + day of
 * the real calendar, partners.json) falls on the in-game day {@code ceil(day * daysPerMonth / 31)} of that month, so every
 * birthday exists whatever the month length. With 31 days per month the calendar is the real one (minus leap days).
 */
public final class PartnerCalendar {
    private PartnerCalendar() {}

    public static final int MONTHS = 12;

    public static int clampMonthDays(int daysPerMonth) {
        return Math.max(1, Math.min(31, daysPerMonth));
    }

    public static long yearDays(int daysPerMonth) {
        return (long) MONTHS * clampMonthDays(daysPerMonth);
    }

    /** Month 1..12 of a world day. */
    public static int month(long day, int daysPerMonth) {
        int dpm = clampMonthDays(daysPerMonth);
        return (int) (Math.floorMod(day, yearDays(dpm)) / dpm) + 1;
    }

    /** Day of the month 1..daysPerMonth of a world day. */
    public static int dayOfMonth(long day, int daysPerMonth) {
        int dpm = clampMonthDays(daysPerMonth);
        return (int) (Math.floorMod(day, yearDays(dpm)) % dpm) + 1;
    }

    /** The in-game day of the month (1..daysPerMonth) a real day of the month (1..31) falls on. */
    public static int scaledDay(int realDay, int daysPerMonth) {
        int dpm = clampMonthDays(daysPerMonth);
        int d = Math.max(1, Math.min(31, realDay));
        return Math.max(1, Math.min(dpm, (d * dpm + 30) / 31));
    }

    public static boolean isBirthday(int birthMonth, int birthDay, long day, int daysPerMonth) {
        return month(day, daysPerMonth) == birthMonth && dayOfMonth(day, daysPerMonth) == scaledDay(birthDay, daysPerMonth);
    }

    public static boolean isBirthday(Partners.Partner p, long day, int daysPerMonth) {
        return p != null && isBirthday(p.birthMonth(), p.birthDay(), day, daysPerMonth);
    }

    /** In-game days until the next birthday (0 = today). */
    public static long daysUntilBirthday(int birthMonth, int birthDay, long day, int daysPerMonth) {
        int dpm = clampMonthDays(daysPerMonth);
        long year = yearDays(dpm);
        long target = (long) (Math.max(1, Math.min(12, birthMonth)) - 1) * dpm + (scaledDay(birthDay, dpm) - 1);
        return Math.floorMod(target - Math.floorMod(day, year), year);
    }

    /** Whole calendar years between the bond's first day and today (0 before the first anniversary or with no start). */
    public static int anniversaries(long since, long today, int daysPerMonth) {
        if (since < 0 || today < since) return 0;
        return (int) Math.min(Integer.MAX_VALUE, (today - since) / yearDays(daysPerMonth));
    }
}
