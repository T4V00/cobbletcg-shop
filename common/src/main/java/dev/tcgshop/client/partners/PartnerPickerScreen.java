package dev.tcgshop.client.partners;

import dev.masterball.api.client.images.OfficialArt;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.partners.PickerLayout;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0: "Choose your partner": a grid of round portraits filtered by group (Professors / Gym Leaders / Champions /
 * Friends), a preview of the selected one and Confirm. Opens by itself the first time a phone is used without a partner
 * (firstRun: «Decide later» / Esc skips for this session and lets the welcome call ring) and from Settings -> Partner.
 * Layout from the screen size only (fits GUI scales 1-4: the cell size shrinks and the grid scrolls).
 * <p>
 * 2.3.0 (phase 5): 32 partners (up to 12 per group): the layout is {@link PickerLayout} (pure, checked by the selftest at
 * GUI scales 1-4; portraits shrink to 36 px so the biggest group fits without scrolling where it can), the selected partner
 * is scrolled into view, and the keyboard works: arrows move the selection, Tab / Shift+Tab switch the group.
 */
public class PartnerPickerScreen extends Screen {
    private static final int BG_TOP = 0xF0182030, BG_BOTTOM = 0xF00C1018, SURF = 0xFF20283A;

    private final @Nullable Screen back;
    private final boolean firstRun;
    private String group;
    private String selected = "";
    private boolean closed;
    /** 2.3.0: when the selected partner's picker line started typing, and how many letters were voiced. */
    private double pickAt = -1;
    private int pickVoiced;
    private double scroll;
    private int maxScroll;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    /** 2.3.0 (phase 3): height of the always-visible "you can change it later in Settings" row above the bottom bar. */
    private static final int HINT_H = PickerLayout.HINT_H;

    private final List<Hit> hits = new ArrayList<>();

    // layout
    private int px, py, pw, ph, gx, gy, gw, gh, cell, cols, barY;
    private boolean showSub;
    /** 2.3.0 (phase 5): the pure layout, the column pitch and whether the selected partner was scrolled into view. */
    private PickerLayout layout;
    private int colW;
    private boolean scrolledToSel;

    public PartnerPickerScreen(@Nullable Screen back, boolean firstRun) {
        super(Component.translatable(firstRun && dev.tcgshop.client.story.ClientStory.on() ? "tcgshop.partner.picker.title_first" : "tcgshop.partner.picker.title"));
        this.back = back;
        this.firstRun = firstRun;
        String cur = ClientPartners.current();
        Partners.Partner p = Partners.find(cur);
        this.selected = p != null ? cur : "";
        this.group = p != null ? p.group() : Partners.GROUPS.get(0);
        PartnerPortrait.requestAll(list(null));
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static List<Partners.Partner> list(@Nullable String group) {
        List<Partners.Partner> out = new ArrayList<>();
        for (Partners.Partner p : Partners.selectableList(ClientPartners.all())) if (group == null || p.group().equals(group)) out.add(p);
        return out;
    }

    @Override
    protected void init() {
        // 2.3.0 (phase 5): pure layout (PickerLayout) sized for the biggest group
        int most = 1;
        for (String grp : Partners.GROUPS) most = Math.max(most, list(grp).size());
        layout = PickerLayout.of(width, height, most);
        px = layout.px();
        py = layout.py();
        pw = layout.pw();
        ph = layout.ph();
        showSub = layout.showSub();
        gx = layout.gx();
        gy = layout.gy();
        gw = layout.gw();
        gh = layout.gh();
        barY = layout.barY();
        cell = layout.cell();
        cols = layout.cols();
        colW = layout.colW();
        if (!scrolledToSel) { // the current partner may sit on a lower row
            scrolledToSel = true;
            List<Partners.Partner> shown = list(group);
            scroll = layout.scrollTo(indexOf(shown, selected), shown.size(), scroll);
        }
    }

    private int tabsY() {
        return layout.tabsY();
    }

    private static int indexOf(List<Partners.Partner> list, String id) {
        for (int i = 0; i < list.size(); i++) if (list.get(i).id().equals(id)) return i;
        return -1;
    }

    /** 2.3.0 (phase 5): selects a partner (click or keyboard): their picker line starts typing. */
    private void select(String id) {
        if (selected.equals(id)) return;
        selected = id;
        click(1.3f);
        pickAt = Util.getMillis() / 1000.0 + 0.15; // 2.3.0: their picker line in their voice
        pickVoiced = 0;
    }

    /** 2.3.0 (phase 5): keyboard: arrows move inside the group's grid, Tab / Shift+Tab switch groups. */
    private boolean navigate(int key, int mods) {
        if (key == GLFW.GLFW_KEY_TAB) {
            List<String> groups = new ArrayList<>();
            for (String grp : Partners.GROUPS) if (!list(grp).isEmpty()) groups.add(grp);
            if (groups.isEmpty()) return false;
            int gi = Math.max(0, groups.indexOf(group));
            group = groups.get(Math.floorMod(gi + ((mods & GLFW.GLFW_MOD_SHIFT) != 0 ? -1 : 1), groups.size()));
            scroll = 0;
            click(1.5f);
            return true;
        }
        int step = switch (key) {
            case GLFW.GLFW_KEY_LEFT -> -1;
            case GLFW.GLFW_KEY_RIGHT -> 1;
            case GLFW.GLFW_KEY_UP -> -cols;
            case GLFW.GLFW_KEY_DOWN -> cols;
            default -> 0;
        };
        if (step == 0) return false;
        List<Partners.Partner> shown = list(group);
        if (shown.isEmpty()) return true;
        int i = indexOf(shown, selected);
        int next = i < 0 ? 0 : Mth.clamp(i + step, 0, shown.size() - 1);
        select(shown.get(next).id());
        scroll = layout.scrollTo(next, shown.size(), scroll);
        return true;
    }

    // ------------------------------------------------------------------ actions

    private void confirm() {
        if (selected.isEmpty() || closed) return;
        closed = true;
        ClientPartners.choose(selected);
        click(1.2f);
        minecraft.setScreen(back);
    }

    private void later() {
        if (closed) return;
        closed = true;
        if (firstRun) ClientPartners.skip();
        minecraft.setScreen(back);
    }

    private void click(float pitch) {
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(dev.tcgshop.TcgSounds.PHONE_TAP, pitch, 0.5f));
    }

    @Override
    public void onClose() {
        later();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            later();
            return true;
        }
        if ((key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) && !selected.isEmpty()) {
            confirm();
            return true;
        }
        // 2.3.0: controller: LB / RB (Page Up / Down) switch the group, like Shift+Tab / Tab
        if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            navigate(GLFW.GLFW_KEY_TAB, key == GLFW.GLFW_KEY_PAGE_UP ? GLFW.GLFW_MOD_SHIFT : 0);
            return true;
        }
        if (navigate(key, mods)) return true; // 2.3.0 (phase 5)
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (Hit h : List.copyOf(hits)) {
            if (Ui.in(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (Ui.in(mx, my, gx, gy, gw, gh)) {
            scroll = Mth.clamp(scroll - sy * cell / 2.0, 0, maxScroll);
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0060810, 0xD0060810);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        hits.clear();
        double t = Util.getMillis() / 1000.0;
        Partners.Partner sel = Partners.find(selected);
        int acc = sel != null ? sel.accent() : 0xFF3A6FD8;
        Ui.rounded(g, px + 2, py + 3, pw, ph, 8, 0x66000000);
        Ui.roundedGradient(g, px, py, pw, ph, 8, BG_TOP, BG_BOTTOM);
        Ui.roundedOutline(g, px, py, pw, ph, 8, Draw.withAlpha(acc, 0.8f));
        // title
        g.drawCenteredString(font, title, px + pw / 2, py + 6, 0xFFFFFFFF);
        String pick = pickText(sel);
        if (showSub && pick != null) { // 2.3.0: the selected partner introduces themselves (typed out)
            String typed = pick.substring(0, pickShown(pick.length(), t));
            String fit = Ui.ellipsis("\u201C" + typed + (typed.length() == pick.length() ? "\u201D" : ""), pw - 16);
            g.drawString(font, fit, px + pw / 2 - font.width(Ui.ellipsis("\u201C" + pick + "\u201D", pw - 16)) / 2, py + 17, lighten(acc), false);
        } else if (showSub) g.drawCenteredString(font, Ui.ellipsis(Component.translatable(firstRun && dev.tcgshop.client.story.ClientStory.on() ? "tcgshop.partner.picker.sub_first" : "tcgshop.partner.picker.sub").getString(), pw - 16),
                px + pw / 2, py + 17, Ui.MUTED);
        // group tabs
        int ty = tabsY(), n = Partners.GROUPS.size(), gap = 4;
        int tw = layout.tabW(n), tx = px + (pw - (tw * n + gap * (n - 1))) / 2;
        for (String grp : Partners.GROUPS) {
            int count = list(grp).size();
            boolean on = grp.equals(group), hover = Ui.in(mx, my, tx, ty, tw, 15);
            Ui.chip(g, tx, ty, tw, 15, Component.translatable("tcgshop.partner.groups." + grp), on, hover && count > 0, acc, 0, count > 0);
            if (count > 0) {
                String k = grp;
                hits.add(new Hit(tx, ty, tw, 15, () -> {
                    if (!group.equals(k)) {
                        group = k;
                        scroll = 0;
                        click(1.5f);
                    }
                }));
            }
            tx += tw + gap;
        }
        // grid
        List<Partners.Partner> shown = list(group);
        int ch = layout.rowH();
        maxScroll = layout.maxScroll(shown.size()); // 2.3.0 (phase 5)
        scroll = Mth.clamp(scroll, 0, maxScroll);
        Ui.rounded(g, gx - 2, gy - 2, gw + 4, gh + 4, 6, 0x40000000);
        g.enableScissor(gx, gy, gx + gw, gy + gh);
        int r = layout.radius();
        for (int i = 0; i < shown.size(); i++) {
            Partners.Partner p = shown.get(i);
            int cx = gx + (i % cols) * colW + colW / 2, top = gy + (i / cols) * ch - (int) scroll;
            if (top + ch < gy || top > gy + gh) continue;
            int cy = top + 2 + r;
            boolean on = p.id().equals(selected), hover = Ui.in(mx, my, gx + (i % cols) * colW, top, colW, ch) && Ui.in(mx, my, gx, gy, gw, gh);
            if (on || hover) {
                float pulse = on ? (float) (0.6 + 0.4 * Math.sin(t * 4)) : 0.5f;
                Ui.rounded(g, cx - r - 3, cy - r - 3, r * 2 + 6, r * 2 + 6, r + 3, Draw.withAlpha(p.accent(), pulse));
            }
            Ui.rounded(g, cx - r - 1, cy - r - 1, r * 2 + 2, r * 2 + 2, r + 1, on ? 0xFFFFFFFF : 0x80FFFFFF);
            PartnerPortrait.head(g, p.id(), cx, cy, r);
            String nm = Component.translatable(p.nameKey()).getString();
            var pose = g.pose();
            pose.pushPose();
            pose.translate(cx, cy + r + 3, 0);
            float s = cell < 56 ? 0.75f : 1f;
            pose.scale(s, s, 1);
            String fit = Ui.ellipsis(nm, (int) ((colW - 4) / s));
            g.drawString(font, fit, -font.width(fit) / 2, 0, on ? 0xFFFFFFFF : 0xFFD8DCE8, true);
            pose.popPose();
            int hy0 = Math.max(gy, top), hy1 = Math.min(top + ch, gy + gh);
            if (hy1 > hy0) Hotspots.add(g, gx + (i % cols) * colW, hy0, colW, hy1 - hy0); // 2.3.0: controller: partner cell (visible part)
            if (hover) {
                String id = p.id();
                hits.add(new Hit(gx + (i % cols) * colW, Math.max(gy, top), colW, Math.min(ch, gy + gh - Math.max(gy, top)), () -> select(id)));
            }
        }
        g.disableScissor();
        if (maxScroll > 0) { // scroll bar
            int bh = Math.max(10, gh * gh / (gh + maxScroll)), by = gy + (int) ((gh - bh) * (scroll / maxScroll));
            g.fill(gx + gw + 1, gy, gx + gw + 2, gy + gh, 0x30FFFFFF);
            g.fill(gx + gw + 1, by, gx + gw + 2, by + bh, 0xC0FFFFFF);
        }
        // bottom bar: the selected partner + buttons
        int bw = Math.min(90, (pw - 24) / 4), bxR = px + pw - 8 - bw, bxL = bxR - 4 - bw;
        boolean can = sel != null;
        Ui.button(g, bxR, barY + 3, bw, 18, Component.translatable("tcgshop.partner.picker.confirm"), mx, my, can, 0xFF2FA85A);
        if (can) hits.add(new Hit(bxR, barY + 3, bw, 18, this::confirm));
        Ui.button(g, bxL, barY + 3, bw, 18, Component.translatable(firstRun ? "tcgshop.partner.picker.later" : "tcgshop.partner.picker.cancel"),
                mx, my, true, 0xFF4A5068);
        hits.add(new Hit(bxL, barY + 3, bw, 18, this::later));
        int infoX = px + 10, infoW = bxL - 8 - infoX;
        if (sel != null) {
            int hr = 10;
            PartnerPortrait.head(g, sel.id(), infoX + hr, barY + 12, hr);
            int lx = infoX + hr * 2 + 6, lw = infoW - hr * 2 - 6;
            g.drawString(font, Ui.ellipsis(Component.translatable(sel.nameKey()).getString(), lw), lx, barY + 3, 0xFFFFFFFF, true);
            if (!showSub && pick != null) { // 2.3.0 (phase 3): short screens: the intro line takes the group row (typed, scrolls)
                String typed = pick.substring(0, pickShown(pick.length(), t));
                String q = "\u201C" + typed + (typed.length() == pick.length() ? "\u201D" : "");
                if (font.width(q) > lw) { // keep the newest words visible while typing
                    while (q.length() > 1 && font.width("\u2026" + q) > lw) q = q.substring(1);
                    q = "\u2026" + q;
                }
                g.drawString(font, q, lx, barY + 14, lighten(acc), false);
            } else {
                String sub = Component.translatable(Partners.groupKey(sel.group())).getString()
                        + (sel.region().isEmpty() ? "" : "  ·  " + Component.translatable("tcgshop.partner.region." + sel.region()).getString());
                g.drawString(font, Ui.ellipsis(sub, lw), lx, barY + 14, Ui.MUTED, false);
            }
        } else {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.partner.picker.hint").getString(), infoW), infoX, barY + 9, Ui.MUTED, false);
        }
        // 2.3.0 (phase 3): "you can change it later in Settings", always visible between the grid and the bottom bar
        Component later = Component.translatable("tcgshop.partner.picker.change_later");
        float hs = font.width(later) > pw - 16 ? 0.75f : 1f;
        var hp = g.pose();
        hp.pushPose();
        hp.translate(px + pw / 2f, barY - HINT_H + (hs < 1 ? 2 : 1), 0);
        hp.scale(hs, hs, 1);
        String lt = Ui.ellipsis(later.getString(), (int) ((pw - 16) / hs));
        g.drawString(font, lt, -font.width(lt) / 2, 0, Ui.MUTED, false);
        hp.popPose();
        // official portraits: a link to the art download settings while the player has not allowed them
        boolean anyApproved = false;
        for (Partners.Partner p : shown) if (!p.approvedCards().isEmpty()) { anyApproved = true; break; }
        if (anyApproved && !safeEnabled()) {
            Component dl = Component.translatable("tcgshop.partner.picker.download");
            int dw = Math.min(pw - 16, font.width(dl) + 12), dx = px + pw - 8 - dw;
            boolean hover = Ui.in(mx, my, dx, py + 4, dw, 11);
            g.drawString(font, dl, dx + 6, py + 6, hover ? 0xFFFFE08A : 0xFFFFD34D, false);
            hits.add(new Hit(dx, py + 4, dw, 11, () -> minecraft.setScreen(OfficialArt.settingsScreen(this))));
            Hotspots.add(g, dx, py + 4, dw, 11); // 2.3.0: controller: art download link
        }
    }

    // ------------------------------------------------------------------ 2.3.0: picker line

    /** The selected partner's picker line (null: no partner selected, or no line for them). */
    private static @Nullable String pickText(@Nullable Partners.Partner sel) {
        if (sel == null) return null;
        String k = dev.tcgshop.partners.PartnerLines.pick(sel.id(), net.minecraft.client.resources.language.I18n::exists);
        return k == null ? null : Component.translatable(k).getString();
    }

    private int pickShown(int len, double t) {
        if (pickAt < 0) return len; // the partner selected when the screen opened: shown whole
        double cps = Math.max(10, dev.tcgshop.calls.CallsConfig.INSTANCE.textSpeed);
        Partners.Partner p = Partners.find(selected);
        if (p != null) cps *= p.voice().speed();
        return (int) Mth.clamp((t - pickAt) * cps, 0, len);
    }

    @Override
    public void tick() {
        super.tick();
        Partners.Partner sel = Partners.find(selected);
        String pick = pickText(sel);
        if (pick == null || pickAt < 0) return; // 2.3.0 (phase 3): voiced on short screens too (the line is in the bottom bar)
        int shown = pickShown(pick.length(), Util.getMillis() / 1000.0);
        if (shown > pickVoiced) {
            for (int i = pickVoiced; i < shown; i++) {
                if (i % 2 == 0 && Character.isLetterOrDigit(pick.charAt(i)) && dev.tcgshop.calls.CallsConfig.INSTANCE.talkBlips) {
                    minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                            dev.tcgshop.calls.CallSounds.BLIP, sel.pitch() + (float) (Math.random() - 0.5) * 0.08f, 0.22f));
                    break;
                }
            }
            pickVoiced = shown;
        }
    }

    private static int lighten(int argb) {
        int r = (argb >> 16) & 0xFF, gr = (argb >> 8) & 0xFF, b = argb & 0xFF;
        r += (255 - r) * 3 / 5;
        gr += (255 - gr) * 3 / 5;
        b += (255 - b) * 3 / 5;
        return 0xFF000000 | r << 16 | gr << 8 | b;
    }

    private static boolean safeEnabled() {
        try {
            return OfficialArt.enabled();
        } catch (Throwable t) {
            return true;
        }
    }
}
