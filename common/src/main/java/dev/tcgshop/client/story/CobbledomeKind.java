package dev.tcgshop.client.story;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.MessageKinds;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: phone message kind "cobbledome" (Don Cobbledome's messages, sender Cobbledome Holdings): under the body, a
 * letterhead strip with his silhouette and "Private line · replies are not read". No buttons: he does not take calls.
 */
public final class CobbledomeKind implements MessageKinds.Renderer {
    public static final CobbledomeKind INSTANCE = new CobbledomeKind();

    private CobbledomeKind() {}

    @Override
    public @Nullable Component snippet(PhoneAppsClient.Msg m) {
        return null; // the message itself
    }

    @Override
    public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
        Font font = Minecraft.getInstance().font;
        int h = 34;
        Ui.rounded(g, x, y, w, h, 5, 0x66101114);
        Ui.roundedOutline(g, x, y, w, h, 5, 0x55A0A6B4);
        DonArt.head(g, x + 5, y + 5, 24);
        g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.story.don.sender").getString(), w - 40), x + 35, y + 7, 0xFFD0D4DE, false);
        g.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.story.don.line").getString(), w - 40), x + 35, y + 19, 0xFF7C8294, false);
        return y + h + 4;
    }
}
