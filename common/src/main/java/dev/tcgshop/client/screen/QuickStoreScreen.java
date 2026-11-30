package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.network.BinderActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * 1.3.5 (F1): "Store N card(s) in your Binder? Yes / No", opened by right-clicking with cards in hand
 * (TcgShopClient). Yes sends STORE_HELD; the server re-checks the hand and the Binder (binder.QuickStore).
 * Enter = Yes, Esc = No.
 */
public class QuickStoreScreen extends Screen {
    private static final int W = 230, H = 118, BW = 90, BH = 20;
    private final InteractionHand hand;
    private final ItemStack cards;
    private boolean answered;

    public QuickStoreScreen(InteractionHand hand, ItemStack cards) {
        super(Component.translatable("tcgshop.quickstore.title"));
        this.hand = hand;
        this.cards = cards.copy();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private void answer(boolean yes) {
        if (answered) return;
        answered = true;
        if (yes) ClientCollection.action(BinderActionPayload.STORE_HELD, CardInfo.id(cards).toString(), hand.ordinal());
        super.onClose();
    }

    @Override
    public void onClose() {
        answer(false);
    }

    @Override
    public void tick() {
        // the hand changed (dropped, swapped, used up): nothing left to ask about
        if (minecraft != null && minecraft.player != null && !answered) {
            ItemStack now = minecraft.player.getItemInHand(hand);
            if (!CardInfo.isCard(now) || !ItemStack.isSameItemSameComponents(now, cards)) answer(false);
        }
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0x88000000, 0xBB000000);
        int x = (width - W) / 2, y = (height - H) / 2;
        Ui.leather(ctx, x, y, W, H, 0xFF2A1F1A, 0xFF120C09);
        Draw.scaledCentered(ctx, title.copy().withStyle(ChatFormatting.BOLD), x + W / 2f, y + 7, 1.1f, 0xFFE0B33C);
        float ch = 72, cw = ch * Draw.CARD_RATIO;
        float cx = x + 12, cy = y + 22;
        Draw.glow(ctx, cx + cw / 2, cy + ch / 2, cw, ch, 0xFFE0B33C, 0.18f);
        Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(cards)), cards, cx, cy, cw, ch, 1f);
        int tx = (int) (cx + cw) + 10, ty = y + 26, tw = W - (tx - x) - 10;
        ItemStack live = minecraft != null && minecraft.player != null ? minecraft.player.getItemInHand(hand) : cards;
        int n = CardInfo.isCard(live) ? live.getCount() : cards.getCount();
        for (var line : font.split(Component.translatable("tcgshop.quickstore.question", n), tw)) {
            ctx.drawString(font, line, tx, ty, Ui.TEXT);
            ty += 10;
        }
        ty += 3;
        for (var line : font.split(cards.getHoverName(), tw)) {
            ctx.drawString(font, line, tx, ty, Ui.MUTED);
            ty += 10;
        }
        int by = y + H - BH - 8;
        Ui.button(ctx, x + 12, by, BW, BH, Component.translatable("tcgshop.quickstore.yes"), mouseX, mouseY, true, 0xFF2E7A3A);
        Ui.button(ctx, x + W - 12 - BW, by, BW, BH, Component.translatable("tcgshop.quickstore.no"), mouseX, mouseY, true, 0xFF7A2020);
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.quickstore.hint"), x + W / 2f, y + H + 4, 0.75f, Ui.MUTED);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        int x = (width - W) / 2, y = (height - H) / 2, by = y + H - BH - 8;
        if (Ui.in(mouseX, mouseY, x + 12, by, BW, BH)) { answer(true); return true; }
        if (Ui.in(mouseX, mouseY, x + W - 12 - BW, by, BW, BH)) { answer(false); return true; }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) { answer(true); return true; }
        return super.keyPressed(key, scan, mods);
    }
}
