package dev.tcgshop.client.partners.games;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.client.art.CardArt;
import dev.masterball.api.client.images.ImageSources;
import dev.masterball.api.client.images.OfficialArt;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.games.Clues;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** 2.4.0 (partner games): the playing part of one puzzle kind inside {@link PuzzleScreen}. It only shows what the server sent. */
abstract class Board {
    protected final PuzzleScreen s;
    protected CompoundTag round = new CompoundTag();
    /** Rows (or cards) before this one are already shown; the row at this index is being revealed since revealAt. */
    protected int revealing = Integer.MAX_VALUE;
    protected double revealAt = -100;
    private double shakeAt = -100;

    Board(PuzzleScreen s) {
        this.s = s;
    }

    /** New state after a counted guess (fresh = the guess is to be animated) or the first one. */
    void update(CompoundTag r, boolean fresh) {
        round = r;
        revealing = fresh ? guesses().size() - 1 : Integer.MAX_VALUE;
        revealAt = GameScreen.now();
        if (fresh) counted();
    }

    /** The guess was accepted: clear what was typed. */
    void counted() {}

    /** The guess was refused (unknown name, repeated): shake it. */
    void refused() {
        shakeAt = GameScreen.now();
    }

    int shake() {
        double age = GameScreen.now() - shakeAt;
        return age > 0.4 ? 0 : (int) Math.round(Math.sin(age * 50) * 4 * (1 - age / 0.4));
    }

    ListTag guesses() {
        return round.getList("gs", Tag.TAG_COMPOUND);
    }

    boolean over() {
        return round.getInt("st") != 0;
    }

    /** Can the player act: the round is open, nothing is being revealed and no answer is on its way. */
    boolean ready() {
        return !over() && settled() && !s.waiting();
    }

    boolean settled() {
        return GameScreen.now() - revealAt >= duration() || revealing == Integer.MAX_VALUE;
    }

    /** Seconds the reveal of a guess lasts. */
    abstract double duration();

    abstract void draw(GuiGraphics g, Rect area, int mx, int my, double t);

    boolean key(int key) {
        return false;
    }

    boolean typed(char c) {
        return false;
    }

    /** A tick sound while cells flip, louder and higher for matches. */
    void flipSound(int row, int cell, double each, byte mark) {
        if (row != revealing || cell <= sounded || GameScreen.now() - revealAt < cell * each + each / 2) return;
        sounded = cell;
        s.play(dev.tcgshop.TcgSounds.CARD_FLIP, mark == Clues.MATCH ? 1.5f : mark == Clues.PARTIAL ? 1.2f : 0.9f, 0.45f);
    }

    protected int sounded = -1;

    /** How far cell number i of the row has turned: 0 = still covered, 1 = open. */
    float flip(int row, int i, double each) {
        if (row < revealing) return 1;
        return (float) Math.max(0, Math.min(1, (GameScreen.now() - revealAt - i * each) / 0.28));
    }

    static int color(byte mark) {
        return switch (mark) {
            case Clues.MATCH -> GameScreen.GOOD;
            case Clues.PARTIAL -> GameScreen.NEAR;
            default -> GameScreen.BAD;
        };
    }

    /** The shape that repeats what the colour says. */
    static String symbol(byte mark) {
        return switch (mark) {
            case Clues.MATCH -> "\u2714";
            case Clues.PARTIAL -> "\u25C6";
            case Clues.HIGHER -> "\u25B2";
            case Clues.LOWER -> "\u25BC";
            default -> "\u2716";
        };
    }

    /** Draws a turning cell: covered for the first half, then its face. */
    static void turning(GuiGraphics g, Rect r, float p, Runnable covered, Runnable open) {
        if (p >= 1) {
            open.run();
            return;
        }
        var m = g.pose();
        m.pushPose();
        float cy = r.y() + r.h() / 2f;
        m.translate(0, cy, 0);
        m.scale(1, Math.max(0.04f, Math.abs((float) Math.cos(Math.PI * p))), 1);
        m.translate(0, -cy, 0);
        (p < 0.5f ? covered : open).run();
        m.popPose();
    }

    // ------------------------------------------------------------------ card pictures

    /** Asks for the download of the official picture if the player allowed it. */
    static void requestArt(ResourceLocation card) {
        try {
            OfficialArt.request(OfficialArt.Kind.CARD, CardInfo.setId(card), CardInfo.cardId(card));
        } catch (Throwable ignored) {
            // art engine unavailable
        }
    }

    /** The real picture of the card can be drawn now (a generated face does not count). */
    static boolean pictured(ResourceLocation card) {
        try {
            String set = CardInfo.setId(card), leaf = CardInfo.cardId(card);
            return !CardArt.original() && (OfficialArt.has(OfficialArt.Kind.CARD, set, leaf) || ImageSources.has("cards", set + "/" + leaf + ".png"));
        } catch (Throwable t) {
            return false;
        }
    }

    /** The picture may still arrive. */
    static boolean downloadable(ResourceLocation card) {
        try {
            return !CardArt.original() && OfficialArt.enabledFor(CardInfo.setId(card)) && !OfficialArt.offline();
        } catch (Throwable t) {
            return false;
        }
    }

    static void face(GuiGraphics g, ResourceLocation card, Rect r) {
        Item it = CardInfo.item(card);
        Draw.cardFace(g, CardInfo.texture(card), it == null ? ItemStack.EMPTY : new ItemStack(it), r.x(), r.y(), r.w(), r.h(), 1f);
    }

    /** A part of the card picture (fractions) drawn over a rectangle. */
    static void crop(GuiGraphics g, ResourceLocation card, float[] w, Rect r) {
        final int unit = 10_000;
        g.flush();
        RenderSystem.enableBlend();
        g.blit(CardInfo.texture(card), r.x(), r.y(), r.w(), r.h(), w[0] * unit, w[1] * unit, Math.round(w[2] * unit), Math.round(w[3] * unit), unit, unit);
    }

    static void chip(GuiGraphics g, Rect r, String text, int color) {
        Ui.rounded(g, r.x(), r.y(), r.w(), r.h(), 3, color);
        Ui.text(g, Component.literal(text), r.x(), r.y(), r.w(), r.h(), 0xFFFFFFFF, true);
    }
}
