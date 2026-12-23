package dev.tcgshop.partners;

import dev.tcgshop.partners.games.PartnerGames;
import dev.tcgshop.scene.SceneLogic;
import dev.tcgshop.scene.SceneState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.MinecraftServer;

import java.util.UUID;

/**
 * 2.4.0: the bond does not grow past a gate until the work for it is done: conversations, daily challenges won, the quiz
 * and favours. A gate the bond is already past (older saves) counts as passed.
 */
public final class BondGates {
    private BondGates() {}

    /** story = story scenes finished, wins = daily challenges, quiz = best score in percent, favours = favours done. */
    public record Gate(int bond, int story, int wins, int quiz, int favours) {}

    public record Work(int story, int wins, int quiz, int favours) {}

    public static final Gate[] GATES = {
            new Gate(10, 1, 1, 0, 0),
            new Gate(25, 2, 4, 0, 1),
            new Gate(45, 3, 9, 60, 2),
            new Gate(65, 4, 16, 80, 3),
            new Gate(85, 5, 25, 80, 4),
            new Gate(99, 5, 40, 100, 5)};

    public static boolean met(Gate g, Work w) {
        return w.story() >= g.story() && w.wins() >= g.wins() && w.quiz() >= g.quiz() && w.favours() >= g.favours();
    }

    /** The bond a gain from {@code before} may reach. */
    public static int cap(int before, Work w) {
        for (Gate g : GATES) if (g.bond() >= before && !met(g, w)) return g.bond();
        return Bond.MAX;
    }

    /** The next gate in front of this bond (null = none left). */
    public static @org.jetbrains.annotations.Nullable Gate next(int bond, Work w) {
        for (Gate g : GATES) if (g.bond() >= bond && !met(g, w)) return g;
        return null;
    }

    /** Neglect never cools the bond below the last gate behind it. */
    public static int floor(int bond) {
        int f = 0;
        for (Gate g : GATES) if (g.bond() <= bond) f = g.bond();
        return f;
    }

    public static Work work(MinecraftServer s, UUID u, String partner) {
        SceneState.Entry e = SceneState.get(s).existing(u);
        return new Work(e == null ? 0 : SceneLogic.storyDone(partner, e), PartnerGames.wins(s, u, partner),
                PartnerGames.quizBest(s, u, partner), PartnerGames.favours(s, u, partner));
    }

    /** Partner sync: the work done and the journal of the active partner. */
    public static void writeSync(MinecraftServer s, UUID u, String partner, CompoundTag out) {
        CompoundTag t = new CompoundTag();
        Work w = work(s, u, partner);
        t.putIntArray("w", new int[]{w.story(), w.wins(), w.quiz(), w.favours()});
        SceneState.Entry e = SceneState.get(s).existing(u);
        ListTag j = new ListTag();
        if (e != null) {
            t.putIntArray("ax", e.axes.getOrDefault(partner, new int[3]));
            t.putString("rt", e.route.getOrDefault(partner, ""));
            for (var en : e.seen.entrySet()) {
                if (!en.getKey().startsWith(partner + "/")) continue;
                CompoundTag c = new CompoundTag();
                c.putString("s", en.getKey().substring(partner.length() + 1));
                c.putLong("d", en.getValue());
                ListTag a = new ListTag();
                for (String k : e.answers.getOrDefault(en.getKey(), java.util.List.of())) a.add(net.minecraft.nbt.StringTag.valueOf(k));
                c.put("a", a);
                j.add(c);
            }
        }
        t.put("j", j);
        out.put("work", t);
    }
}
