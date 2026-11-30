package dev.tcgshop.lategame.cards.client;

import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.cards.CardExtras;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b) inventory-slot marks drawn by DrawContextMixin: a premium slab finish gets a thin frame in its colour
 * around the slot (black diamond: dark frame with cyan corners, holographic: a colour-cycling frame), an error card a
 * small red "!" tag at the bottom left.
 */
public final class CardDecor {
    private CardDecor() {}

    public static void draw(GuiGraphics ctx, ItemStack st, int x, int y) {
        int f = Grading.isGraded(st) ? CardExtras.finish(st) : -1;
        boolean err = CardExtras.isMisprint(st);
        if (f < 0 && !err) return;
        var m = ctx.pose();
        m.pushPose();
        m.translate(0, 0, 190);
        if (f >= 0) {
            int c = CardExtras.FINISH_COLORS[f];
            if (f == 1) { // holographic: hue cycles with time
                float h = (System.currentTimeMillis() % 3000L) / 3000f;
                c = 0xFF000000 | net.minecraft.util.Mth.hsvToRgb(h, 0.55f, 1f) & 0xFFFFFF;
            }
            int frame = f == 2 ? 0xFF14161E : c;
            ctx.fill(x, y, x + 16, y + 1, frame);
            ctx.fill(x, y + 15, x + 16, y + 16, frame);
            ctx.fill(x, y, x + 1, y + 16, frame);
            ctx.fill(x + 15, y, x + 16, y + 16, frame);
            if (f == 2) { // black diamond: cyan corner sparks
                ctx.fill(x, y, x + 3, y + 1, c);
                ctx.fill(x, y, x + 1, y + 3, c);
                ctx.fill(x + 13, y + 15, x + 16, y + 16, c);
                ctx.fill(x + 15, y + 13, x + 16, y + 16, c);
            }
        }
        if (err) {
            ctx.fill(x, y + 10, x + 5, y + 16, 0xFF101018);
            ctx.fill(x, y + 11, x + 4, y + 16, CardExtras.ERROR_COLOR);
            ctx.fill(x + 1, y + 12, x + 3, y + 14, 0xFFFFFFFF);
            ctx.fill(x + 1, y + 15, x + 3, y + 16, 0xFFFFFFFF);
        }
        m.popPose();
    }
}
