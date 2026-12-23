package dev.tcgshop.world.gym.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.world.gym.GymItems;
import dev.tcgshop.world.gym.GymLeaders;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 2.0.0: the TCG Badge Case screen, opened by a plain use of the case when there is no badge to put in (server:
 * GymItems.BadgeCaseItem.openCase, PhonePayloads.Apps k="badge_case"). 15 slots in GymLeaders.TYPES order: a badge in
 * the case is drawn in its leader's colour, a badge won but not in the case is dimmed with a gold dot, a missing one is
 * greyed out. Below: the counts and the Champion of Champions status. Read-only; nothing is sent back.
 */
public class BadgeCaseScreen extends Screen {
    private static final int COLS = 5, CELL = 34, PAD = 14;

    /** 2.0.0: per slot, built once (no per-frame allocation in render). */
    private final List<GymLeaders.Leader> leaders = new ArrayList<>();
    private final List<ItemStack> icons = new ArrayList<>();
    private final boolean[] stored, earned;
    private final int inCase, won;
    private final boolean champion;
    private final Component countLine, champLine, hint;

    public BadgeCaseScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.badgecase.title"));
        Set<String> s = strings(d.getList("stored", Tag.TAG_STRING)), e = strings(d.getList("earned", Tag.TAG_STRING));
        int n = GymLeaders.TYPES.size();
        stored = new boolean[n];
        earned = new boolean[n];
        int c = 0, w = 0;
        for (int i = 0; i < n; i++) {
            String type = GymLeaders.TYPES.get(i);
            leaders.add(GymLeaders.byType(type));
            Item b = GymItems.BADGES.get(type);
            icons.add(b == null ? ItemStack.EMPTY : new ItemStack(b));
            stored[i] = s.contains(type);
            earned[i] = e.contains(type); // won by this player (GymState); a stored badge may have been traded in
            if (stored[i]) c++;
            if (earned[i]) w++;
        }
        inCase = c;
        won = w;
        champion = d.getBoolean("champion");
        countLine = Component.translatable("tcgshop.badgecase.count", inCase, won, n);
        champLine = Component.translatable(champion ? "tcgshop.badgecase.champion_yes"
                : won >= n ? "tcgshop.badgecase.champion_ready" : "tcgshop.badgecase.champion_no", n);
        hint = Component.translatable("tcgshop.badgecase.hint");
    }

    private static Set<String> strings(ListTag l) {
        Set<String> out = new HashSet<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xB0101018, 0xD0050508);
        int n = icons.size(), rows = (n + COLS - 1) / COLS;
        int w = COLS * CELL + PAD * 2 + 40, h = 34 + rows * CELL + 64;
        int x = (width - w) / 2, y = (height - h) / 2;
        Ui.leather(ctx, x, y, w, h, 0xFF3A2A5A, 0xFF1E1530);
        Ui.outline(ctx, x, y, w, h, Ui.GOLD);
        Draw.scaledCentered(ctx, title.copy().withStyle(ChatFormatting.BOLD), x + w / 2f, y + 9, 1.2f, Ui.GOLD);
        int gx = x + (w - COLS * CELL) / 2, gy = y + 28;
        int hovered = -1;
        for (int i = 0; i < n; i++) {
            int cx = gx + (i % COLS) * CELL, cy = gy + (i / COLS) * CELL, s = CELL - 4;
            GymLeaders.Leader l = leaders.get(i);
            int col = l == null ? 0xFF555A66 : l.color() | 0xFF000000;
            boolean hov = Ui.in(mouseX, mouseY, cx, cy, s, s);
            Hotspots.add(ctx, cx, cy, s, s); // 2.3.0: controller hotspot (hover tooltip)
            if (hov) hovered = i;
            Ui.rounded(ctx, cx, cy, s, s, 6, stored[i] ? col : earned[i] ? Ui.darken(col, 70) : 0xFF22263A);
            Ui.roundedOutline(ctx, cx, cy, s, s, 6, hov ? Ui.GOLD : stored[i] ? Ui.brighten(col, 50) : 0xFF3A3F58);
            ItemStack icon = icons.get(i);
            if (!icon.isEmpty()) {
                int ix = cx + (s - 16) / 2, iy = cy + (s - 16) / 2;
                ctx.renderItem(icon, ix, iy);
                if (!stored[i]) ctx.fill(ix, iy, ix + 16, iy + 16, earned[i] ? 0x70101320 : 0xC0101320);
            }
            if (earned[i] && !stored[i]) ctx.fill(cx + s - 6, cy + 3, cx + s - 3, cy + 6, Ui.GOLD); // won, not in the case
        }
        int ty = gy + rows * CELL + 4;
        Ui.text(ctx, countLine, x + 6, ty, w - 12, 10, Ui.TEXT, true);
        PanelKit.wrap(ctx, champLine, x + 12, ty + 14, w - 24, champion ? Ui.GOLD : PanelKit.SOFT, y + h - 16);
        Draw.scaledCentered(ctx, hint, x + w / 2f, y + h - 11, 0.75f, Ui.MUTED);
        if (hovered >= 0) tooltip(ctx, hovered, mouseX, mouseY);
    }

    /** Hover only: the badge, its gym and leader, and its state. */
    private void tooltip(GuiGraphics ctx, int i, int mouseX, int mouseY) {
        GymLeaders.Leader l = leaders.get(i);
        ItemStack icon = icons.get(i);
        List<Component> tip = new ArrayList<>(3);
        tip.add(icon.isEmpty() ? Component.literal(GymLeaders.TYPES.get(i)) : icon.getHoverName().copy().withStyle(ChatFormatting.GOLD));
        if (l != null) tip.add(Component.translatable("tcgshop.badgecase.leader", Component.translatable(l.gymKey()), l.name()).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable(stored[i] ? "tcgshop.badgecase.state_stored" : earned[i] ? "tcgshop.badgecase.state_earned"
                : "tcgshop.badgecase.state_missing").withStyle(stored[i] ? ChatFormatting.GREEN : earned[i] ? ChatFormatting.YELLOW : ChatFormatting.DARK_GRAY));
        ctx.renderComponentTooltip(font, tip, mouseX, mouseY);
    }
}
