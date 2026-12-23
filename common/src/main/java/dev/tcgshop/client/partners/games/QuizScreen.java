package dev.tcgshop.client.partners.games;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.partners.games.GameData;
import dev.tcgshop.partners.games.GamePayloads;
import dev.tcgshop.partners.games.Quiz;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** 2.4.0 (partner games): the partner's quiz: five questions, right or wrong after each, never the right answer on a miss. */
final class QuizScreen extends GameScreen {
    private static final double SHOW = 0.9;
    /** The state on screen and the one waiting until the last answer has been shown. */
    private CompoundTag shown = new CompoundTag(), next = new CompoundTag();
    private boolean loaded, said;
    private Component problem = Component.empty();
    private int picked = -1, asked;
    private boolean right;
    private double answeredAt = -100, startedAt = now();

    QuizScreen(@Nullable Screen back) {
        super(back, Component.translatable("tcgshop.pgames.quiz"));
    }

    @Override
    protected void init() {
        super.init();
        if (asked == 0) {
            ask();
            say(Component.translatable("tcgshop.pgames.quiz.start", Component.translatable(Partners.nameKey(partner))), "thinking");
        }
    }

    private void ask() {
        asked++;
        send(GamePayloads.QUIZ, "", 0, false);
    }

    @Override
    void state(String a, CompoundTag t) {
        if (a.equals("none")) {
            problem = Component.translatable("tcgshop.pgames.no_partner");
            return;
        }
        if (!a.equals("quiz")) return;
        String r = t.getString("r");
        if (r.equals("locked") || r.equals("unavailable")) {
            problem = Component.translatable("tcgshop.pgames.quiz." + r, Component.translatable(Partners.nameKey(partner)));
            return;
        }
        next = t;
        if (!loaded || r.isEmpty()) {
            loaded = true;
            shown = t;
            startedAt = now();
            said = t.contains("score"); // an attempt that was already over: no comment
            return;
        }
        right = r.equals("right");
        answeredAt = now();
        play(right ? TcgSounds.UI_COINS : TcgSounds.CASINO_CHIP, right ? 1.3f : 0.6f, 0.7f);
    }

    private boolean showing() {
        return now() - answeredAt < SHOW;
    }

    private void answer(int i) {
        if (!loaded || shown.contains("score") || showing() || waiting() || i < 0 || i >= Quiz.ANSWERS) return;
        picked = i;
        send(GamePayloads.ANSWER, "", i, false);
    }

    @Override
    void game(GuiGraphics g, int mx, int my, double t) {
        Rect area = frame.game();
        if (!loaded) {
            if (!problem.getString().isEmpty()) notice(g, problem);
            else {
                notice(g, Component.translatable(asked > 4 && !waiting() ? "tcgshop.pgames.no_answer" : "tcgshop.pgames.loading"));
                if (!waiting() && asked <= 4) ask();
            }
            return;
        }
        if (!showing() && shown != next) {
            shown = next;
            picked = -1;
            startedAt = t;
        }
        CompoundTag q = shown;
        GamesLayout.QuizBox l = GamesLayout.quiz(area, Quiz.ANSWERS);
        byte[] done = (showing() ? next : q).getByteArray("right");
        for (int i = 0; i < Quiz.QUESTIONS; i++) {
            boolean known = i < done.length, ok = known && done[i] == 1;
            Rect c = new Rect(l.pips().x() + i * 17, l.pips().y(), 14, 12);
            Board.chip(g, c, !known ? String.valueOf(i + 1) : ok ? "\u2714" : "\u2716", !known ? i == q.getInt("at") ? accent() : 0x40FFFFFF : ok ? GOOD : RED);
        }
        String best = Component.translatable("tcgshop.pgames.quiz.best", PartnerGamesClient.quizBest(partner)).getString();
        int bw = Math.min(font.width(best), area.w() - 90);
        g.drawString(font, Ui.ellipsis(best, bw), area.right() - bw, area.y() + 2, SOFT, false);
        if (q.contains("score")) {
            score(g, area, mx, my, t, q);
            return;
        }
        GameData d = GameData.of(partner);
        int[] order = q.getIntArray("o");
        int index = q.getInt("q");
        if (index < 0 || index >= d.quiz().size() || order.length != Quiz.ANSWERS) return; // another version's questions
        GameData.Question question = d.quiz().get(index);
        String player = minecraft.getUser().getName();
        float in = (float) Draw.easeOutCubic(Math.min(1, (t - startedAt) / 0.3));
        Rect b = l.question();
        Ui.rounded(g, b.x(), b.y(), b.w(), b.h(), 6, paper());
        wrapped(g, Component.translatable(question.q(), player), new Rect(b.x() + 7, b.y() + 5, b.w() - 14, b.h() - 10), 0xFF1F2433, true);
        for (int i = 0; i < Quiz.ANSWERS; i++) {
            Rect r = l.answers()[i];
            int dx = Math.round((1 - in) * (12 + i * 8));
            Rect at = new Rect(r.x() + dx, r.y(), r.w() - dx, r.h());
            boolean mine = i == picked;
            int color = mine && showing() ? right ? GOOD : RED : mine ? 0xFF8A93B5 : 0xFF3D486B;
            Component label = Component.literal((mine && showing() ? right ? "\u2714" : "\u2716" : String.valueOf(i + 1)) + "  ")
                    .append(Component.translatable(question.option(order[i]), player));
            int n = i;
            Ui.button(g, at.x(), at.y(), at.w(), at.h(), label, mx, my, mine || !showing() && !waiting(), color);
            if (!showing() && !waiting()) press(at, () -> answer(n));
        }
    }

    private void score(GuiGraphics g, Rect area, int mx, int my, double t, CompoundTag q) {
        int score = q.getInt("score"), pts = q.getInt("pts");
        if (!said) {
            said = true;
            banter(score >= 80 ? GameData.WIN : GameData.LOSE);
            play(score >= 80 ? TcgSounds.COLLECTION_COMPLETE : TcgSounds.PHONE_CLOSE, 1f, 0.8f);
        }
        Rect c = new Rect(area.x(), area.y() + 20, area.w(), area.h() - 42);
        Ui.roundedGradient(g, c.x(), c.y(), c.w(), c.h(), 7, 0xFF2A3350, 0xFF171C2B);
        float up = (float) Draw.easeOutCubic(Math.min(1, (t - startedAt) / 0.9));
        Draw.scaledCentered(g, Component.literal(Math.round(score * up) + " %"), c.x() + c.w() / 2f, c.y() + 14, 3f, score >= 80 ? 0xFF7BE0A2 : Ui.GOLD);
        Ui.progress(g, c.x() + 16, c.y() + 44, c.w() - 32, 8, score / 100f * up, score >= 80 ? GOOD : NEAR);
        int y = c.y() + 60;
        if (pts > 0) {
            wrapped(g, Component.translatable("tcgshop.pgames.quiz.record"), new Rect(c.x() + 8, y, c.w() - 16, 12), Ui.GOLD, true);
            y += 14;
        }
        int left = PartnerGamesClient.secondsLeft();
        wrapped(g, Component.translatable("tcgshop.pgames.quiz.tomorrow").append(left > 0 ? " (" + clock(left) + ")" : ""),
                new Rect(c.x() + 8, y, c.w() - 16, c.bottom() - 4 - y), SOFT, true);
        button(g, new Rect(area.x() + area.w() / 2 - 45, area.bottom() - 18, 90, 17), Component.translatable("tcgshop.pgames.close"), mx, my, true, 0xFF6A6F85, this::onClose);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
            answer(key - GLFW.GLFW_KEY_1);
            return true;
        }
        if (enter(key) && shown.contains("score") && now() - startedAt > 0.5) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
