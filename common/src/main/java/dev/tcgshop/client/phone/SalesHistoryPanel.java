package dev.tcgshop.client.phone;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.pricing.PriceService;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3.5 (F4) phone Shop app «History» tab: the shop's sales and buys (dev.tcgshop.shop.SalesHistory on the server).
 * Filters (all / sales / buys and today / 7 days / all time, in-game days), totals of the filtered lines (revenue, count,
 * average, best sale; spent and net for buys), and the list one page at a time, newest first. The page is only asked for
 * while this tab is shown (on entering, when a filter or the page changes, and every 10 s while open).
 */
public final class SalesHistoryPanel {
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final int GOOD = 0xFF6BE07B, BAD = 0xFFFF6B6B;
    private static final int ROW = 22;
    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm"), DM = DateTimeFormatter.ofPattern("dd/MM HH:mm");

    /** Last page received from the server (null = none yet). */
    @Nullable private static CompoundTag data;

    private UUID zone;
    private String kind = "all", period = "all";
    private int page;
    private double scroll;
    private long lastRequest, lastFrame;
    private final Map<String, ItemStack> icons = new HashMap<>();

    /** PhoneAppsClient: a page arrived (k = "sales_history"). */
    public static void accept(CompoundTag d) {
        data = d;
    }

    public void scroll(double v) {
        scroll -= v * ROW;
    }

    private void request() {
        if (zone == null) return;
        lastRequest = System.currentTimeMillis();
        CompoundTag d = new CompoundTag();
        d.putString("a", "sales_history");
        d.putUUID("zone", zone);
        d.putString("kind", kind);
        d.putString("period", period);
        d.putInt("page", page);
        PhoneClient.send(d);
    }

    /** Does the page we have answer the current zone and filters? */
    private boolean current() {
        return data != null && zone != null && data.hasUUID("zone") && zone.equals(data.getUUID("zone")) && kind.equals(data.getString("kind"))
                && period.equals(data.getString("period")) && page == data.getInt("page");
    }

    private void set(String k, String p, int pg) {
        if (k.equals(kind) && p.equals(period) && pg == page) return;
        kind = k;
        period = p;
        page = Math.max(0, pg);
        scroll = 0;
        request();
    }

    public void render(GuiGraphics ctx, UUID zoneId, int x, int y, int w, int h, int mouseX, int mouseY, UpgradesPanel.Sink sink,
                       java.util.function.Consumer<List<FormattedCharSequence>> tooltip) {
        Font font = Minecraft.getInstance().font;
        // the server clamps an out-of-range page (the filtered list shrank: a new in-game day, a lowered salesHistoryMax):
        // take its page, or current() never matches again (fast re-requests, the waiting dot stays on)
        if (data != null && zone != null && zoneId.equals(zone) && data.hasUUID("zone") && zone.equals(data.getUUID("zone"))
                && kind.equals(data.getString("kind")) && period.equals(data.getString("period")) && page >= data.getInt("pages"))
            page = data.getInt("page");
        if (!zoneId.equals(zone)) { // entered the tab or switched shop: page 1 of the same filters
            zone = zoneId;
            page = 0;
            scroll = 0;
            request();
        } else if (System.currentTimeMillis() - lastFrame > 1000 // came back to the tab: fresh page at once
                || System.currentTimeMillis() - lastRequest > (current() ? 10_000 : 1_500)) request(); // live while open; retry a lost answer
        lastFrame = System.currentTimeMillis();
        boolean fresh = current();
        // ---------------------------------------------------------------- filters
        int cx = x;
        String[] kinds = {"all", "sales", "buys"}, periods = {"today", "week", "all"};
        for (String k : kinds) cx = chip(ctx, sink, cx, y, Component.translatable("tcgshop.history.f." + k), k.equals(kind), mouseX, mouseY, 0xFF2F6FB0,
                () -> set(k, period, 0)) + 3;
        cx += 6;
        for (String p : periods) cx = chip(ctx, sink, cx, y, Component.translatable("tcgshop.history.p." + p), p.equals(period), mouseX, mouseY, 0xFF2E8A8A,
                () -> set(kind, p, 0)) + 3;
        Component rf = Component.translatable("tcgshop.history.refresh");
        int rw = font.width(rf) + 12;
        if (x + w - rw > cx + 4) {
            Ui.button(ctx, x + w - rw, y, rw, 14, rf, mouseX, mouseY, true, 0xFF4A5070);
            sink.add(x + w - rw, y, rw, 14, this::request);
        }
        int ty = y + 19;
        if (data == null || !data.hasUUID("zone") || !zoneId.equals(data.getUUID("zone"))) {
            Ui.text(ctx, Component.translatable("tcgshop.history.loading"), x, ty + (h - 19) / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        CompoundTag d = data;
        // ---------------------------------------------------------------- totals
        int gap = 5, tw = (w - gap * 3) / 4, th = 30;
        long revenue = d.getLong("revenue"), spent = d.getLong("spent");
        String best = d.contains("best") ? PriceService.format(d.getCompound("best").getLong("p")) : "—";
        Object[][] tiles = switch (d.getString("kind")) {
            case "buys" -> new Object[][]{
                    {"tcgshop.history.t.spent", PriceService.format(spent), BAD},
                    {"tcgshop.history.t.buys", String.valueOf(d.getInt("buys")), 0xFFFFFFFF},
                    {"tcgshop.history.t.avg_buy", d.getInt("buys") == 0 ? "—" : PriceService.format(d.getLong("avgBuy")), 0xFFFF9F6B},
                    {"tcgshop.history.t.net", PriceService.format(-spent), BAD}};
            case "sales" -> new Object[][]{
                    {"tcgshop.history.t.revenue", PriceService.format(revenue), GOOD},
                    {"tcgshop.history.t.sales", String.valueOf(d.getInt("sales")), 0xFFFFFFFF},
                    {"tcgshop.history.t.avg", d.getInt("sales") == 0 ? "—" : PriceService.format(d.getLong("avg")), 0xFF6BC5FF},
                    {"tcgshop.history.t.best", best, Ui.GOLD}};
            default -> new Object[][]{
                    {"tcgshop.history.t.revenue", PriceService.format(revenue), GOOD},
                    {"tcgshop.history.t.spent", PriceService.format(spent), BAD},
                    {"tcgshop.history.t.net", PriceService.format(revenue - spent), revenue - spent >= 0 ? GOOD : BAD},
                    {"tcgshop.history.t.best", best, Ui.GOLD}};
        };
        for (int i = 0; i < tiles.length; i++) {
            int tx = x + i * (tw + gap);
            tile(ctx, font, tx, ty, tw, th, Component.translatable((String) tiles[i][0]), (String) tiles[i][1], (int) tiles[i][2]);
            if ("tcgshop.history.t.best".equals(tiles[i][0]) && d.contains("best")) // 2.3.0: controller hotspot (tooltip target)
                dev.tcgshop.client.gamepad.Hotspots.add(ctx, tx, ty, tw, th);
            if ("tcgshop.history.t.best".equals(tiles[i][0]) && d.contains("best") && Ui.in(mouseX, mouseY, tx, ty, tw, th)) {
                CompoundTag b = d.getCompound("best");
                tooltip.accept(details(font, b, d.getLong("day")));
            }
        }
        int sy = ty + th + 4;
        Component sum = Component.translatable("tcgshop.history.summary", d.getInt("sales"), d.getInt("buys"),
                d.getInt("sales") == 0 ? "—" : PriceService.format(d.getLong("avg")));
        ctx.drawString(font, Ui.ellipsis(sum.getString(), w - 4), x + 2, sy, 0xFFB8BED6, false);
        dev.tcgshop.client.gamepad.Hotspots.add(ctx, x, sy - 1, w, 10); // 2.3.0: controller hotspot (tooltip target)
        if (Ui.in(mouseX, mouseY, x, sy - 1, w, 10))
            tooltip.accept(font.split(Component.translatable("tcgshop.history.kept", d.getInt("max"), d.getInt("stored")), 220));
        // ---------------------------------------------------------------- list
        int ly = sy + 12, pagerH = d.getInt("pages") > 1 ? 18 : 0, lh = y + h - ly - pagerH;
        Ui.roundedGradient(ctx, x, ly, w, lh, 6, SURF2, SURF);
        Ui.roundedOutline(ctx, x, ly, w, lh, 6, LINE);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        if (l.isEmpty()) {
            Component msg = Component.translatable(d.getInt("stored") == 0 ? "tcgshop.history.empty" : "tcgshop.history.empty_filter");
            int my = ly + Math.max(6, lh / 2 - 10);
            for (FormattedCharSequence line : font.split(msg, w - 24)) {
                ctx.drawString(font, line, x + (w - font.width(line)) / 2, my, Ui.MUTED, false);
                my += 10;
            }
        } else {
            int content = l.size() * ROW, maxScroll = Math.max(0, content - (lh - 4));
            scroll = Math.max(0, Math.min(maxScroll, scroll));
            ctx.enableScissor(x + 1, ly + 1, x + w - 1, ly + lh - 1);
            int ry = ly + 2 - (int) Math.round(scroll);
            for (int i = 0; i < l.size(); i++, ry += ROW) {
                if (ry + ROW < ly || ry > ly + lh) continue;
                CompoundTag e = l.getCompound(i);
                boolean hover = Ui.in(mouseX, mouseY, x + 2, Math.max(ry, ly), w - 4, Math.min(ry + ROW, ly + lh) - Math.max(ry, ly));
                row(ctx, font, rowText(d, l, i, font), e, x + 2, ry, w - 4 - (maxScroll > 0 ? 4 : 0), hover);
                if (hover) tooltip.accept(details(font, e, d.getLong("day")));
                if (ry >= ly && ry + ROW <= ly + lh) dev.tcgshop.client.gamepad.Hotspots.add(ctx, x + 2, ry, w - 4, ROW); // 2.3.0: controller (tooltip)
            }
            ctx.disableScissor();
            if (maxScroll > 0) { // scrollbar
                int bh = Math.max(12, (lh - 4) * (lh - 4) / content), by = ly + 2 + (int) ((lh - 4 - bh) * (scroll / maxScroll));
                Ui.rounded(ctx, x + w - 5, by, 3, bh, 1, 0x88FFFFFF);
            }
        }
        if (!fresh) Ui.rounded(ctx, x + w - 10, ly + 4, 5, 5, 2, 0xFFFFD34D); // waiting for the new page
        // ---------------------------------------------------------------- pager
        if (pagerH > 0) {
            int pages = d.getInt("pages"), pg = d.getInt("page"), py = y + h - 15, bw = Math.min(80, (w - 100) / 2);
            Ui.button(ctx, x, py, bw, 14, Component.translatable("tcgshop.history.prev"), mouseX, mouseY, pg > 0, 0xFF4A5070);
            if (pg > 0) sink.add(x, py, bw, 14, () -> set(kind, period, pg - 1));
            Ui.button(ctx, x + w - bw, py, bw, 14, Component.translatable("tcgshop.history.next"), mouseX, mouseY, pg < pages - 1, 0xFF4A5070);
            if (pg < pages - 1) sink.add(x + w - bw, py, bw, 14, () -> set(kind, period, pg + 1));
            Ui.text(ctx, Component.translatable("tcgshop.history.page", pg + 1, pages), x + bw, py, w - bw * 2, 14, 0xFFDDE3F0, false);
        }
    }

    private static int chip(GuiGraphics ctx, UpgradesPanel.Sink sink, int x, int y, Component label, boolean sel, int mouseX, int mouseY, int accent,
                            Runnable pick) {
        int w = Minecraft.getInstance().font.width(label) + 12;
        boolean hover = Ui.in(mouseX, mouseY, x, y, w, 14);
        Ui.rounded(ctx, x, y, w, 14, 6, sel ? accent : hover ? 0x44FFFFFF : 0x2AFFFFFF);
        if (sel) Ui.roundedOutline(ctx, x, y, w, 14, 6, Ui.brighten(accent, 60));
        Ui.text(ctx, label, x, y, w, 14, sel ? 0xFFFFFFFF : 0xFFC8CCDA, sel);
        if (!sel) sink.add(x, y, w, 14, pick);
        return x + w;
    }

    private static void tile(GuiGraphics ctx, Font font, int x, int y, int w, int h, Component label, String value, int color) {
        Ui.roundedGradient(ctx, x, y, w, h, 6, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 6, LINE);
        Ui.rounded(ctx, x + 2, y + 4, 2, h - 8, 1, color);
        ctx.drawString(font, Ui.ellipsis(label.getString(), w - 12), x + 7, y + 4, 0xFF9A9FB8, false);
        var m = ctx.pose();
        m.pushPose();
        m.translate(x + 7, y + 16, 0);
        float s = Math.min(1.15f, (w - 12f) / Math.max(1, font.width(value)));
        m.scale(s, s, 1);
        ctx.drawString(font, Component.literal(value).withStyle(ChatFormatting.BOLD), 0, 0, color, true);
        m.popPose();
    }

    /**
     * 1.4.0 (O, A1-15): what a row shows, built once per received page (the data tag's identity) and language / fonts:
     * the item line was built three times per row per frame, and the date, people and price formatted every frame. The
     * «when» texts depend on today's date too: the cache is dropped when the local date changes (checked once a second).
     */
    private record RowText(ItemStack icon, String price, int pw, String when, int ww, String item, int itemW, String people, Component tag, int tagW) {}

    private CompoundTag textData;
    private RowText[] texts = new RowText[0];
    private int textGen;
    private String textSuffix;
    private LocalDate textDate;
    private long textDateCheck;

    private RowText rowText(CompoundTag d, ListTag l, int i, Font font) {
        int gen = dev.tcgshop.client.render.RenderCaches.gen();
        String suffix = dev.tcgshop.TcgShopConfig.INSTANCE.currencySuffix;
        long nowMs = System.currentTimeMillis();
        if (nowMs - textDateCheck >= 1000 || nowMs < textDateCheck) {
            textDateCheck = nowMs;
            LocalDate today = LocalDate.now();
            if (!today.equals(textDate)) {
                textDate = today;
                textData = null;
            }
        }
        if (d != textData || gen != textGen || !java.util.Objects.equals(suffix, textSuffix) || texts.length != l.size()) {
            textData = d;
            textGen = gen;
            textSuffix = suffix;
            texts = new RowText[l.size()];
        }
        RowText r = texts[i];
        if (r == null) {
            CompoundTag e = l.getCompound(i);
            boolean buy = e.getByte("k") == 1;
            ItemStack icon = icon(e.getString("i"));
            String price = (buy ? "- " : "+ ") + PriceService.format(e.getLong("p"));
            String when = when(e, d.getLong("day"), d.getLong("now"));
            Component line = itemLine(e, icon);
            String people = party(e).getString() + " · " + clerk(e).getString();
            Component tag = Component.translatable(buy ? "tcgshop.history.buy_tag" : "tcgshop.history.sale_tag");
            texts[i] = r = new RowText(icon, price, font.width(price), when, font.width(when), line.getString(), font.width(line), people, tag, font.width(tag));
        }
        return r;
    }

    private void row(GuiGraphics ctx, Font font, RowText rt, CompoundTag e, int x, int y, int w, boolean hover) {
        boolean buy = e.getByte("k") == 1;
        if (hover) Ui.rounded(ctx, x, y, w, ROW - 1, 4, 0x22FFFFFF);
        ItemStack icon = rt.icon();
        ctx.renderItem(icon, x + 2, y + 3);
        // right side: price and when
        String price = rt.price();
        int pw = rt.pw();
        ctx.drawString(font, price, x + w - pw - 3, y + 2, buy ? BAD : GOOD, false);
        String when = rt.when();
        int ww = rt.ww();
        ctx.drawString(font, when, x + w - ww - 3, y + 12, 0xFF7E849C, false);
        int textW = w - 24 - Math.max(pw, ww) - 8;
        // left: item (grade, quantity) and the people
        ctx.drawString(font, Ui.ellipsis(rt.item(), textW), x + 22, y + 2, 0xFFF2EEE6, false);
        ctx.drawString(font, Ui.ellipsis(rt.people(), textW), x + 22, y + 12, 0xFF9A9FB8, false);
        Component tag = rt.tag();
        int tagW = rt.tagW();
        if (textW - rt.itemW() > tagW + 10) { // a small SALE / BUY tag right after the item name when it fits
            int tx = x + 22 + rt.itemW() + 5;
            Ui.rounded(ctx, tx - 2, y + 1, tagW + 4, 10, 3, buy ? 0x55702020 : 0x55206030);
            ctx.drawString(font, tag, tx, y + 2, buy ? 0xFFFFA0A0 : 0xFFA0F0B0, false);
        }
    }

    private ItemStack icon(String id) {
        return icons.computeIfAbsent(id, k -> {
            ResourceLocation rl = ResourceLocation.tryParse(k);
            var item = rl == null ? null : BuiltInRegistries.ITEM.getOptional(rl).orElse(null);
            return item == null ? new ItemStack(Items.PAPER) : new ItemStack(item);
        });
    }

    private static Component itemLine(CompoundTag e, ItemStack icon) {
        var c = Component.empty().append(icon.getHoverName());
        if (e.getInt("g") > 0) c.append(" · ").append(Component.translatable("tcgshop.history.grade", e.getInt("g")));
        int q = e.contains("q") ? e.getInt("q") : 1;
        if (q > 1) c.append(" ×" + q);
        return c;
    }

    private static Component party(CompoundTag e) {
        boolean buy = e.getByte("k") == 1;
        String b = e.getString("b");
        Component who = !b.isEmpty() ? Component.literal(b)
                : Component.translatable(buy && "supplier".equals(e.getString("v")) ? "tcgshop.history.supplier" : "tcgshop.history.customer");
        return Component.translatable(buy ? "tcgshop.history.seller" : "tcgshop.history.buyer", who);
    }

    private static Component clerk(CompoundTag e) {
        String k = e.getString("ck");
        if (k.isEmpty()) k = "shop";
        return Component.literal(Component.translatable("tcgshop.history.clerk." + k, e.getString("cn")).getString().trim());
    }

    private static String when(CompoundTag e, long today, long now) {
        ZonedDateTime t = Instant.ofEpochMilli(e.getLong("t")).atZone(ZoneId.systemDefault());
        boolean sameDate = t.toLocalDate().equals(LocalDate.now());
        String real = sameDate ? HM.format(t) : DM.format(t);
        return Component.translatable("tcgshop.history.when", e.getLong("d") + 1, real).getString();
    }

    private List<FormattedCharSequence> details(Font font, CompoundTag e, long today) {
        boolean buy = e.getByte("k") == 1;
        List<FormattedCharSequence> tip = new ArrayList<>();
        ItemStack icon = icon(e.getString("i"));
        tip.add(itemLine(e, icon).copy().withStyle(ChatFormatting.BOLD).getVisualOrderText());
        tip.add(Component.translatable("tcgshop.history.price", PriceService.format(e.getLong("p"))).withStyle(buy ? ChatFormatting.RED : ChatFormatting.GREEN)
                .getVisualOrderText());
        tip.add(party(e).copy().withStyle(ChatFormatting.GRAY).getVisualOrderText());
        tip.add(Component.translatable(buy ? "tcgshop.history.bought_by" : "tcgshop.history.rung", clerk(e)).withStyle(ChatFormatting.GRAY).getVisualOrderText());
        String v = e.getString("v");
        if (!v.isEmpty()) tip.add(Component.translatable("tcgshop.history.via." + v).withStyle(ChatFormatting.DARK_AQUA).getVisualOrderText());
        ZonedDateTime t = Instant.ofEpochMilli(e.getLong("t")).atZone(ZoneId.systemDefault());
        tip.add(Component.translatable("tcgshop.history.when", e.getLong("d") + 1, DM.format(t)).withStyle(ChatFormatting.DARK_GRAY).getVisualOrderText());
        return tip;
    }
}
