package dev.tcgshop.social.friends;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): the pure part of phone trades, so the selftest can run it on fake holders.
 * <ul>
 *   <li>{@link Entry}: one offered card, "inv:&lt;slot&gt;" or "binder:&lt;cardId | special signature&gt;", with the one-copy
 *       snapshot the players saw.</li>
 *   <li>{@link #swap}: take every entry of both sides (each take re-checks the snapshot), roll everything back on the
 *       first failure, and only then give each side the other's snapshots. Called once, inside one server tick.</li>
 *   <li>{@link Table}: the two offers, the revision every change bumps and the two confirmations (a confirmation counts
 *       only for the revision the player saw).</li>
 * </ul>
 */
public final class TradeCore {
    private TradeCore() {}

    public record Entry(String key, ItemStack stack) {
        public boolean binder() { return key.startsWith("binder:"); }

        public boolean inventory() { return key.startsWith("inv:"); }

        /** Inventory slot, or -1. */
        public int slot() {
            if (!inventory()) return -1;
            try { return Integer.parseInt(key.substring(4)); } catch (NumberFormatException e) { return -1; }
        }

        /** Binder card id or special signature ("" for inventory entries). */
        public String binderKey() { return binder() ? key.substring(7) : ""; }

        /** A special (variant / graded) Binder card: its key is a signature ("id|variant|grade|cert..."). */
        public boolean special() { return binder() && binderKey().indexOf('|') >= 0; }
    }

    /** One side's cards (a player, or a fake one in the selftest). */
    public interface Holder {
        /** Removes exactly this entry's card (one copy, same item and components). false = it is not there any more. */
        boolean take(Entry e);

        /** Receives a card (one copy). */
        void give(ItemStack st);

        /** Puts back a card {@link #take} removed (rollback). */
        void undo(Entry e);
    }

    public enum Result { OK, A_FAILED, B_FAILED, EMPTY }

    /** Atomic swap (see the class comment). Nothing is given unless every take succeeded. */
    public static Result swap(Holder a, List<Entry> ea, Holder b, List<Entry> eb) {
        if (ea.isEmpty() || eb.isEmpty()) return Result.EMPTY;
        List<Entry> takenA = new ArrayList<>(), takenB = new ArrayList<>();
        for (Entry e : ea) {
            if (!a.take(e)) { rollback(a, takenA); return Result.A_FAILED; }
            takenA.add(e);
        }
        for (Entry e : eb) {
            if (!b.take(e)) { rollback(b, takenB); rollback(a, takenA); return Result.B_FAILED; }
            takenB.add(e);
        }
        for (Entry e : ea) b.give(e.stack().copyWithCount(1));
        for (Entry e : eb) a.give(e.stack().copyWithCount(1));
        return Result.OK;
    }

    private static void rollback(Holder h, List<Entry> taken) {
        for (int i = taken.size() - 1; i >= 0; i--) h.undo(taken.get(i));
    }

    /** Same key twice on one side? (an inventory slot may be offered once; a Binder card as often as the caller allows). */
    public static boolean duplicateSlots(List<Entry> side) {
        for (int i = 0; i < side.size(); i++)
            for (int j = i + 1; j < side.size(); j++)
                if (side.get(i).inventory() && side.get(i).key().equals(side.get(j).key())) return true;
        return false;
    }

    // ------------------------------------------------------------------ the table

    /** Both offers and confirmations of one trade. Side 0 = the inviter, 1 = the invitee. */
    public static final class Table {
        private final List<List<Entry>> sides = List.of(new ArrayList<>(), new ArrayList<>());
        private final boolean[] ok = new boolean[2];
        private int rev;
        private final int max;

        public Table(int maxPerSide) { this.max = Math.max(1, maxPerSide); }

        public int rev() { return rev; }

        public List<Entry> side(int s) { return sides.get(s); }

        public boolean ok(int s) { return ok[s]; }

        /** Replaces a side's offer (validated by the caller); clears both confirmations. false = too many cards. */
        public boolean set(int s, List<Entry> entries) {
            if (entries.size() > max || duplicateSlots(entries)) return false;
            sides.get(s).clear();
            sides.get(s).addAll(entries);
            changed();
            return true;
        }

        /** Any change (an offer, an item moved away, a failed commit) voids both confirmations. */
        public void changed() {
            rev++;
            ok[0] = ok[1] = false;
        }

        /**
         * Confirms side s for the revision it saw. Returns true when both sides have now confirmed the same, current
         * table (the caller commits right away, in this tick).
         */
        public boolean confirm(int s, int sawRev) {
            if (sawRev != rev || sides.get(0).isEmpty() || sides.get(1).isEmpty()) return false;
            ok[s] = true;
            return ok[0] && ok[1];
        }
    }
}
