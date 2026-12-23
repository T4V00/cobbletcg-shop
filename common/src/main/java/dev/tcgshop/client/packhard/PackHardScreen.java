package dev.tcgshop.client.packhard;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.packhard.PackHard;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0: Mod Options > Pack Hard Mode. Explains what one click changes (with a preview of every step: found, already
 * so, not found), then turns it on / off and shows the per-step result list with a clear "restart the game" notice.
 * Works in singleplayer, as the LAN host and from the title screen (no world: the difficulty is set when the next world
 * starts); on someone else's server it only explains that an operator uses /tcgshop packhard on|off.
 * Buttons are Ui.button (controller snap targets); the list scrolls with the wheel / right stick.
 */
public class PackHardScreen extends Screen {
    private static final int BG_TOP = 0xF0201418, BG_BOTTOM = 0xF00E0A0C, RED = 0xFFC8343A, GREEN = 0xFF2E9A55, GREY = 0xFF4A5068;

    /** Opens the screen (Mod Options button). */
    public static void open(@Nullable Screen parent) {
        Minecraft.getInstance().setScreen(new PackHardScreen(parent));
    }

    private final @Nullable Screen parent;
    private @Nullable List<PackHard.Step> preview;
    private @Nullable List<PackHard.Step> result;
    private boolean resultOn;
    private boolean working;
    private double scroll;
    private int contentH;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private final List<Hit> hits = new ArrayList<>();
    private int px, py, pw, ph;

    public PackHardScreen(@Nullable Screen parent) {
        super(Component.translatable("tcgshop.packhard.title"));
        this.parent = parent;
    }

    /** On another player's server: the files here are not the server's. */
    private boolean remote() {
        return minecraft != null && minecraft.level != null && minecraft.getSingleplayerServer() == null;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 400);
        ph = Math.min(height - 12, 280);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        if (preview == null && result == null && !remote()) {
            try {
                preview = PackHard.apply(minecraft.getSingleplayerServer(), !PackHard.active(), true);
            } catch (RuntimeException e) {
                preview = List.of();
            }
        }
    }

    private void confirm() {
        if (working || remote() || result != null) return;
        working = true;
        boolean on = !PackHard.active();
        IntegratedServer server = minecraft.getSingleplayerServer();
        if (server != null) {
            server.execute(() -> {
                List<PackHard.Step> r = PackHard.apply(server, on, false);
                minecraft.execute(() -> done(r, on));
            });
        } else done(PackHard.apply(null, on, false), on);
    }

    private void done(List<PackHard.Step> r, boolean on) {
        working = false;
        result = r;
        resultOn = on;
        scroll = 0;
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                on ? net.minecraft.sounds.SoundEvents.WITHER_SPAWN : net.minecraft.sounds.SoundEvents.PLAYER_LEVELUP, on ? 1.4f : 1.0f, 0.35f));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(parent);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (Hit h : List.copyOf(hits)) {
            if (Ui.in(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Mth.clamp(scroll - sy * 20, 0, Math.max(0, contentH - bodyH()));
        return true;
    }

    private int bodyTop() {
        return py + 26;
    }

    private int bodyH() {
        return ph - 26 - 30;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0100608, 0xD0100608);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        hits.clear();
        boolean active = PackHard.active();
        int accent = active ? RED : 0xFF8A2A30;
        Ui.rounded(g, px + 2, py + 3, pw, ph, 8, 0x66000000);
        Ui.roundedGradient(g, px, py, pw, ph, 8, BG_TOP, BG_BOTTOM);
        Ui.roundedOutline(g, px, py, pw, ph, 8, accent);
        // header: title + current state chip
        g.drawString(font, title, px + 10, py + 9, 0xFFFFD0D0, true);
        Component chip = Component.translatable(active ? "tcgshop.packhard.chip.on" : "tcgshop.packhard.chip.off");
        int cw = font.width(chip) + 12;
        Ui.rounded(g, px + pw - cw - 8, py + 6, cw, 14, 7, active ? RED : GREEN);
        g.drawString(font, chip, px + pw - cw - 2, py + 9, 0xFFFFFFFF, false);

        // body (scrolls)
        int bx = px + 10, bw = pw - 20, top = bodyTop(), bh = bodyH();
        List<Row> rows = rows(bw);
        contentH = 0;
        for (Row r : rows) contentH += r.height();
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentH - bh));
        g.enableScissor(bx - 2, top, bx + bw + 2, top + bh);
        int y = top - (int) scroll;
        for (Row r : rows) {
            if (r.box != 0) {
                Ui.rounded(g, bx, y, bw, r.height() - 3, 5, r.box);
                Ui.roundedOutline(g, bx, y, bw, r.height() - 3, 5, 0xFFFFC040);
            }
            int ly = y + (r.box != 0 ? 4 : 0);
            for (FormattedCharSequence s : r.lines) {
                g.drawString(font, s, bx + (r.box != 0 ? 6 : 0) + r.indent, ly, r.color, r.box != 0);
                ly += 10;
            }
            y += r.height();
        }
        g.disableScissor();
        if (contentH > bh) { // scroll bar
            int barH = Math.max(12, bh * bh / contentH), barY = top + (int) ((bh - barH) * (scroll / Math.max(1, contentH - bh)));
            g.fill(px + pw - 5, top, px + pw - 3, top + bh, 0x30FFFFFF);
            g.fill(px + pw - 5, barY, px + pw - 3, barY + barH, 0xA0FFFFFF);
        }

        // buttons
        int by = py + ph - 25, bwid = Math.min(130, (pw - 30) / 2);
        if (result != null) {
            int x = px + (pw - bwid) / 2;
            Ui.button(g, x, by, bwid, 18, Component.translatable("tcgshop.packhard.done"), mx, my, true, GREY);
            hits.add(new Hit(x, by, bwid, 18, this::onClose));
        } else {
            int xl = px + pw / 2 - bwid - 5, xr = px + pw / 2 + 5;
            Ui.button(g, xl, by, bwid, 18, Component.translatable("tcgshop.packhard.back"), mx, my, true, GREY);
            hits.add(new Hit(xl, by, bwid, 18, this::onClose));
            boolean can = !remote() && !working;
            Component label = Component.translatable(working ? "tcgshop.packhard.working"
                    : active ? "tcgshop.packhard.turn_off" : "tcgshop.packhard.turn_on");
            Ui.button(g, xr, by, bwid, 18, label, mx, my, can, active ? GREEN : RED);
            if (can) hits.add(new Hit(xr, by, bwid, 18, this::confirm));
        }
    }

    /** A block of wrapped lines (box != 0: a highlighted notice). */
    private record Row(List<FormattedCharSequence> lines, int color, int indent, int box, int gap) {
        int height() {
            return lines.size() * 10 + gap + (box != 0 ? 8 : 0);
        }
    }

    private Row text(Component c, int width, int color, int indent, int gap) {
        return new Row(font.split(c, Math.max(40, width - indent)), color, indent, 0, gap);
    }

    private Row box(Component c, int width, int fill) {
        return new Row(font.split(c, Math.max(40, width - 12)), 0xFFFFE6A0, 0, fill, 6);
    }

    private List<Row> rows(int w) {
        List<Row> out = new ArrayList<>();
        boolean active = PackHard.active();
        if (result != null) {
            out.add(text(Component.translatable(resultOn ? "tcgshop.packhard.result.on" : "tcgshop.packhard.result.off"), w,
                    resultOn ? 0xFFFF9090 : 0xFF90FFB0, 0, 6));
            for (PackHard.Step st : result) out.add(text(PackHard.line(st, false), w, 0xFFE0E0E0, 0, 2));
            boolean failed = result.stream().anyMatch(s -> s.status() == PackHard.Status.FAILED);
            if (failed) out.add(text(Component.translatable("tcgshop.packhard.failed_hint"), w, 0xFFFF8A80, 0, 4));
            out.add(text(Component.empty(), w, 0, 0, 4));
            out.add(box(Component.translatable("tcgshop.packhard.restart").withStyle(net.minecraft.ChatFormatting.BOLD), w, 0xC0503A10));
            out.add(text(Component.translatable("tcgshop.packhard.restart_why"), w, Ui.MUTED, 0, 4));
            return out;
        }
        if (PackHard.restartPending())
            out.add(box(Component.translatable("tcgshop.packhard.restart_pending"), w, 0xC0503A10));
        out.add(text(Component.translatable(active ? "tcgshop.packhard.intro.off" : "tcgshop.packhard.intro.on"), w, 0xFFF2EEE6, 0, 6));
        if (remote()) {
            out.add(box(Component.translatable("tcgshop.packhard.remote"), w, 0xC0302040));
            return out;
        }
        out.add(text(Component.translatable("tcgshop.packhard.list_header"), w, 0xFFFFD34D, 0, 3));
        List<PackHard.Step> pv = preview == null ? List.of() : preview;
        for (String id : PackHard.STEPS) {
            PackHard.Step st = pv.stream().filter(s -> s.id().equals(id)).findFirst().orElse(null);
            MutableComponent head = st != null ? PackHard.line(st, true) // " - Step: will change (detail)"
                    : Component.literal(" - ").append(Component.translatable("tcgshop.packhard.step." + id).withStyle(net.minecraft.ChatFormatting.WHITE));
            out.add(text(head, w, 0xFFE0E0E0, 0, 0));
            out.add(text(Component.translatable("tcgshop.packhard.desc." + id + (active ? ".off" : ".on")), w, Ui.MUTED, 12, 3));
        }
        out.add(text(Component.empty(), w, 0, 0, 2));
        out.add(text(Component.translatable("tcgshop.packhard.restart_note"), w, 0xFFFFC060, 0, 2));
        return out;
    }
}
