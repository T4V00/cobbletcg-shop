package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.ToLongFunction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * Grid with the cards in your inventory to pick one or several (quick sell, Wholesaler, Collector).
 * Under each card: what you get for it. Scrolls with the wheel; selected ones glow gold.
 */
public final class CardPickGrid {
    public final Set<Integer> sel = new LinkedHashSet<>();
    public boolean multi = true;
    /** Highlighted slot (♥, the card the Collector is interested in). */
    public int highlight = -1;
    public ToLongFunction<ItemStack> price = st -> 0;
    /** Which inventory items are shown (cards only by default). */
    public java.util.function.Predicate<ItemStack> accept = CardInfo::isCard;
    /** Unit price with decimals for non-card items (the Wholesaler's vanilla items). */
    public java.util.function.ToDoubleFunction<ItemStack> extra = null;
    /** Also show the cards in the General Binder (slots 1000+), with a "B" mark. */
    public boolean includeBinder = false;
    /** 1.1: shown but not selectable (a shop core linked to a dormant shop): dimmed, with a red "locked" label. */
    public java.util.function.Predicate<ItemStack> locked = st -> false;
    /** 1.2 (D5): clicking a locked item (null = nothing): the sell screens ask the server, which explains it in chat. */
    public java.util.function.IntConsumer lockedClick = null;

    /** 1.1: is this a shop core that is still the key of one of MY dormant shops (the client knows those)? */
    public static boolean dormantCore(ItemStack st) {
        java.util.UUID id = dev.tcgshop.shop.CoreResale.linkedZone(st);
        if (id == null) return false;
        for (dev.tcgshop.client.ShopClient.ZoneInfo z : dev.tcgshop.client.ShopClient.zones) if (z.dormant() && id.equals(z.id())) return true;
        return false;
    }

    /**
     * 1.1: why this shop core cannot be picked here, as a lang key, or null if it can. The client only knows the active
     * shops around it and the viewer's own dormant ones, so: one of MY dormant shops -> locked; a known active shop -> the
     * link is stale and it sells as a plain core; any other link (someone else's dormant shop, or one this client cannot
     * see) is uncertain -> locked too, so it never shows a price the server would refuse.
     */
    @org.jetbrains.annotations.Nullable
    public static String coreLockReason(ItemStack st) {
        // 1.2 (D5): same rule as the server-side selftest (CoreResale.gridLockReason); stale links never reach here for
        // long, the server turns them into plain cores (ShopOpenClose.unlinkStaleCores)
        String why = dev.tcgshop.shop.CoreResale.gridLockReason(st, id -> {
            for (dev.tcgshop.client.ShopClient.ZoneInfo z : dev.tcgshop.client.ShopClient.zones)
                if (id.equals(z.id())) return z.dormant();
            return null;
        });
        // 1.2 (D5): a partner's client knows the owner's dormant shop too: only its owner can free that key
        if ("tcgshop.sell.core_locked_tip".equals(why)) {
            var mc = net.minecraft.client.Minecraft.getInstance();
            java.util.UUID id = dev.tcgshop.shop.CoreResale.linkedZone(st);
            for (dev.tcgshop.client.ShopClient.ZoneInfo z : dev.tcgshop.client.ShopClient.zones)
                if (z.id().equals(id) && mc.player != null && !mc.player.getUUID().equals(z.owner())) return "tcgshop.sell.core_partner_tip";
        }
        return why;
    }

    /**
     * 1.2 (D5): a locked shop core was clicked in a sell grid: asks the server why (info-only act "core_why", the server
     * never sells anything for it) and returns true so the screen closes and the answer in chat is visible. Only inventory
     * slots holding a linked core ask; anything else does nothing.
     */
    public static boolean askWhyLocked(@org.jetbrains.annotations.Nullable net.minecraft.client.Minecraft mc, int slot) {
        if (mc == null || mc.player == null || slot < 0 || slot >= 36) return false;
        if (coreLockReason(stackAt(mc.player, slot)) == null) return false;
        net.minecraft.nbt.CompoundTag d = new net.minecraft.nbt.CompoundTag();
        d.putInt("slot", slot);
        dev.tcgshop.client.ClientSocial.act("core_why", d);
        return true;
    }

    /** 1.1: the grids' "locked" predicate for shop cores (see {@link #coreLockReason}). */
    public static boolean lockedCore(ItemStack st) {
        return coreLockReason(st) != null;
    }

    /** What is in a slot (inventory or Binder). */
    public static ItemStack stackAt(Player p, int slot) {
        return dev.tcgshop.client.binder.ClientBinderSlots.stack(p, slot);
    }
    private double scroll;
    private final List<int[]> rects = new ArrayList<>();
    private double appearAt = System.nanoTime() / 1e9;

    public static List<Integer> cardSlots(Player p) {
        List<Integer> out = new ArrayList<>();
        if (p == null) return out;
        for (int i = 0; i < 36; i++) if (CardInfo.isCard(p.getInventory().getItem(i))) out.add(i);
        return out;
    }

    /** 1.2: optional filter bar (search, filters, sort; CardFilterBar). Hidden cards stay selected if they were. */
    public CardFilterBar filter;

    /** What the grid shows: {@link #allSlots} through the filter bar (if any), in its sort order. */
    public List<Integer> slots(Player p) {
        List<Integer> all = allSlots(p);
        if (filter == null || p == null) return all;
        return filter.apply(all, s -> stackAt(p, s), st -> (long) Math.floor(unit(st)));
    }

    /** 1.2: the stacks of every slot the grid could show (for the filter panel's set list). */
    public List<ItemStack> candidates(Player p) {
        List<Integer> all = allSlots(p);
        List<ItemStack> out = new ArrayList<>(all.size());
        for (int s : all) out.add(stackAt(p, s));
        return out;
    }

    /** 1.2 (X1): the last {@link #slots} result as a set (hiddenSelected runs every frame). */
    private List<Integer> shownRef;
    private Set<Integer> shownSet = Set.of();

    /** 1.2: selected slots the filter currently hides. */
    public int hiddenSelected(Player p) {
        if (filter == null || sel.isEmpty()) return 0;
        List<Integer> shown = slots(p);
        if (shown != shownRef) { shownRef = shown; shownSet = new java.util.HashSet<>(shown); }
        int n = 0;
        for (int s : sel) if (!shownSet.contains(s)) n++;
        return n;
    }

    /**
     * 1.2 (X1): {@link #allSlots} cache. The grid, its filter, hiddenSelected and isEmpty each asked for the full slot list
     * several times per frame, testing every inventory and Binder card again each time. Rebuilt when an inventory slot
     * changes (stack identity or count), the Binder is synced again, the accept predicate or includeBinder change, or after
     * 500 ms (accept predicates that read prices or tables).
     */
    private List<Integer> allCache;
    private Set<Integer> allSet = Set.of();
    private long allStamp, allAt;

    private static long inventoryStamp(Player p) {
        long h = 1469598103934665603L;
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            h = (h * 1099511628211L) ^ (System.identityHashCode(st) * 31L + st.getCount());
        }
        return h;
    }

    /** Every accepted slot (inventory, then the Binder), unfiltered. Unmodifiable; the same list while nothing changed. */
    public List<Integer> allSlots(Player p) {
        if (p == null) return List.of();
        long stamp = inventoryStamp(p) * 31 + System.identityHashCode(p);
        stamp = stamp * 31 + System.identityHashCode(accept) + (includeBinder ? 1 : 0);
        if (includeBinder) stamp = stamp * 31 + dev.tcgshop.client.binder.ClientBinderSlots.version();
        long now = System.currentTimeMillis();
        if (allCache != null && stamp == allStamp && now - allAt < 500 && now >= allAt) return allCache;
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            ItemStack st = p.getInventory().getItem(i);
            if (!st.isEmpty() && accept.test(st)) out.add(i);
        }
        if (includeBinder) for (int s : dev.tcgshop.client.binder.ClientBinderSlots.slots()) if (accept.test(stackAt(p, s))) out.add(s);
        // keep the same list instance when nothing really changed, so the filter cache's identity check holds
        if (allCache == null || !allCache.equals(out)) {
            allCache = java.util.Collections.unmodifiableList(out);
            allSet = new java.util.HashSet<>(out);
        }
        allStamp = stamp;
        allAt = now;
        unitCache.clear(); // prices are re-read with the slot list (at most twice a second)
        return allCache;
    }

    /** 1.2 (X1): unit price per stack instance (the grid draws a price under every visible card each frame). */
    private final java.util.Map<ItemStack, Double> unitCache = new java.util.IdentityHashMap<>();

    private double unit(ItemStack st) {
        Double c = unitCache.get(st);
        if (c != null) return c;
        double v = CardInfo.isCard(st) ? price.applyAsLong(st) : extra == null ? 0 : extra.applyAsDouble(st);
        if (unitCache.size() > 20_000) unitCache.clear();
        unitCache.put(st, v);
        return v;
    }

    private static String money(double v) {
        if (v >= 10 || Math.abs(v - Math.rint(v)) < 1e-6) return PriceService.format((long) Math.floor(v));
        return String.format(java.util.Locale.ROOT, "%.2f", v).replace('.', ',') + dev.tcgshop.TcgShopConfig.INSTANCE.currencySuffix;
    }

    public void scroll(double v) { scroll -= v * 26; }

    public void restartAppear() { appearAt = System.nanoTime() / 1e9; }

    /** Total of the selection (unit price × quantity). */
    public long total(Player p) {
        double t = 0;
        for (int s : sel) {
            ItemStack st = stackAt(p, s);
            if (!st.isEmpty() && accept.test(st) && !locked.test(st)) t += unit(st) * st.getCount();
        }
        return (long) Math.floor(t);
    }

    /** Draws the grid; returns the card under the mouse (or empty). */
    public ItemStack render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, int cw) {
        Minecraft mc = Minecraft.getInstance();
        Font tr = mc.font;
        rects.clear();
        Player p = mc.player;
        List<Integer> slots = slots(p);
        allSlots(p);
        sel.retainAll(allSet); // 1.2: a card hidden by the filter stays selected (X1: a set, not a list scan per card)
        if (!sel.isEmpty()) sel.removeIf(s -> locked.test(stackAt(p, s)));
        int ch = Math.round(cw / Draw.CARD_RATIO), gap = 6, rowH = ch + 13;
        int cols = Math.max(1, (w - 6 + gap) / (cw + gap)), rows = (slots.size() + cols - 1) / cols;
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows * rowH + 6 - h));
        int ox = x + (w - (cols * (cw + gap) - gap)) / 2;
        double t = System.nanoTime() / 1e9;
        ItemStack hovered = ItemStack.EMPTY;
        ctx.enableScissor(x, y, x + w, y + h);
        // 1.2 (X1): only the rows inside the viewport are visited (not every card of a 5,000-card Binder)
        int firstRow = Math.max(0, ((int) scroll - 4) / rowH - 1), lastRow = Math.min(rows - 1, ((int) scroll + h) / rowH + 1);
        int kEnd = Math.min(slots.size(), (lastRow + 1) * cols);
        poolUsed = 0;
        batch.clear();
        for (int k = firstRow * cols; k < kEnd; k++) {
            int slot = slots.get(k);
            int cx = ox + (k % cols) * (cw + gap), cy = y + 4 + (k / cols) * rowH - (int) scroll;
            if (cy + rowH < y || cy > y + h) continue;
            ItemStack st = stackAt(p, slot);
            Cell c = cell();
            c.slot = slot;
            c.st = st;
            c.cx = cx;
            c.cy = cy;
            c.ap = (float) Mth.clamp((t - appearAt - Math.min(k, 24) * 0.02) / 0.25, 0, 1);
            c.lift = Math.round((1 - (float) Draw.easeOutCubic(c.ap)) * 10);
            c.lock = locked.test(st);
            c.on = sel.contains(slot);
            c.hover = Ui.in(mx, my, cx, cy, cw, ch) && Ui.in(mx, my, x, y, w, h);
            c.r = Rarity.of(st);
            c.card = CardInfo.isCard(st);
            // a glow only covers the cells drawn before it; the hovered card (raised 2 px) may touch the price label of the
            // row above, which must stay under it
            if (c.on || slot == highlight || c.hover) drawBatch(ctx, tr, cw, ch, mx, t);
            batch.add(c);
            if (c.hover) hovered = st;
            if (cy >= y - ch / 2 && cy + ch <= y + h + ch / 2) {
                rects.add(new int[]{cx, Math.max(cy, y), cw, Math.min(ch, y + h - Math.max(cy, y)), slot, c.lock ? 1 : 0});
                Hotspots.add(ctx, cx, cy, cw, ch); // 2.3.0: controller target (clipped to the grid's scissor)
            }
        }
        drawBatch(ctx, tr, cw, ch, mx, t);
        ctx.disableScissor();
        if (rows * rowH + 6 > h) {
            float frac = h / (float) (rows * rowH + 6);
            int sh = Math.max(12, Math.round(h * frac)), sy = y + Math.round((float) (scroll / Math.max(1, rows * rowH + 6 - h)) * (h - sh));
            Ui.round(ctx, x + w - 3, sy, 3, sh, 0x88FFFFFF);
        }
        return hovered;
    }

    /**
     * 1.4.0 (O, A1-04): a visible cell of this frame (pooled). The cells are drawn in batches: every underlay (glow, drop
     * shadow), one flush, all the faces back to back (no flush per face), then every overlay. Cells never overlap (shadows
     * reach 2-3 px into the gap, outlines 1 px, the price label stays in its row), so only the glow halos care about the
     * order: a glowing cell (selected / highlighted) starts a new batch, so its halo covers the cells drawn before it and
     * lies under the ones after it, exactly as when each cell was drawn whole. The hovered cell (raised) starts one too.
     */
    private static final class Cell {
        int slot, cx, cy, lift;
        ItemStack st;
        float ap;
        boolean lock, on, hover, card;
        Rarity r;
    }

    private final List<Cell> cellPool = new ArrayList<>();
    private final List<Cell> batch = new ArrayList<>();
    private int poolUsed;

    private Cell cell() {
        if (poolUsed == cellPool.size()) cellPool.add(new Cell());
        return cellPool.get(poolUsed++);
    }

    private void drawBatch(GuiGraphics ctx, Font tr, int cw, int ch, int mx, double t) {
        if (batch.isEmpty()) return;
        for (Cell c : batch) {
            int cx = c.cx, cy = c.cy, lift = c.lift;
            boolean hover = c.hover;
            if (c.on) Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw, ch, Ui.GOLD, 0.35f);
            else if (c.slot == highlight) Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw, ch, 0xFFFF6FA8, 0.25f + 0.15f * (float) Math.sin(t * 4));
            ctx.fill(cx + 2, cy + 3 + lift - (hover ? 2 : 0), cx + cw + 2, cy + ch + 3 + lift - (hover ? 2 : 0), 0x55000000);
        }
        ctx.flush();
        for (Cell c : batch) {
            int cx = c.cx, cy = c.cy, lift = c.lift;
            boolean hover = c.hover;
            ItemStack st = c.st;
            if (c.card) {
                Draw.cardFaceNoFlush(ctx, CardInfo.texture(CardInfo.id(st)), st, cx, cy + lift - (hover ? 2 : 0), cw, ch, c.on || hover ? 1f : 0.88f * c.ap);
            } else {
                // vanilla item: tile with the large icon
                int ty = cy + lift - (hover ? 2 : 0);
                Ui.roundGradient(ctx, cx, ty, cw, ch, hover ? 0xFF3A4260 : 0xFF2A3047, 0xFF1A1E2E);
                Ui.outline(ctx, cx, ty, cw, ch, 0x44FFFFFF);
                float sc = Math.min(2.2f, (cw - 6) / 16f);
                var mm = ctx.pose();
                mm.pushPose();
                mm.translate(cx + cw / 2f - 8 * sc, ty + ch / 2f - 8 * sc, 0);
                mm.scale(sc, sc, 1);
                ctx.renderItem(st, 0, 0);
                mm.popPose();
            }
        }
        for (Cell c : batch) drawOver(ctx, tr, c, cw, ch, mx, t);
        batch.clear();
    }

    private void drawOver(GuiGraphics ctx, Font tr, Cell c, int cw, int ch, int mx, double t) {
        int slot = c.slot, cx = c.cx, cy = c.cy, lift = c.lift;
        ItemStack st = c.st;
        float ap = c.ap;
        boolean lock = c.lock, on = c.on, hover = c.hover, card = c.card;
        Rarity r = c.r;
        if (card && r.tier > 0 && hover) Draw.holo(ctx, cx, cy - 2, cw, ch, r.tier, r.color, t, mx);
        if (st.getCount() > 1) {
            String cnt = "x" + st.getCount();
            Ui.round(ctx, cx + 1, cy + ch - 10 + lift, tr.width(cnt) + 4, 9, 0xCC000000);
            ctx.drawString(tr, cnt, cx + 3, cy + ch - 9 + lift, 0xFFFFFFFF, false);
        }
        if (filter != null && card && ap >= 1 && !lock) { // 1.2 trade pickers: copies you own (right of the Binder's "B")
            int bo = dev.tcgshop.collection.BinderSlots.isBinder(slot) ? 10 : 0;
            OwnedBadge.draw(ctx, st, cx + bo, cy + lift - (hover ? 2 : 0), cw - bo);
        }
        if (on) {
            Ui.outline(ctx, cx - 1, cy - 1 + lift, cw + 2, ch + 2, Ui.GOLD);
            Ui.round(ctx, cx + cw - 11, cy + 2 + lift, 9, 9, 0xFF2E9C5A);
            ctx.drawString(tr, "✔", cx + cw - 10, cy + 3 + lift, 0xFFFFFFFF, false);
        } else if (slot == highlight) {
            Ui.round(ctx, cx + cw - 11, cy + 2 + lift, 10, 9, 0xFFE0457E);
            ctx.drawString(tr, "♥", cx + cw - 9, cy + 3 + lift, 0xFFFFFFFF, false);
        } else if (hover) Ui.outline(ctx, cx - 1, cy - 3, cw + 2, ch + 2, 0xFFFFFFFF);
        if (dev.tcgshop.collection.BinderSlots.isBinder(slot)) {
            Ui.round(ctx, cx + 1, cy + 1 + lift, 9, 9, 0xEE3A6FD8);
            ctx.drawString(tr, "B", cx + 3, cy + 2 + lift, 0xFFFFFFFF, false);
        }
        if (lock) { // 1.1: dimmed with a padlock-red border
            ctx.fill(cx, cy + lift, cx + cw, cy + ch + lift, 0x99000000);
            Ui.outline(ctx, cx, cy + lift, cw, ch, 0xFFB03030);
        }
        String pr = lock ? net.minecraft.network.chat.Component.translatable("tcgshop.sell.locked").getString()
                : card ? PriceService.format((long) unit(st)) : money(unit(st) * st.getCount());
        float s = Math.min(1f, (cw + 4f) / Math.max(1, tr.width(pr)));
        var m = ctx.pose();
        m.pushPose();
        m.translate(cx + cw / 2f, cy + ch + 3 + lift, 0);
        m.scale(s, s, 1);
        ctx.drawString(tr, pr, -tr.width(pr) / 2, 0, withAlpha(lock ? 0xFFFF6B6B : on ? Ui.GOLD : 0xFFE8D9A8, Math.max(0.1f, ap)), true);
        m.popPose();
    }

    /** When dragging after a click: true = selecting, false = deselecting, null = not dragging. */
    private Boolean dragAdd;

    /** Click: selects / deselects a card. Returns true if it hit one. If you then drag, the same applies to the others. */
    public boolean click(double mx, double my) {
        for (int[] r : rects) {
            if (!Ui.in(mx, my, r[0], r[1], r[2], r[3])) continue;
            int slot = r[4];
            if (r[5] != 0) { // 1.1: locked (the tooltip explains why; 1.2: a click asks the server for the way out)
                dragAdd = null;
                if (lockedClick != null) lockedClick.accept(slot);
                return true;
            }
            if (!sel.remove(slot)) {
                if (!multi) sel.clear();
                if (sel.size() < 64) sel.add(slot);
            }
            dragAdd = multi ? sel.contains(slot) : null;
            return true;
        }
        dragAdd = null;
        return false;
    }

    /** Quick selection: hold the button and move the mouse over several cards. */
    public boolean drag(double mx, double my) {
        if (dragAdd == null) return false;
        for (int[] r : rects) {
            if (!Ui.in(mx, my, r[0], r[1], r[2], r[3])) continue;
            if (r[5] != 0) return true;
            if (dragAdd) { if (sel.size() < 64) sel.add(r[4]); }
            else sel.remove(r[4]);
            return true;
        }
        return true;
    }

    public void release() { dragAdd = null; }

    public boolean isEmpty() {
        return slots(Minecraft.getInstance().player).isEmpty();
    }
}
