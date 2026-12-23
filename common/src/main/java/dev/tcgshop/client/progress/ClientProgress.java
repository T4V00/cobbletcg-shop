package dev.tcgshop.client.progress;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * 2.2.0: the client copy of the player's progression (the last {@code ProgressPayloads.Sync}). {@link #current()} never
 * returns null: before the first sync it returns {@link View#UNKNOWN} ({@code known == false}). Read by the HUD and by
 * other client features (professor calls use it for their advice placeholders).
 */
public final class ClientProgress {
    /** One objective of the chapter shown in the details panel. */
    public record Entry(String id, boolean done, boolean skipped, boolean optional) {}

    /**
     * Mirror of the Sync NBT. chapter = 1..chapters (chapters + 1 = end goal reached); id = next objective ("" none);
     * cur / tgt = its metric value and target; reward = its reward (2.3.0: no pace grade); region = current Cobbleverse
     * region ("" without the gyms mod); list = objectives of the chapter shown (optional ones in free play).
     */
    public record View(boolean known, boolean off, int chapter, int chapters, String id, String metric, long cur, long tgt,
                       long reward, boolean optional, boolean blocked, boolean pinned, int done, int total, double pct,
                       String region, int stuckDays, List<Integer> chaptersDone, boolean end, long endReward,
                       long chapterRewardLeft, long owed, int optDone, int optTotal, List<Entry> list, int version) {
        public static final View UNKNOWN = new View(false, false, 1, 6, "", "", 0, 0, 0, false, false, false, 0, 0, 0, "", 0,
                List.of(), false, 0, 0, 0, 0, 0, List.of(), 0);

        public boolean hasNext() { return !id.isEmpty(); }

        /** Free play: every chapter and the end goal are done. */
        public boolean freePlay() { return end || chapter > chapters; }
    }

    private static View current = View.UNKNOWN;
    private static int version;

    private ClientProgress() {}

    public static View current() {
        return current;
    }

    public static void reset() {
        current = View.UNKNOWN;
    }

    /** Applies a Sync payload; returns the new view. */
    public static View apply(CompoundTag t) {
        version++;
        if (t.getBoolean("off")) {
            current = new View(true, true, 1, 6, "", "", 0, 0, 0, false, false, false, 0, 0, 0, "", 0, List.of(), false, 0, 0, 0, 0, 0,
                    List.of(), version);
            return current;
        }
        List<Integer> chDone = new ArrayList<>();
        for (int c : t.getIntArray("chDone")) chDone.add(c);
        List<Entry> list = new ArrayList<>();
        ListTag l = t.getList("list", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            list.add(new Entry(e.getString("id"), e.getBoolean("d"), e.getBoolean("s"), e.getBoolean("o")));
        }
        current = new View(true, false, Math.max(1, t.getInt("ch")), Math.max(1, t.getInt("chs")), t.getString("id"), t.getString("metric"),
                t.getLong("cur"), t.getLong("tgt"), t.getLong("rew"), t.getBoolean("opt"), t.getBoolean("blocked"), t.getBoolean("pinned"),
                t.getInt("done"), t.getInt("total"), t.getDouble("pct"), t.getString("region"),
                t.getInt("stuck"), List.copyOf(chDone), t.getBoolean("end"), t.getLong("endRew"), t.getLong("chRew"), t.getLong("owed"),
                t.getInt("optDone"), t.getInt("optTotal"), List.copyOf(list), version);
        return current;
    }

    // ------------------------------------------------------------------ lang keys

    public static String titleKey(String id) { return "tcgshop.progress.obj." + id + ".title"; }

    public static String subKey(String id) { return "tcgshop.progress.obj." + id + ".sub"; }

    public static String descKey(String id) { return "tcgshop.progress.obj." + id + ".desc"; }

    public static String detailKey(String id, int i) { return "tcgshop.progress.obj." + id + ".details." + i; }

    /** 2.3.0 (story): with the story on, the chapter shows its act title ("Act I · A Fair Counter") and story framing. */
    public static String chapterKey(int c) { return dev.tcgshop.client.story.ClientStory.chapterKey(c, "tcgshop.progress.ch." + c); }

    public static String chapterDescKey(int c) { return dev.tcgshop.client.story.ClientStory.chapterDescKey(c, "tcgshop.progress.ch." + c + ".desc"); }
}
