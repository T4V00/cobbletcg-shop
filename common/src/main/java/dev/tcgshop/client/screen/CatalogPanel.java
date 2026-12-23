package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.network.StoreBuyPayload;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.TcgBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Grid of products for sale (Wholesaler and phone Market): search, choose quantity and buy. */
public class CatalogPanel {
    private final int source;
    private final List<ItemStack> goods;
    private final List<Long> prices;
    /** Phone level required for each product (0.9, sent by the server right before the catalog). */
    private final int[] req;
    private final List<Runnable> clicks = new ArrayList<>();
    private final List<int[]> rects = new ArrayList<>();
    private double scroll;
    private int selected = -1, qty = 1;
    public String filter = "";
    public String category = "all";
    /** 0 = catalog, 1 = price ascending, 2 = descending. 2.4.0: every catalogue opens from the dearest to the cheapest. */
    public int sort = 2;
    /** 1.0: 0 = all, 1 = only what your phone tier can buy, 2 = only locked products. 2.4.0: opens on 1 (available only). */
    public int lockFilter = 1;

    private boolean passesLock(int i) {
        return lockFilter == 0 || (lockFilter == 1) != locked(i);
    }

    // 1.7.0: "sealed" = sealed products (ETBs, tins, blisters...) and the two vaults
    public static final String[] CATEGORIES = {"all", "boxes", "sealed", "packs", "shop", "buildings", "tools", "special"}; // 2.4.0: furniture and plushies are only at the Furniture Seller

    public static String categoryOf(ItemStack st) {
        if (st.is(TcgBlocks.BOOSTER_BOX_ITEM)) return "boxes";
        if (CardInfo.isPack(st)) return "packs";
        if (dev.tcgshop.shop.sealed.SealedProducts.is(st) || dev.tcgshop.shop.ShopServer.isVault(st)) return "sealed"; // 1.7.0
        if (st.is(TcgBlocks.MYSTERY_BOX) ) return "special";
        if (st.getItem() instanceof net.minecraft.world.item.BlockItem bi && bi.getBlock() instanceof dev.tcgshop.shop.ShopCoreBlock) return "shop";
        if (st.getItem() instanceof dev.tcgshop.world.prefab.PrefabShopItem) return "shop"; // 2.4.0: Shop Kits next to the cores
        if (st.getItem() instanceof dev.tcgshop.world.plan.PlanItem) return "buildings"; // 2.7.0
        return "tools";
    }

    /** Category row + sort button. Returns the height used. */
    public int renderFilters(GuiGraphics ctx, int x, int y, int w, int mouseX, int mouseY) {
        Font tr = Minecraft.getInstance().font;
        int cx = x;
        int cy = y;
        boolean locks = anyLocked();
        int right = locks ? 58 : 40; // 2.4.0: + the lock filter chip
        for (String c : CATEGORIES) {
            if (count(c) == 0 && !c.equals("all") && !c.equals(category)) continue; // 2.4.0: no chips for what this stall does not have
            Component label = Component.translatable("tcgshop.cat." + c);
            int cw = Ui.chipWidth(label);
            if (cx + cw > x + w - right) { cx = x; cy += 15; }
            Ui.chip(ctx, cx, cy, cw, 13, label, category.equals(c), Ui.in(mouseX, mouseY, cx, cy, cw, 13), 0xFFFFD34D, 0);
            rects.add(new int[]{cx, cy, cw, 13});
            clicks.add(() -> { category = c; scroll = 0; selected = -1; });
            cx += cw + 3;
        }
        if (locks) { // 2.4.0: the phone Market's lock filter here too (all / available / locked)
            int lx = x + w - 54;
            boolean lh = Ui.in(mouseX, mouseY, lx, y, 17, 13);
            Ui.chip(ctx, lx, y, 17, 13, Component.empty(), lockFilter != 0, lh, 0xFFFFE680, 0);
            dev.tcgshop.client.phone.LockIcon.draw(ctx, lx + 4, y + 2, 9, lockFilter == 0 ? 0xFFB8BCCB : lockFilter == 1 ? 0xFF2E7D45 : 0xFF8A2A2A);
            rects.add(new int[]{lx, y, 17, 13});
            clicks.add(() -> { lockFilter = (lockFilter + 1) % 3; resetScroll(); });
            if (lh) tooltip(List.of(Component.translatable("tcgshop.phone.market.lock." + lockFilter),
                    Component.translatable("tcgshop.store.lock_tip").withStyle(ChatFormatting.GRAY)));
        }
        renderSort(ctx, x + w - 34, y, mouseX, mouseY);
        return cy - y + 16;
    }

    /** The price sort chip (34 x 13): catalog order, cheapest first, dearest first. */
    public void renderSort(GuiGraphics ctx, int x, int y, int mouseX, int mouseY) {
        Component sl = Component.literal(sort == 0 ? "⇅" : sort == 1 ? "₽↑" : "₽↓");
        Ui.chip(ctx, x, y, 34, 13, sl, sort != 0, Ui.in(mouseX, mouseY, x, y, 34, 13), 0xFF6BC5FF, 0);
        rects.add(new int[]{x, y, 34, 13});
        clicks.add(() -> sort = (sort + 1) % 3);
    }

    /** 2.4.0: does this catalogue have products a better phone would unlock? */
    private boolean anyLocked() {
        for (int i = 0; i < goods.size(); i++) if (locked(i)) return true;
        return false;
    }

    /** 2.4.0: what to say when nothing is listed: hidden by the lock filter, or really nothing. */
    private Component emptyHint() {
        if (lockFilter == 0) return Component.translatable("tcgshop.store.empty");
        String q = filter.trim().toLowerCase(Locale.ROOT);
        for (int i = 0; i < goods.size(); i++)
            if ((category.equals("all") || cat(i).equals(category)) && (q.isEmpty() || lowerName(i).contains(q)))
                return Component.translatable(lockFilter == 1 ? "tcgshop.store.empty_locked" : "tcgshop.store.empty_unlocked");
        return Component.translatable("tcgshop.store.empty");
    }

    public CatalogPanel(int source, List<ItemStack> goods, List<Long> prices) {
        this.source = source;
        this.goods = goods;
        this.prices = prices;
        this.req = dev.tcgshop.client.phone.PhoneClient.locksFor(source, goods.size());
    }

    /** Is a better phone needed to buy this product? */
    public boolean locked(int i) {
        return i >= 0 && i < req.length && req[i] > dev.tcgshop.client.phone.PhoneClient.tier && dev.tcgshop.client.phone.PhoneClient.enabled;
    }

    /** Keeps search, category, sort and scroll when the catalog refreshes (e.g. after upgrading the phone). */
    public void copyStateFrom(CatalogPanel o) {
        filter = o.filter;
        category = o.category;
        sort = o.sort;
        scroll = o.scroll;
    }

    private static net.minecraft.network.chat.MutableComponent requires(int tier) {
        return Component.translatable("tcgshop.phoneup.requires", dev.tcgshop.client.phone.PhoneClient.tierName(tier));
    }

    /** Deferred tooltip (drawn outside the phone's clipping). */
    private static void tooltip(List<Component> lines) {
        var screen = Minecraft.getInstance().screen;
        if (screen == null) return;
        List<net.minecraft.util.FormattedCharSequence> ord = new ArrayList<>();
        for (Component t : lines) ord.add(t.getVisualOrderText());
        screen.setTooltipForNextRenderPass(ord, net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner.INSTANCE, true);
    }

    // 1.4.0 (O, A1-11): the goods of a panel never change (a catalog refresh makes a new panel), so each product's
    // category is computed once and its lowercase name once per language; the visible list and the rail counters are
    // cached on everything they read (search, category, sort, lock filter, phone tier / upgrade switch, language).
    private String[] cats, lowerNames;
    private int namesGen;
    private List<Integer> visCache;
    private String visFilter, visCategory;
    private int visSort = -1, visLock = -1, visTier, visGen;
    private boolean visEnabled;
    private int[] countCache;
    private int countLock = -1, countTier;
    private boolean countEnabled;

    private String cat(int i) {
        if (cats == null) {
            String[] c = new String[goods.size()];
            for (int k = 0; k < c.length; k++) c[k] = categoryOf(goods.get(k));
            cats = c;
        }
        return cats[i];
    }

    private String lowerName(int i) {
        int g = dev.tcgshop.client.render.RenderCaches.gen();
        if (lowerNames == null || g != namesGen) {
            lowerNames = new String[goods.size()];
            namesGen = g;
        }
        String s = lowerNames[i];
        if (s == null) lowerNames[i] = s = goods.get(i).getHoverName().getString().toLowerCase(Locale.ROOT);
        return s;
    }

    private List<Integer> visible() {
        String q = filter.trim().toLowerCase(Locale.ROOT);
        int tier = dev.tcgshop.client.phone.PhoneClient.tier;
        boolean enabled = dev.tcgshop.client.phone.PhoneClient.enabled;
        int gen = q.isEmpty() ? 0 : dev.tcgshop.client.render.RenderCaches.gen();
        if (visCache != null && q.equals(visFilter) && category.equals(visCategory) && sort == visSort && lockFilter == visLock && tier == visTier
                && enabled == visEnabled && gen == visGen)
            return visCache;
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < goods.size(); i++) {
            if (!category.equals("all") && !cat(i).equals(category)) continue;
            if (!passesLock(i)) continue;
            if (q.isEmpty() || lowerName(i).contains(q)) out.add(i);
        }
        if (sort == 1) out.sort(java.util.Comparator.comparingLong(prices::get));
        else if (sort == 2) out.sort(java.util.Comparator.comparingLong((Integer i) -> prices.get(i)).reversed());
        visCache = out;
        visFilter = q;
        visCategory = category;
        visSort = sort;
        visLock = lockFilter;
        visTier = tier;
        visEnabled = enabled;
        visGen = gen;
        return out;
    }

    /** Products in a category (for the counters on the phone's rail). */
    public int count(String cat) {
        if (cat.equals("all") && lockFilter == 0) return goods.size();
        int tier = dev.tcgshop.client.phone.PhoneClient.tier;
        boolean enabled = dev.tcgshop.client.phone.PhoneClient.enabled;
        if (countCache == null || lockFilter != countLock || tier != countTier || enabled != countEnabled) {
            int[] n = new int[CATEGORIES.length];
            for (int i = 0; i < goods.size(); i++) {
                if (!passesLock(i)) continue;
                n[0]++; // "all"
                for (int k = 1; k < CATEGORIES.length; k++) if (cat(i).equals(CATEGORIES[k])) n[k]++;
            }
            countCache = n;
            countLock = lockFilter;
            countTier = tier;
            countEnabled = enabled;
        }
        for (int k = 0; k < CATEGORIES.length; k++) if (CATEGORIES[k].equals(cat)) return countCache[k];
        int n = 0; // not one of the rail's categories: counted as before
        for (int i = 0; i < goods.size(); i++) if (passesLock(i) && cat(i).equals(cat)) n++;
        return n;
    }

    public void resetScroll() {
        scroll = 0;
        selected = -1;
    }

    /** Call at the start of each frame (before renderFilters/render). */
    public void beginFrame() {
        clicks.clear();
        rects.clear();
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, double t) {
        Font tr = Minecraft.getInstance().font;
        int detailH = selected >= 0 ? 40 : 0;
        int gridH = h - detailH;
        int tileW = w < 220 ? 52 : w < 360 ? 58 : 66, tileH = w < 220 ? 72 : w < 360 ? 78 : 88, gap = w < 220 ? 4 : 6;
        int cols = Math.max(1, (w + gap) / (tileW + gap));
        List<Integer> vis = visible();
        int rows = (vis.size() + cols - 1) / cols;
        scroll = Mth.clamp(scroll, 0, Math.max(0, rows * (tileH + gap) - gridH));
        int gx = x + (w - (cols * (tileW + gap) - gap)) / 2;
        ctx.enableScissor(x, y, x + w, y + gridH);
        for (int k = 0; k < vis.size(); k++) {
            int i = vis.get(k);
            int tx = gx + (k % cols) * (tileW + gap), ty = y + (k / cols) * (tileH + gap) - (int) scroll;
            if (ty + tileH < y || ty > y + gridH) continue;
            ItemStack st = goods.get(i);
            boolean hover = Ui.in(mouseX, mouseY, tx, ty, tileW, tileH) && Ui.in(mouseX, mouseY, x, y, w, gridH);
            boolean sel = i == selected, lock = locked(i);
            Ui.roundGradient(ctx, tx, ty, tileW, tileH, sel ? 0xFF2B4A7A : hover ? 0xFF2E3348 : 0xFF1E2232, sel ? 0xFF1A2E50 : 0xFF161925);
            Ui.outline(ctx, tx, ty, tileW, tileH, sel ? Ui.GOLD : hover ? 0xFFFFFFFF : 0xFF2B3045);
            drawProduct(ctx, st, tx + 6, ty + 4, tileW - 12, tileH - 30);
            if (lock) { // product for a higher phone level: dimmed and with a padlock
                ctx.fill(tx + 1, ty + 1, tx + tileW - 1, ty + tileH - 1, 0x99101218);
                int tc = dev.tcgshop.phone.PhoneTier.of(req[i]).color;
                dev.tcgshop.client.phone.LockIcon.badge(ctx, tx + tileW / 2, ty + (tileH - 30) / 2 + 4, 12, tc);
            }
            Ui.text(ctx, st.getHoverName(), tx + 2, ty + tileH - 24, tileW - 4, 10, lock ? Ui.MUTED : Ui.TEXT, false);
            if (lock) Ui.text(ctx, dev.tcgshop.client.phone.PhoneClient.tierName(req[i]), tx + 2, ty + tileH - 12, tileW - 4, 10,
                    dev.tcgshop.phone.PhoneTier.of(req[i]).color, true);
            else Ui.text(ctx, Component.literal(PriceService.format(prices.get(i))), tx + 2, ty + tileH - 12, tileW - 4, 10, Ui.GOLD, true);
            if (!lock) dev.tcgshop.client.phone.DiscountTag.tile(ctx, st, tx, ty, tileW, tileH, prices.get(i)); // 1.0: «-30%» tag + old price
            if (hover) {
                List<Component> tip = new ArrayList<>(List.of(st.getHoverName(), Component.literal(PriceService.format(prices.get(i))).withStyle(ChatFormatting.GOLD)));
                if (lock) tip.add(requires(req[i]).withStyle(ChatFormatting.RED));
                tooltip(tip);
            }
            final int idx = i;
            if (ty >= y - tileH) {
                rects.add(new int[]{tx, Math.max(ty, y), tileW, Math.min(tileH, y + gridH - Math.max(ty, y))});
                clicks.add(() -> { selected = idx; qty = 1; });
                Hotspots.add(ctx, tx, ty, tileW, tileH); // 2.3.0: controller target (clipped to the grid's scissor)
            }
        }
        ctx.disableScissor();
        if (vis.isEmpty()) { // 2.4.0: says when it is the lock filter that hides everything
            var lines = tr.split(emptyHint(), Math.max(60, w - 16));
            int ly = y + gridH / 2 - 5 * lines.size();
            for (var l : lines) {
                ctx.drawString(tr, l, x + (w - tr.width(l)) / 2, ly, Ui.MUTED, false);
                ly += 11;
            }
        }

        if (selected >= 0 && selected < goods.size()) {
            int dy = y + h - detailH + 4;
            Ui.roundGradient(ctx, x, dy, w, detailH - 4, 0xFF262A3C, 0xFF1A1D2A);
            ItemStack st = goods.get(selected);
            long total = prices.get(selected) * qty;
            ctx.drawString(tr, Ui.ellipsis(st.getHoverName().getString(), w - 150), x + 6, dy + 5, Ui.TEXT);
            boolean lockSel = locked(selected);
            if (lockSel) ctx.drawString(tr, requires(req[selected]).withStyle(ChatFormatting.RED), x + 6, dy + 18, 0xFFFF7070);
            else ctx.drawString(tr, Component.translatable("tcgshop.store.total", PriceService.format(total)), x + 6, dy + 18, Ui.GOLD);
            int bx = x + w - 140;
            Ui.button(ctx, bx, dy + 8, 16, 16, Component.literal("-"), mouseX, mouseY, qty > 1, 0xFF444A60);
            rects.add(new int[]{bx, dy + 8, 16, 16}); clicks.add(() -> qty = Math.max(1, qty - (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 10 : 1)));
            Ui.text(ctx, Component.literal("x" + qty), bx + 17, dy + 8, 24, 16, 0xFFFFFFFF, true);
            Ui.button(ctx, bx + 42, dy + 8, 16, 16, Component.literal("+"), mouseX, mouseY, qty < 64, 0xFF444A60);
            rects.add(new int[]{bx + 42, dy + 8, 16, 16}); clicks.add(() -> qty = Math.min(64, qty + (net.minecraft.client.gui.screens.Screen.hasShiftDown() ? 10 : 1)));
            Ui.button(ctx, bx + 64, dy + 6, 72, 20, Component.translatable(lockSel ? "tcgshop.phoneup.locked_btn" : "tcgshop.store.buy"), mouseX, mouseY, !lockSel, 0xFFD39B1A);
            int sel = selected, q = qty;
            if (!lockSel) { rects.add(new int[]{bx + 64, dy + 6, 72, 20}); clicks.add(() -> ClientPlatform.INSTANCE.send(new StoreBuyPayload(source, sel, q))); }
        }
    }

    public static void drawProduct(GuiGraphics ctx, ItemStack st, int x, int y, int w, int h) {
        if (st.is(TcgBlocks.BOOSTER_BOX_ITEM)) {
            String set = st.getOrDefault(TcgBlocks.BOX_SET, "mew151");
            int bh = Math.round(w * 0.7f);
            int by = y + (h - bh) / 2;
            // art: the official booster box photo when the player opted in and it is on disk, else the pack art
            if (!ShopRenderers.drawBoxPhotoGui(ctx, set, x, by, w, bh)) {
                ctx.fill(x + 2, by + 3, x + w + 2, by + bh + 3, 0x66000000);
                Draw.texture(ctx, ShopRenderers.packTextureForSet(set), x, by, w, bh, 1f);
                Ui.outline(ctx, x, by, w, bh, 0xFFFFFFFF);
            }
            ctx.drawString(Minecraft.getInstance().font, "x36", x + w - 18, by + bh - 9, 0xFFFFFFFF, true);
        } else if (st.is(TcgBlocks.MYSTERY_BOX)) {
            int s = Math.min(w, h) - 6;
            int bx = x + (w - s) / 2, by = y + (h - s) / 2;
            Ui.roundGradient(ctx, bx, by, s, s, 0xFF7B3FB0, 0xFF4A2370);
            ctx.fill(bx + s / 2 - 2, by, bx + s / 2 + 2, by + s, 0xFFF2C230);
            Ui.text(ctx, Component.literal("?").withStyle(ChatFormatting.BOLD), bx, by, s, s, 0xFFFFFFFF, true);
        } else if (CardInfo.isPack(st)) {
            float pw = h * Draw.PACK_RATIO;
            ShopRenderers.drawPackGui(ctx, st, x + (w - pw) / 2, y, pw, h); // art: official wrapper when on disk
        } else if (dev.tcgshop.shop.sealed.SealedProducts.is(st) && sealedPhoto(ctx, st, x, y, w, h)) {
            // art: flat official product photo drawn
        } else {
            var m = ctx.pose();
            m.pushPose();
            m.translate(x + w / 2f, y + h / 2f, 0);
            m.scale(2.5f, 2.5f, 1);
            ctx.renderItem(st, -8, -8);
            m.popPose();
            if (st.getCount() > 1) // 1.1: products sold as a whole stack (CREATive Engineer's basic materials)
                ctx.drawString(Minecraft.getInstance().font, "x" + st.getCount(), x + w - 4 - Minecraft.getInstance().font.width("x" + st.getCount()), y + h - 10, 0xFFFFFFFF, true);
        }
    }

    /** art: the sealed product's official photo, flat, when the player opted in and it is on disk (see SealedClient). */
    private static boolean sealedPhoto(GuiGraphics ctx, ItemStack st, int x, int y, int w, int h) {
        dev.tcgshop.shop.sealed.SealedKind k = dev.tcgshop.shop.sealed.SealedProducts.kind(st);
        if (k == null) return false;
        boolean drew = dev.tcgshop.shop.sealed.client.SealedClient.drawPhotoGui(ctx, dev.tcgshop.shop.sealed.SealedProducts.set(st), k.key, x + 2, y + 2, w - 4, h - 4);
        if (drew && st.getCount() > 1)
            ctx.drawString(Minecraft.getInstance().font, "x" + st.getCount(), x + w - 4 - Minecraft.getInstance().font.width("x" + st.getCount()), y + h - 10, 0xFFFFFFFF, true);
        return drew;
    }

    public boolean click(double mx, double my) {
        for (int i = rects.size() - 1; i >= 0; i--) {
            int[] r = rects.get(i);
            if (Ui.in(mx, my, r[0], r[1], r[2], r[3])) {
                clicks.get(i).run();
                return true;
            }
        }
        return false;
    }

    public void scroll(double v) {
        scroll -= v * 30;
    }
}
