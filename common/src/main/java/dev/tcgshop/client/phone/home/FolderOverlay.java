package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Ui;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * 2.0.0: an open home-screen folder: a 3 x 3 panel over the dimmed home screen. Tap an app to open it, tap outside to
 * close; in edit mode the name can be renamed (click it and type) and apps dragged out or reordered (HomeGrid runs the
 * drag). Geometry of the last frame is kept for the input methods.
 * 2.4.0: a folder may hold subfolders: the title shows "Folder › Subfolder" and "‹" (or ESC) goes back up. Hidden apps
 * leave no gap: the slots on screen are {@link #items}, indexes into Folder.apps.
 */
final class FolderOverlay {
    @Nullable String id;
    boolean renaming;
    String nameEdit = "";
    double openedAt;
    // last frame
    int px, py, pw, ph, cell, is, gridX, gridY;
    /** 2.4.0: Folder.apps index of every slot shown in the last frame. */
    final java.util.List<Integer> items = new java.util.ArrayList<>();
    boolean sub;

    void open(String folderId, double now) {
        id = folderId;
        renaming = false;
        openedAt = now;
        items.clear();
    }

    /** 2.4.0: a subfolder goes back to its folder, a folder closes. */
    void up(PhoneLayout l, double now) {
        String parent = id == null ? null : l.parentOf(id);
        if (parent == null) close();
        else open(parent, now);
    }

    boolean onBack(double mx, double my) { return id != null && sub && Ui.in(mx, my, px + 4, py + 2, 16, 16); }

    /** 2.4.0: Folder.apps index of a slot; past the last one = the end of the folder. */
    int indexOf(int slot, PhoneLayout.Folder f) { return slot < items.size() ? items.get(slot) : f.apps.size(); }

    boolean onIcon(int slot, double mx, double my) {
        int ix = gridX + (slot % 3) * cell + (cell - is) / 2, iy = gridY + (slot / 3) * cell + 2;
        return Ui.in(mx, my, ix + is / 6, iy + is / 6, is * 2 / 3, is * 2 / 3);
    }

    void close() {
        id = null;
        renaming = false;
    }

    boolean isOpen() { return id != null; }

    boolean contains(double mx, double my) { return id != null && Ui.in(mx, my, px, py, pw, ph); }

    boolean onTitle(double mx, double my) { return id != null && Ui.in(mx, my, px, py, pw, 18); }

    /** Index of the folder slot under the mouse (0..8, may be past the last app), or -1. */
    int slotAt(double mx, double my) {
        if (id == null || !Ui.in(mx, my, gridX, gridY, cell * 3, cell * 3)) return -1;
        int c = (int) ((mx - gridX) / cell), r = (int) ((my - gridY) / cell);
        return Math.max(0, Math.min(2, r)) * 3 + Math.max(0, Math.min(2, c));
    }

    /**
     * Draws the folder; {@code hidden} = the app being dragged out of it (not drawn in place). Returns false if the folder
     * no longer exists (it closed).
     */
    boolean render(GuiGraphics g, PhoneLayout layout, int sx, int sy, int sw, int sh, int mouseX, int mouseY, double t, boolean edit,
                   @Nullable String hidden, int hoverSlot, boolean merge) {
        PhoneLayout.Folder f = id == null ? null : layout.folders.get(id);
        if (f == null) {
            close();
            return false;
        }
        var font = Minecraft.getInstance().font;
        float k = (float) Math.min(1, (t - openedAt) / 0.14);
        g.fill(sx, sy + 13, sx + sw, sy + sh - 8, withAlpha(0xFF05060A, 0.55f * k));
        is = Math.max(14, Math.min(Math.min(36, (sw - 64) / 3 - 14), (sh - 90) / 3 - 14));
        cell = Math.min(is + 16, (sw - 20) / 3); // 2.4.0: fits the smallest phone
        pw = cell * 3 + 16;
        ph = cell * 3 + 30;
        px = sx + (sw - pw) / 2;
        py = sy + Math.max(30, (sh - ph) / 2 - 10);
        gridX = px + 8;
        gridY = py + 22;
        Ui.rounded(g, px + 2, py + 3, pw, ph, 14, 0x60000000);
        Ui.roundedGradient(g, px, py, pw, ph, 14, 0xE0343A52, 0xE01C2030);
        Ui.roundedOutline(g, px, py, pw, ph, 14, 0x55FFFFFF);
        Component title = renaming ? Component.literal(nameEdit + ((int) (t * 2) % 2 == 0 ? "_" : " ")) : title(f, layout);
        sub = layout.parentOf(id) != null;
        int tx = px + (sub ? 20 : 6), tw = pw - (sub ? 40 : 12);
        if (edit && !renaming && onTitle(mouseX, mouseY)) Ui.rounded(g, px + 6, py + 3, pw - 12, 14, 6, 0x33FFFFFF);
        if (renaming) Ui.rounded(g, px + 6, py + 3, pw - 12, 14, 6, 0x66000000);
        HomeGrid.labelText(g, title, tx, py + 3, tw, 14, 0xFFFFFFFF);
        if (sub) {
            Ui.rounded(g, px + 4, py + 3, 14, 14, 7, Ui.in(mouseX, mouseY, px + 4, py + 2, 16, 16) ? 0x66FFFFFF : 0x2AFFFFFF);
            Ui.text(g, BACK, px + 4, py + 3, 14, 14, 0xFFFFFFFF, true);
        }
        items.clear();
        for (int k2 = 0; k2 < f.apps.size() && k2 < PhoneLayout.FOLDER_MAX; k2++) if (HomeGrid.shown(layout, f.apps.get(k2))) items.add(k2);
        for (int i = 0; i < items.size(); i++) {
            String key = f.apps.get(items.get(i));
            if (key.equals(hidden)) continue;
            int ix = gridX + (i % 3) * cell + (cell - is) / 2, iy = gridY + (i / 3) * cell + 2;
            if (edit) iy += (int) Math.round(Math.sin(t * 20 + i * 1.7));
            boolean hover = !edit && Ui.in(mouseX, mouseY, ix, iy, is, is);
            HomeGrid.drawSlot(g, layout, key, ix, iy, is, hover, !edit);
            if (HomeGrid.showLabels()) HomeGrid.labelText(g, HomeGrid.slotLabel(layout, key), ix - (cell - is) / 2, iy + is + 2, cell, 9, 0xFFFFFFFF);
        }
        if (hoverSlot >= 0) {
            int hx = gridX + (hoverSlot % 3) * cell, hy = gridY + (hoverSlot / 3) * cell;
            if (merge) Ui.rounded(g, hx + 1, hy, cell - 2, cell - 2, 6, 0x55FFFFFF);
            else Ui.roundedOutline(g, hx + 1, hy, cell - 2, cell - 2, 6, 0xAAFFFFFF);
        }
        return true;
    }

    private static final Component BACK = Component.literal("‹").withStyle(ChatFormatting.BOLD);
    private String titleName;
    private Component titleComp;

    /** The bold folder name, rebuilt only when it changes. */
    private Component title(PhoneLayout.Folder f, PhoneLayout l) {
        String parent = l.parentOf(id), n = (parent == null ? "" : name(l.folders.get(parent)) + " › ") + name(f);
        if (!n.equals(titleName)) {
            titleName = n;
            titleComp = Component.literal(n).withStyle(ChatFormatting.BOLD);
        }
        return titleComp;
    }

    static String name(PhoneLayout.Folder f) {
        if (!f.name.isEmpty()) return f.name;
        String key = "tcgshop.phonehome.folder." + f.def; // 2.4.0: default folders have their own names
        return Component.translatable(!f.def.isEmpty() && net.minecraft.client.resources.language.I18n.exists(key) ? key : "tcgshop.phonehome.folder").getString();
    }

    void startRename(PhoneLayout layout) {
        PhoneLayout.Folder f = id == null ? null : layout.folders.get(id);
        if (f == null) return;
        renaming = true;
        nameEdit = f.name;
    }

    /** Ends a rename, saving it. */
    void commitRename(PhoneLayout layout) {
        if (!renaming || id == null) return;
        renaming = false;
        layout.renameFolder(id, nameEdit);
        PhoneClientConfig.save();
    }

    boolean charTyped(char c) {
        if (!renaming) return false;
        if (c >= ' ' && c != '§' && nameEdit.length() < PhoneLayout.NAME_MAX) nameEdit += c;
        return true;
    }

    /** Backspace / Enter / ESC while renaming. */
    boolean keyPressed(int key, PhoneLayout layout) {
        if (!renaming) return false;
        if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_BACKSPACE && !nameEdit.isEmpty()) nameEdit = nameEdit.substring(0, nameEdit.length() - 1);
        else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) commitRename(layout);
        else if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE) renaming = false;
        return true;
    }
}
