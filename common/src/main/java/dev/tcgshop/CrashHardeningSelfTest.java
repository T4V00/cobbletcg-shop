package dev.tcgshop;

import dev.masterball.api.diag.RegistryAudit;
import dev.masterball.api.diag.RegistryAudit.Kind;
import dev.masterball.api.platform.event.Event;
import dev.tcgshop.collection.SeenBatch;
import net.minecraft.resources.ResourceLocation;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * 1.4.0 (X) selftests (/tcgshop debug selftest), all headless (no client classes are loaded):
 * <ul>
 *   <li>"disconnect_safety": the masterball-api {@link Event#fireSafely} used by ClientEvents.fireDisconnect runs every
 *       listener even when one throws (and reports it), and {@link SeenBatch} (ClientCollection.tick / flushSeen)
 *       joins a copy: changing or clearing the pending ids while sending never throws, only the sent ids are removed,
 *       and a send failure keeps them pending;</li>
 *   <li>"registry_audit": masterball-api's read-only {@link RegistryAudit} finds every problem kind in synthetic broken
 *       registries (empty raw id, same value under two ids, same key twice, getKey null, ids left out of the sync map,
 *       defaulted-registry holes, broken slots), reports nothing for a consistent one, and the real run over every
 *       built-in registry finds no problem involving our own namespaces (tcgshop, masterball). Problems of other mods
 *       are listed in the result, not failed: the audit only reports them.</li>
 * </ul>
 */
public final class CrashHardeningSelfTest {
    private CrashHardeningSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    // ------------------------------------------------------------------ disconnect_safety

    public static String disconnectSafety() {
        // one failing listener neither escapes nor skips the others
        Event<Runnable> ev = new Event<>();
        int[] ran = new int[1];
        ev.register(() -> ran[0]++);
        ev.register(() -> { throw new IllegalStateException("expected selftest failure (disconnect_safety), ignore this trace"); });
        ev.register(() -> ran[0]++);
        int failed = ev.fireSafely("selftest disconnect (one listener fails on purpose)", Runnable::run);
        check(failed == 1 && ran[0] == 2, "fireSafely: failed=" + failed + " ran=" + ran[0] + " (want 1 and 2)");

        // normal batch: every id sent once, the set emptied
        Set<String> pending = new HashSet<>(List.of("a:1", "a:2", "a:3"));
        List<String> sent = new ArrayList<>();
        check(SeenBatch.flush(pending, sent::add), "batch not sent");
        check(sent.size() == 1 && new HashSet<>(Arrays.asList(sent.get(0).split(","))).equals(Set.of("a:1", "a:2", "a:3")),
                "batch content " + sent);
        check(pending.isEmpty(), "sent ids still pending: " + pending);

        // an id marked while sending stays pending (and no ConcurrentModificationException)
        pending = new HashSet<>(List.of("b:1", "b:2"));
        Set<String> p2 = pending;
        check(SeenBatch.flush(p2, ids -> p2.add("b:3")), "batch with a concurrent mark not sent");
        check(p2.equals(Set.of("b:3")), "after a mark while sending: " + p2);

        // a reset while sending (the old disconnect race) never throws
        Set<String> p3 = new HashSet<>(List.of("c:1", "c:2"));
        check(SeenBatch.flush(p3, ids -> p3.clear()), "batch with a reset while sending");
        check(p3.isEmpty(), "after a reset while sending: " + p3);

        // a send failure (connection gone) is caught and keeps the ids
        Set<String> p4 = new HashSet<>(List.of("d:1", "d:2"));
        check(!SeenBatch.flush(p4, ids -> { throw new IllegalStateException("no connection"); }), "failed send reported as sent");
        check(p4.equals(Set.of("d:1", "d:2")), "failed send lost ids: " + p4);

        // nothing pending: nothing sent
        int[] calls = new int[1];
        check(SeenBatch.flush(new HashSet<>(), ids -> calls[0]++) && calls[0] == 0, "empty batch was sent");
        return "fireSafely 1 failure / 2 ran, SeenBatch 5 cases";
    }

    // ------------------------------------------------------------------ registry_audit

    /** A tiny registry: raw id slots, the ids/keys the registry gives each value, the listed entries. */
    private static final class Fake implements RegistryAudit.View {
        final Object[] slots;
        final Map<Object, Integer> ids = new IdentityHashMap<>();
        final Map<Object, ResourceLocation> keys = new IdentityHashMap<>();
        final List<Map.Entry<ResourceLocation, Object>> entries = new ArrayList<>();
        final Set<Integer> brokenSlots = new HashSet<>();
        int size;
        Object def;

        Fake(int slots) { this.slots = new Object[slots]; }

        /** Registers a value under a key at a raw id (like MappedRegistry.register: later writes win in the reverse maps). */
        Fake put(int raw, String key, Object value) {
            ResourceLocation k = ResourceLocation.parse(key);
            slots[raw] = value;
            ids.put(value, raw);
            keys.put(value, k);
            entries.add(new AbstractMap.SimpleImmutableEntry<>(k, value));
            size++;
            return this;
        }

        @Override public int size() { return size; }

        @Override public Object byId(int rawId) {
            if (brokenSlots.contains(rawId)) throw new NullPointerException("broken holder");
            if (rawId < 0 || rawId >= slots.length || slots[rawId] == null) return def;
            return slots[rawId];
        }

        @Override public int idOf(Object value) { return ids.getOrDefault(value, -1); }

        @Override public ResourceLocation keyOf(Object value) { return keys.get(value); }

        @Override public Iterable<Map.Entry<ResourceLocation, Object>> entries() { return entries; }

        @Override public Iterable<?> iterationOrder() {
            List<Object> l = new ArrayList<>();
            for (Object o : slots) if (o != null) l.add(o);
            return l;
        }

        @Override public Object defaultValue() { return def; }
    }

    private static Object obj(String name) {
        return new Object() {
            @Override public String toString() { return name; }
        };
    }

    private static void want(RegistryAudit.Report r, Kind k, int n, String what) {
        check(r.count(k) == n, what + ": " + k + " = " + r.count(k) + " (want " + n + "), details " + r.details);
    }

    public static String registryAudit() {
        int cases = 0;
        // consistent
        Fake clean = new Fake(4).put(0, "a:zero", obj("0")).put(1, "a:one", obj("1")).put(2, "b:two", obj("2")).put(3, "b:three", obj("3"));
        check(RegistryAudit.audit("selftest:clean", clean, true).clean(), "clean registry reported problems: "
                + RegistryAudit.audit("selftest:clean", clean, true).details);
        cases++;

        // empty raw id 2 (keys on both sides named as nearby)
        Fake hole = new Fake(4).put(0, "h:zero", obj("0")).put(1, "h:one", obj("1")).put(3, "n:three", obj("3"));
        RegistryAudit.Report r = RegistryAudit.audit("selftest:hole", hole, true);
        want(r, Kind.HOLE, 1, "hole");
        // counted once: the HOLE line notes the sync map instead of a second MISSING_FROM_SYNC problem
        want(r, Kind.MISSING_FROM_SYNC, 0, "hole");
        check(r.issues() == 1, "hole counted " + r.issues() + " times: " + r.details);
        check(r.details.get(Kind.HOLE).get(0).contains("also missing from the sync map"), "hole line lacks the sync note: " + r.details);
        check(r.nearby.containsAll(Set.of("h", "n")), "hole neighbours " + r.nearby);
        r = RegistryAudit.audit("selftest:hole", hole, false);
        want(r, Kind.HOLE, 1, "hole (not synced)");
        want(r, Kind.MISSING_FROM_SYNC, 0, "hole (not synced)");
        cases += 2;

        // the same value under two ids (raw 0 and 1): the reverse maps keep the later one
        Object x = obj("x");
        Fake dupValue = new Fake(3).put(0, "dv:first", x).put(1, "dv:second", x).put(2, "dv:other", obj("o"));
        r = RegistryAudit.audit("selftest:dup_value", dupValue, true);
        want(r, Kind.DUPLICATE_VALUE, 1, "duplicate value");
        want(r, Kind.DUPLICATE_KEY, 0, "duplicate value");
        want(r, Kind.HOLE, 0, "duplicate value");
        want(r, Kind.NULL_KEY, 0, "duplicate value");
        want(r, Kind.MISSING_FROM_SYNC, 1, "duplicate value");
        check(r.namespaces.contains("dv"), "duplicate value namespaces " + r.namespaces);
        cases++;

        // the same key at two raw ids (two values naming the same key; the key map keeps one)
        Object a = obj("a"), b = obj("b");
        Fake dupKey = new Fake(2);
        dupKey.slots[0] = a;
        dupKey.slots[1] = b;
        dupKey.ids.put(a, 0);
        dupKey.ids.put(b, 1);
        dupKey.keys.put(a, ResourceLocation.parse("dk:same"));
        dupKey.keys.put(b, ResourceLocation.parse("dk:same"));
        dupKey.entries.add(new AbstractMap.SimpleImmutableEntry<>(ResourceLocation.parse("dk:same"), b));
        dupKey.size = 1;
        r = RegistryAudit.audit("selftest:dup_key", dupKey, true);
        want(r, Kind.DUPLICATE_KEY, 1, "duplicate key");
        want(r, Kind.MISSING_FROM_SYNC, 1, "duplicate key");
        check(r.namespaces.contains("dk"), "duplicate key namespaces " + r.namespaces);
        cases++;

        // a value the registry cannot name, at raw id 1
        Fake nullKey = new Fake(3).put(0, "nk:zero", obj("0")).put(2, "nk:two", obj("2"));
        Object nameless = obj("nameless");
        nullKey.slots[1] = nameless;
        nullKey.ids.put(nameless, 1);
        nullKey.size++;
        r = RegistryAudit.audit("selftest:null_key", nullKey, true);
        want(r, Kind.NULL_KEY, 1, "null key");
        want(r, Kind.MISSING_FROM_SYNC, 1, "null key");
        want(r, Kind.HOLE, 0, "null key");
        cases++;

        // defaulted registry: an empty raw id reads as the default value
        Object d = obj("default");
        Fake defaulted = new Fake(4).put(0, "df:air", d).put(1, "df:one", obj("1")).put(3, "df:three", obj("3"));
        defaulted.def = d;
        r = RegistryAudit.audit("selftest:defaulted", defaulted, true);
        want(r, Kind.HOLE, 1, "defaulted hole");
        want(r, Kind.DUPLICATE_VALUE, 0, "defaulted hole");
        defaulted.put(2, "df:two", obj("2"));
        check(RegistryAudit.audit("selftest:defaulted_full", defaulted, true).clean(), "full defaulted registry reported problems");
        cases += 2;

        // a slot that throws (e.g. a null holder) is an empty raw id, not a crash
        Fake broken = new Fake(3).put(0, "br:zero", obj("0")).put(1, "br:one", obj("1")).put(2, "br:two", obj("2"));
        broken.brokenSlots.add(1);
        r = RegistryAudit.audit("selftest:broken", broken, false);
        want(r, Kind.HOLE, 1, "broken slot");
        cases++;

        // the real run: nothing of ours may be involved
        RegistryAudit.Summary s = RegistryAudit.auditAll("selftest");
        Set<String> others = new TreeSet<>();
        Set<String> problemRegistries = new LinkedHashSet<>();
        for (RegistryAudit.Report rep : s.problems()) {
            check(!rep.namespaces.contains(TcgShop.MOD_ID) && !rep.namespaces.contains(dev.masterball.api.card.CardInfo.NS),
                    "registry " + rep.registry + " has problems involving our namespaces: " + rep.details);
            others.addAll(rep.namespaces);
            problemRegistries.add(rep.registry + " (" + rep.issues() + ")");
        }
        check(s.registries() > 0, "no registries audited");
        return cases + " synthetic cases; real run: " + s.registries() + " registries, "
                + (s.clean() ? "all consistent" : s.problems().size() + " with problems from other mods " + problemRegistries
                + " namespaces " + others);
    }
}
