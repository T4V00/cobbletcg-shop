package dev.tcgshop.partners.games;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.tcgshop.client.partners.games.GamesLayout;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/** 2.4.0 (partner games): the pure rules: clues, seeds, one attempt a day, streaks, quiz scoring, favours, saves and layouts. */
public final class PartnerGamesSelfTest {
    private int total;
    private final List<String> failed = new ArrayList<>();

    private PartnerGamesSelfTest() {}

    public static String run() {
        PartnerGamesSelfTest t = new PartnerGamesSelfTest();
        try {
            t.clues();
            t.days();
            t.picking();
            t.rounds();
            t.records();
            t.quiz();
            t.favours();
            t.data();
            t.layouts();
            t.lang();
        } catch (Throwable e) {
            t.failed.add("exception " + e + " at " + (e.getStackTrace().length > 0 ? e.getStackTrace()[0] : "?"));
        }
        return t.failed.isEmpty() ? "OK " + t.total + "/" + t.total : "FAIL " + String.join("; ", t.failed);
    }

    private void check(String what, boolean ok) {
        total++;
        if (!ok) failed.add(what);
    }

    private static final Mon GENGAR = new Mon("gengar", 94, "ghost", "poison", 1, 3, 15, 405);
    private static final Mon GASTLY = new Mon("gastly", 92, "ghost", "poison", 1, 1, 13, 1);
    private static final Mon ARBOK = new Mon("arbok", 24, "poison", "", 1, 2, 35, 650);
    private static final Mon PIDGEY = new Mon("pidgey", 16, "normal", "flying", 1, 1, 3, 18);
    private static final List<Mon> DEX = List.of(GENGAR, GASTLY, ARBOK, PIDGEY);

    private static Mon dex(String id) {
        for (Mon m : DEX) if (m.id().equals(id)) return m;
        for (int i = 0; i < 20; i++) if (id.equals("mon" + (char) ('a' + i) + "xx")) return new Mon(id, 500 + i, "fire", "", 5, 1, 10, 100);
        return null;
    }

    private static final byte X = Clues.MISS, P = Clues.PARTIAL, M = Clues.MATCH, H = Clues.HIGHER, L = Clues.LOWER;

    private void clues() {
        check("same species all match", Clues.all(Clues.compare(GENGAR, GENGAR), M));
        check("type in the other slot, no second type, numbers", Arrays.equals(Clues.compare(ARBOK, GENGAR), new byte[]{P, X, M, H, L, L}));
        check("both without second type", Clues.compare(ARBOK, new Mon("ekans", 23, "poison", "", 1, 1, 20, 69))[1] == M);
        check("letters simple", Arrays.equals(Clues.letters("gengar", "gengar"), new byte[]{M, M, M, M, M, M}));
        check("one letter guessed twice, had once", Arrays.equals(Clues.letters("eevee", "gemxx"), new byte[]{X, M, X, X, X}));
        check("repeated letter left to right", Arrays.equals(Clues.letters("aabbb", "xxaxx"), new byte[]{P, X, X, X, X}));
        check("repeated letter twice in the answer", Arrays.equals(Clues.letters("aabbb", "xaaxx"), new byte[]{P, M, X, X, X}));
        check("exact place wins over an earlier copy", Arrays.equals(Clues.letters("lxlxx", "abloo"), new byte[]{X, X, M, X, X}));
        check("clean pads and repairs", Arrays.equals(Clues.clean(new byte[]{9, 2}, 3), new byte[]{X, M, X}) && Clues.clean(null, 2).length == 2);
    }

    private void days() {
        UUID a = new UUID(1, 2), b = new UUID(3, 4);
        long base = Daily.base(77, a, "red");
        check("seed is stable", Daily.seed(base, 5) == Daily.seed(Daily.base(77, a, "red"), 5));
        check("seed differs by player, partner, day, world", Set.of(Daily.seed(base, 5), Daily.seed(base, 6), Daily.seed(Daily.base(77, b, "red"), 5),
                Daily.seed(Daily.base(77, a, "blue"), 5), Daily.seed(Daily.base(78, a, "red"), 5)).size() == 5);
        boolean blocks = true, twice = false;
        for (int p = 0; p < 40; p++) {
            long s = Daily.base(p, a, "red");
            for (long d = -40; d < 200; d++) {
                if (Daily.kind(s, d).equals(Daily.kind(s, d + 1))) twice = true;
                if (Math.floorMod(d, 4L) == 0 && new HashSet<>(List.of(Daily.kind(s, d), Daily.kind(s, d + 1), Daily.kind(s, d + 2), Daily.kind(s, d + 3))).size() != 4) blocks = false;
            }
        }
        check("four days have all four kinds", blocks);
        check("never the same kind twice in a row", !twice);
        check("levels", Daily.level(0) == 0 && Daily.level(3) == 0 && Daily.level(4) == 1 && Daily.level(34) == 3 && Daily.level(9999) == Daily.MAX_LEVEL);
        RateLimit r = new RateLimit(3, 100, 0);
        check("rate limit burst", r.allow(0) && r.allow(0) && r.allow(0) && !r.allow(0));
        check("rate limit refills", !r.allow(50) && r.allow(110) && !r.allow(120));
    }

    private void picking() {
        Daily.Lean lean = new Daily.Lean(Set.of("ghost"), 1, Set.of("gengar"));
        boolean recent = false;
        for (int i = 0; i < 300; i++) if (Daily.pick(DEX, lean, 0, List.of("gengar", "gastly", "arbok"), new Random(i)).id().equals("gengar")) recent = true;
        check("recent answers are avoided", !recent);
        check("all recent still gives one", Daily.pick(List.of(GENGAR), lean, 0, List.of("gengar"), new Random(1)) == GENGAR);
        check("empty pool", Daily.pick(List.of(), lean, 0, List.of(), new Random(1)) == null);
        check("the partner's own weigh more", Daily.weight(GENGAR, lean, 0) > Daily.weight(PIDGEY, lean, 0));
        check("words", Daily.word("gengar") && !Daily.word("mew") && !Daily.word("mrmime") && !Daily.word("porygon2") && !Daily.word("fletchinder"));
        long[] prices = new long[200];
        for (int i = 0; i < prices.length; i++) prices[i] = 50 + i * i * 3L;
        boolean chains = true;
        for (int level = 0; level <= Daily.MAX_LEVEL; level++) {
            int[] c = Daily.chain(prices, level, new Random(level));
            if (c == null || c.length != Daily.CHAIN || Arrays.stream(c).distinct().count() != Daily.CHAIN) chains = false;
            else for (int i = 1; i < c.length; i++) if (prices[c[i]] == prices[c[i - 1]]) chains = false;
        }
        check("chains of different cards and prices", chains);
        check("no chain from equal prices", Daily.chain(new long[]{5, 5, 5, 5, 5, 5, 5, 5}, 0, new Random(1)) == null);
        boolean inArt = true, grows = true;
        for (int level = 0; level <= Daily.MAX_LEVEL; level++) for (float fx = 0; fx <= 1; fx += 0.25f) for (float fy = 0; fy <= 1; fy += 0.25f) {
            float before = 0;
            for (int miss = 0; miss <= Round.CLOSE_TRIES; miss++) {
                float[] w = GamesLayout.window(fx, fy, level, miss, Round.CLOSE_TRIES);
                float e = 0.001f;
                if (w[0] < GamesLayout.ART_U - e || w[1] < GamesLayout.ART_V - e || w[0] + w[2] > GamesLayout.ART_U + GamesLayout.ART_W + e
                        || w[1] + w[3] > GamesLayout.ART_V + GamesLayout.ART_H + e) inArt = false;
                if (w[2] <= before) grows = false;
                before = w[2];
            }
        }
        check("close-up never shows the card's name", inArt);
        check("close-up grows with every miss", grows);
    }

    private static Round round(String kind) {
        Round r = new Round(kind);
        r.answer = kind.equals(Daily.HILO) ? null : GENGAR;
        r.day = 12;
        if (kind.equals(Daily.CLOSE)) r.card = "a:b/c";
        if (kind.equals(Daily.HILO)) {
            for (int i = 0; i < 7; i++) r.cards.add("a:b/" + i);
            r.prices = new long[]{10, 20, 5, 5, 50, 60, 1};
        }
        return r;
    }

    private void rounds() {
        Function<String, Mon> dex = PartnerGamesSelfTest::dex;
        for (String kind : List.of(Daily.WHO, Daily.CLOSE, Daily.LETTERS)) {
            Round r = round(kind);
            check(kind + " unknown name does not count", r.guess("nothing", dex) == Round.Result.UNKNOWN && r.guess(null, dex) == Round.Result.UNKNOWN && r.guesses.isEmpty());
            String wrong = kind.equals(Daily.LETTERS) ? "gastly" : "arbok";
            check(kind + " counts", r.guess(wrong, dex) == Round.Result.OK && r.guess(wrong, dex) == Round.Result.REPEAT && r.guesses.size() == 1);
            check(kind + " no answer before the end", !r.view().contains("ans"));
            Round copy = Round.load(r.save());
            check(kind + " save round trip", copy != null && copy.save().equals(r.save()));
            check(kind + " wins", r.guess(" GENGAR ", dex) == Round.Result.OK && r.status == Round.WON && r.view().getCompound("ans").getString("i").equals("gengar"));
            check(kind + " closed after the end", r.guess("pidgey", dex) == Round.Result.OVER);
            Round lost = round(kind);
            for (int i = 0; i < lost.tries(); i++) lost.guess("mon" + (char) ('a' + i) + "xx", dex);
            check(kind + " lost after all tries", lost.status == Round.LOST && lost.misses() == lost.tries());
        }
        Round letters = round(Daily.LETTERS);
        check("letters refuses another length", letters.guess("arbok", dex) == Round.Result.UNKNOWN);
        check("letters hides the length only", letters.view().getInt("len") == 6);
        Round h = round(Daily.HILO);
        check("chain shows one unpriced card", h.view().getList("cards", Tag.TAG_STRING).size() == 2 && h.view().getLongArray("prices").length == 1);
        h.guess("hi", dex);
        check("chain right", h.lives == 2 && h.misses() == 0);
        h.guess("hi", dex);
        check("chain wrong costs a life", h.lives == 1 && h.status == Round.OPEN);
        h.guess("hi", dex);
        check("equal prices accept both", h.lives == 1);
        check("chain refuses other words", h.guess("gengar", dex) == Round.Result.UNKNOWN);
        check("chain round trip", Round.load(h.save()) != null && Round.load(h.save()).save().equals(h.save()));
        h.guess("hi", dex);
        h.guess("hi", dex);
        h.guess("hi", dex);
        check("chain lost on the second mistake", h.status == Round.LOST && h.view().getLongArray("prices").length == 7);
        // damaged saves
        CompoundTag bad = round(Daily.WHO).save();
        bad.remove("ans");
        check("no answer = no round", Round.load(bad) == null && Round.load(new CompoundTag()) == null);
        bad = round(Daily.HILO).save();
        bad.putLongArray("prices", new long[]{1});
        check("prices missing = no round", Round.load(bad) == null);
        bad = round(Daily.HILO).save();
        bad.putInt("rev", 99);
        check("chain past its end = no round", Round.load(bad) == null);
        bad = round(Daily.CLOSE).save();
        bad.putFloat("fx", Float.NaN);
        bad.putInt("lv", 900);
        Round fixed = Round.load(bad);
        check("impossible numbers are repaired", fixed != null && fixed.focusX == 0.5f && fixed.level == Daily.MAX_LEVEL);
    }

    private void records() {
        GameRecord r = new GameRecord();
        check("nothing played", !r.startedToday(12) && r.streakOn(12) == 0);
        r.start(round(Daily.WHO));
        check("one attempt a day", r.startedToday(12) && !r.startedToday(13));
        check("still one attempt after loading", GameRecord.load(r.save()).startedToday(12));
        r.finish(true, 12);
        r.finish(true, 12);
        check("one win a day", r.wins == 1 && r.streak == 1);
        r.finish(true, 13);
        r.finish(true, 14);
        check("streak grows", r.streak == 3 && r.best == 3 && r.wins == 3);
        check("streak today, tomorrow, after a gap", r.streakOn(14) == 3 && r.streakOn(15) == 3 && r.streakOn(16) == 0);
        r.finish(true, 20);
        check("a gap starts again", r.streak == 1 && r.best == 3);
        r.finish(false, 21);
        check("a loss ends the streak", r.streak == 0 && r.streakOn(21) == 0 && r.wins == 4);
        r.plays = 9;
        check("round trip", GameRecord.load(r.save()).save().equals(r.save()));
        CompoundTag bad = new CompoundTag();
        bad.putInt("wins", -5);
        bad.putInt("streak", 50);
        bad.putInt("quizBest", 900);
        bad.putString("lastWin", "x");
        bad.putString("daily", "x");
        GameRecord f = GameRecord.load(bad);
        check("bad data", f.wins == 0 && f.streak == 0 && f.best == 0 && f.quizBest == 100 && f.daily == null && f.streakOn(0) == 0);
        for (int i = 0; i < 40; i++) {
            Round x = round(Daily.WHO);
            x.answer = dex("mon" + (char) ('a' + i % 20) + "xx");
            r.remember(x);
        }
        check("recent list is bounded", r.recent.size() == GameRecord.RECENT && new HashSet<>(r.recent).size() == GameRecord.RECENT);
    }

    private void quiz() {
        check("too few questions", Quiz.create(1, 4, 1) == null);
        Quiz q = Quiz.create(3, 10, 99);
        check("five different questions", q.questions.length == 5 && Arrays.stream(q.questions).distinct().count() == 5 && Arrays.stream(q.questions).allMatch(i -> i >= 0 && i < 10));
        boolean moved = false;
        for (int s = 0; s < 20; s++) if (Quiz.create(3, 10, s).order[0][0] != 0) moved = true;
        check("answers are shuffled", moved);
        check("bad positions do not count", !q.answer(-1) && !q.answer(4) && q.at == 0);
        for (int i = 0; i < 5; i++) {
            int good = 0;
            while (q.order[i][good] != 0) good++;
            q.answer(i == 2 ? (good + 1) % 4 : good);
            if (i == 1) check("half way round trip", Quiz.load(q.save(), 10).save().equals(q.save()));
        }
        check("score", q.over() && q.correct() == 4 && q.percent() == 80 && !q.answer(0));
        CompoundTag bad = q.save();
        bad.putIntArray("o1", new int[]{0, 0, 1, 2});
        check("damaged quiz", Quiz.load(bad, 10) == null && Quiz.load(new CompoundTag(), 10) == null && Quiz.load(q.save(), 1) == null);
        check("points", Quiz.points(0, 0, 3) == 0 && Quiz.points(0, 20, 3) == 1 && Quiz.points(0, 60, 3) == 2 && Quiz.points(0, 100, 3) == 3
                && Quiz.points(80, 100, 3) == 1 && Quiz.points(100, 100, 3) == 0 && Quiz.points(80, 40, 3) == 0);
        GameRecord r = new GameRecord();
        check("best score is kept", r.quizDone(80, 3) == 3 && r.quizDone(40, 3) == 0 && r.quizBest == 80 && r.quizDone(100, 3) == 1);
    }

    private void favours() {
        GameRecord r = new GameRecord();
        check("can ask", r.canAsk(5, 2) && !r.canAsk(5, 0) && !r.count(1, 3));
        r.ask();
        check("one at a time", !r.canAsk(5, 2));
        check("counts", r.count(2, 3) && r.favourProgress == 2 && !r.count(0, 3) && !r.count(-4, 3));
        check("stops at the goal", r.count(Integer.MAX_VALUE, 3) && r.favourProgress == 3 && !r.count(1, 3));
        r.favourDone(5);
        check("one a day", !r.canAsk(5, 2) && r.canAsk(6, 2) && r.favoursDone == 1 && r.favourProgress == 0);
        r.ask();
        r.count(1, 3);
        GameRecord c = GameRecord.load(r.save());
        check("favour round trip", c.favourActive && c.favourProgress == 1 && c.favoursDone == 1 && c.favourDay == 5);
        r.favourDone(6);
        check("none left", !r.canAsk(7, 2));
    }

    private void data() {
        GameData d = GameData.parse(JsonParser.parseString("""
                {"quiz":[{"q":"k1","a":"k1a","w":["a","b","c"]},{"q":"k2","a":"","w":["a","b","c"]},{"q":"k3","a":"x","w":["a"]}],
                 "favours":[{"kind":"catch_type","arg":"ghost","n":3,"ask":"k","done":"d"},{"kind":"dance","n":3,"ask":"k","done":"d"},{"kind":"sell","n":0,"ask":"k","done":"d"}],
                 "banter":{"win":["w1","w2"]}}""").getAsJsonObject());
        check("broken entries are left out", d.quiz().size() == 1 && d.favours().size() == 1 && d.banter("win").size() == 2 && d.banter("lose").isEmpty() && !d.hasQuiz());
        check("option 0 is the right one", d.quiz().get(0).option(0).equals("k1a") && d.quiz().get(0).option(3).equals("c"));
        check("empty and missing files", GameData.parse(new JsonObject()).quiz().isEmpty() && GameData.of("nobody_like_this") == GameData.EMPTY && GameData.of("../x") == GameData.EMPTY);
    }

    // ------------------------------------------------------------------ layouts

    private void apart(String what, Rect area, Rect... parts) {
        boolean ok = true;
        for (int i = 0; i < parts.length; i++) {
            if (parts[i].w() < 5 || parts[i].h() < 5 || !parts[i].inside(area)) ok = false;
            for (int j = i + 1; j < parts.length; j++) if (parts[i].overlaps(parts[j])) ok = false;
        }
        check(what, ok);
    }

    private void layouts() {
        for (int[] s : new int[][]{{320, 240}, {427, 240}, {480, 270}, {640, 360}, {854, 480}}) {
            String at = " " + s[0] + "x" + s[1];
            GamesLayout.Frame f = GamesLayout.frame(s[0], s[1]);
            Rect g = f.game();
            apart("frame" + at, f.panel(), f.side(), g, f.close());
            apart("side" + at, f.side(), f.portrait(), f.bubble(), f.stats());
            check("bubble has room" + at, f.bubble().h() >= 40);
            GamesLayout.Input in = GamesLayout.input(g);
            check("pad above the input" + at, !GamesLayout.pad(g).overlaps(in.field()) && GamesLayout.pad(g).inside(g));
            check("suggestions" + at, GamesLayout.suggestions(g, 5, true).inside(g) && !GamesLayout.suggestions(g, 5, true).overlaps(GamesLayout.pad(g)));
            GamesLayout.Who w = GamesLayout.who(g, Round.WHO_TRIES, Clues.CELLS);
            apart("who" + at, g, w.table(), in.field(), in.keys(), in.ok());
            check("who cells" + at, w.cell(7, 6).inside(g) && w.nameW() >= 50 && w.cellW() >= 22 && w.rowH() >= 18);
            GamesLayout.Close c = GamesLayout.close(g);
            apart("close" + at, g, c.picture(), c.guesses(), in.field(), in.keys(), in.ok());
            GamesLayout.Hilo h = GamesLayout.hilo(g);
            Rect lp = new Rect(h.left().x(), h.left().bottom(), h.left().w(), GamesLayout.Hilo.PRICE), rp = new Rect(h.right().x(), h.right().bottom(), h.right().w(), GamesLayout.Hilo.PRICE);
            apart("hilo" + at, g, h.top(), h.left(), h.right(), lp, rp, h.lower(), h.higher());
            for (int len = Daily.MIN_LETTERS; len <= Daily.MAX_LETTERS; len++) {
                GamesLayout.Letters l = GamesLayout.letters(g, len, Round.LETTER_TRIES);
                Rect first = l.at(0, 0), last = l.at(Round.LETTER_TRIES - 1, len - 1);
                apart("letters " + len + at, g, new Rect(first.x(), first.y(), last.right() - first.x(), last.bottom() - first.y()), l.hint(), l.pad());
                check("letter size " + len + at, l.tile() >= 14);
            }
            for (int n = 2; n <= 3; n++) for (boolean tall : new boolean[]{false, true}) {
                GamesLayout.Result r = GamesLayout.result(g, n, tall);
                List<Rect> parts = new ArrayList<>(List.of(r.picture(), r.text()));
                parts.addAll(List.of(r.buttons()));
                apart("result " + n + tall + at, g, parts.toArray(Rect[]::new));
                check("result text " + n + tall + at, r.text().w() >= 70);
            }
            GamesLayout.QuizBox q = GamesLayout.quiz(g, Quiz.ANSWERS);
            List<Rect> parts = new ArrayList<>(List.of(q.pips(), q.question()));
            parts.addAll(List.of(q.answers()));
            apart("quiz" + at, g, parts.toArray(Rect[]::new));
            check("quiz question" + at, q.question().h() >= 40);
            apart("tiles" + at, g, GamesLayout.tile(g, 0), GamesLayout.tile(g, 1), GamesLayout.tile(g, 2), GamesLayout.tile(g, 3));
            GamesLayout.Favours v = GamesLayout.favours(g, 5);
            apart("favours" + at, g, v.ask(), v.goal(), v.list());
            check("favour text" + at, v.ask().h() >= 40);
        }
    }

    // ------------------------------------------------------------------ texts

    private static JsonObject lang(String code) throws Exception {
        try (InputStream in = PartnerGamesSelfTest.class.getClassLoader().getResourceAsStream("assets/tcgshop/lang/" + code + ".json")) {
            return in == null ? new JsonObject() : JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
        }
    }

    /** The texts come with the merged fragment; without it there is nothing to compare. */
    private void lang() throws Exception {
        JsonObject en = lang("en_us"), es = lang("es_es");
        List<String> bad = new ArrayList<>();
        for (String k : en.keySet()) if (k.startsWith("tcgshop.pgames.") && (!es.has(k)
                || en.get(k).getAsString().split("%", -1).length != es.get(k).getAsString().split("%", -1).length)) bad.add(k);
        for (String k : es.keySet()) if (k.startsWith("tcgshop.pgames.") && !en.has(k)) bad.add(k);
        check("texts in both languages " + bad, bad.isEmpty());
    }
}
