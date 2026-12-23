package dev.tcgshop.coins.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Coin3D;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.coins.CoinDesigns;
import dev.tcgshop.duel.Cosmetics;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 2.2.1: the Coin Case (sneak + right-click a collector coin): every collector coin design in a grid (registered ones
 * spin, the others are dim with a lock), and the selected one large with its heads and tails, series, rarity, where
 * it comes from and a "Use in duels" button. The League coins stay in the phone League › Coins tab (which also lists
 * these coins).
 */
public final class CoinCaseScreen extends Screen {
    private final Set<String> owned = new HashSet<>();
    private String active = "";
    private int selected = -1, hovered = -1;
    private final double opened = now();

    // layout (computed in render, used by the clicks)
    private int gx, gy, cell, cellH, bx, by, bw, bh;

    public CoinCaseScreen(CompoundTag data) {
        super(Component.translatable("tcgshop.tcg_coin.case.title"));
        apply(data);
    }

    /** New data from the server (after "Use in duels"): keep the selection. */
    public void apply(CompoundTag data) {
        owned.clear();
        if (data.contains("owned", Tag.TAG_LIST)) for (Tag t : data.getList("owned", Tag.TAG_STRING)) owned.add(t.getAsString());
        active = data.getString("active");
        if (selected < 0) {
            CoinDesigns.Design a = CoinDesigns.byId(active);
            selected = a != null ? a.index() : 0;
        }
    }

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    private static Font tr() {
        return Minecraft.getInstance().font;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private static int rarityColor(int tier) {
        return switch (tier) {
            case 0 -> 0xFFFFFFFF;
            case 1 -> 0xFFFFFF55;
            case 2 -> 0xFF55FFFF;
            default -> 0xFFFF55FF;
        };
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        super.render(ctx, mx, my, delta);
        double t = now() - opened;
        List<CoinDesigns.Design> all = CoinDesigns.ALL;
        int pw = Math.min(width - 12, 400), ph = Math.min(height - 12, 248);
        int x0 = (width - pw) / 2, y0 = (height - ph) / 2;
        Ui.roundGradient(ctx, x0, y0, pw, ph, 0xF21F2333, 0xF2141722);
        Ui.outline(ctx, x0, y0, pw, ph, 0xFF3A4060);
        // header
        ctx.drawString(tr(), Component.translatable("tcgshop.tcg_coin.case.title").withStyle(ChatFormatting.BOLD), x0 + 10, y0 + 8, Ui.GOLD, true);
        int have = 0;
        for (CoinDesigns.Design d : all) if (owned.contains(d.id())) have++;
        String count = Component.translatable("tcgshop.tcg_coin.case.count", have, all.size()).getString();
        ctx.drawString(tr(), count, x0 + pw - 10 - tr().width(count), y0 + 8, 0xFFC9D8EE, false);
        Ui.progress(ctx, x0 + 10, y0 + 20, pw - 20, 3, have / (float) all.size(), 0xFFE8B730);

        // grid (6 x 4)
        int cols = 6, rows = (all.size() + cols - 1) / cols;
        int bodyTop = y0 + 30, bodyH = ph - 30 - 22;
        cell = Math.max(26, Math.min(40, Math.min((pw * 58 / 100) / cols, bodyH / rows)));
        cellH = cell;
        gx = x0 + 10;
        gy = bodyTop + (bodyH - rows * cellH) / 2;
        hovered = -1;
        PoseStack m = ctx.pose();
        for (int i = 0; i < all.size(); i++) {
            CoinDesigns.Design d = all.get(i);
            int cx = gx + (i % cols) * cell, cy = gy + (i / cols) * cellH;
            boolean own = owned.contains(d.id()), on = d.id().equals(active), hover = Ui.in(mx, my, cx + 1, cy + 1, cell - 2, cellH - 2);
            if (hover) hovered = i;
            int bg = i == selected ? Draw.withAlpha(Ui.GOLD, 0.2f) : hover ? 0x30FFFFFF : 0x16FFFFFF;
            Ui.round(ctx, cx + 1, cy + 1, cell - 2, cellH - 2, bg);
            Hotspots.add(ctx, cx + 1, cy + 1, cell - 2, cellH - 2); // 2.3.0: controller cursor target (select + detail on hover)
            if (i == selected) Ui.outline(ctx, cx + 1, cy + 1, cell - 2, cellH - 2, Ui.GOLD);
            float r = cell * 0.34f;
            m.pushPose();
            m.translate(cx + cell / 2f, cy + cellH / 2f, 0);
            float flip = own ? (hover ? (float) ((t * 200) % 360) : (float) Math.sin(t * 1.3 + i * 0.7) * 22) : 0;
            Coin3D.draw(ctx, r, flip, 12, Cosmetics.coinIndex(d.id()), own ? 1f : 0.28f);
            m.popPose();
            if (!own) lock(ctx, cx + cell / 2, cy + cellH / 2);
            if (on) {
                Ui.round(ctx, cx + cell - 10, cy + 2, 8, 8, 0xFF2E9C5A);
                ctx.drawString(tr(), "✔", cx + cell - 9, cy + 2, 0xFFFFFFFF, false);
            }
        }

        // detail of the hovered (else selected) coin
        int show = hovered >= 0 ? hovered : Math.max(0, Math.min(all.size() - 1, selected));
        CoinDesigns.Design d = all.get(show);
        boolean own = owned.contains(d.id()), on = d.id().equals(active);
        int dx = gx + cols * cell + 10, dw = x0 + pw - 10 - dx;
        Ui.roundGradient(ctx, dx, bodyTop, dw, bodyH, 0xF0262A3C, 0xF01A1D2A);
        Ui.outline(ctx, dx, bodyTop, dw, bodyH, 0xFF2C3149);
        float big = Math.max(12, Math.min(dw * 0.26f, bodyH * 0.17f));
        int ccx = dx + dw / 2, ccy = bodyTop + 8 + Math.round(big * 1.1f);
        Draw.glow(ctx, ccx, ccy, big * 3f, big * 3f, d.face() | 0xFF000000, own ? 0.28f + 0.08f * (float) Math.sin(t * 2) : 0.1f);
        m.pushPose();
        m.translate(ccx, ccy + big * 1.15f, 0);
        Coin3D.shadow(ctx, big, 0.45f);
        m.popPose();
        m.pushPose();
        m.translate(ccx, ccy + (float) Math.sin(t * 2.2) * 1.5f, 0);
        Coin3D.draw(ctx, big, (float) ((t * 60) % 360), 14 + 8 * (float) Math.sin(t * 1.3), Cosmetics.coinIndex(d.id()), own ? 1f : 0.5f);
        m.popPose();
        // heads / tails, side by side
        float sr = Math.max(7, big * 0.42f);
        int fy = ccy + Math.round(big * 1.35f + sr) + 4;
        for (int k = 0; k < 2; k++) {
            int fx = ccx + (k == 0 ? -1 : 1) * Math.round(sr * 1.6f);
            m.pushPose();
            m.translate(fx, fy, 0);
            Coin3D.draw(ctx, sr, k == 0 ? 0 : 180, 0, Cosmetics.coinIndex(d.id()), own ? 1f : 0.5f);
            m.popPose();
            Ui.text(ctx, Component.translatable(k == 0 ? "tcgshop.tcg_coin.case.heads" : "tcgshop.tcg_coin.case.tails"),
                    fx - 24, fy + Math.round(sr) + 1, 48, 9, 0xFF9AA0B8, false);
        }
        int ty = fy + Math.round(sr) + 12;
        Ui.text(ctx, Component.translatable(d.nameKey()).withStyle(ChatFormatting.BOLD), dx, ty, dw, 10, rarityColor(d.tier()), true);
        ty += 11;
        Ui.text(ctx, Component.translatable(d.series().langKey()), dx, ty, dw, 9, 0xFFE8B730, false);
        ty += 11;
        for (FormattedCharSequence line : tr().split(Component.translatable("tcgshop.tcg_coin.src." + d.source()), dw - 10)) {
            if (ty > bodyTop + bodyH - 30) break;
            ctx.drawString(tr(), line, dx + dw / 2 - tr().width(line) / 2, ty, 0xFF9AA0B8, false);
            ty += 9;
        }
        // button
        bw = dw - 16;
        bh = 16;
        bx = dx + 8;
        by = bodyTop + bodyH - bh - 6;
        selectedShown = show;
        Component label = !own ? Component.translatable("tcgshop.tcg_coin.case.locked")
                : on ? Component.literal("✔ ").append(Component.translatable("tcgshop.tcg_coin.case.in_use"))
                : Component.translatable("tcgshop.tcg_coin.case.use");
        Ui.button(ctx, bx, by, bw, bh, label, mx, my, own && !on, on ? 0xFF2E9C5A : 0xFFB8862A);
        // footer
        Ui.text(ctx, Component.translatable("tcgshop.tcg_coin.case.hint"), x0 + 6, y0 + ph - 18, pw - 12, 12, 0xFF7A8098, false);
    }

    private int selectedShown;

    private static void lock(GuiGraphics ctx, int cx, int cy) {
        Ui.round(ctx, cx - 4, cy - 1, 8, 6, 0xFFB8BCCB);
        ctx.fill(cx - 3, cy - 5, cx - 2, cy - 1, 0xFFB8BCCB);
        ctx.fill(cx + 2, cy - 5, cx + 3, cy - 1, 0xFFB8BCCB);
        ctx.fill(cx - 2, cy - 6, cx + 2, cy - 5, 0xFFB8BCCB);
        ctx.fill(cx - 1, cy + 1, cx + 1, cy + 3, 0xFF2A2E40);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            List<CoinDesigns.Design> all = CoinDesigns.ALL;
            for (int i = 0; i < all.size(); i++) {
                int cx = gx + (i % 6) * cell, cy = gy + (i / 6) * cellH;
                if (Ui.in(mx, my, cx + 1, cy + 1, cell - 2, cellH - 2)) {
                    selected = i;
                    click(true);
                    return true;
                }
            }
            if (Ui.in(mx, my, bx, by, bw, bh)) {
                CoinDesigns.Design d = all.get(Math.max(0, Math.min(all.size() - 1, selectedShown)));
                boolean ok = owned.contains(d.id()) && !d.id().equals(active);
                click(ok);
                if (ok) CoinsClient.equip(d.id());
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    private static void click(boolean ok) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.playSound(ok ? SoundEvents.UI_BUTTON_CLICK.value() : SoundEvents.NOTE_BLOCK_BASS.value(), 0.6f, ok ? 1.3f : 0.6f);
    }
}
