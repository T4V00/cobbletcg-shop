package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.LockIcon;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: the "Not unlocked" home page: every locked app with what unlocks it and how far along the player is. The chip
 * changes the order (nearest first / A-Z / the player's own); in edit mode the arrows move a row, which makes the order
 * the player's own. Tap = the app's lock prompt (HomeGrid opens it).
 */
final class LockedPage {
    private static final int ROW = 30;
    private static final Component TITLE = Component.translatable("tcgshop.phonehome.locked").withStyle(ChatFormatting.BOLD);
    private static final Component UP = Component.literal("▲"), DOWN = Component.literal("▼");
    private static final Component[] SORT = {Component.translatable("tcgshop.phonehome.sort.own"), Component.translatable("tcgshop.phonehome.sort.near"),
            Component.translatable("tcgshop.phonehome.sort.name")};

    private List<String> view = List.of();
    private double viewAt = -1, scroll;
    private int lx, ly, lw, lh, listY, chipX, chipY, chipW;

    /** Something to show (a locked app of a hidden system does not count). */
    static boolean any(PhoneLayout l) {
        for (String k : l.locked) if (shown(k)) return true;
        return false;
    }

    private static boolean shown(String k) {
        AppDef a = PhoneAppRegistry.get(k);
        return a != null && PhoneAppRegistry.visible(a);
    }

    void dirty() { viewAt = -1; }

    private void rebuild(PhoneLayout l, double t) {
        if (viewAt >= 0 && t - viewAt < 1 && view.size() == l.locked.size()) return; // balances move slowly
        viewAt = t;
        view = l.lockedView(AppLocks::near, k -> HomeGrid.label(k).getString());
    }

    void render(GuiGraphics g, HomeGrid grid, PhoneLayout l, int x, int y, int w, int h, int mx, int my, double t, boolean edit, boolean live) {
        rebuild(l, t);
        lx = x;
        ly = y;
        lw = w;
        lh = h;
        var font = Minecraft.getInstance().font;
        boolean narrow = w < 170;
        Component sort = SORT[l.lockedSort];
        chipW = Math.min(narrow ? w - 8 : 90, Ui.chipWidth(sort));
        chipX = narrow ? x + (w - chipW) / 2 : x + w - chipW - 4;
        chipY = narrow ? y + 13 : y;
        if (narrow) Ui.text(g, TITLE, x, y, w, 12, 0xFFFFFFFF, true);
        else g.drawString(font, TITLE, x + 4, y + 2, 0xFFFFFFFF, true);
        Ui.chip(g, chipX, chipY, chipW, 12, sort, false, live && Ui.in(mx, my, chipX, chipY, chipW, 12), 0xFF6B4FD8, 0, false);
        if (live) grid.target(g, chipX, chipY, chipW, 12);
        listY = chipY + 15;
        int listH = y + h - listY, n = 0;
        for (String k : view) if (shown(k)) n++;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, n * ROW - listH)));
        g.enableScissor(x, listY, x + w, listY + listH);
        int i = 0;
        for (String k : view) {
            if (!shown(k)) continue;
            int ry = listY + i++ * ROW - (int) scroll;
            if (ry + ROW < listY || ry > listY + listH) continue;
            AppDef a = PhoneAppRegistry.get(k);
            int col = AppLocks.color(k);
            boolean hover = live && Ui.in(mx, my, x + 2, ry, w - 4, ROW - 3) && my >= listY;
            Ui.roundedGradient(g, x + 2, ry, w - 4, ROW - 3, 6, hover ? 0xE0343A52 : 0xD0262B3E, 0xD0191D2B);
            Ui.roundedOutline(g, x + 2, ry, w - 4, ROW - 3, 6, hover ? Ui.brighten(col, 40) : 0x33FFFFFF);
            HomeGrid.drawApp(g, a, l.icon(k), x + 6, ry + 4, 18, false, false);
            Ui.rounded(g, x + 6, ry + 4, 18, 18, 4, 0x90141620);
            LockIcon.draw(g, x + 11, ry + 8, 10, col);
            int tx = x + 29, tw = w - 35 - (edit ? 15 : 0);
            g.drawString(font, Ui.ellipsis(HomeGrid.label(k).getString(), tw), tx, ry + 3, 0xFFFFFFFF, false);
            small(g, AppLocks.requirement(k).getString(), tx, ry + 13, tw, 0xFFB8BED0);
            Ui.progress(g, tx, ry + 21, tw, 4, (float) AppLocks.near(k), col);
            boolean full = ry >= listY && ry + ROW - 3 <= listY + listH;
            if (live && full) grid.target(g, x + 2, ry, w - 4 - (edit ? 15 : 0), ROW - 3);
            if (edit) {
                int bx = x + w - 16;
                Ui.text(g, UP, bx, ry + 2, 12, 11, Ui.in(mx, my, bx, ry + 1, 12, 12) ? 0xFFFFFFFF : 0xFFB8BED0, false);
                Ui.text(g, DOWN, bx, ry + 14, 12, 11, Ui.in(mx, my, bx, ry + 13, 12, 12) ? 0xFFFFFFFF : 0xFFB8BED0, false);
                if (live && full) {
                    grid.target(g, bx, ry + 1, 12, 12);
                    grid.target(g, bx, ry + 13, 12, 12);
                }
            }
        }
        g.disableScissor();
    }

    /** One line at 3/4 size, cut with an ellipsis. */
    static void small(GuiGraphics g, String s, int x, int y, int w, int color) {
        var m = g.pose();
        m.pushPose();
        m.translate(x, y, 0);
        m.scale(0.75f, 0.75f, 1);
        g.drawString(Minecraft.getInstance().font, Ui.ellipsis(s, Math.round(w / 0.75f)), 0, 0, color, false);
        m.popPose();
    }

    boolean onSort(double mx, double my) { return Ui.in(mx, my, chipX, chipY, chipW, 12); }

    void nextSort(PhoneLayout l) {
        l.lockedSort = l.lockedSort == PhoneLayout.SORT_NEAR ? PhoneLayout.SORT_NAME : l.lockedSort == PhoneLayout.SORT_NAME ? PhoneLayout.SORT_OWN : PhoneLayout.SORT_NEAR;
        scroll = 0;
        dirty();
    }

    /** App of the row under the mouse, or null. */
    @Nullable
    String appAt(double mx, double my) {
        int i = rowAt(mx, my);
        if (i < 0) return null;
        for (String k : view) if (shown(k) && i-- == 0) return k;
        return null;
    }

    private int rowAt(double mx, double my) {
        if (!Ui.in(mx, my, lx + 2, listY, lw - 4, ly + lh - listY)) return -1;
        return (int) ((my - listY + (int) scroll) / ROW);
    }

    /** Edit mode: -1 / 1 when the mouse is on a row's arrow, else 0. */
    int arrowAt(double mx, double my) {
        int i = rowAt(mx, my);
        if (i < 0 || !Ui.in(mx, my, lx + lw - 16, listY, 12, ly + lh - listY)) return 0;
        int in = (int) (my - (listY + i * ROW - (int) scroll));
        return in >= 1 && in < 13 ? -1 : in >= 13 && in < 25 ? 1 : 0;
    }

    /** The order shown, for {@link PhoneLayout#moveLocked}. */
    List<String> view() { return view; }

    void scroll(double v) { scroll -= v * 24; }
}
