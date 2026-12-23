package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.phone.UpgradesPanel;
import net.minecraft.client.gui.GuiGraphics;

/**
 * 2.0.0: an in-phone app panel registered through {@link PhoneAppRegistry} (an {@link AppDef} with a panel). The phone
 * draws its standard top bar (with "‹"), then calls {@link #render} for the area below it. The panel is created once per
 * phone screen, the first time the app is opened. Clickable areas go to the sink (the later an area, the higher it is);
 * the mouse methods run before those areas and can consume the event.
 */
public interface PhoneApp {
    default void onEnter() {}

    default void onLeave() {}

    void render(GuiGraphics g, int x, int y, int w, int h, int mouseX, int mouseY, float delta, UpgradesPanel.Sink sink);

    default boolean mouseClicked(double mx, double my, int button) { return false; }

    default boolean mouseScrolled(double mx, double my, double v) { return false; }

    default boolean mouseDragged(double mx, double my, int button, double dx, double dy) { return false; }

    default boolean mouseReleased(double mx, double my, int button) { return false; }

    /** An unconsumed ESC goes back (see {@link #back}) or to the home screen. */
    default boolean keyPressed(int key, int scan, int mods) { return false; }

    default boolean charTyped(char c, int mods) { return false; }

    /** "‹" or ESC: true = handled inside the app (it left a sub-page); false = the phone goes home. */
    default boolean back() { return false; }
}
