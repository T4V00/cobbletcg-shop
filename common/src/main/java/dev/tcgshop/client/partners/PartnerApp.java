package dev.tcgshop.client.partners;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.phone.home.PhoneApp;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.client.partners.games.PartnerGamesClient;
import dev.tcgshop.partners.Bond;
import dev.tcgshop.partners.BondGates;
import dev.tcgshop.partners.Hangouts;
import dev.tcgshop.partners.PartnerCalendar;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.scene.SceneLogic;
import dev.tcgshop.scene.Scenes;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * The phone app of the active partner. 2.4.0: three tabs. Together: call them, today's puzzle, the quiz, favours and the
 * daily hangout. The bond: what the next step takes (BondGates), how the two of you get along (trust / spar / mischief)
 * and the rewards. Journal: every conversation you had and what you said in it, plus the fan art slot.
 */
public final class PartnerApp implements PhoneApp {
    private static final String[] TABS = {"today", "bond", "journal"};
    private int tab, scroll, contentH;
    private String open = "";
    private long pressedAt = -1;

    @Override
    public void onEnter() {
        scroll = 0;
        if (!ClientPartners.synced()) ClientPartners.requestSync();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        scroll = Math.max(0, scroll - (int) Math.signum(v) * 14);
        return true;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        String id = ClientPartners.current();
        Partners.Partner p = Partners.find(id);
        if (p == null) {
            g.drawCenteredString(font, Component.translatable("tcgshop.hangout.app.none"), x + w / 2, y + 20, 0xFFB8BED0);
            int bw = Math.min(w - 16, 150), bx = x + (w - bw) / 2;
            Ui.button(g, bx, y + 36, bw, 18, Component.translatable("tcgshop.hangout.app.choose"), mx, my, true, 0xFF3A6FD8);
            sink.add(bx, y + 36, bw, 18, () -> Minecraft.getInstance().setScreen(new PartnerPickerScreen(Minecraft.getInstance().screen, false)));
            return;
        }
        // tabs
        int tw = (w - 8) / 3;
        for (int i = 0; i < 3; i++) {
            int t = i;
            Ui.chip(g, x + 4 + i * tw, y + 2, tw - 2, 14, Component.translatable("tcgshop.partner.app.tab." + TABS[i]), tab == i,
                    Ui.in(mx, my, x + 4 + i * tw, y + 2, tw - 2, 14), p.accent(), 0);
            sink.add(x + 4 + i * tw, y + 2, tw - 2, 14, () -> {
                tab = t;
                scroll = 0;
            });
        }
        y += 18;
        h -= 18;
        int maxScroll = Math.max(0, contentH - h);
        scroll = Math.min(scroll, maxScroll);
        g.enableScissor(x, y, x + w, y + h);
        int top = y - scroll, ly = top + 6, acc = p.accent();
        PartnerPortrait.head(g, id, x + 22, ly + 14, 14);
        g.drawString(font, Ui.ellipsis(Component.translatable(p.nameKey()).getString(), w - 50), x + 42, ly + 3, 0xFFFFFFFF, true);
        BondHearts.draw(g, font, x + 42, ly + 16, ClientPartners.bond(id), w > 150);
        ly += 34;
        ly = switch (tab) {
            case 1 -> bondTab(g, font, p, x, y, w, h, ly);
            case 2 -> journalTab(g, font, p, x, y, w, h, ly, mx, my, sink);
            default -> todayTab(g, font, p, x, y, w, h, ly, mx, my, sink);
        };
        contentH = ly + scroll - y + 4;
        g.disableScissor();
        if (maxScroll > 0) {
            int bar = Math.max(12, h * h / Math.max(1, contentH));
            int by = y + (h - bar) * scroll / Math.max(1, maxScroll);
            g.fill(x + w - 3, by, x + w - 1, by + bar, Draw.withAlpha(0xFFFFFFFF, 0.35f));
        }
    }

    // ------------------------------------------------------------------ together

    private int todayTab(GuiGraphics g, Font font, Partners.Partner p, int x, int y, int w, int h, int ly, int mx, int my, UpgradesPanel.Sink sink) {
        String id = p.id();
        int acc = p.accent();
        Screen phone = Minecraft.getInstance().screen;
        long day = ClientPartners.today();
        int dpm = ClientPartners.monthDays();
        long until = PartnerCalendar.daysUntilBirthday(p.birthMonth(), p.birthDay(), day, dpm);
        if (until <= 3) {
            Component bday = until == 0 ? Component.translatable("tcgshop.hangout.birthday.today") : Component.translatable("tcgshop.hangout.birthday.in", until);
            g.drawString(font, Ui.ellipsis(bday.getString(), w - 16), x + 8, ly, 0xFFFFC94A, false);
            ly += 13;
        }
        ly = row(g, font, sink, x, y, w, h, ly, mx, my, "call", Component.empty(), true, acc, () -> dev.tcgshop.client.calls.ClientCallLog.contact("partner"));
        if (PartnerGamesClient.available()) {
            int d = PartnerGamesClient.today(), streak = PartnerGamesClient.streak(id);
            Component st = d >= 2 ? Component.translatable(d == 2 ? "tcgshop.partner.app.won" : "tcgshop.partner.app.lost")
                    : streak > 0 ? Component.translatable("tcgshop.partner.app.streak", streak) : Component.empty();
            ly = row(g, font, sink, x, y, w, h, ly, mx, my, "puzzle", st, true, acc, () -> PartnerGamesClient.openDaily(phone));
            boolean qz = PartnerGamesClient.quizOffered();
            ly = row(g, font, sink, x, y, w, h, ly, mx, my, "quiz", !qz ? Component.translatable("tcgshop.partner.app.locked")
                    : Component.translatable("tcgshop.partner.app.best", PartnerGamesClient.quizBest(id)), qz, acc, () -> PartnerGamesClient.openQuiz(phone));
            boolean fv = PartnerGamesClient.favoursOffered();
            ly = row(g, font, sink, x, y, w, h, ly, mx, my, "favours", !fv ? Component.translatable("tcgshop.partner.app.locked")
                    : Component.literal(PartnerGamesClient.favours(id) + " / " + PartnerGamesClient.favourCount()), fv, acc, () -> PartnerGamesClient.openFavours(phone));
        }
        ly += 4;
        // hangouts
        g.drawString(font, Component.translatable("tcgshop.hangout.app.title"), x + 8, ly, 0xFFFFFFFF, true);
        ly += 12;
        boolean on = ClientPartners.hangoutsOn(), done = ClientPartners.hangoutDone();
        int bond = ClientPartners.bond(id);
        String waiting = ClientPartners.waiting();
        boolean recent = pressedAt > 0 && Util.getMillis() - pressedAt < 1500;
        for (String k : Hangouts.KINDS) {
            int need = Hangouts.minBond(k);
            boolean locked = bond < need;
            boolean enabled = on && !done && !locked && !recent;
            Component label = Component.translatable("tcgshop.hangout." + k);
            int bw = w - 16;
            Component state = !on ? Component.empty()
                    : locked ? Component.translatable("tcgshop.hangout.app.needs", need)
                    : k.equals(waiting) ? Component.translatable("tcgshop.hangout.app.waiting")
                    : done ? Component.translatable("tcgshop.hangout.app.done") : Component.empty();
            String s = state.getString();
            if (s.isEmpty()) {
                // 2.3.0: no state text, so the centred label only has to fit the button
                Ui.button(g, x + 8, ly, bw, 16, Component.literal(Ui.ellipsis(label.getString(), bw - 8)), mx, my, enabled, acc);
            } else {
                // 2.3.0: label left-aligned and state right-aligned, both clipped so they never overlap on a narrow
                // (portrait) phone panel; the state gets at most half the button
                Ui.button(g, x + 8, ly, bw, 16, Component.empty(), mx, my, enabled, acc);
                String st = Ui.ellipsis(s, Math.max(8, bw / 2 - 6));
                int sw = font.width(st);
                String lb = Ui.ellipsis(label.getString(), Math.max(8, bw - 8 - sw - 8));
                g.drawString(font, lb, x + 8 + 4, ly + 4, enabled ? 0xFFFFFFFF : 0xFF77777F, enabled);
                g.drawString(font, st, x + 8 + bw - 4 - sw, ly + 4, locked ? 0xFFFF8A80 : 0xFFB8F5C8, false);
            }
            if (enabled) {
                String kind = k;
                add(sink, y, h, x + 8, ly, bw, 16, () -> {
                    pressedAt = Util.getMillis();
                    ClientPartners.startHangout(kind);
                });
            }
            ly += 18;
            if (font.width(Component.translatable("tcgshop.hangout." + k + ".desc")) > 0) {
                for (var line : font.split(Component.translatable("tcgshop.hangout." + k + ".desc"), w - 20)) {
                    g.drawString(font, line, x + 10, ly, 0xFF8E96AE, false);
                    ly += 9;
                }
                ly += 3;
            }
        }
        if (!on) {
            g.drawString(font, Component.translatable("tcgshop.hangout.app.off"), x + 8, ly, 0xFFFF8A80, false);
            ly += 12;
        } else if (!ClientPartners.lastWhy().isEmpty()) {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.hangout.why." + ClientPartners.lastWhy()).getString(), w - 16), x + 8, ly, 0xFFFF8A80, false);
            ly += 12;
        } else if (done && waiting.isEmpty()) {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.hangout.app.tomorrow").getString(), w - 16), x + 8, ly, 0xFFB8BED0, false);
            ly += 12;
        }
        if (Hangout.photoActive()) {
            int bw = Math.min(w - 16, 140), bx = x + (w - bw) / 2;
            Ui.button(g, bx, ly, bw, 16, Component.translatable("tcgshop.hangout.photo.hide"), mx, my, true, 0xFF6A6F85);
            add(sink, y, h, bx, ly, bw, 16, Hangout::cancelPhoto);
            ly += 20;
        }
        if (ClientPartners.shiftToday()) {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.hangout.shift.active").getString(), w - 16), x + 8, ly, 0xFFB8F5C8, false);
            ly += 12;
        }
        ly += 6;
        return ly;
    }

    /** One thing to do together: a full-width button (its name left, its state right) and a line below it. */
    private static int row(GuiGraphics g, Font font, UpgradesPanel.Sink sink, int x, int top, int w, int h, int ly, int mx, int my, String key,
                           Component state, boolean enabled, int acc, Runnable run) {
        int bw = w - 16;
        Ui.button(g, x + 8, ly, bw, 17, Component.empty(), mx, my, enabled, acc);
        String st = Ui.ellipsis(state.getString(), bw / 2 - 6);
        int sw = font.width(st);
        g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.partner.app." + key).getString(), bw - 14 - sw), x + 13, ly + 5, enabled ? 0xFFFFFFFF : 0xFF8A8F9E, enabled);
        g.drawString(font, st, x + 8 + bw - 5 - sw, ly + 5, enabled ? 0xFFFFE9A8 : 0xFF8A8F9E, false);
        if (enabled) add(sink, top, h, x + 8, ly, bw, 17, run);
        ly += 19;
        for (var line : font.split(Component.translatable("tcgshop.partner.app." + key + ".desc"), w - 20)) {
            g.drawString(font, line, x + 10, ly, 0xFF8E96AE, false);
            ly += 9;
        }
        return ly + 4;
    }

    // ------------------------------------------------------------------ the bond

    private int bondTab(GuiGraphics g, Font font, Partners.Partner p, int x, int y, int w, int h, int ly) {
        int bond = ClientPartners.bond(p.id()), acc = p.accent();
        BondGates.Work k = ClientPartners.work();
        BondGates.Gate gate = dev.tcgshop.calls.CallsConfig.INSTANCE.bondGates ? BondGates.next(bond, k) : null;
        g.drawString(font, Component.translatable("tcgshop.partner.app.takes"), x + 8, ly, 0xFFFFFFFF, true);
        String pc = bond + "%";
        g.drawString(font, pc, x + w - 8 - font.width(pc), ly, 0xFFFFC0DA, true);
        ly += 11;
        Ui.progress(g, x + 8, ly, w - 16, 6, bond / 100f, BondHearts.FULL);
        for (BondGates.Gate gt : BondGates.GATES) { // the gates on the bar: done ones are light
            int gx = x + 8 + (w - 16) * gt.bond() / 100;
            g.fill(gx, ly - 1, gx + 1, ly + 7, BondGates.met(gt, k) || bond > gt.bond() ? 0xFFFFE9F2 : 0xFF6A7088);
        }
        ly += 11;
        if (gate == null) ly = text(g, font, Component.translatable("tcgshop.partner.app.no_gate"), x + 8, ly, w - 16, 0xFFB8F5C8);
        else {
            ly = text(g, font, Component.translatable("tcgshop.partner.app.gate", Component.translatable(p.nameKey()), gate.bond()), x + 8, ly, w - 16, 0xFFB8BED0) + 2;
            ly = need(g, font, x, w, ly, "talks", k.story(), gate.story(), acc);
            ly = need(g, font, x, w, ly, "wins", k.wins(), gate.wins(), acc);
            ly = need(g, font, x, w, ly, "quiz", k.quiz(), gate.quiz(), acc);
            ly = need(g, font, x, w, ly, "favours", k.favours(), gate.favours(), acc);
        }
        ly += 6;
        // how the two of you get along
        int[] ax = ClientPartners.axes();
        g.drawString(font, Component.translatable("tcgshop.partner.app.between"), x + 8, ly, 0xFFFFFFFF, true);
        ly += 12;
        int most = Math.max(8, Math.max(ax[0], Math.max(ax[1], ax[2])));
        int label = 0;
        for (String a : SceneLogic.AXES) label = Math.max(label, font.width(Component.translatable("tcgshop.partner.app.axis." + a)));
        for (int i = 0; i < 3; i++) {
            boolean taken = SceneLogic.AXES.get(i).equals(ClientPartners.route());
            g.drawString(font, Component.translatable("tcgshop.partner.app.axis." + SceneLogic.AXES.get(i)), x + 8, ly, taken ? 0xFFFFE9A8 : 0xFFB8BED0, false);
            Ui.progress(g, x + 14 + label, ly + 1, Math.max(10, w - 22 - label), 6, Math.max(0, ax[i]) / (float) most, taken ? 0xFFFFC94A : acc);
            ly += 11;
        }
        String route = ClientPartners.route();
        ly = text(g, font, Component.translatable(route.isEmpty() ? "tcgshop.partner.app.route.open" : "tcgshop.partner.app.route." + route,
                Component.translatable(p.nameKey())), x + 8, ly + 1, w - 16, 0xFF8E96AE) + 6;
        // rewards 65 / 85 / 100
        g.drawString(font, Component.translatable("tcgshop.hangout.app.rewards"), x + 8, ly, 0xFFFFFFFF, true);
        ly += 12;
        for (int t : new int[]{Bond.BEST, Bond.TRUSTED, Bond.MAX_TIER}) {
            boolean got = bond >= t;
            String s = (got ? "\u2714 " : "\u2022 ") + t + "  " + Component.translatable("tcgshop.bond.reward." + t).getString();
            for (var line : font.split(Component.literal(s), w - 16)) {
                g.drawString(font, line, x + 8, ly, got ? 0xFFB8F5C8 : 0xFF8E96AE, false);
                ly += 9;
            }
            ly += 2;
        }
        ly += 6;
        return ly;
    }

    /** One line of the checklist: a tick, what it is, how far. Nothing when the gate does not ask for it. */
    private static int need(GuiGraphics g, Font font, int x, int w, int ly, String key, int have, int want, int acc) {
        if (want <= 0) return ly;
        boolean ok = have >= want;
        String n = key.equals("quiz") ? Math.min(have, want) + "% / " + want + "%" : Math.min(have, want) + " / " + want;
        int nw = font.width(n);
        String s = (ok ? "\u2714 " : "\u2022 ") + Component.translatable("tcgshop.partner.app.need." + key).getString();
        g.drawString(font, Ui.ellipsis(s, w - 24 - nw), x + 8, ly, ok ? 0xFFB8F5C8 : 0xFFE6E9F5, false);
        g.drawString(font, n, x + w - 8 - nw, ly, ok ? 0xFFB8F5C8 : 0xFFFFE9A8, false);
        Ui.progress(g, x + 8, ly + 10, w - 16, 3, Math.min(1f, have / (float) want), ok ? 0xFF4FC07A : acc);
        return ly + 17;
    }

    private static int text(GuiGraphics g, Font font, Component t, int x, int ly, int w, int color) {
        for (var line : font.split(t, w)) {
            g.drawString(font, line, x, ly, color, false);
            ly += 9;
        }
        return ly;
    }

    // ------------------------------------------------------------------ journal

    private int journalTab(GuiGraphics g, Font font, Partners.Partner p, int x, int y, int w, int h, int ly, int mx, int my, UpgradesPanel.Sink sink) {
        String id = p.id();
        long today = ClientPartners.today();
        if (ClientPartners.journal().isEmpty())
            ly = text(g, font, Component.translatable("tcgshop.partner.app.journal.empty", Component.translatable(p.nameKey())), x + 8, ly, w - 16, 0xFF8E96AE);
        Component you = Component.literal(Minecraft.getInstance().getUser().getName());
        for (ClientPartners.Memory m : ClientPartners.journal()) {
            Scenes.Scene s = Scenes.find(id, m.scene());
            if (s == null) continue;
            long ago = Math.max(0, today - m.day());
            String when = Component.translatable(ago == 0 ? "tcgshop.partner.app.today" : "tcgshop.partner.app.days_ago", ago).getString();
            int nw = font.width(when);
            boolean isOpen = open.equals(m.scene()), has = !m.answers().isEmpty();
            boolean hover = has && Ui.in(mx, my, x + 6, ly - 2, w - 12, 12);
            if (hover) Ui.rounded(g, x + 6, ly - 2, w - 12, 12, 3, 0x30FFFFFF);
            if (!s.moment()) g.fill(x + 6, ly - 1, x + 7, ly + 8, p.accent()); // the chapters of their story
            g.drawString(font, Ui.ellipsis(Component.translatable(s.title()).getString(), w - 26 - nw), x + 10, ly, 0xFFFFFFFF, false);
            g.drawString(font, when, x + w - 8 - nw, ly, 0xFF8E96AE, false);
            if (has) add(sink, y, h, x + 6, ly - 2, w - 12, 12, () -> open = isOpen ? "" : m.scene());
            ly += 12;
            if (isOpen) {
                for (String a : m.answers()) ly = text(g, font, Component.literal("\u201C").append(Component.translatable(a, you)).append("\u201D"), x + 16, ly, w - 26, 0xFFFFE9A8) + 2;
                ly += 2;
            }
        }
        ly += 8;
        // fan art slot
        g.drawString(font, Component.translatable("tcgshop.hangout.fanart.title"), x + 8, ly, 0xFFFFFFFF, true);
        ly += 12;
        List<FanArt.Entry> fan = FanArt.of(id);
        boolean fanOn = dev.tcgshop.calls.CallsConfig.INSTANCE.fanArt;
        Component fs = !fanOn ? Component.translatable("tcgshop.hangout.fanart.off")
                : Component.translatable("tcgshop.hangout.fanart.count", fan.size(), "masterball/partner_fanart/" + id);
        for (var line : font.split(fs, w - 16)) {
            g.drawString(font, line, x + 8, ly, 0xFFB8BED0, false);
            ly += 9;
        }
        if (fanOn && FanArt.problems() > 0) {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.hangout.fanart.skipped", FanArt.problems()).getString(), w - 16), x + 8, ly, 0xFFFFB07A, false);
            ly += 10;
        }
        for (FanArt.Entry e : fan) {
            g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.partner.art_credit", e.meta().artist()).getString(), w - 20), x + 12, ly, 0xFF8E96AE, false);
            ly += 9;
        }
        ly += 3;
        if (fanOn) {
            int bw = (w - 20) / 2;
            Ui.button(g, x + 8, ly, bw, 16, Component.translatable("tcgshop.hangout.fanart.open"), mx, my, true, 0xFF6A6F85);
            add(sink, y, h, x + 8, ly, bw, 16, () -> {
                try {
                    java.nio.file.Path dir = FanArt.dir().resolve(id);
                    java.nio.file.Files.createDirectories(dir);
                    Util.getPlatform().openFile(dir.toFile());
                } catch (Exception ignored) {
                    // no file manager: the path is shown above
                }
            });
            Ui.button(g, x + 12 + bw, ly, bw, 16, Component.translatable("tcgshop.hangout.fanart.reload"), mx, my, true, 0xFF6A6F85);
            add(sink, y, h, x + 12 + bw, ly, bw, 16, FanArt::invalidate);
            ly += 20;
        }
        return ly;
    }

    /** Only the visible part of a scrolled button is clickable. */
    private static void add(UpgradesPanel.Sink sink, int top, int h, int x, int y, int w, int bh, Runnable r) {
        int y0 = Math.max(top, y), y1 = Math.min(top + h, y + bh);
        if (y1 > y0) sink.add(x, y0, w, y1 - y0, r);
    }
}
