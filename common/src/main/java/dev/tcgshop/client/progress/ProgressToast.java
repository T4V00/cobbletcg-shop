package dev.tcgshop.client.progress;

import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.toasts.Toast;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

/**
 * 2.2.0: slide-in toast for a completed objective ("Objective complete! +$X"), a completed chapter or the end goal.
 * Same look as RichAdvancementToast (opaque dark glass, accent frame, icon well).
 */
public final class ProgressToast implements Toast {
    public enum Kind { OBJECTIVE, CHAPTER, END }

    private static final int WIDTH = 190;
    private final Kind kind;
    private final ItemStack icon;
    private final Component header;
    private final FormattedCharSequence title;
    private final String reward;
    private final int accent;
    private boolean soundPlayed;

    public ProgressToast(Kind kind, ItemStack icon, Component title, long reward, int accent) {
        this.kind = kind;
        this.icon = icon;
        this.header = Component.translatable(switch (kind) {
            case OBJECTIVE -> "tcgshop.progress.toast.objective";
            case CHAPTER -> "tcgshop.progress.toast.chapter";
            case END -> "tcgshop.progress.toast.end";
        });
        Font font = Minecraft.getInstance().font;
        this.reward = reward > 0 ? "+" + PriceService.format(reward) : "";
        int room = WIDTH - 40 - (this.reward.isEmpty() ? 0 : font.width(this.reward) + 6);
        this.title = Component.literal(Ui.ellipsis(title.getString(), Math.max(40, room))).getVisualOrderText();
        this.accent = accent;
    }

    @Override
    public int width() {
        return WIDTH;
    }

    @Override
    public int height() {
        return 32;
    }

    @Override
    public Visibility render(GuiGraphics g, ToastComponent manager, long startTime) {
        Font font = manager.getMinecraft().font;
        int h = height();
        // 2.3.0: the HUD layout places the mod's toasts (or hides them)
        if (!dev.tcgshop.client.hud.Hud.beginToast(g, WIDTH, h)) return Visibility.HIDE;
        try {
        int a = kind == Kind.END ? 0xFFFFD34D : accent;
        String hid = dev.tcgshop.client.hud.HudElements.TOASTS;
        Ui.roundGradient(g, 0, 0, WIDTH, h, dev.tcgshop.client.hud.Hud.bg(hid, 0xFF262A3C), dev.tcgshop.client.hud.Hud.bg(hid, 0xFF161925));
        Ui.outline(g, 0, 0, WIDTH, h, a);
        g.fill(1, 1, 4, h - 1, a);
        Ui.round(g, 8, 5, 22, 22, 0xFF0E1019);
        Ui.outline(g, 8, 5, 22, 22, a);
        g.renderFakeItem(icon, 11, 8);
        g.drawString(font, header, 36, 6, a, false);
        g.drawString(font, title, 36, 18, 0xFFFFFFFF, true);
        if (!reward.isEmpty()) g.drawString(font, reward, WIDTH - 6 - font.width(reward), 6, 0xFFFFD34D, true);
        g.flush();
        } finally {
            dev.tcgshop.client.hud.Hud.end(g);
        }
        if (!soundPlayed && startTime > 0L) {
            soundPlayed = true;
            var sm = manager.getMinecraft().getSoundManager();
            if (kind == Kind.OBJECTIVE) sm.play(SimpleSoundInstance.forUI(TcgSounds.UI_COINS, 1f, 0.9f));
            else sm.play(SimpleSoundInstance.forUI(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, kind == Kind.END ? 0.9f : 1.15f, 1f));
        }
        long life = kind == Kind.OBJECTIVE ? 5000 : 7000;
        return startTime >= life * manager.getNotificationDisplayTimeMultiplier() ? Visibility.HIDE : Visibility.SHOW;
    }
}
