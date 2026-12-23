package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.games.Daily;
import dev.tcgshop.partners.games.GameData;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/** 2.4.0 (partner games): choose one of the four puzzles to play without a reward. */
final class PracticeScreen extends GameScreen {
    private static final String[] SIGNS = {"?", "\u25CE", "\u25B2\u25BC", "ABC"};
    private static final int[] COLORS = {0xFF7A5BC7, 0xFF2F8FA8, 0xFFC0762B, 0xFF2F9E5B};

    PracticeScreen(@Nullable Screen back) {
        super(back, Component.translatable("tcgshop.pgames.practice"));
        banter(GameData.START);
    }

    @Override
    void state(String a, CompoundTag t) {}

    private boolean can(int i) {
        return PartnerGamesClient.practiceOn() && (!Daily.KINDS.get(i).equals(Daily.CLOSE) || PartnerGamesClient.art());
    }

    private void start(int i) {
        if (i >= 0 && i < Daily.KINDS.size() && can(i)) minecraft.setScreen(new PuzzleScreen(this, true, Daily.KINDS.get(i)));
    }

    @Override
    void game(GuiGraphics g, int mx, int my, double t) {
        Rect area = frame.game();
        if (!PartnerGamesClient.practiceOn()) {
            notice(g, Component.translatable(PartnerGamesClient.available() ? "tcgshop.pgames.practice.off" : "tcgshop.pgames.no_partner"));
            return;
        }
        line(g, Component.translatable("tcgshop.pgames.practice.pick"), area.x(), area.y() + 1, area.w(), SOFT);
        for (int i = 0; i < Daily.KINDS.size(); i++) {
            Rect r = GamesLayout.tile(area, i);
            boolean on = can(i), hover = on && r.has(mx, my);
            int c = on ? COLORS[i] : 0xFF3A3F50;
            Ui.roundedGradient(g, r.x(), r.y() - (hover ? 1 : 0), r.w(), r.h(), 6, Ui.brighten(c, hover ? 30 : 5), Ui.darken(c, 45));
            Ui.roundedOutline(g, r.x(), r.y() - (hover ? 1 : 0), r.w(), r.h(), 6, Draw.withAlpha(0xFFFFFFFF, hover ? 0.9f : 0.3f));
            Draw.scaledCentered(g, Component.literal(SIGNS[i]), r.x() + r.w() / 2f, r.y() + 7, 1.6f, 0xFFFFFFFF);
            Ui.text(g, Component.translatable("tcgshop.pgames.kind." + Daily.KINDS.get(i)), r.x() + 2, r.y() + 23, r.w() - 4, 11, 0xFFFFFFFF, true);
            wrapped(g, Component.translatable(on ? "tcgshop.pgames.desc." + Daily.KINDS.get(i) : "tcgshop.pgames.close.needs_art"),
                    new Rect(r.x() + 5, r.y() + 36, r.w() - 10, r.h() - 39), 0xFFE3E7F2, true);
            int n = i;
            if (on) hit(g, r, () -> start(n));
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key >= GLFW.GLFW_KEY_1 && key <= GLFW.GLFW_KEY_4) {
            start(key - GLFW.GLFW_KEY_1);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }
}
