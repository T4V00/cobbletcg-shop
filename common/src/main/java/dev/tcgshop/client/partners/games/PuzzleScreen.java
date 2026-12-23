package dev.tcgshop.client.partners.games;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.compat.client.CobblemonModelRender;
import dev.tcgshop.partners.games.Clues;
import dev.tcgshop.partners.games.Daily;
import dev.tcgshop.partners.games.GameData;
import dev.tcgshop.partners.games.GamePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.Random;
import java.util.Set;

/** 2.4.0 (partner games): the daily puzzle or a practice one: loads it, hosts its {@link Board} and shows the result card. */
final class PuzzleScreen extends GameScreen {
    private final boolean practice;
    private final String wanted;
    private @Nullable Board board;
    private CompoundTag round = new CompoundTag();
    private String kind = "";
    private Component problem = Component.empty();
    private int asked;
    /** A line under the title area for a moment ("not a known name"). */
    private Component note = Component.empty();
    private double noteAt = -100;
    /** The result card: since when it is up (0 = not yet), hidden to look at the board. */
    private double resultAt;
    private boolean hidden, celebrated, wasOpen;

    /** wanted = the puzzle kind of a practice round ("" for the daily one). */
    PuzzleScreen(@Nullable Screen back, boolean practice, String wanted) {
        super(back, Component.translatable(practice ? "tcgshop.pgames.practice" : "tcgshop.pgames.daily"));
        this.practice = practice;
        this.wanted = wanted;
    }

    @Override
    protected void init() {
        super.init();
        if (asked == 0) {
            ask();
            banter(GameData.START);
        }
    }

    private void ask() {
        asked++;
        send(GamePayloads.OPEN, wanted, PartnerGamesClient.art() ? 1 : 0, practice);
    }

    private void again() {
        board = null;
        round = new CompoundTag();
        resultAt = 0;
        hidden = celebrated = wasOpen = false;
        asked = 0;
        ask();
        banter(GameData.START);
    }

    void guess(String v) {
        if (board == null || !board.ready()) return;
        send(GamePayloads.GUESS, v, 0, practice);
        play(TcgSounds.PHONE_TAP, 1f, 0.5f);
    }

    /** A guess that does not count: why (lang tcgshop.pgames.no.*), with a shake. */
    void refuse(String why) {
        note = Component.translatable("tcgshop.pgames.no." + why);
        noteAt = now();
        if (board != null) board.refused();
        play(TcgSounds.PHONE_TAP, 0.6f, 0.6f);
    }

    @Override
    Component title() {
        return kind.isEmpty() ? title : Component.translatable("tcgshop.pgames.title", title, Component.translatable("tcgshop.pgames.kind." + kind));
    }

    @Override
    void state(String a, CompoundTag t) {
        if (a.equals("none")) {
            problem = Component.translatable("tcgshop.pgames.no_partner");
            return;
        }
        if (!a.equals("puzzle")) return;
        String r = t.getString("r");
        if (r.equals("unavailable")) {
            problem = Component.translatable("tcgshop.pgames.unavailable");
            return;
        }
        CompoundTag n = t.getCompound("round");
        if (n.getBoolean("pr") != practice) return;
        if (r.isEmpty() || r.equals("swapped") || board == null) { // a puzzle was opened
            kind = n.getString("k");
            String names = t.getString("names");
            board = switch (kind) {
                case Daily.WHO -> new WhoBoard(this, names);
                case Daily.CLOSE -> new CloseBoard(this, names);
                case Daily.LETTERS -> new LettersBoard(this);
                default -> new HiloBoard(this);
            };
            round = n;
            wasOpen = n.getInt("st") == 0;
            board.update(n, false);
            if (r.equals("swapped") || practice && !kind.equals(wanted)) {
                note = Component.translatable("tcgshop.pgames.swapped");
                noteAt = now() + 2;
            }
            return;
        }
        if (r.equals("ok")) {
            round = n;
            board.update(n, true);
        } else if (r.equals("shared")) round = n;
        else refuse(r);
    }

    // ------------------------------------------------------------------ drawing

    @Override
    void game(GuiGraphics g, int mx, int my, double t) {
        Rect area = frame.game();
        if (board == null) {
            if (!problem.getString().isEmpty()) notice(g, problem);
            else {
                notice(g, Component.translatable(asked > 4 && !waiting() ? "tcgshop.pgames.no_answer" : "tcgshop.pgames.loading"));
                if (!waiting() && asked <= 4) ask(); // a request the server dropped (too many at once)
            }
            return;
        }
        boolean done = round.getInt("st") != 0 && board.settled();
        if (done && resultAt == 0) finished(t);
        boolean card = resultAt > 0 && !hidden;
        board.draw(g, area, card ? -1000 : mx, card ? -1000 : my, t);
        if (t - noteAt < 2.2) {
            float a = (float) Math.min(1, (2.2 - Math.max(0, t - noteAt)) * 3);
            Rect b = new Rect(area.x() + 6, area.y() + area.h() / 2 - 16, area.w() - 12, 24);
            var pose = g.pose();
            pose.pushPose();
            pose.translate(0, 0, 260);
            Ui.rounded(g, b.x(), b.y(), b.w(), b.h(), 6, Draw.withAlpha(0xF0A83A44, a));
            if (a > 0.2f) wrapped(g, note, new Rect(b.x() + 4, b.y() + 2, b.w() - 8, b.h() - 4), Draw.withAlpha(0xFFFFFFFF, a), true);
            pose.popPose();
        }
        if (card) {
            cover();
            var pose = g.pose();
            pose.pushPose();
            pose.translate(0, 0, 300);
            result(g, area, mx, my, t);
            pose.popPose();
        } else if (resultAt > 0) { // looking at the board: one button back to the result, where the typing line was
            cover();
            var pose = g.pose();
            pose.pushPose();
            pose.translate(0, 0, 300);
            button(g, new Rect(area.x() + area.w() / 2 - 50, area.bottom() - 18, 100, 17), Component.translatable("tcgshop.pgames.result"), mx, my, true, accent(),
                    () -> hidden = false);
            pose.popPose();
        }
    }

    private void finished(double t) {
        resultAt = t;
        if (!wasOpen || celebrated) return;
        celebrated = true;
        boolean won = round.getInt("st") == 1;
        banter(won ? GameData.WIN : GameData.LOSE);
        play(won ? TcgSounds.COLLECTION_COMPLETE : TcgSounds.PHONE_CLOSE, won ? 1.1f : 0.8f, 0.8f);
    }

    private void result(GuiGraphics g, Rect area, int mx, int my, double t) {
        boolean won = round.getInt("st") == 1;
        float in = (float) Draw.easeOutCubic(Math.min(1, (t - resultAt) / 0.35));
        g.fill(area.x() - 3, area.y() - 1, area.right() + 3, area.bottom() + 3, Draw.withAlpha(0xC0080B14, in));
        boolean share = !practice && PartnerGamesClient.shareOn() && !round.getBoolean("sh");
        boolean close = kind.equals(Daily.CLOSE) && pictureOf(round) != null && Board.pictured(pictureOf(round));
        GamesLayout.Result l = GamesLayout.result(area, practice || PartnerGamesClient.shareOn() ? 3 : 2, close);
        int dy = Math.round((1 - in) * 24);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0, dy, 0);
        Rect c = l.card();
        int tone = won ? GOOD : 0xFF7A5566;
        Ui.rounded(g, c.x() + 2, c.y() + 3, c.w(), c.h(), 7, 0x70000000);
        Ui.roundedGradient(g, c.x(), c.y(), c.w(), c.h(), 7, 0xFF2A3350, 0xFF171C2B);
        Ui.roundedOutline(g, c.x(), c.y(), c.w(), c.h(), 7, tone);
        Ui.rounded(g, c.x() + 1, c.y() + 1, c.w() - 2, 17, 6, tone);
        Ui.text(g, Component.translatable(won ? "tcgshop.pgames.won" : "tcgshop.pgames.lost"), c.x() + 4, c.y() + 1, c.w() - 8, 17, 0xFFFFFFFF, true);
        picture(g, l.picture(), close, t);
        Rect x = l.text();
        int y = x.y();
        if (round.contains("ans", Tag.TAG_COMPOUND)) {
            CompoundTag a = round.getCompound("ans");
            wrapped(g, species(a.getString("i")), new Rect(x.x(), y, x.w(), 12), Ui.GOLD, false);
            String types = Component.translatable("cobblemon.type." + a.getString("t1")).getString()
                    + (a.getString("t2").isEmpty() ? "" : " / " + Component.translatable("cobblemon.type." + a.getString("t2")).getString());
            line(g, Component.literal(types), x.x(), y + 12, x.w(), SOFT);
        } else {
            int right = 0;
            for (Tag q : round.getList("gs", Tag.TAG_COMPOUND)) if (Clues.all(((CompoundTag) q).getByteArray("m"), Clues.MATCH)) right++;
            wrapped(g, Component.translatable("tcgshop.pgames.hilo.score", right, round.getInt("max")), new Rect(x.x(), y, x.w(), 22), Ui.GOLD, false);
        }
        y += 28;
        if (practice) wrapped(g, Component.translatable("tcgshop.pgames.practice.note"), new Rect(x.x(), y, x.w(), 40), SOFT, false);
        else {
            line(g, Component.translatable("tcgshop.pgames.wins", PartnerGamesClient.wins(partner)), x.x(), y, x.w(), INK);
            line(g, Component.translatable("tcgshop.pgames.streak", PartnerGamesClient.streak(partner)), x.x(), y + 11, x.w(), 0xFFFFC96B);
            int left = PartnerGamesClient.secondsLeft();
            wrapped(g, left > 0 ? Component.translatable("tcgshop.pgames.next", clock(left)) : Component.translatable("tcgshop.pgames.next.now"),
                    new Rect(x.x(), y + 25, x.w(), 32), SOFT, false);
        }
        int i = 0;
        if (practice) button(g, l.buttons()[i++], Component.translatable("tcgshop.pgames.again"), mx, my, !waiting(), GOOD, this::again);
        else if (l.buttons().length == 3) button(g, l.buttons()[i++], Component.translatable(share ? "tcgshop.pgames.share" : "tcgshop.pgames.shared"), mx, my,
                share && !waiting(), 0xFF3A6FD8, () -> send(GamePayloads.SHARE, "", 0, false));
        button(g, l.buttons()[i++], Component.translatable("tcgshop.pgames.board"), mx, my, true, 0xFF5B6482, () -> hidden = true);
        button(g, l.buttons()[i], Component.translatable("tcgshop.pgames.close"), mx, my, true, 0xFF6A6F85, this::onClose);
        pose.popPose();
        if (won && wasOpen) confetti(g, area, t - resultAt);
    }

    private static @Nullable ResourceLocation pictureOf(CompoundTag round) {
        return ResourceLocation.tryParse(round.getString("card"));
    }

    /** The answer: the whole card, the Pokemon's model, or the last card of the chain. */
    private void picture(GuiGraphics g, Rect r, boolean wholeCard, double t) {
        if (wholeCard) {
            Board.face(g, pictureOf(round), r);
            return;
        }
        Ui.rounded(g, r.x(), r.y(), r.w(), r.h(), 6, 0x40FFFFFF);
        if (kind.equals(Daily.HILO)) {
            var cards = round.getList("cards", Tag.TAG_STRING);
            int w = Math.round((r.h() - 6) * GamesLayout.CARD_ASPECT);
            ResourceLocation id = ResourceLocation.tryParse(cards.getString(Math.max(0, Math.min(cards.size(), round.getInt("rev")) - 1)));
            if (id != null) Board.face(g, id, new Rect(r.x() + (r.w() - w) / 2, r.y() + 3, w, r.h() - 6));
            return;
        }
        String id = round.getCompound("ans").getString("i");
        boolean drawn = CobblemonModelRender.available() && CobblemonModelRender.hasModel(id)
                && CobblemonModelRender.drawGui(g, id, Set.of(), r.x() + 2, r.y() + 2, r.w() - 4, (float) Math.sin(t) * 12);
        if (!drawn) Ui.text(g, Component.literal("?"), r.x(), r.y(), r.w(), r.h(), SOFT, false);
    }

    private static void confetti(GuiGraphics g, Rect area, double age) {
        if (age > 2.6) return;
        Random r = new Random(7);
        g.enableScissor(area.x(), area.y(), area.right(), area.bottom());
        for (int i = 0; i < 60; i++) {
            double x = area.x() + r.nextDouble() * area.w() + Math.sin(age * 3 + i) * 5, speed = 60 + r.nextDouble() * 90;
            double y = area.y() - 10 - r.nextDouble() * 60 + age * speed + age * age * 18;
            int c = Draw.withAlpha(Draw.hsv(r.nextFloat(), 0.65f, 1f) | 0xFF000000, (float) Math.min(1, (2.6 - age) * 2));
            int w = 1 + (int) Math.round(Math.abs(Math.sin(age * 6 + i)) * 2);
            g.fill((int) x, (int) y, (int) x + w, (int) y + 3, c);
        }
        g.disableScissor();
    }

    // ------------------------------------------------------------------ keys

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key != GLFW.GLFW_KEY_ESCAPE) {
            if (resultAt > 0) {
                if (enter(key) && now() - resultAt > 0.5) {
                    if (hidden) hidden = false;
                    else if (practice && !waiting()) again();
                    else if (!practice) onClose();
                    return true;
                }
            } else if (board != null && board.key(key)) return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean charTyped(char c, int mods) {
        return resultAt == 0 && board != null && board.typed(c) || super.charTyped(c, mods);
    }
}
