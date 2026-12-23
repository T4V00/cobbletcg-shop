package dev.tcgshop.scene;

import dev.tcgshop.scene.Scenes.Scene;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** 2.4.0: the pure rules of the scenes: conditions, effects, which scene comes next. */
public final class SceneLogic {
    private SceneLogic() {}

    public static final List<String> AXES = List.of("trust", "spar", "mischief");
    /** Bond a partner needs before arc 1..5, and before the route scene. */
    public static final int[] ARC_BOND = {0, 10, 25, 45, 65};
    /** In-game days between two story scenes of a partner. */
    public static final int ARC_GAP = 2;

    /** The world as a scene sees it. has: night, morning, rain, thunder, has_shop, league...; num: tcg_badges, away, wins. */
    public interface Facts {
        boolean has(String fact);

        int num(String name);
    }

    /** A conversation in progress: what the player's answers changed so far (kept apart until the scene ends). */
    public static final class Draft {
        final Set<String> set = new java.util.LinkedHashSet<>(), unset = new java.util.LinkedHashSet<>();
        public final int[] axes = new int[3];

        boolean flag(String f, Set<String> saved) {
            return set.contains(f) || (saved.contains(f) && !unset.contains(f));
        }
    }

    /** "foo" of owner iono = "iono.foo"; "story.x" is shared. */
    public static String flag(String owner, String f) {
        return f.startsWith("story.") ? f : owner + "." + f;
    }

    public static boolean test(List<String> conds, String owner, Set<String> flags, int[] axes, Draft d, Facts facts) {
        for (String c : conds) if (!test(c, owner, flags, axes, d, facts)) return false;
        return true;
    }

    static boolean test(String c, String owner, Set<String> flags, int[] axes, Draft d, Facts facts) {
        boolean neg = c.startsWith("!");
        String b = neg ? c.substring(1) : c;
        boolean v;
        int ge = b.indexOf(">=");
        if (b.startsWith("set:")) v = d.flag(flag(owner, b.substring(4)), flags);
        else if (ge > 0) {
            String n = b.substring(0, ge);
            int a = AXES.indexOf(n), need;
            try {
                need = Integer.parseInt(b.substring(ge + 2).trim());
            } catch (NumberFormatException e) {
                return false;
            }
            v = (a >= 0 ? axes[a] + d.axes[a] : facts.num(n)) >= need;
        } else v = facts.has(b);
        return neg != v;
    }

    public static void apply(List<String> effects, String owner, Draft d) {
        for (String e : effects) {
            if (e.startsWith("set:")) {
                String f = flag(owner, e.substring(4));
                d.set.add(f);
                d.unset.remove(f);
            } else if (e.startsWith("unset:")) {
                String f = flag(owner, e.substring(6));
                d.unset.add(f);
                d.set.remove(f);
            } else {
                for (int i = 0; i < 3; i++) {
                    String a = AXES.get(i);
                    if (!e.startsWith(a)) continue;
                    try {
                        d.axes[i] += Integer.parseInt(e.substring(a.length()).replace("+", ""));
                    } catch (NumberFormatException ignored) {
                        // a broken effect does nothing (the compiler rejects them)
                    }
                }
            }
        }
    }

    /** Ends a conversation: its effects become memory. */
    public static void commit(Draft d, String owner, SceneState.Entry e) {
        e.flags.addAll(d.set);
        e.flags.removeAll(d.unset);
        int[] a = e.axes(owner);
        for (int i = 0; i < 3; i++) a[i] = Math.max(-20, Math.min(99, a[i] + d.axes[i]));
    }

    /** The strongest axis (a tie goes to the later one: trust is the easiest to raise). */
    public static String route(int[] axes) {
        int best = 2;
        for (int i = 1; i >= 0; i--) if (axes[i] > axes[best]) best = i;
        return AXES.get(best);
    }

    /** The scene a partner wants to have now (null = nothing new today). Decides the route when it is time for it. */
    public static @Nullable Scene next(String owner, SceneState.Entry e, int bond, long today, Facts facts, java.util.random.RandomGenerator rnd) {
        var all = Scenes.of(owner);
        if (all.isEmpty()) return null;
        Scene don = all.get(Scenes.DON); // 2.5.0: first of all: who rang the player, and who he is
        if (don != null && !e.seen.containsKey(don.key()) && test(don.when(), owner, e.flags, e.axes(owner), new Draft(), facts)) return don;
        Long last = e.talked.get(owner);
        if (last != null && last >= today) return null;
        Scene turn = all.get(Scenes.TURN); // 2.5.0: Don Cobbledome's people came for them: that does not wait for a free day
        if (turn != null && !e.seen.containsKey(turn.key()) && e.seen.containsKey(owner + "/arc1")
                && test(turn.when(), owner, e.flags, e.axes(owner), new Draft(), facts)) return turn;
        Long arcDay = e.arcDay.get(owner);
        if (arcDay == null || today - arcDay >= ARC_GAP) {
            String id = nextArc(owner, e, bond);
            Scene s = id == null ? null : all.get(id);
            if (s != null && test(s.when(), owner, e.flags, e.axes(owner), new Draft(), facts)) return s;
        }
        List<Scene> timed = new ArrayList<>(), any = new ArrayList<>();
        for (Scene s : all.values()) {
            if (!s.moment() || e.seen.containsKey(s.key()) || !test(s.when(), owner, e.flags, e.axes(owner), new Draft(), facts)) continue;
            (s.when().isEmpty() ? any : timed).add(s);
        }
        List<Scene> pool = timed.isEmpty() ? any : timed; // a rainy night does not come every day
        return pool.isEmpty() ? null : pool.get(rnd.nextInt(pool.size()));
    }

    /** The next story scene of a partner at this bond (null = none left or the bond is too low). */
    public static @Nullable String nextArc(String owner, SceneState.Entry e, int bond) {
        for (int i = 0; i < 4; i++) {
            if (e.seen.containsKey(owner + "/" + Scenes.ARCS.get(i))) continue;
            return bond >= ARC_BOND[i] ? Scenes.ARCS.get(i) : null;
        }
        if (e.seen.containsKey(owner + "/arc5") || bond < ARC_BOND[4]) return null;
        e.route.putIfAbsent(owner, route(e.axes(owner))); // 2.6.1: no scene of its own any more, only how the two of you get along
        return "arc5";
    }

    /** Number of long talks finished with a partner (2.6.1: five, each one stands on its own). */
    public static int storyDone(String owner, SceneState.Entry e) {
        int n = 0;
        for (String a : Scenes.ARCS) if (e.seen.containsKey(owner + "/" + a)) n++;
        return n;
    }
}
