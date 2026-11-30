package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.network.BinderActionPayload;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.2: "do I own this card?" Every screen that offers the player a card (customer sellers and traders in the deal window,
 * the Wandering Collector's stock, player trades, the unique collector, mystery box reveals) draws this badge on the card:
 * green with the number of copies when the player owns it, red "missing" when not. Copies = the player's own General
 * Binder (plain copies, print variants and graded copies of that card) and Personal Binder, sent by the server
 * (OwnedCountsPayload, on join and with every collection sync), plus the cards in the inventory. The screen asks the
 * server for a fresh count when it opens ({@link #refresh}).
 */
public final class OwnedBadge {
    private OwnedBadge() {}

    private static long lastRefresh;

    /** Asks the server for the player's collection again (at most every 2 s; the server rate-limits too). */
    public static void refresh() {
        long now = System.currentTimeMillis();
        if (now - lastRefresh < 2000 && now >= lastRefresh) return;
        lastRefresh = now;
        if (Minecraft.getInstance().getConnection() == null) return;
        try {
            ClientCollection.action(BinderActionPayload.SYNC, "", 0);
        } catch (RuntimeException ignored) {
            // the server doesn't know the action (older version) or no connection: the badge uses what it has
        }
    }

    /** Only real cards get a badge (packs, boxes and other products don't). */
    public static boolean applies(ItemStack st) {
        return !st.isEmpty() && CardInfo.isCard(st);
    }

    /** Copies of that card the player owns (own General and Personal Binder + inventory), any print variant or grade. */
    public static int owned(ItemStack st) {
        if (!applies(st)) return 0;
        String id = CardInfo.id(st).toString();
        return ClientCollection.ownedStored(id) + inventoryCounts().getOrDefault(id, 0);
    }

    /**
     * 1.2 (X1): card copies per base id in the inventory, rebuilt at most once per client tick (or when the inventory or
     * the player changes). owned() runs for every card a grid draws and for every card the filters check, and used to
     * scan the 36 inventory slots (with an id string each) every single time.
     */
    private static java.util.Map<String, Integer> invCounts = java.util.Map.of();
    private static Object invPlayer;
    private static int invTick = Integer.MIN_VALUE, invChanges = Integer.MIN_VALUE;

    private static java.util.Map<String, Integer> inventoryCounts() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return java.util.Map.of();
        var inv = mc.player.getInventory();
        if (invPlayer == mc.player && invTick == mc.player.tickCount && invChanges == inv.getTimesChanged()) return invCounts;
        invPlayer = mc.player;
        invTick = mc.player.tickCount;
        invChanges = inv.getTimesChanged();
        java.util.Map<String, Integer> m = new java.util.HashMap<>();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack s = inv.getItem(i);
            if (!s.isEmpty() && CardInfo.isCard(s)) m.merge(CardInfo.id(s).toString(), s.getCount(), Integer::sum);
        }
        invCounts = m;
        return m;
    }

    /** Short label for the badge: "Owned x3" / "Missing". */
    public static Component label(int owned) {
        return owned > 0 ? Component.translatable("tcgshop.owned.have", owned) : Component.translatable("tcgshop.owned.missing");
    }

    /** Tooltip line: "In your collection: 3" / "Not in your collection yet". */
    public static Component line(ItemStack st) {
        int n = owned(st);
        return n > 0 ? Component.translatable("tcgshop.owned.line_have", n).withStyle(ChatFormatting.GREEN)
                : Component.translatable("tcgshop.owned.line_missing").withStyle(ChatFormatting.RED);
    }

    /** Draws the badge for st at the top-left corner of a card drawn at (x, y) with width w (nothing for non-cards). */
    public static void draw(GuiGraphics ctx, ItemStack st, int x, int y, int w) {
        if (!applies(st)) return;
        drawCount(ctx, owned(st), x, y, w);
    }

    /** 1.2 (X1): badge text and width per (copies, scale) for the current language (built once, not per card per frame). */
    private record Badge(Component text, int width) {}

    private static final java.util.Map<Long, Badge> BADGES = new java.util.HashMap<>();
    private static String badgeLang = "";

    private static Badge badge(Font font, int owned, float scale, int w) {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        if (!lang.equals(badgeLang)) { BADGES.clear(); badgeLang = lang; }
        int maxW = Math.max(10, Math.round((w - 2) / scale) - 6);
        long key = ((long) owned << 32) | (maxW & 0xFFFFFFFFL);
        Badge b = BADGES.get(key);
        if (b != null) return b;
        Component text = Component.literal(owned > 0 ? "✔ " : "✖ ").append(label(owned));
        int tw = font.width(text);
        if (tw > maxW) { // too narrow: just the mark and the number
            text = Component.literal(owned > 0 ? "✔ x" + owned : "✖");
            tw = font.width(text);
        }
        if (BADGES.size() > 512) BADGES.clear();
        b = new Badge(text, tw);
        BADGES.put(key, b);
        return b;
    }

    /** Draws a badge for a known number of copies (BoxOpenScreen takes it before the card is added). */
    public static void drawCount(GuiGraphics ctx, int owned, int x, int y, int w) {
        Font font = Ui.font();
        float scale = w < 50 ? 0.55f : w < 70 ? 0.7f : 0.85f;
        Badge b = badge(font, owned, scale, w);
        int bw = b.width() + 6, bh = 11;
        int bg = owned > 0 ? 0xE01E7A34 : 0xE08A1F1F, edge = owned > 0 ? 0xFF6BE07B : 0xFFFF7A6B;
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(x + 1, y + 1, 300); // above the card face and its holo layer
        pose.scale(scale, scale, 1f);
        Ui.round(ctx, 0, 0, bw, bh, bg);
        Ui.outline(ctx, 0, 0, bw, bh, edge);
        ctx.drawString(font, b.text(), 3, 2, 0xFFFFFFFF, true);
        pose.popPose();
    }
}
