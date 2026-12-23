package dev.tcgshop.client.hud;

import java.util.List;

/**
 * 2.3.0: every HUD element the mod draws, with its defaults. Movable elements are placed on the screen (anchor + offset)
 * and show in the drag-and-drop layout editor; the others (speech bubbles in the world, the controller highlight in
 * menus) only have the visibility / size / opacity values. {@code defBg} is the default background opacity in percent
 * (-1 = the element has no separate background setting).
 */
public final class HudElements {
    private HudElements() {}

    /** Natural size (before the element's scale) on a GUI of guiW x guiH. */
    @FunctionalInterface
    public interface Size {
        int[] of(int guiW, int guiH);
    }

    public record Element(String id, int accent, int defAnchor, int defOffX, int defOffY, int defBg, boolean movable, Size size) {
        public String nameKey() {
            return "tcgshop.hud.el." + id;
        }

        public String tipKey() {
            return "tcgshop.hud.el." + id + ".tip";
        }

        public int[] sizeOn(int guiW, int guiH) {
            return size.of(guiW, guiH);
        }
    }

    public static final String OBJECTIVES = "objectives", GOGGLES = "goggles", RING = "ring", PARTNER_TOAST = "partner_toast",
            HANGOUT = "hangout", TOASTS = "toasts", BUBBLES = "bubbles", HIGHLIGHT = "highlight";

    /** Width of the hangout portrait on a GUI (the same formula as Hangout.hud). */
    public static int hangoutW(int guiW) {
        return Math.max(80, Math.min(guiW / 4, 200));
    }

    public static final List<Element> ALL = List.of(
            new Element(OBJECTIVES, 0xFFFFD34D, 0, 4, 4, 45, true, (w, h) -> new int[]{170, Hud.objectivesHeight(w, h)}),
            new Element(GOGGLES, 0xFF63D3E6, 0, 6, 6, 75, true, (w, h) -> new int[]{180, Hud.gogglesHeight()}),
            new Element(RING, 0xFF6BD38A, 1, 0, 20, 94, true, (w, h) -> new int[]{214, 44}),
            new Element(PARTNER_TOAST, 0xFFFF7EB0, 2, -6, 6, 94, true, (w, h) -> new int[]{210, 40}),
            new Element(HANGOUT, 0xFFF6F4EE, 8, -12, -12, 90, true, (w, h) -> new int[]{hangoutW(w), hangoutW(w) * 3 / 4 + 12}),
            new Element(TOASTS, 0xFFD66BFF, 2, 0, 0, 100, true, (w, h) -> new int[]{200, 32}),
            new Element(BUBBLES, 0xFFF5F5F5, 0, 0, 0, -1, false, (w, h) -> new int[]{0, 0}),
            new Element(HIGHLIGHT, 0xFFFFD34D, 0, 0, 0, -1, false, (w, h) -> new int[]{0, 0}));

    public static Element get(String id) {
        for (Element e : ALL) if (e.id().equals(id)) return e;
        throw new IllegalArgumentException("Unknown HUD element " + id);
    }

    public static List<Element> movable() {
        return ALL.stream().filter(Element::movable).toList();
    }
}
