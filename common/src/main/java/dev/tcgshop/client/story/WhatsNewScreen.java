package dev.tcgshop.client.story;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0: What's New, shown over the phone the first time a player from an older version opens it after updating. The
 * tour of 2.4.0 (ITEMS) and one choice: «Answer it» (the phone rings: the prologue for players who already have a shop; finished chapters count, nothing is paid twice) or «Keep playing
 * without it» (story off: no prologue, story calls, partner picker / calls / hangouts / gifts / reactions; objectives keep
 * working with their plain wording; the Professor app still answers). Esc closes it undecided (it comes back next time).
 */
public final class WhatsNewScreen extends Screen {
    static final String[] ITEMS = {"story", "partners", "games", "phone", "courier", "furniture", "challenger"};
    private static final ItemStack[] ICONS = {new ItemStack(Items.WRITTEN_BOOK), new ItemStack(Items.NAME_TAG), new ItemStack(Items.CLOCK),
            new ItemStack(Items.BOOKSHELF), new ItemStack(Items.CHEST_MINECART), new ItemStack(Items.LANTERN), new ItemStack(Items.IRON_SWORD)};
    private static final int ACCENT = 0xFFC9A227;

    private final @Nullable Screen back;
    private double scroll;
    private int maxScroll, listY, listH, px, pw;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private final List<Hit> hits = new ArrayList<>();

    public WhatsNewScreen(@Nullable Screen back) {
        super(Component.translatable("tcgshop.story.new.title"));
        this.back = back;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(back);
    }

    private void start() {
        ClientStory.send("start");
        if (minecraft != null) minecraft.setScreen(back);
        ClientStory.ring();
    }

    private void keep() {
        ClientStory.send("keep");
        if (minecraft != null) minecraft.setScreen(back);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_DOWN || key == GLFW.GLFW_KEY_PAGE_DOWN) {
            scroll = Mth.clamp(scroll + 30, 0, maxScroll);
            return true;
        }
        if (key == GLFW.GLFW_KEY_UP || key == GLFW.GLFW_KEY_PAGE_UP) {
            scroll = Mth.clamp(scroll - 30, 0, maxScroll);
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (Hit h : List.copyOf(hits)) {
            if (Ui.in(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        scroll = Mth.clamp(scroll - sy * 20, 0, maxScroll);
        return true;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xC0060810, 0xE0060810);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        hits.clear();
        pw = Math.min(width - 20, 380);
        int ph = Math.min(height - 16, 300);
        px = (width - pw) / 2;
        int py = (height - ph) / 2;
        Ui.rounded(g, px + 2, py + 3, pw, ph, 9, 0x66000000);
        Ui.roundedGradient(g, px, py, pw, ph, 9, 0xF0182030, 0xF00C1018);
        Ui.roundedOutline(g, px, py, pw, ph, 9, Draw.withAlpha(ACCENT, 0.75f));
        g.drawString(font, Component.translatable("tcgshop.story.new.title"), px + 10, py + 8, ACCENT, true);
        int y = py + 20;
        for (FormattedCharSequence l : font.split(Component.translatable("tcgshop.story.new.intro"), pw - 20)) {
            g.drawString(font, l, px + 10, y, 0xFFB8BED0, false);
            y += 10;
        }
        y += 4;
        // the choice block at the bottom: a line of explanation per button
        int bw = (pw - 30) / 2, bh = 18;
        List<FormattedCharSequence> startDesc = font.split(Component.translatable("tcgshop.story.new.start.desc"), bw);
        List<FormattedCharSequence> keepDesc = font.split(Component.translatable("tcgshop.story.new.keep.desc"), bw);
        int descLines = Math.min(4, Math.max(startDesc.size(), keepDesc.size()));
        int choiceH = bh + 4 + descLines * 9 + 22;
        listY = y;
        listH = py + ph - choiceH - 6 - listY;
        // the tour (scrollable)
        int rowGap = 4, contentH = 0;
        g.enableScissor(px + 4, listY, px + pw - 4, listY + listH);
        int ry = listY - (int) scroll;
        for (int i = 0; i < ITEMS.length; i++) {
            List<FormattedCharSequence> d = font.split(Component.translatable("tcgshop.story.new." + ITEMS[i] + ".desc"), pw - 50);
            int rh = 14 + d.size() * 9 + 4;
            if (ry + rh >= listY && ry <= listY + listH) {
                Ui.rounded(g, px + 8, ry, pw - 16, rh, 5, 0x40263048);
                g.renderItem(ICONS[i], px + 13, ry + 4);
                g.drawString(font, Component.translatable("tcgshop.story.new." + ITEMS[i] + ".title"), px + 34, ry + 4, 0xFFFFFFFF, true);
                int dy = ry + 15;
                for (FormattedCharSequence l : d) {
                    g.drawString(font, l, px + 34, dy, 0xFFB8BED0, false);
                    dy += 9;
                }
            }
            ry += rh + rowGap;
            contentH += rh + rowGap;
        }
        g.disableScissor();
        maxScroll = Math.max(0, contentH - listH);
        scroll = Mth.clamp(scroll, 0, maxScroll);
        if (maxScroll > 0) { // scrollbar
            int th = Math.max(12, listH * listH / Math.max(1, contentH)), ty = listY + (int) ((listH - th) * (scroll / maxScroll));
            g.fill(px + pw - 6, listY, px + pw - 4, listY + listH, 0x30FFFFFF);
            g.fill(px + pw - 6, ty, px + pw - 4, ty + th, 0xAAFFFFFF);
            // controller: a target on the list so the stick can reach it and scroll
            Hotspots.add(g, px + 8, listY, pw - 16, Math.min(listH, 24));
        }
        // the choice
        int cy = py + ph - choiceH - 2;
        g.fill(px + 10, cy, px + pw - 10, cy + 1, 0x40FFFFFF);
        cy += 6;
        int lx = px + 10, rx = px + pw - 10 - bw;
        Ui.button(g, lx, cy, bw, bh, Component.translatable("tcgshop.story.new.start"), mx, my, true, 0xFF2FA85A);
        hits.add(new Hit(lx, cy, bw, bh, this::start));
        Ui.button(g, rx, cy, bw, bh, Component.translatable("tcgshop.story.new.keep"), mx, my, true, 0xFF5A6070);
        hits.add(new Hit(rx, cy, bw, bh, this::keep));
        int dy = cy + bh + 4;
        for (int i = 0; i < descLines; i++) {
            if (i < startDesc.size()) g.drawString(font, startDesc.get(i), lx, dy, 0xFF9AA2BC, false);
            if (i < keepDesc.size()) g.drawString(font, keepDesc.get(i), rx, dy, 0xFF9AA2BC, false);
            dy += 9;
        }
        g.drawCenteredString(font, Component.translatable("tcgshop.story.new.later"), px + pw / 2, dy + 2, 0xFF6E7690);
    }
}
