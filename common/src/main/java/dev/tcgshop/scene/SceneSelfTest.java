package dev.tcgshop.scene;

import com.google.gson.JsonObject;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.partners.Bond;
import dev.tcgshop.partners.BondGates;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.scene.Scenes.Choice;
import dev.tcgshop.scene.Scenes.Node;
import dev.tcgshop.scene.Scenes.Scene;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * 2.4.0 selftest "scenes": every partner has their story (5 chapters, 3 routes) and moments, every conversation can be
 * walked to its end whatever is answered and whatever is remembered, every line exists in both languages; the rules of
 * SceneLogic (conditions, effects, order, days between chapters, route), the saved memory and the bond gates.
 */
public final class SceneSelfTest {
    private SceneSelfTest() {}

    private static int checks;

    private static void check(boolean ok, String what, List<String> fails) {
        checks++;
        if (!ok) fails.add(what);
    }

    private static final SceneLogic.Facts NOTHING = new SceneLogic.Facts() {
        @Override
        public boolean has(String fact) { return false; }

        @Override
        public int num(String name) { return 0; }
    };

    /** Walks a conversation with random answers; the number of lines heard, or -1 when it gets stuck. */
    private static int walk(Scene s, Set<String> flags, SceneLogic.Facts facts, RandomGenerator rnd, SceneLogic.Draft d) {
        String at = Scenes.START;
        int heard = 0;
        for (int step = 0; step < 64; step++) {
            if (at.equals(Scenes.END)) return heard;
            Node n = s.nodes().get(at);
            if (n == null) return -1;
            for (Scenes.Line l : n.lines()) if (SceneLogic.test(l.when(), s.owner(), flags, new int[3], d, facts)) heard++;
            List<Choice> open = new ArrayList<>();
            for (Choice c : n.choices()) if (SceneLogic.test(c.when(), s.owner(), flags, new int[3], d, facts)) open.add(c);
            if (open.isEmpty()) {
                if (!n.choices().isEmpty()) return -1;
                at = n.next();
                continue;
            }
            Choice c = open.get(rnd.nextInt(open.size()));
            SceneLogic.apply(c.effects(), s.owner(), d);
            at = c.to();
        }
        return -1;
    }

    public static String run() {
        List<String> fails = new ArrayList<>();
        checks = 0;
        int scenes = 0, lines = 0;
        RandomGenerator rnd = new java.util.Random(240);

        // ---------------------------------------------------------------- the conversations
        JsonObject en = null, es = null;
        try {
            en = CallDialog.readJar("/assets/tcgscenes/lang/en_us.json");
            es = CallDialog.readJar("/assets/tcgscenes/lang/es_es.json");
        } catch (Exception e) {
            fails.add("scene lang: " + e);
        }
        for (Partners.Partner p : Partners.get().partners()) {
            var all = Scenes.of(p.id());
            List<String> missing = new ArrayList<>();
            for (String a : Scenes.ARCS) if (!all.containsKey(a)) missing.add(a);
            for (String a : List.of(Scenes.DON, Scenes.TURN)) if (!all.containsKey(a)) missing.add(a); // 2.5.0
            long moments = all.values().stream().filter(Scene::moment).count();
            check(missing.isEmpty() && moments >= 3, p.id() + ": story incomplete " + missing + ", " + moments + " moments", fails);
        }
        for (String s : dev.tcgshop.story.StoryLogic.SCRIPTS)
            check(Scenes.find(Scenes.STORY, s.substring("story_".length())) != null, "no scene for " + s, fails);
        check(Scenes.of(Scenes.WHOLESALER).size() >= 6, "wholesaler scenes", fails);
        List<String> stuck = new ArrayList<>(), noLang = new ArrayList<>();
        for (String owner : Scenes.owners()) {
            Set<String> every = new HashSet<>(); // every flag this owner can set: the second pass remembers everything
            for (Scene s : Scenes.of(owner).values())
                for (Node n : s.nodes().values())
                    for (Choice c : n.choices())
                        for (String f : c.effects()) if (f.startsWith("set:")) every.add(SceneLogic.flag(owner, f.substring(4)));
            for (Scene s : Scenes.of(owner).values()) {
                scenes++;
                for (int i = 0; i < 40; i++) {
                    int heard = walk(s, i % 2 == 0 ? Set.of() : every, NOTHING, rnd, new SceneLogic.Draft());
                    if (heard < 2) {
                        stuck.add(s.key());
                        break;
                    }
                }
                List<String> keys = new ArrayList<>(List.of(s.title()));
                for (Node n : s.nodes().values()) {
                    for (Scenes.Line l : n.lines()) keys.add(l.key());
                    for (Choice c : n.choices()) keys.add(c.key());
                    keys.addAll(n.texts());
                    lines += n.lines().size();
                }
                if (en != null && es != null) for (String k : keys) if (!en.has(k) || !es.has(k)) noLang.add(k);
            }
        }
        check(stuck.isEmpty(), "conversations that get stuck: " + stuck, fails);
        check(noLang.isEmpty(), noLang.size() + " lines without text, like " + noLang.stream().limit(5).toList(), fails);

        // ---------------------------------------------------------------- conditions and effects
        SceneLogic.Draft d = new SceneLogic.Draft();
        SceneLogic.apply(List.of("trust+2", "mischief-1", "set:a", "set:story.x"), "iono", d);
        Set<String> saved = Set.of("iono.old");
        check(d.axes[0] == 2 && d.axes[1] == 0 && d.axes[2] == -1, "axes add up", fails);
        check(SceneLogic.test(List.of("set:a", "set:old", "!set:b", "set:story.x"), "iono", saved, new int[3], d, NOTHING), "flags of the owner, saved and new", fails);
        check(!SceneLogic.test(List.of("set:a"), "misty", saved, new int[3], d, NOTHING), "another partner does not know", fails);
        check(SceneLogic.test(List.of("trust>=5"), "iono", saved, new int[]{3, 0, 0}, d, NOTHING)
                && !SceneLogic.test(List.of("trust>=6"), "iono", saved, new int[]{3, 0, 0}, d, NOTHING), "axis threshold", fails);
        SceneLogic.apply(List.of("unset:old", "unset:a"), "iono", d);
        check(!SceneLogic.test(List.of("set:old"), "iono", saved, new int[3], d, NOTHING) && SceneLogic.test(List.of("!set:a"), "iono", saved, new int[3], d, NOTHING), "unset", fails);
        check(!SceneLogic.test(List.of("rain"), "iono", saved, new int[3], d, NOTHING) && SceneLogic.test(List.of("!rain"), "iono", saved, new int[3], d, NOTHING), "world facts", fails);
        check(SceneLogic.route(new int[]{5, 4, 1}).equals("trust") && SceneLogic.route(new int[]{5, 6, 1}).equals("spar")
                && SceneLogic.route(new int[]{5, 5, 5}).equals("mischief"), "route = the strongest side", fails);

        // ---------------------------------------------------------------- order of a partner's story
        String who = Scenes.has("oak") ? "oak" : Partners.get().partners().get(0).id();
        SceneState.Entry e = new SceneState.Entry();
        long day = 10;
        Scene first = SceneLogic.next(who, e, 0, day, NOTHING, rnd);
        check(first != null && first.id().equals("arc1"), "the story starts at once", fails);
        List<String> order = new ArrayList<>();
        int[] bonds = {0, 5, 12, 30, 50, 70, 90};
        for (int b : bonds) {
            String id = SceneLogic.nextArc(who, e, b);
            if (id == null) continue;
            order.add(id);
            e.seen.put(who + "/" + id, day);
        }
        check(order.equals(List.of("arc1", "arc2", "arc3", "arc4", "arc5")), "chapters in order, one per stage: " + order, fails);
        check(SceneLogic.storyDone(who, e) == 5 && e.route.containsKey(who), "five long talks", fails);
        check(SceneLogic.nextArc(who, e, 100) == null, "the story ends", fails);
        // 2.5.0: with the list in hand, the talk about Don Cobbledome comes first, even after today's conversation, and once
        SceneLogic.Facts list = facts(1), later = facts(3);
        SceneState.Entry h = new SceneState.Entry();
        h.talked.put(who, day);
        Scene don = SceneLogic.next(who, h, 0, day, list, rnd);
        check(don != null && don.id().equals(Scenes.DON), "who Don is comes first", fails);
        h.seen.put(who + "/" + Scenes.DON, day);
        h.flags.add(who + ".told");
        check(SceneLogic.next(who, h, 0, day, list, rnd) == null, "who Don is only once", fails);
        don = SceneLogic.next(who, h, 0, day + 1, later, rnd);
        check(don != null && don.id().equals("arc1"), "their own story starts before Don's people come", fails);
        h.seen.put(who + "/arc1", day + 1);
        don = SceneLogic.next(who, h, 0, day + 2, list, rnd);
        check(don == null || !don.id().equals(Scenes.TURN), "Don's people wait for chapter 3", fails);
        don = SceneLogic.next(who, h, 0, day + 2, later, rnd);
        check(don != null && don.id().equals(Scenes.TURN), "Don's people come in chapter 3", fails);
        SceneState.Entry w = new SceneState.Entry();
        w.talked.put(who, day);
        check(SceneLogic.next(who, w, 50, day, NOTHING, rnd) == null, "one conversation per day", fails);
        w.seen.put(who + "/arc1", day);
        w.arcDay.put(who, day);
        Scene next = SceneLogic.next(who, w, 50, day + 1, NOTHING, rnd);
        check(next != null && next.moment(), "a moment between two chapters", fails);
        next = SceneLogic.next(who, w, 50, day + SceneLogic.ARC_GAP, NOTHING, rnd);
        check(next != null && next.id().equals("arc2"), "the next chapter after " + SceneLogic.ARC_GAP + " days", fails);

        // ---------------------------------------------------------------- memory
        SceneLogic.Draft kept = new SceneLogic.Draft();
        SceneLogic.apply(List.of("set:foo", "spar+3"), who, kept);
        SceneLogic.commit(kept, who, w);
        w.answers.put(who + "/arc1", List.of("k1", "k2"));
        w.route.put(who, "spar");
        w.wholesalerMs = 77;
        SceneState.Entry r = SceneState.Entry.read(w.write());
        check(r.flags.contains(who + ".foo") && r.axes(who)[1] == 3 && r.route.get(who).equals("spar") && r.wholesalerMs == 77
                && r.seen.equals(w.seen) && r.answers.equals(w.answers) && r.talked.equals(w.talked) && r.arcDay.equals(w.arcDay), "memory survives a restart", fails);

        // 2.6.1: an older save hears the new conversations; the story and who was told about Don Cobbledome stay
        w.seen.put(who + "/" + Scenes.DON, day);
        w.seen.put("story/ch_1", day);
        w.flags.add(who + ".told");
        w.flags.add("story.x");
        net.minecraft.nbt.CompoundTag old = w.write();
        old.remove("v");
        SceneState.Entry o = SceneState.Entry.read(old);
        check(o.seen.keySet().equals(Set.of(who + "/" + Scenes.DON, "story/ch_1")) && o.answers.isEmpty() && o.arcDay.isEmpty()
                && o.flags.contains(who + ".told") && o.flags.contains("story.x") && !o.flags.contains(who + ".foo"), "older saves: new conversations " + o.seen, fails);

        // ---------------------------------------------------------------- bond gates
        BondGates.Work none = new BondGates.Work(0, 0, 0, 0), all = new BondGates.Work(6, 99, 100, 5), some = new BondGates.Work(2, 4, 0, 1);
        check(BondGates.cap(0, none) == 10 && BondGates.cap(10, none) == 10 && BondGates.cap(11, none) == 25, "a new bond stops at 10; an older one goes on to its next gate", fails);
        check(BondGates.cap(12, some) == 45 && BondGates.cap(0, all) == Bond.MAX && BondGates.next(50, all) == null, "work opens the gates", fails);
        check(BondGates.floor(9) == 0 && BondGates.floor(30) == 25 && BondGates.floor(100) == 99, "neglect stops at the last gate", fails);
        check(dev.tcgshop.story.Story.hungUpWait(true, 30) == 120_000L && dev.tcgshop.story.Story.hungUpWait(false, 30) == 1_800_000L, "a story caller rings again after a hang-up", fails);
        int before = 0;
        boolean possible = true;
        for (int i = 0; i < BondGates.GATES.length; i++) { // the chapters a gate asks for must be open below it
            int stories = BondGates.GATES[i].story(), at = BondGates.GATES[i].bond();
            for (int k = 0; k < stories; k++) {
                int need = SceneLogic.ARC_BOND[k];
                possible &= need <= at;
            }
            possible &= at > before;
            before = at;
        }
        check(possible, "every gate can be reached", fails);

        return fails.isEmpty() ? "OK (" + checks + " checks; " + scenes + " conversations, " + lines + " lines)"
                : "FAIL " + fails.size() + ": " + String.join("; ", fails.subList(0, Math.min(12, fails.size())));
    }

    /** 2.5.0: a world where Don Cobbledome's call was heard and the player is in this chapter. */
    private static SceneLogic.Facts facts(int chapter) {
        return new SceneLogic.Facts() {
            @Override
            public boolean has(String f) { return f.equals("on_list"); }

            @Override
            public int num(String n) { return n.equals("chapter") ? chapter : 0; }
        };
    }
}
