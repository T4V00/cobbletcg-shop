package dev.tcgshop.binder;

import com.mojang.serialization.JsonOps;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.TcgShop;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtOps;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.0.0 selftest "binder_ui" (Phase 6, binder polish): PersonalBinderMeta codec + stream codec round trips and name
 * cleaning; paging of the flat pocket list for 4 / 9 / 12 layouts; auto-fill order, wish pockets, wish-slot filling,
 * growth, fixed-size limits and "never duplicates" (also on a second run); WISH_MANY parsing / caps; the duplicates
 * filter predicate; and the real set id order from the catalog. Pure logic only (no players). Logs a FAIL line per
 * problem and returns a summary.
 */
public final class BinderUiSelfTest {
    private BinderUiSelfTest() {}

    public static String run(ServerLevel world, BlockPos base) {
        List<String> bad = new ArrayList<>();
        int checks = 0;
        try { checks += meta(world, bad); } catch (RuntimeException e) { bad.add("meta threw " + e); }
        try { checks += paging(bad); } catch (RuntimeException e) { bad.add("paging threw " + e); }
        try { checks += autofill(bad); } catch (RuntimeException e) { bad.add("autofill threw " + e); }
        try { checks += wishMany(bad); } catch (RuntimeException e) { bad.add("wishMany threw " + e); }
        try { checks += duplicates(bad); } catch (RuntimeException e) { bad.add("duplicates threw " + e); }
        try { checks += setOrder(bad); } catch (RuntimeException e) { bad.add("setOrder threw " + e); }
        if (BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(BinderComponents.META) == null) bad.add("personal_binder_meta component not registered");
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] binder_ui FAIL: {}", b);
        return bad.isEmpty() ? "OK (" + checks + " checks)" : "FAIL " + bad.size() + " (first: " + bad.get(0) + ")";
    }

    private static void check(List<String> bad, boolean ok, String what) {
        if (!ok) bad.add(what);
    }

    private static int meta(ServerLevel world, List<String> bad) {
        PersonalBinderMeta m = new PersonalBinderMeta(12, Map.of("0", "Fire", "24", "Water"));
        var json = PersonalBinderMeta.CODEC.encodeStart(JsonOps.INSTANCE, m).getOrThrow();
        PersonalBinderMeta back = PersonalBinderMeta.CODEC.parse(JsonOps.INSTANCE, json).getOrThrow();
        check(bad, m.equals(back), "meta json round trip: " + back);
        var nbt = PersonalBinderMeta.CODEC.encodeStart(NbtOps.INSTANCE, m).getOrThrow();
        check(bad, m.equals(PersonalBinderMeta.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow()), "meta nbt round trip");
        RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), world.registryAccess());
        try {
            PersonalBinderMeta.STREAM_CODEC.encode(buf, m);
            check(bad, m.equals(PersonalBinderMeta.STREAM_CODEC.decode(buf)), "meta stream round trip");
        } finally {
            buf.release();
        }
        // missing fields = defaults; bad layouts fall back to 9
        PersonalBinderMeta empty = PersonalBinderMeta.CODEC.parse(JsonOps.INSTANCE, new com.google.gson.JsonObject()).getOrThrow();
        check(bad, empty.equals(PersonalBinderMeta.DEFAULT), "meta empty json = DEFAULT");
        check(bad, new PersonalBinderMeta(7, Map.of()).layout() == 9, "layout 7 -> 9");
        check(bad, PersonalBinderMeta.layoutOf(null) == 9, "layoutOf(null) = 9");
        // names: trimmed, cut, cleared, formatting codes removed
        PersonalBinderMeta n = PersonalBinderMeta.DEFAULT.withPageName(9, "  §cA very long page name that keeps going  ");
        check(bad, n.pageName(9).length() <= PersonalBinderMeta.MAX_NAME && !n.pageName(9).contains("§") && n.pageName(9).startsWith("cA very"),
                "page name cleaned: '" + n.pageName(9) + "'");
        check(bad, n.withPageName(9, "   ").pageName(9).isEmpty(), "blank name clears");
        check(bad, n.pageName(0).isEmpty(), "unnamed page = ''");
        PersonalBinderMeta many = PersonalBinderMeta.DEFAULT;
        for (int i = 0; i < PersonalBinderMeta.MAX_NAMES + 20; i++) many = many.withPageName(i * 4, "p" + i);
        check(bad, many.pageNames().size() == PersonalBinderMeta.MAX_NAMES, "page names capped: " + many.pageNames().size());
        return 10;
    }

    private static PersonalBinderData classic(int slots) {
        List<String> l = new ArrayList<>();
        for (int i = 0; i < slots; i++) l.add("");
        return new PersonalBinderData(l, "none", "none", "classic_red");
    }

    private static int paging(List<String> bad) {
        PersonalBinderData d = classic(36);
        check(bad, d.pages(4) == 9 && d.pages(9) == 4 && d.pages(12) == 3, "pages of 36 slots: " + d.pages(4) + "/" + d.pages(9) + "/" + d.pages(12));
        check(bad, d.pages() == d.pages(9), "pages() = pages(9)");
        check(bad, classic(37).pages(12) == 4 && classic(0).pages(4) == 1, "partial / empty page counts");
        int max = PersonalBinderData.MAX_SLOTS;
        check(bad, max % 4 == 0 && max % 9 == 0 && max % 12 == 0, "MAX_SLOTS divisible by 4, 9 and 12");
        check(bad, BinderUi.alignUp(37, 12) == 48 && BinderUi.alignUp(36, 9) == 36 && BinderUi.alignUp(max + 5, 4) == max, "alignUp");
        PersonalBinderData grown = d.withMinSlots(BinderUi.alignUp(37, 12));
        check(bad, grown.slots().size() == 48 && grown.withMinSlots(10) == grown, "withMinSlots pads, never shrinks");
        check(bad, classic(max).withMinSlots(max + 50).slots().size() == max, "withMinSlots capped at MAX_SLOTS");
        // every pocket belongs to exactly one page in every layout
        for (int lay : PersonalBinderMeta.LAYOUTS) {
            Set<Integer> seen = new HashSet<>();
            for (int p = 0; p < grown.pages(lay); p++) for (int i = 0; i < lay; i++) seen.add(p * lay + i);
            check(bad, seen.size() >= grown.slots().size() && seen.containsAll(java.util.stream.IntStream.range(0, 48).boxed().toList()), "layout " + lay + " covers every pocket");
        }
        return 9;
    }

    private static Set<String> ids(PersonalBinderData d) {
        Set<String> out = new HashSet<>();
        for (String s : d.slots()) if (!s.isEmpty()) out.add(s.startsWith(BinderServer.WISH) ? s.substring(BinderServer.WISH.length()) : s);
        return out;
    }

    private static boolean noDuplicates(PersonalBinderData d) {
        Set<String> seen = new HashSet<>();
        for (String s : d.slots()) {
            if (s.isEmpty()) continue;
            String id = s.startsWith(BinderServer.WISH) ? s.substring(BinderServer.WISH.length()) : s;
            if (!seen.add(id)) return false;
        }
        return true;
    }

    private static int autofill(List<String> bad) {
        List<String> set = List.of("t:a1", "t:a2", "t:a3", "t:a4", "t:a5");
        Map<String, Integer> have = new HashMap<>(Map.of("t:a1", 1, "t:a4", 1, "t:a5", 2));
        PersonalBinderData d = classic(8).withSlot(0, "t:a2").withSlot(1, "x:other").withSlot(3, BinderServer.WISH + "t:a4");
        BinderUi.Fill f = BinderUi.autofill(d, 4, set, id -> have.getOrDefault(id, 0));
        PersonalBinderData r = f.data();
        // page 0 (0-3) is in use, so the set starts on page 1 (4-7) in collector order; a4 fills its own wish pocket
        check(bad, r.slots().get(4).equals("t:a1"), "a1 first on the empty page: " + r.slots());
        check(bad, r.slots().get(5).equals(BinderServer.WISH + "t:a3"), "a3 missing -> wish: " + r.slots());
        check(bad, r.slots().get(6).equals("t:a5"), "a5 next: " + r.slots());
        check(bad, r.slots().get(3).equals("t:a4"), "owned wish pocket filled: " + r.slots());
        check(bad, r.slots().get(0).equals("t:a2") && r.slots().get(1).equals("x:other"), "existing pockets untouched");
        check(bad, f.taken().equals(List.of("t:a1", "t:a4", "t:a5")), "taken in order: " + f.taken());
        check(bad, f.wished() == 1 && f.noRoom() == 0 && f.already() == 1, "counts: " + f);
        check(bad, noDuplicates(r), "no duplicates after fill: " + r.slots());
        // a second run never duplicates anything and takes nothing
        for (String id : f.taken()) have.merge(id, -1, Integer::sum);
        BinderUi.Fill again = BinderUi.autofill(r, 4, set, id -> have.getOrDefault(id, 0));
        check(bad, again.taken().isEmpty() && again.wished() == 0 && again.data().slots().equals(r.slots()), "second run is a no-op: " + again);
        // a copy is never taken twice even when an id repeats in the list
        BinderUi.Fill twice = BinderUi.autofill(classic(4), 4, List.of("t:b1", "t:b1"), id -> 1);
        check(bad, twice.taken().size() == 1 && noDuplicates(twice.data()), "repeated id taken once");
        // classic binder grows by two pages of the layout; the cap is respected
        PersonalBinderData full = classic(4);
        for (int i = 0; i < 4; i++) full = full.withSlot(i, "y:" + i);
        BinderUi.Fill grow = BinderUi.autofill(full, 4, set, id -> 0);
        check(bad, grow.data().slots().size() == 12 && grow.wished() == 5 && grow.noRoom() == 0 && ids(grow.data()).containsAll(set),
                "classic binder grows: " + grow.data().slots().size());
        // fixed-size binder: wraps to free pockets before the start, then stops (no growth)
        List<String> fx = new ArrayList<>(PersonalBinderData.starter().slots());
        for (int i = 0; i < 23; i++) fx.set(i, "z:" + i);
        PersonalBinderData fixed = new PersonalBinderData(fx, "none", "none", "classic_red", PersonalBinderData.STARTER_CAPACITY, Map.of());
        BinderUi.Fill lim = BinderUi.autofill(fixed, 9, set, id -> 1);
        check(bad, lim.data().slots().size() == fixed.slots().size() && lim.taken().size() == 2 && lim.noRoom() == 3, "fixed binder fills 2, 3 no room: " + lim);
        check(bad, lim.data().slots().get(25).isEmpty() && lim.data().slots().get(26).isEmpty(), "locked pockets stay empty");
        return 14;
    }

    private static int wishMany(List<String> bad) {
        List<String> ids = BinderUi.parseIds(" a, b,,a , c ,", 500);
        check(bad, ids.equals(List.of("a", "b", "c")), "parseIds dedup/trim: " + ids);
        check(bad, BinderUi.parseIds("a,b,c,d", 2).size() == 2 && BinderUi.parseIds(null, 5).isEmpty(), "parseIds cap / null");
        Set<String> wl = new HashSet<>(Set.of("b"));
        int added = BinderUi.wishMany(wl, ids, id -> !id.equals("c"));
        check(bad, added == 1 && wl.equals(Set.of("a", "b")), "wishMany adds valid new ids only: " + wl);
        Set<String> big = new HashSet<>();
        for (int i = 0; i < BinderUi.MAX_WISHLIST - 1; i++) big.add("w" + i);
        check(bad, BinderUi.wishMany(big, List.of("n1", "n2", "n3"), id -> true) == 1 && big.size() == BinderUi.MAX_WISHLIST, "wishlist cap");
        return 4;
    }

    private static int duplicates(List<String> bad) {
        check(bad, !BinderUi.duplicate(0) && !BinderUi.duplicate(1) && BinderUi.duplicate(2) && BinderUi.duplicate(50), "duplicates predicate");
        return 1;
    }

    private static int setOrder(List<String> bad) {
        int n = 0;
        for (CardCatalog.SetInfo s : CardCatalog.sets()) {
            List<String> ids = BinderUi.setCardIds(s.id());
            int prev = Integer.MIN_VALUE;
            for (String id : ids) {
                ResourceLocation rl = ResourceLocation.parse(id);
                if (!BuiltInRegistries.ITEM.containsKey(rl) || !CardInfo.isCard(rl)) { bad.add("set " + s.id() + ": unregistered " + id); break; }
                int num = CardInfo.cardNumber(rl);
                int k = num < 0 ? Integer.MAX_VALUE : num;
                if (k < prev) { bad.add("set " + s.id() + " not in collector order at " + id); break; }
                prev = k;
            }
            if (++n >= 40) break; // a sample is enough
        }
        check(bad, BinderUi.setCardIds("no_such_set_xyz").isEmpty(), "unknown set -> no ids");
        return n + 1;
    }
}
