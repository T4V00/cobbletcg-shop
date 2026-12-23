package dev.tcgshop.client.partners;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Partners;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;

/**
 * 2.3.0: phone Settings -> Partner: who calls you (a still of the video feed, name, group, region, birthday) and a
 * Change / Choose button that opens the partner picker over the phone.
 */
public final class PartnerSettings {
    private PartnerSettings() {}

    public static void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink, Screen phone) {
        Font font = Minecraft.getInstance().font;
        if (!ClientPartners.synced()) ClientPartners.requestSync();
        String id = ClientPartners.current();
        Partners.Partner p = Partners.find(id);
        g.drawString(font, Component.translatable("tcgshop.partner.settings.title"), x + 2, y + 2, 0xFFFFFFFF, true);
        int top = y + 14;
        // the video still (4:3) and the details beside it (below it when the panel is narrow)
        boolean side = w >= 200;
        int vw = side ? Math.min(w / 2 - 4, Math.round((h - 40) * 4 / 3f)) : Math.min(w, Math.round((h - 70) * 4 / 3f));
        vw = Math.max(40, vw);
        int vh = Math.round(vw * 3 / 4f);
        int acc = p != null ? p.accent() : 0xFF3A6FD8;
        Ui.rounded(g, x - 1, top - 1, vw + 2, vh + 2, 5, 0xFFFFFFFF);
        if (p != null) PartnerPortrait.draw(g, p.id(), "neutral", x, top, vw, vh);
        else {
            Ui.rounded(g, x, top, vw, vh, 4, 0xFF20263A);
            g.drawCenteredString(font, "?", x + vw / 2, top + vh / 2 - 4, Ui.MUTED);
        }
        Ui.cornerMask(g, x, top, vw, vh, 4, 0xFFFFFFFF);
        int ix = side ? x + vw + 8 : x, iy = side ? top : top + vh + 6, iw = side ? w - vw - 8 : w;
        if (p != null) {
            g.drawString(font, Ui.ellipsis(Component.translatable(p.nameKey()).getString(), iw), ix, iy, 0xFFFFFFFF, true);
            iy += 11;
            g.drawString(font, Ui.ellipsis(Component.translatable(Partners.groupKey(p.group())).getString(), iw), ix, iy, Draw.withAlpha(Ui.brighten(acc, 60), 1f), false);
            iy += 10;
            if (!p.region().isEmpty()) {
                g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.partner.region." + p.region()).getString(), iw), ix, iy, Ui.MUTED, false);
                iy += 10;
            }
            Component bday = Component.translatable("tcgshop.partner.birthday", Component.translatable("tcgshop.partner.month." + p.birthMonth()), p.birthDay());
            g.drawString(font, Ui.ellipsis(bday.getString(), iw), ix, iy, Ui.MUTED, false);
            iy += 12;
            if (ClientPartners.bondOn()) { // 2.3.0 (phase 3): bond hearts, tier and the next reward
                int b = ClientPartners.bond(p.id());
                BondHearts.draw(g, font, ix, iy + 1, b, false);
                String tier = BondHearts.tierName(b).getString() + "  " + b + "/" + dev.tcgshop.partners.Bond.MAX;
                g.drawString(font, Ui.ellipsis(tier, iw - BondHearts.WIDTH - 5), ix + BondHearts.WIDTH + 5, iy, 0xFFFFC0DA, false);
                iy += 10;
                int next = dev.tcgshop.partners.Bond.next(b);
                Component nx = next < 0 ? Component.translatable("tcgshop.bond.max")
                        : Component.translatable("tcgshop.bond.next", next, Component.translatable("tcgshop.bond.reward." + next));
                if (iy + 9 <= y + h - 20) {
                    g.drawString(font, Ui.ellipsis(nx.getString(), iw), ix, iy, Ui.MUTED, false);
                    iy += 10;
                }
            }
            iy += 4;
        } else {
            iy = paragraph(g, font, Component.translatable("tcgshop.partner.settings.none"), ix, iy, iw, Ui.MUTED, y + h - 20) + 4;
        }
        boolean gift = p != null && ClientPartners.bondOn(); // 2.3.0 (phase 3): «Send gift» beside «Change partner»
        int bw = gift ? Math.min((iw - 4) / 2, 110) : Math.min(iw, 130);
        if (iy + 18 > y + h) iy = y + h - 18;
        Ui.button(g, ix, iy, bw, 16, Component.translatable(p != null ? "tcgshop.partner.settings.change" : "tcgshop.partner.settings.choose"),
                mx, my, true, acc);
        sink.add(ix, iy, bw, 16, () -> Minecraft.getInstance().setScreen(new PartnerPickerScreen(phone, false)));
        if (gift) {
            boolean today = ClientPartners.giftToday();
            Ui.button(g, ix + bw + 4, iy, bw, 16, Component.translatable(today ? "tcgshop.bond.gift.done" : "tcgshop.bond.gift.button"), mx, my, true, 0xFFE0407A);
            sink.add(ix + bw + 4, iy, bw, 16, () -> Minecraft.getInstance().setScreen(new GiftScreen(phone)));
        }
        iy += 22;
        int hy = Math.max(iy, side ? top + vh + 6 : iy);
        if (hy + 10 <= y + h) paragraph(g, font, Component.translatable("tcgshop.partner.settings.hint"), x, hy, w, Ui.MUTED, y + h);
    }

    private static int paragraph(GuiGraphics g, Font font, Component text, int x, int y, int w, int color, int maxY) {
        for (FormattedText ft : font.getSplitter().splitLines(text, Math.max(20, w), Style.EMPTY)) {
            if (y + 9 > maxY) break;
            g.drawString(font, ft.getString(), x, y, color, false);
            y += 10;
        }
        return y;
    }
}
