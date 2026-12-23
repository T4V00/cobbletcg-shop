package dev.tcgshop.client.gamepad;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.3.0: controller support. Matches button combos to bindings. A binding turns on (fires) when all its buttons are
 * held and one of them was pressed this frame, and stays on until any of them is released. While a binding whose combo
 * is a strict superset is on or fires, its subsets are suppressed (BACK+Y does not also fire Y). Releasing a modifier
 * never fires what is left held (no press edge), so a button used only as a modifier does nothing alone.
 */
final class ComboEngine {
    interface Sink {
        void press(String id);

        void release(String id);
    }

    private final Map<String, Integer> bindings = new LinkedHashMap<>();
    private final Map<String, Integer> on = new LinkedHashMap<>();
    private final List<String> candidates = new ArrayList<>();

    /** Replaces the bindings (id -> combo text); bindings that are on are released first. */
    void load(Map<String, String> combos, Sink sink) {
        releaseAll(sink);
        bindings.clear();
        combos.forEach((id, text) -> {
            int m = Pad.parse(text);
            if (m != 0) bindings.put(id, m);
        });
    }

    void update(int held, int pressed, Sink sink) {
        // 1. release what is no longer fully held
        if (!on.isEmpty()) {
            List<String> released = null;
            for (Iterator<Map.Entry<String, Integer>> it = on.entrySet().iterator(); it.hasNext(); ) {
                Map.Entry<String, Integer> e = it.next();
                if ((held & e.getValue()) != e.getValue()) {
                    it.remove();
                    if (released == null) released = new ArrayList<>();
                    released.add(e.getKey());
                }
            }
            if (released != null) for (String id : released) sink.release(id);
        }
        if (pressed == 0) return;
        // 2. candidates: fully held, touched by a new press, not already on
        candidates.clear();
        for (Map.Entry<String, Integer> e : bindings.entrySet()) {
            int m = e.getValue();
            if ((held & m) == m && (m & pressed) != 0 && !on.containsKey(e.getKey())) candidates.add(e.getKey());
        }
        if (candidates.isEmpty()) return;
        // 3. fire the ones no strict superset (candidate or on) covers
        List<String> fire = new ArrayList<>(candidates.size());
        for (String id : candidates) {
            Integer bm = bindings.get(id);
            if (bm == null) continue; // 2.3.0: defensive, the bindings are only replaced between updates
            int m = bm;
            boolean suppressed = false;
            for (String other : candidates) {
                Integer om = bindings.get(other);
                if (om != null && strictSuperset(om, m)) { suppressed = true; break; }
            }
            if (!suppressed) for (int o : on.values()) if (strictSuperset(o, m)) { suppressed = true; break; }
            if (!suppressed) fire.add(id);
        }
        for (String id : fire) {
            Integer bm = bindings.get(id);
            if (bm == null) continue;
            int m = bm;
            // a bigger combo taking over releases the smaller ones still on (Y held, then BACK: Y lets go, BACK+Y fires)
            List<String> subsets = null;
            for (Map.Entry<String, Integer> e : on.entrySet())
                if (strictSuperset(m, e.getValue())) {
                    if (subsets == null) subsets = new ArrayList<>();
                    subsets.add(e.getKey());
                }
            if (subsets != null) for (String s : subsets) {
                on.remove(s);
                sink.release(s);
            }
            on.put(id, m);
            sink.press(id);
        }
    }

    private static boolean strictSuperset(int big, int small) {
        return big != small && (big & small) == small;
    }

    boolean isOn(String id) {
        return on.containsKey(id);
    }

    Iterable<String> onIds() {
        return on.keySet();
    }

    void releaseAll(Sink sink) {
        if (on.isEmpty()) return;
        List<String> ids = new ArrayList<>(on.keySet());
        on.clear();
        for (String id : ids) sink.release(id);
    }
}
