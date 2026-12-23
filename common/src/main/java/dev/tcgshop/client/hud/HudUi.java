package dev.tcgshop.client.hud;

import dev.tcgshop.client.binder.Ui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0: immediate-mode buttons / chips of the HUD screens. They are drawn with {@link Ui} (so the controller cursor
 * snaps to them) and remember their rectangles of this frame; {@link #click} runs the one under the mouse. A clip band
 * (the visible part of a scrolled list) keeps hidden rows from being clicked.
 */
public final class HudUi {
    private record Btn(int x, int y, int w, int h, int clipTop, int clipBottom, Runnable run) {}

    private final List<Btn> btns = new ArrayList<>();
    private int clipTop = Integer.MIN_VALUE, clipBottom = Integer.MAX_VALUE;

    public void clear() {
        btns.clear();
        noClip();
    }

    public void clip(int top, int bottom) {
        clipTop = top;
        clipBottom = bottom;
    }

    public void noClip() {
        clipTop = Integer.MIN_VALUE;
        clipBottom = Integer.MAX_VALUE;
    }

    /** A {@link Ui#button}; returns whether the mouse is over it. */
    public boolean button(GuiGraphics g, int x, int y, int w, int h, Component label, int mx, int my, boolean enabled, int accent, Runnable run) {
        boolean hover = Ui.button(g, x, y, w, h, label, mx, my, enabled, accent) && inClip(my);
        if (enabled) btns.add(new Btn(x, y, w, h, clipTop, clipBottom, run));
        return hover;
    }

    /** A {@link Ui#chip} (on/off switch look). */
    public boolean chip(GuiGraphics g, int x, int y, int w, int h, Component label, boolean selected, int mx, int my, int accent, Runnable run) {
        boolean hover = Ui.in(mx, my, x, y, w, h) && inClip(my);
        Ui.chip(g, x, y, w, h, label, selected, hover, accent, 0);
        btns.add(new Btn(x, y, w, h, clipTop, clipBottom, run));
        return hover;
    }

    private boolean inClip(double my) {
        return my >= clipTop && my < clipBottom;
    }

    /** Runs the button under (mx, my) (the last drawn wins); true when one was hit. */
    public boolean click(double mx, double my) {
        for (int i = btns.size() - 1; i >= 0; i--) {
            Btn b = btns.get(i);
            if (my < b.clipTop() || my >= b.clipBottom()) continue;
            if (Ui.in(mx, my, b.x(), b.y(), b.w(), b.h())) {
                Minecraft mc = Minecraft.getInstance();
                mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1f));
                b.run().run();
                return true;
            }
        }
        return false;
    }

    /** "On" / "Off". */
    public static Component onOff(boolean on) {
        return Component.translatable(on ? "tcgshop.hud.on" : "tcgshop.hud.off");
    }

    public static Component anchorName(int anchor) {
        return Component.translatable("tcgshop.hud.anchor." + Math.floorMod(anchor, HudMath.ANCHORS));
    }

    public static String pct(double v) {
        return Math.round(v * 100) + "%";
    }
}
