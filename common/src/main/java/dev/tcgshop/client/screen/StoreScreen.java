package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import org.lwjgl.glfw.GLFW;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Mysterious Wholesaler's stall: pack boxes at wholesale price, shop blocks and tools (2.4.0: no Furniture tab any more). */
public class StoreScreen extends Screen implements dev.tcgshop.client.NpcScreen {
    private final CatalogPanel panel;
    private final int source;

    /** 2.4.0: the NPC waits while this is open. */
    @Override
    public int npcId() { return source; }
    /** The catalog as the server sent it (1.0: «On sale» strip with the store discounts). */
    private final List<ItemStack> goods;
    private final List<Long> prices;
    private EditBox search;
    /** Tab: false = buy, true = sell him cards (40%) and emeralds. */
    private boolean selling;
    private final CardPickGrid sellGrid = new CardPickGrid();
    private final java.util.List<int[]> tabs = new java.util.ArrayList<>();
    private final java.util.List<Runnable> tabActions = new java.util.ArrayList<>();
    /** 2.3.0: the top tabs only (Buy / Sell) in drawing order, and which one is selected, for LB / RB (Page Up / Down). */
    private final java.util.List<Runnable> tabRow = new java.util.ArrayList<>();
    private int tabSel;
    /** 2.0.0: a village shopkeeper only sells (the server accepts sales only from the Wholesaler), so no Sell tab. */
    private final boolean keeper;

    public StoreScreen(int source, List<ItemStack> goods, List<Long> prices) {
        super(isKeeper(source) ? Component.translatable("entity.tcgshop.shopkeeper") : Component.translatable("entity.tcgshop.wholesaler")); // 1.9.0: village card shop keeper
        this.keeper = isKeeper(source);
        this.panel = new CatalogPanel(source, goods, prices);
        this.source = source;
        this.goods = goods;
        this.prices = prices;
        sellGrid.price = st -> dev.tcgshop.shop.CardSales.offer(st, dev.tcgshop.shop.CardSales.WHOLESALER_RATE);
        // 1.1: old shop cores too (coreResaleRate of their price); one still linked to a dormant shop (or to a shop this client cannot see) is shown locked; crafted tiers (Paper) are not bought
        sellGrid.accept = st -> dev.masterball.api.card.CardInfo.isCard(st) || dev.tcgshop.shop.VanillaPrices.sellable(st)
                || dev.tcgshop.shop.CoreResale.unitPrice(st) > 0;
        sellGrid.extra = st -> dev.tcgshop.shop.CoreResale.isCore(st) ? dev.tcgshop.shop.CoreResale.unitPrice(st) : dev.tcgshop.shop.VanillaPrices.price(st);
        sellGrid.locked = CardPickGrid::lockedCore;
        // 1.2 (D5): clicking a locked shop core asks the server why (info-only "core_why", never a sale), which explains the way out in chat (restore it, or
        // "[Abandon it]" and the core becomes a plain one that sells); the screen closes so the chat is visible
        sellGrid.lockedClick = slot -> {
            if (CardPickGrid.askWhyLocked(minecraft, slot)) onClose();
        };
        sellGrid.includeBinder = true; // Binder cards too
    }

    /** 2.0.0: true when the stall was opened from a village card shop keeper. */
    private static boolean isKeeper(int source) {
        var level = net.minecraft.client.Minecraft.getInstance().level;
        return level != null && level.getEntity(source) instanceof dev.tcgshop.entity.ShopkeeperEntity;
    }

    private int emeralds() {
        if (minecraft == null || minecraft.player == null) return 0;
        int n = 0;
        var inv = minecraft.player.getInventory();
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(net.minecraft.world.item.Items.EMERALD)) n += st.getCount();
            else if (st.is(net.minecraft.world.item.Items.EMERALD_BLOCK)) n += st.getCount() * 9;
        }
        return n;
    }

    private void tab(GuiGraphics ctx, int x, int y, int w, Component label, boolean sel, int mouseX, int mouseY, Runnable r) {
        Ui.chip(ctx, x, y, w, 15, label, sel, Ui.in(mouseX, mouseY, x, y, w, 15), Ui.GOLD, 0);
        tabs.add(new int[]{x, y, w, 15});
        tabActions.add(r);
        if (sel) tabSel = tabRow.size(); // 2.3.0
        tabRow.add(r);
    }

    private void renderSell(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY) {
        // emeralds -> CobbleDollars (Wholesaler's tip)
        int em = emeralds();
        long ep = dev.tcgshop.shop.CardSales.emeraldPrice();
        Ui.roundGradient(ctx, x, y, w, 30, 0xFF1E4D33, 0xFF12301F);
        ctx.renderItem(new ItemStack(net.minecraft.world.item.Items.EMERALD), x + 6, y + 7);
        ctx.drawString(font, Component.translatable("tcgshop.sell.emerald_rate", dev.tcgshop.pricing.PriceService.format(ep)).withStyle(ChatFormatting.BOLD), x + 28, y + 5, 0xFFB8F5C8, false);
        ctx.drawString(font, Component.translatable("tcgshop.sell.emerald_have", em, dev.tcgshop.pricing.PriceService.format(em * ep)), x + 28, y + 17, 0xFFE0F0E6, false);
        int bw = 92, bx = x + w - bw - 6;
        Ui.button(ctx, bx, y + 6, bw, 18, Component.translatable("tcgshop.sell.emerald_btn"), mouseX, mouseY, em > 0, 0xFF2E9C5A);
        if (em > 0) {
            tabs.add(new int[]{bx, y + 6, bw, 18});
            tabActions.add(() -> ClientPlatform.INSTANCE.send(
                    new dev.tcgshop.network.MarketPayloads.Sell(source, dev.tcgshop.network.MarketPayloads.SELL_EMERALDS, java.util.List.of())));
        }
        // cards at the Wholesaler's rate (EconomyConfig.wholesalerSellRate, 40% by default)
        int gy = y + 36, gh = h - 36 - 30;
        Component wHint = Component.translatable("tcgshop.sell.wholesaler_hint", Math.round(dev.tcgshop.shop.CardSales.WHOLESALER_RATE * 100));
        ctx.drawString(font, wHint, x + 2, gy, 0xFFE0C8A8, false);
        if (dev.tcgshop.shop.CoreResale.rate() > 0) { // 1.1: old shop cores, right-aligned (scaled down if the hint leaves no room)
            Component ch = Component.translatable("tcgshop.sell.core_short", Math.round(dev.tcgshop.shop.CoreResale.rate() * 100));
            int free = w - 8 - font.width(wHint), cwid = font.width(ch);
            float sc = cwid <= free ? 1f : Math.max(0.6f, free / (float) Math.max(1, cwid));
            if (cwid * sc <= free + 1) {
                var m = ctx.pose();
                m.pushPose();
                m.translate(x + w - 2 - cwid * sc, gy + (1 - sc) * 4, 0);
                m.scale(sc, sc, 1);
                ctx.drawString(font, ch, 0, 0, 0xFFFFD34D, false);
                m.popPose();
            }
        }
        if (sellGrid.isEmpty()) Ui.text(ctx, Component.translatable("tcgshop.sell.no_cards"), x, gy + gh / 2, w, 10, Ui.MUTED, false);
        ItemStack hov = sellGrid.render(ctx, x, gy + 12, w, gh - 12, mouseX, mouseY, 30);
        long total = minecraft != null && minecraft.player != null ? sellGrid.total(minecraft.player) : 0;
        int fy = y + h - 24;
        ctx.drawString(font, Component.translatable("tcgshop.sell.selected", sellGrid.sel.size(),
                dev.tcgshop.pricing.PriceService.format(total)).withStyle(ChatFormatting.BOLD), x + 2, fy + 6, Ui.GOLD, false);
        boolean can = !sellGrid.sel.isEmpty();
        Ui.button(ctx, x + w - 120, fy, 120, 20, Component.translatable("tcgshop.sell.sell_btn"), mouseX, mouseY, can, 0xFFB8701E);
        if (can) {
            tabs.add(new int[]{x + w - 120, fy, 120, 20});
            tabActions.add(() -> {
                ClientPlatform.INSTANCE.send(new dev.tcgshop.network.MarketPayloads.Sell(source,
                        dev.tcgshop.network.MarketPayloads.SELL_CARDS, new java.util.ArrayList<>(sellGrid.sel)));
                sellGrid.sel.clear();
            });
        }
        if (!hov.isEmpty()) {
            java.util.List<Component> tip = new java.util.ArrayList<>(java.util.List.of(hov.getHoverName(),
                    Component.translatable("tcgshop.sell.market", dev.tcgshop.pricing.PriceService.format(dev.tcgshop.shop.CardSales.unitValue(hov)))
                            .withStyle(ChatFormatting.GRAY)));
            if (dev.tcgshop.shop.CoreResale.isCore(hov)) { // 1.1
                String lockWhy = CardPickGrid.coreLockReason(hov);
                if (lockWhy != null) tip.add(Component.translatable(lockWhy).withStyle(ChatFormatting.RED));
                else {
                    tip.add(Component.translatable("tcgshop.sell.core_tip", Math.round(dev.tcgshop.shop.CoreResale.rate() * 100)).withStyle(ChatFormatting.YELLOW));
                    tip.add(Component.translatable("tcgshop.sell.you_get", dev.tcgshop.pricing.PriceService.format(dev.tcgshop.shop.CoreResale.unitPrice(hov)))
                            .withStyle(ChatFormatting.GOLD));
                }
            }
            ctx.renderComponentTooltip(font, tip, mouseX, mouseY);
        }
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 460);
        search = new EditBox(font, (width - w) / 2 + w - 130, 26, 124, 14, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setResponder(s -> panel.filter = s);
        addWidget(search);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        // 1.0: purchase notices (bought / not enough money / locked) on their own opaque layer; under one, the stall ignores the mouse
        boolean overNotice = dev.tcgshop.client.phone.PhoneNotices.contains(mouseX, mouseY);
        renderStall(ctx, overNotice ? -9999 : mouseX, overNotice ? -9999 : mouseY, delta);
        int w = Math.min(width - 20, 460), h = height - 20, x = (width - w) / 2, y = 10, nw = Math.min(w - 24, 260);
        ctx.enableScissor(x + 6, y + 36, x + w - 6, y + h - 6);
        dev.tcgshop.client.phone.PhoneNotices.render(ctx, (width - nw) / 2, y + 40, nw, mouseX, mouseY);
        ctx.disableScissor();
    }

    private void headline(GuiGraphics ctx, Component c, int x, int y, int w, int color, boolean shadow) {
        float s = Math.max(0.6f, Math.min(1f, w / (float) Math.max(1, font.width(c))));
        var m = ctx.pose();
        m.pushPose();
        m.translate(x, y + (1 - s) * 4, 0);
        m.scale(s, s, 1);
        ctx.drawString(font, font.width(c) * s <= w + 1 ? c : Component.literal(Ui.ellipsis(c.getString(), Math.round(w / s))), 0, 0, color, shadow);
        m.popPose();
    }

    private void renderStall(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xB0101018, 0xD0050508);
        int w = Math.min(width - 20, 460), h = height - 20, x = (width - w) / 2, y = 10;
        Ui.leather(ctx, x, y, w, h, 0xFF5B3A1E, 0xFF331F0E);
        tabs.clear();
        tabActions.clear();
        tabRow.clear();
        int n = keeper ? 1 : 2; // 2.0.0: Buy [+ Sell]
        // 2.4.0: next to the search box; the title and the subtitle shrink into what is left
        int tw0 = w < 440 ? 52 : 60, tx0 = x + w - 134 - (tw0 * n + 4 * (n - 1)), tx = tx0;
        headline(ctx, title.copy().withStyle(ChatFormatting.BOLD), x + 10, y + 8, tx0 - x - 16, Ui.GOLD, true);
        headline(ctx, Component.translatable("tcgshop.wholesaler.subtitle"), x + 10, y + 20, tx0 - x - 16, 0xFFE0C8A8, false);
        tab(ctx, tx, y + 9, tw0, Component.translatable("tcgshop.sell.tab_buy"), !selling, mouseX, mouseY, () -> selling = false);
        tx += tw0 + 4;
        if (!keeper) { // 2.0.0: the shopkeeper does not buy cards
            tab(ctx, tx, y + 9, tw0, Component.translatable("tcgshop.sell.tab_sell"), selling, mouseX, mouseY, () -> {
                selling = true;
                sellGrid.restartAppear();
            });
        }
        ctx.fill(x + 6, y + 36, x + w - 6, y + h - 6, 0xFF1A1D2A);
        if (selling) {
            renderSell(ctx, x + 10, y + 40, w - 20, h - 50, mouseX, mouseY);
            return;
        }
        search.render(ctx, mouseX, mouseY, delta);
        dev.tcgshop.client.gamepad.Hotspots.add(ctx, search.getX(), search.getY(), search.getWidth(), search.getHeight()); // 2.3.0: controller
        panel.beginFrame();
        int fh = panel.renderFilters(ctx, x + 10, y + 40, w - 20, mouseX, mouseY);
        // 1.0: discounted products (store sale event) above the catalog; nothing is reserved when there is no sale
        fh += dev.tcgshop.client.phone.DiscountTag.strip(ctx, x + 10, y + 42 + fh, w - 20, goods, prices, mouseX, mouseY);
        panel.render(ctx, x + 10, y + 42 + fh, w - 20, h - 52 - fh, mouseX, mouseY, System.nanoTime() / 1e9);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (dev.tcgshop.client.phone.PhoneNotices.click(mouseX, mouseY)) return true; // 1.0: the notice swallows the click
        for (int i = tabs.size() - 1; i >= 0; i--) {
            int[] r = tabs.get(i);
            if (Ui.in(mouseX, mouseY, r[0], r[1], r[2], r[3])) { tabActions.get(i).run(); return true; }
        }
        if (selling) return sellGrid.click(mouseX, mouseY) || super.mouseClicked(mouseX, mouseY, button);
        if (search.mouseClicked(mouseX, mouseY, button)) { setFocused(search); return true; }
        search.setFocused(false);
        return panel.click(mouseX, mouseY) || super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (dev.tcgshop.client.phone.PhoneNotices.contains(mouseX, mouseY)) return true;
        if (selling) { sellGrid.scroll(v); return true; }
        panel.scroll(v);
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return search.isFocused() && search.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        // 2.3.0: controller LB / RB (Page Up / Down) switch between the Buy / Sell tabs
        if ((keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) && tabRow.size() > 1) {
            int n = tabRow.size(), next = Math.floorMod(tabSel + (keyCode == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1), n);
            search.setFocused(false);
            tabRow.get(next).run();
            return true;
        }
        if (search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) return search.keyPressed(keyCode, scanCode, modifiers) || true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (button == 0 && selling && sellGrid.drag(mouseX, mouseY)) return true;
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        sellGrid.release();
        return super.mouseReleased(mouseX, mouseY, button);
    }
}
