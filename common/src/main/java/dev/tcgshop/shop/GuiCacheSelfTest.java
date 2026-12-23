package dev.tcgshop.shop;

import dev.tcgshop.client.binder.CellLabels;
import dev.tcgshop.client.binder.RectMerger;
import dev.tcgshop.client.binder.RefGen;
import dev.tcgshop.client.binder.SetGroups;
import dev.tcgshop.client.binder.TrackedSet;
import dev.tcgshop.client.phone.DisplaysCache;
import dev.tcgshop.client.phone.PhoneFormat;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.4.0 (O, B2) selftest "gui_caches" (/tcgshop debug selftest): the pure helpers behind the GUI screen caches.
 * <ul>
 *   <li>{@link TrackedSet}: every way of changing the set (add, remove, clear, removeIf, retainAll, removeAll, addAll, the
 *       iterator's remove) changes its modification counter, so a cache keyed on it can never miss a change (the General
 *       Binder's «New» list and selection totals);</li>
 *   <li>{@link RectMerger}: thousands of random fill sequences (touching, overlapping, reversed and empty rectangles,
 *       translucent colors) give exactly the same pixels when composited in software with and without merging, and
 *       a run of touching fills collapses into one (the Personal Binder patterns);</li>
 *   <li>1.5.0: {@link PhoneFormat} (clock, compact numbers, percentage) and {@link CellLabels} give the old formatting
 *       for every value, in any call order; {@link RefGen} moves exactly when the watched object is replaced;
 *       {@link DisplaysCache} builds the same rows and texts as the old per-frame code and rebuilds only when one of its
 *       keys changes; and the phone wallpaper bake's one reordering (synth's static vertical grid lines baked under the
 *       scrolling horizontal ones, same translucent colour) gives the same pixels as the live order.</li>
 *   <li>1.6.0: {@link SetGroups} (the General Binder's set sidebar at ~250 sets): series / release ordering, Pocket and
 *       unknown series, collapsed series, the set search (name, id, code; ignores collapsing, drops empty series) and the
 *       saved collapsed list.</li>
 * </ul>
 * The client-only caches (catalog, card names, ellipsis, price lists, baked binder styles, row texts) key on revisions,
 * identities and generations and cannot run on a dedicated server.
 */
public final class GuiCacheSelfTest {
    private GuiCacheSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("gui_caches: " + what);
    }

    public static String run() {
        int setChecks = trackedSet();
        int[] merge = rectMerger();
        int texts = phoneFormat() + cellLabels();
        int gens = refGen();
        int rows = displaysCache();
        int grids = gridCommutes();
        int groups = setGroups();
        return setChecks + " set mutations, " + merge[0] + " fill sequences (" + merge[1] + " fills -> " + merge[2] + " quads), "
                + texts + " cached texts, " + gens + " generation checks, " + rows + " display rows, " + grids + " baked grid orders, "
                + groups + " set grouping checks";
    }

    private static int trackedSet() {
        TrackedSet<String> s = new TrackedSet<>();
        int n = 0, m = s.mods();
        s.add("a"); check(s.mods() != m, "add"); m = s.mods(); n++;
        s.add("a"); check(s.mods() == m, "add of a present element must not count"); n++;
        s.addAll(List.of("b", "c", "d")); check(s.mods() != m, "addAll"); m = s.mods(); n++;
        s.remove("b"); check(s.mods() != m, "remove"); m = s.mods(); n++;
        s.remove("zz"); check(s.mods() == m, "remove of a missing element must not count"); n++;
        s.removeIf(e -> e.equals("c")); check(s.mods() != m, "removeIf"); m = s.mods(); n++;
        s.add("e");
        m = s.mods();
        s.retainAll(List.of("a", "d")); check(s.mods() != m && s.size() == 2, "retainAll"); m = s.mods(); n++;
        s.removeAll(List.of("d")); check(s.mods() != m, "removeAll"); m = s.mods(); n++;
        s.add("f");
        m = s.mods();
        var it = s.iterator();
        it.next();
        it.remove(); check(s.mods() != m, "iterator remove"); m = s.mods(); n++;
        s.clear(); check(s.mods() != m && s.isEmpty(), "clear"); m = s.mods(); n++;
        s.clear(); check(s.mods() == m, "clear of an empty set must not count"); n++;
        // insertion order is kept (the selection is sent in that order)
        s.add("x"); s.add("y"); s.add("z");
        check(String.join(",", s).equals("x,y,z"), "insertion order");
        return n;
    }

    private static final int W = 48, H = 24;

    private static int[] rectMerger() {
        Random rnd = new Random(0x5EED_B2L);
        int sequences = 0, fills = 0, quads = 0;
        int[] colors = {0x30FFFFFF, 0x22000000, 0xFFB3262E, 0x80FF8800};
        for (int round = 0; round < 3000; round++) {
            List<int[]> raw = new ArrayList<>();
            int n = 1 + rnd.nextInt(40);
            int[] prev = null;
            for (int i = 0; i < n; i++) {
                int[] r;
                int kind = rnd.nextInt(6);
                if (prev != null && kind <= 2) { // continue the previous fill: touching, overlapping or with a gap
                    int x1 = kind == 0 ? prev[2] : kind == 1 ? prev[2] - 1 - rnd.nextInt(2) : prev[2] + 1;
                    r = new int[]{x1, prev[1], x1 + 1 + rnd.nextInt(4), prev[3], rnd.nextInt(5) == 0 ? colors[rnd.nextInt(colors.length)] : prev[4]};
                } else {
                    int x1 = rnd.nextInt(W), y1 = rnd.nextInt(H);
                    r = new int[]{x1, y1, x1 + rnd.nextInt(7) - 1, y1 + rnd.nextInt(3), colors[rnd.nextInt(colors.length)]}; // may be reversed or empty
                }
                raw.add(r);
                prev = new int[]{Math.min(r[0], r[2]), Math.min(r[1], r[3]), Math.max(r[0], r[2]), Math.max(r[1], r[3]), r[4]};
            }
            int[] a = canvas(), b = canvas();
            for (int[] r : raw) paint(a, r[0], r[1], r[2], r[3], r[4]);
            RectMerger m = new RectMerger((x1, y1, x2, y2, c) -> paint(b, x1, y1, x2, y2, c));
            for (int[] r : raw) m.fill(r[0], r[1], r[2], r[3], r[4]);
            m.flush();
            for (int i = 0; i < a.length; i++) check(a[i] == b[i], "sequence " + round + ": pixel " + (i % W) + "," + (i / W) + " differs");
            check(m.sent() <= m.received(), "more quads than fills");
            sequences++;
            fills += m.received();
            quads += m.sent();
        }
        // a run of touching same-row fills (a wave segment) is one quad
        RectMerger run = new RectMerger((x1, y1, x2, y2, c) -> {});
        for (int i = 0; i < 20; i += 2) run.fill(i, 5, i + 2, 6, 0x30FFFFFF);
        run.flush();
        check(run.received() == 10 && run.sent() == 1, "touching run not merged: " + run.sent());
        return new int[]{sequences, fills, quads};
    }

    // ------------------------------------------------------------------ 1.5.0

    /** The phone's texts before 1.5.0 (copied from PhoneScreen), the reference for the caches. */
    private static String oldClock(long time) {
        return String.format(Locale.ROOT, "%02d:%02d", time / 1000, (time % 1000) * 60 / 1000);
    }

    private static String oldCompact(long v) {
        long a = Math.abs(v);
        String s = a >= 1_000_000 ? String.format(Locale.ROOT, "%.1fM", a / 1e6) : a >= 1000 ? String.format(Locale.ROOT, "%.1fk", a / 1e3) : String.valueOf(a);
        return (v < 0 ? "-" : "") + s;
    }

    private static int phoneFormat() {
        int n = 0;
        // every tick of a day in order (consecutive ticks share a minute), then random ticks (including negative day times)
        for (long t = 0; t < 24000; t++, n++) check(PhoneFormat.clock(t).equals(oldClock(t)), "clock " + t);
        Random rnd = new Random(0x15_0C10CL);
        for (int i = 0; i < 20000; i++, n++) {
            long t = rnd.nextInt(72000) - 24000;
            check(PhoneFormat.clock(t).equals(oldClock(t)), "clock " + t);
            Component b = PhoneFormat.clockBold(t);
            check(b.getString().equals(oldClock(t)) && b.getStyle().isBold(), "bold clock " + t);
        }
        long[] edge = {0, 1, -1, 999, 1000, -1000, 999_949, 999_950, 999_999, 1_000_000, -1_000_000, 123_456_789, Long.MAX_VALUE, Long.MIN_VALUE, Long.MIN_VALUE + 1};
        for (int round = 0; round < 3; round++)
            for (long v : edge) { check(PhoneFormat.compact(v).equals(oldCompact(v)), "compact " + v); n++; }
        for (int i = 0; i < 50000; i++, n++) { // random values, many sharing cache slots
            long v = switch (i % 4) {
                case 0 -> rnd.nextInt(2000) - 1000;
                case 1 -> rnd.nextInt(4_000_000) - 2_000_000;
                case 2 -> rnd.nextLong();
                default -> (rnd.nextInt(64) << 29) ^ rnd.nextInt(5);
            };
            check(PhoneFormat.compact(v).equals(oldCompact(v)), "compact " + v);
        }
        for (int i = 0; i < 20000; i++, n++) {
            int total = 1 + rnd.nextInt(30000), have = rnd.nextInt(total + 1);
            if (i % 3 == 0) have = rnd.nextInt(3); // repeats
            check(PhoneFormat.percent(have, total).equals(String.format(Locale.ROOT, "%.1f%%", have * 100f / total)), "percent " + have + "/" + total);
        }
        return n;
    }

    private static int cellLabels() {
        int n = 0;
        for (int round = 0; round < 2; round++)
            for (int v = -5; v < 5000; v++, n += 2) {
                check(CellLabels.count(v).equals("x" + v), "count label " + v);
                check(CellLabels.number(v).equals(v < 0 ? "?" : String.format(Locale.ROOT, "%03d", v)), "number label " + v);
            }
        return n;
    }

    private static int refGen() {
        RefGen g = new RefGen();
        CompoundTag a = new CompoundTag(), b = new CompoundTag();
        int n = 0;
        int ga = g.of(a);
        check(g.of(a) == ga, "same object must keep its generation"); n++;
        int gb = g.of(b);
        check(gb != ga, "a new object must move the generation"); n++;
        int ga2 = g.of(a);
        check(ga2 != gb && ga2 != ga, "going back to an older object must move it too"); n++;
        b.putInt("x", 1);
        check(g.of(a) == ga2, "only identity counts (the server sends a new tag per update)"); n++;
        int gn = g.of(null);
        check(gn != ga2 && g.of(null) == gn, "null is a value too"); n++;
        RefGen h = new RefGen();
        int h0 = h.of(null);
        check(h.of(null) == h0 && h.of(a) != h0, "a fresh counter treats its first object (even null) as seen"); n++;
        return n;
    }

    private static CompoundTag displaysData(Random rnd, int zones) {
        CompoundTag data = new CompoundTag();
        ListTag zl = new ListTag();
        for (int z = 0; z < zones; z++) {
            CompoundTag zt = new CompoundTag();
            ListTag dl = new ListTag();
            for (int d = 0, nd = rnd.nextInt(4); d < nd; d++) {
                CompoundTag dt = new CompoundTag();
                dt.putLong("pos", BlockPos.asLong(rnd.nextInt(2000) - 1000, rnd.nextInt(300) - 64, rnd.nextInt(2000) - 1000));
                dt.putString("block", "block.tcgshop.display_case");
                ListTag sl = new ListTag();
                for (int s = 0, ns = rnd.nextInt(6); s < ns; s++) {
                    CompoundTag st = new CompoundTag();
                    st.putInt("i", s);
                    st.putLong("price", rnd.nextInt(5) == 0 ? 0 : rnd.nextInt(2_000_000));
                    st.putLong("market", rnd.nextInt(4) == 0 ? 0 : rnd.nextInt(2_000_000));
                    CompoundTag item = new CompoundTag();
                    item.putInt("count", 1 + rnd.nextInt(3));
                    st.put("item", item);
                    sl.add(st);
                }
                dt.put("slots", sl);
                dl.add(dt);
            }
            zt.put("displays", dl);
            zl.add(zt);
        }
        data.put("zones", zl);
        return data;
    }

    private static int displaysCache() {
        Random rnd = new Random(0xD15_9A75L);
        // stand-in for ItemStack.parse (no registry access needed): a stone stack of the tag's count
        java.util.function.Function<net.minecraft.nbt.Tag, ItemStack> parse = tag ->
                tag instanceof CompoundTag c ? new ItemStack(Items.STONE, c.getInt("count")) : ItemStack.EMPTY;
        int n = 0;
        for (int round = 0; round < 200; round++) {
            DisplaysCache cache = new DisplaysCache();
            CompoundTag data = displaysData(rnd, rnd.nextInt(4));
            Object level = new Object();
            String suffix = " CD";
            check(cache.update(1, data, level, 7, suffix, parse), "first update must build");
            // the reference: the old per-frame loop of PhoneScreen.displaysApp
            long total = 0;
            int idx = 0;
            var zones = data.getList("zones", 10);
            for (int zi = 0; zi < zones.size(); zi++) {
                var ds = zones.getCompound(zi).getList("displays", 10);
                for (int di = 0; di < ds.size(); di++) {
                    var d = ds.getCompound(di);
                    var sl = d.getList("slots", 10);
                    for (int si = 0; si < sl.size(); si++, idx++, n++) {
                        var s = sl.getCompound(si);
                        ItemStack st = parse.apply(s.get("item"));
                        long price = s.getLong("price"), market = s.getLong("market");
                        total += price * Math.max(1, st.getCount());
                        DisplaysCache.Row r = cache.rows().get(idx);
                        BlockPos bp = BlockPos.of(d.getLong("pos"));
                        double diff = market == 0 ? 0 : (price - market) * 100.0 / market;
                        check(r.pos == d.getLong("pos") && r.slot == s.getInt("i") && r.price == price && r.market == market, "row fields " + idx);
                        check(r.stack.getCount() == st.getCount() && r.name.equals(st.getHoverName().getString()), "row stack " + idx);
                        check(r.where.equals(Component.translatable(d.getString("block")).getString() + " · " + bp.getX() + " " + bp.getY() + " " + bp.getZ()), "row place " + idx);
                        check(r.diff == diff && r.priceText.equals(PriceService.format(price)) && r.diffText.equals(String.format(Locale.ROOT, "%+.0f%%", diff)), "row texts " + idx);
                    }
                }
            }
            check(cache.rows().size() == idx && cache.totalValue() == total && cache.zonesEmpty() == zones.isEmpty(), "row count / total");
            var rows = cache.rows();
            int builds = cache.builds();
            check(!cache.update(1, data, level, 7, suffix, parse) && cache.rows() == rows && cache.builds() == builds, "unchanged keys must not rebuild");
            check(!cache.update(1, data, level, 7, new String(suffix), parse), "an equal currency suffix must not rebuild");
            check(cache.update(2, data, level, 7, suffix, parse), "new data generation must rebuild");
            check(cache.update(2, data, new Object(), 7, suffix, parse), "new level must rebuild");
            check(cache.update(2, data, level, 8, suffix, parse), "new text generation must rebuild");
            check(cache.update(2, data, level, 8, " $", parse), "new currency suffix must rebuild");
            check(cache.update(2, data, null, 8, " $", null) && cache.rows().stream().allMatch(r -> r.stack.isEmpty()), "no level: empty stacks");
            n += 7;
        }
        return n;
    }

    /**
     * The synth wallpaper bake draws its static vertical grid lines before the scrolling horizontal ones (live: after).
     * Both sets use the same translucent colour, so every overlap is the same blend applied twice: same pixels.
     */
    private static int gridCommutes() {
        Random rnd = new Random(0x5_7A7EL);
        int grid = 0xAAFF4FD8, n = 0;
        for (int round = 0; round < 500; round++) {
            int[] base = canvas();
            for (int i = 0; i < base.length; i++) base[i] = 0xFF000000 | rnd.nextInt(0x1000000);
            List<int[]> hor = new ArrayList<>(), ver = new ArrayList<>();
            for (int i = 0, k = rnd.nextInt(10); i < k; i++) {
                int y = rnd.nextInt(H);
                hor.add(new int[]{0, y, W, y + 1});
            }
            for (int i = 0, k = rnd.nextInt(40); i < k; i++) {
                int x = rnd.nextInt(W), y = rnd.nextInt(H);
                ver.add(new int[]{x, y, x + 1, y + 2});
            }
            int[] live = base.clone(), baked = base.clone();
            for (int[] r : hor) paint(live, r[0], r[1], r[2], r[3], grid);
            for (int[] r : ver) paint(live, r[0], r[1], r[2], r[3], grid);
            for (int[] r : ver) paint(baked, r[0], r[1], r[2], r[3], grid);
            for (int[] r : hor) paint(baked, r[0], r[1], r[2], r[3], grid);
            for (int i = 0; i < live.length; i++) check(live[i] == baked[i], "grid order " + round + ": pixel " + (i % W) + "," + (i / W) + " differs");
            n++;
        }
        return n;
    }

    /** 1.6.0: SetGroups ordering, grouping, collapsing and search (pure, same code the General Binder sidebar runs). */
    private static int setGroups() {
        int n = 0;
        check(SetGroups.normalize("SV", false).equals("sv"), "series key is lowercased"); n++;
        check(SetGroups.normalize("sv", true).equals("pocket"), "Pocket sets go under pocket whatever their series"); n++;
        check(SetGroups.normalize("", false).equals("other") && SetGroups.normalize(null, false).equals("other")
                && SetGroups.normalize("jumbo", false).equals("other"), "missing / unknown series go under other"); n++;
        // ordering: series rank first, then release (missing last), then legacy index, then id
        List<SetGroups.Key> keys = new ArrayList<>(List.of(
                new SetGroups.Key("tcgp_a1", "pocket", "2024-10-30", Integer.MAX_VALUE),
                new SetGroups.Key("paldeanevolved", "sv", "2023-06-09", 20),
                new SetGroups.Key("sviolet", "sv", "2023-03-31", 19),
                new SetGroups.Key("base1", "wotc", "1999-01-09", Integer.MAX_VALUE),
                new SetGroups.Key("mystery", "other", "", Integer.MAX_VALUE),
                new SetGroups.Key("svp", "sv", "", 5),
                new SetGroups.Key("svq", "sv", "", 3),
                new SetGroups.Key("bstars", "swsh", "2022-02-25", 14),
                new SetGroups.Key("mevolution", "me", "2025-09-26", 33)));
        Random rnd = new Random(0x5E7_6A0B5L);
        List<String> expected = List.of("base1", "bstars", "sviolet", "paldeanevolved", "svq", "svp", "mevolution", "tcgp_a1", "mystery");
        for (int round = 0; round < 50; round++) { // any input order gives the same result
            java.util.Collections.shuffle(keys, rnd);
            List<SetGroups.Key> sorted = new ArrayList<>(keys);
            sorted.sort(SetGroups.ORDER);
            List<String> ids = new ArrayList<>();
            for (SetGroups.Key k : sorted) ids.add(k.id());
            check(ids.equals(expected), "set order " + ids);
            n++;
        }
        // grouping
        List<SetGroups.Entry<String>> e = List.of(
                entry("base1", "wotc", "base set", "bs"), entry("jungle", "wotc", "jungle", "ju"),
                entry("sviolet", "sv", "scarlet & violet", "svi"), entry("paldeanevolved", "sv", "paldea evolved", "pal"),
                entry("tcgp_a1", "pocket", "genetic apex", "a1"), entry("tcgp_a1a", "pocket", "mythical island", "a1a"));
        java.util.Set<String> none = new java.util.HashSet<>();
        check(render(SetGroups.lines(e, none, "")).equals("[wotc:2] base1 jungle [sv:2] sviolet paldeanevolved [pocket:2] tcgp_a1 tcgp_a1a"),
                "grouped list: " + render(SetGroups.lines(e, none, ""))); n++;
        java.util.Set<String> closed = new java.util.HashSet<>(List.of("wotc", "pocket"));
        check(render(SetGroups.lines(e, closed, "")).equals("[wotc:2+] [sv:2] sviolet paldeanevolved [pocket:2+]"),
                "collapsed: " + render(SetGroups.lines(e, closed, ""))); n++;
        check(render(SetGroups.lines(e, closed, "pal")).equals("[sv:1] paldeanevolved"), "search by code / name ignores collapsing"); n++;
        check(render(SetGroups.lines(e, closed, "a1")).equals("[pocket:2] tcgp_a1 tcgp_a1a"), "search by id and code"); n++;
        check(render(SetGroups.lines(e, closed, "mythical")).equals("[pocket:1] tcgp_a1a"), "search by name"); n++;
        check(SetGroups.lines(e, none, "zzz").isEmpty(), "no match = no line (no empty headers)"); n++;
        check(render(SetGroups.lines(List.of(), none, "")).isEmpty(), "empty catalog"); n++;
        // saved collapsed list: display order, unknown keys dropped, round trip
        check(SetGroups.encode(new java.util.LinkedHashSet<>(List.of("pocket", "wotc", "sv"))).equals("wotc,sv,pocket"), "encode order"); n++;
        java.util.Set<String> back = SetGroups.decode("pocket, nonsense,wotc,,", new java.util.HashSet<>(List.of("sv")));
        check(back.equals(java.util.Set.of("pocket", "wotc")), "decode " + back); n++;
        check(SetGroups.decode(null, new java.util.HashSet<>(List.of("sv"))).isEmpty(), "decode of nothing"); n++;
        // ~250 sets: one group per series in display order, every set exactly once
        List<SetGroups.Entry<String>> big = new ArrayList<>();
        for (String series : SetGroups.SERIES_ORDER)
            for (int i = 0; i < 14; i++) big.add(entry(series + "_" + i, series, series + " set " + i, ""));
        List<SetGroups.Line<String>> lines = SetGroups.lines(big, none, "");
        int headers = 0, setsSeen = 0;
        for (SetGroups.Line<String> l : lines) if (l.header()) headers++; else setsSeen++;
        check(headers == SetGroups.SERIES_ORDER.size() && setsSeen == big.size(), "big catalog grouping"); n++;
        return n;
    }

    private static SetGroups.Entry<String> entry(String id, String series, String lowerName, String lowerCode) {
        return new SetGroups.Entry<>(id, id, series, lowerName, lowerCode);
    }

    private static String render(List<SetGroups.Line<String>> lines) {
        StringBuilder sb = new StringBuilder();
        for (SetGroups.Line<String> l : lines) {
            if (sb.length() > 0) sb.append(' ');
            if (l.header()) sb.append('[').append(l.series()).append(':').append(l.count()).append(l.collapsed() ? "+" : "").append(']');
            else sb.append(l.set());
        }
        return sb.toString();
    }

    private static int[] canvas() {
        int[] c = new int[W * H];
        java.util.Arrays.fill(c, 0xFF203040);
        return c;
    }

    /** Software "fill": GuiGraphics.fill's normalization, then source-over blending per channel (8-bit, rounded). */
    private static void paint(int[] px, int x1, int y1, int x2, int y2, int argb) {
        if (x1 > x2) { int t = x1; x1 = x2; x2 = t; }
        if (y1 > y2) { int t = y1; y1 = y2; y2 = t; }
        int a = argb >>> 24;
        for (int y = Math.max(0, y1); y < Math.min(H, y2); y++)
            for (int x = Math.max(0, x1); x < Math.min(W, x2); x++) {
                int d = px[y * W + x], out = 0xFF000000;
                for (int sh = 0; sh <= 16; sh += 8) {
                    int s = (argb >> sh) & 0xFF, t = (d >> sh) & 0xFF;
                    out |= ((s * a + t * (255 - a) + 127) / 255) << sh;
                }
                px[y * W + x] = out;
            }
    }
}
