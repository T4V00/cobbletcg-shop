package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 1.2: big card preview of the trade screens (right-click a card; any click or Esc closes it). The card at most of the
 * screen height with its holo, and next to it: name, rarity, set and number, print variant, grade, value and how many
 * copies you own (Group A's badge).
 */
public final class CardZoom {
    private ItemStack card = ItemStack.EMPTY;
    private long price;
    private double openedAt;

    public boolean isOpen() { return !card.isEmpty(); }

    public void open(ItemStack st, long price) {
        if (!CardInfo.isCard(st)) return;
        card = st.copy();
        this.price = price;
        openedAt = System.nanoTime() / 1e9;
        OwnedBadge.refresh();
    }

    public void close() { card = ItemStack.EMPTY; }

    /** Draws it on top of everything (call last). */
    public void render(GuiGraphics ctx, int sw, int shh, int mx, int my) {
        if (card.isEmpty()) return;
        Font font = Minecraft.getInstance().font;
        double t = System.nanoTime() / 1e9;
        float in = (float) Draw.easeOutCubic(Mth.clamp((t - openedAt) / 0.22, 0, 1));
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(0, 0, 500);
        ctx.fill(0, 0, sw, shh, Draw.withAlpha(0xE0050608, in));
        int ch = Math.min(shh - 40, 300), cw = Math.round(ch * Draw.CARD_RATIO);
        int infoW = Math.min(200, sw - cw - 40);
        int total = cw + 16 + Math.max(0, infoW);
        int cx = (sw - total) / 2, cy = (shh - ch) / 2 + Math.round((1 - in) * 20);
        Rarity r = Rarity.of(card);
        Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw * 1.25f, ch * 1.1f, r.tier > 0 ? r.color : 0xFFFFFFFF, 0.35f * in);
        Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(card)), card, cx, cy, cw, ch, in);
        if (r.tier > 0) Draw.holo(ctx, cx, cy, cw, ch, r.tier, r.color, t, mx);
        Ui.outline(ctx, cx - 1, cy - 1, cw + 2, ch + 2, 0xCCFFFFFF);
        if (in >= 1) OwnedBadge.draw(ctx, card, cx, cy, Math.min(cw, 90));
        if (infoW > 60) {
            int ix = cx + cw + 16, iy = cy + 6;
            List<Component> lines = new ArrayList<>();
            var id = CardInfo.id(card);
            String setId = CardInfo.setId(id);
            CardCatalog.SetInfo si = CardCatalog.set(setId);
            lines.add(r.displayName().copy().withColor(r.color));
            lines.add(Component.translatable("tcgshop.zoom.set", si != null ? si.name() : setId, CardInfo.cardNumber(id)).withStyle(ChatFormatting.GRAY));
            PrintVariant v = PrintVariant.of(card);
            if (v != PrintVariant.STANDARD) lines.add(v.displayName().copy().withStyle(ChatFormatting.AQUA));
            int g = Grading.grade(card);
            if (g > 0) lines.add(Component.translatable("tcgshop.zoom.grade", String.format(Locale.ROOT, "%.1f", g / 10.0)).withStyle(ChatFormatting.LIGHT_PURPLE));
            lines.add(Component.translatable("tcgshop.zoom.value", PriceService.format(price)).withStyle(ChatFormatting.GOLD));
            lines.add(OwnedBadge.line(card));
            for (var l : font.split(card.getHoverName().copy().withStyle(ChatFormatting.BOLD), infoW)) {
                ctx.drawString(font, l, ix, iy, 0xFFFFFFFF, true);
                iy += 11;
            }
            iy += 4;
            for (Component l : lines) {
                for (var s : font.split(l, infoW)) {
                    ctx.drawString(font, s, ix, iy, 0xFFFFFFFF, false);
                    iy += 11;
                }
            }
            iy += 8;
            for (var s : font.split(Component.translatable("tcgshop.zoom.close").withStyle(ChatFormatting.DARK_GRAY), infoW)) {
                ctx.drawString(font, s, ix, iy, 0xFFFFFFFF, false);
                iy += 10;
            }
        }
        pose.popPose();
    }
}
