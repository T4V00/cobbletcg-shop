package dev.tcgshop.binder;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.ToIntFunction;

/**
 * 2.0.0 (Phase 6, binder polish): registration (the {@code personal_binder_meta} component) and the pure logic behind the
 * new binder actions, kept free of players and screens so {@link BinderUiSelfTest} can check it headless:
 * Personal Binder auto-fill, id lists of WISH_MANY and the General Binder "duplicates only" predicate.
 */
public final class BinderUi {
    private BinderUi() {}

    /** 2.0.0: most card ids one WISH_MANY / auto-fill action handles (a set has at most a few hundred cards). */
    public static final int MAX_IDS_PER_ACTION = 500;
    /** 2.0.0: wishlist size cap for WISH_MANY (toggling one by one keeps the old behaviour). */
    public static final int MAX_WISHLIST = 5000;

    private static boolean registered;

    /** TcgShop.init (2.0.0, Phase 6): loads the data component holder. Idempotent. */
    public static void register() {
        if (registered) return;
        registered = true;
        BinderComponents.init();
    }

    /** General Binder "duplicates only" filter: more than one copy. */
    public static boolean duplicate(int count) {
        return count > 1;
    }

    // ------------------------------------------------------------------ set card ids in collector-number order

    private static final Map<String, List<String>> SET_IDS = new ConcurrentHashMap<>();

    /**
     * Registered card ids of a set in collector-number order (then id), cached per set. Empty for an unknown set.
     * Card ids are masterball:&lt;set&gt;/cards/&lt;leaf&gt;.
     */
    public static List<String> setCardIds(String setId) {
        if (setId == null || setId.isEmpty()) return List.of();
        List<String> cached = SET_IDS.get(setId);
        if (cached != null) return cached;
        CardCatalog.SetInfo info = CardCatalog.set(setId);
        if (info == null) return List.of();
        List<ResourceLocation> ids = new ArrayList<>();
        for (String leaf : info.cards().keySet()) {
            ResourceLocation id = ResourceLocation.tryParse(CardInfo.NS + ":" + setId + "/cards/" + leaf);
            if (id == null || !CardInfo.isCard(id) || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            ids.add(id);
        }
        ids.sort(Comparator.comparingInt((ResourceLocation r) -> {
            int n = CardInfo.cardNumber(r);
            return n < 0 ? Integer.MAX_VALUE : n;
        }).thenComparing(ResourceLocation::toString));
        List<String> out = new ArrayList<>(ids.size());
        for (ResourceLocation r : ids) out.add(r.toString());
        out = List.copyOf(out);
        if (SET_IDS.size() > 1024) SET_IDS.clear();
        SET_IDS.put(setId, out);
        return out;
    }

    // ------------------------------------------------------------------ WISH_MANY

    /** Comma list -> distinct non-blank ids, in order, at most max. */
    public static List<String> parseIds(@Nullable String arg, int max) {
        if (arg == null || arg.isEmpty()) return List.of();
        Set<String> out = new LinkedHashSet<>();
        for (String s : arg.split(",")) {
            String t = s.trim();
            if (t.isEmpty() || t.length() > 200) continue;
            out.add(t);
            if (out.size() >= max) break;
        }
        return new ArrayList<>(out);
    }

    /**
     * Adds the valid ids to the wishlist (never removes), up to MAX_WISHLIST entries in total. Returns how many were
     * added. valid = a registered card id (the caller passes the check, so the selftest can use a fake one).
     */
    public static int wishMany(Set<String> wishlist, List<String> ids, java.util.function.Predicate<String> valid) {
        int added = 0;
        for (String id : ids) {
            if (wishlist.size() >= MAX_WISHLIST) break;
            if (wishlist.contains(id) || !valid.test(id)) continue;
            wishlist.add(id);
            added++;
        }
        return added;
    }

    // ------------------------------------------------------------------ auto-fill

    /**
     * Result of {@link #autofill}: the new binder data, the card ids taken from the General Binder (one copy each, in
     * order), how many wish pockets were added and how many cards did not fit.
     */
    public record Fill(PersonalBinderData data, List<String> taken, int wished, int noRoom, int already) {}

    /**
     * Files a whole set into a Personal Binder in collector-number order. For each card id (ids already sorted):
     * already in the binder as a real card -> skipped (never duplicates); reserved as a wish and owned -> the wish pocket
     * is filled with the real card; otherwise the next free pocket gets the real card when one is available, else a
     * "wish:" reservation. Filing starts on the first completely empty page (in the given layout) so the set stays
     * together; a classic (non-fixed) binder grows by two pages when it runs out of room (up to MAX_SLOTS), a fixed one
     * wraps to the free pockets before that page and stops when full.
     *
     * @param available copies of an id that can be taken (General Binder count); each taken copy is counted down here.
     */
    public static Fill autofill(PersonalBinderData d, int layout, List<String> ids, ToIntFunction<String> available) {
        int lay = PersonalBinderMeta.validLayout(layout);
        Set<String> present = new HashSet<>();
        for (String s : d.slots()) {
            if (s.isEmpty()) continue;
            if (!s.startsWith(BinderServer.WISH)) present.add(s);
        }
        java.util.Map<String, Integer> used = new java.util.HashMap<>();
        List<String> taken = new ArrayList<>();
        int wished = 0, noRoom = 0, already = 0;
        boolean grow = !d.fixedSize();
        int start = firstEmptyPage(d, lay);
        if (start < 0) start = grow ? alignUp(d.slots().size(), lay) : 0;
        int cursor = start;
        boolean wrapped = false;
        for (String id : ids) {
            if (present.contains(id)) { already++; continue; }
            int have = Math.max(0, available.applyAsInt(id) - used.getOrDefault(id, 0));
            int wishAt = d.wishSlot(id);
            if (wishAt >= 0) {
                if (have > 0) {
                    d = d.withSlot(wishAt, id);
                    used.merge(id, 1, Integer::sum);
                    taken.add(id);
                    present.add(id);
                } else already++;
                continue;
            }
            // next free pocket from the cursor (grow or wrap when the end is reached)
            int slot = -1;
            while (slot < 0) {
                int lim = d.limit();
                while (cursor < lim && !d.slots().get(cursor).isEmpty()) cursor++;
                if (cursor < lim) { slot = cursor; break; }
                if (grow && d.slots().size() < PersonalBinderData.MAX_SLOTS) {
                    d = d.withMinSlots(alignUp(d.slots().size() + 2 * lay, lay));
                    continue;
                }
                if (!wrapped && start > 0) { wrapped = true; cursor = 0; continue; }
                break;
            }
            if (slot < 0 || (wrapped && slot >= start)) { noRoom++; continue; }
            if (have > 0) {
                d = d.withSlot(slot, id);
                used.merge(id, 1, Integer::sum);
                taken.add(id);
                present.add(id);
            } else {
                d = d.withSlot(slot, BinderServer.WISH + id);
                wished++;
            }
            cursor = slot + 1;
        }
        return new Fill(d, taken, wished, noRoom, already);
    }

    /** First pocket of the first page (layout lay) whose usable pockets are all empty, or -1. */
    static int firstEmptyPage(PersonalBinderData d, int lay) {
        int lim = d.limit();
        for (int p = 0; p * lay < lim; p++) {
            boolean empty = true;
            for (int i = p * lay; i < Math.min(lim, p * lay + lay); i++)
                if (!d.slots().get(i).isEmpty()) { empty = false; break; }
            if (empty) return p * lay;
        }
        return -1;
    }

    static int alignUp(int n, int lay) {
        return Math.min(PersonalBinderData.MAX_SLOTS, ((n + lay - 1) / lay) * lay);
    }
}
