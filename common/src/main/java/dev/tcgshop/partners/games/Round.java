package dev.tcgshop.partners.games;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 2.4.0 (partner games): one puzzle being played, server side: the hidden answer, every guess with its marks and whether
 * it was won. No players or worlds in here. {@link #save} is the private copy of the world save; {@link #view} is what the
 * client gets and has the answer only once the round is over.
 */
public final class Round {
    public static final int OPEN = 0, WON = 1, LOST = 2;
    public static final int WHO_TRIES = 8, CLOSE_TRIES = 5, LETTER_TRIES = 6;
    /** After this many misses Six Letters tells the first type (never on the two hardest levels). */
    static final int HINT_AFTER = 4, HINT_LEVEL = 2;

    /** What a guess did: counted, not a known name, already tried, or the round was over. */
    public enum Result { OK, UNKNOWN, REPEAT, OVER }

    /** A guess: the word or species id, its marks and (Who's That, Close-up) the guessed species' facts. */
    public record Guess(String value, byte[] marks, Mon mon) {}

    public final String kind;
    public long day;
    public boolean practice, shared;
    public int level, status = OPEN;
    /** The mystery species (every kind but Higher or Lower). */
    public Mon answer;
    /** Close-up: the card and the centre of the first crop (fractions of the card image). */
    public String card = "";
    public float focusX = 0.5f, focusY = 0.32f;
    /** Higher or Lower: the chain, its prices, how many are revealed and the mistakes left. */
    public final List<String> cards = new ArrayList<>();
    public long[] prices = new long[0];
    public int revealed = 1, lives = Daily.LIVES;
    public final List<Guess> guesses = new ArrayList<>();

    public Round(String kind) {
        this.kind = kind;
    }

    public int tries() {
        return switch (kind) {
            case Daily.WHO -> WHO_TRIES;
            case Daily.CLOSE -> CLOSE_TRIES;
            case Daily.LETTERS -> LETTER_TRIES;
            default -> Daily.CHAIN - 1;
        };
    }

    public boolean over() {
        return status != OPEN;
    }

    /** One guess. dex = the known species by id (null = unknown). */
    public Result guess(String raw, Function<String, Mon> dex) {
        if (over()) return Result.OVER;
        String v = raw == null ? "" : raw.trim().toLowerCase(java.util.Locale.ROOT);
        if (kind.equals(Daily.HILO)) return call(v);
        Mon m = v.isEmpty() || v.length() > 40 ? null : dex.apply(v);
        boolean letters = kind.equals(Daily.LETTERS);
        if (m == null || letters && (!Daily.word(v) || v.length() != answer.id().length())) return Result.UNKNOWN;
        for (Guess g : guesses) if (g.value().equals(m.id())) return Result.REPEAT;
        boolean right = m.id().equals(answer.id());
        byte[] marks = letters ? Clues.letters(m.id(), answer.id()) : kind.equals(Daily.WHO) ? Clues.compare(m, answer)
                : new byte[]{right ? Clues.MATCH : m.sharesType(answer) ? Clues.PARTIAL : Clues.MISS};
        guesses.add(new Guess(m.id(), marks, m));
        if (right) status = WON;
        else if (guesses.size() >= tries()) status = LOST;
        return Result.OK;
    }

    /** Higher or Lower: is the next card dearer ("hi") or cheaper ("lo")? Equal prices accept both. */
    private Result call(String v) {
        if (!v.equals("hi") && !v.equals("lo")) return Result.UNKNOWN;
        long a = prices[revealed - 1], b = prices[revealed];
        boolean right = a == b || v.equals("hi") == b > a;
        guesses.add(new Guess(v, new byte[]{right ? Clues.MATCH : Clues.MISS}, null));
        revealed++;
        if (!right && --lives <= 0) status = LOST;
        else if (revealed >= cards.size()) status = WON;
        return Result.OK;
    }

    /** Wrong guesses so far (Close-up zooms out one step for each). */
    public int misses() {
        int n = 0;
        for (Guess g : guesses) if (!Clues.all(g.marks(), Clues.MATCH)) n++;
        return n;
    }

    // ------------------------------------------------------------------ NBT

    static CompoundTag mon(Mon m) {
        CompoundTag t = new CompoundTag();
        t.putString("i", m.id());
        t.putInt("d", m.dex());
        t.putString("t1", m.t1());
        t.putString("t2", m.t2());
        t.putInt("g", m.gen());
        t.putInt("s", m.stage());
        t.putInt("h", m.height());
        t.putInt("w", m.weight());
        return t;
    }

    static Mon mon(CompoundTag t) {
        return new Mon(t.getString("i"), t.getInt("d"), t.getString("t1"), t.getString("t2"), t.getInt("g"), t.getInt("s"), t.getInt("h"), t.getInt("w"));
    }

    private CompoundTag common() {
        CompoundTag t = new CompoundTag();
        t.putString("k", kind);
        t.putLong("day", day);
        t.putBoolean("pr", practice);
        t.putBoolean("sh", shared);
        t.putInt("lv", level);
        t.putInt("st", status);
        t.putInt("rev", revealed);
        t.putInt("lives", lives);
        t.putString("card", card);
        t.putFloat("fx", focusX);
        t.putFloat("fy", focusY);
        ListTag gs = new ListTag();
        for (Guess g : guesses) {
            CompoundTag c = g.mon() == null ? new CompoundTag() : mon(g.mon());
            c.putString("v", g.value());
            c.putByteArray("m", g.marks().clone());
            gs.add(c);
        }
        t.put("gs", gs);
        return t;
    }

    public CompoundTag save() {
        CompoundTag t = common();
        if (answer != null) t.put("ans", mon(answer));
        t.put("cards", strings(cards));
        t.putLongArray("prices", prices.clone());
        return t;
    }

    /** What the client may know now. */
    public CompoundTag view() {
        CompoundTag t = common();
        t.putInt("max", tries());
        if (kind.equals(Daily.HILO)) { // the next card without its price; the whole chain at the end
            int show = over() ? cards.size() : Math.min(cards.size(), revealed + 1), priced = over() ? cards.size() : revealed;
            t.put("cards", strings(cards.subList(0, show)));
            t.putLongArray("prices", java.util.Arrays.copyOf(prices, priced));
            t.putInt("chain", cards.size());
        }
        if (kind.equals(Daily.LETTERS)) {
            t.putInt("len", answer.id().length());
            if (!over() && level <= HINT_LEVEL && guesses.size() >= HINT_AFTER) t.putString("hint", answer.t1());
        }
        if (over() && answer != null) t.put("ans", mon(answer));
        return t;
    }

    private static ListTag strings(List<String> l) {
        ListTag out = new ListTag();
        for (String s : l) out.add(StringTag.valueOf(s));
        return out;
    }

    /** Reads a saved round; null when it makes no sense any more (the day's puzzle is then made again). */
    public static Round load(CompoundTag t) {
        String kind = t.getString("k");
        if (!Daily.KINDS.contains(kind)) return null;
        Round r = new Round(kind);
        r.day = t.getLong("day");
        r.practice = t.getBoolean("pr");
        r.shared = t.getBoolean("sh");
        r.level = Math.max(0, Math.min(Daily.MAX_LEVEL, t.getInt("lv")));
        r.status = Math.max(OPEN, Math.min(LOST, t.getInt("st")));
        r.card = t.getString("card");
        r.focusX = unit(t.getFloat("fx"), 0.5f);
        r.focusY = unit(t.getFloat("fy"), 0.32f);
        for (Tag s : t.getList("cards", Tag.TAG_STRING)) r.cards.add(s.getAsString());
        r.prices = t.getLongArray("prices").clone();
        if (t.contains("ans", Tag.TAG_COMPOUND)) r.answer = mon(t.getCompound("ans"));
        boolean hilo = kind.equals(Daily.HILO);
        if (hilo ? r.cards.size() < 2 || r.prices.length != r.cards.size() : r.answer == null || r.answer.id().isEmpty()) return null;
        if (kind.equals(Daily.CLOSE) && r.card.isEmpty()) return null;
        for (Tag g : t.getList("gs", Tag.TAG_COMPOUND)) {
            if (r.guesses.size() >= r.tries()) break;
            CompoundTag c = (CompoundTag) g;
            int n = kind.equals(Daily.WHO) ? Clues.CELLS : kind.equals(Daily.LETTERS) ? r.answer.id().length() : 1;
            r.guesses.add(new Guess(c.getString("v"), Clues.clean(c.getByteArray("m"), n), hilo ? null : mon(c)));
        }
        r.revealed = Math.max(1, Math.min(Math.max(1, r.cards.size()), t.getInt("rev")));
        r.lives = Math.max(0, Math.min(Daily.LIVES, t.getInt("lives")));
        if (r.status == OPEN && (r.guesses.size() >= r.tries() || hilo && (r.lives == 0 || r.revealed >= r.cards.size()))) return null;
        return r;
    }

    private static float unit(float v, float def) {
        return v >= 0 && v <= 1 ? v : def;
    }
}
