package dev.tcgshop.client.binder;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 1.6.0: the General Binder's set sidebar at catalog 2.0 scale (~250 sets): sets ordered by series (CardCatalog.SetInfo
 * series key, display order of the Phase 2 contract) then release date, and the grouped list of series headers and set
 * rows the sidebar draws (collapsed series hide their sets; a search shows every match, collapsed or not, and drops the
 * series with no match). Built once per catalog / language / search / collapse change, never per frame. Pure Java (no
 * client classes): GuiCacheSelfTest checks the ordering, the grouping and the search on a server.
 */
public final class SetGroups {
    private SetGroups() {}

    /** Series keys in display order (contract §7; unknown keys group under {@link #OTHER}). */
    public static final List<String> SERIES_ORDER = List.of("wotc", "ecard", "ex", "dp", "pt", "hgss", "col", "bw", "xy", "sm",
            "swsh", "sv", "me", "promo", "mcd", "pop", "kits", "pocket", "other");
    public static final String POCKET = "pocket", OTHER = "other";

    /** The series a set is listed under: Pocket sets always under «Pocket», missing / unknown keys under «Other». */
    public static String normalize(String series, boolean pocket) {
        if (pocket) return POCKET;
        if (series == null || series.isBlank()) return OTHER;
        String s = series.trim().toLowerCase(Locale.ROOT);
        return SERIES_ORDER.contains(s) ? s : OTHER;
    }

    public static int rank(String series) {
        int i = SERIES_ORDER.indexOf(series);
        return i < 0 ? SERIES_ORDER.indexOf(OTHER) : i;
    }

    /**
     * Sort key of a set. legacy = index in the old hand-written chronological list (Integer.MAX_VALUE when absent): it only
     * breaks ties, so sets without a release date keep their old relative order.
     */
    public record Key(String id, String series, String release, int legacy) {}

    /** Series rank, then release date (ISO strings; sets without one last), then the legacy order, then the id. */
    public static final Comparator<Key> ORDER = Comparator.<Key>comparingInt(k -> rank(k.series))
            .thenComparing(k -> k.release == null || k.release.isEmpty() ? "￿" : k.release)
            .thenComparingInt(Key::legacy)
            .thenComparing(Key::id);

    /** What the sidebar searches in a set: its lowercase display name, id and code. */
    public record Entry<T>(T value, String id, String series, String lowerName, String lowerCode) {}

    /** One sidebar line: a series header (set == null; count = sets listed under it) or a set row. */
    public record Line<T>(String series, T set, int count, boolean collapsed) {
        public boolean header() { return set == null; }
    }

    /**
     * The sidebar lines for sets already in display order (consecutive sets of one series form its group). query must be
     * trimmed and lowercase; empty = no search. A header is always listed for a non-empty group (count = all its sets, or
     * its matches while searching); its sets follow unless the series is collapsed and there is no search.
     */
    public static <T> List<Line<T>> lines(List<Entry<T>> sorted, Set<String> collapsed, String query) {
        boolean searching = query != null && !query.isEmpty();
        List<Line<T>> out = new ArrayList<>();
        int i = 0;
        while (i < sorted.size()) {
            String series = sorted.get(i).series();
            int j = i;
            List<Entry<T>> shown = new ArrayList<>();
            while (j < sorted.size() && sorted.get(j).series().equals(series)) {
                Entry<T> e = sorted.get(j++);
                if (!searching || matches(e, query)) shown.add(e);
            }
            i = j;
            if (shown.isEmpty()) continue;
            boolean closed = !searching && collapsed.contains(series);
            out.add(new Line<>(series, null, shown.size(), closed));
            if (!closed) for (Entry<T> e : shown) out.add(new Line<>(series, e.value(), 0, false));
        }
        return out;
    }

    public static boolean matches(Entry<?> e, String query) {
        return e.lowerName().contains(query) || e.id().contains(query) || !e.lowerCode().isEmpty() && e.lowerCode().startsWith(query);
    }

    /** Collapsed series as saved in the client settings ("wotc,ex,..."), unknown keys dropped. */
    public static Set<String> decode(String saved, Set<String> into) {
        into.clear();
        if (saved == null) return into;
        for (String s : saved.split(",")) if (SERIES_ORDER.contains(s.trim())) into.add(s.trim());
        return into;
    }

    public static String encode(Set<String> collapsed) {
        StringBuilder sb = new StringBuilder();
        for (String s : SERIES_ORDER) if (collapsed.contains(s)) sb.append(sb.length() == 0 ? "" : ",").append(s);
        return sb.toString();
    }
}
