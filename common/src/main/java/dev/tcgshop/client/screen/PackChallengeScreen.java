package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.NpcScreen;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.4.0 · Pack Challenger's window: the pack at stake with its market value, how hard the battle is and the rules.
 * Closing it is not an answer: the challenger waits.
 */
public class PackChallengeScreen extends Screen implements NpcScreen {
    private static final int[] STAR_COLORS = {0xFF6FD08C, 0xFFB6D65A, 0xFFFFC93C, 0xFFFF8A3C, 0xFFFF4D4D};

    private final int id, stars, level, best, size;
    private final String name, who;
    private final long value;
    private final boolean items, pro;
    private final ResourceLocation packId;
    private final ItemStack pack;
    private final double opened = System.nanoTime() / 1e9;
    private int[] acceptRect, declineRect;
    private boolean answered;

    public PackChallengeScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.packch.ui.title"));
        id = d.getInt("id");
        name = d.getString("name");
        who = d.getString("role");
        value = d.getLong("value");
        stars = Mth.clamp(d.getInt("stars"), 1, 5);
        level = d.getInt("level");
        best = d.getInt("best");
        size = d.getInt("size");
        items = d.getBoolean("items");
        pro = d.getBoolean("pro");
        ResourceLocation rl = ResourceLocation.tryParse(d.getString("pack"));
        packId = rl;
        pack = rl == null || !BuiltInRegistries.ITEM.containsKey(rl) ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }

    @Override public int npcId() { return id; }

    @Override public boolean isPauseScreen() { return false; }

    private List<FormattedCharSequence> wrap(Component t, int w) { return new ArrayList<>(font.split(t, w)); }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        double t = System.nanoTime() / 1e9;
        float in = (float) Mth.clamp((t - opened) / 0.35, 0, 1);
        int accent = STAR_COLORS[stars - 1];
        ctx.fillGradient(0, 0, width, height, 0x90101018, 0xC0080810);
        int w = Math.min(320, width - 16), x = (width - w) / 2;
        int ph = Math.min(112, height / 3 + 20), pw = Math.round(ph * Draw.PACK_RATIO);
        int tx = x + 22 + pw, tw = x + w - 10 - tx;
        // text first, so the panel fits any language
        List<FormattedCharSequence> packName = wrap(pack.getHoverName().copy().withStyle(ChatFormatting.BOLD), tw);
        List<FormattedCharSequence> facts = new ArrayList<>();
        facts.addAll(wrap(Component.translatable("tcgshop.packch.ui.team", size, level), tw));
        facts.addAll(wrap(Component.translatable("tcgshop.packch.ui.best", best), tw));
        if (pro) facts.addAll(wrap(Component.translatable("tcgshop.packch.ui.pro"), tw));
        else if (items) facts.addAll(wrap(Component.translatable("tcgshop.packch.ui.items"), tw));
        List<FormattedCharSequence> rules = new ArrayList<>();
        for (int i = 0; i < 3; i++) rules.addAll(wrap(Component.translatable("tcgshop.packch.ui.rule." + i), w - 28));
        int top = Math.max(ph + 8, 12 + 10 * packName.size() + 14 + 24 + 10 * facts.size());
        int h = 28 + 14 + top + 6 + 10 * rules.size() + 8 + 26, y = Math.max(2, (height - h) / 2);
        ctx.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x66000000);
        Ui.roundGradient(ctx, x, y, w, h, 0xF01C2230, 0xF00E121A);
        Ui.roundGradient(ctx, x, y, w, 22, 0xFF2C4A7A, 0xFF1A2C4C);
        Draw.scaledCentered(ctx, title.copy().withStyle(ChatFormatting.BOLD), x + w / 2f, y + 7, 1f, 0xFFFFFFFF);
        Component head = Component.literal(name).withStyle(ChatFormatting.YELLOW)
                .append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY)).append(Component.translatable(who).withStyle(ChatFormatting.GRAY));
        ctx.drawString(font, Ui.ellipsis(head.getString(), w - 24), x + 12, y + 28, 0xFFE8D9A0);
        int cy = y + 42;
        // the pack
        float bob = (float) Math.sin(t * 2) * 1.5f, px = x + 12, py = cy + (top - ph) / 2f + bob + (1 - in) * 12;
        Draw.glow(ctx, px + pw / 2f, py + ph / 2f, pw * 1.1f, ph * 1.05f, accent, (0.18f + 0.07f * (float) Math.sin(t * 3)) * in);
        if (packId != null) Draw.pack(ctx, CardInfo.packTexture(packId), pack, px, py, pw, ph, 1f);
        // value, difficulty, team
        int ty = cy + 6;
        for (FormattedCharSequence l : packName) { ctx.drawString(font, l, tx, ty, Ui.TEXT); ty += 10; }
        ctx.drawString(font, Component.translatable("tcgshop.packch.ui.value", PriceService.format(value)), tx, ty + 1, Ui.GOLD);
        ty += 15;
        for (int i = 0; i < 5; i++) ctx.drawString(font, "★", tx + i * 9, ty, i < stars ? accent : 0xFF3A4050);
        ctx.drawString(font, Component.translatable("tcgshop.packch.ui.stars." + stars), tx + 50, ty, accent);
        ty += 14;
        for (FormattedCharSequence l : facts) { ctx.drawString(font, l, tx, ty, level > best + 5 ? 0xFFFFC4B0 : 0xFFC9D0DC); ty += 10; }
        // rules
        ty = cy + top + 6;
        for (FormattedCharSequence l : rules) { ctx.drawString(font, l, x + 14, ty, Ui.MUTED); ty += 10; }
        int bw = (w - 30) / 2, by = y + h - 25;
        acceptRect = new int[]{x + 10, by, bw, 18};
        declineRect = new int[]{x + 20 + bw, by, bw, 18};
        Ui.button(ctx, x + 10, by, bw, 18, Component.translatable("tcgshop.packch.ui.accept"), mx, my, true, 0xFF3A9A4A);
        Ui.button(ctx, x + 20 + bw, by, bw, 18, Component.translatable("tcgshop.packch.ui.decline"), mx, my, true, 0xFF5A5F70);
    }

    private static boolean hit(int[] r, double mx, double my) { return r != null && Ui.in(mx, my, r[0], r[1], r[2], r[3]); }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        String action = button != 0 || answered ? null : hit(acceptRect, mx, my) ? "accept" : hit(declineRect, mx, my) ? "decline" : null;
        if (action == null) return super.mouseClicked(mx, my, button);
        answered = true;
        CompoundTag d = new CompoundTag();
        d.putInt("id", id);
        d.putString("action", action);
        ClientPlatform.INSTANCE.send(new UiPayloads.Act("pack_challenge", d));
        onClose();
        return true;
    }
}
