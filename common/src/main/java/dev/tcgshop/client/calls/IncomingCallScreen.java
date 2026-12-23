package dev.tcgshop.client.calls;

import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 2.2.0: the full-screen incoming call, shown instead of the phone when the phone is opened while a professor is calling
 * (PhoneScreen itself is not touched: CallsClient swaps the screen). Answer opens the video call; Decline (or Esc)
 * returns to the phone. The professor shows in a little window over the lab, with pulsing rings and the ring timer.
 */
public class IncomingCallScreen extends Screen {
    private final @Nullable Screen back;
    private final CallQueue.Call call;
    private final String prof;
    /** 2.3.0: the caller's partner id ("" = the professor). */
    private final String partner;
    private final long openedAt = Util.getMillis();
    private boolean done;

    public IncomingCallScreen(@Nullable Screen back, CallQueue.Call call) {
        super(Component.translatable("tcgshop.call.incoming"));
        this.back = back;
        this.call = call;
        this.partner = dev.tcgshop.client.partners.ContactArt.face(ClientCall.ringCtx()); // 2.4.0: + the faceless contacts
        // 2.3.0: a legacy professor partner is the professor of the call (the call may have been queued for another one)
        this.prof = dev.tcgshop.calls.CallScripts.PROFS.contains(partner) ? partner : call.prof().isEmpty() ? "oak" : call.prof();
        dev.tcgshop.client.partners.PartnerPortrait.rotate(dev.tcgshop.partners.Expressions.seed(call.id(), 0)); // 2.3.0 (phase 4)
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    /** The ring stopped (timeout / the server ended it): back to the phone. */
    void ringEnded() {
        if (done) return;
        done = true;
        minecraft.setScreen(back);
    }

    @Override
    public void tick() {
        if (!done && (ClientCall.ringing() == null || ClientCall.ringing().id() != call.id())) ringEnded();
    }

    private void answer() {
        if (done) return;
        done = true;
        if (ClientCall.ringing() == null || ClientCall.ringing().id() != call.id()) minecraft.setScreen(back);
        else ClientCall.answer(); // opens the call screen
    }

    private void decline() {
        if (done) return;
        done = true;
        ClientCall.decline();
        minecraft.setScreen(back);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_SPACE || key == GLFW.GLFW_KEY_Y) {
            answer();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_N || key == GLFW.GLFW_KEY_BACKSPACE) {
            decline();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    private int cx() { return width / 2; }

    private int btnY() { return Math.min(height - 40, height / 2 + 62); }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int by = btnY();
        if (Ui.in(mx, my, cx() - 70, by, 52, 30)) { answer(); return true; }
        if (Ui.in(mx, my, cx() + 18, by, 52, 30)) { decline(); return true; }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xE0080A12, 0xF0101420);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        double t = (Util.getMillis() - openedAt) / 1000.0;
        int acc = dev.tcgshop.client.partners.PartnerPortrait.accent(partner, prof);
        int cx = cx(), wy = Math.max(16, height / 2 - 92);
        g.drawCenteredString(font, Component.translatable("tcgshop.call.incoming"), cx, wy, 0xFF9AA2BC);
        Component calling = Component.translatable("tcgshop.call.calling", dev.tcgshop.client.partners.PartnerPortrait.name(partner, prof));
        g.drawCenteredString(font, calling, cx, wy + 12, 0xFFFFFFFF);
        // pulsing rings around the window
        int ww = 120, wh = 90, wx = cx - ww / 2, wyy = wy + 28;
        for (int r = 0; r < 3; r++) {
            double f = ((t * 0.8) + r / 3.0) % 1.0;
            int grow = (int) (f * 22);
            Ui.roundedOutline(g, wx - grow, wyy - grow, ww + grow * 2, wh + grow * 2, 10 + grow, Draw.withAlpha(acc, (float) (0.8 * (1 - f))));
        }
        // a little window: the lab and the professor (blinking now and then), shaking like a vibrating phone
        int shake = ((long) (t * 1000) % 1200) < 500 ? (int) Math.round(Math.sin(t * 90) * 1.5) : 0;
        int x = wx + shake;
        Ui.rounded(g, x - 2, wyy - 2, ww + 4, wh + 4, 9, 0xFFFFFFFF);
        if (!partner.isEmpty() && !dev.tcgshop.client.partners.PartnerPortrait.legacyLook(partner, "happy")) { // 2.3.0: the partner's portrait
            dev.tcgshop.client.partners.PartnerPortrait.drawAnimated(g, partner, "happy", x, wyy, ww, wh, t, 0);
        } else {
        g.enableScissor(x, wyy, x + ww, wyy + wh);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x - 10, wyy - 4, 0);
        float s = (ww + 20) / (float) CallArt.LAB_W;
        pose.scale(s, s, 1);
        g.blit(CallArt.lab(prof), 0, 0, 0, 0, CallArt.LAB_W, CallArt.LAB_H, CallArt.LAB_W, CallArt.LAB_H);
        pose.popPose();
        boolean blink = (t % 3.7) < 0.13;
        CallArt.portrait(g, prof, blink ? CallArt.BLINK : CallArt.SMILE, x + (ww - 84) / 2f, wyy + wh - 80, 84);
        g.disableScissor();
        }
        Ui.cornerMask(g, x, wyy, ww, wh, 8, 0xFFFFFFFF);
        // ring time left
        float left = ClientCall.ringLeft();
        Ui.progress(g, cx - 60, wyy + wh + 10, 120, 4, left, acc);
        // buttons
        int by = btnY();
        boolean ha = Ui.in(mx, my, cx - 70, by, 52, 30), hd = Ui.in(mx, my, cx + 18, by, 52, 30);
        float pulse = (float) (0.5 + 0.5 * Math.sin(t * 6));
        Ui.rounded(g, cx - 72, by - 2, 56, 34, 15, Draw.withAlpha(0xFF2FBF5A, 0.25f + 0.25f * pulse));
        Ui.roundedGradient(g, cx - 70, by, 52, 30, 14, ha ? 0xFF52E07C : 0xFF34C75F, ha ? 0xFF27994A : 0xFF208A40);
        CallArt.icon(g, CallArt.ICON_ANSWER, cx - 52, by + 7, 16);
        Ui.roundedGradient(g, cx + 18, by, 52, 30, 14, hd ? 0xFFFF6A5E : 0xFFE5483D, hd ? 0xFFC8352C : 0xFFA82A22);
        CallArt.icon(g, CallArt.ICON_DECLINE, cx + 36, by + 7, 16);
        // 2.3.0: controller: Answer / Decline
        Hotspots.add(g, cx - 70, by, 52, 30);
        Hotspots.add(g, cx + 18, by, 52, 30);
        g.drawCenteredString(font, Component.translatable("tcgshop.call.answer"), cx - 44, by + 34, 0xFFB8F0C8);
        g.drawCenteredString(font, Component.translatable("tcgshop.call.decline"), cx + 44, by + 34, 0xFFFFC0B8);
    }
}
