package dev.tcgshop.client.calls;

import com.mojang.math.Axis;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.hud.Hud;
import dev.tcgshop.client.hud.HudElements;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * 2.2.0: the "Prof. Oak is calling…" banner (top centre, under the boss-bar area): a shaking phone glyph in time with
 * the vibration, the professor's face, how to answer (the bound key, or "use your phone"), how to decline, and the ring
 * time left. Drawn on the HUD, and over any open screen except the call screens themselves.
 */
public final class RingBanner {
    private RingBanner() {}

    private static final int W = 214, H = 44;
    /** 2.3.0: HUD layout entry. */
    private static final String ID = HudElements.RING;

    static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null || ClientCall.ringing() == null) return;
        draw(g, mc, g.guiWidth());
    }

    static void screen(Screen s, GuiGraphics g) {
        if (ClientCall.ringing() == null || s instanceof CallScreen || s instanceof IncomingCallScreen) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, 400);
        draw(g, Minecraft.getInstance(), g.guiWidth());
        g.pose().popPose();
    }

    private static void draw(GuiGraphics g, Minecraft mc, int sw) {
        CallQueue.Call c = ClientCall.ringing();
        if (c == null || !Hud.shown(ID)) return; // 2.3.0: HUD layout switch
        Font font = mc.font;
        String partner = dev.tcgshop.client.partners.ContactArt.face(ClientCall.ringCtx()); // 2.4.0: + the faceless contacts
        // 2.3.0: a legacy professor partner is the professor of the call
        String prof = dev.tcgshop.calls.CallScripts.PROFS.contains(partner) ? partner : c.prof().isEmpty() ? "oak" : c.prof();
        int acc = dev.tcgshop.client.partners.PartnerPortrait.accent(partner, prof);
        long el = ClientCall.ringElapsedMs();
        boolean buzzing = (el % 1200) < 500;
        float slide = Math.min(1f, el / 250f);
        float ease = 1 - (1 - slide) * (1 - slide);
        int shake = buzzing ? (int) Math.round(Math.sin(el / 1000.0 * 80) * 1.2) : 0;
        // 2.3.0: placed by the HUD layout (anchor, offset, scale, opacity); it slides in from its nearest vertical edge
        float s = Hud.scale(ID);
        int row = Hud.row(ID);
        float slideY = row == 0 ? -(1 - ease) * (H + 20) * s : row == 2 ? (1 - ease) * (H + 20) * s : 0;
        Hud.begin(g, ID, Hud.x(ID, W, sw) + shake, Hud.y(ID, H, g.guiHeight()) + slideY, row == 1 ? ease : 1f);
        try {
            body(g, font, partner, prof, acc, el, buzzing, c);
        } finally {
            Hud.end(g);
        }
    }

    /** 2.3.0: the banner at (0, 0) in its own units (the caller applied the layout). */
    private static void body(GuiGraphics g, Font font, String partner, String prof, int acc, long el, boolean buzzing, CallQueue.Call c) {
        int x = 0, y = 0;
        Ui.rounded(g, x + 1, y + 2, W, H, 8, Hud.bg(ID, 0x66000000));
        Ui.roundedGradient(g, x, y, W, H, 8, Hud.bg(ID, 0xF01A1F2E), Hud.bg(ID, 0xF00E111A));
        Ui.roundedOutline(g, x, y, W, H, 8, Draw.withAlpha(acc, 0.85f));
        g.fill(x + 1, y + 6, x + 3, y + H - 6, acc);

        // phone glyph, tilting while it buzzes
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x + 15, y + 17, 0);
        if (buzzing) pose.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(el / 1000.0 * 60) * 14));
        CallArt.icon(g, CallArt.ICON_PHONE, -8, -8, 16);
        pose.popPose();
        Hud.reapply(g);

        // the professor's face
        int hx = x + 28, hy = y + 7;
        Ui.rounded(g, hx - 1, hy - 1, 30, 30, 6, 0xFFFFFFFF);
        Ui.rounded(g, hx, hy, 28, 28, 5, 0xFF2A3350);
        boolean blink = (el % 3400) < 130;
        if (!partner.isEmpty()) dev.tcgshop.client.partners.PartnerPortrait.head(g, partner, hx + 14, hy + 14, 14); // 2.3.0
        else CallArt.head(g, prof, blink ? CallArt.BLINK : CallArt.SMILE, hx, hy, 28);
        Hud.reapply(g);
        Ui.cornerMask(g, hx, hy, 28, 28, 5, 0xFFFFFFFF);

        // text
        int tx = x + 64, tw = W - 70;
        int dots = 1 + (int) ((el / 400) % 3);
        Component calling = Component.translatable("tcgshop.call.calling", dev.tcgshop.client.partners.PartnerPortrait.name(partner, prof));
        String line1 = calling.getString();
        if (line1.endsWith("…")) line1 = line1.substring(0, line1.length() - 1) + ".".repeat(dots);
        g.drawString(font, Ui.ellipsis(line1, tw), tx, y + 6, 0xFFFFFFFF, true);
        Component answer = CallsClient.ANSWER.isUnbound()
                ? Component.translatable("tcgshop.call.hint.phone")
                : Component.translatable("tcgshop.call.hint.key", CallsClient.ANSWER.getTranslatedKeyMessage());
        g.drawString(font, Ui.ellipsis(answer.getString(), tw), tx, y + 18, 0xFFFFD34D, false);
        pose.pushPose();
        pose.translate(tx, y + 30, 0);
        pose.scale(0.75f, 0.75f, 1);
        g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.call.hint.decline").getString(), (int) (tw / 0.75f)), 0, 0, 0xFF9AA2BC, false);
        pose.popPose();
        // time left
        int bw = W - 16, fw = Math.round(bw * ClientCall.ringLeft());
        g.fill(x + 8, y + H - 4, x + 8 + bw, y + H - 3, 0x40FFFFFF);
        g.fill(x + 8, y + H - 4, x + 8 + fw, y + H - 3, acc);
    }
}
