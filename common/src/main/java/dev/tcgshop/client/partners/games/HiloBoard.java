package dev.tcgshop.client.partners.games;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Hilo;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.games.Clues;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** 2.4.0 (partner games): Higher or Lower: is the next card worth more? The price counts up, then the row moves on. */
final class HiloBoard extends Board {
    private static final double COUNT = 0.7, HOLD = 1.3, SLIDE = 0.4;
    private int requested;

    HiloBoard(PuzzleScreen s) {
        super(s);
    }

    @Override
    void update(CompoundTag r, boolean fresh) {
        sounded = -1;
        super.update(r, fresh);
        ListTag cards = r.getList("cards", Tag.TAG_STRING);
        for (; requested < cards.size(); requested++) {
            ResourceLocation id = ResourceLocation.tryParse(cards.getString(requested));
            if (id != null) requestArt(id);
        }
    }

    @Override
    double duration() {
        return HOLD + (over() ? 0 : SLIDE);
    }

    private boolean lastRight() {
        ListTag gs = guesses();
        return !gs.isEmpty() && Clues.all(gs.getCompound(gs.size() - 1).getByteArray("m"), Clues.MATCH);
    }

    @Override
    void draw(GuiGraphics g, Rect area, int mx, int my, double t) {
        Hilo l = GamesLayout.hilo(area);
        ListTag cards = round.getList("cards", Tag.TAG_STRING), gs = guesses();
        long[] prices = round.getLongArray("prices");
        int revealed = round.getInt("rev"), chain = Math.max(1, round.getInt("chain"));
        double age = t - revealAt;
        boolean showing = revealing != Integer.MAX_VALUE && age < HOLD, sliding = revealing != Integer.MAX_VALUE && !over() && !showing && age < HOLD + SLIDE;
        // progress: one shape per call, then the hearts
        for (int i = 0; i < chain - 1; i++) {
            boolean known = i < gs.size() && !(showing && age < COUNT && i == gs.size() - 1);
            boolean right = known && Clues.all(gs.getCompound(i).getByteArray("m"), Clues.MATCH);
            Rect c = new Rect(l.top().x() + i * 14, l.top().y(), 12, 12);
            chip(g, c, !known ? String.valueOf(i + 1) : right ? "\u2714" : "\u2716", !known ? 0x40FFFFFF : right ? GameScreen.GOOD : GameScreen.RED);
        }
        int lives = round.getInt("lives") + (showing && age < COUNT && !lastRight() ? 1 : 0);
        for (int i = 0; i < dev.tcgshop.partners.games.Daily.LIVES; i++)
            g.drawString(Ui.font(), i < lives ? "\u2764" : "\u2661", l.top().right() - 11 * (i + 1), l.top().y() + 2, i < lives ? 0xFFFF6B7D : GameScreen.SOFT, false);
        // cards: the last known one on the left and the one in question on the right
        int right = over() || showing ? revealed - 1 : revealed;
        if (right < 1) right = 1;
        g.enableScissor(area.x(), l.top().bottom() + 1, area.right(), l.lower().y() - 1);
        if (sliding) {
            float p = (float) Draw.easeOutCubic((age - HOLD) / SLIDE);
            int step = l.right().x() - l.left().x();
            card(g, cards, prices, right - 2, shift(l.left(), -Math.round(step * p)), 1, t);
            card(g, cards, prices, right - 1, shift(l.right(), -Math.round(step * p)), 1, t);
            card(g, cards, prices, right, shift(l.right(), Math.round(step * (1 - p))), 0, t);
        } else {
            card(g, cards, prices, right - 1, l.left(), 1, t);
            float open = right < revealed ? showing ? (float) Math.min(1, age / COUNT) : 1 : 0;
            card(g, cards, prices, right, l.right(), open, t);
            if (showing && open >= 1) {
                boolean ok = lastRight();
                if (sounded < 0) {
                    sounded = 0;
                    s.play(ok ? TcgSounds.UI_COINS : TcgSounds.CASINO_CHIP, ok ? 1.2f : 0.6f, 0.7f);
                }
                Rect r = l.right();
                int c = Draw.withAlpha(ok ? 0xFF46D07F : 0xFFFF5A66, (float) Math.max(0, 1 - (age - COUNT) / (HOLD - COUNT)));
                for (int i = 1; i <= 3; i++) g.renderOutline(r.x() - i, r.y() - i, r.w() + i * 2, r.h() + i * 2, c);
            }
        }
        g.disableScissor();
        boolean can = ready();
        s.button(g, l.lower(), Component.translatable("tcgshop.pgames.hilo.lower"), mx, my, can, 0xFF3A6FD8, () -> s.guess("lo"));
        s.button(g, l.higher(), Component.translatable("tcgshop.pgames.hilo.higher"), mx, my, can, 0xFFC0762B, () -> s.guess("hi"));
    }

    private static Rect shift(Rect r, int dx) {
        return new Rect(r.x() + dx, r.y(), r.w(), r.h());
    }

    /** open = how much of the price has counted up; 0 = still a question. */
    private void card(GuiGraphics g, ListTag cards, long[] prices, int i, Rect r, float open, double t) {
        if (i < 0 || i >= cards.size()) return;
        ResourceLocation id = ResourceLocation.tryParse(cards.getString(i));
        g.fill(r.x() + 2, r.y() + 3, r.right() + 2, r.bottom() + 3, 0x50000000);
        if (id != null) face(g, id, r);
        boolean known = i < prices.length && open > 0;
        String price = known ? PriceService.format(Math.round(prices[i] * Draw.easeOutCubic(open))) : "?";
        Rect tag = new Rect(r.x() - 6, r.bottom() + 1, r.w() + 12, Hilo.PRICE - 1);
        float pulse = known ? 0 : 0.5f + 0.5f * (float) Math.sin(t * 4);
        Ui.text(g, Component.literal(price), tag.x(), tag.y(), tag.w(), tag.h(), known ? Ui.GOLD : Ui.lerpC(GameScreen.INK, s.accent(), pulse), true);
    }

    @Override
    boolean key(int key) {
        if (!ready()) return false;
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_RIGHT) s.guess("hi");
        else if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_LEFT) s.guess("lo");
        else return false;
        return true;
    }
}
