package dev.tcgshop.social.friends.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

/**
 * 2.0.0 (Phase 6): a small overlay screen to choose a friend (share, gift). Picking one runs the action and returns to
 * the screen it was opened from; ESC / Cancel just returns. Offline friends can be picked (the server keeps messages and
 * gifts for them).
 */
public final class FriendPickScreen extends Screen {
    private final Consumer<SocialClientApi.Friend> onPick;
    @Nullable private final Screen parent;
    private double scroll;

    private FriendPickScreen(Component title, Consumer<SocialClientApi.Friend> onPick, @Nullable Screen parent) {
        super(title);
        this.onPick = onPick;
        this.parent = parent;
    }

    public static void open(Component title, Consumer<SocialClientApi.Friend> onPick) {
        Minecraft mc = Minecraft.getInstance();
        SocialClientApi.refresh();
        mc.setScreen(new FriendPickScreen(title, onPick, mc.screen));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int pw() { return Math.min(220, width - 20); }

    private int ph() { return Math.min(220, height - 20); }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        if (parent != null) parent.render(g, -1, -1, delta);
        Hotspots.cover(); // 2.3.0: the parent's controller targets lie under the picker
        g.fill(0, 0, width, height, 0x99000000);
        int w = pw(), h = ph(), x = (width - w) / 2, y = (height - h) / 2;
        Ui.roundedGradient(g, x, y, w, h, 8, 0xF01F2333, 0xF0171A26);
        Ui.roundedOutline(g, x, y, w, h, 8, 0xFF3A6FD8);
        Ui.text(g, title.copy().withStyle(ChatFormatting.BOLD), x, y + 8, w, 10, 0xFFFFFFFF, true);
        List<SocialClientApi.Friend> list = SocialClientApi.friends();
        int top = y + 24, bottom = y + h - 28, rowH = 18;
        scroll = Mth.clamp(scroll, 0, Math.max(0, list.size() * rowH - (bottom - top)));
        if (list.isEmpty()) Ui.text(g, Component.translatable("tcgshop.social.pick.none"), x, top + 20, w, 10, Ui.MUTED, false);
        g.enableScissor(x + 1, top, x + w - 1, bottom);
        for (int i = 0; i < list.size(); i++) {
            int ry = top + i * rowH - (int) scroll;
            if (ry + rowH < top || ry > bottom) continue;
            SocialClientApi.Friend f = list.get(i);
            boolean hover = Ui.in(mx, my, x + 6, ry, w - 12, rowH - 2) && my >= top && my < bottom;
            Ui.rounded(g, x + 6, ry, w - 12, rowH - 2, 4, hover ? 0xFF2B4A7A : 0xFF1F2436);
            int hy0 = Math.max(ry, top), hy1 = Math.min(ry + rowH - 2, bottom); // 2.3.0: controller hotspot (visible part of the row)
            if (hy1 > hy0) Hotspots.add(g, x + 6, hy0, w - 12, hy1 - hy0);
            g.drawString(font, (f.online() ? "● " : "○ ") + f.name(), x + 12, ry + 4, f.online() ? 0xFF6BE07B : 0xFFCCD2E6, false);
        }
        g.disableScissor();
        int bw = 80;
        Ui.button(g, x + (w - bw) / 2, y + h - 22, bw, 16, Component.translatable("gui.cancel"), mx, my, true, 0xFF39415E);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        int w = pw(), h = ph(), x = (width - w) / 2, y = (height - h) / 2;
        int bw = 80;
        if (Ui.in(mx, my, x + (w - bw) / 2, y + h - 22, bw, 16)) { onClose(); return true; }
        List<SocialClientApi.Friend> list = SocialClientApi.friends();
        int top = y + 24, bottom = y + h - 28, rowH = 18;
        if (my >= top && my < bottom) {
            int i = (int) ((my - top + scroll) / rowH);
            if (i >= 0 && i < list.size() && Ui.in(mx, my, x + 6, top + i * rowH - (int) scroll, w - 12, rowH - 2)) {
                SocialClientApi.Friend f = list.get(i);
                onClose();
                onPick.accept(f);
                return true;
            }
        }
        if (!Ui.in(mx, my, x, y, w, h)) { onClose(); return true; }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll -= sy * 18;
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) { onClose(); return true; }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(parent);
    }
}
