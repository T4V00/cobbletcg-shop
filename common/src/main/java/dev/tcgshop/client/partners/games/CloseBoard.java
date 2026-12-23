package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.games.Clues;
import dev.tcgshop.partners.games.GamePayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/** 2.4.0 (partner games): Close-up: a detail of a card's picture that grows with every miss. */
final class CloseBoard extends Board {
    /** Seconds to wait for the picture before asking for another puzzle. */
    private static final double PATIENCE = 9;
    private final NameInput input;
    private final double since = GameScreen.now();
    private @Nullable ResourceLocation card;
    private float shown;
    private double last = GameScreen.now();
    private boolean gaveUp;

    CloseBoard(PuzzleScreen s, String names) {
        super(s);
        input = new NameInput(s, names, id -> s.guess(id));
    }

    @Override
    void update(CompoundTag r, boolean fresh) {
        sounded = -1;
        super.update(r, fresh);
        for (var g : guesses()) input.used(((CompoundTag) g).getString("v"));
        if (card == null) {
            card = ResourceLocation.tryParse(r.getString("card"));
            shown = target();
            if (card != null) requestArt(card);
        }
    }

    @Override
    void counted() {
        input.clear();
    }

    @Override
    double duration() {
        return 0.9;
    }

    /** Misses the window stands for: the whole picture once the round is over. */
    private float target() {
        if (over()) return round.getInt("max");
        int n = 0;
        for (var g : guesses()) if (!Clues.all(((CompoundTag) g).getByteArray("m"), Clues.MATCH)) n++;
        return n;
    }

    @Override
    void draw(GuiGraphics g, Rect area, int mx, int my, double t) {
        GamesLayout.Close l = GamesLayout.close(area);
        Rect p = l.picture();
        boolean have = card != null && pictured(card);
        Ui.rounded(g, p.x() - 1, p.y() - 1, p.w() + 2, p.h() + 2, 3, Draw.withAlpha(s.accent(), 0.8f));
        g.fill(p.x(), p.y(), p.right(), p.bottom(), 0xFF141926);
        float dt = (float) Math.min(0.1, t - last);
        last = t;
        shown += (target() - shown) * (1 - (float) Math.exp(-dt * 5));
        if (have) {
            crop(g, card, GamesLayout.window(round.getFloat("fx"), round.getFloat("fy"), round.getInt("lv"), shown, round.getInt("max")), p);
        } else {
            int x = p.x() + (int) ((t * 90) % (p.w() + 40)) - 40; // a light passing over the empty frame
            g.enableScissor(p.x(), p.y(), p.right(), p.bottom());
            g.fill(x, p.y(), x + 24, p.bottom(), 0x18FFFFFF);
            g.disableScissor();
            Ui.text(g, Component.translatable("tcgshop.pgames.close.loading"), p.x(), p.y(), p.w(), p.h(), GameScreen.SOFT, false);
            if (!over() && !gaveUp && guesses().isEmpty() && !s.waiting() && (card == null || !downloadable(card) || t - since > PATIENCE)) {
                gaveUp = true;
                s.send(GamePayloads.NO_ART, "", 0, round.getBoolean("pr"));
            }
        }
        ListTag gs = guesses();
        int max = Math.max(1, round.getInt("max")), w = l.guesses().w() / max;
        for (int i = 0; i < max; i++) {
            Rect c = new Rect(l.guesses().x() + i * w, l.guesses().y(), w - 2, l.guesses().h());
            if (i >= gs.size()) {
                Ui.rounded(g, c.x(), c.y(), c.w(), c.h(), 3, 0x20FFFFFF);
                continue;
            }
            CompoundTag q = gs.getCompound(i);
            byte m = Clues.clean(q.getByteArray("m"), 1)[0];
            flipSound(i, 0, 0.2, m);
            turning(g, c, flip(i, 0, 0.2), () -> Ui.rounded(g, c.x(), c.y(), c.w(), c.h(), 3, 0xFF3B4460), () -> chip(g, c, symbol(m) + " "
                    + GameScreen.species(q.getString("v")).getString(), color(m)));
            if (c.has(mx, my)) s.tip(Component.translatable("tcgshop.pgames.close.clue." + m, GameScreen.species(q.getString("v"))));
        }
        input.draw(g, area, mx, my, t, shake(), have && ready());
    }

    @Override
    boolean key(int key) {
        return ready() && input.key(key);
    }

    @Override
    boolean typed(char c) {
        return ready() && input.typed(c);
    }
}
