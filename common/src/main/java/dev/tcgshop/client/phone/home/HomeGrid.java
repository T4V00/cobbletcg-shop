package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.phone.PhoneTier;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * 2.0.0: the phone home screen grid: pages of 4 x 4 apps (page 0: 3 x 4 under the widgets), page dots, the dock and the
 * App Library as the last page. Swipe (drag), wheel, arrow keys or the dots change pages with an eased slide. Hold an
 * icon 0.6 s (or Settings -> Home screen) for edit mode: icons wiggle and can be dragged between slots, pages (hold at
 * the screen edge) and the dock; dropped on another app they make a folder (dropped on a folder they join it); "-"
 * takes an app off the home screen (it stays in the App Library). The layout is {@link PhoneClientConfig#layout()},
 * saved on every change. One instance per phone screen; nothing here allocates per frame in the steady state.
 * <p>
 * 2.4.0: folders inside folders, the "Not unlocked" page ({@link LockedPage}) before the App Library, "new" dots, a
 * compact page 0 on small phones, and "carry" editing: in edit mode a tap picks an icon up and the next tap puts it down
 * (the way the keyboard and the controller move icons; {@link #targets()} are the rectangles they jump between).
 */
public final class HomeGrid {
    /** What the phone screen provides. */
    public interface Host {
        /** Opens an app (lock prompt, panel, built-in...). */
        void open(String key);

        /** Draws the page-0 widgets (clock, register, reputation, collection) shifted by dx (pose already translated). */
        void header(GuiGraphics g);

        /** A UI sound (the host applies the haptics option). */
        void sound(SoundEvent e, float pitch);
    }

    static final Component PLUS = Component.literal("+").withStyle(ChatFormatting.BOLD);
    private static final Component MINUS = Component.literal("–").withStyle(ChatFormatting.BOLD), MOVE = Component.literal("↔");
    private static final Component DONE = Component.translatable("tcgshop.phonehome.done");
    private static final Component HINT = Component.translatable("tcgshop.phonehome.edit_hint"), HINT_CARRY = Component.translatable("tcgshop.phonehome.carry_hint");
    private static final double LONG_PRESS = 0.6, EDGE_FLIP = 0.55, FOLDER_OPEN = 0.7, FOLDER_OUT = 0.35;

    private final Host host;
    private final FolderOverlay folder = new FolderOverlay();
    private final AppLibrary library = new AppLibrary();
    private final LockedPage lockedPage = new LockedPage();

    private int page;
    private float pageF;
    private double lastFrame = -1;
    private boolean edit;
    // press / swipe / drag
    private boolean pressed, moved, longFired, swiping, dragging;
    /** 2.4.0: the dragged icon was picked up with a tap: it follows the mouse until the next click. */
    private boolean carry;
    private double pressX, pressY, pressAt, swipeDx, mouseX, mouseY, edgeSince = -1;
    /** 2.4.0: dragging: since when the mouse rests on a folder / is outside the open one. */
    private double hoverSince = -1, outSince = -1;
    private String hoverFolder = "";
    private @Nullable PhoneLayout.Loc pressLoc, dragFrom;
    private @Nullable AppDef pressLib;
    private @Nullable String pressLocked;
    private String dragKey = "";
    private int pressDot = -1;
    // geometry of the last frame
    private int sx, sy, sw, sh, is, gap, top0, top1, row0, row1, ds, dockY, dotsY;
    private boolean lockedShown;
    // drop target while dragging
    private @Nullable PhoneLayout.Loc dropLoc;
    private boolean dropMerge;
    private int dropFolderSlot = -1;
    /** Apps on the home screen or the locked page (App Library "+" badges), rebuilt only after a change of the layout. */
    private Set<String> placed;
    private PhoneLayout placedOf;
    private boolean placedDirty = true;

    public HomeGrid(Host host) {
        this.host = host;
        ICONS.clear(); // per phone screen, like the 1.4.0 icon cache
    }

    public boolean editing() { return edit; }

    /** 2.4.0: small phones get a short page-0 header (clock and day only), so the icons never reach the dock. */
    public static boolean compact(int sh) { return sh < 300; }

    /** 2.3.0: something covers the home screen (the locked-app prompt): no controller hotspots this frame. */
    private boolean hotspotsOff;

    public void blockHotspots(boolean off) { hotspotsOff = off; }

    /** 2.4.0: clickable rectangles {x, y, w, h} of the last frame (keyboard focus; the controller gets the same ones). */
    public List<int[]> targets() { return targets; }

    private final List<int[]> targets = new java.util.ArrayList<>();

    /** Registers a clickable rectangle of this frame. */
    void target(GuiGraphics g, int x, int y, int w, int h) {
        targets.add(new int[]{x, y, w, h});
        dev.tcgshop.client.gamepad.Hotspots.add(g, x, y, w, h);
    }

    public void enterEdit() {
        if (edit || PhoneClient.basic) return; // 2.4.0: a Basic Phone has nothing to arrange
        edit = true;
        host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.4f);
    }

    public void exitEdit() {
        if (!edit) return;
        edit = false;
        stopDrag();
        folder.commitRename(layout());
        PhoneLayout l = layout();
        l.trimEmptyPages();
        page = Math.min(page, pageCount() - 1);
        PhoneClientConfig.save();
        placedDirty = true;
    }

    private static PhoneLayout layout() { return PhoneClientConfig.shown(); }

    private int pageCount() { return layout().pages.size() + (lockedShown ? 2 : 1); } // + Not unlocked, App Library

    /** 2.4.0: the "Not unlocked" page, or -2 when everything is unlocked. */
    private int lockedPageIndex() { return lockedShown ? layout().pages.size() : -2; }

    private int libraryPage() { return pageCount() - 1; }

    private static double now() { return System.nanoTime() / 1e9; }

    /** 2.4.0: is there something to draw in that slot? (a hidden app keeps its slot; a folder of hidden apps is hidden). */
    static boolean shown(PhoneLayout l, String slot) {
        if (slot.isEmpty()) return false;
        if (PhoneLayout.isFolder(slot)) {
            PhoneLayout.Folder f = l.folders.get(PhoneLayout.folderId(slot));
            if (f != null) for (String k : f.apps) if (shown(l, k)) return true;
            return false;
        }
        AppDef a = PhoneAppRegistry.get(slot);
        return a != null && PhoneAppRegistry.visible(a);
    }

    // ------------------------------------------------------------------ render

    public void render(GuiGraphics g, int sx, int sy, int sw, int sh, int mx, int my, double t) {
        this.sx = sx;
        this.sy = sy;
        this.sw = sw;
        this.sh = sh;
        mouseX = mx;
        mouseY = my;
        targets.clear();
        if (!dragging && PhoneClientConfig.syncLocks()) { // 2.4.0
            placedDirty = true;
            lockedPage.dirty();
        }
        PhoneLayout l = layout();
        boolean onLibrary = page == libraryPage();
        lockedShown = !PhoneClient.basic && LockedPage.any(l);
        if (onLibrary) page = libraryPage();
        int n = pageCount();
        page = Math.max(0, Math.min(page, n - 1));
        // geometry
        ds = Math.min(28, (sw - 60) / 4);
        dockY = sy + sh - ds - 18;
        dotsY = dockY - 13;
        top0 = sy + (compact(sh) ? 52 : 150);
        top1 = sy + 26;
        int bottom = dotsY - 4;
        is = Math.max(12, Math.min(Math.min(40, (sw - 50) / 4), Math.min((bottom - top0) / 3 - 18, (bottom - top1) / 4 - 18)));
        gap = (sw - 4 * is) / 5;
        row0 = Math.max(is + 14, (bottom - top0) / 3);
        row1 = Math.max(is + 14, (bottom - top1) / 4);
        // eased slide towards the page (frame-rate independent)
        double dt = lastFrame < 0 ? 1 : Math.min(0.1, t - lastFrame);
        lastFrame = t;
        pageF += (float) ((page - pageF) * Math.min(1, dt * 14));
        if (Math.abs(page - pageF) < 0.002f) pageF = page;
        // long press
        if (pressed && !moved && !longFired && t - pressAt >= LONG_PRESS) {
            longFired = true;
            enterEdit();
            if (edit && pressLoc != null) startDrag(pressLoc); // hold an icon: edit mode and it follows the mouse
        }
        // edge flip while dragging
        if (dragging) edgeFlip(t);
        float view = pageF - (swiping ? (float) (swipeDx / Math.max(1, sw)) : 0);
        for (int p = (int) Math.floor(view); p <= (int) Math.ceil(view); p++) {
            if (p < 0 || p >= n) continue;
            int dx = Math.round((p - view) * sw);
            if (Math.abs(dx) >= sw) continue;
            boolean live = p == page && !swiping && !dragging && !folder.isOpen() && !hotspotsOff;
            int hx = p == page && !swiping ? mx : -9999;
            if (p == libraryPage()) library.render(g, this, sx + dx + 6, top1 - 10, sw - 12, bottom - top1 + 6, is, hx, my, edit, placed(l), live);
            else if (p == lockedPageIndex()) lockedPage.render(g, this, l, sx + dx + 6, top1 - 10 + (edit ? 6 : 0), sw - 12, bottom - top1 + 6 - (edit ? 6 : 0), hx, my, t, edit, live);
            else drawPage(g, l, p, dx, mx, my, t);
        }
        drawDots(g, n);
        drawDock(g, l, mx, my, t);
        boolean open = !swiping && !folder.isOpen() && !hotspotsOff;
        if (open) dotTargets(g, n); // 2.3.0
        // the drop target under a dragged icon
        computeDrop(l, t);
        if (edit) {
            int bw = Ui.chipWidth(DONE), bx = sx + sw - bw - 8;
            Ui.chip(g, bx, sy + 15, bw, 12, DONE, true, Ui.in(mx, my, bx, sy + 15, bw, 12), 0xFF2E8A4A, 0, false);
            if (open) target(g, bx, sy + 15, bw, 12);
            if (page > 0 && page < l.pages.size() || dragging) labelText(g, dragging && carry ? HINT_CARRY : HINT, sx + 6, sy + 15, sw - bw - 18, 12, 0xFFD8DCF0);
        }
        if (dragging && open) slotTargets(g, l);
        if (dragging && dropLoc != null && !folder.isOpen()) highlight(g, dropLoc, dropMerge);
        if (folder.isOpen()) {
            boolean own = dragging && dragFrom != null && dragFrom.kind() == PhoneLayout.Loc.IN_FOLDER && dragFrom.folder().equals(folder.id);
            if (folder.render(g, l, sx, sy, sw, sh, mx, my, t, edit, own ? dragKey : null, dragging ? dropFolderSlot : -1, dropMerge) && !hotspotsOff)
                folderTargets(g, l); // 2.3.0
        }
        if (dragging) {
            var m = g.pose();
            m.pushPose();
            m.translate(0, 0, 200);
            int dsz = is + 4;
            drawSlot(g, l, dragKey, mx - dsz / 2, my - dsz / 2, dsz, true, false);
            m.popPose();
        }
    }

    private boolean dragged(int kind, int p, int i) {
        return dragging && dragFrom != null && dragFrom.kind() == kind && dragFrom.page() == p && dragFrom.index() == i;
    }

    private void drawPage(GuiGraphics g, PhoneLayout l, int p, int dx, int mx, int my, double t) {
        if (p == 0) {
            var m = g.pose();
            m.pushPose();
            m.translate(dx, 0, 0);
            host.header(g);
            m.popPose();
        }
        List<String> slots = l.pages.get(p);
        boolean labels = showLabels();
        boolean live = p == page && !swiping && !dragging && !folder.isOpen();
        for (int i = 0; i < slots.size(); i++) {
            String s = slots.get(i);
            if (!shown(l, s) || dragged(PhoneLayout.Loc.PAGE, p, i)) continue; // invisible apps keep their slot
            int ix = slotX(i) + dx, iy = slotY(p, i);
            if (edit) iy += (int) Math.round(Math.sin(t * 20 + i * 1.7));
            boolean hover = live && !edit && Ui.in(mx, my, ix, iy, is, is);
            drawSlot(g, l, s, ix, iy, is, hover, !edit);
            if (labels) labelText(g, slotLabel(l, s), ix - gap / 2, iy + is + 3, is + gap, 10, PhoneLayout.isFolder(s) || PhoneClient.appUnlocked(s) ? 0xFFFFFFFF : 0xFF8A8FA8);
            boolean badge = edit && !PhoneLayout.isFixed(s); // 2.4.0: the fixed apps have no remove badge, folders have a move one
            if (badge) editBadge(g, s, ix, iy, mx, my);
            if (live && !hotspotsOff) { // 2.3.0: controller: the icon (onIcon rect) and, in edit mode, its badge
                target(g, slotX(i) - 3, slotY(p, i) - 3, is + 6, is + 16);
                if (badge) target(g, slotX(i) - 4, slotY(p, i) - 4, 10, 10);
            }
        }
    }

    private void drawDock(GuiGraphics g, PhoneLayout l, int mx, int my, double t) {
        Ui.glass(g, sx + 10, dockY - 5, sw - 20, ds + 10, Math.min(14, (ds + 10) / 2));
        boolean live = !swiping && !dragging && !folder.isOpen();
        for (int i = 0; i < l.dock.size(); i++) {
            String k = l.dock.get(i);
            if (!shown(l, k) || dragged(PhoneLayout.Loc.DOCK_SLOT, 0, i)) continue;
            int x = dockX(i), y = dockY + (edit ? (int) Math.round(Math.sin(t * 20 + i * 2.3)) : 0);
            drawSlot(g, l, k, x, y, ds, live && !edit && Ui.in(mx, my, x, y, ds, ds), !edit);
            boolean badge = edit && !PhoneLayout.isFixed(k);
            if (badge) editBadge(g, k, x, y, mx, my);
            if (live && !hotspotsOff) { // 2.3.0: controller hotspots (onIcon / badgeAt rects)
                target(g, dockX(i) - 2, dockY - 2, ds + 4, ds + 4);
                if (badge) target(g, dockX(i) - 4, dockY - 4, 10, 10);
            }
        }
    }

    private void drawDots(GuiGraphics g, int n) {
        int w = n * 9, x0 = sx + (sw - w) / 2;
        boolean news = newOnOtherPage();
        Draw.managed(g, () -> {
            for (int i = 0; i < n; i++) {
                int cx = x0 + i * 9 + 4;
                int c = i == page ? 0xFFFFFFFF : 0x66FFFFFF;
                if (i == n - 1) { // the App Library: a small square
                    g.fill(cx - 2, dotsY - 2, cx + 2, dotsY + 2, c);
                    g.fill(cx - 1, dotsY - 1, cx + 1, dotsY + 1, i == page ? 0xFF6B4FD8 : 0x33000000);
                } else if (i == lockedPageIndex()) { // 2.4.0: Not unlocked: a tiny padlock
                    g.fill(cx - 2, dotsY - 1, cx + 3, dotsY + 3, c);
                    g.fill(cx - 1, dotsY - 3, cx + 2, dotsY - 2, c);
                    g.fill(cx - 1, dotsY - 2, cx, dotsY - 1, c);
                    g.fill(cx + 1, dotsY - 2, cx + 2, dotsY - 1, c);
                } else dev.tcgshop.client.binder.StylePainter.circle(g, cx, dotsY, 2, news && i != page && pageFresh(i) ? NEW : c);
            }
        });
    }

    private boolean newOnOtherPage() { return !layout().fresh.isEmpty(); }

    private boolean pageFresh(int p) {
        PhoneLayout l = layout();
        for (String s : l.pages.get(p)) if (!s.isEmpty() && l.isFresh(s)) return true;
        return false;
    }

    /** 2.3.0: controller hotspots for the page dots (the cells dotAt() tests). */
    private void dotTargets(GuiGraphics g, int n) {
        int x0 = sx + (sw - n * 9) / 2;
        for (int i = 0; i < n; i++) target(g, x0 + i * 9, dotsY - 4, 9, 8);
    }

    /** 2.4.0: carrying an icon: every slot of the page and the dock (its middle merges, the edge on its left swaps). */
    private void slotTargets(GuiGraphics g, PhoneLayout l) {
        if (page < l.pages.size()) for (int i = 0; i < l.pages.get(page).size(); i++) {
            int x = slotX(i), y = slotY(page, i);
            target(g, x, y, is, is);
            if (!l.pages.get(page).get(i).isEmpty()) target(g, x - gap / 2, y, Math.max(3, gap / 2), is);
        }
        if (!PhoneLayout.isFolder(dragKey)) for (int i = 0; i < PhoneLayout.DOCK; i++) target(g, dockX(i), dockY, ds, ds);
    }

    /** 2.3.0: hotspots of an open folder: its apps (slotAt cells), "‹" and, in edit mode, the name (rename). */
    private void folderTargets(GuiGraphics g, PhoneLayout l) {
        PhoneLayout.Folder f = folder.id == null ? null : l.folders.get(folder.id);
        if (f == null) return;
        if (folder.sub && !dragging) target(g, folder.px + 4, folder.py + 2, 16, 16);
        if (edit && !dragging) target(g, folder.px + 22, folder.py + 2, folder.pw - 44, 16);
        int n = Math.min(PhoneLayout.FOLDER_MAX, folder.items.size() + (dragging ? 1 : 0));
        for (int i = 0; i < n; i++) {
            int x = folder.gridX + (i % 3) * folder.cell, y = folder.gridY + (i / 3) * folder.cell;
            if (dragging) {
                target(g, x + 4, y, folder.cell - 4, folder.cell);
                target(g, x, y, 4, folder.cell);
            } else target(g, x, y, folder.cell, folder.cell);
        }
    }

    /** Edit mode, top left: "-" (take the app off the home screen) or, on a folder, a handle that picks it up (2.4.0). */
    private void editBadge(GuiGraphics g, String slot, int x, int y, int mx, int my) {
        boolean h = Ui.in(mx, my, x - 4, y - 4, 10, 10), f = PhoneLayout.isFolder(slot);
        Ui.rounded(g, x - 4, y - 4, 10, 10, 5, h ? f ? 0xFF2D7DD2 : 0xFFE53935 : 0xEE3A3F55);
        Ui.text(g, f ? MOVE : MINUS, x - 4, y - 4, 10, 10, 0xFFFFFFFF, false);
    }

    private void highlight(GuiGraphics g, PhoneLayout.Loc at, boolean merge) {
        int x, y, s;
        if (at.kind() == PhoneLayout.Loc.DOCK_SLOT) { x = dockX(at.index()); y = dockY; s = ds; }
        else if (at.kind() == PhoneLayout.Loc.PAGE && at.page() == page) { x = slotX(at.index()); y = slotY(at.page(), at.index()); s = is; }
        else return;
        if (merge) Ui.rounded(g, x - 4, y - 4, s + 8, s + 8, Math.max(3, s / 4) + 4, 0x55FFFFFF);
        else Ui.roundedOutline(g, x - 3, y - 3, s + 6, s + 6, Math.max(3, s / 4) + 3, 0xCCFFFFFF);
    }

    private Set<String> placed(PhoneLayout l) {
        if (placed == null || placedDirty || placedOf != l) {
            placed = l.placed();
            placed.addAll(l.locked); // 2.4.0
            placedOf = l;
            placedDirty = false;
        }
        return placed;
    }

    private int slotX(int i) { return sx + gap + (i % 4) * (is + gap); }

    private int slotY(int p, int i) { return (p == 0 ? top0 : top1) + (i / 4) * (p == 0 ? row0 : row1); }

    private int dockX(int i) { return sx + 10 + (sw - 20) * (2 * i + 1) / 8 - ds / 2; }

    // ------------------------------------------------------------------ hit tests

    /** The page / dock slot under the mouse on the current page (empty slots too), or null; merge = over the icon itself. */
    @Nullable
    private PhoneLayout.Loc slotAt(double mx, double my, boolean[] merge) {
        PhoneLayout l = layout();
        merge[0] = false;
        if (Ui.in(mx, my, sx + 10, dockY - 6, sw - 20, ds + 12)) {
            int best = -1;
            double bd = Double.MAX_VALUE;
            for (int i = 0; i < PhoneLayout.DOCK; i++) {
                double d = Math.abs(mx - (dockX(i) + ds / 2.0));
                if (d < bd) { bd = d; best = i; }
            }
            return best < 0 ? null : PhoneLayout.Loc.dock(best);
        }
        if (page >= l.pages.size()) return null;
        int cap = PhoneLayout.capacity(page), rh = page == 0 ? row0 : row1;
        for (int i = 0; i < cap; i++) {
            int x = slotX(i), y = slotY(page, i);
            if (Ui.in(mx, my, x - gap / 2, y - 4, is + gap, rh)) {
                merge[0] = Ui.in(mx, my, x + is / 6, y + is / 6, is * 2 / 3, is * 2 / 3);
                return PhoneLayout.Loc.page(page, i);
            }
        }
        return null;
    }

    private final boolean[] mergeOut = new boolean[1];

    private void computeDrop(PhoneLayout l, double t) {
        dropLoc = null;
        dropMerge = false;
        dropFolderSlot = -1;
        if (!dragging || dragFrom == null) return;
        if (folder.isOpen()) {
            PhoneLayout.Folder f = l.folders.get(folder.id);
            if (f == null) return;
            if (!folder.contains(mouseX, mouseY)) { // 2.4.0: resting outside goes up one level at a time
                if (outSince < 0) outSince = t;
                if (t - outSince >= FOLDER_OUT) folderUp(l);
                return;
            }
            outSince = -1;
            int sl = folder.slotAt(mouseX, mouseY);
            if (sl < 0) return;
            sl = Math.min(sl, folder.items.size());
            PhoneLayout.Loc at = PhoneLayout.Loc.folder(folder.id, folder.indexOf(sl, f));
            if (at.equals(dragFrom)) return;
            boolean own = dragFrom.kind() == PhoneLayout.Loc.IN_FOLDER && dragFrom.folder().equals(folder.id);
            dropMerge = sl < folder.items.size() && folder.onIcon(sl, mouseX, mouseY) && l.canMerge(dragFrom, at);
            if (!dropMerge && !own && (!l.canEnter(dragKey, folder.id) || f.apps.size() >= PhoneLayout.FOLDER_MAX)) return;
            dropLoc = at;
            dropFolderSlot = sl;
            hoverOpen(l, dropMerge ? l.get(at) : "", t);
            return;
        }
        PhoneLayout.Loc at = slotAt(mouseX, mouseY, mergeOut);
        if (at == null || at.equals(dragFrom)) {
            hoverOpen(l, "", t);
            return;
        }
        dropLoc = at;
        dropMerge = mergeOut[0] && l.canMerge(dragFrom, at);
        hoverOpen(l, dropMerge ? l.get(at) : "", t);
    }

    /** 2.4.0: a folder the dragged icon rests on opens. */
    private void hoverOpen(PhoneLayout l, String target, double t) {
        if (carry || !PhoneLayout.isFolder(target)) target = "";
        if (!target.equals(hoverFolder)) {
            hoverFolder = target;
            hoverSince = t;
        }
        if (target.isEmpty() || t - hoverSince < FOLDER_OPEN) return;
        openFolder(PhoneLayout.folderId(target), t);
        dropLoc = null;
        dropFolderSlot = -1;
    }

    private void openFolder(String id, double t) {
        folder.open(id, t);
        hoverFolder = "";
        outSince = -1;
        host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.1f);
    }

    private void folderUp(PhoneLayout l) {
        folder.commitRename(l);
        folder.up(l, now());
        outSince = -1;
        host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 0.9f);
    }

    private void edgeFlip(double t) {
        boolean left = mouseX < sx + 10, right = mouseX > sx + sw - 10;
        if (folder.isOpen() || !(left || right) || mouseX < sx - 40 || mouseX > sx + sw + 40) {
            edgeSince = -1;
            return;
        }
        if (edgeSince < 0) edgeSince = t;
        if (t - edgeSince < EDGE_FLIP) return;
        edgeSince = t;
        dragFlip(left ? -1 : 1);
    }

    /** Turns the page under the dragged icon. */
    private void dragFlip(int dir) {
        PhoneLayout l = layout();
        if (PhoneLayout.isFixed(dragKey) && page == 0 && dir > 0) { // 2.4.0
            fixedNotice();
            return;
        }
        if (dir < 0) {
            if (page == 0) return;
            page--;
        } else {
            if (page >= l.pages.size()) return; // Not unlocked / App Library: no slots after them
            if (page + 1 >= l.pages.size()) { // past the last page: a new one, unless the last is still empty
                int last = l.pages.size() - 1;
                boolean empty = true;
                for (int i = 0; i < l.pages.get(last).size(); i++) if (!l.pages.get(last).get(i).isEmpty() && !dragged(PhoneLayout.Loc.PAGE, last, i)) { empty = false; break; }
                if (empty || !l.addPage()) return;
            }
            page++;
        }
        host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 0.8f);
    }

    private double noticeAt = -10;

    /** 2.4.0: why the main apps do not leave the first page. */
    private void fixedNotice() {
        if (now() - noticeAt < 4) return;
        noticeAt = now();
        AppDef a = PhoneAppRegistry.get(dragKey);
        dev.tcgshop.client.phone.PhoneNotices.push(dev.tcgshop.client.phone.PhoneNotices.Kind.INFO, Component.translatable("tcgshop.phonehome.fixed.title"),
                Component.translatable("tcgshop.phonehome.fixed"), a == null ? ItemStack.EMPTY : iconOf(a));
    }

    // ------------------------------------------------------------------ input

    /** Inside the home content (the phone forwards here first while the home screen is shown). */
    public boolean mouseClicked(double mx, double my, int button) {
        PhoneLayout l = layout();
        if (!Ui.in(mx, my, sx, sy + 13, sw, sh - 23)) {
            if (dragging) { stopDrag(); return true; }
            if (folder.isOpen()) { folder.commitRename(l); folder.close(); return true; }
            return false;
        }
        mouseX = mx;
        mouseY = my;
        if (button != 0) {
            if (dragging) stopDrag();
            return true;
        }
        if (carry && dragging) { // 2.4.0: the carried icon is put down (outside an open folder: one level up)
            if (folder.isOpen() && !folder.contains(mx, my)) folderUp(l);
            else if (!folder.isOpen() && dotAt(mx, my) >= 0) {
                int to = dotAt(mx, my);
                if (to < l.pages.size() && !(PhoneLayout.isFixed(dragKey) && to > 0)) page = to;
            } else drop();
            return true;
        }
        if (folder.isOpen()) {
            if (!folder.contains(mx, my)) {
                folder.commitRename(l);
                folder.close();
                return true;
            }
            if (folder.onBack(mx, my)) { // 2.4.0
                folderUp(l);
                return true;
            }
            if (edit && folder.onTitle(mx, my)) {
                if (!folder.renaming) folder.startRename(l);
                return true;
            }
            folder.commitRename(l);
            int sl = folder.slotAt(mx, my);
            press(mx, my, sl >= 0 && sl < folder.items.size() ? PhoneLayout.Loc.folder(folder.id, folder.items.get(sl)) : null);
            return true;
        }
        if (edit) {
            int bw = Ui.chipWidth(DONE);
            if (Ui.in(mx, my, sx + sw - bw - 8, sy + 15, bw, 12)) {
                exitEdit();
                return true;
            }
            PhoneLayout.Loc at = badgeAt(mx, my, l);
            if (at != null) {
                if (PhoneLayout.isFolder(l.get(at))) { // 2.4.0: a folder's handle
                    startDrag(at);
                    carry = true;
                } else if (l.remove(at)) {
                    changed();
                    host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 0.7f);
                }
                return true;
            }
        }
        pressDot = dotAt(mx, my);
        if (pressDot >= 0) {
            page = pressDot;
            return true;
        }
        boolean dock = Ui.in(mx, my, sx + 10, dockY - 6, sw - 20, ds + 12);
        if (page == lockedPageIndex() && !dock) { // 2.4.0
            if (lockedPage.onSort(mx, my)) {
                lockedPage.nextSort(l);
                PhoneClientConfig.save();
                return true;
            }
            String k = lockedPage.appAt(mx, my);
            int dir = edit ? lockedPage.arrowAt(mx, my) : 0;
            if (k != null && dir != 0) {
                if (l.moveLocked(lockedPage.view(), k, dir)) {
                    lockedPage.dirty();
                    PhoneClientConfig.save();
                    host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.0f);
                }
                return true;
            }
            press(mx, my, null);
            pressLocked = k;
            return true;
        }
        PhoneLayout.Loc at = null;
        if (page < l.pages.size() || dock) {
            at = slotAt(mx, my, mergeOut);
            if (at != null && (!shown(l, l.get(at)) || !onIcon(at, mx, my))) at = null; // only a press on an icon picks it
        }
        press(mx, my, at);
        pressLib = at == null && page == libraryPage() ? library.appAt(mx, my) : null;
        return true;
    }

    private void changed() {
        PhoneClientConfig.save();
        placedDirty = true;
    }

    private boolean onIcon(PhoneLayout.Loc at, double mx, double my) {
        if (at.kind() == PhoneLayout.Loc.DOCK_SLOT) return Ui.in(mx, my, dockX(at.index()) - 2, dockY - 2, ds + 4, ds + 4);
        return Ui.in(mx, my, slotX(at.index()) - 3, slotY(at.page(), at.index()) - 3, is + 6, is + 16);
    }

    private void press(double mx, double my, @Nullable PhoneLayout.Loc at) {
        pressed = true;
        moved = false;
        longFired = false;
        swiping = false;
        swipeDx = 0;
        pressX = mx;
        pressY = my;
        pressAt = now();
        pressLoc = at;
        pressLib = null;
        pressLocked = null;
    }

    /** The slot whose edit badge ("-" or a folder's handle) is under the mouse. */
    @Nullable
    private PhoneLayout.Loc badgeAt(double mx, double my, PhoneLayout l) {
        for (int i = 0; i < l.dock.size(); i++)
            if (shown(l, l.dock.get(i)) && !PhoneLayout.isFixed(l.dock.get(i)) && Ui.in(mx, my, dockX(i) - 4, dockY - 4, 10, 10)) return PhoneLayout.Loc.dock(i);
        if (page >= l.pages.size()) return null;
        List<String> slots = l.pages.get(page);
        for (int i = 0; i < slots.size(); i++) {
            String s = slots.get(i);
            if (!shown(l, s) || PhoneLayout.isFixed(s)) continue;
            if (Ui.in(mx, my, slotX(i) - 4, slotY(page, i) - 4, 10, 10)) return PhoneLayout.Loc.page(page, i);
        }
        return null;
    }

    private int dotAt(double mx, double my) {
        int n = pageCount(), w = n * 9, x0 = sx + (sw - w) / 2;
        if (!Ui.in(mx, my, x0, dotsY - 4, w, 8)) return -1;
        return Math.max(0, Math.min(n - 1, (int) ((mx - x0) / 9)));
    }

    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        mouseX = mx;
        mouseY = my;
        if (dragging) return true;
        if (!pressed) return false;
        if (!moved && (Math.abs(mx - pressX) > 4 || Math.abs(my - pressY) > 4)) moved = true;
        if (!moved) return true;
        if (edit && pressLoc != null) {
            startDrag(pressLoc);
            return true;
        }
        if (!folder.isOpen() && Math.abs(mx - pressX) > Math.abs(my - pressY) || swiping) {
            swiping = true;
            swipeDx = mx - pressX;
            if (page == 0 && swipeDx > 0 || page == pageCount() - 1 && swipeDx < 0) swipeDx *= 0.3; // rubber band at the ends
        }
        return true;
    }

    public boolean mouseReleased(double mx, double my, int button) {
        mouseX = mx;
        mouseY = my;
        if (dragging) {
            pressed = false;
            if (!carry) drop();
            return true;
        }
        if (!pressed) return false;
        pressed = false;
        if (swiping) {
            swiping = false;
            float shift = (float) (swipeDx / Math.max(1, sw));
            pageF -= shift; // continue the slide from where the finger left it
            if (swipeDx < -sw / 6.0 && page < pageCount() - 1) page++;
            else if (swipeDx > sw / 6.0 && page > 0) page--;
            swipeDx = 0;
            return true;
        }
        if (moved || longFired) return true;
        tap();
        return true;
    }

    private void tap() {
        PhoneLayout l = layout();
        if (pressLocked != null) { // 2.4.0: what unlocks it (or, for the Empire app, its progress page)
            if (!edit) host.open(pressLocked);
            return;
        }
        if (pressLib != null) {
            String k = pressLib.key();
            if (edit) {
                if (!placed(l).contains(k)) {
                    l.placeDefault(k); // 2.4.0: back to its folder
                    changed();
                    host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.2f);
                }
            } else host.open(k);
            return;
        }
        if (pressLoc == null) return;
        String s = l.get(pressLoc);
        if (s.isEmpty()) return;
        if (PhoneLayout.isFolder(s)) {
            openFolder(PhoneLayout.folderId(s), now());
            return;
        }
        if (edit) { // 2.4.0: a tap picks it up, the next one puts it down
            startDrag(pressLoc);
            carry = true;
            return;
        }
        if (pressLoc.kind() == PhoneLayout.Loc.IN_FOLDER) folder.close();
        host.open(s);
    }

    private void startDrag(PhoneLayout.Loc from) {
        String s = layout().get(from);
        if (s.isEmpty()) return;
        dragging = true;
        carry = false;
        dragFrom = from;
        dragKey = s;
        edgeSince = hoverSince = outSince = -1;
        hoverFolder = "";
        host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.3f);
    }

    private void stopDrag() {
        dragging = carry = false;
        dragFrom = null;
        dragKey = "";
        edgeSince = -1;
        dropLoc = null;
        dropFolderSlot = -1;
    }

    private void drop() {
        PhoneLayout l = layout();
        computeDrop(l, now());
        boolean done = false;
        if (dragFrom != null && dropLoc != null) {
            done = dropMerge ? l.merge(dragFrom, dropLoc) : l.move(dragFrom, dropLoc);
            if (!done && (PhoneLayout.isFixed(dragKey) || PhoneLayout.isFixed(l.get(dropLoc)))) fixedNotice();
        }
        stopDrag();
        if (done) {
            changed();
            host.sound(dev.tcgshop.TcgSounds.PHONE_TAP, 1.0f);
        }
    }

    public boolean mouseScrolled(double mx, double my, double v) {
        if (folder.isOpen()) return true;
        if (page == libraryPage() && library.contains(mx, my)) {
            library.scroll(v);
            return true;
        }
        if (page == lockedPageIndex() && my < dotsY - 4) { // 2.4.0
            lockedPage.scroll(v);
            return true;
        }
        if (dragging) dragFlip(v < 0 ? 1 : -1);
        else if (v < 0 && page < pageCount() - 1) page++;
        else if (v > 0 && page > 0) page--;
        return true;
    }

    public boolean keyPressed(int key) {
        PhoneLayout l = layout();
        if (folder.keyPressed(key, l)) return true;
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            if (folder.isOpen()) { folderUp(l); return true; } // 2.4.0: a subfolder goes back to its folder; carrying, the icon comes along
            if (dragging) { stopDrag(); return true; }
            if (edit) { exitEdit(); return true; }
            return false;
        }
        // 2.3.0: PAGE_UP / PAGE_DOWN (controller LB / RB) turn the page too
        boolean left = key == GLFW.GLFW_KEY_LEFT || key == GLFW.GLFW_KEY_PAGE_UP, right = key == GLFW.GLFW_KEY_RIGHT || key == GLFW.GLFW_KEY_PAGE_DOWN;
        if ((left || right) && folder.isOpen()) return true;
        if ((left || right) && dragging) { dragFlip(left ? -1 : 1); return true; }
        if (left && page > 0) { page--; return true; }
        if (right && page < pageCount() - 1) { page++; return true; }
        return false;
    }

    /** 2.4.0: a folder name is being typed (the keyboard focus must not take the keys). */
    public boolean typing() { return folder.renaming; }

    public boolean charTyped(char c) { return folder.charTyped(c); }

    /** The phone is closing or leaving the home screen: finish edits. */
    public void onLeave() {
        stopDrag();
        pressed = false;
        swiping = false;
        folder.commitRename(layout());
        folder.close();
        if (edit) exitEdit();
    }

    // ------------------------------------------------------------------ icons (shared with the folder, the library and the picker)

    private static final Map<String, ItemStack> ICONS = new HashMap<>(), SPEC_ITEMS = new HashMap<>();
    private static final Map<String, Component> LABELS = new HashMap<>();
    private static final Map<PhoneLayout.Folder, String> FOLDER_LABEL_NAME = new java.util.IdentityHashMap<>();
    private static final Map<PhoneLayout.Folder, Component> FOLDER_LABEL = new java.util.IdentityHashMap<>();
    private static int iconCatalog = -1;
    private static ItemStack pokeBall;

    static boolean showLabels() { return PhoneClientConfig.labels(); }

    /** The app's name (tcgshop.phone.<key>), one component per key. */
    public static Component label(String key) {
        return LABELS.computeIfAbsent(key, k -> Component.translatable("tcgshop.phone." + k));
    }

    private static Component folderLabel(PhoneLayout.Folder f) {
        String n = FolderOverlay.name(f);
        if (!n.equals(FOLDER_LABEL_NAME.get(f))) {
            FOLDER_LABEL_NAME.put(f, n);
            FOLDER_LABEL.put(f, Component.literal(n));
        }
        return FOLDER_LABEL.get(f);
    }

    private static ItemStack iconOf(AppDef a) {
        int v = Catalog.version();
        if (v != iconCatalog) { // the Market's icon follows the first catalog set
            ICONS.clear();
            iconCatalog = v;
        }
        ItemStack st = ICONS.get(a.key());
        if (st == null) {
            try {
                st = a.icon().get();
            } catch (RuntimeException e) {
                st = null;
            }
            if (st == null) st = ItemStack.EMPTY;
            ICONS.put(a.key(), st);
        }
        return st;
    }

    /** The stack of an {@code item:} icon (EMPTY if the id is not a registered item), cached. */
    public static ItemStack specItem(String id) {
        ItemStack st = SPEC_ITEMS.get(id);
        if (st == null) {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            st = rl != null && BuiltInRegistries.ITEM.containsKey(rl) ? new ItemStack(BuiltInRegistries.ITEM.get(rl)) : ItemStack.EMPTY;
            SPEC_ITEMS.put(id, st);
        }
        return st;
    }

    private static ItemStack pokeBall() {
        if (pokeBall == null) {
            ResourceLocation rl = ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_ball");
            pokeBall = BuiltInRegistries.ITEM.containsKey(rl) ? new ItemStack(BuiltInRegistries.ITEM.get(rl)) : ItemStack.EMPTY;
        }
        return pokeBall;
    }

    private static void item(GuiGraphics g, ItemStack st, int x, int y, int s) {
        float k = s / 16f * 0.72f;
        var m = g.pose();
        m.pushPose();
        m.translate(x + s / 2f, y + s / 2f, 0);
        m.scale(k, k, 1);
        g.renderItem(st, -8, -8);
        m.popPose();
    }

    private static int radius(String shape, int s) {
        return switch (shape) {
            case "circle" -> s / 2;
            case "square" -> Math.max(2, s / 10);
            default -> Math.max(3, s / 4);
        };
    }

    /** An app icon with its custom look, badge and lock (s x s at x, y; hover lifts it). */
    public static void drawApp(GuiGraphics ctx, AppDef a, int x, int y, int s, boolean hover) {
        drawApp(ctx, a, PhoneClientConfig.shown().icon(a.key()), x, y, s, hover, true);
    }

    /** Same with an explicit look (the icon picker's preview); {@code status} = draw badge and lock. */
    public static void drawApp(GuiGraphics ctx, AppDef a, IconSpec spec, int x, int y, int s, boolean hover, boolean status) {
        int lift = hover ? 2 : 0, yy = y - lift, r = radius(spec.shape(), s);
        int top, bottom;
        if (spec.bg().isEmpty()) { top = Ui.brighten(a.color(), 60); bottom = Ui.darken(a.color(), 35); }
        else if (spec.gradient()) { top = spec.bgTop(0); bottom = spec.bgBottom(0); }
        else { top = Ui.brighten(spec.bgTop(0), 50); bottom = Ui.darken(spec.bgTop(0), 30); }
        int glow = spec.bg().isEmpty() ? a.color() : spec.bgTop(0);
        if (hover) Ui.rounded(ctx, x - 3, yy - 3, s + 6, s + 6, r + 3, withAlpha(glow, 0.35f));
        Ui.rounded(ctx, x + 1, yy + 4, s, s, r, 0x40000000);
        Ui.rounded(ctx, x, yy + 2, s, s, r, 0x55000000);
        Ui.roundedGradient(ctx, x, yy, s, s, r, top, bottom);
        Ui.roundedGradient(ctx, x + 1, yy + 1, s - 2, s / 2, Math.max(0, r - 1), 0x55FFFFFF, 0x08FFFFFF);
        Ui.roundedOutline(ctx, x, yy, s, s, r, withAlpha(0xFFFFFFFF, hover ? 0.7f : 0.22f));
        switch (spec.kind()) {
            case "glyph" -> PhoneGlyphs.draw(ctx, spec.value(), x, yy, s);
            case "item" -> {
                ItemStack st = specItem(spec.value());
                if (!st.isEmpty()) item(ctx, st, x, yy, s);
                else PhoneGlyphs.draw(ctx, a.glyph(), x, yy, s);
            }
            case "mon" -> {
                int m = s * 9 / 10;
                if (!MonIconCache.draw(ctx, spec.monSpecies(), spec.monShiny(), x + (s - m) / 2, yy + (s - m) / 2, m)) {
                    ItemStack ball = pokeBall();
                    if (!ball.isEmpty()) item(ctx, ball, x, yy, s);
                    else PhoneGlyphs.pokeball(ctx, x + s / 2, yy + s / 2, Math.max(3, s * 3 / 10));
                }
            }
            default -> {
                ItemStack st = iconOf(a);
                if (!st.isEmpty()) item(ctx, st, x, yy, s);
                else PhoneGlyphs.draw(ctx, a.glyph(), x, yy, s);
            }
        }
        if (!status) return;
        int n = badgeOf(a);
        if (n > 0) Ui.badge(ctx, x + s - 3, y - 2 - lift, n);
        if (!PhoneClient.appUnlocked(a.key())) { // app from a higher phone tier: greyed out with a padlock
            int rr = Math.max(3, s / 4);
            Ui.rounded(ctx, x, yy, s, s, Math.min(rr, r), 0xB0141620);
            int ls = Math.max(8, s / 2);
            int tier = Math.max(PhoneClient.appTier(a.key()), a.minTier());
            dev.tcgshop.client.phone.LockIcon.draw(ctx, x + s / 2 - Math.round(ls * 0.4f), yy + s / 2 - ls / 2, ls, PhoneTier.of(tier).color);
        } else if (a.key().equals("empire") && !dev.tcgshop.lategame.empire.client.EmpireClient.reached()) { // 1.3: before the late game
            int ls = Math.max(7, s * 2 / 5);
            dev.tcgshop.client.phone.LockIcon.draw(ctx, x + s - ls + 1, yy + s - ls + 1, ls, 0xFF9B6BFF);
        }
    }

    /** 2.4.0: colour of the "new" dots. */
    static final int NEW = 0xFF3D9BFF;

    /** 2.4.0: an app or folder with its "new" dot (s x s at x, y). */
    static void drawSlot(GuiGraphics g, PhoneLayout l, String slot, int x, int y, int s, boolean hover, boolean dot) {
        if (PhoneLayout.isFolder(slot)) drawFolder(g, l, PhoneLayout.folderId(slot), x, y, s, hover);
        else {
            AppDef a = PhoneAppRegistry.get(slot);
            if (a == null) return;
            drawApp(g, a, x, y, s, hover);
        }
        if (dot && l.isFresh(slot)) {
            int r = Math.max(2, s / 9), yy = y - (hover ? 2 : 0);
            Draw.managed(g, () -> {
                dev.tcgshop.client.binder.StylePainter.circle(g, x + 2, yy + 2, r + 1, 0xFFFFFFFF);
                dev.tcgshop.client.binder.StylePainter.circle(g, x + 2, yy + 2, r, NEW);
            });
        }
    }

    static Component slotLabel(PhoneLayout l, String slot) {
        if (!PhoneLayout.isFolder(slot)) return label(slot);
        PhoneLayout.Folder f = l.folders.get(PhoneLayout.folderId(slot));
        return f == null ? Component.empty() : folderLabel(f);
    }

    /** 2.4.0: left-aligned text that shrinks (down to 0.5) to fit w. */
    public static void fitLeft(GuiGraphics g, Component c, int x, int y, int w, int color) {
        var font = net.minecraft.client.Minecraft.getInstance().font;
        float s = Math.max(0.5f, Math.min(1f, w / (float) Math.max(1, font.width(c))));
        g.pose().pushPose();
        g.pose().translate(x, y + (1 - s) * 4, 0);
        g.pose().scale(s, s, 1);
        g.drawString(font, c, 0, 0, color, false);
        g.pose().popPose();
    }

    /** 2.4.0: centred label: shrinks down to 0.5 of its size, then it is cut with an ellipsis. */
    static void labelText(GuiGraphics g, Component c, int x, int y, int w, int h, int color) {
        var font = net.minecraft.client.Minecraft.getInstance().font;
        // 0.75 at most, so the labels of a row look alike
        float s = Math.max(0.5f, Math.min(0.75f, (w - 1) / (float) Math.max(1, font.width(c))));
        int max = Math.round((w - 1) / s);
        Component t = font.width(c) <= max ? c : Component.literal(Ui.ellipsis(c.getString(), max));
        var m = g.pose();
        m.pushPose();
        m.translate(x + (w - font.width(t) * s) / 2f, y + (h - 8 * s) / 2f, 0);
        m.scale(s, s, 1);
        g.drawString(font, t, 0, 0, color, true);
        m.popPose();
    }

    /** A folder icon: frosted square with its first nine entries as small icons (2.4.0: the real ones; four when tiny) and the sum of its badges. */
    public static void drawFolder(GuiGraphics ctx, PhoneLayout l, String id, int x, int y, int s, boolean hover) {
        PhoneLayout.Folder f = l.folders.get(id);
        int lift = hover ? 2 : 0, yy = y - lift, r = Math.max(3, s / 4);
        Ui.rounded(ctx, x + 1, yy + 4, s, s, r, 0x40000000);
        Ui.roundedGradient(ctx, x, yy, s, s, r, 0x88FFFFFF, 0x55FFFFFF);
        Ui.roundedOutline(ctx, x, yy, s, s, r, withAlpha(0xFFFFFFFF, hover ? 0.8f : 0.35f));
        if (f == null) return;
        int per = s < 24 ? 2 : 3, pad = Math.max(2, s / 10), cell = (s - pad * 2) / per, mini = Math.max(3, cell - 1), i = 0;
        for (String k : f.apps) {
            if (i >= per * per) break;
            if (!shown(l, k)) continue;
            int mx = x + pad + (i % per) * cell + (cell - mini + 1) / 2, my = yy + pad + (i / per) * cell + (cell - mini + 1) / 2;
            i++;
            if (PhoneLayout.isFolder(k)) {
                Ui.rounded(ctx, mx, my, mini, mini, Math.max(1, mini / 4), 0x99FFFFFF);
                int d = Math.max(1, mini / 4), n = 0;
                for (String sub : l.leaves(PhoneLayout.folderId(k))) {
                    AppDef a = PhoneAppRegistry.get(sub);
                    if (a == null || n >= 4) continue;
                    int dx = mx + mini / 4 - d / 2 + (n % 2) * (mini / 2), dy = my + mini / 4 - d / 2 + (n / 2) * (mini / 2);
                    ctx.fill(dx, dy, dx + d, dy + d, a.color());
                    n++;
                }
                continue;
            }
            AppDef a = PhoneAppRegistry.get(k);
            var m = ctx.pose();
            m.pushPose();
            m.translate(mx, my, 0);
            m.scale(mini / 24f, mini / 24f, 1);
            drawApp(ctx, a, l.icon(k), 0, 0, 24, false, false);
            m.popPose();
        }
        int n = 0;
        for (String k : l.leaves(id)) if (shown(l, k)) n += badgeOf(PhoneAppRegistry.get(k));
        if (n > 0) Ui.badge(ctx, x + s - 3, y - 2 - lift, n);
    }

    private static int badgeOf(AppDef a) {
        try {
            return Math.max(0, a.badge().getAsInt());
        } catch (RuntimeException e) {
            return 0;
        }
    }
}
