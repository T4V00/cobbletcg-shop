package dev.tcgshop.social.friends.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.phone.home.PhoneApp;
import dev.tcgshop.collection.BinderSlots;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): the phone «Wonder Pick» app (server: WonderPick). Pick a friend with recent pulls, then one of 5
 * face-down cards; after the pick all 5 are turned over and the chosen one is yours (a new copy: the friend keeps theirs).
 */
public final class WonderApp implements PhoneApp {
    public static final int COLOR = 0xFFB76BE0;
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;

    record Row(UUID id, String name, boolean online, int pool) {}

    private static List<Row> friends = List.of();
    private static int left, cap;
    private static boolean friendsSynced;
    // the hand on the table
    @Nullable private static UUID handFriend;
    private static String handName = "";
    private static int count, picked = -1;
    private static List<ItemStack> revealed = List.of();
    private static double revealedAt;

    static void reset() {
        friends = List.of();
        friendsSynced = false;
        handFriend = null;
        revealed = List.of();
        picked = -1;
    }

    static void accept(CompoundTag d) {
        left = d.getInt("left");
        if ("wonder_friends".equals(d.getString("k"))) {
            cap = d.getInt("cap");
            List<Row> out = new ArrayList<>();
            ListTag l = d.getList("list", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompound(i);
                if (c.hasUUID("u")) out.add(new Row(c.getUUID("u"), c.getString("n"), c.getBoolean("on"), c.getInt("pool")));
            }
            out.sort((a, b) -> Integer.compare(b.pool(), a.pool()));
            friends = List.copyOf(out);
            friendsSynced = true;
            return;
        }
        handFriend = d.hasUUID("friend") ? d.getUUID("friend") : null;
        handName = d.getString("n");
        count = d.getInt("count");
        picked = d.getInt("picked");
        List<ItemStack> r = new ArrayList<>();
        ListTag ids = d.getList("cards", Tag.TAG_STRING);
        for (int i = 0; i < ids.size(); i++) r.add(BinderSlots.stackFor(ids.getString(i), 1));
        revealed = List.copyOf(r);
        if (picked >= 0) revealedAt = System.nanoTime() / 1e9;
    }

    private double scroll;
    private long lastAsk;

    private static Font tr() { return Minecraft.getInstance().font; }

    @Override
    public void onEnter() {
        ask();
        scroll = 0;
    }

    private void ask() {
        lastAsk = System.currentTimeMillis();
        SocialClientApi.send(SocialClientApi.act("wonder_friends"));
    }

    @Override
    public boolean back() {
        if (handFriend != null) { handFriend = null; revealed = List.of(); picked = -1; ask(); return true; }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        scroll -= v * 20;
        return true;
    }

    @Override
    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        Ui.roundedGradient(g, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(g, x, y, w, h, 8, LINE);
        Font tr = tr();
        g.drawString(tr, Component.translatable("tcgshop.social.wonder.title").withStyle(ChatFormatting.BOLD), x + 10, y + 7, 0xFFFFFFFF, true);
        String lt = Component.translatable("tcgshop.social.wonder.left", left, cap).getString();
        g.drawString(tr, lt, x + w - 10 - tr.width(lt), y + 7, left > 0 ? 0xFFD9A8FF : 0xFFFF7A6B, false);
        if (handFriend != null) { hand(g, x, y, w, h, mx, my, sink); return; }
        if (!friendsSynced) {
            Ui.text(g, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        if (System.currentTimeMillis() - lastAsk > 10_000) ask();
        Ui.text(g, Component.translatable("tcgshop.social.wonder.hint"), x, y + 20, w, 10, Ui.MUTED, false);
        int top = y + 34, bottom = y + h - 6, rowH = 20;
        scroll = Mth.clamp(scroll, 0, Math.max(0, friends.size() * rowH - (bottom - top)));
        if (friends.isEmpty()) Ui.text(g, Component.translatable("tcgshop.social.wonder.no_friends"), x, top + 20, w, 10, Ui.MUTED, false);
        g.enableScissor(x + 1, top, x + w - 1, bottom);
        for (int i = 0; i < friends.size(); i++) {
            int ry = top + i * rowH - (int) scroll;
            if (ry + rowH < top || ry > bottom) continue;
            Row r = friends.get(i);
            Ui.rounded(g, x + 6, ry, w - 12, rowH - 2, 5, 0xFF1F2436);
            g.drawString(tr, (r.online() ? "● " : "○ ") + r.name(), x + 12, ry + 5, r.online() ? 0xFF6BE07B : 0xFFCCD2E6, false);
            String pool = Component.translatable("tcgshop.social.wonder.pool", r.pool()).getString();
            int bw = 70, bx = x + w - 10 - bw;
            g.drawString(tr, pool, bx - 8 - tr.width(pool), ry + 5, 0xFF8A8FA8, false);
            boolean can = left > 0 && r.pool() > 0;
            Ui.button(g, bx, ry + 1, bw, 15, Component.translatable("tcgshop.social.wonder.open"), mx, my, can, COLOR);
            if (can && ry >= top && ry + rowH <= bottom) {
                UUID id = r.id();
                sink.add(bx, ry + 1, bw, 15, () -> {
                    CompoundTag d = SocialClientApi.act("wonder_open");
                    d.putUUID("friend", id);
                    SocialClientApi.send(d);
                });
            }
        }
        g.disableScissor();
    }

    /** 5 cards face down; after the pick, flipped one by one. */
    private void hand(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        Font tr = tr();
        Ui.text(g, Component.translatable(picked < 0 ? "tcgshop.social.wonder.choose" : "tcgshop.social.wonder.result", handName), x, y + 22, w, 10, Ui.GOLD, false);
        int n = Math.max(1, count);
        int cw = Mth.clamp((w - 40) / n - 8, 28, 64), ch = cw * 88 / 63;
        int total = n * cw + (n - 1) * 8, cx0 = x + (w - total) / 2, cy = y + 40 + Math.max(0, (h - 80 - ch) / 2);
        double t = System.nanoTime() / 1e9 - revealedAt;
        ItemStack tip = ItemStack.EMPTY;
        for (int i = 0; i < n; i++) {
            int cx = cx0 + i * (cw + 8);
            boolean hover = Ui.in(mx, my, cx, cy, cw, ch);
            boolean faceUp = picked >= 0 && i < revealed.size() && t > (i == picked ? 0 : 0.4 + 0.15 * i);
            int lift = hover && picked < 0 ? 3 : 0;
            if (!faceUp) {
                Ui.roundedGradient(g, cx, cy - lift, cw, ch, 5, 0xFF5B2C8A, 0xFF2A1640);
                Ui.roundedOutline(g, cx, cy - lift, cw, ch, 5, hover ? 0xFFFFE08A : 0xFFB98AE0);
                Ui.text(g, Component.literal("?"), cx, cy - lift + ch / 2 - 4, cw, 10, 0xFFE9D8FF, true);
                if (picked < 0 && left > 0) {
                    int idx = i;
                    sink.add(cx, cy, cw, ch, () -> {
                        CompoundTag d = SocialClientApi.act("wonder_pick");
                        d.putInt("idx", idx);
                        SocialClientApi.send(d);
                    });
                }
            } else {
                ItemStack st = revealed.get(i);
                Ui.rounded(g, cx, cy, cw, ch, 5, i == picked ? 0xFF3A2E10 : 0xFF1B1E2C);
                Ui.roundedOutline(g, cx, cy, cw, ch, 5, i == picked ? Ui.GOLD : LINE);
                g.pose().pushPose();
                float s = Math.min(cw, ch) / 18f;
                g.pose().translate(cx + cw / 2f - 8 * s, cy + ch / 2f - 8 * s, 0);
                g.pose().scale(s, s, 1);
                g.renderItem(st, 0, 0);
                g.pose().popPose();
                if (hover) tip = st;
            }
        }
        if (!tip.isEmpty()) g.renderTooltip(tr, tip, mx, my);
        if (picked >= 0) {
            int bw = 80;
            Ui.button(g, x + (w - bw) / 2, y + h - 24, bw, 16, Component.translatable("gui.done"), mx, my, true, COLOR);
            sink.add(x + (w - bw) / 2, y + h - 24, bw, 16, () -> back());
        }
    }
}
