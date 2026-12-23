package dev.tcgshop.bandolier.client;

import dev.tcgshop.bandolier.BallBandolier;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0: the Ball Bandolier screen. Top: title, totals, search, sort (bag order / count / name) and the ground pickup
 * switch. Middle: one cell per ball type the game knows (empty ones dimmed), with the ball, its count / cap and a fill
 * bar; click = take a stack, shift-click = take all that fit, right-click = take 1, middle-click / the hand button / H =
 * hold a stack in the main hand. Bottom: your inventory (balls highlighted; click one to store it, shift-click to store
 * every stack of that ball) and "Deposit all" (shift: the hotbar too). Server-authoritative: every click is a request,
 * the server answers with the new contents.
 */
public final class BandolierScreen extends Screen {
    private static final int CELL_W = 34, CELL_H = 42, SLOT = 18;
    private static final int ACCENT = 0xFFC0392B, LEATHER = 0xFF8A5A33;
    private static int sortMode; // 0 bag order, 1 count, 2 name (kept while the game runs)

    private final Map<String, Integer> balls = new HashMap<>();
    private final List<String> types = new ArrayList<>();
    private boolean auto = true, ground = true;
    private int cap = 300;
    private int scroll;
    private EditBox search;

    // layout (layout())
    private int x0, y0, pw, ph, gx, gy, cols, visRows, gridH, ix, iy, bx, bw;
    private final List<String> shown = new ArrayList<>();

    public BandolierScreen(CompoundTag data) {
        super(Component.translatable("tcgshop.bandolier.title"));
        apply(data);
    }

    public void apply(CompoundTag d) {
        balls.clear();
        CompoundTag b = d.getCompound("balls");
        for (String k : b.getAllKeys()) if (b.getInt(k) > 0) balls.put(k, b.getInt(k));
        types.clear();
        Set<String> all = new LinkedHashSet<>();
        for (Tag t : d.getList("types", Tag.TAG_STRING)) all.add(t.getAsString());
        all.addAll(balls.keySet()); // stored balls the server no longer lists (removed mod) stay visible and takeable
        types.addAll(all);
        auto = d.getBoolean("auto");
        ground = !d.contains("ground") || d.getBoolean("ground");
        cap = Math.max(1, d.getInt("cap"));
    }

    private static Font tr() {
        return Minecraft.getInstance().font;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        layout();
        String old = search == null ? "" : search.getValue();
        search = new EditBox(tr(), x0 + 10, y0 + 27, Math.min(110, pw / 3), 13, Component.translatable("tcgshop.bandolier.search"));
        search.setHint(Component.translatable("tcgshop.bandolier.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(32);
        search.setValue(old);
        search.setResponder(s -> scroll = 0);
        addRenderableWidget(search);
    }

    private void layout() {
        pw = Math.min(width - 12, 344);
        int invH = 4 * SLOT + 4 + 16;
        int want = 46 + 4 * CELL_H + 8 + invH + 8;
        ph = Math.min(height - 12, want);
        x0 = (width - pw) / 2;
        y0 = (height - ph) / 2;
        cols = Math.max(4, (pw - 20) / CELL_W);
        gx = x0 + (pw - cols * CELL_W) / 2;
        gy = y0 + 46;
        gridH = Math.max(CELL_H, ph - 46 - 8 - invH - 8);
        visRows = Math.max(1, gridH / CELL_H);
        ix = x0 + 10;
        iy = y0 + ph - invH - 4 + 14;
        bx = ix + 9 * SLOT + 10;
        bw = x0 + pw - 10 - bx;
    }

    private Component nameOf(String id) {
        Item it = BallBandolier.item(id);
        return it == null ? Component.literal(id) : it.getDescription();
    }

    private void rebuild() {
        shown.clear();
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        for (String id : types) {
            if (!q.isEmpty() && !id.toLowerCase(Locale.ROOT).contains(q) && !nameOf(id).getString().toLowerCase(Locale.ROOT).contains(q)) continue;
            shown.add(id);
        }
        if (sortMode == 1) shown.sort((a, b) -> Integer.compare(balls.getOrDefault(b, 0), balls.getOrDefault(a, 0)));
        else if (sortMode == 2) shown.sort((a, b) -> nameOf(a).getString().compareToIgnoreCase(nameOf(b).getString()));
        int rows = (shown.size() + cols - 1) / cols;
        scroll = Math.max(0, Math.min(scroll, rows - visRows));
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        layout();
        rebuild();
        renderTransparentBackground(ctx);
        double t = System.nanoTime() / 1e9;
        // panel: dark body with a leather band on top
        Ui.roundGradient(ctx, x0, y0, pw, ph, 0xF21F2333, 0xF2141722);
        Ui.leather(ctx, x0, y0, pw, 22, Ui.brighten(LEATHER, 10), Ui.darken(LEATHER, 30));
        Ui.outline(ctx, x0, y0, pw, ph, 0xFF3A4060);
        // stitches along the band
        for (int sx = x0 + 6; sx < x0 + pw - 6; sx += 6) ctx.fill(sx, y0 + 19, sx + 3, y0 + 20, 0x80F2D9B0);
        // header
        ballIcon(ctx, x0 + 12, y0 + 11, 5);
        ctx.drawString(tr(), Component.translatable("tcgshop.bandolier.title").withStyle(ChatFormatting.BOLD), x0 + 22, y0 + 7, 0xFFFFF4E0, true);
        long total = 0;
        int kinds = 0;
        for (int v : balls.values()) { total += v; kinds++; }
        String tot = Component.translatable("tcgshop.bandolier.total", String.format(Locale.ROOT, "%,d", total), kinds, types.size()).getString();
        ctx.drawString(tr(), tot, x0 + pw - 10 - tr().width(tot), y0 + 7, 0xFFFFE7B8, true);

        // toolbar: sort chips + ground pickup switch (the search box is a widget)
        int cy = y0 + 27, cx = search.getX() + search.getWidth() + 6;
        String[] sorts = {"tcgshop.bandolier.sort.order", "tcgshop.bandolier.sort.count", "tcgshop.bandolier.sort.name"};
        for (int i = 0; i < 3; i++) {
            Component l = Component.translatable(sorts[i]);
            int w = Ui.chipWidth(l);
            Ui.chip(ctx, cx, cy, w, 13, l, sortMode == i, Ui.in(mx, my, cx, cy, w, 13), 0xFFE8B730, 0);
            cx += w + 3;
        }
        Component al = autoLabel();
        int aw = Ui.chipWidth(al), ax = x0 + pw - 10 - aw;
        if (ax > cx + 2) Ui.chip(ctx, ax, cy, aw, 13, al, auto && ground, Ui.in(mx, my, ax, cy, aw, 13), 0xFF2E9C5A, 0);

        // grid
        Ui.round(ctx, gx - 4, gy - 3, cols * CELL_W + 8, visRows * CELL_H + 6, 0x40000000);
        String hoverId = null;
        boolean hoverHand = false;
        int first = scroll * cols;
        for (int k = 0; k < visRows * cols && first + k < shown.size(); k++) {
            String id = shown.get(first + k);
            int x = gx + (k % cols) * CELL_W, y = gy + (k / cols) * CELL_H;
            int n = balls.getOrDefault(id, 0);
            boolean hover = Ui.in(mx, my, x + 1, y + 1, CELL_W - 2, CELL_H - 2);
            boolean full = n >= cap;
            int bg = hover ? 0x40FFFFFF : n > 0 ? 0x22FFFFFF : 0x10FFFFFF;
            Ui.round(ctx, x + 1, y + 1, CELL_W - 2, CELL_H - 2, bg);
            if (full) Ui.outline(ctx, x + 1, y + 1, CELL_W - 2, CELL_H - 2, 0xFFE8B730);
            else if (hover) Ui.outline(ctx, x + 1, y + 1, CELL_W - 2, CELL_H - 2, 0x80FFFFFF);
            Hotspots.add(ctx, x + 1, y + 1, CELL_W - 2, CELL_H - 2); // controller cursor target
            Item it = BallBandolier.item(id);
            var m = ctx.pose();
            if (it != null) {
                m.pushPose();
                float bob = hover && n > 0 ? (float) Math.sin(t * 6) * 0.8f : 0;
                m.translate(x + CELL_W / 2f - 10, y + 4 + bob, 0);
                m.scale(1.25f, 1.25f, 1);
                ctx.renderItem(new ItemStack(it), 0, 0);
                m.popPose();
            }
            if (n <= 0) { // dim empty types (drawn above the item)
                m.pushPose();
                m.translate(0, 0, 250);
                Ui.round(ctx, x + 2, y + 2, CELL_W - 4, 22, 0xA0141722);
                m.popPose();
            }
            String cnt = n > 9999 ? (n / 1000) + "k" : String.valueOf(n);
            int col = n <= 0 ? 0xFF5C6070 : full ? 0xFFFFD34D : 0xFFF2EEE6;
            ctx.drawString(tr(), cnt, x + CELL_W / 2 - tr().width(cnt) / 2, y + 26, col, n > 0);
            Ui.progress(ctx, x + 4, y + CELL_H - 7, CELL_W - 8, 3, n / (float) cap, full ? 0xFFE8B730 : 0xFF3FA7E0);
            if (n > 0) { // hand button: hold a stack
                int hx = x + CELL_W - 11, hy = y + 2;
                boolean hh = Ui.in(mx, my, hx, hy, 9, 9);
                m.pushPose();
                m.translate(0, 0, 260);
                Ui.round(ctx, hx, hy, 9, 9, hh ? 0xFF3FA7E0 : 0xB0202434);
                ctx.drawString(tr(), "✋", hx + 1, hy + 1, hh ? 0xFFFFFFFF : 0xFFB8C4D8, false);
                m.popPose();
                if (hh) hoverHand = true;
            }
            if (hover) hoverId = id;
        }
        if (shown.isEmpty())
            Ui.text(ctx, Component.translatable("tcgshop.bandolier.none_found"), gx, gy, cols * CELL_W, visRows * CELL_H, 0xFF7A8098, false);
        // scrollbar
        int rows = (shown.size() + cols - 1) / cols;
        if (rows > visRows) {
            int sx = gx + cols * CELL_W + 1, sh = visRows * CELL_H;
            ctx.fill(sx, gy, sx + 2, gy + sh, 0x30FFFFFF);
            int th = Math.max(8, sh * visRows / rows), ty = gy + (sh - th) * scroll / Math.max(1, rows - visRows);
            ctx.fill(sx, ty, sx + 2, ty + th, 0xC0E8B730);
        }

        // inventory
        Minecraft mc = Minecraft.getInstance();
        ctx.drawString(tr(), Component.translatable("tcgshop.bandolier.inv"), ix, iy - 11, 0xFF9AA0B8, false);
        ItemStack hoverStack = ItemStack.EMPTY;
        if (mc.player != null) {
            Inventory inv = mc.player.getInventory();
            for (int s = 0; s < 36; s++) {
                int[] p = slotPos(s);
                ItemStack st = inv.getItem(s);
                boolean ball = BallBandolier.accepts(st);
                boolean hover = Ui.in(mx, my, p[0], p[1], SLOT, SLOT);
                ctx.fill(p[0], p[1], p[0] + SLOT - 1, p[1] + SLOT - 1, ball ? (hover ? 0xFF6E3A34 : 0xFF4A2A28) : 0xFF23263A);
                ctx.fill(p[0], p[1], p[0] + SLOT - 1, p[1] + 1, 0x40000000);
                if (ball) {
                    Ui.outline(ctx, p[0], p[1], SLOT - 1, SLOT - 1, hover ? 0xFFFFD34D : 0xA0E8B730);
                    Hotspots.add(ctx, p[0], p[1], SLOT - 1, SLOT - 1);
                }
                if (!st.isEmpty()) {
                    ctx.renderItem(st, p[0], p[1]);
                    ctx.renderItemDecorations(tr(), st, p[0], p[1]);
                    if (!ball) {
                        var m = ctx.pose();
                        m.pushPose();
                        m.translate(0, 0, 250);
                        ctx.fill(p[0], p[1], p[0] + SLOT - 1, p[1] + SLOT - 1, 0x90141722);
                        m.popPose();
                    }
                }
                if (hover && !st.isEmpty()) hoverStack = st;
            }
        }
        // buttons + hints
        int by = iy;
        Ui.button(ctx, bx, by, bw, 16, Component.translatable("tcgshop.bandolier.deposit_all"), mx, my, true, ACCENT);
        int hy = by + 21;
        for (var line : tr().split(Component.translatable("tcgshop.bandolier.hint"), bw)) {
            if (hy > iy + 4 * SLOT + 2) break;
            ctx.drawString(tr(), line, bx, hy, 0xFF7A8098, false);
            hy += 9;
        }

        super.render(ctx, mx, my, delta); // the search box

        // tooltips last
        if (hoverId != null) {
            int n = balls.getOrDefault(hoverId, 0);
            List<Component> tip = new ArrayList<>();
            tip.add(nameOf(hoverId).copy().withStyle(ChatFormatting.BOLD));
            tip.add(Component.translatable("tcgshop.bandolier.cell.count", String.format(Locale.ROOT, "%,d", n), cap)
                    .withStyle(n >= cap ? ChatFormatting.GOLD : ChatFormatting.GRAY));
            if (hoverHand) tip.add(Component.translatable("tcgshop.bandolier.cell.hold").withStyle(ChatFormatting.AQUA));
            else if (n > 0) {
                tip.add(Component.translatable("tcgshop.bandolier.cell.take").withStyle(ChatFormatting.DARK_GRAY));
                tip.add(Component.translatable("tcgshop.bandolier.cell.take_all").withStyle(ChatFormatting.DARK_GRAY));
                tip.add(Component.translatable("tcgshop.bandolier.cell.take_one").withStyle(ChatFormatting.DARK_GRAY));
                tip.add(Component.translatable("tcgshop.bandolier.cell.hold_hint").withStyle(ChatFormatting.DARK_GRAY));
            } else tip.add(Component.translatable("tcgshop.bandolier.cell.empty").withStyle(ChatFormatting.DARK_GRAY));
            ctx.renderComponentTooltip(tr(), tip, mx, my);
        } else if (!hoverStack.isEmpty()) {
            List<Component> tip = new ArrayList<>(Screen.getTooltipFromItem(mc, hoverStack));
            if (BallBandolier.accepts(hoverStack)) tip.add(Component.translatable("tcgshop.bandolier.inv.store").withStyle(ChatFormatting.GOLD));
            ctx.renderComponentTooltip(tr(), tip, mx, my);
        } else if (Ui.in(mx, my, bx, by, bw, 16)) {
            ctx.renderComponentTooltip(tr(), List.of(Component.translatable("tcgshop.bandolier.deposit_all.tip")), mx, my);
        } else if (Ui.in(mx, my, ax, cy, aw, 13)) {
            ctx.renderComponentTooltip(tr(), List.of(Component.translatable(ground ? "tcgshop.bandolier.auto.tip" : "tcgshop.bandolier.auto.server_off")), mx, my);
        }
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mx, int my, float delta) {
        // drawn in render (before the panel); the vanilla blur would also blur the panel
    }

    private Component autoLabel() {
        return Component.literal(auto && ground ? "● " : "○ ").append(Component.translatable(auto ? "tcgshop.bandolier.auto.on" : "tcgshop.bandolier.auto.off"));
    }

    /** A small red / white Poke Ball shape (header decoration). */
    private static void ballIcon(GuiGraphics ctx, int cx, int cy, int r) {
        for (int dy = -r; dy <= r; dy++) {
            int half = (int) Math.round(Math.sqrt(r * r - dy * dy + 0.3));
            int c = dy < 0 ? 0xFFE53935 : dy == 0 ? 0xFF111111 : 0xFFF5F5F5;
            ctx.fill(cx - half, cy + dy, cx + half + 1, cy + dy + 1, c);
        }
        ctx.fill(cx - 1, cy - 1, cx + 2, cy + 2, 0xFF111111);
        ctx.fill(cx, cy, cx + 1, cy + 1, 0xFFFFFFFF);
    }

    /** Screen position of an inventory slot: rows 9..35 on top, the hotbar (0..8) below a small gap. */
    private int[] slotPos(int s) {
        int col = s % 9, row = s < 9 ? 3 : s / 9 - 1;
        return new int[]{ix + col * SLOT, iy + row * SLOT + (s < 9 ? 4 : 0)};
    }

    // ------------------------------------------------------------------ input

    private String cellAt(double mx, double my) {
        if (mx < gx || my < gy || mx >= gx + cols * CELL_W || my >= gy + visRows * CELL_H) return null;
        int c = (int) ((mx - gx) / CELL_W), r = (int) ((my - gy) / CELL_H);
        int i = (scroll + r) * cols + c;
        return i >= 0 && i < shown.size() ? shown.get(i) : null;
    }

    private boolean onHand(String id, double mx, double my) {
        int i = shown.indexOf(id) - scroll * cols;
        if (i < 0) return false;
        int x = gx + (i % cols) * CELL_W, y = gy + (i / cols) * CELL_H;
        return Ui.in(mx, my, x + CELL_W - 11, y + 2, 9, 9);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (super.mouseClicked(mx, my, button)) return true; // search box
        if (search != null && !Ui.in(mx, my, search.getX(), search.getY(), search.getWidth(), search.getHeight())) search.setFocused(false);
        String id = cellAt(mx, my);
        if (id != null) {
            int n = balls.getOrDefault(id, 0);
            if (n <= 0) {
                click(false);
                return true;
            }
            if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE || (button == 0 && onHand(id, mx, my))) {
                hold(id);
                return true;
            }
            String mode = button == 1 ? "one" : hasShiftDown() ? "all" : "stack";
            BandolierClient.act("take", d -> {
                d.putString("id", id);
                d.putString("n", mode);
            });
            click(true);
            return true;
        }
        if (button == 0 || button == 1) {
            Minecraft mc = Minecraft.getInstance();
            if (mc.player != null) for (int s = 0; s < 36; s++) {
                int[] p = slotPos(s);
                if (!Ui.in(mx, my, p[0], p[1], SLOT, SLOT)) continue;
                if (!BallBandolier.accepts(mc.player.getInventory().getItem(s))) {
                    click(false);
                    return true;
                }
                int slot = s;
                boolean all = hasShiftDown();
                BandolierClient.act("deposit", d -> {
                    d.putInt("slot", slot);
                    d.putBoolean("all", all);
                });
                return true;
            }
        }
        if (button != 0) return false;
        if (Ui.in(mx, my, bx, iy, bw, 16)) {
            boolean hotbar = hasShiftDown();
            BandolierClient.act("deposit_all", d -> d.putBoolean("hotbar", hotbar));
            click(true);
            return true;
        }
        // sort chips + auto switch (same geometry as render)
        int cy = y0 + 27, cx = search.getX() + search.getWidth() + 6;
        String[] sorts = {"tcgshop.bandolier.sort.order", "tcgshop.bandolier.sort.count", "tcgshop.bandolier.sort.name"};
        for (int i = 0; i < 3; i++) {
            int w = Ui.chipWidth(Component.translatable(sorts[i]));
            if (Ui.in(mx, my, cx, cy, w, 13)) {
                sortMode = i;
                scroll = 0;
                click(true);
                return true;
            }
            cx += w + 3;
        }
        Component al = autoLabel();
        int aw = Ui.chipWidth(al), ax = x0 + pw - 10 - aw;
        if (ax > cx + 2 && Ui.in(mx, my, ax, cy, aw, 13)) {
            BandolierClient.act("auto", d -> {});
            return true;
        }
        return false;
    }

    private void hold(String id) {
        BandolierClient.act("hold", d -> d.putString("id", id));
        click(true);
        onClose(); // straight back to the game, ball in hand
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        int rows = (shown.size() + cols - 1) / cols;
        if (rows > visRows) {
            scroll = Math.max(0, Math.min(rows - visRows, scroll - (int) Math.signum(sy)));
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        boolean typing = search != null && search.isFocused();
        if (!typing) {
            Minecraft mc = Minecraft.getInstance();
            if (BandolierClient.OPEN.matches(key, scan) || mc.options.keyInventory.matches(key, scan)) {
                onClose();
                return true;
            }
            if (key == GLFW.GLFW_KEY_H) {
                double mx = mc.mouseHandler.xpos() * width / mc.getWindow().getScreenWidth();
                double my = mc.mouseHandler.ypos() * height / mc.getWindow().getScreenHeight();
                String id = cellAt(mx, my);
                if (id != null && balls.getOrDefault(id, 0) > 0) {
                    hold(id);
                    return true;
                }
            }
        }
        return super.keyPressed(key, scan, mods);
    }

    private static void click(boolean ok) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.playSound(ok ? SoundEvents.UI_BUTTON_CLICK.value() : SoundEvents.NOTE_BLOCK_BASS.value(), 0.5f, ok ? 1.3f : 0.6f);
    }
}
