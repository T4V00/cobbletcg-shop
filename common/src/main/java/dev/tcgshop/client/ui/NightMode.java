package dev.tcgshop.client.ui;

import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.client.ClientSettings;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 2.2.1: night (dark) mode of the mod's UI. The setting (ClientSettings.nightMode: Off / On / Auto, default Auto) is
 * edited in the Mod options and in the phone's Settings; Auto follows the in-game time (night from dusk 12500 to dawn
 * 23500) and is always on in dimensions without a sky light (Nether, End). The state is worked out once per client tick
 * ({@link #active()} is a field read, safe to call every frame).
 *
 * <p>What it changes:
 * <ul>
 *   <li>Colour slots ({@link #color}): screens that ask for a background / panel / text colour get the night variant.</li>
 *   <li>{@link #veil}: a dimming layer drawn between a screen's background (wallpaper, binder backdrop, world) and its
 *   content, so the content (and the card art, drawn after it) keeps its colours.</li>
 *   <li>Remap scope ({@link #beginRemap} / {@link #endRemap}): screens drawn with a light palette (the duel screen) have
 *   their fills and text passed through {@link NightPalette#surface} / {@link NightPalette#ink} by GuiGraphicsNightMixin
 *   while the scope is open; {@link #pause} / {@link #resume} leave card art, sleeves, boards and effects untouched.</li>
 * </ul>
 */
public final class NightMode {
    private NightMode() {}

    private static boolean active;
    private static int remapDepth, pauseDepth;

    public static void init() {
        ClientEvents.TICK_END.register(mc -> {
            refresh(mc);
            remapDepth = 0; // a scope left open by an exception never leaks into the next frame
            pauseDepth = 0;
        });
    }

    /** Recomputes the state now (after the setting changed). */
    public static void refresh() {
        refresh(Minecraft.getInstance());
    }

    private static void refresh(Minecraft mc) {
        var level = mc.level;
        boolean inWorld = level != null;
        active = NightPalette.resolve(mode(), inWorld ? level.getDayTime() : 0, !inWorld || level.dimensionType().hasSkyLight(), inWorld);
    }

    /** Is the night look on right now? */
    public static boolean active() {
        return active;
    }

    public static int mode() {
        return Math.floorMod(ClientSettings.INSTANCE.nightMode, NightPalette.MODES);
    }

    public static void setMode(int mode) {
        ClientSettings.INSTANCE.nightMode = Math.floorMod(mode, NightPalette.MODES);
        ClientSettings.save();
        refresh();
    }

    /** Off -> On -> Auto -> Off (the phone's Settings row). */
    public static void cycle() {
        setMode(mode() + 1);
    }

    /** "Off" / "On" / "Auto" (plus "(night now)" / "(day now)" for Auto when {@code withState}). */
    public static Component label(int mode, boolean withState) {
        Component base = Component.translatable("tcgshop.night.mode." + Math.floorMod(mode, NightPalette.MODES));
        if (!withState || Math.floorMod(mode, NightPalette.MODES) != NightPalette.AUTO) return base;
        return Component.translatable(autoNow() ? "tcgshop.night.auto_now_night" : "tcgshop.night.auto_now_day", base);
    }

    /** What Auto would show right now (independent of the current mode). */
    private static boolean autoNow() {
        var level = Minecraft.getInstance().level;
        return level != null && NightPalette.autoNight(level.getDayTime(), level.dimensionType().hasSkyLight());
    }

    /** Lang key of the value shown in the phone's Settings row. */
    public static String valueKey() {
        int m = mode();
        return m == NightPalette.AUTO ? (active ? "tcgshop.night.value.auto_night" : "tcgshop.night.value.auto_day") : "tcgshop.night.mode." + m;
    }

    // ------------------------------------------------------------------ palette

    /** Colour of a {@link NightPalette} slot for the current mode. */
    public static int color(int slot) {
        return NightPalette.get(active, slot);
    }

    /** {@code day} by day; the night colour at night (for one-off colours that have a hand-picked night variant). */
    public static int pick(int day, int night) {
        return active ? night : day;
    }

    /** At night: the dimming veil over that rectangle (draw it after the background, before the content). */
    public static void veil(GuiGraphics ctx, int x, int y, int w, int h) {
        if (active && w > 0 && h > 0) ctx.fill(x, y, x + w, y + h, NightPalette.NIGHT[NightPalette.VEIL]);
    }

    // ------------------------------------------------------------------ remap scope (light-palette screens)

    public static void beginRemap() {
        remapDepth++;
    }

    public static void endRemap() {
        if (remapDepth > 0) remapDepth--;
    }

    /** Inside a remap scope: draw with the original colours until {@link #resume()} (card art, sleeves, effects). */
    public static void pause() {
        pauseDepth++;
    }

    public static void resume() {
        if (pauseDepth > 0) pauseDepth--;
    }

    /** Should GuiGraphicsNightMixin change colours now? */
    public static boolean remapping() {
        return active && remapDepth > 0 && pauseDepth == 0;
    }

    public static int fill(int argb) {
        return remapping() ? NightPalette.surface(argb) : argb;
    }

    public static int text(int argb) {
        return remapping() ? NightPalette.ink(argb) : argb;
    }

    /** Is this screen one of ours (or the MasterBall API's) for the generic background veil? */
    public static boolean ours(Object screen) {
        String n = screen.getClass().getName();
        return n.startsWith("dev.tcgshop.") || n.startsWith("dev.masterball.");
    }
}
