package dev.tcgshop.client.screen;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.trade.TradeMeter;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * 1.2: shared pieces of the trade screens: the fairness meter ({@link #meter}: zones "refused / good for you / fair /
 * good for them" with a needle, TradeMeter) and the confirmation summary shown before an offer is sent (both sides, their
 * totals, the verdict; Confirm / Back).
 */
public final class TradeSummary {
    public record Line(Component name, long price) {}

    private boolean open;
    private Component title = Component.empty(), verdict = Component.empty(), note = Component.empty();
    private int verdictColor;
    private List<Line> get = List.of(), give = List.of();
    private Runnable onConfirm = () -> {};
    private int[] ok, back;

    public boolean isOpen() { return open; }

    public void close() { open = false; }

    public void open(Component title, List<Line> get, List<Line> give, TradeMeter.Verdict v, Component note, Runnable onConfirm) {
        this.title = title;
        this.get = List.copyOf(get);
        this.give = List.copyOf(give);
        this.verdict = Component.translatable("tcgshop.tmeter." + v.key);
        this.verdictColor = color(v);
        this.note = note == null ? Component.empty() : note;
        this.onConfirm = onConfirm;
        open = true;
    }

    public static int color(TradeMeter.Verdict v) {
        return switch (v) {
            case REFUSED -> 0xFFFF6B6B;
            case GOOD_FOR_YOU -> 0xFF6BE07B;
            case FAIR -> 0xFF8FD3FF;
            case GOOD_FOR_THEM -> 0xFFFFB347;
        };
    }

    /**
     * The meter bar at (x, y), w wide, 6 high, with the verdict text under it on the left. minRatio 0 = no "refused" zone.
     * Returns the verdict.
     */
    public static TradeMeter.Verdict meter(GuiGraphics ctx, int x, int y, int w, long give, long get, double minRatio, boolean label) {
        Font font = Minecraft.getInstance().font;
        int refusedEnd = minRatio > 0 ? x + Math.round(w * TradeMeter.needle(Math.round(minRatio * 1000), 1000)) : x;
        int youEnd = x + Math.round(w * TradeMeter.needle(Math.round(TradeMeter.FAIR_LOW * 1000), 1000));
        int fairEnd = x + Math.round(w * TradeMeter.needle(Math.round(TradeMeter.FAIR_HIGH * 1000), 1000));
        ctx.fill(x - 1, y - 1, x + w + 1, y + 7, 0xCC000000);
        if (refusedEnd > x) ctx.fill(x, y, refusedEnd, y + 6, 0xFF8A2A2A);
        ctx.fill(refusedEnd, y, youEnd, y + 6, 0xFF2E8A4A);
        ctx.fill(youEnd, y, fairEnd, y + 6, 0xFF3A6FA8);
        ctx.fill(fairEnd, y, x + w, y + 6, 0xFFB0702A);
        ctx.fill(x, y, x + w, y + 2, 0x30FFFFFF);
        TradeMeter.Verdict v = TradeMeter.verdict(give, get, minRatio);
        if (give > 0 || get > 0) {
            int nx = x + Math.round(w * TradeMeter.needle(give, get));
            ctx.fill(nx - 1, y - 3, nx + 2, y + 9, 0xFFFFFFFF);
            ctx.fill(nx, y - 2, nx + 1, y + 8, 0xFF15151C);
        }
        if (label) {
            ctx.drawString(font, Component.translatable("tcgshop.tmeter.you_side"), x, y + 9, 0xFF6BE07B, false);
            Component them = Component.translatable("tcgshop.tmeter.them_side");
            ctx.drawString(font, them, x + w - font.width(them), y + 9, 0xFFFFB347, false);
        }
        return v;
    }

    /** Draws the summary on top of the screen (nothing when closed). */
    public void render(GuiGraphics ctx, int sw, int sh, int mx, int my) {
        if (!open) return;
        Font font = Minecraft.getInstance().font;
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(0, 0, 450);
        ctx.fill(0, 0, sw, sh, 0xB0050608);
        int rows = Math.max(Math.min(get.size(), 8), Math.min(give.size(), 8));
        int w = Math.min(sw - 20, 360), h = 86 + rows * 11 + (note.getString().isEmpty() ? 0 : 12);
        int x = (sw - w) / 2, y = (sh - h) / 2;
        ctx.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x77000000);
        Ui.roundedGradient(ctx, x, y, w, h, 8, 0xF8262B3C, 0xF8151824);
        Ui.roundedOutline(ctx, x, y, w, h, 8, Ui.GOLD);
        Draw.scaledCentered(ctx, title.copy().withStyle(ChatFormatting.BOLD), x + w / 2f, y + 7, 1f, Ui.GOLD);
        int col = (w - 24) / 2;
        long gt = column(ctx, font, x + 10, y + 22, col, Component.translatable("tcgshop.tsum.you_get"), get, 0xFF8BE08B);
        long vt = column(ctx, font, x + 14 + col, y + 22, col, Component.translatable("tcgshop.tsum.you_give"), give, 0xFFFFB0A0);
        int ty = y + 36 + rows * 11;
        ctx.fill(x + 10, ty, x + w - 10, ty + 1, 0x44FFFFFF);
        String a = PriceService.format(gt), b = PriceService.format(vt);
        ctx.drawString(font, a, x + 10 + col - font.width(a), ty + 4, Ui.GOLD, false);
        ctx.drawString(font, b, x + 14 + col * 2 - font.width(b), ty + 4, Ui.GOLD, false);
        Ui.text(ctx, verdict, x, ty + 16, w, 10, verdictColor, true);
        int ny = ty + 28;
        if (!note.getString().isEmpty()) {
            Ui.text(ctx, note, x + 6, ny, w - 12, 10, 0xFFE0B0FF, false);
            ny += 12;
        }
        int bw = (w - 30) / 2;
        ok = new int[]{x + 10, ny + 2, bw, 18};
        back = new int[]{x + 20 + bw, ny + 2, bw, 18};
        Ui.button(ctx, ok[0], ok[1], bw, 18, Component.translatable("tcgshop.tsum.confirm"), mx, my, true, 0xFF2E9C5A);
        Ui.button(ctx, back[0], back[1], bw, 18, Component.translatable("tcgshop.tsum.back"), mx, my, true, 0xFF39415E);
        pose.popPose();
    }

    private static long column(GuiGraphics ctx, Font font, int x, int y, int w, Component head, List<Line> lines, int color) {
        ctx.drawString(font, head.copy().withStyle(ChatFormatting.BOLD), x, y, color, false);
        long total = 0;
        int ly = y + 13;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            total += l.price();
            if (i >= 8) continue;
            String p = PriceService.format(l.price());
            String n = i == 7 && lines.size() > 8 ? Component.translatable("tcgshop.tsum.more", lines.size() - 7).getString()
                    : Ui.ellipsis(l.name().getString(), w - font.width(p) - 6);
            ctx.drawString(font, n, x, ly, 0xFFE4E8F4, false);
            if (!(i == 7 && lines.size() > 8)) ctx.drawString(font, p, x + w - font.width(p), ly, 0xFFE8D9A8, false);
            ly += 11;
        }
        if (lines.isEmpty()) ctx.drawString(font, Component.translatable("tcgshop.tsum.nothing"), x, ly, Ui.MUTED, false);
        return total;
    }

    /** While open it takes every click: Confirm runs the action, Back closes. */
    public boolean mouseClicked(double mx, double my) {
        if (!open) return false;
        if (ok != null && Ui.in(mx, my, ok[0], ok[1], ok[2], ok[3])) {
            open = false;
            onConfirm.run();
        } else if (back != null && Ui.in(mx, my, back[0], back[1], back[2], back[3])) open = false;
        return true;
    }
}
