package dev.tcgshop.client.story;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.story.StoryLogic;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;

/**
 * 2.3.0: phone Settings -> Partner -> the Story row: «Story: On / Off». Turning it off takes a second click (it also stops
 * partner calls, hangouts, gifts and reactions); turning it on plays the prologue the next time the phone is opened (at
 * once if the phone is open and the prologue was never seen). Nothing earned is lost either way.
 */
public final class StorySettings {
    private StorySettings() {}

    private static long armedAt = -1;

    /** Draws the row at (x, y); returns its height (0 when the story system is disabled in the server config). */
    public static int render(GuiGraphics g, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
        if (!ClientStory.synced() || !ClientStory.enabled()) return 0;
        Font font = Minecraft.getInstance().font;
        boolean on = ClientStory.mode() == StoryLogic.ON;
        boolean armed = armedAt > 0 && Util.getMillis() - armedAt < 4000;
        int bw = Math.min(110, w / 3);
        Component label = Component.translatable("tcgshop.story.settings.label");
        g.drawString(font, label, x + 2, y + 4, 0xFFFFFFFF, true);
        Component state = Component.translatable(on ? "tcgshop.story.settings.on" : ClientStory.mode() == StoryLogic.OFF
                ? "tcgshop.story.settings.off" : "tcgshop.story.settings.undecided");
        g.drawString(font, Ui.ellipsis(state.getString(), w - bw - font.width(label) - 16), x + font.width(label) + 8, y + 4, on ? 0xFF7FD48A : 0xFF9AA2BC, false);
        Component btn = Component.translatable(on ? (armed ? "tcgshop.story.settings.confirm_off" : "tcgshop.story.settings.turn_off") : "tcgshop.story.settings.turn_on");
        int bx = x + w - bw;
        Ui.button(g, bx, y, bw, 16, btn, mx, my, true, on ? (armed ? 0xFFC0392B : 0xFF5A6070) : 0xFF2FA85A);
        sink.add(bx, y, bw, 16, () -> {
            if (on && !armed) {
                armedAt = Util.getMillis();
                return;
            }
            armedAt = -1;
            ClientStory.send(on ? "off" : "on");
            if (!on) ClientStory.allowAgain();
        });
        int yy = y + 20;
        Component hint = armed ? Component.translatable("tcgshop.story.settings.off_warn")
                : on ? Component.translatable("tcgshop.story.settings.on_hint") : Component.translatable("tcgshop.story.settings.off_hint");
        for (FormattedCharSequence l : font.split(hint, w - 4)) {
            g.drawString(font, l, x + 2, yy, armed ? 0xFFFF9A90 : 0xFF9AA2BC, false);
            yy += 9;
        }
        g.fill(x, yy + 3, x + w, yy + 4, 0x30FFFFFF);
        return yy + 8 - y;
    }
}
