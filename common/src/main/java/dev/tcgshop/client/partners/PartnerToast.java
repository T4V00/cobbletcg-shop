package dev.tcgshop.client.partners;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.hud.Hud;
import dev.tcgshop.client.hud.HudElements;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Partners;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

import java.util.List;

/**
 * 2.3.0 (partners phase 4): a short reaction of the partner (pack night pull, practice duel result, shop shift...) in a
 * card at the top right: their round portrait, name, the line typed in their pace and the bond gained. Drawn on the HUD
 * and over any screen (so it shows over the pack-opening screen), for a few seconds.
 */
public final class PartnerToast {
    private PartnerToast() {}

    private static final int W = 210;
    /** 2.3.0: HUD layout entry. */
    private static final String ID = HudElements.PARTNER_TOAST;
    private static final long SHOW_MS = 9000;

    private static String partner = "";
    private static Component text = Component.empty();
    private static int gained;
    private static long at = -1;

    public static void show(String partnerId, Component line, int bond) {
        if (Partners.find(partnerId) == null) return;
        partner = partnerId;
        text = line;
        gained = bond;
        at = Util.getMillis();
    }

    public static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.hideGui || mc.screen != null) return;
        draw(g, mc);
    }

    public static void screen(Screen s, GuiGraphics g) {
        if (s instanceof dev.tcgshop.client.calls.CallScreen || s instanceof HangoutScreen) return;
        g.pose().pushPose();
        g.pose().translate(0, 0, 420);
        draw(g, Minecraft.getInstance());
        g.pose().popPose();
    }

    private static void draw(GuiGraphics g, Minecraft mc) {
        if (at < 0) return;
        long el = Util.getMillis() - at;
        if (el > SHOW_MS) {
            at = -1;
            return;
        }
        Partners.Partner p = Partners.find(partner);
        if (p == null || !Hud.shown(ID)) return; // 2.3.0: HUD layout switch
        Font font = mc.font;
        float in = Math.min(1f, el / 220f), out = Math.min(1f, (SHOW_MS - el) / 300f);
        float a = Math.min(in, out);
        String full = text.getString();
        double cps = Math.max(10, dev.tcgshop.calls.CallsConfig.INSTANCE.textSpeed) * p.voice().speed();
        int shown = (int) Math.min(full.length(), el / 1000.0 * cps);
        int tw = W - 48;
        List<FormattedText> lines = font.getSplitter().splitLines(full, tw, Style.EMPTY);
        int h = Math.max(40, 18 + Math.min(4, lines.size()) * 10 + 4);
        // 2.3.0: placed by the HUD layout; it slides in from the side it is anchored to (none when centered)
        int col = Hud.col(ID);
        float slideX = (col == 2 ? 1 : col == 0 ? -1 : 0) * (1 - in) * 40 * Hud.scale(ID);
        Hud.begin(g, ID, Hud.x(ID, W, g.guiWidth()) + slideX, Hud.y(ID, h, g.guiHeight()));
        try {
            body(g, font, p, lines, h, a, tw, shown);
        } finally {
            Hud.end(g);
        }
    }

    /** 2.3.0: the card at (0, 0) in its own units. */
    private static void body(GuiGraphics g, Font font, Partners.Partner p, List<FormattedText> lines, int h, float a, int tw, int shown) {
        int x = 0, y = 0;
        int acc = p.accent();
        Ui.rounded(g, x + 1, y + 2, W, h, 8, Draw.withAlpha(Hud.bg(ID, 0x66000000), a));
        Ui.roundedGradient(g, x, y, W, h, 8, Draw.withAlpha(Hud.bg(ID, 0xF01A1F2E), a), Draw.withAlpha(Hud.bg(ID, 0xF00E111A), a));
        Ui.roundedOutline(g, x, y, W, h, 8, Draw.withAlpha(acc, 0.85f * a));
        PartnerPortrait.head(g, partner, x + 20, y + 20, 14);
        Hud.reapply(g);
        g.drawString(font, Ui.ellipsis(Component.translatable(p.nameKey()).getString(), tw - 30), x + 40, y + 5, Draw.withAlpha(0xFFFFFFFF, a), true);
        if (gained > 0) {
            String gs = "+" + gained + " \u2665";
            g.drawString(font, gs, x + W - 8 - font.width(gs), y + 5, Draw.withAlpha(0xFFFF7EB0, a), true);
        }
        int ly = y + 17, used = 0;
        for (FormattedText ft : lines) {
            if (ly > y + h - 10) break;
            String l = ft.getString();
            int take = Math.max(0, Math.min(l.length(), shown - used));
            used += l.length();
            g.drawString(font, l.substring(0, take), x + 40, ly, Draw.withAlpha(0xFFE6E9F2, a), false);
            ly += 10;
        }
    }
}
