package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.partners.ClientPartners;
import dev.tcgshop.client.partners.PartnerPortrait;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.client.ui.NightMode;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.partners.games.GameData;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

/**
 * 2.4.0 (partner games): what the four screens share: the panel, the partner on a live feed in the left column with what
 * they say and the player's numbers, click areas that a controller can snap to, and the wait for the server's answer.
 */
abstract class GameScreen extends Screen {
    static final int INK = 0xFFF2F4FA, SOFT = 0xFFAAB2C8, GOOD = 0xFF2F9E5B, NEAR = 0xFFC79A1B, BAD = 0xFF4A5068, RED = 0xFFC0454F;

    protected final @Nullable Screen back;
    protected final String partner = ClientPartners.current();
    protected GamesLayout.Frame frame = GamesLayout.frame(320, 240);

    private record Hit(Rect r, Runnable action) {}

    private final List<Hit> hits = new ArrayList<>();
    private @Nullable Component tooltip;
    private Component says = Component.empty();
    private String mood = "neutral";
    private double saidAt;
    private double sentAt = -100;

    protected GameScreen(@Nullable Screen back, Component title) {
        super(title);
        this.back = back;
    }

    // ------------------------------------------------------------------ helpers for the screens

    static double now() {
        return Util.getMillis() / 1000.0;
    }

    /** The light paper texts are written on (greyer at night). */
    static int paper() {
        return NightMode.pick(0xFFF4F6FC, 0xFFC9CEDC);
    }

    int accent() {
        return PartnerPortrait.accent(partner, "");
    }

    /** The partner says one of their banter lines ("start", "win", "lose"), or a general one when they have none. */
    void banter(String when) {
        List<String> own = GameData.of(partner).banter(when);
        int i = ThreadLocalRandom.current().nextInt(own.isEmpty() ? 3 : own.size());
        String key = own.isEmpty() ? "tcgshop.pgames.banter." + when + "." + (i + 1) : own.get(i);
        say(Component.translatable(key, net.minecraft.client.Minecraft.getInstance().getUser().getName()),
                when.equals(GameData.WIN) ? "happy" : when.equals(GameData.LOSE) ? "thinking" : "neutral");
    }

    void say(Component text, String mood) {
        this.says = text;
        this.mood = mood;
        this.saidAt = now();
        PartnerPortrait.rotate(Util.getMillis());
    }

    void play(SoundEvent s, float pitch, float volume) {
        if (minecraft != null) minecraft.getSoundManager().play(SimpleSoundInstance.forUI(s, pitch, volume));
    }

    /** Sends an action; until the answer (or 3 seconds) {@link #waiting} is true and the controls rest. */
    void send(String what, String text, int n, boolean practice) {
        sentAt = now();
        PartnerGamesClient.send(what, text, n, practice);
    }

    boolean waiting() {
        return now() - sentAt < 3;
    }

    final void onState(CompoundTag t) {
        String a = t.getString("a");
        if (a.equals("sum")) return;
        sentAt = -100;
        state(a, t);
    }

    abstract void state(String a, CompoundTag t);

    /** Draws the game part (frame.game()). */
    abstract void game(GuiGraphics g, int mx, int my, double t);

    void hit(GuiGraphics g, Rect r, Runnable action) {
        hits.add(new Hit(r, action));
        Hotspots.add(g, r.x(), r.y(), r.w(), r.h());
    }

    /** A click area whose controller target was already added (Ui.button does it). */
    void press(Rect r, Runnable action) {
        hits.add(new Hit(r, action));
    }

    /** Something is drawn on top: what is under it cannot be clicked. */
    void cover() {
        hits.clear();
        Hotspots.cover();
        tooltip = null;
        Rect c = frame.close();
        hits.add(new Hit(c, this::onClose));
    }

    void button(GuiGraphics g, Rect r, Component label, int mx, int my, boolean enabled, int color, Runnable action) {
        Ui.button(g, r.x(), r.y(), r.w(), r.h(), label, mx, my, enabled, color);
        if (enabled) hits.add(new Hit(r, action)); // Ui.button already adds the controller target
    }

    void tip(@Nullable Component c) {
        if (c != null) tooltip = c;
    }

    /** Text wrapped into a box, made smaller until it fits. */
    void wrapped(GuiGraphics g, Component text, Rect r, int color, boolean centered) {
        for (float s = 1f; ; s -= 0.1f) {
            List<FormattedCharSequence> lines = font.split(text, Math.max(10, (int) (r.w() / s)));
            float h = lines.size() * 10 * s;
            if (h > r.h() && s > 0.55f) continue;
            float y = r.y() + (centered ? Math.max(0, (r.h() - h) / 2) : 0);
            g.enableScissor(r.x(), r.y(), r.right(), r.bottom());
            for (FormattedCharSequence l : lines) {
                float x = centered ? r.x() + (r.w() - font.width(l) * s) / 2 : r.x();
                scaled(g, l, x, y, s, color);
                y += 10 * s;
            }
            g.disableScissor();
            return;
        }
    }

    void scaled(GuiGraphics g, FormattedCharSequence l, float x, float y, float s, int color) {
        var m = g.pose();
        m.pushPose();
        m.translate(x, y, 0);
        m.scale(s, s, 1);
        g.drawString(font, l, 0, 0, color, false);
        m.popPose();
    }

    /** One line in a box, left aligned, shortened with dots. */
    void line(GuiGraphics g, Component text, int x, int y, int w, int color) {
        g.drawString(font, Ui.ellipsis(text.getString(), w), x, y, color, false);
    }

    /** Loading, or the reason there is nothing to play, in the middle of the game area. */
    void notice(GuiGraphics g, Component text) {
        Rect r = frame.game();
        wrapped(g, text, new Rect(r.x() + 10, r.y() + 10, r.w() - 20, r.h() - 20), SOFT, true);
    }

    static Component species(String id) {
        return Component.translatable("cobblemon.species." + id + ".name");
    }

    // ------------------------------------------------------------------ screen

    @Override
    protected void init() {
        frame = GamesLayout.frame(width, height);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0060810, 0xD8060810);
        NightMode.veil(g, 0, 0, width, height);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        hits.clear();
        tooltip = null;
        double t = now();
        Rect p = frame.panel();
        int acc = accent();
        Ui.rounded(g, p.x() + 2, p.y() + 3, p.w(), p.h(), 8, 0x66000000);
        Ui.roundedGradient(g, p.x(), p.y(), p.w(), p.h(), 8, 0xFF1E2538, 0xFF10141F);
        Ui.roundedOutline(g, p.x(), p.y(), p.w(), p.h(), 8, Draw.withAlpha(acc, 0.85f));
        NightMode.veil(g, p.x() + 1, p.y() + 1, p.w() - 2, p.h() - 2);
        g.drawString(font, Ui.ellipsis(title().getString(), p.w() - 40), p.x() + 9, p.y() + 6, INK, true);
        g.fill(p.x() + 8, p.y() + GamesLayout.TITLE - 1, p.right() - 8, p.y() + GamesLayout.TITLE, Draw.withAlpha(acc, 0.45f));
        side(g, t);
        Rect c = frame.close();
        button(g, c, Component.literal("x"), mx, my, true, 0xFF6A6F85, this::onClose);
        game(g, mx, my, t);
        if (tooltip != null) g.renderTooltip(font, tooltip, mx, my);
    }

    Component title() {
        return title;
    }

    private void side(GuiGraphics g, double t) {
        Rect f = frame.portrait(), b = frame.bubble(), s = frame.stats();
        int acc = accent();
        Ui.rounded(g, f.x() - 1, f.y() - 1, f.w() + 2, f.h() + 2, 4, Draw.withAlpha(acc, 0.9f));
        double said = t - saidAt;
        String full = says.getString();
        boolean talking = said * 40 < full.length();
        PartnerPortrait.drawAnimated(g, partner, mood, f.x(), f.y(), f.w(), f.h(), t, talking ? 1f : 0f);
        g.drawCenteredString(font, Ui.ellipsis(PartnerPortrait.name(partner, "").getString(), frame.side().w()), f.x() + f.w() / 2, f.bottom() + 4, INK);
        if (!full.isEmpty() && !partner.isEmpty()) {
            float in = (float) Draw.easeOutCubic(Math.min(1, said * 4));
            int by = b.y() + Math.round((1 - in) * 6);
            Ui.rounded(g, b.x(), by, b.w(), b.h(), 5, Draw.withAlpha(paper(), in));
            if (in > 0.6f) wrapped(g, says, new Rect(b.x() + 4, by + 4, b.w() - 8, b.h() - 8), 0xFF262A36, false);
        }
        line(g, Component.translatable("tcgshop.pgames.wins", PartnerGamesClient.wins(partner)), s.x() + 2, s.y() + 1, s.w() - 4, SOFT);
        line(g, Component.translatable("tcgshop.pgames.streak", PartnerGamesClient.streak(partner)), s.x() + 2, s.y() + 11, s.w() - 4, 0xFFFFC96B);
        line(g, Component.translatable("tcgshop.pgames.best", PartnerGamesClient.bestStreak(partner)), s.x() + 2, s.y() + 21, s.w() - 4, SOFT);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            for (int i = hits.size() - 1; i >= 0; i--) { // the last drawn is on top
                Hit h = hits.get(i);
                if (h.r.has(mx, my)) {
                    h.action.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    static boolean enter(int key) {
        return key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
    }

    static String clock(int seconds) {
        return String.format(java.util.Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }
}
