package dev.tcgshop.client.calls;

import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.calls.CallState;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.calls.PhoneContacts;
import dev.tcgshop.client.binder.StylePainter;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.partners.ContactArt;
import dev.tcgshop.client.partners.PartnerPortrait;
import dev.tcgshop.client.phone.LockIcon;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.phone.home.PhoneApp;
import dev.tcgshop.client.phone.home.PhoneGlyphs;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.client.story.ClientStory;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.phone.PhoneTier;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * 2.4.0: the phone's Calls app: everything about calls in one place. Contacts (partner, Prof. Oak, the Wholesaler, the
 * Furniture Seller, the Collector; locked ones say why), Recents (the last 30 calls, with call back) and Settings (silent
 * mode, ringtone, voice blips). It replaces the Professor app and the Furniture Seller call icon.
 */
public final class CallsApp implements PhoneApp {
    private static final String[] TABS = {"contacts", "recents", "settings"};
    private static final int ROW = 26, GREEN = 0xFF2FA85A, RED = 0xFFFF8A80;

    private static String tab = "contacts", selected = PhoneContacts.PARTNER;
    private static long refusedAt = -1, dialedAt = -1;
    private static int refusedS;
    private double listScroll, logScroll;

    /** Next time the app shows, it is on that tab (and contact, or null). */
    public static void openTab(String t, @org.jetbrains.annotations.Nullable String contact) {
        tab = t;
        if (contact != null) selected = contact;
    }

    static void refused(int seconds) { // 2.4.1: seconds > 0 = called a moment ago
        refusedS = seconds;
        refusedAt = Util.getMillis();
        dialedAt = -1;
    }

    /** 2.4.1: why the last call did not go out: the seconds left count down. */
    private static Component busyText() {
        int left = refusedS - (int) ((Util.getMillis() - refusedAt) / 1000);
        return refusedS > 0 ? Component.translatable("tcgshop.call.wait", Math.max(1, left)) : Component.translatable("tcgshop.call.busy");
    }

    @Override
    public void onEnter() {
        ClientCallLog.request(0);
        listScroll = logScroll = 0;
        refusedAt = dialedAt = -1;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        ClientCallLog.request(5000);
        int gap = 4, cw = (w - gap * 2) / 3;
        for (int i = 0; i < TABS.length; i++) {
            String k = TABS[i];
            int cx = x + i * (cw + gap);
            Ui.chip(g, cx, y, cw, 14, Component.translatable("tcgshop.calls.tab." + k), k.equals(tab), Ui.in(mx, my, cx, y, cw, 14), GREEN,
                    k.equals("recents") ? ClientCallLog.unseen() : 0);
            sink.add(cx, y, cw, 14, () -> tab = k);
        }
        int by = y + 19, bh = h - 19;
        if (tab.equals("settings")) settings(g, x, by, w, bh, mx, my, sink);
        else if (!ClientCallLog.synced()) Ui.text(g, Component.translatable("tcgshop.stats.loading"), x, by + bh / 2 - 5, w, 10, Ui.MUTED, false);
        else if (tab.equals("recents")) recents(g, x, by, w, bh, mx, my, sink);
        else contacts(g, x, by, w, bh, mx, my, sink);
    }

    // ------------------------------------------------------------------ people

    private static String partnerOf(String who) { return who.startsWith("partner:") ? who.substring(8) : ""; }

    private static String profOf(String who) {
        String id = who.substring(who.indexOf(':') + 1);
        return CallScripts.PROFS.contains(id) ? id : "oak";
    }

    static Component name(String who) {
        if (who.startsWith("npc:") && ContactArt.is(who.substring(4))) return ContactArt.name(who.substring(4));
        return who.startsWith("npc:") ? Component.translatable("tcgshop.phone.contact." + who.substring(4)) : PartnerPortrait.name(partnerOf(who), profOf(who));
    }

    private static int accent(String who) {
        return switch (who) {
            case "npc:wholesaler", "npc:don", "npc:wren" -> ContactArt.accent(who.substring(4));
            case "npc:furniture" -> 0xFF6D9F3A;
            case "npc:collector" -> 0xFF8E44AD;
            default -> PartnerPortrait.accent(partnerOf(who), profOf(who));
        };
    }

    private static final ItemStack PALM = new ItemStack(dev.tcgshop.shop.CleanBlocks.POTTED_PALM);

    /** Small round-cornered avatar. */
    private static void avatar(GuiGraphics g, String who, int x, int y, int s) {
        if (who.startsWith("partner:") && !PartnerPortrait.legacyLook(partnerOf(who), "neutral")) {
            PartnerPortrait.head(g, partnerOf(who), x + s / 2, y + s / 2, s / 2);
            return;
        }
        Ui.rounded(g, x, y, s, s, 4, 0xFFFFFFFF);
        if (who.startsWith("npc:")) npc(g, who, x + 1, y + 1, s - 2, s - 2);
        else {
            Ui.rounded(g, x + 1, y + 1, s - 2, s - 2, 3, 0xFF2A3350);
            CallArt.head(g, profOf(who), CallArt.NEUTRAL, x + 1, y + 1, s - 2);
        }
        Ui.cornerMask(g, x + 1, y + 1, s - 2, s - 2, 3, 0xFFFFFFFF);
    }

    /** The picture of an NPC contact: the Wholesaler only shows a silhouette, the others what they deal in. */
    private static void npc(GuiGraphics g, String who, int x, int y, int w, int h) {
        int acc = accent(who), cx = x + w / 2;
        g.fillGradient(x, y, x + w, y + h, Ui.darken(acc, 40), Ui.darken(acc, 110));
        if (ContactArt.is(who.substring(4))) {
            ContactArt.feed(g, who.substring(4), x, y, w, h, (System.currentTimeMillis() % 1_000_000L) / 1000.0);
            return;
        }
        int s = Math.min(w, h);
        if (who.equals("npc:collector")) {
            PhoneGlyphs.draw(g, "card", cx - s / 2, y + (h - s) / 2, s);
            return;
        }
        float k = s * 0.75f / 16f;
        var m = g.pose();
        m.pushPose();
        m.translate(cx, y + h / 2f, 0);
        m.scale(k, k, 1);
        g.renderItem(PALM, -8, -8);
        m.popPose();
    }

    private static Component why(ClientCallLog.Contact c) {
        return switch (c.why()) {
            case "" -> Component.translatable("tcgshop.calls.why.ready");
            case "tier" -> Component.translatable("tcgshop.phoneup.requires", PhoneClient.tierName(c.tier()));
            case "today" -> Component.translatable("tcgshop.calls.why.today", ClientCallLog.minutesLeft(c)); // 2.7.3
            default -> Component.translatable("tcgshop.calls.why." + c.why());
        };
    }

    private static int whyColor(ClientCallLog.Contact c) { return c.why().isEmpty() ? 0xFF6BE07B : c.why().equals("today") ? 0xFFFFD34D : RED; }

    /** One line at 3/4 size with an ellipsis. */
    private static void small(GuiGraphics g, String s, int x, int y, int w, int color) {
        var m = g.pose();
        m.pushPose();
        m.translate(x, y, 0);
        m.scale(0.75f, 0.75f, 1);
        g.drawString(Minecraft.getInstance().font, Ui.ellipsis(s, Math.round(w / 0.75f)), 0, 0, color, false);
        m.popPose();
    }

    private static boolean clipped(int ry, int rh, int y, int h) { return ry < y || ry + rh > y + h; }

    // ------------------------------------------------------------------ contacts

    private void contacts(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        List<ClientCallLog.Contact> cs = ClientCallLog.contacts();
        if (cs.isEmpty()) return;
        ClientCallLog.Contact cur = cs.get(0);
        for (ClientCallLog.Contact c : cs) if (c.key().equals(selected)) cur = c;
        int lw = Math.max(108, Math.min(170, w * 2 / 5));
        listScroll = Math.max(0, Math.min(listScroll, Math.max(0, cs.size() * ROW - h)));
        g.enableScissor(x, y, x + lw, y + h);
        for (int i = 0; i < cs.size(); i++) {
            ClientCallLog.Contact c = cs.get(i);
            int ry = y + i * ROW - (int) listScroll, rh = ROW - 2;
            boolean sel = c == cur, hover = Ui.in(mx, my, x, ry, lw, rh) && Ui.in(mx, my, x, y, lw, h);
            Ui.roundedGradient(g, x, ry, lw, rh, 6, sel ? Draw.withAlpha(accent(c.who()), 0.55f) : hover ? 0xFF323750 : 0xFF23273A, sel ? Draw.withAlpha(accent(c.who()), 0.25f) : 0xFF1A1D2B);
            if (sel) Ui.roundedOutline(g, x, ry, lw, rh, 6, 0xAAFFFFFF);
            avatar(g, c.who(), x + 4, ry + 3, 18);
            int tx = x + 26, tw = lw - 26 - 16;
            g.drawString(font, Ui.ellipsis(name(c.who()).getString(), tw), tx, ry + 4, c.why().equals("tier") ? 0xFFA8AEC2 : 0xFFFFFFFF, false);
            small(g, why(c).getString(), tx, ry + 14, tw, whyColor(c));
            if (c.why().equals("tier")) LockIcon.draw(g, x + lw - 13, ry + 7, 10, PhoneTier.of(c.tier()).color);
            else if (c.why().isEmpty()) CallArt.icon(g, CallArt.ICON_ANSWER, x + lw - 14, ry + 7, 10);
            int ay = Math.max(ry, y), ah = Math.min(ry + rh, y + h) - ay;
            if (ah > 4) sink.add(x, ay, lw, ah, () -> selected = c.key());
        }
        g.disableScissor();
        card(g, cur, x + lw + 6, y, w - lw - 6, h, mx, my, sink);
    }

    /** The chosen contact: a live window, who they are, and the call button. */
    private void card(GuiGraphics g, ClientCallLog.Contact c, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        String who = c.who(), partner = partnerOf(who), prof = profOf(who);
        boolean npc = who.startsWith("npc:"), mine = c.key().equals(PhoneContacts.PARTNER);
        int acc = accent(who);
        double t = Util.getMillis() / 1000.0;
        Ui.roundedGradient(g, x, y, w, h, 8, 0xFF23273A, 0xFF171A26);
        Ui.roundedOutline(g, x, y, w, h, 8, 0x33FFFFFF);
        int ww = w - 12, wh = Math.max(34, Math.min(ww * 9 / 16, h / 2 - 14)), wx = x + 6, wy = y + 6;
        Ui.rounded(g, wx - 1, wy - 1, ww + 2, wh + 2, 6, 0xFFFFFFFF);
        if (npc) npc(g, who, wx, wy, ww, wh);
        else if (!partner.isEmpty() && !PartnerPortrait.legacyLook(partner, "neutral")) PartnerPortrait.drawAnimated(g, partner, "neutral", wx, wy, ww, wh, t, 0);
        else {
            g.enableScissor(wx, wy, wx + ww, wy + wh);
            float s = Math.max(ww / (float) CallArt.LAB_W, wh / (float) CallArt.LAB_H);
            var pose = g.pose();
            pose.pushPose();
            pose.translate(wx + (ww - CallArt.LAB_W * s) / 2f, wy + (wh - CallArt.LAB_H * s) / 2f, 0);
            pose.scale(s, s, 1);
            g.blit(CallArt.lab(prof), 0, 0, 0, 0, CallArt.LAB_W, CallArt.LAB_H, CallArt.LAB_W, CallArt.LAB_H);
            pose.popPose();
            float size = wh * 0.98f;
            CallArt.portrait(g, prof, (t % 4.1) < 0.13 ? CallArt.BLINK : CallArt.NEUTRAL, wx + (ww - size) / 2f,
                    wy + wh - size + (float) Math.sin(t * 1.7) * size / 96f, size);
            g.disableScissor();
        }
        Ui.cornerMask(g, wx, wy, ww, wh, 5, 0xFFFFFFFF);
        String nm = Ui.ellipsis(name(who).getString(), ww - 20);
        Ui.rounded(g, wx + 5, wy + wh - 7, font.width(nm) + 10, 12, 4, acc);
        g.drawString(font, nm, wx + 10, wy + wh - 5, 0xFFFFFFFF, true);
        // the buttons, from the bottom up
        boolean ready = c.why().isEmpty();
        long now = Util.getMillis();
        boolean waiting = dialedAt > 0 && now - dialedAt < 4000, busy = refusedAt > 0 && now - refusedAt < 3500;
        boolean title = mine && ClientStory.finaleOpen(); // 2.3.0 (story): the finale
        int bw = Math.min(w - 12, 150), bx = x + (w - bw) / 2, by = y + h - 22;
        boolean beside = title && by - 30 < wy + wh + 7; // small phone: both buttons on one row
        int tbx = bx, tby = by - 30, tbw = bw;
        if (beside) {
            bw = (w - 16) / 2;
            bx = x + 6;
            tbx = bx + bw + 4;
            tby = by;
            tbw = bw;
        }
        Ui.button(g, bx, by, bw, 17, Component.translatable(waiting ? "tcgshop.call.connecting" : npc ? "tcgshop.calls.call" : "tcgshop.call.app.call"), mx, my, ready && !waiting, GREEN);
        if (ready && !waiting) sink.add(bx, by, bw, 17, () -> {
            dialedAt = Util.getMillis();
            refusedAt = -1;
            ClientCallLog.contact(c.key());
        });
        if (npc && !ready) dialedAt = -1; // the server answered (the call is used up)
        int bottom = by - 11;
        small(g, (busy ? busyText() : why(c)).getString(), x + 8, bottom + 1, w - 16, busy ? RED : whyColor(c));
        if (title) {
            if (!beside) bottom = tby;
            Ui.button(g, tbx, tby, tbw, 17, Component.translatable("tcgshop.story.app.title_match"), mx, my, true, 0xFFC9A227);
            sink.add(tbx, tby, tbw, 17, () -> ClientStory.send("title"));
        }
        // what fits in between
        int ly = wy + wh + 9;
        if (!npc) {
            Partners.Partner pp = Partners.find(partner);
            Component place = pp == null || pp.legacy() ? Component.translatable("tcgshop.prof." + prof + ".lab") : Component.translatable(Partners.groupKey(pp.group()));
            ly = line(g, place, x + 8, ly, w - 16, bottom, 0xFF9AA2BC);
            Component act = ClientStory.actTitle();
            if (act != null && mine) ly = line(g, act, x + 8, ly, w - 16, bottom, 0xFFE8C766);
        }
        Component desc = npc ? Component.translatable("tcgshop.calls.desc." + c.key()) : Partners.find(partner) == null ? Component.translatable("tcgshop.call.app.sub")
                : Component.translatable("tcgshop.call.app.sub.partner", name(who));
        for (FormattedCharSequence l : font.split(desc, w - 16)) {
            if (ly + 9 > bottom) break;
            g.drawString(font, l, x + 8, ly, 0xFFB8BED0, false);
            ly += 10;
        }
    }

    private static int line(GuiGraphics g, Component c, int x, int y, int w, int bottom, int color) {
        if (y + 9 > bottom) return y;
        g.drawString(Minecraft.getInstance().font, Ui.ellipsis(c.getString(), w), x, y, color, false);
        return y + 11;
    }

    // ------------------------------------------------------------------ recents

    private void recents(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        ClientCallLog.markSeen();
        List<ClientCallLog.Rec> log = ClientCallLog.log();
        if (log.isEmpty()) {
            Ui.text(g, Component.translatable("tcgshop.calls.recents.empty"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        boolean waiting = dialedAt > 0 && Util.getMillis() - dialedAt < 4000;
        boolean busy = refusedAt > 0 && Util.getMillis() - refusedAt < 3500;
        if (busy) {
            Ui.text(g, busyText(), x, y + h - 11, w, 10, RED, false);
            h -= 13;
        }
        logScroll = Math.max(0, Math.min(logScroll, Math.max(0, log.size() * ROW - h)));
        g.enableScissor(x, y, x + w, y + h);
        for (int i = 0; i < log.size(); i++) {
            ClientCallLog.Rec r = log.get(i);
            int ry = y + i * ROW - (int) logScroll, rh = ROW - 2;
            if (ry + rh < y || ry > y + h) continue;
            boolean lost = r.unanswered() && !r.returned();
            Ui.roundedGradient(g, x, ry, w, rh, 6, 0xFF23273A, 0xFF1A1D2B);
            avatar(g, r.who(), x + 5, ry + 3, 18);
            int col = switch (r.type()) {
                case CallState.IN -> 0xFF6BE07B;
                case CallState.OUT -> 0xFF6BC5FF;
                case CallState.SILENCED -> 0xFFB9A7FF;
                default -> RED;
            };
            if (r.type().equals(CallState.SILENCED)) PhoneGlyphs.moon(g, x + 32, ry + 12, 4, col);
            else g.drawString(font, r.type().equals(CallState.OUT) ? "↗" : "↙", x + 28, ry + 8, col, false);
            int bw = Math.min(64, w / 4), bx = x + w - bw - 4, tx = x + 40, tw = bx - tx - 4;
            g.drawString(font, Ui.ellipsis(name(r.who()).getString(), tw), tx, ry + 4, lost ? RED : 0xFFFFFFFF, false);
            small(g, Component.translatable("tcgshop.calls.type." + r.type()).append(" · ").append(age(ClientCallLog.age(r))).getString(), tx, ry + 14, tw, 0xFF9AA2BC);
            if (dev.tcgshop.calls.PhoneContacts.onlyCallsYou(r.who())) continue; // 2.7.1: Don Cobbledome calls you
            boolean full = !clipped(ry, rh, y, h);
            Ui.button(g, bx, ry + 4, bw, 15, Component.translatable(lost ? "tcgshop.call.kind.button" : "tcgshop.calls.call"), full ? mx : -9999, my, !waiting, GREEN);
            if (full && !waiting) sink.add(bx, ry + 4, bw, 15, () -> {
                dialedAt = Util.getMillis();
                refusedAt = -1;
                ClientCallLog.callBack(r);
            });
        }
        g.disableScissor();
    }

    private static Component age(long s) {
        if (s < 60) return Component.translatable("tcgshop.calls.age.now");
        if (s < 3600) return Component.translatable("tcgshop.calls.age.min", s / 60);
        if (s < 86400) return Component.translatable("tcgshop.calls.age.hour", s / 3600);
        return Component.translatable("tcgshop.calls.age.day", s / 86400);
    }

    // ------------------------------------------------------------------ settings

    private void settings(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        CallsConfig cfg = CallsConfig.INSTANCE;
        int rw = Math.min(w, 300);
        String[] onoff = {"tcgshop.settings.off", "tcgshop.settings.on"};
        boolean silent = ClientCallLog.silent();
        y = row(g, x, y, rw, "tcgshop.calls.silent", Component.translatable(onoff[silent ? 1 : 0]), silent ? 0xFF6B4FD8 : 0xFF39415E, mx, my, sink, () -> ClientCallLog.setSilent(!silent));
        for (FormattedCharSequence l : font.split(Component.translatable("tcgshop.calls.silent.help"), Math.round((rw - 12) / 0.75f))) { // 3/4 size: all of it fits on the smallest phone
            var m = g.pose();
            m.pushPose();
            m.translate(x + 6, y, 0);
            m.scale(0.75f, 0.75f, 1);
            g.drawString(font, l, 0, 0, Ui.MUTED, false);
            m.popPose();
            y += 8;
        }
        y += 3;
        int vol = (int) Math.round(cfg.ringtoneVolume * 4) * 25;
        y = row(g, x, y, rw, "tcgshop.calls.volume", Component.literal(vol + "%"), 0xFF39415E, mx, my, sink, () -> {
            cfg.ringtoneVolume = (vol >= 100 ? 0 : vol + 25) / 100.0;
            CallsConfig.save();
            if (cfg.ringtoneVolume > 0) ClientCall.ui(dev.tcgshop.calls.CallSounds.RING, 1.2f, (float) cfg.ringtoneVolume * 0.6f);
        });
        row(g, x, y, rw, "tcgshop.calls.blips", Component.translatable(onoff[cfg.talkBlips ? 1 : 0]), 0xFF39415E, mx, my, sink, () -> {
            cfg.talkBlips = !cfg.talkBlips;
            CallsConfig.save();
        });
    }

    private static int row(GuiGraphics g, int x, int y, int w, String key, Component value, int accent, int mx, int my, UpgradesPanel.Sink sink, Runnable change) {
        Font font = Minecraft.getInstance().font;
        Ui.roundedGradient(g, x, y, w, 19, 5, 0xFF23273A, 0xFF1A1D2B);
        g.drawString(font, Ui.ellipsis(Component.translatable(key).getString(), w - 78), x + 6, y + 6, 0xFFDDE3F0, false);
        Ui.button(g, x + w - 67, y + 2, 64, 14, value, mx, my, true, accent);
        sink.add(x + w - 67, y + 2, 64, 14, change);
        return y + 23;
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        if (tab.equals("recents")) logScroll -= v * 24;
        else listScroll -= v * 24;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key != GLFW.GLFW_KEY_PAGE_UP && key != GLFW.GLFW_KEY_PAGE_DOWN) return false;
        int i = List.of(TABS).indexOf(tab);
        tab = TABS[Math.floorMod(i + (key == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1), TABS.length)];
        return true;
    }
}
