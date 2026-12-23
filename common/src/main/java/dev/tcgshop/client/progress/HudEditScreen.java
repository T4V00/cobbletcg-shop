package dev.tcgshop.client.progress;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.hud.Hud;
import dev.tcgshop.client.hud.HudConfig;
import dev.tcgshop.client.hud.HudEdit;
import dev.tcgshop.client.hud.HudElements;
import dev.tcgshop.client.hud.HudLayoutScreen;
import dev.tcgshop.client.hud.HudMath;
import dev.tcgshop.client.hud.HudUi;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 2.2.1: "Move objectives HUD". 2.3.0: the shared HUD layout editor: every movable HUD element of the mod (objectives,
 * Manager Goggles panel, call banner, partner reactions, photo-walk portrait, toasts) shows as a live placeholder where
 * it is drawn. Click one to select it and drag it anywhere (it snaps onto the edges, the 4 px margin and the center
 * lines; hold Ctrl to place it freely), mouse wheel or +/- changes its size, PgUp/PgDn its opacity, Home/End its
 * background, H (or right click) hides / shows it, arrows nudge it 1 px (Shift: 10), Tab picks the next one, T hides
 * the toolbar. The toolbar has the same actions as buttons (controller friendly), plus reset, reset all, snapping, grid,
 * "hide all" and the detailed list. Positions are stored as one of 9 anchors + an offset, so they stay put when the window
 * or GUI scale changes. Done saves; Esc / Cancel restores what was there before.
 */
public class HudEditScreen extends Screen {
    private static final int TB_W = 392, BH = 16, GAP = 4, PAD = 6;
    private static final int ACCENT = 0xFF2F6FB0, ACCENT_OK = 0xFF2E8B57, ACCENT_WARN = 0xFFB0303A;

    @Nullable
    private final Screen parent;
    private Map<String, HudConfig.Entry> snapshot;
    private boolean oHideAll;
    private final List<HudElements.Element> els = HudElements.movable();
    private final HudUi ui = new HudUi();
    private int sel;
    private boolean dragging, toolbar = true;
    private int grabX, grabY;
    private int tbX, tbY, tbW, tbH;

    public HudEditScreen(@Nullable Screen parent) {
        this(parent, HudElements.OBJECTIVES);
    }

    /** 2.3.0: opens with one element selected. */
    public HudEditScreen(@Nullable Screen parent, String select) {
        super(Component.translatable("tcgshop.hud.editor.title"));
        this.parent = parent;
        snapshot = HudConfig.snapshot();
        oHideAll = HudConfig.get().hideAll;
        for (int i = 0; i < els.size(); i++) if (els.get(i).id().equals(select)) sel = i;
    }

    /** The detailed list saved its changes: Cancel goes back to them from now on. */
    public void rebase() {
        snapshot = HudConfig.snapshot();
        oHideAll = HudConfig.get().hideAll;
    }

    private HudElements.Element selected() {
        return els.get(Math.floorMod(sel, els.size()));
    }

    // ------------------------------------------------------------------ geometry (GUI px)

    /** {x, y, w, h} on screen (scaled) of an element. */
    private int[] rect(HudElements.Element el) {
        int[] n = el.sizeOn(width, height);
        String id = el.id();
        double s = Hud.scale(id);
        return new int[]{Hud.x(id, n[0], width), Hud.y(id, n[1], height), Hud.scaled(n[0], s), Hud.scaled(n[1], s), n[0], n[1]};
    }

    private int hit(double mx, double my) {
        // the selected one first (it is drawn on top), then the others top-most first
        int[] r = rect(selected());
        if (Ui.in(mx, my, r[0], r[1], r[2], r[3])) return Math.floorMod(sel, els.size());
        for (int i = els.size() - 1; i >= 0; i--) {
            r = rect(els.get(i));
            if (Ui.in(mx, my, r[0], r[1], r[2], r[3])) return i;
        }
        return -1;
    }

    /** Places the selected element's top-left at (x, y) and stores it as anchor + offset. */
    private void place(int x, int y, boolean snap) {
        HudElements.Element el = selected();
        int[] r = rect(el);
        if (snap) {
            x = HudMath.snap(x, r[2], width);
            y = HudMath.snap(y, r[3], height);
        }
        int[] a = HudMath.toAnchor(x, y, r[2], r[3], width, height);
        HudConfig.Entry e = HudConfig.entry(el.id());
        e.anchor = a[0];
        e.offX = a[1];
        e.offY = a[2];
        HudEdit.changed(el.id());
    }

    private void nudge(int dx, int dy) {
        int[] r = rect(selected());
        place(r[0] + dx, r[1] + dy, false);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && ui.click(mx, my)) return true;
        int i = hit(mx, my);
        if (i >= 0) {
            sel = i;
            if (button == 0) {
                int[] r = rect(selected());
                grabX = (int) Math.floor(mx) - r[0];
                grabY = (int) Math.floor(my) - r[1];
                dragging = true;
                setFocused(null);
            } else if (button == 1) HudEdit.toggle(selected().id());
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) {
            place((int) Math.floor(mx) - grabX, (int) Math.floor(my) - grabY, HudConfig.get().snap && !hasControlDown());
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging && button == 0) {
            dragging = false;
            HudEdit.changed(selected().id());
            return true;
        }
        return super.mouseReleased(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (sy == 0) return false;
        int i = hit(mx, my);
        if (i >= 0) sel = i;
        HudEdit.scale(selected().id(), Math.signum(sy) * (hasShiftDown() ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean shift = (mods & GLFW.GLFW_MOD_SHIFT) != 0;
        int step = shift ? HudEdit.OFF_BIG : 1, pct = shift ? HudEdit.PCT_BIG : HudEdit.PCT_STEP;
        double sc = shift ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP;
        String id = selected().id();
        switch (key) {
            case GLFW.GLFW_KEY_LEFT -> nudge(-step, 0);
            case GLFW.GLFW_KEY_RIGHT -> nudge(step, 0);
            case GLFW.GLFW_KEY_UP -> nudge(0, -step);
            case GLFW.GLFW_KEY_DOWN -> nudge(0, step);
            case GLFW.GLFW_KEY_EQUAL, GLFW.GLFW_KEY_KP_ADD -> HudEdit.scale(id, sc);
            case GLFW.GLFW_KEY_MINUS, GLFW.GLFW_KEY_KP_SUBTRACT -> HudEdit.scale(id, -sc);
            case GLFW.GLFW_KEY_PAGE_UP -> HudEdit.opacity(id, pct);
            case GLFW.GLFW_KEY_PAGE_DOWN -> HudEdit.opacity(id, -pct);
            case GLFW.GLFW_KEY_HOME -> HudEdit.background(id, pct);
            case GLFW.GLFW_KEY_END -> HudEdit.background(id, -pct);
            case GLFW.GLFW_KEY_H -> HudEdit.toggle(id);
            case GLFW.GLFW_KEY_R -> HudEdit.reset(id);
            case GLFW.GLFW_KEY_TAB -> sel = Math.floorMod(sel + (shift ? -1 : 1), els.size());
            case GLFW.GLFW_KEY_T -> toolbar = !toolbar;
            case GLFW.GLFW_KEY_G -> HudConfig.get().grid = !HudConfig.get().grid;
            case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> done();
            default -> {
                return super.keyPressed(key, scan, mods);
            }
        }
        return true;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float delta) {
        if (minecraft != null && minecraft.level != null) g.fill(0, 0, width, height, 0x38000000); // the world stays visible
        else super.renderBackground(g, mouseX, mouseY, delta);
        HudConfig cfg = HudConfig.get();
        if (cfg.grid) { // thirds: the areas that pick the anchor
            for (int i = 1; i < 3; i++) {
                g.fill(width * i / 3, 0, width * i / 3 + 1, height, 0x18FFFFFF);
                g.fill(0, height * i / 3, width, height * i / 3 + 1, 0x18FFFFFF);
            }
        }
        int si = Math.floorMod(sel, els.size());
        if (dragging) guides(g, rect(selected()));
        for (int i = 0; i < els.size(); i++) if (i != si) element(g, els.get(i), false, mouseX, mouseY);
        element(g, els.get(si), true, mouseX, mouseY); // the selected one on top
    }

    private void element(GuiGraphics g, HudElements.Element el, boolean isSel, int mx, int my) {
        String id = el.id();
        int[] r = rect(el);
        boolean shown = Hud.shown(id);
        float a = shown ? Math.max(0.25f, Hud.opacity(id)) : 0.3f;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(r[0], r[1], 0);
        float s = Hud.scale(id);
        if (s != 1f) pose.scale(s, s, 1f);
        Hud.alpha(g, a);
        HudEdit.preview(g, el, r[4], r[5], width, height);
        Hud.alpha(g, 1f);
        pose.popPose();
        boolean hover = Ui.in(mx, my, r[0], r[1], r[2], r[3]);
        int oc = isSel ? 0xFFFFD34D : hover ? 0xCCFFFFFF : shown ? 0x66FFFFFF : 0x99FF6060;
        Ui.outline(g, r[0] - 1, r[1] - 1, r[2] + 2, r[3] + 2, oc);
        if (isSel) Ui.outline(g, r[0] - 2, r[1] - 2, r[2] + 4, r[3] + 4, 0x55FFD34D);
        // name tag above (or below when there is no room)
        Component name = Component.translatable(el.nameKey());
        if (!shown) name = name.copy().append(" \u00B7 ").append(Component.translatable("tcgshop.hud.editor.hidden"));
        String tag = Ui.ellipsis(name.getString(), Math.max(40, r[2]));
        int ty = r[1] >= 11 ? r[1] - 10 : Math.min(height - 9, r[1] + r[3] + 2);
        int tw = font.width(tag);
        g.fill(r[0] - 1, ty - 1, r[0] + tw + 2, ty + 9, isSel ? 0xCC2A2410 : 0x99101018);
        g.drawString(font, tag, r[0] + 1, ty, isSel ? 0xFFFFD34D : shown ? 0xFFE0E0E8 : 0xFFFF8080, false);
        // a controller target (hold A to drag it)
        dev.tcgshop.client.gamepad.Hotspots.add(g, r[0], r[1], r[2], r[3]);
    }

    /** Snap guides: the margin and center lines, bright while the dragged element sits on one. */
    private void guides(GuiGraphics g, int[] r) {
        int m = HudMath.MARGIN;
        vLine(g, m, r[0] == m);
        vLine(g, width - m - 1, r[0] + r[2] == width - m);
        vLine(g, width / 2, Math.abs(r[0] + r[2] / 2 - width / 2) <= 1);
        hLine(g, m, r[1] == m);
        hLine(g, height - m - 1, r[1] + r[3] == height - m);
        hLine(g, height / 2, Math.abs(r[1] + r[3] / 2 - height / 2) <= 1);
    }

    private void vLine(GuiGraphics g, int x, boolean on) {
        g.fill(x, 0, x + 1, height, on ? 0xAAFFD34D : 0x22FFFFFF);
    }

    private void hLine(GuiGraphics g, int y, boolean on) {
        g.fill(0, y, width, y + 1, on ? 0xAAFFD34D : 0x22FFFFFF);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float delta) {
        ui.clear();
        super.render(g, mouseX, mouseY, delta);
        if (toolbar) toolbar(g, mouseX, mouseY);
        else {
            Component show = Component.translatable("tcgshop.hud.btn.toolbar_show");
            int w = Ui.chipWidth(show) + 8;
            ui.button(g, width / 2 - w / 2, height - BH - 4, w, BH, show, mouseX, mouseY, true, ACCENT, () -> toolbar = true);
        }
    }

    private void toolbar(GuiGraphics g, int mx, int my) {
        tbW = Math.min(TB_W, width - 8);
        tbH = PAD + 11 + 11 + 4 * (BH + GAP) + 10 + PAD;
        tbX = width / 2 - tbW / 2;
        // centered, unless it would cover the selected element: then top or bottom, whichever is free
        int[] r = rect(selected());
        int[] ys = {height / 2 - tbH / 2, 4, height - tbH - 4};
        tbY = ys[0];
        for (int y : ys) {
            if (!overlaps(r, tbX, y, tbW, tbH)) {
                tbY = y;
                break;
            }
        }
        g.pose().pushPose();
        g.pose().translate(0, 0, 300);
        Ui.rounded(g, tbX + 1, tbY + 2, tbW, tbH, 8, 0x66000000);
        Ui.roundedGradient(g, tbX, tbY, tbW, tbH, 8, 0xEE1A1F2E, 0xEE0E111A);
        Ui.roundedOutline(g, tbX, tbY, tbW, tbH, 8, 0x88FFD34D);
        HudElements.Element el = selected();
        String id = el.id();
        HudConfig.Entry e = HudConfig.entry(id);
        int cx = tbX + tbW / 2, y = tbY + PAD;
        g.drawCenteredString(font, title.copy().withStyle(ChatFormatting.BOLD), cx, y, 0xFFFFD34D);
        y += 11;
        Component info = Component.translatable("tcgshop.hud.editor.info", HudUi.anchorName(e.anchor), e.offX, e.offY,
                HudUi.pct(e.scale), e.opacity + "%", e.background < 0 ? "-" : e.background + "%");
        g.drawCenteredString(font, Ui.ellipsis(info.getString(), tbW - 8), cx, y, 0xFFC8CCDA);
        y += 11;
        int x0 = tbX + PAD, inner = tbW - 2 * PAD;

        // row 1: previous / selected element / next, show-hide
        int arrow = 20, sw = 70;
        int nameW = inner - 2 * arrow - sw - 3 * GAP;
        ui.button(g, x0, y, arrow, BH, Component.literal("\u25C0"), mx, my, true, ACCENT, () -> sel = Math.floorMod(sel - 1, els.size()));
        ui.chip(g, x0 + arrow + GAP, y, nameW, BH, Component.translatable(el.nameKey()), true, mx, my, el.accent(), () -> {});
        ui.button(g, x0 + arrow + GAP * 2 + nameW, y, arrow, BH, Component.literal("\u25B6"), mx, my, true, ACCENT,
                () -> sel = Math.floorMod(sel + 1, els.size()));
        boolean on = Hud.switchOn(id);
        ui.button(g, x0 + inner - sw, y, sw, BH, Component.translatable(on ? "tcgshop.hud.btn.hide" : "tcgshop.hud.btn.show"), mx, my, true,
                on ? ACCENT_WARN : ACCENT_OK, () -> HudEdit.toggle(id));
        y += BH + GAP;

        // row 2: size, opacity, background
        int bw = (inner - 5 * GAP) / 6;
        String[] keys = {"size_down", "size_up", "opacity_down", "opacity_up", "bg_down", "bg_up"};
        Runnable[] acts = {
                () -> HudEdit.scale(id, -(hasShiftDown() ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP)),
                () -> HudEdit.scale(id, hasShiftDown() ? HudEdit.SCALE_BIG : HudEdit.SCALE_STEP),
                () -> HudEdit.opacity(id, -(hasShiftDown() ? HudEdit.PCT_BIG : HudEdit.PCT_STEP)),
                () -> HudEdit.opacity(id, hasShiftDown() ? HudEdit.PCT_BIG : HudEdit.PCT_STEP),
                () -> HudEdit.background(id, -(hasShiftDown() ? HudEdit.PCT_BIG : HudEdit.PCT_STEP)),
                () -> HudEdit.background(id, hasShiftDown() ? HudEdit.PCT_BIG : HudEdit.PCT_STEP)};
        for (int i = 0; i < 6; i++) {
            boolean enabled = i < 4 || e.background >= 0;
            ui.button(g, x0 + i * (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn." + keys[i]), mx, my, enabled, ACCENT, acts[i]);
        }
        y += BH + GAP;

        // row 3: anchor, reset, reset all, snapping, grid, hide all
        HudConfig cfg = HudConfig.get();
        ui.button(g, x0, y, bw, BH, Component.translatable("tcgshop.hud.btn.anchor"), mx, my, true, ACCENT,
                () -> HudEdit.anchor(id, hasShiftDown() ? -1 : 1));
        ui.button(g, x0 + (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn.reset"), mx, my, true, ACCENT, () -> HudEdit.reset(id));
        ui.button(g, x0 + 2 * (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn.reset_all"), mx, my, true, ACCENT_WARN, HudEdit::resetAll);
        ui.chip(g, x0 + 3 * (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn.snap", HudUi.onOff(cfg.snap)), cfg.snap, mx, my, ACCENT,
                () -> cfg.snap = !cfg.snap);
        ui.chip(g, x0 + 4 * (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn.grid", HudUi.onOff(cfg.grid)), cfg.grid, mx, my, ACCENT,
                () -> cfg.grid = !cfg.grid);
        ui.chip(g, x0 + 5 * (bw + GAP), y, bw, BH, Component.translatable("tcgshop.hud.btn.hide_all", HudUi.onOff(cfg.hideAll)), cfg.hideAll, mx, my,
                ACCENT_WARN, () -> {
                    cfg.hideAll = !cfg.hideAll;
                    ProgressHud.invalidate();
                });
        y += BH + GAP;

        // row 4: detailed list, hide toolbar, cancel, done
        int qw = (inner - 3 * GAP) / 4;
        ui.button(g, x0, y, qw, BH, Component.translatable("tcgshop.hud.btn.details"), mx, my, true, ACCENT, () -> {
            if (minecraft != null) minecraft.setScreen(new HudLayoutScreen(this));
        });
        ui.button(g, x0 + qw + GAP, y, qw, BH, Component.translatable("tcgshop.hud.btn.toolbar_hide"), mx, my, true, ACCENT, () -> toolbar = false);
        ui.button(g, x0 + 2 * (qw + GAP), y, qw, BH, CommonComponents.GUI_CANCEL, mx, my, true, ACCENT_WARN, this::onClose);
        ui.button(g, x0 + 3 * (qw + GAP), y, qw, BH, CommonComponents.GUI_DONE, mx, my, true, ACCENT_OK, this::done);
        y += BH + GAP;

        Component help = Component.translatable(cfg.hideAll ? "tcgshop.hud.editor.all_hidden" : "tcgshop.hud.editor.help");
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, y + 1, 0);
        float hs = Math.min(0.75f, (tbW - 8) / (float) Math.max(1, font.width(help)));
        pose.scale(hs, hs, 1f);
        g.drawCenteredString(font, help, 0, 0, cfg.hideAll ? 0xFFFF8080 : 0xFF9AA0B4);
        pose.popPose();
        g.pose().popPose();
    }

    private static boolean overlaps(int[] r, int x, int y, int w, int h) {
        return r[0] < x + w && r[0] + r[2] > x && r[1] < y + h && r[1] + r[3] > y;
    }

    // ------------------------------------------------------------------ close

    private void done() {
        HudConfig.save();
        ProgressHud.invalidate();
        if (minecraft != null) minecraft.setScreen(parent);
    }

    @Override
    public void onClose() { // Esc / Cancel: back to what was there before
        HudConfig.restore(snapshot, oHideAll);
        ProgressHud.invalidate();
        if (minecraft != null) minecraft.setScreen(parent);
    }
}
