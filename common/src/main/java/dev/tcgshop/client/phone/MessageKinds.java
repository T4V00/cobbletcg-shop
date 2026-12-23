package dev.tcgshop.client.phone;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): renderers for message kinds added by other systems (share_card, share_page, gift, trade_invite,
 * deck_recipe...). MessagesApp asks this registry for every kind other than text / loan_offer / raise. Register from a
 * client init only (the map is read on the render thread afterwards).
 */
public final class MessageKinds {
    private MessageKinds() {}

    public interface Renderer {
        /** Inbox line; null = the body text. */
        @Nullable Component snippet(PhoneAppsClient.Msg m);

        /** Box under the body of the open message; returns the next y. */
        int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink);
    }

    private static final Map<String, Renderer> KINDS = new HashMap<>();

    public static void register(String kind, Renderer r) {
        if (kind == null || r == null) return;
        KINDS.put(kind, r);
    }

    @Nullable
    public static Renderer get(String kind) {
        return kind == null ? null : KINDS.get(kind);
    }
}
