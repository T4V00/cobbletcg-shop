package dev.tcgshop.partners.games;

/** 2.4.0 (partner games): a token bucket (pure): at most {@code burst} actions at once, refilled one every {@code everyMs}. */
public final class RateLimit {
    private final int burst;
    private final long everyMs;
    private double tokens;
    private long last;

    public RateLimit(int burst, long everyMs, long now) {
        this.burst = burst;
        this.everyMs = Math.max(1, everyMs);
        this.tokens = burst;
        this.last = now;
    }

    public boolean allow(long now) {
        tokens = Math.min(burst, tokens + Math.max(0, now - last) / (double) everyMs);
        last = now;
        if (tokens < 1) return false;
        tokens--;
        return true;
    }
}
