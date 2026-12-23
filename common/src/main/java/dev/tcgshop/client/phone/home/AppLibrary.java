package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Ui;
import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: the always-last home page: every visible app A-Z (by its translated name), so an app removed from the home
 * screen is never lost. Tap = open; in edit mode an app that is not on the home screen shows a "+" that puts it back
 * (2.4.0: in its default place). The sorted list is rebuilt only when the apps, their visibility or the language change.
 */
final class AppLibrary {
    private final List<AppDef> sorted = new ArrayList<>();
    private int sortedApps = -1, sortedGen = -1, sortedVisible = -1;
    private double scroll;
    // last frame
    private int lx, ly, lw, lh, is, cols, cellW, rowH, listY;
    private static final Component TITLE = Component.translatable("tcgshop.phonehome.library").withStyle(ChatFormatting.BOLD);

    private List<AppDef> sorted() {
        int gen = dev.tcgshop.client.render.RenderCaches.gen();
        List<AppDef> all = PhoneAppRegistry.all();
        int vis = 0;
        for (AppDef a : all) if (PhoneAppRegistry.visible(a)) vis = vis * 31 + a.key().hashCode();
        if (all.size() != sortedApps || gen != sortedGen || vis != sortedVisible) {
            sorted.clear();
            for (AppDef a : all) if (PhoneAppRegistry.visible(a)) sorted.add(a);
            Collator c = Collator.getInstance();
            c.setStrength(Collator.PRIMARY);
            sorted.sort((a, b) -> c.compare(HomeGrid.label(a.key()).getString(), HomeGrid.label(b.key()).getString()));
            sortedApps = all.size();
            sortedGen = gen;
            sortedVisible = vis;
        }
        return sorted;
    }

    /** 2.3.0: {@code live} = this is the shown page and taps reach it (registers the controller hotspots). */
    void render(GuiGraphics g, HomeGrid grid, int x, int y, int w, int h, int iconSize, int mouseX, int mouseY, boolean edit, Set<String> placed, boolean live) {
        List<AppDef> list = sorted();
        lx = x;
        ly = y;
        lw = w;
        lh = h;
        is = Math.max(14, Math.min(iconSize, 30));
        cols = Math.max(3, Math.min(5, (w - 8) / (is + 14)));
        cellW = (w - 8) / cols;
        rowH = is + (HomeGrid.showLabels() ? 16 : 6);
        Ui.text(g, TITLE, x, y, w, 12, 0xFFFFFFFF, true);
        listY = y + 16;
        int listH = h - 16, rows = (list.size() + cols - 1) / cols;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows * rowH - listH)));
        Ui.glass(g, x + 2, listY - 2, w - 4, listH + 2, 10);
        g.enableScissor(x + 2, listY, x + w - 2, listY + listH);
        for (int i = 0; i < list.size(); i++) {
            int cx = x + 4 + (i % cols) * cellW + (cellW - is) / 2, cy = listY + 4 + (i / cols) * rowH - (int) scroll;
            if (cy + rowH < listY || cy > listY + listH) continue;
            AppDef a = list.get(i);
            boolean hover = !edit && Ui.in(mouseX, mouseY, cx, cy, is, is) && Ui.in(mouseX, mouseY, x, listY, w, listH);
            HomeGrid.drawApp(g, a, cx, cy, is, hover);
            // 2.3.0: controller hotspot, the rect appAt() tests (only rows fully inside the list)
            if (live && cy - 3 >= listY && cy + is + 3 <= listY + listH) grid.target(g, cx - 3, cy - 3, is + 6, is + 6);
            if (HomeGrid.showLabels()) HomeGrid.labelText(g, HomeGrid.label(a.key()), cx - (cellW - is) / 2, cy + is + 2, cellW, 9, 0xFFFFFFFF);
            if (edit && !placed.contains(a.key())) { // 2.4.0: placed also counts the locked ones (they have their own page)
                Ui.rounded(g, cx + is - 6, cy - 3, 10, 10, 5, 0xFF2E8A4A);
                Ui.text(g, HomeGrid.PLUS, cx + is - 6, cy - 3, 10, 10, 0xFFFFFFFF, false);
            }
        }
        g.disableScissor();
    }

    /** App under the mouse, or null. */
    @Nullable
    AppDef appAt(double mx, double my) {
        if (!Ui.in(mx, my, lx, listY, lw, lh - 16)) return null;
        List<AppDef> list = sorted;
        for (int i = 0; i < list.size(); i++) {
            int cx = lx + 4 + (i % cols) * cellW + (cellW - is) / 2, cy = listY + 4 + (i / cols) * rowH - (int) scroll;
            if (Ui.in(mx, my, cx - 3, cy - 3, is + 6, is + 6)) return list.get(i);
        }
        return null;
    }

    boolean contains(double mx, double my) { return Ui.in(mx, my, lx, ly, lw, lh); }

    void scroll(double v) { scroll -= v * 24; }
}
