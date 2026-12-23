package dev.tcgshop.client.partners.games;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.partners.games.GamesLayout.Rect;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;

/**
 * 2.4.0 (partner games): the field for a Pokemon name: suggestions while typing (names in the player's language, accents
 * and signs do not matter), arrows + Enter or a click to choose, and an on-screen keyboard for controllers.
 */
final class NameInput {
    private record Name(String id, String shown, String key) {}

    private final PuzzleScreen s;
    private final List<Name> names = new ArrayList<>();
    private final Consumer<String> submit;
    private final Set<String> used = new HashSet<>();
    private String text = "";
    private List<Name> found = List.of();
    private int selected;
    private boolean pad, padDecided;

    NameInput(PuzzleScreen s, String ids, Consumer<String> submit) {
        this.s = s;
        this.submit = submit;
        for (String id : ids.split(",")) {
            if (id.isEmpty()) continue;
            String shown = GameScreen.species(id).getString();
            names.add(new Name(id, shown, key(shown)));
        }
        names.sort(java.util.Comparator.comparing(Name::key));
    }

    static String key(String name) {
        return Normalizer.normalize(name, Normalizer.Form.NFD).toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "");
    }

    /** Species already guessed are not offered again. */
    void used(String id) {
        used.add(id);
    }

    void clear() {
        text = "";
        search();
    }

    private void search() {
        String k = key(text);
        List<Name> out = new ArrayList<>();
        if (!k.isEmpty()) {
            for (Name n : names) if (out.size() < GamesLayout.SUGGESTIONS && n.key.startsWith(k) && !used.contains(n.id)) out.add(n);
            for (Name n : names) if (out.size() < GamesLayout.SUGGESTIONS && !n.key.startsWith(k) && n.key.contains(k) && !used.contains(n.id)) out.add(n);
        }
        found = out;
        selected = 0;
    }

    private void choose(int i) {
        if (s.waiting()) return;
        if (i < found.size()) submit.accept(found.get(i).id);
        else if (!text.isBlank()) s.refuse("unknown");
    }

    private void press(int c) {
        if (c == KeyPad.ENTER) choose(selected);
        else if (c == KeyPad.BACK) erase();
        else typed((char) c);
    }

    private void erase() {
        if (text.isEmpty()) return;
        text = text.substring(0, text.offsetByCodePoints(text.length(), -1));
        search();
    }

    boolean typed(char c) {
        if (Character.isISOControl(c) || text.length() >= 24 || c == ' ' && text.isEmpty()) return false;
        text += c;
        search();
        return true;
    }

    boolean key(int key) {
        if (GameScreen.enter(key) || key == GLFW.GLFW_KEY_TAB) {
            choose(selected);
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            erase();
            return true;
        }
        if ((key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_DOWN) && !found.isEmpty()) {
            selected = Math.floorMod(selected + (key == GLFW.GLFW_KEY_DOWN ? 1 : -1), found.size());
            return true;
        }
        return false;
    }

    /** Drawn after the board: the list and the keyboard lie over it. */
    void draw(GuiGraphics g, Rect area, int mx, int my, double t, int shake, boolean enabled) {
        if (!padDecided && Hotspots.collecting()) { // a controller is in use: it needs the keyboard
            padDecided = true;
            pad = true;
        }
        Font font = Ui.font();
        GamesLayout.Input in = GamesLayout.input(area);
        Rect f = in.field();
        Ui.rounded(g, f.x() + shake, f.y(), f.w(), f.h(), 4, enabled ? 0xFFEFF2FA : 0xFFB5BBCB);
        boolean empty = text.isEmpty();
        String shown = empty ? Component.translatable("tcgshop.pgames.type_name").getString() : text;
        while (!empty && font.width(shown) > f.w() - 12) shown = shown.substring(1);
        g.drawString(font, empty ? Ui.ellipsis(shown, f.w() - 12) : shown, f.x() + 5 + shake, f.y() + 4, empty ? 0xFF7C8398 : 0xFF1C2130, false);
        if (enabled && (t * 2) % 2 < 1) {
            int cx = f.x() + 5 + shake + (empty ? 0 : font.width(shown)) - (empty ? 2 : 0);
            g.fill(cx, f.y() + 3, cx + 1, f.y() + 13, 0xFF1C2130);
        }
        s.button(g, in.keys(), Component.literal("ABC"), mx, my, true, pad ? s.accent() : 0xFF5B6482, () -> {
            pad = !pad;
            padDecided = true;
        });
        s.button(g, in.ok(), Component.literal("OK"), mx, my, enabled && !found.isEmpty(), GameScreen.GOOD, () -> choose(selected));
        if (!enabled) return;
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0, 0, 200);
        if (pad) {
            Rect p = GamesLayout.pad(area);
            Ui.rounded(g, p.x() - 2, p.y() - 2, p.w() + 4, p.h() + 3, 4, 0xF0141926);
            KeyPad.draw(s, g, p, mx, my, null, true, this::press);
        }
        if (!found.isEmpty()) {
            Rect l = GamesLayout.suggestions(area, found.size(), pad);
            Ui.rounded(g, l.x(), l.y(), l.w(), l.h(), 4, 0xF8E9EDF7);
            for (int i = 0; i < found.size(); i++) {
                Rect r = new Rect(l.x() + 1, l.y() + 1 + i * GamesLayout.SUGGESTION_H, l.w() - 2, GamesLayout.SUGGESTION_H);
                boolean hover = r.has(mx, my);
                if (hover || i == selected) Ui.rounded(g, r.x(), r.y(), r.w(), r.h(), 3, hover ? 0xFFB9C6EA : 0xFFD2DAF0);
                g.drawString(font, Ui.ellipsis(found.get(i).shown, r.w() - 8), r.x() + 4, r.y() + 3, 0xFF1C2130, false);
                int n = i;
                s.hit(g, r, () -> choose(n));
            }
        }
        pose.popPose();
    }
}
