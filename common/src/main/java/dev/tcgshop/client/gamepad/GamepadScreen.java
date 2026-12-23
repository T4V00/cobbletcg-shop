package dev.tcgshop.client.gamepad;

import dev.tcgshop.client.binder.Ui;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 2.3.0: controller settings (Mod options -> Controller). Mode Auto / On / Off, the connected pad, look sensitivity,
 * cursor speed, deadzone, invert Y, menu snapping, then every binding: "Menus" (menu actions) and "Game" (built-in
 * actions + every KeyMapping of the game, grouped by category). Selecting a binding captures a new combo: hold the
 * button(s), release to set (the largest set held at once wins; Escape, a click or 5 s without input cancels). Built only
 * with Ui.button / Ui.chip, so the controller itself can navigate it. Lockout guards: "click" and the last "back" binding
 * cannot be cleared, and "Reset all" needs a second press to confirm.
 */
public class GamepadScreen extends Screen {
    private static final int ROW = 16, HEADER = 14, PANEL_W = 380, ACCENT = 0xFF3A6FD8, CAPTURE_MS = 5000;
    /** Top of the binding list: below the mode, status, three steppers and the toggles (see render). */
    private static final int LIST_TOP = 141;
    /** A refused change's message stays this long; the second "Reset all" press must come within CONFIRM_MS. */
    private static final long NOTICE_MS = 3500, CONFIRM_MS = 4000;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    /** A list line: a section header (id == null) or a binding (menu or game). */
    private record Line(Component label, boolean menu, @Nullable String id, boolean major) {}

    @Nullable
    private final Screen parent;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Line> lines = new ArrayList<>();
    private int px, pw, listTop, listBottom, contentH;
    private double scroll;

    /** Binding being captured (null = none); phase 0 = waiting for every button to be released, 1 = reading. */
    @Nullable
    private Line capture;
    private int capturePhase, captureBest;
    private long captureStart;
    /** 2.3.0: a short message shown in place of the status line (a refused change) until noticeUntil. */
    @Nullable
    private Component notice;
    private long noticeUntil;
    /** "Reset all" was pressed once at this time (0 = not armed): a second press within CONFIRM_MS resets. */
    private long resetArmed;

    public GamepadScreen(@Nullable Screen parent) {
        super(Component.translatable("tcgshop.gamepad.title"));
        this.parent = parent;
    }

    /** GamepadClient: while capturing, the controller does not drive the menu. */
    static boolean capturing(@Nullable Screen screen) {
        return screen instanceof GamepadScreen g && g.capture != null;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 16, PANEL_W);
        px = (width - pw) / 2;
        listTop = LIST_TOP;
        listBottom = height - 34;
        buildLines();
        clampScroll();
    }

    private void buildLines() {
        lines.clear();
        lines.add(new Line(Component.translatable("tcgshop.gamepad.section.menus"), true, null, true));
        for (String a : MenuControls.ACTIONS)
            lines.add(new Line(Component.translatable("tcgshop.gamepad.menu." + a), true, a, false));
        lines.add(new Line(Component.translatable("tcgshop.gamepad.section.game"), false, null, true));
        for (String a : GameControls.BUILTIN)
            lines.add(new Line(Component.translatable("tcgshop.gamepad.game." + a), false, a, false));
        KeyMapping[] keys = minecraft.options.keyMappings.clone();
        Arrays.sort(keys);
        String category = null;
        for (KeyMapping k : keys) {
            if (!Objects.equals(category, k.getCategory())) {
                category = k.getCategory();
                lines.add(new Line(Component.translatable(category), false, null, false));
            }
            lines.add(new Line(Component.translatable(k.getName()), false, k.getName(), false));
        }
        int h = 0;
        for (Line l : lines) h += l.id == null ? HEADER : ROW;
        contentH = h;
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH - (listBottom - listTop))));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (capture != null) {
            capture = null; // a click cancels the capture
            return true;
        }
        if (button == 0) for (Hit h : List.copyOf(hits)) {
            if (Ui.in(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        scroll -= v * ROW * 2;
        clampScroll();
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (capture != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) capture = null;
            return true;
        }
        int page = Math.max(ROW, listBottom - listTop - ROW);
        if (key == GLFW.GLFW_KEY_PAGE_UP) {
            scroll -= page;
            clampScroll();
            return true;
        }
        if (key == GLFW.GLFW_KEY_PAGE_DOWN) {
            scroll += page;
            clampScroll();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        GamepadConfig.save();
        minecraft.setScreen(parent);
    }

    // ------------------------------------------------------------------ capture

    private void startCapture(Line line) {
        capture = line;
        capturePhase = 0;
        captureBest = 0;
        captureStart = Util.getMillis();
    }

    /** A capture can only start with the support on and a pad connected (otherwise no button could ever be read). */
    private static boolean canCapture(GamepadConfig cfg) {
        return cfg.enabled() && GamepadInput.connected();
    }

    /** Runs every frame: reads the raw buttons (the controller does not drive the menu meanwhile). */
    private void tickCapture() {
        if (capture == null) return;
        if (!canCapture(GamepadConfig.get())) { // support turned off / pad gone: nothing to read
            capture = null;
            return;
        }
        int held = GamepadInput.held();
        if (capturePhase == 0) { // ignore the button that opened the capture: start on its release
            if (held == 0) {
                capturePhase = 1;
                captureStart = Util.getMillis();
            } else if (Util.getMillis() - captureStart > CAPTURE_MS) capture = null; // never released: give up
            return;
        }
        if (held != 0) {
            if (Pad.count(held) >= Pad.count(captureBest)) captureBest = held;
            captureStart = Util.getMillis(); // holding never times out
            return;
        }
        if (captureBest != 0) {
            set(capture, captureBest);
            capture = null;
        } else if (Util.getMillis() - captureStart > CAPTURE_MS || !GamepadInput.connected()) capture = null;
    }

    private Map<String, String> map(Line l) {
        GamepadConfig c = GamepadConfig.get();
        return l.menu ? c.menu : c.game;
    }

    private int combo(Line l) {
        return Pad.parse(map(l).getOrDefault(l.id, ""));
    }

    private void set(Line l, int mask) {
        map(l).put(l.id, Pad.format(mask));
        GamepadConfig.save();
    }

    /** Clear: refused for "click" and for the last bound "back" (a controller-only player could not press anything). */
    private void clear(Line l) {
        if (l.menu && "click".equals(l.id)) {
            notice("tcgshop.gamepad.refuse.click");
            return;
        }
        if (l.menu && ("back".equals(l.id) || "back_alt".equals(l.id))) {
            String other = "back".equals(l.id) ? "back_alt" : "back";
            if (Pad.parse(GamepadConfig.get().menu.get(other)) == 0) {
                notice("tcgshop.gamepad.refuse.back");
                return;
            }
        }
        set(l, 0);
    }

    private void notice(String key) {
        notice = Component.translatable(key);
        noticeUntil = Util.getMillis() + NOTICE_MS;
    }

    // ------------------------------------------------------------------ drawing

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        tickCapture();
        hits.clear();
        GamepadConfig cfg = GamepadConfig.get();
        boolean ps = GamepadInput.playStation();
        int x = px + 10, w = pw - 20;

        Ui.rounded(ctx, px + 2, 8, pw, height - 12, 8, 0x66000000);
        Ui.roundedGradient(ctx, px, 6, pw, height - 12, 8, 0xF0182030, 0xF00C1018);
        Ui.roundedOutline(ctx, px, 6, pw, height - 12, 8, 0xCC3A6FD8);
        ctx.drawCenteredString(font, title, width / 2, 12, Ui.GOLD);

        // mode chips + status
        int y = 26;
        ctx.drawString(font, Component.translatable("tcgshop.gamepad.mode"), x, y + 4, Ui.TEXT, false);
        String[] modes = {"auto", "on", "off"};
        int cx = x + 70;
        for (String m : modes) {
            Component label = Component.translatable("tcgshop.gamepad.mode." + m);
            int cw = Math.max(44, Ui.chipWidth(label));
            boolean hover = capture == null && Ui.in(mx, my, cx, y, cw, 16);
            Ui.chip(ctx, cx, y, cw, 16, label, cfg.mode.equals(m), hover, ACCENT, 0);
            hits.add(new Hit(cx, y, cw, 16, () -> {
                cfg.mode = m;
                GamepadConfig.save();
            }));
            cx += cw + 4;
        }
        y += 20;
        if (notice != null && Util.getMillis() < noticeUntil)
            ctx.drawString(font, Ui.ellipsis(notice.getString(), w), x, y, 0xFFFF9060, false);
        else ctx.drawString(font, Ui.ellipsis(status(cfg).getString(), w), x, y, statusColor(cfg), false);
        y += 14;

        // numbers: - value +
        y = stepper(ctx, mx, my, x, y, w, "tcgshop.gamepad.look", cfg.lookSensitivity, 0.1f, 0.1f, 3f, v -> cfg.lookSensitivity = v, false);
        y = stepper(ctx, mx, my, x, y, w, "tcgshop.gamepad.cursor", cfg.cursorSpeed, 0.1f, 0.2f, 3f, v -> cfg.cursorSpeed = v, false);
        y = stepper(ctx, mx, my, x, y, w, "tcgshop.gamepad.deadzone", cfg.deadzone, 0.05f, 0.05f, 0.5f, v -> cfg.deadzone = v, true);

        // toggles
        int half = (w - 6) / 2;
        toggle(ctx, mx, my, x, y, half, "tcgshop.gamepad.invert_y", cfg.invertY, () -> cfg.invertY = !cfg.invertY);
        toggle(ctx, mx, my, x + half + 6, y, half, "tcgshop.gamepad.snapping", cfg.snapping, () -> cfg.snapping = !cfg.snapping);
        y += 22;
        listTop = y + 2; // = LIST_TOP
        listBottom = height - 34;
        clampScroll();

        list(ctx, mx, my, x, w, ps, canCapture(cfg));

        // bottom row
        int by = height - 28, bw = (w - 6) / 2;
        boolean armed = resetArmed != 0 && Util.getMillis() - resetArmed <= CONFIRM_MS;
        Ui.button(ctx, x, by, bw, 18, Component.translatable(armed ? "tcgshop.gamepad.reset.confirm" : "tcgshop.gamepad.reset"),
                mx, my, capture == null, armed ? 0xFFD0603A : 0xFFB04A3A);
        hits.add(new Hit(x, by, bw, 18, () -> {
            long now = Util.getMillis();
            if (resetArmed == 0 || now - resetArmed > CONFIRM_MS) { // first press only arms it
                resetArmed = now;
                return;
            }
            resetArmed = 0;
            cfg.resetBindings();
            GamepadConfig.save();
        }));
        Ui.button(ctx, x + bw + 6, by, bw, 18, CommonComponents.GUI_DONE, mx, my, capture == null, ACCENT);
        hits.add(new Hit(x + bw + 6, by, bw, 18, this::onClose));

        if (capture != null) captureOverlay(ctx, ps);
    }

    private Component status(GamepadConfig cfg) {
        if (!cfg.enabled()) return Component.translatable("auto".equals(cfg.mode) ? "tcgshop.gamepad.status.other_mod" : "tcgshop.gamepad.status.off");
        if (!GamepadInput.connected()) return Component.translatable("tcgshop.gamepad.status.none");
        return Component.translatable("tcgshop.gamepad.status.connected", GamepadInput.name());
    }

    private int statusColor(GamepadConfig cfg) {
        if (!cfg.enabled()) return 0xFFFF9060;
        return GamepadInput.connected() ? 0xFF80E080 : Ui.MUTED;
    }

    private interface FloatSetter {
        void set(float v);
    }

    private int stepper(GuiGraphics ctx, int mx, int my, int x, int y, int w, String key, float value, float step, float min, float max,
                        FloatSetter set, boolean percent) {
        ctx.drawString(font, Component.translatable(key), x, y + 5, Ui.TEXT, false);
        int bx = x + w - 104;
        boolean on = capture == null;
        Ui.button(ctx, bx, y, 22, 16, Component.literal("-"), mx, my, on && value > min + 1e-4f, ACCENT);
        String shown = percent ? Math.round(value * 100) + "%" : String.format(Locale.ROOT, "%.1fx", value);
        Ui.text(ctx, Component.literal(shown), bx + 24, y, 56, 16, Ui.GOLD, true);
        Ui.button(ctx, bx + 82, y, 22, 16, Component.literal("+"), mx, my, on && value < max - 1e-4f, ACCENT);
        hits.add(new Hit(bx, y, 22, 16, () -> {
            set.set(Math.max(min, Math.round((value - step) * 100f) / 100f));
            GamepadConfig.save();
        }));
        hits.add(new Hit(bx + 82, y, 22, 16, () -> {
            set.set(Math.min(max, Math.round((value + step) * 100f) / 100f));
            GamepadConfig.save();
        }));
        return y + 19;
    }

    private void toggle(GuiGraphics ctx, int mx, int my, int x, int y, int w, String key, boolean value, Runnable flip) {
        Component label = Component.translatable(key).append(": ").append(value ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
        Ui.button(ctx, x, y, w, 18, label, mx, my, capture == null, value ? 0xFF2E8B57 : 0xFF4A4E63);
        hits.add(new Hit(x, y, w, 18, () -> {
            flip.run();
            GamepadConfig.save();
        }));
    }

    /** The scrollable binding list (scissored to [listTop, listBottom)). */
    private void list(GuiGraphics ctx, int mx, int my, int x, int w, boolean ps, boolean canCapture) {
        Ui.rounded(ctx, x - 4, listTop - 2, w + 8, listBottom - listTop + 4, 4, 0x50000000);
        Map<Integer, Integer> uses = conflicts();
        ctx.enableScissor(x - 4, listTop, x + w + 4, listBottom);
        int y = listTop - (int) Math.round(scroll);
        int comboW = Math.min(130, w / 3), clearW = 40;
        for (Line l : lines) {
            int lh = l.id == null ? HEADER : ROW;
            if (y + lh < listTop || y > listBottom) {
                y += lh;
                continue;
            }
            if (l.id == null) {
                Component text = l.major ? l.label.copy().withStyle(ChatFormatting.BOLD) : l.label;
                ctx.drawString(font, text, x + (l.major ? 0 : 4), y + 4, l.major ? 0xFFFFE680 : 0xFF9FB4E0, false);
            } else {
                boolean rowVisible = y >= listTop - 2 && y + ROW <= listBottom + 2;
                int labelW = w - comboW - clearW - 16;
                ctx.drawString(font, Ui.ellipsis(l.label.getString(), labelW), x + 8, y + 4, Ui.TEXT, false);
                int mask = combo(l);
                boolean capturingThis = capture == l;
                boolean clash = mask != 0 && uses.getOrDefault(key(l.menu, mask), 0) > 1;
                Component comboText = capturingThis ? Component.literal("...")
                        : clash ? Pad.label(mask, ps).copy().withStyle(ChatFormatting.GOLD) : Pad.label(mask, ps);
                int bx = x + w - comboW - clearW - 4;
                boolean enabled = capture == null && rowVisible;
                Ui.button(ctx, bx, y + 1, comboW, ROW - 2, comboText, mx, my, enabled && canCapture, capturingThis ? 0xFFB08A20 : ACCENT);
                Ui.button(ctx, bx + comboW + 4, y + 1, clearW, ROW - 2, Component.translatable("tcgshop.gamepad.clear"), mx, my,
                        enabled && mask != 0, 0xFF6A4E63);
                if (rowVisible && capture == null) {
                    if (canCapture) hits.add(new Hit(bx, y + 1, comboW, ROW - 2, () -> startCapture(l)));
                    if (mask != 0) hits.add(new Hit(bx + comboW + 4, y + 1, clearW, ROW - 2, () -> clear(l)));
                }
                if (clash && Ui.in(mx, my, bx, y + 1, comboW, ROW - 2) && capture == null)
                    setTooltipForNextRenderPass(Component.translatable("tcgshop.gamepad.conflict"));
            }
            y += lh;
        }
        ctx.disableScissor();
        // scrollbar
        int viewH = listBottom - listTop;
        if (contentH > viewH) {
            int barH = Math.max(12, viewH * viewH / contentH);
            int barY = listTop + (int) ((viewH - barH) * (scroll / Math.max(1, contentH - viewH)));
            ctx.fill(x + w + 1, barY, x + w + 3, barY + barH, 0xAA9FB4E0);
        }
    }

    /** How many bindings of each section use each combo (same combo twice in one section = shown in gold). */
    private Map<Integer, Integer> conflicts() {
        Map<Integer, Integer> out = new HashMap<>();
        GamepadConfig c = GamepadConfig.get();
        c.menu.values().forEach(v -> { int m = Pad.parse(v); if (m != 0) out.merge(key(true, m), 1, Integer::sum); });
        c.game.forEach((k, v) -> {
            int m = Pad.parse(v);
            if (m != 0 && (isBuiltin(k) || GameControls.mapping(k) != null)) out.merge(key(false, m), 1, Integer::sum);
        });
        return out;
    }

    private static boolean isBuiltin(String id) {
        for (String b : GameControls.BUILTIN) if (b.equals(id)) return true;
        return false;
    }

    private static int key(boolean menu, int mask) {
        return menu ? mask | (1 << 30) : mask;
    }

    private void captureOverlay(GuiGraphics ctx, boolean ps) {
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(0, 0, 300);
        ctx.fill(0, 0, width, height, 0x90000000);
        int bw = Math.min(width - 20, 280), bh = 70, bx = (width - bw) / 2, by = (height - bh) / 2;
        Ui.roundedGradient(ctx, bx, by, bw, bh, 8, 0xF0202A40, 0xF0101420);
        Ui.roundedOutline(ctx, bx, by, bw, bh, 8, 0xFFFFD34D);
        ctx.drawCenteredString(font, capture.label, width / 2, by + 8, Ui.GOLD);
        Component msg = capturePhase == 0 ? Component.translatable("tcgshop.gamepad.capture.release")
                : Component.translatable("tcgshop.gamepad.capture");
        ctx.drawCenteredString(font, msg, width / 2, by + 24, Ui.TEXT);
        int held = capturePhase == 1 ? GamepadInput.held() : 0;
        int show = held != 0 ? held : captureBest;
        if (show != 0) ctx.drawCenteredString(font, Pad.label(show, ps), width / 2, by + 38, 0xFF80E080);
        long left = Math.max(0, CAPTURE_MS - (Util.getMillis() - captureStart));
        Component hint = Component.translatable("tcgshop.gamepad.capture.hint", (left + 999) / 1000);
        ctx.drawCenteredString(font, hint, width / 2, by + 54, Ui.MUTED);
        pose.popPose();
    }
}
