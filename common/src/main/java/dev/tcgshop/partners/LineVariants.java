package dev.tcgshop.partners;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 2.3.0 (story phase 3, living dialogue): the pure variant engine. No Minecraft state, so the selftest checks it with a
 * plain key set.
 * <p>
 * <b>Key grammar.</b> A line family has a <i>base</i> (for example {@code tcgshop.pline.iono.checkin}). Its variants are:
 * <ul>
 *   <li>variant 1 (untagged, kept for compatibility): {@code <base>.<n>};</li>
 *   <li>variant v (v = 2..{@link #MAX_VARIANT}): {@code <base>~<v>.<n>};</li>
 *   <li>a conditional variant: {@code <base>@<tag>[@<tag>...]~<v>.<n>} (tags first, the number last; a tagged variant always
 *       has an explicit ~v and v is unique inside the base, tagged or not, so the "heard" bit of a variant never moves when
 *       writers add more).</li>
 * </ul>
 * n = 1, 2, ... are the consecutive lines of one variant (a call plays them in order; texts and toasts use only n = 1).
 * Families without line numbers (the generic fallbacks {@code tcgshop.preact.generic.<topic>}, {@code
 * tcgshop.hangout.line.<topic>}, {@code tcgshop.pgift.generic.<topic>}) use the same suffixes without the {@code .<n>}.
 * <p>
 * <b>Selection</b> ({@link #choose}): the eligible variants are those whose tags are all in the current context; tagged
 * eligible variants that were not heard yet come first (they fit the moment), then untagged unheard ones, chosen
 * pseudo-randomly from a seed (deterministic per player: the seed mixes the player, the base and the heard state). Never
 * the same variant twice in a row; once every eligible variant was heard the topic's record resets (still avoiding the
 * last one). The record is one long per base: bits 0..55 = heard variants 1..56, bits 56..62 = the last variant.
 */
public final class LineVariants {
    private LineVariants() {}

    /** Highest variant number (bits 0..55 of the heard record). */
    public static final int MAX_VARIANT = 56;
    private static final long HEARD_MASK = (1L << MAX_VARIANT) - 1;

    /** Numbered families (lines .1 .. .n). */
    public static final List<String> NUMBERED = List.of("tcgshop.pline.", "tcgshop.call.s.");
    /** Unnumbered single-line families (the generic fallbacks). */
    public static final List<String> SINGLE = List.of("tcgshop.preact.generic.", "tcgshop.hangout.line.", "tcgshop.pgift.generic.");

    /**
     * Every context tag a variant may require (documented in PartnerLines and ROADMAP_STORY.md). A variant whose tag is not
     * in this list is reported by the selftest and never chosen.
     */
    public static final List<String> TAGS;

    static {
        List<String> t = new ArrayList<>(List.of("day", "night", "rain", "thunder", "overworld", "nether", "end", "underground",
                "story_on", "story_off", "bond_low", "bond_mid", "bond_high", "bond_max", "broke", "rich", "tycoon", "champion",
                "lategame", "fair_market", "hard", "kanto", "johto", "hoenn", "sinnoh", "declined", "first", "again",
                "shop", "no_shop")); // 2.6.1: does the player have a shop at all?
        for (int i = 1; i <= 6; i++) t.add("act" + i);
        TAGS = List.copyOf(t);
    }

    /** One variant of a base: its number, its tags and the key suffix ("" for variant 1, "~3", "@night~4"). */
    public record Variant(int v, Set<String> tags, String suffix) {
        public boolean tagged() {
            return !tags.isEmpty();
        }
    }

    /** A parsed topic segment ("checkin@night~3" -> checkin, [night], 3). */
    public record Seg(String topic, Set<String> tags, int v) {}

    private static final Pattern SEG = Pattern.compile("^([a-z0-9_]+)((?:@[a-z0-9_]+)*)(?:~(\\d{1,3}))?$");

    /** Parses a topic segment; null if malformed (bad characters, a tag without ~v, v out of 1..MAX_VARIANT). */
    public static @Nullable Seg parse(String seg) {
        if (seg == null) return null;
        Matcher m = SEG.matcher(seg);
        if (!m.matches()) return null;
        Set<String> tags = new LinkedHashSet<>();
        String tg = m.group(2);
        if (tg != null && !tg.isEmpty()) for (String s : tg.substring(1).split("@")) tags.add(s);
        int v = m.group(3) == null ? 1 : Integer.parseInt(m.group(3));
        if (v < 1 || v > MAX_VARIANT) return null;
        if (!tags.isEmpty() && m.group(3) == null) return null; // a tagged variant needs its own number
        if (m.group(3) != null && v == 1) return null; // "~1" is spelled without the suffix
        return new Seg(m.group(1), Collections.unmodifiableSet(tags), v);
    }

    /** A single-line family key's segment ("tcgshop.preact.generic.react_badge~2" with that prefix), or null. */
    public static @Nullable Seg genericSeg(String key, String prefix) {
        return key != null && key.startsWith(prefix) ? parse(key.substring(prefix.length())) : null;
    }

    /** The key suffix of a variant ("" = variant 1 untagged). */
    public static String suffix(Collection<String> tags, int v) {
        StringBuilder b = new StringBuilder();
        for (String t : tags) b.append('@').append(t);
        if (v > 1 || !tags.isEmpty()) b.append('~').append(v);
        return b.toString();
    }

    /** First line key of a variant (numbered families get ".1"). */
    public static String first(String base, String suffix) {
        return numbered(base) ? base + suffix + ".1" : base + suffix;
    }

    /** Line n (from 1) of a variant; single-line families ignore n. */
    public static String line(String base, String suffix, int n) {
        return numbered(base) ? base + suffix + "." + n : base + suffix;
    }

    public static boolean numbered(String base) {
        for (String p : NUMBERED) if (base.startsWith(p)) return true;
        return false;
    }

    /**
     * Splits a lang key into (base, segment) or null when it is not a variant family key / not the first line. Numbered:
     * {@code tcgshop.pline.<partner>.<seg>.1} and {@code tcgshop.call.s.<seg>.1}; single: {@code <prefix><seg>}.
     */
    public static String @Nullable [] split(String key) {
        if (key == null) return null;
        for (String p : NUMBERED) {
            if (!key.startsWith(p) || !key.endsWith(".1")) continue;
            String rest = key.substring(p.length(), key.length() - 2);
            String owner = "";
            if (p.equals("tcgshop.pline.")) {
                int dot = rest.indexOf('.');
                if (dot <= 0) return null;
                owner = rest.substring(0, dot + 1);
                rest = rest.substring(dot + 1);
            }
            if (rest.indexOf('.') >= 0) return null;
            return new String[]{p + owner, rest};
        }
        for (String p : SINGLE) {
            if (!key.startsWith(p)) continue;
            String rest = key.substring(p.length());
            if (rest.indexOf('.') >= 0) return null;
            return new String[]{p, rest};
        }
        return null;
    }

    /** Index of every family in a key set: base -> variants (sorted by v). Malformed segments are skipped. */
    public static Map<String, List<Variant>> index(Iterable<String> keys) {
        Map<String, List<Variant>> out = new HashMap<>();
        for (String k : keys) {
            String[] s = split(k);
            if (s == null) continue;
            Seg seg = parse(s[1]);
            if (seg == null) continue;
            out.computeIfAbsent(s[0] + seg.topic(), x -> new ArrayList<>()).add(new Variant(seg.v(), seg.tags(), suffix(seg.tags(), seg.v())));
        }
        for (List<Variant> l : out.values()) l.sort((a, b) -> Integer.compare(a.v(), b.v()));
        return out;
    }

    // ------------------------------------------------------------------ heard record

    public static boolean heard(long state, int v) {
        return v >= 1 && v <= MAX_VARIANT && (state & (1L << (v - 1))) != 0;
    }

    public static int last(long state) {
        return (int) ((state >>> MAX_VARIANT) & 0x7F);
    }

    /** The record after hearing variant v (its bit set, v as the last one). */
    public static long hear(long state, int v) {
        if (v < 1 || v > MAX_VARIANT) return state;
        return (state & HEARD_MASK) | (1L << (v - 1)) | ((long) v << MAX_VARIANT);
    }

    /** Whether every tag of the variant is in the context (untagged = always). */
    public static boolean eligible(Variant v, Set<String> ctx) {
        if (v.tags().isEmpty()) return true;
        if (ctx == null) return false;
        for (String t : v.tags()) if (!TAGS.contains(t) || !ctx.contains(t)) return false;
        return true;
    }

    /** A choice: the variant (null = none eligible) and the new heard record. */
    public record Choice(@Nullable Variant variant, long state) {}

    /**
     * Picks a variant (see the class comment). {@code state} = the base's heard record, {@code seed} = any mix of the
     * player and the base (the state is mixed in here so the next pick moves on).
     */
    public static Choice choose(List<Variant> variants, Set<String> ctx, long state, long seed) {
        if (variants == null || variants.isEmpty()) return new Choice(null, state);
        List<Variant> ok = new ArrayList<>();
        for (Variant v : variants) if (eligible(v, ctx)) ok.add(v);
        if (ok.isEmpty()) return new Choice(null, state);
        int last = last(state);
        List<Variant> fresh = new ArrayList<>();
        for (Variant v : ok) if (!heard(state, v.v())) fresh.add(v);
        if (fresh.isEmpty()) { // everything that fits was heard: start over (the last one still waits a turn)
            state &= ~HEARD_MASK;
            fresh.addAll(ok);
        }
        if (fresh.size() > 1) fresh.removeIf(v -> v.v() == last);
        List<Variant> tagged = new ArrayList<>();
        for (Variant v : fresh) if (v.tagged()) tagged.add(v);
        List<Variant> pool = tagged.isEmpty() ? fresh : tagged;
        Variant pick = pool.get((int) Math.floorMod(mix(seed ^ (state * 0x9E3779B97F4A7C15L)), (long) pool.size()));
        return new Choice(pick, hear(state, pick.v()));
    }

    /** SplitMix64 finaliser (a stable pseudo-random index from a seed). */
    public static long mix(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }

    /** The heard-record key of a base (shorter: "tcgshop." dropped). */
    public static String recordKey(String base) {
        return base.startsWith("tcgshop.") ? base.substring(8) : base;
    }
}
