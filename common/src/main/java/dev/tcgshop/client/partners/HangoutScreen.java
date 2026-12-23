package dev.tcgshop.client.partners;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Expressions;
import dev.tcgshop.partners.Partners;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0 (partners phase 4): the hangout scene: the partner's live picture (rotating expressions, credited art), their
 * lines typed at their pace: the invitation to a pack night (then it closes so the player can open a pack).
 */
public class HangoutScreen extends Screen {
    private static final int BG_TOP = 0xF0182030, BG_BOTTOM = 0xF00C1018;

    private final String partner;
    private final long seedBase;

    private record Beat(Component text, String mood) {}

    private final List<Beat> beats = new ArrayList<>();
    private int at;
    private double beatAt;

    private int px, py, pw, ph;

    /** lk = the opener variant the server picked ("" = the plain line). */
    public HangoutScreen(String kind, String lk) {
        super(Component.translatable("tcgshop.hangout." + kind));
        this.partner = ClientPartners.current();
        this.seedBase = ClientPartners.today() * 131 + kind.hashCode();
        beats.add(new Beat(Hangout.picked(lk, partner, "hangout_" + kind), "happy"));
        beats.add(new Beat(Component.translatable("tcgshop.hangout.pack.hint"), "happy"));
        enter(0);
    }

    private void enter(int i) {
        at = i;
        beatAt = now();
        PartnerPortrait.rotate(Expressions.seed(seedBase, i));
    }

    private static double now() {
        return Util.getMillis() / 1000.0;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 320);
        ph = Math.min(height - 12, 230);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
    }

    private Beat beat() {
        return beats.get(Math.min(at, beats.size() - 1));
    }

    private int shown() {
        Partners.Partner p = Partners.find(partner);
        double cps = Math.max(10, dev.tcgshop.calls.CallsConfig.INSTANCE.textSpeed) * (p != null ? p.voice().speed() : 1f);
        return (int) Math.min(beat().text().getString().length(), (now() - beatAt) * cps);
    }

    private boolean typed() {
        return shown() >= beat().text().getString().length();
    }

    private boolean last() {
        return at >= beats.size() - 1;
    }

    /** Click / Enter / Space: finish the line, then go on. */
    private void advance() {
        if (!typed()) {
            beatAt = now() - 1000;
            return;
        }
        if (last()) onClose();
        else enter(at + 1);
    }

    @Override
    public void onClose() {
        minecraft.setScreen(null); // back to the game: there is a pack to open
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_KP_ENTER) {
            advance();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            advance();
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    /**
     * 2.3.0 (story phase 3): the small "video call" badge over a live feed (a blinking red dot + "Video call"): every
     * hangout happens over the phone's camera, never in person.
     */
    static void liveBadge(GuiGraphics g, net.minecraft.client.gui.Font font, int x, int y, double t) {
        Component live = Component.translatable("tcgshop.hangout.live");
        int w = font.width(live) + 16;
        Ui.rounded(g, x, y, w, 12, 4, 0xA0101420);
        int dot = ((long) (t * 2)) % 2 == 0 ? 0xFFFF4040 : 0xFF902020;
        g.fill(x + 4, y + 4, x + 8, y + 8, dot);
        g.drawString(font, live, x + 11, y + 2, 0xFFFFFFFF, false);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0060810, 0xD0060810);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        Partners.Partner p = Partners.find(partner);
        int acc = p != null ? p.accent() : 0xFF3A6FD8;
        double t = now();
        Ui.rounded(g, px + 2, py + 3, pw, ph, 8, 0x66000000);
        Ui.roundedGradient(g, px, py, pw, ph, 8, BG_TOP, BG_BOTTOM);
        Ui.roundedOutline(g, px, py, pw, ph, 8, Draw.withAlpha(acc, 0.8f));
        // title row: the hangout's name, the partner's hearts
        g.drawString(font, Ui.ellipsis(title.getString(), pw - 120), px + 10, py + 7, 0xFFFFFFFF, true);
        if (p != null) BondHearts.draw(g, font, px + pw - 10 - BondHearts.WIDTH, py + 7, ClientPartners.bond(partner), true);
        // the live picture (4:3)
        int fw = pw - 20, fh = Math.min(Math.round(fw * 3 / 4f), ph - 110);
        fw = Math.round(fh * 4 / 3f);
        int fx = px + (pw - fw) / 2, fy = py + 20;
        Ui.rounded(g, fx - 1, fy - 1, fw + 2, fh + 2, 6, 0xFFFFFFFF);
        boolean talking = !typed();
        PartnerPortrait.drawAnimated(g, partner, beat().mood(), fx, fy, fw, fh, t, talking ? 1f : 0f);
        Ui.cornerMask(g, fx, fy, fw, fh, 5, 0xFFFFFFFF);
        liveBadge(g, font, fx + 5, fy + 5, t); // 2.3.0 (story phase 3): hangouts are video calls
        // dialogue box
        int bx = px + 8, by = fy + fh + 6, bw = pw - 16;
        Beat b = beat();
        int bh = py + ph - 8 - by;
        Ui.rounded(g, bx, by, bw, Math.max(20, bh), 5, 0xFFF4F6FC);
        Hotspots.add(g, bx, by, bw, Math.max(20, bh)); // 2.3.0: controller: the dialogue box (a click goes on)
        String full = b.text().getString();
        int sh = shown(), used = 0, ly = by + 4;
        for (FormattedText ft : font.getSplitter().splitLines(full, bw - 10, Style.EMPTY)) {
            if (ly + 9 > by + bh) break;
            String l = ft.getString();
            int take = Math.max(0, Math.min(l.length(), sh - used));
            used += l.length();
            g.drawString(font, l.substring(0, take), bx + 5, ly, 0xFF262A36, false);
            ly += 10;
        }
        if (typed() && (t * 2) % 2 < 1.3)
            g.drawString(font, last() ? "\u2715" : "\u25BC", bx + bw - 10, by + Math.max(20, bh) - 10, Draw.withAlpha(acc, 1f), false);
    }
}
