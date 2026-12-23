package dev.tcgshop.client.binder;

import dev.tcgshop.binder.BinderServer;
import dev.tcgshop.binder.PersonalBinderData;
import dev.tcgshop.binder.PersonalBinderMeta;
import dev.tcgshop.client.phone.UpgradesPanel;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import java.util.function.IntConsumer;

/**
 * 2.0.0: Personal Binder page overview: every page as a small thumbnail (pocket colours = rarity, pink = wish), the open
 * spread outlined in gold, page names under the thumbnails; a click jumps to that page. Only plain fills are drawn (no
 * card faces) and the pocket colours are cached per binder data instance, so hundreds of pages stay cheap.
 */
public final class PageOverview {
    private double scroll;
    private PersonalBinderData colorsFor;
    private int colorsLayout;
    private int[] colors = new int[0];

    public void reset() {
        scroll = 0;
    }

    public void scroll(double v) {
        scroll -= v * 40;
    }

    private void ensureColors(PersonalBinderData d, int lay) {
        if (d == colorsFor && lay == colorsLayout) return;
        colorsFor = d;
        colorsLayout = lay;
        int n = d.slots().size();
        if (colors.length < n) colors = new int[n];
        for (int i = 0; i < n; i++) {
            String s = d.slots().get(i);
            if (s.isEmpty()) { colors[i] = 0; continue; }
            boolean wish = s.startsWith(BinderServer.WISH);
            Catalog.Card c = Catalog.card(wish ? s.substring(BinderServer.WISH.length()) : s);
            colors[i] = wish ? 0xFFFF6FA8 : c == null ? 0xFF808080 : (c.rarity().tier > 0 ? c.rarity().color : 0xFF6A8FB5) | 0xFF000000;
        }
    }

    /**
     * Draws the overlay panel (z 300) centred on a width x height screen. sink gets the click areas: the backdrop
     * (onClose), the panel (swallows clicks) and every visible thumbnail (jump.accept(page)).
     */
    public void render(GuiGraphics ctx, Font font, PersonalBinderData d, PersonalBinderMeta meta, int spread, int width, int height,
                       int mouseX, int mouseY, UpgradesPanel.Sink sink, Runnable onClose, IntConsumer jump) {
        int lay = meta.layout();
        ensureColors(d, lay);
        int w = Math.min(520, width - 30), h = Math.min(320, height - 30);
        int x = (width - w) / 2, y = (height - h) / 2;
        ctx.pose().pushPose();
        ctx.pose().translate(0, 0, 300);
        ctx.fill(0, 0, width, height, 0x88000000);
        sink.add(0, 0, width, height, onClose);
        Ui.leather(ctx, x, y, w, h, 0xFF2B2F42, 0xFF181B27);
        sink.add(x, y, w, h, () -> {});
        int pages = d.pages(lay);
        Ui.text(ctx, Component.translatable("tcgshop.binderui.overview_title", pages).withStyle(ChatFormatting.BOLD), x, y + 5, w, 12, Ui.GOLD, true);
        int cols = PersonalBinderScreen.layoutCols(lay), rows = PersonalBinderScreen.layoutRows(lay);
        int tw = 44, th = 58, gap = 6, labelH = 9;
        int perRow = Math.max(1, (w - 16 + gap) / (tw + gap));
        int top = y + 22, viewH = h - 30;
        int totalRows = (pages + perRow - 1) / perRow;
        scroll = Mth.clamp(scroll, 0, Math.max(0, totalRows * (th + labelH + gap) - viewH));
        int curA = spread * 2, curB = spread * 2 + 1;
        int cw = (tw - 4 - (cols - 1)) / cols, chh = (th - 4 - (rows - 1)) / rows;
        ctx.enableScissor(x + 2, top, x + w - 2, top + viewH);
        int firstRow = Math.max(0, (int) (scroll / (th + labelH + gap)));
        for (int p = firstRow * perRow; p < pages; p++) {
            int px = x + 8 + (p % perRow) * (tw + gap);
            int py = top + (p / perRow) * (th + labelH + gap) - (int) scroll;
            if (py > top + viewH) break;
            if (py + th + labelH < top) continue;
            boolean hover = Ui.in(mouseX, mouseY, px, py, tw, th + labelH) && mouseY >= top && mouseY < top + viewH;
            ctx.fill(px, py, px + tw, py + th, dev.tcgshop.client.ui.NightMode.pick(0xFFEDE8DC, 0xFF262833)); // 2.2.1: night paper
            Ui.outline(ctx, px, py, tw, th, p == curA || p == curB ? Ui.GOLD : hover ? 0xFFFFFFFF : dev.tcgshop.client.ui.NightMode.pick(0xFF8A8577, 0xFF3C3F4E));
            for (int i = 0; i < lay; i++) {
                int slot = p * lay + i;
                int cx = px + 2 + (i % cols) * (cw + 1), cy = py + 2 + (i / cols) * (chh + 1);
                int col = slot < d.slots().size() ? colors[slot] : 0;
                ctx.fill(cx, cy, cx + cw, cy + chh, col == 0 ? 0x30808890 : col);
            }
            String nm = meta.pageName(p * lay);
            String lbl = Ui.ellipsis(nm.isEmpty() ? String.valueOf(p + 1) : (p + 1) + " " + nm, tw + 4);
            ctx.drawString(font, lbl, px + tw / 2 - font.width(lbl) / 2, py + th + 1, hover ? Ui.GOLD : Ui.MUTED, false);
            int target = p;
            int ay = Math.max(py, top), ah = Math.min(py + th + labelH, top + viewH) - ay;
            if (ah > 0) sink.add(px, ay, tw, ah, () -> jump.accept(target));
        }
        ctx.disableScissor();
        ctx.pose().popPose();
    }
}
