package dev.tcgshop.client.pocket;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.masterball.api.client.PocketLook;
import dev.masterball.api.client.art.PocketPackArt;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/**
 * 2.2.0 (pocketlook): the TCG Pocket vs official TCG marks on flat screen drawings (pack opening, pack picker, reveal),
 * built on the API's {@link PocketLook}. Pocket packs and cards get a moving holographic sweep, a silver-cyan rim (cards)
 * and the cyan POCKET pill; official ones stay as they are, with the gold TCG pill only where a big card is shown.
 * Everything here is drawing only: no state, no gameplay.
 */
public final class PocketBadges {
    private PocketBadges() {}

    /** 2.2.0: width of the format pill {@link PocketLook#drawFormatPill} would draw. */
    public static int pillWidth(boolean pocket) {
        return Minecraft.getInstance().font.width(Component.translatable(pocket ? "masterball.pocket.pill.pocket" : "masterball.pocket.pill.official")) + 8;
    }

    /**
     * 2.2.0: after a pack was drawn flat (Draw.pack) at (x, y, w, h) with this texture: a Pocket pack gets the light sweep
     * over its body (generated wrapper only: a photo has its own shape) and the POCKET pill. Official packs: nothing.
     */
    public static void packOverlay(GuiGraphics ctx, ResourceLocation tex, float x, float y, float w, float h, float alpha) {
        if (!PocketLook.isPocketTexture(tex) || alpha <= 0.05f) return;
        float bx = x, bw = w;
        if (PocketLook.isGeneratedPocketTexture(tex)) {
            float in = w * PocketPackArt.insetFraction();
            bx += in;
            bw -= in * 2;
            sheen(ctx, bx, y, bw, h, 0.55f * alpha, PocketLook.sheenPhase(tex));
        }
        if (w >= 34 && alpha > 0.6f) {
            int pw = pillWidth(true);
            ctx.pose().pushPose();
            ctx.pose().translate(0, 0, 2);
            PocketLook.drawFormatPill(ctx, Math.round(bx + bw) - pw - 2, Math.round(y) + Math.max(3, Math.round(h * 0.07f)), true);
            ctx.pose().popPose();
        }
    }

    /**
     * 2.2.0: after a card face was drawn flat at (x, y, w, h): Pocket cards get the faint animated sheen and a thin
     * silver-cyan rim; with {@code pill} (big cards) the POCKET pill, or the gold TCG pill for official cards.
     */
    public static void cardOverlay(GuiGraphics ctx, ResourceLocation tex, float x, float y, float w, float h, float alpha, boolean pill) {
        boolean pocket = PocketLook.isPocketTexture(tex);
        if (pocket && alpha > 0.05f) {
            sheen(ctx, x, y, w, h, 0.32f * alpha, PocketLook.sheenPhase(tex));
            int a = Math.round(alpha * 255) << 24;
            int x0 = Math.round(x), y0 = Math.round(y), x1 = Math.round(x + w), y1 = Math.round(y + h);
            ctx.fill(x0, y0, x1, y0 + 1, a | (PocketLook.POCKET_RIM & 0xFFFFFF));
            ctx.fill(x0, y1 - 1, x1, y1, a | 0x8FB8D0);
            ctx.fill(x0, y0 + 1, x0 + 1, y1 - 1, a | (PocketLook.POCKET_RIM & 0xFFFFFF));
            ctx.fill(x1 - 1, y0 + 1, x1, y1 - 1, a | 0xA8D4E8);
        }
        if (pill && w >= 50 && alpha > 0.6f) formatPill(ctx, pocket, x + w, y);
    }

    /** 2.2.0: the format pill right-aligned at the top-right corner (rightX, topY) of a card or pack. */
    public static void formatPill(GuiGraphics ctx, boolean pocket, float rightX, float topY) {
        int pw = pillWidth(pocket);
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 2);
        PocketLook.drawFormatPill(ctx, Math.round(rightX) - pw - 3, Math.round(topY) + 3, pocket);
        ctx.pose().popPose();
    }

    /** The holographic band texture (pocket_sheen.png, 128 x 64, periodic every 64 px) slid across, additive. */
    private static void sheen(GuiGraphics ctx, float x, float y, float w, float h, float alpha, float phase) {
        int ix = Math.round(x), iy = Math.round(y), iw = Math.round(w), ih = Math.round(h);
        if (iw <= 0 || ih <= 0) return;
        ctx.flush();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.SRC_ALPHA, GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.setShaderColor(1f, 1f, 1f, Math.max(0f, Math.min(1f, alpha)));
        ctx.blit(PocketLook.SHEEN, ix, iy, iw, ih, phase * 64f, 0f, 64, 64, 128, 64);
        RenderSystem.setShaderColor(1f, 1f, 1f, 1f);
        RenderSystem.defaultBlendFunc();
    }
}
