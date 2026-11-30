package dev.tcgshop.lategame.nobility.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.nobility.NobleTitles;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 39) Empire app panel «Noble titles» (server: lategame.nobility.NobleTitles): a preview of your badge line,
 * the seven titles in order (owned: «Show» / «Shown»; next: «Buy»; the rest locked), "Don of the TCG" once Don
 * Cobbledome's title is bought, and «Hide title».
 */
public final class NoblePanel implements EmpirePanel {
    private static final String SYS = "nobles";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int n = d.getInt("n"), show = d.getInt("show");
        long[] prices = d.getLongArray("prices");
        long wallet = d.getLong("wallet");
        boolean don = d.getBoolean("don");
        // preview: what other players see above your name
        Ui.rounded(ctx, x, y, w, 18, 5, 0x66000000);
        Component preview = NobleClient.build(new int[]{show, d.getInt("prestige"), d.getInt("badge")});
        if (preview.getString().isBlank()) preview = Component.translatable("tcgshop.noble.preview_none");
        Ui.text(ctx, preview, x, y + 4, w, 10, 0xFFFFFFFF, true);
        Component me = Minecraft.getInstance().player == null ? Component.empty() : Minecraft.getInstance().player.getName();
        PanelKit.small(ctx, Component.translatable("tcgshop.noble.preview", me), x + 2, y + 21, w - 90, PanelKit.MUTED);
        PanelKit.button(ctx, sink, x + w - 84, y + 20, 84, 13, Component.translatable("tcgshop.noble.hide"), mx, my, show >= 0, 0xFF3A3F5C, y, y + h,
                () -> PanelKit.act(SYS, "show", t -> t.putInt("t", -1)));
        int top = y + 37, bottom = y + h, rh = 24;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        int rows = prices.length + (don ? 1 : 0);
        for (int r = 0; r < rows; r++, yy += rh) {
            int i = r < prices.length ? r : NobleTitles.DON;
            boolean owned = i == NobleTitles.DON || i < n, next = i == n, shown = i == show;
            PanelKit.card(ctx, x, yy, w, rh - 3, shown ? 0xCCFFD34D : owned ? 0x886BE07B : 0x553A3F5C);
            Component name = Component.translatable(i == NobleTitles.DON ? "tcgshop.noble.don" : "tcgshop.noble." + i);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(name.getString(), w - 110), x + 5, yy + 3, owned ? PanelKit.GOLD : next ? 0xFFFFFFFF : PanelKit.MUTED, false);
            PanelKit.small(ctx, i == NobleTitles.DON ? Component.translatable("tcgshop.noble.don_how") : Component.literal(PanelKit.money(prices[i])),
                    x + 5, yy + 13, w - 110, PanelKit.SOFT);
            int bx = x + w - 100, by = yy + 3;
            int idx = i;
            if (owned) PanelKit.button(ctx, sink, bx, by, 96, 15, Component.translatable(shown ? "tcgshop.noble.shown" : "tcgshop.noble.show"), mx, my, !shown,
                    PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "show", t -> t.putInt("t", idx)));
            else if (next) {
                long price = prices[i];
                PanelKit.payButton(ctx, sink, arm, "noble" + i, bx, by, 96, 15, Component.translatable("tcgshop.noble.buy"), price, mx, my, wallet >= price,
                        PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", t -> { t.putInt("t", idx); t.putLong("seen", price); }));
            } else Ui.text(ctx, Component.translatable("tcgshop.noble.locked"), bx, by + 3, 96, 10, PanelKit.MUTED, false);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
