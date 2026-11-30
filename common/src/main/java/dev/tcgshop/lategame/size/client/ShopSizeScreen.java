package dev.tcgshop.lategame.size.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.ShopClient;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.shop.ShopTier;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1) shop size selector (server side: dev.tcgshop.lategame.size.ShopSizes). Opens by itself after placing or
 * upgrading a core from Iron up, and from the phone's Shop app (the "⤢ WxW" size button in the top bar). Left: a plan of the area (the
 * tier's full side, the tier's smallest side and the chosen one); right: the side with − / + in steps of 2, the allowed
 * range, the largest side that fits next to other shops and, with a Customer's Hall, the smallest side that keeps it.
 * «Apply» sends the side and the side the player saw; the server checks everything again.
 */
public class ShopSizeScreen extends Screen {
    private static final int GREY = 0xFF39415E;

    private final UUID zone;
    private final ShopTier tier;
    private final int current, min, max, fit, hallMin;
    private final boolean placed, hasHall;
    @Nullable private final Screen parent;
    private int chosen;
    private final List<Btn> buttons = new ArrayList<>();

    private record Btn(int x, int y, int w, int h, Runnable r) {}

    /** data: zone, tier (key), size, placed, sz_min, sz_max, sz_fit, sz_hall, sz_has_hall (ShopSizes.offer / putInfo). */
    public ShopSizeScreen(CompoundTag data, @Nullable Screen parent) {
        super(Component.translatable("tcgshop.size.title"));
        this.zone = data.hasUUID("zone") ? data.getUUID("zone") : new UUID(0, 0);
        ShopTier t = ShopTier.byKey(data.getString("tier"));
        this.tier = t == null ? ShopTier.IRON : t;
        this.current = data.getInt("size");
        this.min = data.contains("sz_min") ? data.getInt("sz_min") : tier.size;
        this.max = data.contains("sz_max") ? data.getInt("sz_max") : tier.size;
        this.fit = data.contains("sz_fit") ? data.getInt("sz_fit") : max;
        int hm = data.contains("sz_hall") ? data.getInt("sz_hall") : min;
        this.hallMin = hm < 0 ? Integer.MAX_VALUE : hm;
        this.hasHall = data.getBoolean("sz_has_hall");
        this.placed = data.getBoolean("placed");
        this.parent = parent;
        this.chosen = Math.max(lo(), Math.min(hi(), current));
    }

    /** From a synced zone (phone). Null when the zone has no size choice. */
    @Nullable
    public static ShopSizeScreen of(ShopClient.ZoneInfo z, @Nullable Screen parent) {
        CompoundTag ex = z.ext();
        if (ex == null || !ex.contains("sz_min")) return null;
        CompoundTag d = ex.copy();
        d.putUUID("zone", z.id());
        d.putString("tier", z.tierInfo().key);
        d.putInt("size", z.size());
        return new ShopSizeScreen(d, parent);
    }

    /** Lowest side that may be picked: the tier's minimum, or what the hall needs. */
    private int lo() {
        return Math.max(min, hallMin == Integer.MAX_VALUE ? min : hallMin);
    }

    /** Highest side that may be picked: the tier's maximum, or the largest that fits. */
    private int hi() {
        return fit < 0 ? lo() : Math.min(max, fit);
    }

    private boolean valid(int s) {
        return s >= lo() && s <= hi() && s >= min && s <= max && (max - s) % 2 == 0 && fit >= 0;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int panelW() { return Math.min(width - 16, 340); }

    private int panelH() { return Math.min(height - 16, 236); }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        buttons.clear();
        renderBackground(ctx, mx, my, delta);
        int w = panelW(), h = panelH(), x = (width - w) / 2, y = (height - h) / 2;
        int accent = tier.color | 0xFF000000;
        ctx.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x55000000);
        Ui.roundGradient(ctx, x, y, w, h, 0xF023273A, 0xF012141F);
        Ui.roundGradient(ctx, x, y, w, 22, Ui.brighten(accent, 10), Ui.darken(accent, 70));
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.size.title").withStyle(ChatFormatting.BOLD), x + w / 2f, y + 7, 1f, 0xFFFFFFFF);
        Component head = placed ? Component.translatable("tcgshop.size.head_placed", Component.translatable("tcgshop.shop.tier." + tier.key), current, current)
                : Component.translatable("tcgshop.size.head", Component.translatable("tcgshop.shop.tier." + tier.key), current, current);
        int ty = y + 28;
        for (FormattedCharSequence l : font.split(head, w - 20)) {
            ctx.drawString(font, l, x + 10, ty, 0xFFDDE3F0, false);
            ty += 10;
        }
        // ------------------------------------------------ plan of the area
        int plan = Math.min(112, h - (ty - y) - 74), px = x + 12, py = ty + 6;
        plan(ctx, px, py, plan, accent);
        // ------------------------------------------------ side picker
        int rx = px + plan + 14, rw = x + w - 10 - rx, ry = py;
        Draw.scaledCentered(ctx, Component.literal(chosen + " × " + chosen).withStyle(ChatFormatting.BOLD), rx + rw / 2f, ry + 2, 1.7f, Ui.GOLD);
        int bw = 26, by = ry + 22;
        boolean canDown = valid(chosen - 2), canUp = valid(chosen + 2);
        Ui.button(ctx, rx, by, bw, 18, Component.literal("−").withStyle(ChatFormatting.BOLD), mx, my, canDown, accent);
        if (canDown) buttons.add(new Btn(rx, by, bw, 18, () -> chosen -= 2));
        Ui.button(ctx, rx + rw - bw, by, bw, 18, Component.literal("+").withStyle(ChatFormatting.BOLD), mx, my, canUp, accent);
        if (canUp) buttons.add(new Btn(rx + rw - bw, by, bw, 18, () -> chosen += 2));
        Ui.progress(ctx, rx + bw + 6, by + 6, rw - 2 * bw - 12, 6, max == min ? 1f : (chosen - min) / (float) (max - min), accent);
        int ly = by + 24;
        ly = line(ctx, Component.translatable("tcgshop.size.range", min, max), rx, ly, rw, 0xFFB8BED6);
        ly = line(ctx, fit < 0 ? Component.translatable("tcgshop.size.fit_none").withStyle(ChatFormatting.RED)
                : Component.translatable("tcgshop.size.fit", fit, fit), rx, ly, rw, fit < max ? 0xFFFFC266 : 0xFF6BE07B);
        if (hasHall && hallMin != Integer.MAX_VALUE) ly = line(ctx, Component.translatable("tcgshop.size.hall", hallMin, hallMin), rx, ly, rw, 0xFFE8C25A);
        if (chosen < current) line(ctx, Component.translatable("tcgshop.size.shrink_warn"), rx, ly, rw, 0xFFFF9F6B);
        // ------------------------------------------------ what the size changes
        int iy = py + plan + 8;
        for (FormattedCharSequence l : font.split(Component.translatable("tcgshop.size.info"), w - 24)) {
            if (iy > y + h - 34) break;
            ctx.drawString(font, l, x + 12, iy, 0xFF9A9FB8, false);
            iy += 10;
        }
        // ------------------------------------------------ buttons
        int fy = y + h - 26, half = (w - 30) / 2;
        boolean change = chosen != current && valid(chosen);
        Ui.button(ctx, x + 10, fy, half, 18, Component.translatable("tcgshop.size.apply", chosen, chosen), mx, my, change, 0xFF2E8A4A);
        if (change) buttons.add(new Btn(x + 10, fy, half, 18, this::apply));
        Ui.button(ctx, x + 20 + half, fy, half, 18, Component.translatable("tcgshop.size.keep", current, current), mx, my, true, GREY);
        buttons.add(new Btn(x + 20 + half, fy, half, 18, this::onClose));
    }

    private int line(GuiGraphics ctx, Component c, int x, int y, int w, int color) {
        for (FormattedCharSequence l : font.split(c, w)) {
            ctx.drawString(font, l, x, y, color, false);
            y += 10;
        }
        return y + 2;
    }

    /** Top view: the tier's full side (outline), its smallest side (dashed) and the chosen area (filled), core in the middle. */
    private void plan(GuiGraphics ctx, int x, int y, int s, int accent) {
        Ui.rounded(ctx, x - 2, y - 2, s + 4, s + 4, 4, 0xFF0B0D13);
        float k = s / (float) max;
        int c = x + s / 2, cy = y + s / 2;
        // grid every 8 blocks
        for (int g = 8; g < max; g += 8) {
            int o = Math.round(g * k);
            ctx.fill(x + o, y, x + o + 1, y + s, 0x14FFFFFF);
            ctx.fill(x, y + o, x + s, y + o + 1, 0x14FFFFFF);
        }
        int cs = Math.round(chosen * k), half = cs / 2;
        ctx.fillGradient(c - half, cy - half, c + half, cy + half, Draw.withAlpha(accent, 0.55f), Draw.withAlpha(accent, 0.28f));
        Ui.outline(ctx, c - half, cy - half, half * 2, half * 2, 0xFFFFFFFF);
        int mh = Math.round(min * k) / 2;
        for (int i = -mh; i < mh; i += 4) { // dashed minimum
            ctx.fill(c + i, cy - mh, c + i + 2, cy - mh + 1, 0x99FFFFFF);
            ctx.fill(c + i, cy + mh - 1, c + i + 2, cy + mh, 0x99FFFFFF);
            ctx.fill(c - mh, cy + i, c - mh + 1, cy + i + 2, 0x99FFFFFF);
            ctx.fill(c + mh - 1, cy + i, c + mh, cy + i + 2, 0x99FFFFFF);
        }
        Ui.outline(ctx, x, y, s, s, Draw.withAlpha(accent, 0.9f));
        ctx.fill(c - 2, cy - 2, c + 2, cy + 2, 0xFFFFFFFF);
        ctx.fill(c - 1, cy - 1, c + 1, cy + 1, accent);
    }

    private void apply() {
        CompoundTag d = new CompoundTag();
        d.putUUID("zone", zone);
        d.putInt("size", chosen);
        d.putInt("seen", current);
        ClientPlatform.INSTANCE.send(new UiPayloads.Act("shop_resize", d));
        onClose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (Btn b : new ArrayList<>(buttons))
            if (Ui.in(mouseX, mouseY, b.x, b.y, b.w, b.h)) {
                b.r.run();
                if (minecraft != null && minecraft.player != null) minecraft.player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.3f);
                return true;
            }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        int next = chosen + (v > 0 ? 2 : -2);
        if (valid(next)) chosen = next;
        return true;
    }

    @Override
    public void onClose() {
        if (minecraft != null && parent != null) minecraft.setScreen(parent);
        else super.onClose();
    }
}
