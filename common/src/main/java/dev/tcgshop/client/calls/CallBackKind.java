package dev.tcgshop.client.calls;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.MessageKinds;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 2.2.0: phone message kind "call_back" (a missed / declined professor call; extra {script, prof, args}): the professor's
 * face, "Missed video call" and a «Call back» button that replays that call at once.
 */
public final class CallBackKind implements MessageKinds.Renderer {
    static final CallBackKind INSTANCE = new CallBackKind();
    private static final Component SNIPPET = Component.translatable("tcgshop.call.kind.snippet");

    private CallBackKind() {}

    @Override
    public Component snippet(PhoneAppsClient.Msg m) {
        return SNIPPET;
    }

    @Override
    public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
        Font tr = Minecraft.getInstance().font;
        String prof = m.extra().getString("prof");
        if (prof.isEmpty()) prof = "oak";
        String partner = m.extra().getString("partner"); // 2.3.0
        if (dev.tcgshop.partners.Partners.find(partner) == null && !dev.tcgshop.client.partners.ContactArt.is(partner)) partner = ""; // 2.4.0
        int acc = dev.tcgshop.client.partners.PartnerPortrait.accent(partner, prof), h = 48;
        Ui.rounded(g, x, y, w, h, 6, 0x55202638);
        Ui.roundedOutline(g, x, y, w, h, 6, Draw.withAlpha(acc, 0.8f));
        Ui.rounded(g, x + 5, y + 5, 26, 26, 5, 0xFFFFFFFF);
        Ui.rounded(g, x + 6, y + 6, 24, 24, 4, 0xFF2A3350);
        if (partner.isEmpty()) {
            CallArt.head(g, prof, CallArt.NEUTRAL, x + 6, y + 6, 24);
            Ui.cornerMask(g, x + 6, y + 6, 24, 24, 4, 0xFFFFFFFF);
        } else dev.tcgshop.client.partners.PartnerPortrait.head(g, partner, x + 18, y + 18, 12); // 2.3.0
        g.drawString(tr, Ui.ellipsis(dev.tcgshop.client.partners.PartnerPortrait.name(partner, prof).getString(), w - 44), x + 36, y + 7, 0xFFFFFFFF, false);
        CallArt.icon(g, CallArt.ICON_DECLINE, x + 36, y + 18, 9);
        g.drawString(tr, Ui.ellipsis(SNIPPET.getString(), w - 56), x + 48, y + 19, 0xFFFF9A90, false);
        if (dev.tcgshop.calls.PhoneContacts.onlyCallsYou(m.extra().getString("partner"))) return y + h + 4; // 2.7.1: Don Cobbledome cannot be called
        int bw = Math.min(w - 12, 120), by = y + h - 16;
        Ui.button(g, x + w - bw - 6, by - 1, bw, 14, Component.translatable("tcgshop.call.kind.button"), mx, my, true, 0xFF2FA85A);
        sink.add(x + w - bw - 6, by - 1, bw, 14, () -> ClientCall.callBack(m.id()));
        return y + h + 4;
    }
}
