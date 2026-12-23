package dev.tcgshop.client.hud;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.progress.HudEditScreen;
import dev.tcgshop.client.progress.ProgressHud;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 2.3.0: Mod Options > HUD: the detailed HUD settings, one row per element with every value editable: shown / hidden,
 * size (50-200 %), opacity (0-100 %), background opacity, anchor (9 points) and the X / Y offset, plus reset, "move on
 * screen" (the layout editor with that element selected), "hide all", reset all and the layout editor. Shift + click
 * takes bigger steps. Buttons are {@link Ui} buttons, so the controller cursor snaps to them. Changes apply at once and
 * are saved when the screen closes.
 */
public class HudLayoutScreen extends Screen {
    private static final int BH = 14, GAP = 4, ROW_GAP = 4, MAX_W = 460;
    private static final int ACCENT = 0xFF2F6FB0, ACCENT_OK = 0xFF2E8B57, ACCENT_WARN = 0xFFB0303A;

    @Nullable
    private final Screen parent;
    private final HudUi ui = new HudUi();
    private double scroll;
    private int listTop, listBottom, contentH;

    public HudLayoutScreen(@Nullable Screen parent) {
        super(Component.translatable("tcgshop.hud.list.title"));
        this.parent = parent;
    }

    private int rw() {
        return Math.min(MAX_W, width - 16);
    }

    private static int rowH(HudElements.Element el) {
        return el.movable() ? 68 : 48;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && ui.click(mx, my)) return true;
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = clampScroll(scroll - sy * 24);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_PAGE_DOWN || key == GLFW.GLFW_KEY_DOWN) {
            scroll = clampScroll(scroll + (key == GLFW.GLFW_KEY_DOWN ? 24 : listBottom - listTop - 20));
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_UP) {
            scroll = clampScroll(scroll - (key == GLFW.GLFW_KEY_UP ? 24 : listBottom - listTop - 20));
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private double clampScroll(double s) {
        return Math.max(0, Math.min(s, Math.max(0, contentH - (listBottom - listTop))));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        ui.clear();
        super.render(g, mx, my, delta);
        int rw = rw(), x0 = width / 2 - rw / 2, cx = width / 2;
        int y = 8;
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), cx, y, 0xFFFFD34D);
        y += 11;
        small(g, Component.translatable("tcgshop.hud.list.help"), cx, y, rw, 0xFF9AA0B4);
        y += 10;

        // global row
        HudConfig cfg = HudConfig.get();
        int qw = (rw - 3 * GAP) / 4;
        ui.chip(g, x0, y, qw, BH + 2, Component.translatable("tcgshop.hud.btn.hide_all", HudUi.onOff(cfg.hideAll)), cfg.hideAll, mx, my, ACCENT_WARN,
                () -> {
                    cfg.hideAll = !cfg.hideAll;
                    ProgressHud.invalidate();
                });
        ui.button(g, x0 + qw + GAP, y, qw, BH + 2, Component.translatable("tcgshop.hud.btn.editor"), mx, my, true, ACCENT, () -> openEditor(HudElements.OBJECTIVES));
        ui.button(g, x0 + 2 * (qw + GAP), y, qw, BH + 2, Component.translatable("tcgshop.hud.btn.reset_all"), mx, my, true, ACCENT_WARN, HudEdit::resetAll);
        ui.button(g, x0 + 3 * (qw + GAP), y, qw, BH + 2, CommonComponents.GUI_DONE, mx, my, true, ACCENT_OK, this::onClose);
        y += BH + 2 + 6;

        // the list
        listTop = y;
        listBottom = height - 6;
        contentH = 0;
        for (HudElements.Element el : HudElements.ALL) contentH += rowH(el) + ROW_GAP;
        scroll = clampScroll(scroll);
        g.enableScissor(x0 - 2, listTop, x0 + rw + 2, listBottom);
        ui.clip(listTop, listBottom);
        int ry = listTop - (int) Math.round(scroll);
        for (HudElements.Element el : HudElements.ALL) {
            int rh = rowH(el);
            if (ry + rh >= listTop && ry <= listBottom) row(g, el, x0, ry, rw, rh, mx, my);
            ry += rh + ROW_GAP;
        }
        ui.noClip();
        g.disableScissor();
        // scroll bar
        int view = listBottom - listTop;
        if (contentH > view) {
            int bh = Math.max(16, view * view / contentH);
            int by = listTop + (int) Math.round((view - bh) * (scroll / (contentH - view)));
            g.fill(x0 + rw + 4, listTop, x0 + rw + 6, listBottom, 0x33FFFFFF);
            g.fill(x0 + rw + 4, by, x0 + rw + 6, by + bh, 0xAAFFD34D);
        }
    }

    private void row(GuiGraphics g, HudElements.Element el, int x, int y, int w, int h, int mx, int my) {
        String id = el.id();
        HudConfig.Entry e = HudConfig.entry(id);
        boolean on = Hud.switchOn(id);
        Ui.rounded(g, x, y, w, h, 6, 0xC0161925);
        Ui.roundedOutline(g, x, y, w, h, 6, dev.tcgshop.client.screen.Draw.withAlpha(el.accent(), on ? 0.7f : 0.3f));
        g.fill(x + 1, y + 6, x + 3, y + h - 6, el.accent());

        // line 1: name, shown switch, move, reset
        int resetW = 48, moveW = el.movable() ? 58 : 0, chipW = 64;
        int right = x + w - 6;
        ui.button(g, right - resetW, y + 4, resetW, BH, Component.translatable("tcgshop.hud.btn.reset"), mx, my, true, ACCENT, () -> HudEdit.reset(id));
        if (el.movable())
            ui.button(g, right - resetW - GAP - moveW, y + 4, moveW, BH, Component.translatable("tcgshop.hud.btn.move"), mx, my, true, ACCENT,
                    () -> openEditor(id));
        int chipX = right - resetW - GAP - (moveW > 0 ? moveW + GAP : 0) - chipW;
        ui.chip(g, chipX, y + 4, chipW, BH, Component.translatable(on ? "tcgshop.hud.list.shown" : "tcgshop.hud.list.hidden"), on, mx, my,
                on ? ACCENT_OK : ACCENT_WARN, () -> HudEdit.toggle(id));
        g.drawString(font, Ui.ellipsis(Component.translatable(el.nameKey()).getString(), chipX - x - 14), x + 8, y + 7,
                on ? el.accent() : 0xFF8A8FA0, true);
        smallLeft(g, Component.translatable(el.tipKey()), x + 8, y + 20, w - 16, 0xFF9AA0B4);

        // line 2: size, opacity, background
        int sw = (w - 16 - 2 * GAP) / 3, ly = y + 30;
        boolean big = hasShiftDown();
        stepper(g, x + 8, ly, sw, "size", HudUi.pct(e.scale), true, mx, my,
                () -> HudEdit.scale(id, -(big ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP)),
                () -> HudEdit.scale(id, big ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP));
        stepper(g, x + 8 + sw + GAP, ly, sw, "opacity", e.opacity + "%", true, mx, my,
                () -> HudEdit.opacity(id, -(big ? HudEdit.PCT_BIG : HudEdit.PCT_STEP)),
                () -> HudEdit.opacity(id, big ? HudEdit.PCT_BIG : HudEdit.PCT_STEP));
        if (e.background >= 0)
            stepper(g, x + 8 + 2 * (sw + GAP), ly, sw, "bg", e.background + "%", true, mx, my,
                    () -> HudEdit.background(id, -(big ? HudEdit.PCT_BIG : HudEdit.PCT_STEP)),
                    () -> HudEdit.background(id, big ? HudEdit.PCT_BIG : HudEdit.PCT_STEP));
        if (!el.movable()) return;

        // line 3: anchor, X, Y
        ly += BH + 6;
        int step = big ? HudEdit.OFF_BIG : 1;
        stepper(g, x + 8, ly, sw, "anchor", HudUi.anchorName(e.anchor).getString(), true, mx, my,
                () -> HudEdit.anchor(id, -1), () -> HudEdit.anchor(id, 1));
        stepper(g, x + 8 + sw + GAP, ly, sw, "x", String.valueOf(e.offX), true, mx, my,
                () -> HudEdit.offset(id, -step, 0), () -> HudEdit.offset(id, step, 0));
        stepper(g, x + 8 + 2 * (sw + GAP), ly, sw, "y", String.valueOf(e.offY), true, mx, my,
                () -> HudEdit.offset(id, 0, -step), () -> HudEdit.offset(id, 0, step));
    }

    /** "Label [-] value [+]" in a box {@code w} wide. */
    private void stepper(GuiGraphics g, int x, int y, int w, String key, String value, boolean enabled, int mx, int my, Runnable minus, Runnable plus) {
        Component label = Component.translatable("tcgshop.hud.list." + key);
        int lw = Math.min(font.width(label) + 4, w / 3);
        Ui.text(g, label, x, y, lw, BH, 0xFFC8CCDA, false);
        int bx = x + lw, bw = 16, vw = w - lw - 2 * bw - 4;
        ui.button(g, bx, y, bw, BH, Component.literal("\u2212"), mx, my, enabled, ACCENT, minus);
        Ui.rounded(g, bx + bw + 2, y, vw, BH, 4, 0xFF0E1019);
        Ui.text(g, Component.literal(value), bx + bw + 2, y, vw, BH, 0xFFFFFFFF, false);
        ui.button(g, bx + bw + 4 + vw, y, bw, BH, Component.literal("+"), mx, my, enabled, ACCENT, plus);
    }

    private void small(GuiGraphics g, Component c, int cx, int y, int maxW, int color) {
        var pose = g.pose();
        pose.pushPose();
        float s = Math.min(0.75f, maxW / (float) Math.max(1, font.width(c)));
        pose.translate(cx, y, 0);
        pose.scale(s, s, 1f);
        g.drawCenteredString(font, c, 0, 0, color);
        pose.popPose();
    }

    private void smallLeft(GuiGraphics g, Component c, int x, int y, int maxW, int color) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(0.75f, 0.75f, 1f);
        g.drawString(font, Ui.ellipsis(c.getString(), (int) (maxW / 0.75f)), 0, 0, color, false);
        pose.popPose();
    }

    // ------------------------------------------------------------------ navigation

    private void openEditor(String id) {
        HudConfig.save();
        if (minecraft != null) minecraft.setScreen(new HudEditScreen(this, id));
    }

    @Override
    public void onClose() {
        HudConfig.save();
        dev.tcgshop.client.ClientSettings.save();
        ProgressHud.invalidate();
        if (parent instanceof HudEditScreen ed) ed.rebase();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
