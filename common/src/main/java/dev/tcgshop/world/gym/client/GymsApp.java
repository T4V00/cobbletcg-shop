package dev.tcgshop.world.gym.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.world.gym.GymItems;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.9.0 (Phase 5b): the phone's «Gyms» app (server side: Gyms.sendPhone). Left: the 15 badges as a 5x3 grid (won ones
 * in full colour, the rest dimmed) and the Champion of Champions status. Right: the selected leader (name, gym, format,
 * badge or rematch cooldown) and the gyms you have found with their coordinates. Refreshed every few seconds while open.
 */
public final class GymsApp {
    public static final int COLOR = 0xFFE0A030;
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;

    private int selected;
    private double scroll, lastRequest;

    private static double now() { return System.nanoTime() / 1e9; }

    public void onEnter() {
        scroll = 0;
        lastRequest = now();
        GymsClient.request();
    }

    public void scroll(double v) {
        scroll -= v * 20;
    }

    private static void card(GuiGraphics ctx, int x, int y, int w, int h) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        if (now() - lastRequest > 5) {
            lastRequest = now();
            GymsClient.request();
        }
        CompoundTag d = GymsClient.data;
        if (d == null) {
            Ui.text(ctx, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        ListTag leaders = d.getList("leaders", Tag.TAG_COMPOUND);
        if (leaders.isEmpty()) return;
        selected = Mth.clamp(selected, 0, leaders.size() - 1);
        int lw = Mth.clamp(Math.round(w * 0.46f), 150, 230);
        card(ctx, x, y, lw, h);
        int won = 0;
        for (int i = 0; i < leaders.size(); i++) if (leaders.getCompound(i).getBoolean("badge")) won++;
        Ui.text(ctx, Component.translatable("tcgshop.tcg_gym.app.badges", won, leaders.size()).withStyle(ChatFormatting.BOLD), x, y + 6, lw, 10, PanelKit.GOLD, true);
        int cols = 5, cell = Math.min(28, (lw - 16) / cols), gx = x + (lw - cols * cell) / 2, gy = y + 22;
        for (int i = 0; i < leaders.size(); i++) {
            CompoundTag l = leaders.getCompound(i);
            int cx = gx + (i % cols) * cell, cy = gy + (i / cols) * cell;
            boolean has = l.getBoolean("badge"), sel = i == selected, hover = Ui.in(mx, my, cx, cy, cell - 2, cell - 2);
            int col = l.getInt("color");
            Ui.rounded(ctx, cx, cy, cell - 2, cell - 2, 5, has ? col : 0xFF262A3E);
            if (sel || hover) Ui.roundedOutline(ctx, cx, cy, cell - 2, cell - 2, 5, sel ? PanelKit.GOLD : 0xFF6A7090);
            Item badge = GymItems.BADGES.get(l.getString("type"));
            if (badge != null) {
                int ix = cx + (cell - 2 - 16) / 2, iy = cy + (cell - 2 - 16) / 2;
                ctx.renderItem(new ItemStack(badge), ix, iy);
                if (!has) ctx.fill(ix, iy, ix + 16, iy + 16, 0xA0101320);
            }
            int idx = i;
            sink.add(cx, cy, cell - 2, cell - 2, () -> { selected = idx; scroll = 0; });
        }
        int by = gy + 3 * cell + 6;
        boolean champ = d.getBoolean("champion");
        Component ch = Component.translatable(champ ? "tcgshop.tcg_gym.app.champion_yes" : won >= leaders.size()
                ? "tcgshop.tcg_gym.app.champion_ready" : "tcgshop.tcg_gym.app.champion_no");
        PanelKit.wrap(ctx, ch, x + 8, by, lw - 16, champ ? PanelKit.GOLD : PanelKit.SOFT, y + h - 4);
        if (!d.getBoolean("enabled")) PanelKit.wrap(ctx, Component.translatable("tcgshop.tcg_gym.disabled"), x + 8, y + h - 24, lw - 16, PanelKit.BAD, y + h - 2);

        // right: the selected leader and the gyms found
        int rx = x + lw + 8, rw = w - lw - 8;
        card(ctx, rx, y, rw, h);
        CompoundTag l = leaders.getCompound(selected);
        String type = l.getString("type");
        int ty = y + 8;
        ctx.drawString(PanelKit.font(), Component.literal(l.getString("name")).withStyle(ChatFormatting.BOLD), rx + 8, ty, l.getInt("trim") | 0xFF000000, true);
        ty += 12;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.tcg_gym.gym." + type), rx + 8, ty, PanelKit.SOFT, false);
        ty += 12;
        PanelKit.kv(ctx, Component.translatable("tcgshop.tcg_gym.app.format"),
                Component.translatable("tcgshop.ptcg.format." + l.getString("format")).getString(), rx + 8, ty, rw - 16, PanelKit.TEXT);
        ty += 11;
        String status = l.getBoolean("badge") ? Component.translatable("tcgshop.tcg_gym.app.status_won").getString()
                : l.contains("retry") ? Component.translatable("tcgshop.tcg_gym.app.status_retry", l.getInt("retry")).getString()
                : Component.translatable("tcgshop.tcg_gym.app.status_open").getString();
        PanelKit.kv(ctx, Component.translatable("tcgshop.tcg_gym.app.status"), status, rx + 8, ty, rw - 16, l.getBoolean("badge") ? PanelKit.GOOD : PanelKit.TEXT);
        ty += 14;
        ty = PanelKit.wrap(ctx, Component.translatable("tcgshop.tcg_gym.persona." + type), rx + 8, ty, rw - 16, PanelKit.MUTED, y + h / 2 + 10) + 4;
        ctx.fill(rx + 8, ty, rx + rw - 8, ty + 1, LINE);
        ty += 4;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.tcg_gym.app.found").withStyle(ChatFormatting.BOLD), rx + 8, ty, PanelKit.GOLD, false);
        ty += 12;
        ListTag found = d.getList("found", Tag.TAG_COMPOUND);
        int listTop = ty, listH = y + h - 6 - listTop, rows = 0;
        int content = 0;
        for (int i = 0; i < found.size(); i++) if (found.getCompound(i).getString("type").equals(type)) content += 11;
        scroll = PanelKit.clampScroll(scroll, content, Math.max(0, listH));
        ctx.enableScissor(rx + 4, listTop, rx + rw - 4, listTop + Math.max(0, listH));
        int ry = listTop - (int) scroll;
        for (int i = 0; i < found.size(); i++) {
            CompoundTag f = found.getCompound(i);
            if (!f.getString("type").equals(type)) continue;
            rows++;
            String dim = f.getString("dim");
            String where = "X " + f.getInt("x") + "  Z " + f.getInt("z") + (dim.endsWith(":overworld") ? "" : "  (" + dim.substring(dim.indexOf(':') + 1) + ")");
            ctx.drawString(PanelKit.font(), where, rx + 12, ry, PanelKit.TEXT, false);
            ry += 11;
        }
        ctx.disableScissor();
        if (rows == 0) PanelKit.wrap(ctx, Component.translatable("tcgshop.tcg_gym.app.none_found"), rx + 8, listTop, rw - 16, PanelKit.MUTED, y + h - 4);
    }
}
