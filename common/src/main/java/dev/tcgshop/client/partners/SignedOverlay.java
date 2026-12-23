package dev.tcgshop.client.partners;

import com.mojang.math.Axis;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.PartnerSigned;
import dev.tcgshop.partners.Partners;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0 (partners phase 4): how a partner-signed max-bond card looks: a gold handwritten-style signature (the partner's
 * name, slanted, with a soft shadow) and "To &lt;player&gt;" on the card face in the binder cells and the zoom view, plus
 * the tooltip / info line.
 */
public final class SignedOverlay {
    private SignedOverlay() {}

    public static final int GOLD = 0xFFFFC94A, GOLD_DARK = 0xFF7A5200;

    /** "Signed by Iono · To Steve" (null for any other stack). */
    @Nullable
    public static Component line(ItemStack st) {
        String p = PartnerSigned.partner(st);
        if (p == null) return null;
        Component name = Partners.find(p) != null ? Component.translatable(Partners.nameKey(p)) : Component.literal(p);
        return Component.translatable("tcgshop.signed.line", name, PartnerSigned.to(st)).withStyle(ChatFormatting.GOLD, ChatFormatting.ITALIC);
    }

    /** The signature over a card face of w x h whose top-left corner is the current origin (any pose already applied). */
    public static void face(GuiGraphics g, ItemStack st, float x, float y, float w, float h, float alpha) {
        String p = PartnerSigned.partner(st);
        if (p == null || w < 14) return;
        Font font = Minecraft.getInstance().font;
        String sig = Partners.find(p) != null ? Component.translatable(Partners.nameKey(p)).getString() : p;
        int sw = Math.max(1, font.width(sig));
        float s = Math.min(w * 0.62f / sw, h * 0.09f / 9f);
        if (s <= 0.05f) return;
        int gold = Draw.withAlpha(GOLD, alpha), shadow = Draw.withAlpha(GOLD_DARK, alpha * 0.8f);
        Component styled = Component.literal(sig).withStyle(ChatFormatting.ITALIC);
        g.flush();
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x + w * 0.52f, y + h * 0.66f, 30);
        pose.mulPose(Axis.ZP.rotationDegrees(-9));
        pose.scale(s, s, 1);
        g.drawString(font, styled, -sw / 2 + 1, -4 + 1, shadow, false);
        g.drawString(font, styled, -sw / 2, -4, gold, false);
        // an underline flourish
        g.fill(-sw / 2 - 2, 6, sw / 2 + 4, 7, gold);
        pose.popPose();
        String to = PartnerSigned.to(st);
        if (to == null || to.isEmpty() || w < 40) return;
        Component dedic = Component.translatable("tcgshop.signed.to", to).withStyle(ChatFormatting.ITALIC);
        int tw = Math.max(1, font.width(dedic));
        float ts = Math.min(s * 0.55f, w * 0.5f / tw);
        pose.pushPose();
        pose.translate(x + w * 0.52f, y + h * 0.66f + 9 * s + 2, 30);
        pose.mulPose(Axis.ZP.rotationDegrees(-9));
        pose.scale(ts, ts, 1);
        g.drawString(font, dedic, -tw / 2 + 1, 1, shadow, false);
        g.drawString(font, dedic, -tw / 2, 0, gold, false);
        pose.popPose();
    }

    /** Binder cell: the card face at x, y with width w (card ratio height). */
    public static void cell(GuiGraphics g, ItemStack st, int x, int y, int w) {
        if (!PartnerSigned.isSigned(st)) return;
        face(g, st, x, y, w, w / Draw.CARD_RATIO, 1f);
    }
}
