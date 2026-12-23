package dev.tcgshop.client.phone;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tcgshop.client.binder.Ui;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 1.0: notices shown INSIDE the phone (and the Wholesaler's stall): purchase done, not enough money, locked product...
 * <p>
 * Drawn as an opaque card on its own layer: DrawContext batches fills and text and flushes them later, so a popup drawn at
 * the same depth let the app's text show through it. Here the app is flushed first (ctx.draw()), the card is raised to
 * {@link #Z} (above the GUI items, below vanilla tooltips) and fully opaque, and clicks on it never reach the app underneath.
 */
public final class PhoneNotices {
    private PhoneNotices() {}

    public enum Kind {
        SUCCESS(0xFF3FB86A), ERROR(0xFFE0533D), INFO(0xFF4F8FE8);

        public final int color;

        Kind(int color) { this.color = color; }
    }

    /** link = message id the notice opens when clicked (1.0 Messages app), or -1. */
    private record Notice(Kind kind, Component title, Component body, ItemStack icon, double at, double life, long link) {}

    /** Depth of the phone's overlay layer (GUI items are drawn at about 150-260, vanilla tooltips at 400). */
    public static final float Z = 300;
    private static final int PANEL_TOP = 0xFF262B3D, PANEL_BOTTOM = 0xFF171A27, SHADOW = 0xFF06070C;

    private static Notice current;
    /** Rectangle drawn in the last frame (x, y, w, h), or null. */
    private static int[] rect;
    /** Message linked by the last notice the player clicked (-1 = none); read with {@link #consumeClickedLink()}. */
    private static long clickedLink = -1;

    private static double now() { return System.nanoTime() / 1e9; }

    public static void push(Kind kind, Component title, Component body, ItemStack icon) {
        push(kind, title, body, icon, -1);
    }

    /**
     * 2.0.0: a notice of a category (messages|shop|social|events|system), hidden when the player turned that category
     * off in Settings -> Notifications. Errors always show (they answer something the player just did).
     */
    public static void push(Kind kind, Component title, Component body, ItemStack icon, String category) {
        if (kind != Kind.ERROR && !dev.tcgshop.client.phone.home.PhoneClientConfig.notify(category == null ? "system" : category)) return;
        show(kind, title, body, icon, -1);
    }

    /** Same, linked to a phone message: clicking the notice opens it in the Messages app. */
    public static void push(Kind kind, Component title, Component body, ItemStack icon, long link) {
        // 2.0.0: message notices are the "messages" category, the rest "system"
        if (kind != Kind.ERROR && !dev.tcgshop.client.phone.home.PhoneClientConfig.notify(link >= 0 ? "messages" : "system")) return;
        show(kind, title, body, icon, link);
    }

    private static void show(Kind kind, Component title, Component body, ItemStack icon, long link) {
        current = new Notice(kind, title, body, icon == null ? ItemStack.EMPTY : icon, now(), kind == Kind.ERROR ? 5.0 : link >= 0 ? 5.0 : 3.8, link);
        // 1.1: a short sound per notice (purchase done / info; errors keep the server's "no" sound)
        Minecraft mc = Minecraft.getInstance();
        if (kind != Kind.ERROR && mc.getSoundManager() != null)
            mc.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(kind == Kind.SUCCESS ? dev.tcgshop.TcgSounds.PHONE_BUY : dev.tcgshop.TcgSounds.PHONE_NOTIFY, 1f));
    }

    /** The message linked by the notice that was just clicked (-1 = none), and forgets it. */
    public static long consumeClickedLink() {
        long l = clickedLink;
        clickedLink = -1;
        return l;
    }

    public static void clear() {
        current = null;
        rect = null;
    }

    public static boolean active() {
        return current != null && now() - current.at < current.life;
    }

    /** Is the mouse over the notice drawn last frame? (the screen hides the mouse from the app underneath). */
    public static boolean contains(double mx, double my) {
        return rect != null && Ui.in(mx, my, rect[0], rect[1], rect[2], rect[3]);
    }

    /** A click on the notice closes it and is consumed (never reaches the app underneath). */
    public static boolean click(double mx, double my) {
        if (!contains(mx, my)) return false;
        if (current != null) clickedLink = current.link;
        clear();
        return true;
    }

    /**
     * Draws the current notice as a card of width w whose top edge is y (it slides in from above). Call it AFTER the
     * content it covers and inside the area's scissor.
     */
    public static void render(GuiGraphics ctx, int x, int y, int w, int mouseX, int mouseY) {
        rect = null;
        Notice n = current;
        if (n == null) return;
        double age = now() - n.at;
        if (age >= n.life) {
            current = null;
            return;
        }
        Font tr = Minecraft.getInstance().font;
        boolean icon = !n.icon.isEmpty();
        int tx0 = x + 11 + (icon ? 22 : 0), textW = Math.max(40, x + w - 8 - tx0);
        List<FormattedCharSequence> lines = tr.split(n.body, textW);
        if (lines.size() > 4) lines = lines.subList(0, 4);
        int h = Math.max(icon ? 32 : 0, 19 + lines.size() * 10 + 6);
        double in = Mth.clamp(age / 0.18, 0, 1), out = Mth.clamp((n.life - age) / 0.22, 0, 1);
        double k = Math.min(1 - Math.pow(1 - in, 3), 1 - Math.pow(1 - out, 3));
        int yy = y - (int) Math.round((1 - k) * (h + 10));
        boolean hover = Ui.in(mouseX, mouseY, x, yy, w, h);

        ctx.flush(); // flush the app (batched fills/text) before the opaque layer
        PoseStack m = ctx.pose();
        m.pushPose();
        m.translate(0, 0, Z);
        Ui.rounded(ctx, x + 1, yy + 2, w, h, 8, SHADOW);
        Ui.roundedGradient(ctx, x, yy, w, h, 8, hover ? Ui.brighten(PANEL_TOP, 10) : PANEL_TOP, PANEL_BOTTOM);
        Ui.roundedOutline(ctx, x, yy, w, h, 8, n.kind.color);
        Ui.rounded(ctx, x + 4, yy + 5, 3, h - 10, 1, n.kind.color);
        if (icon) ctx.renderItem(n.icon, x + 12, yy + (h - 16) / 2);
        ctx.drawString(tr, n.title.copy().withStyle(ChatFormatting.BOLD), tx0, yy + 6, Ui.brighten(n.kind.color, 60), false);
        int ly = yy + 18;
        for (FormattedCharSequence l : lines) {
            ctx.drawString(tr, l, tx0, ly, 0xFFE4E8F4, false);
            ly += 10;
        }
        ctx.drawString(tr, "✕", x + w - 11, yy + 5, hover ? 0xFFFFFFFF : 0xFF8A90A8, false);
        // remaining time
        int bw = (int) Math.round((w - 20) * (1 - age / n.life));
        ctx.fill(x + 10, yy + h - 3, x + 10 + Math.max(0, bw), yy + h - 2, n.kind.color);
        ctx.flush();
        m.popPose();
        rect = new int[]{x, Math.max(yy, y - 2), w, h - Math.max(0, Math.max(yy, y - 2) - yy)};
        dev.tcgshop.client.gamepad.Hotspots.add(ctx, rect[0], rect[1], rect[2], rect[3]); // 2.3.0: controller hotspot (tap = close)
    }
}
