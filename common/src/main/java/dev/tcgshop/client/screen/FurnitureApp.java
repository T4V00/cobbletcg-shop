package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.compat.CobbleFurniesCompat;
import dev.tcgshop.luxury.LuxuryShop;
import dev.tcgshop.luxury.StatueTier;
import dev.tcgshop.network.FurniturePayloads;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.FurnitureShop;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Furniture (CobbleFurnies) and plushie shop panel: category rail, buy / sell, search box, paginated
 * grid with icons and prices, quantity and total. Used inside the Furniture Seller's screen (FurnitureScreen).
 * 2.4.0: the only place that sells furniture, displays and machines; the Wholesaler's tab and the phone app are gone.
 * The catalog and prices are sent by the server (FurniturePayloads.Open); purchases/sales are validated there.
 */
public class FurnitureApp {
    /** excl = Exclusives item (statue, lux != null, or the Mansion Key): fixed price, one at a time. */
    private record Entry(ResourceLocation id, ItemStack stack, String cat, long buy, long sell, String name, @Nullable StatueTier lux, boolean excl) {}

    /** Color of the Mansion Key tile (gold). */
    private static final int MANSION_COLOR = 0xFFC640;
    /** 1.3 (C1): Customer's Hall tile and tooltip color (marble gold). */
    private static final int HALL_COLOR = 0xE8C25A;

    /** Panel currently waiting for / showing data (the last one created or that requested the catalog). */
    @Nullable private static FurnitureApp active;

    private static final int ACCENT = 0xFFC08A52, SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final int TILE_W = 44, TILE_H = 52, GAP = 4;

    public final int source;
    private final Screen host;
    private final List<Entry> entries = new ArrayList<>();
    private final List<int[]> rects = new ArrayList<>();
    private final List<Runnable> clicks = new ArrayList<>();
    private final EditBox search;
    private boolean loaded, selling;
    /** Reason the server won't serve us (translation key) or null. */
    @Nullable private String error;
    private long balance = -1;
    private String category = "all";
    /** 2.4.0: 0 = catalog order, 1 = cheapest first, 2 = dearest first (default, like every catalogue). */
    private int sort = 2;
    private int page, qty = 1;
    @Nullable private ResourceLocation selected;
    private double pageAt = -10, armedAt = -10;
    // regions for this frame (for the mouse wheel and the search box)
    private int sbX, sbY, sbW, gridX, gridY, gridW, gridH, pages = 1;

    public FurnitureApp(int source, Screen host) {
        this.source = source;
        this.host = host;
        Font tr = Minecraft.getInstance().font;
        search = new EditBox(tr, 0, 0, 100, 12, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setBordered(false);
        search.setMaxLength(48);
        search.setResponder(s -> { page = 0; pageAt = now(); });
        active = this;
    }

    private static double now() { return System.nanoTime() / 1e9; }

    /**
     * Does the server sell luxury statues? It sends this on join and after /tcgshop reload (FurniturePayloads.Open with
     * source SOURCE_LUXURY_SYNC); the client's local config is never consulted.
     */
    private static boolean serverLuxury;

    /** Visibility of the phone's Furniture app (BuiltinApps). 2.4.0: retired: furniture is sold by the Furniture Seller only. */
    public static boolean available() {
        return false;
    }

    /** Statue info as reported by the server (tooltip prices included). */
    private static void acceptLuxurySync(FurniturePayloads.Open p) {
        for (StatueTier t : StatueTier.values()) t.clientPrice = -1;
        dev.tcgshop.luxury.house.MansionKeyItem.clientPrice = -1;
        boolean any = false;
        for (int i = 0; i < p.ids().size(); i++) {
            ResourceLocation lid = ResourceLocation.tryParse(p.ids().get(i));
            if (LuxuryShop.isMansionKey(lid)) {
                dev.tcgshop.luxury.house.MansionKeyItem.clientPrice = p.buy().get(i);
                any = true;
                continue;
            }
            StatueTier t = LuxuryShop.tierOf(lid);
            if (t == null) continue;
            t.clientPrice = p.buy().get(i);
            any = true;
        }
        serverLuxury = any;
    }

    /** Forgets the server info (on disconnect). */
    public static void resetServerInfo() {
        serverLuxury = false;
        for (StatueTier t : StatueTier.values()) t.clientPrice = -1;
        dev.tcgshop.luxury.house.MansionKeyItem.clientPrice = -1;
    }

    /** Does the received catalog include luxury statues? (Furniture Seller's Exclusives button) */
    public boolean hasLuxury() {
        for (Entry e : entries) if (e.excl) return true;
        return false;
    }

    /** Jumps to a category (e.g. "luxury" from the Seller's Exclusives button). */
    public void showCategory(String cat) {
        if (selling) setSelling(false);
        category = cat;
        page = 0;
        pageAt = now();
    }

    /** Icon for the app / tab. */
    public static ItemStack icon() {
        ResourceLocation chair = ResourceLocation.fromNamespaceAndPath(CobbleFurniesCompat.FURNIES, "poke_ball_chair");
        if (BuiltInRegistries.ITEM.containsKey(chair)) return new ItemStack(BuiltInRegistries.ITEM.get(chair));
        List<ResourceLocation> all = CobbleFurniesCompat.all();
        return all.isEmpty() ? new ItemStack(Items.PAINTING) : new ItemStack(BuiltInRegistries.ITEM.get(all.get(0)));
    }

    /** Requests the catalog from the server (when opening the tab / app). */
    public void request() {
        active = this;
        search.setFocused(false);
        ClientPlatform.INSTANCE.send(new FurniturePayloads.Request(source));
    }

    /** Client receiver (register in TcgShopClient): fills the open panel or opens the Seller's screen. */
    public static void receive(FurniturePayloads.Open p) {
        if (p.source() == FurniturePayloads.SOURCE_LUXURY_SYNC) {
            acceptLuxurySync(p);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        FurnitureApp a = active;
        if (a != null && a.source == p.source() && mc.screen == a.host) {
            a.accept(p);
            return;
        }
        if (p.open() && p.full() && p.source() != -1) {
            FurnitureScreen s = new FurnitureScreen(p.source());
            s.app().accept(p);
            mc.setScreen(s);
        }
    }

    void accept(FurniturePayloads.Open p) {
        balance = p.balance();
        if (!p.error().isEmpty()) {
            // server rejection: stop waiting and show the reason
            error = p.error();
            entries.clear();
            selected = null;
            loaded = true;
            return;
        }
        if (!p.full()) return;
        error = null;
        entries.clear();
        for (int i = 0; i < p.ids().size(); i++) {
            ResourceLocation id = ResourceLocation.tryParse(p.ids().get(i));
            if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
            ItemStack st = new ItemStack(BuiltInRegistries.ITEM.get(id));
            if (st.isEmpty()) continue;
            StatueTier lux = LuxuryShop.tierOf(id);
            if (lux != null) lux.clientPrice = p.buy().get(i); // for the item tooltip
            boolean key = LuxuryShop.isMansionKey(id);
            if (key) dev.tcgshop.luxury.house.MansionKeyItem.clientPrice = p.buy().get(i);
            entries.add(new Entry(id, st, FurnitureShop.category(id), p.buy().get(i), p.sell().get(i),
                    st.getHoverName().getString().toLowerCase(Locale.ROOT), lux, LuxuryShop.isExclusive(id))); // 1.3: the Customer's Hall too
        }
        loaded = true;
        if (selected != null && entries.stream().noneMatch(e -> e.id.equals(selected))) selected = null;
    }

    // ------------------------------------------------------------------ data

    /** Units in the main inventory. sellable = only those the shop buys back (plushies or tagged furniture). */
    private Map<Item, Integer> owned(boolean sellable) {
        Map<Item, Integer> m = new HashMap<>();
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return m;
        var inv = mc.player.getInventory();
        for (int i = 0; i < 36; i++) { // same as the server: main inventory only
            ItemStack st = inv.getItem(i);
            if (st.isEmpty() || (sellable && !FurnitureShop.isShopStock(st))) continue;
            m.merge(st.getItem(), st.getCount(), Integer::sum);
        }
        return m;
    }

    private boolean matches(Entry e, Map<Item, Integer> owned, String cat, String q) {
        if (!cat.equals("all") && !e.cat.equals(cat)) return false;
        if (selling && (e.sell <= 0 || owned.getOrDefault(e.stack.getItem(), 0) <= 0)) return false;
        return q.isEmpty() || e.name.contains(q) || e.id.getPath().contains(q);
    }

    private List<Entry> visible(Map<Item, Integer> owned) {
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        List<Entry> out = new ArrayList<>();
        for (Entry e : entries) if (matches(e, owned, category, q)) out.add(e);
        java.util.Comparator<Entry> byPrice = java.util.Comparator.comparingLong(e -> selling ? e.sell : e.buy);
        if (sort == 1) out.sort(byPrice);
        else if (sort == 2) out.sort(byPrice.reversed());
        return out;
    }

    @Nullable
    private Entry find(@Nullable ResourceLocation id) {
        if (id == null) return null;
        for (Entry e : entries) if (e.id.equals(id)) return e;
        return null;
    }

    private void area(GuiGraphics ctx, int x, int y, int w, int h, Runnable r) {
        rects.add(new int[]{x, y, w, h});
        clicks.add(r);
        Hotspots.add(ctx, x, y, w, h); // 2.3.0: controller snap target (clipped to the scissor in effect)
    }

    // ------------------------------------------------------------------ drawing

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, float delta) {
        rects.clear();
        clicks.clear();
        Font tr = Minecraft.getInstance().font;
        Ui.roundGradient(ctx, x, y, w, h, SURF2, SURF);
        Ui.outline(ctx, x, y, w, h, LINE);
        if (!loaded) {
            int dots = (int) (now() * 3) % 4;
            Ui.text(ctx, Component.translatable("tcgshop.furn.loading").append(".".repeat(dots)), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        if (error != null || entries.isEmpty()) {
            Ui.text(ctx, Component.translatable(error != null ? error : "tcgshop.furn.unavailable"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        // when selling, only what the shop buys back counts (bought here and not placed)
        Map<Item, Integer> owned = owned(selling);
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);

        // ---- category rail (with a count based on the mode and the search)
        // shorter rows if not all categories fit (17 since 2.4.0); minimum 9 px
        int railW = Mth.clamp(w / 5, 74, 104);
        int rowH = Mth.clamp((h - 11) / FurnitureShop.CATEGORIES.length, 9, 15), textDy = (rowH - 7) / 2;
        int rx = x + 4, ry = y + 4;
        Ui.roundGradient(ctx, rx, ry, railW, h - 8, 0x70000000, 0x50000000);
        for (int i = 0; i < FurnitureShop.CATEGORIES.length; i++) {
            String c = FurnitureShop.CATEGORIES[i];
            int yy = ry + 3 + i * rowH;
            if (yy + rowH > y + h - 4) break;
            int n = 0;
            for (Entry e : entries) if (matches(e, owned, c, q)) n++;
            if (n == 0 && !c.equals("all") && !c.equals(category)) {
                // empty category: shown dimmed but kept so the rail doesn't jump
                ctx.drawString(tr, Ui.ellipsis(Component.translatable("tcgshop.furn.cat." + c).getString(), railW - 26), rx + 7, yy + textDy, 0xFF555A6E, false);
                continue;
            }
            boolean sel = c.equals(category), hov = Ui.in(mouseX, mouseY, rx + 2, yy, railW - 4, rowH - 1);
            if (sel) {
                Ui.rounded(ctx, rx + 2, yy, railW - 4, rowH - 1, 4, Draw.withAlpha(ACCENT, 0.45f));
                Ui.roundedOutline(ctx, rx + 2, yy, railW - 4, rowH - 1, 4, ACCENT);
                ctx.fill(rx + 4, yy + 3, rx + 5, yy + rowH - 4, 0xFFFFFFFF);
            } else if (hov) Ui.rounded(ctx, rx + 2, yy, railW - 4, rowH - 1, 4, 0x22FFFFFF);
            String label = Ui.ellipsis(Component.translatable("tcgshop.furn.cat." + c).getString(), railW - 30);
            ctx.drawString(tr, label, rx + 8, yy + textDy, sel ? 0xFFFFFFFF : hov ? 0xFFE8EAF2 : 0xFFB8BCCB, sel);
            String cnt = String.valueOf(n);
            ctx.drawString(tr, cnt, rx + railW - 6 - tr.width(cnt), yy + textDy, sel ? Ui.GOLD : 0xFF8A8FA8, false);
            area(ctx, rx + 2, yy, railW - 4, rowH - 1, () -> { category = c; page = 0; pageAt = now(); });
        }

        // ---- header: buy / sell, search box and balance
        int cx = x + railW + 10, cw = w - railW - 14, hy = y + 5;
        Component tBuy = Component.translatable("tcgshop.furn.mode_buy"), tSell = Component.translatable("tcgshop.furn.mode_sell");
        int bw = Math.max(Ui.chipWidth(tBuy), Ui.chipWidth(tSell)) + 4;
        Ui.chip(ctx, cx, hy, bw, 14, tBuy, !selling, Ui.in(mouseX, mouseY, cx, hy, bw, 14), ACCENT, 0);
        area(ctx, cx, hy, bw, 14, () -> setSelling(false));
        Ui.chip(ctx, cx + bw + 3, hy, bw, 14, tSell, selling, Ui.in(mouseX, mouseY, cx + bw + 3, hy, bw, 14), 0xFF4CAF50, 0);
        area(ctx, cx + bw + 3, hy, bw, 14, () -> setSelling(true));
        Component bal = balance >= 0 ? Component.translatable("tcgshop.furn.balance", PriceService.format(balance)) : Component.empty();
        int balW = tr.width(bal);
        ctx.drawString(tr, bal, cx + cw - balW, hy + 3, Ui.GOLD, true);
        sbX = cx + bw * 2 + 10;
        sbW = Math.max(40, Math.min(140, cx + cw - balW - 8 - sbX));
        sbY = hy;
        Ui.round(ctx, sbX, sbY, sbW, 14, search.isFocused() ? 0xEE0E1018 : 0xAA0E1018);
        Ui.outline(ctx, sbX, sbY, sbW, 14, search.isFocused() ? 0xFFFFFFFF : 0x66FFFFFF);
        ctx.drawString(tr, "⌕", sbX + 4, sbY + 3, 0xFFAAAAAA, false);
        search.setX(sbX + 14);
        search.setY(sbY + 3);
        search.setWidth(sbW - 18);
        search.render(ctx, mouseX, mouseY, delta);
        Hotspots.add(ctx, sbX, sbY, sbW, 14); // 2.3.0: the search box (mouseClicked focuses it)

        // ---- paginated grid
        int detailH = 40, pagerH = 14;
        gridX = cx;
        gridY = hy + 20;
        gridW = cw;
        gridH = Math.max(TILE_H, y + h - 4 - detailH - pagerH - gridY);
        int cols = Math.max(1, (gridW + GAP) / (TILE_W + GAP));
        int rows = Math.max(1, (gridH + GAP) / (TILE_H + GAP));
        int per = cols * rows;
        List<Entry> vis = visible(owned);
        pages = Math.max(1, (vis.size() + per - 1) / per);
        page = Mth.clamp(page, 0, pages - 1);
        int gx = gridX + (gridW - (cols * (TILE_W + GAP) - GAP)) / 2;
        float appear = (float) Mth.clamp((now() - pageAt) / 0.18, 0, 1);
        Entry hovered = null;
        if (vis.isEmpty()) {
            // 2.4.0: says it when the category or the search is what hides everything
            boolean filtered = !selling && (!q.isEmpty() || !category.equals("all"));
            Ui.text(ctx, Component.translatable(selling ? "tcgshop.furn.nothing_to_sell" : filtered ? "tcgshop.furn.empty_filtered" : "tcgshop.furn.empty"), gridX, gridY + gridH / 2 - 5, gridW, 10, Ui.MUTED, false);
            if (selling) // why crafted or already-placed items don't show up
                Ui.text(ctx, Component.translatable("tcgshop.furn.buyback_rule"), gridX, gridY + gridH / 2 + 8, gridW, 10, 0xFF6E7390, false);
        }
        for (int k = page * per; k < Math.min(vis.size(), (page + 1) * per); k++) {
            Entry e = vis.get(k);
            int slot = k - page * per;
            int tx = gx + (slot % cols) * (TILE_W + GAP), ty = gridY + (slot / cols) * (TILE_H + GAP);
            ty += Math.round((1 - appear) * 6); // small entrance animation when changing page
            boolean sel = e.id.equals(selected), hov = Ui.in(mouseX, mouseY, tx, ty, TILE_W, TILE_H);
            if (hov) hovered = e;
            Ui.rounded(ctx, tx + 1, ty + 2, TILE_W, TILE_H, 4, 0x40000000);
            if (e.excl) {
                // Exclusives: background in the tier color and a slightly pulsing border
                int c = 0xFF000000 | (e.lux != null ? e.lux.color : LuxuryShop.isHall(e.id) ? HALL_COLOR : MANSION_COLOR);
                float pulse = 0.55f + 0.25f * (float) Math.sin(now() * 3 + (e.lux != null ? e.lux.ordinal() : 7));
                Ui.roundedGradient(ctx, tx, ty - (hov ? 1 : 0), TILE_W, TILE_H, 4,
                        Draw.withAlpha(c, sel ? 0.55f : hov ? 0.42f : 0.30f), sel ? 0xFF2A1A08 : 0xFF14101E);
                Ui.roundedOutline(ctx, tx, ty - (hov ? 1 : 0), TILE_W, TILE_H, 4, sel ? Ui.GOLD : Draw.withAlpha(c, hov ? 1f : pulse));
            } else {
                Ui.roundedGradient(ctx, tx, ty - (hov ? 1 : 0), TILE_W, TILE_H, 4,
                        sel ? 0xFF5A4028 : hov ? 0xFF33384E : 0xFF232739, sel ? 0xFF3A2816 : 0xFF181B27);
                Ui.roundedOutline(ctx, tx, ty - (hov ? 1 : 0), TILE_W, TILE_H, 4, sel ? Ui.GOLD : hov ? 0xCCFFFFFF : 0xFF2E3348);
            }
            var m = ctx.pose();
            m.pushPose();
            m.translate(tx + TILE_W / 2f, ty + 17 - (hov ? 1 : 0), 0);
            float s = hov ? 1.75f : 1.6f;
            m.scale(s, s, 1);
            ctx.renderItem(e.stack, -8, -8);
            m.popPose();
            int have = owned.getOrDefault(e.stack.getItem(), 0);
            if (have > 0) {
                m.pushPose();
                m.translate(0, 0, 250); // above the item
                String hs = "x" + have;
                ctx.drawString(tr, hs, tx + TILE_W - 3 - tr.width(hs), ty + 3, 0xFF8BE08B, true);
                m.popPose();
            }
            long price = selling ? e.sell : e.buy;
            String ps = PriceService.format(price);
            if (tr.width(ps) > TILE_W - 4) ps = compact(price); // 1.000.000.000 ₽ doesn't fit on the tile
            Ui.text(ctx, Component.literal(ps), tx + 1, ty + TILE_H - 13, TILE_W - 2, 10, selling ? 0xFF8BE08B : Ui.GOLD, true);
            area(ctx, tx, ty, TILE_W, TILE_H, () -> {
                if (!e.id.equals(selected)) { selected = e.id; qty = 1; armedAt = -10; }
            });
        }

        // ---- pager
        int py = gridY + gridH + 1;
        String pl = (page + 1) + " / " + pages;
        int plw = tr.width(pl), pcx = gridX + gridW / 2;
        Ui.button(ctx, pcx - plw / 2 - 22, py, 16, 12, Component.literal("‹"), mouseX, mouseY, page > 0, 0xFF4A5070);
        if (page > 0) area(ctx, pcx - plw / 2 - 22, py, 16, 12, () -> turn(-1));
        ctx.drawString(tr, pl, pcx - plw / 2, py + 2, 0xFFDDE0EA, false);
        Ui.button(ctx, pcx + plw / 2 + 6, py, 16, 12, Component.literal("›"), mouseX, mouseY, page < pages - 1, 0xFF4A5070);
        if (page < pages - 1) area(ctx, pcx + plw / 2 + 6, py, 16, 12, () -> turn(1));
        Component found = Component.translatable("tcgshop.furn.found", vis.size());
        ctx.drawString(tr, found, gridX + 2, py + 2, 0xFF8A8FA8, false);
        // 2.4.0: price sort chip
        int sx = gridX + gridW - 34;
        boolean sh = Ui.in(mouseX, mouseY, sx, py, 34, 12);
        Ui.chip(ctx, sx, py, 34, 12, Component.literal(sort == 0 ? "⇅" : sort == 1 ? "₽↑" : "₽↓"), sort != 0, sh, 0xFF6BC5FF, 0);
        area(ctx, sx, py, 34, 12, () -> { sort = (sort + 1) % 3; page = 0; pageAt = now(); });
        if (sh) tooltip(List.of(Component.translatable("tcgshop.furn.sort_tip." + sort)));

        // ---- detail: quantity, total and button
        detail(ctx, tr, cx, y + h - detailH - 2, cw, detailH - 2, owned, mouseX, mouseY);

        if (hovered != null) {
            List<Component> tip = new ArrayList<>();
            tip.add(hovered.stack.getHoverName());
            tip.add(Component.translatable("tcgshop.furn.cat." + hovered.cat).withStyle(ChatFormatting.DARK_GRAY));
            tip.add(Component.translatable("tcgshop.furn.tip_buy", PriceService.format(hovered.buy)).withStyle(ChatFormatting.GOLD));
            if (hovered.lux != null) {
                StatueTier t = hovered.lux;
                tip.add(Component.translatable("tcgshop.lux.tip_tier", t.index(), StatueTier.values().length).withColor(t.color));
                tip.add(Component.translatable("tcgshop.lux.flavor." + t.key).withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
                tip.add(t.sizeTip().withStyle(ChatFormatting.GRAY));
                tip.add(Component.translatable("tcgshop.lux.tip_no_resale").withStyle(ChatFormatting.RED));
                tooltip(tip);
                return;
            }
            if (hovered.excl && LuxuryShop.isHall(hovered.id)) { // 1.3 (C1) Customer's Hall
                dev.tcgshop.lategame.hall.HallShape hs = dev.tcgshop.lategame.hall.HallBlocks.shapeOf(hovered.id); // 1.4.0 (H): 10x10 or 11x10
                if (hs == dev.tcgshop.lategame.hall.HallShape.WIDE) tip.add(Component.translatable("tcgshop.hall.tip.wide").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
                tip.add(Component.translatable("tcgshop.hall.tip.size", hs.sideX, hs.sideZ,
                        dev.tcgshop.lategame.hall.HallShape.PILLAR_BLOCKS + 1).withColor(HALL_COLOR));
                tip.add(Component.translatable("tcgshop.hall.tip.where", dev.tcgshop.lategame.LateGame.hallMax()).withStyle(ChatFormatting.GRAY));
                tip.add(Component.translatable("tcgshop.hall.tip.effect", Math.round(dev.tcgshop.lategame.LateGame.hallBonus() * 100) + "%",
                        Math.round(dev.tcgshop.lategame.LateGame.hallShare() * 100) + "%").withStyle(ChatFormatting.AQUA));
                tip.add(Component.translatable("tcgshop.hall.tip.no_resale").withStyle(ChatFormatting.RED));
                tooltip(tip);
                return;
            }
            if (hovered.excl) { // Mansion Key
                tip.add(Component.translatable("tcgshop.mansion.tip_size").withColor(MANSION_COLOR));
                tip.add(Component.translatable("tcgshop.mansion.flavor").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
                tip.add(Component.translatable("tcgshop.lux.tip_no_resale").withStyle(ChatFormatting.RED));
                tooltip(tip);
                return;
            }
            if (hovered.sell <= 0) { // 2.4.0: displays, machines and shop gear are not bought back
                tip.add(Component.translatable("tcgshop.lux.tip_no_resale").withStyle(ChatFormatting.RED));
                int got = owned.getOrDefault(hovered.stack.getItem(), 0);
                if (got > 0) tip.add(Component.translatable("tcgshop.furn.owned", got).withStyle(ChatFormatting.GRAY));
                itemTip(hovered.stack, tip);
                tooltip(tip);
                return;
            }
            tip.add(Component.translatable("tcgshop.furn.tip_sell", PriceService.format(hovered.sell)).withStyle(ChatFormatting.GREEN));
            if (!CobbleFurniesCompat.isPlush(hovered.id))
                tip.add(Component.translatable("tcgshop.furn.buyback_rule").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
            int have = owned.getOrDefault(hovered.stack.getItem(), 0);
            if (have > 0) tip.add(Component.translatable("tcgshop.furn.owned", have).withStyle(ChatFormatting.GRAY));
            tooltip(tip);
        }
    }

    private void detail(GuiGraphics ctx, Font tr, int x, int y, int w, int h, Map<Item, Integer> owned, int mouseX, int mouseY) {
        Ui.roundGradient(ctx, x, y, w, h, 0xFF2A2E42, 0xFF1C1F2D);
        Ui.outline(ctx, x, y, w, h, LINE);
        Entry e = find(selected);
        if (e == null || (selling && owned.getOrDefault(e.stack.getItem(), 0) <= 0)) {
            Ui.text(ctx, Component.translatable(selling ? "tcgshop.furn.hint_sell" : "tcgshop.furn.hint_buy"), x, y, w, h, Ui.MUTED, false);
            return;
        }
        int have = owned.getOrDefault(e.stack.getItem(), 0);
        int maxQty = e.excl ? 1 : selling ? Math.max(1, have) : 64; // statues, one at a time
        qty = Mth.clamp(qty, 1, maxQty);
        long unit = selling ? e.sell : e.buy, total = unit * qty;
        ctx.renderItem(e.stack, x + 6, y + (h - 16) / 2);
        int btnW = Math.min(118, Math.max(84, w / 4));
        int ctrlW = 16 + 28 + 16 + (selling ? 34 : 0) + 6;
        int textW = w - 30 - btnW - ctrlW - 12;
        ctx.drawString(tr, Ui.ellipsis(e.stack.getHoverName().getString(), Math.max(20, textW)), x + 26, y + 6, Ui.TEXT, true);
        Component sub = Component.translatable("tcgshop.furn.unit", PriceService.format(unit)).append("  ")
                .append(Component.translatable("tcgshop.furn.owned", have));
        ctx.drawString(tr, Ui.ellipsis(sub.getString(), Math.max(20, textW)), x + 26, y + 20, 0xFF9AA0B8, false);
        // quantity (Shift = in steps of 10)
        int qx = x + w - btnW - 8 - ctrlW, qy = y + (h - 16) / 2;
        boolean shift = Screen.hasShiftDown();
        Ui.button(ctx, qx, qy, 16, 16, Component.literal("-"), mouseX, mouseY, qty > 1, 0xFF444A60);
        area(ctx, qx, qy, 16, 16, () -> { qty = Math.max(1, qty - (Screen.hasShiftDown() ? 10 : 1)); armedAt = -10; });
        Ui.text(ctx, Component.literal("x" + qty), qx + 16, qy, 28, 16, 0xFFFFFFFF, true);
        Ui.button(ctx, qx + 44, qy, 16, 16, Component.literal("+"), mouseX, mouseY, qty < maxQty, 0xFF444A60);
        int mq = maxQty;
        area(ctx, qx + 44, qy, 16, 16, () -> { qty = Math.min(mq, qty + (Screen.hasShiftDown() ? 10 : 1)); armedAt = -10; });
        if (selling) {
            Ui.button(ctx, qx + 62, qy, 32, 16, Component.translatable("tcgshop.furn.all"), mouseX, mouseY, qty < maxQty, 0xFF3C6A44);
            area(ctx, qx + 62, qy, 32, 16, () -> { qty = mq; armedAt = -10; });
        }
        if (shift && Ui.in(mouseX, mouseY, qx, qy, 60, 16))
            tooltip(List.of(Component.translatable("tcgshop.furn.shift_hint")));
        // button: large sales require a second click to confirm
        boolean afford = selling || balance < 0 || total <= balance;
        boolean big = total >= 100_000;
        boolean armed = big && now() - armedAt < 3;
        int bx = x + w - btnW - 6, by = y + 5, bh = h - 10;
        Component label = Component.translatable(armed ? "tcgshop.furn.confirm" : selling ? "tcgshop.furn.sell_btn" : "tcgshop.furn.buy_btn",
                PriceService.format(total));
        Ui.button(ctx, bx, by, btnW, bh, label, mouseX, mouseY, afford, armed ? 0xFFB02020 : selling ? 0xFF2E9C5A : 0xFFD39B1A);
        if (!afford && Ui.in(mouseX, mouseY, bx, by, btnW, bh))
            tooltip(List.of(Component.translatable("tcgshop.furn.cant_afford").withStyle(ChatFormatting.RED)));
        if (afford) {
            ResourceLocation id = e.id;
            int q = qty;
            boolean sell = selling;
            long confirmedUnit = unit; // the server rejects the purchase if its price is no longer this one
            area(ctx, bx, by, btnW, bh, () -> {
                if (big && now() - armedAt >= 3) { armedAt = now(); return; }
                armedAt = -10;
                ClientPlatform.INSTANCE.send(new FurniturePayloads.Trade(source, id.toString(), q, sell, confirmedUnit));
                if (sell) qty = 1;
            });
        }
    }

    /**
     * Deferred tooltip: we hand it to the current screen so it draws it after everything else (outside the phone's
     * clipping and above the rest), instead of ctx.drawTooltip inside the scissor.
     */
    private static void tooltip(List<Component> lines) {
        Screen screen = Minecraft.getInstance().screen;
        if (screen == null || lines.isEmpty()) return;
        List<FormattedCharSequence> out = new ArrayList<>(lines.size());
        for (Component t : lines) out.add(t.getVisualOrderText());
        screen.setTooltipForNextRenderPass(out, DefaultTooltipPositioner.INSTANCE, true);
    }

    /** 2.4.0: the item's own description lines (what a display or a tool does) under the price. */
    private static void itemTip(ItemStack st, List<Component> tip) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        List<Component> own = new ArrayList<>();
        try {
            st.getItem().appendHoverText(st, Item.TooltipContext.of(mc.level), own, net.minecraft.world.item.TooltipFlag.NORMAL);
        } catch (RuntimeException ignored) {
            return; // only a description
        }
        for (int i = 0; i < Math.min(6, own.size()); i++) tip.add(own.get(i));
    }

    /** Short price for the tiles: 10k, 1M, 1.000M... */
    private static String compact(long v) {
        String suf = dev.tcgshop.TcgShopConfig.INSTANCE.currencySuffix;
        if (v >= 1_000_000L && v % 1_000_000L == 0) return PriceService.format(v / 1_000_000L).replace(suf, "") + "M" + suf;
        if (v >= 1_000_000L) return String.format(Locale.ROOT, "%.1fM", v / 1_000_000.0) + suf;
        if (v >= 10_000L) return (v / 1_000L) + "k" + suf;
        return PriceService.format(v);
    }

    private void setSelling(boolean s) {
        if (selling == s) return;
        selling = s;
        page = 0;
        qty = 1;
        armedAt = -10;
        pageAt = now();
    }

    private void turn(int d) {
        int np = Mth.clamp(page + d, 0, pages - 1);
        if (np != page) { page = np; pageAt = now(); }
    }

    // ------------------------------------------------------------------ input

    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (loaded && Ui.in(mouseX, mouseY, sbX, sbY, sbW, 14)) {
            search.setFocused(true);
            search.mouseClicked(mouseX, mouseY, button);
            return true;
        }
        search.setFocused(false);
        if (button != 0) return false;
        for (int i = rects.size() - 1; i >= 0; i--) {
            int[] r = rects.get(i);
            if (Ui.in(mouseX, mouseY, r[0], r[1], r[2], r[3])) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    /** Wheel: changes page over the grid. */
    public boolean mouseScrolled(double mouseX, double mouseY, double v) {
        if (!loaded || v == 0) return false;
        turn(v > 0 ? -1 : 1);
        return true;
    }

    public boolean charTyped(char chr, int modifiers) {
        return search.isFocused() && search.charTyped(chr, modifiers);
    }

    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 2.3.0: Page Up / Down (controller LB / RB) turn the page even while typing (the search box has no use for them)
        if (loaded && (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN)) {
            turn(keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1);
            return true;
        }
        if (search.isFocused()) {
            if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER) {
                search.setFocused(false);
                return true;
            }
            search.keyPressed(keyCode, scanCode, modifiers);
            return true;
        }
        if (keyCode == GLFW.GLFW_KEY_LEFT) { turn(-1); return true; }
        if (keyCode == GLFW.GLFW_KEY_RIGHT) { turn(1); return true; }
        return false;
    }

    /** Removes focus from the search box (when switching app/tab). */
    public void unfocus() {
        search.setFocused(false);
    }

    public boolean searchFocused() {
        return search.isFocused();
    }
}
