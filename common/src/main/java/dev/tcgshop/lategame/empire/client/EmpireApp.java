package dev.tcgshop.lategame.empire.client;

import dev.tcgshop.client.binder.StylePainter;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.RankingApp;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 phone «Empire» app: the hub of the late-game systems (server side: dev.tcgshop.lategame.empire.Empire).
 * Left: the late-game stage (locked: progress of your Ranking capital toward the threshold; open: since which day),
 * your capital and wallet. Right: every late-game system the server has, with its unlock price; «Unlock» asks for a
 * second click and then pays from the wallet (late game only), «Open» shows the system's own panel. A system without a
 * panel on this client shows its description. Refreshed every few seconds while open.
 */
public final class EmpireApp {
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final int GOLD = 0xFFFFD34D, PURPLE = 0xFF9B6BFF, GOOD = 0xFF6BE07B, MUTED = 0xFF9A9FB8;
    public static final int COLOR = 0xFF6A3FB8;

    private double scroll, lastRequest;
    /** Open system (id), or null = the hub list. */
    @Nullable private String open;
    @Nullable private EmpirePanel panel;
    @Nullable private String armed;

    private static double now() { return System.nanoTime() / 1e9; }

    public void onEnter() {
        scroll = 0;
        open = null;
        panel = null;
        armed = null;
        lastRequest = now();
        EmpireClient.request();
    }

    public void scroll(double v) {
        if (panel != null) panel.scroll(v);
        else scroll -= v * 24;
    }

    /** "‹" in the app: back from a system to the hub; false = already on the hub (the phone goes home). */
    public boolean back() {
        if (open == null) return false;
        open = null;
        panel = null;
        return true;
    }

    @Nullable
    private static CompoundTag entry(CompoundTag d, String id) {
        ListTag l = d.getList("systems", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) if (l.getCompound(i).getString("id").equals(id)) return l.getCompound(i);
        return null;
    }

    private static ItemStack icon(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return new ItemStack(net.minecraft.world.item.Items.GOLD_BLOCK);
        return new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        if (now() - lastRequest > 5) {
            lastRequest = now();
            // 1.4.0 (O, B6): an open system only needs its own entry (and the hub fields); the hub list keeps the full sync
            if (open != null && panel != null) EmpireClient.requestSystem(open);
            else EmpireClient.request();
        }
        Font font = Minecraft.getInstance().font;
        CompoundTag d = EmpireClient.data;
        if (d == null) {
            Ui.text(ctx, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        int lw = Mth.clamp(Math.round(w * 0.36f), 150, 215);
        stage(ctx, font, d, x, y, lw, h);
        int rx = x + lw + 8, rw = w - lw - 8;
        CompoundTag e = open == null ? null : entry(d, open);
        if (open != null && e == null) back(); // the server no longer lists it
        if (open != null && e != null) system(ctx, font, d, e, rx, y, rw, h, mouseX, mouseY, sink);
        else list(ctx, font, d, rx, y, rw, h, mouseX, mouseY, sink);
    }

    /** Left card: stage, progress, capital and wallet. */
    private void stage(GuiGraphics ctx, Font font, CompoundTag d, int x, int y, int w, int h) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
        boolean reached = d.getBoolean("reached");
        crown(ctx, x + w / 2, y + 22, reached);
        Ui.text(ctx, Component.translatable("tcgshop.empire.your_empire").withStyle(ChatFormatting.BOLD), x, y + 40, w, 10, GOLD, true);
        int ly = y + 56;
        long cap = d.getLong("capital"), thr = Math.max(1, d.getLong("threshold"));
        if (reached) {
            Ui.text(ctx, Component.translatable("tcgshop.empire.stage_open"), x, ly, w, 10, GOOD, false);
            ly += 12;
            if (d.contains("reachedDay"))
                Ui.text(ctx, Component.translatable("tcgshop.empire.since_day", d.getLong("reachedDay")), x, ly, w, 10, MUTED, false);
            ly += 14;
        } else {
            Ui.text(ctx, Component.translatable("tcgshop.empire.stage_locked"), x, ly, w, 10, 0xFFFF9F6B, false);
            ly += 14;
            Ui.progress(ctx, x + 10, ly, w - 20, 7, (float) Math.min(1.0, cap / (double) thr), PURPLE);
            ly += 10;
            Ui.text(ctx, Component.literal(RankingApp.compact(cap) + " / " + RankingApp.compact(thr)), x, ly, w, 10, 0xFFE4E8F4, false);
            ly += 14;
            for (FormattedCharSequence l : font.split(Component.translatable("tcgshop.empire.locked_text", PriceService.format(thr)), w - 16)) {
                if (ly > y + h - 34) break;
                ctx.drawString(font, l, x + 8, ly, 0xFFB8BED6, false);
                ly += 10;
            }
            ly += 4;
        }
        int by = Math.max(ly, y + h - 30);
        ctx.drawString(font, Component.translatable("tcgshop.empire.capital"), x + 8, by, MUTED, false);
        String c = RankingApp.compact(cap);
        ctx.drawString(font, c, x + w - 8 - font.width(c), by, 0xFFE4E8F4, false);
        long wallet = d.getLong("wallet");
        ctx.drawString(font, Component.translatable("tcgshop.empire.wallet"), x + 8, by + 11, MUTED, false);
        String wl = wallet < 0 ? "—" : RankingApp.compact(wallet);
        ctx.drawString(font, wl, x + w - 8 - font.width(wl), by + 11, 0xFFE4E8F4, false);
    }

    /** Drawn crown (gold when the late game is open, grey before). */
    private static void crown(GuiGraphics ctx, int cx, int cy, boolean on) {
        int g = on ? 0xFFFFD34D : 0xFF6A6F86, dark = on ? 0xFFB8860B : 0xFF464A5C;
        StylePainter.circle(ctx, cx, cy, 14, on ? 0x55FFD34D : 0x33FFFFFF);
        ctx.fill(cx - 10, cy + 2, cx + 10, cy + 7, g);
        ctx.fill(cx - 10, cy + 6, cx + 10, cy + 7, dark);
        int[][] spikes = {{-10, -6}, {-5, -3}, {0, -9}, {5, -3}, {10, -6}};
        for (int[] s : spikes) {
            int top = cy + s[1];
            for (int yy = top; yy <= cy + 2; yy++) {
                int half = Math.max(0, (yy - top) / 3);
                ctx.fill(cx + s[0] - half - 1, yy, cx + s[0] + half + 1, yy + 1, g);
            }
            ctx.fill(cx + s[0] - 1, top - 2, cx + s[0] + 1, top, on ? 0xFFFF6B9D : 0xFF8A8FA8);
        }
        ctx.fill(cx - 2, cy + 3, cx + 2, cy + 6, on ? 0xFF4EE2EC : 0xFF8A8FA8);
    }

    /** Right: the systems as cards. */
    private void list(GuiGraphics ctx, Font font, CompoundTag d, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
        ctx.drawString(font, Component.translatable("tcgshop.empire.systems").withStyle(ChatFormatting.BOLD), x + 8, y + 6, GOLD, false);
        ListTag l = d.getList("systems", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            int ly = y + 24;
            for (FormattedCharSequence line : font.split(Component.translatable("tcgshop.empire.none"), w - 16)) {
                ctx.drawString(font, line, x + 8, ly, MUTED, false);
                ly += 10;
            }
            return;
        }
        boolean reached = d.getBoolean("reached");
        long wallet = d.getLong("wallet");
        int cardH = 40, gap = 4, top = y + 20, viewH = h - 24;
        int total = l.size() * (cardH + gap);
        scroll = Mth.clamp(scroll, 0, Math.max(0, total - viewH));
        ctx.enableScissor(x + 2, top, x + w - 2, top + viewH);
        List<Runnable> later = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) {
            CompoundTag e = l.getCompound(i);
            int cy = top + i * (cardH + gap) - (int) scroll;
            if (cy + cardH < top || cy > top + viewH) continue;
            String id = e.getString("id");
            boolean un = e.getBoolean("unlocked");
            long price = e.getLong("price");
            boolean hover = Ui.in(mouseX, mouseY, x + 6, cy, w - 12, cardH) && mouseY >= top && mouseY < top + viewH;
            Ui.roundedGradient(ctx, x + 6, cy, w - 12, cardH, 6, hover ? 0xFF2E3350 : 0xFF242842, 0xFF1A1D2E);
            Ui.roundedOutline(ctx, x + 6, cy, w - 12, cardH, 6, un ? dev.tcgshop.client.screen.Draw.withAlpha(GOOD, 0.7f) : dev.tcgshop.client.screen.Draw.withAlpha(PURPLE, 0.55f));
            ctx.renderItem(icon(e.getString("icon")), x + 12, cy + 12);
            int tx = x + 34, bw = 70, tw = w - 12 - (tx - x) - bw - 10;
            ctx.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.empire.sys." + id + ".name").getString(), tw), tx, cy + 6, 0xFFFFFFFF, true);
            ctx.drawString(font, Ui.ellipsis(Component.translatable("tcgshop.empire.sys." + id + ".desc").getString(), tw), tx, cy + 17, 0xFFB8BED6, false);
            Component state = un ? Component.translatable("tcgshop.empire.unlocked_tag").withStyle(ChatFormatting.GREEN)
                    : Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD);
            ctx.drawString(font, state, tx, cy + 28, 0xFFFFFFFF, false);
            int bx = x + w - 12 - bw - 4, by = cy + (cardH - 18) / 2;
            if (un) {
                Ui.button(ctx, bx, by, bw, 18, Component.translatable("tcgshop.empire.open"), mouseX, mouseY, true, 0xFF2E8A4A);
                later.add(() -> clipped(sink, bx, by, bw, 18, top, top + viewH, () -> openSystem(id, e)));
            } else {
                boolean can = reached && (wallet < 0 || wallet >= price);
                boolean isArmed = can && id.equals(armed);
                Component label = isArmed ? Component.translatable("tcgshop.empire.confirm") : Component.translatable("tcgshop.empire.unlock");
                Ui.button(ctx, bx, by, bw, 18, label, mouseX, mouseY, can, isArmed ? 0xFFE0A030 : COLOR);
                if (can) later.add(() -> clipped(sink, bx, by, bw, 18, top, top + viewH, () -> {
                    if (!id.equals(armed)) { armed = id; return; }
                    armed = null;
                    EmpireClient.unlock(id, price);
                }));
            }
            // the rest of the card opens the system's details
            later.add(() -> clipped(sink, x + 6, cy, w - 12 - bw - 14, cardH, top, top + viewH, () -> openSystem(id, e)));
            // 2.3.0: controller hotspot for the card body (visible part only).
            int hy0 = Math.max(cy, top), hy1 = Math.min(cy + cardH, top + viewH);
            if (hy1 > hy0) dev.tcgshop.client.gamepad.Hotspots.add(ctx, x + 6, hy0, w - 12 - bw - 14, hy1 - hy0);
        }
        ctx.disableScissor();
        for (Runnable r : later) r.run();
    }

    /** Adds a click area cut to the visible part of the scrolled list (nothing when it is scrolled out). */
    private static void clipped(UpgradesPanel.Sink sink, int x, int y, int w, int h, int top, int bottom, Runnable r) {
        int y0 = Math.max(y, top), y1 = Math.min(y + h, bottom);
        if (y1 > y0 && w > 0) sink.add(x, y0, w, y1 - y0, r);
    }

    private void openSystem(String id, CompoundTag e) {
        open = id;
        armed = null;
        panel = e.getBoolean("unlocked") ? EmpireClient.newPanel(id) : null;
        if (panel != null) panel.onEnter(e.getCompound("data"));
    }

    /** Right: one system (its panel, or its description and the unlock button). */
    private void system(GuiGraphics ctx, Font font, CompoundTag d, CompoundTag e, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        String id = e.getString("id");
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
        boolean hb = Ui.in(mouseX, mouseY, x + 6, y + 4, 14, 14);
        Ui.rounded(ctx, x + 6, y + 4, 14, 14, 7, hb ? 0x66FFFFFF : 0x2AFFFFFF);
        Ui.text(ctx, Component.literal("‹").withStyle(ChatFormatting.BOLD), x + 6, y + 4, 14, 14, 0xFFFFFFFF, true);
        sink.add(x + 6, y + 4, 14, 14, this::back);
        dev.tcgshop.client.gamepad.Hotspots.add(ctx, x + 6, y + 4, 14, 14); // 2.3.0: controller hotspot
        ctx.renderItem(icon(e.getString("icon")), x + 24, y + 3);
        ctx.drawString(font, Component.translatable("tcgshop.empire.sys." + id + ".name").withStyle(ChatFormatting.BOLD), x + 44, y + 8, GOLD, true);
        boolean un = e.getBoolean("unlocked");
        if (un && panel == null) { // just unlocked while its details were open
            panel = EmpireClient.newPanel(id);
            if (panel != null) panel.onEnter(e.getCompound("data"));
        }
        int py = y + 24;
        if (un && panel != null) {
            panel.render(ctx, x + 6, py, w - 12, h - (py - y) - 6, mouseX, mouseY, e.getCompound("data"), sink);
            return;
        }
        int ly = py;
        for (FormattedCharSequence l : font.split(Component.translatable("tcgshop.empire.sys." + id + ".info"), w - 16)) {
            if (ly > y + h - 40) break;
            ctx.drawString(font, l, x + 8, ly, 0xFFDDE3F0, false);
            ly += 10;
        }
        if (un) { // unlocked, but this client has no screen for it
            ctx.drawString(font, Component.translatable("tcgshop.empire.no_panel"), x + 8, y + h - 16, MUTED, false);
            return;
        }
        boolean reached = d.getBoolean("reached");
        long price = e.getLong("price"), wallet = d.getLong("wallet");
        boolean can = reached && (wallet < 0 || wallet >= price);
        boolean isArmed = can && id.equals(armed);
        int bw = Math.min(180, w - 16), bx = x + (w - bw) / 2, by = y + h - 26;
        Component label = isArmed ? Component.translatable("tcgshop.empire.confirm_price", PriceService.format(price))
                : Component.translatable("tcgshop.empire.unlock_price", PriceService.format(price));
        Ui.button(ctx, bx, by, bw, 18, label, mouseX, mouseY, can, isArmed ? 0xFFE0A030 : COLOR);
        if (!reached) Ui.text(ctx, Component.translatable("tcgshop.empire.need_late"), x, by - 12, w, 10, 0xFFFF9F6B, false);
        else if (!can) Ui.text(ctx, Component.translatable("tcgshop.empire.need_money"), x, by - 12, w, 10, 0xFFFF9F6B, false);
        if (can) sink.add(bx, by, bw, 18, () -> {
            if (!id.equals(armed)) { armed = id; return; }
            armed = null;
            EmpireClient.unlock(id, price);
        });
    }
}
