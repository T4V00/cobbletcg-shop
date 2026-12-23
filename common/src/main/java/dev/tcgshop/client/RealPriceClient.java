package dev.tcgshop.client;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.client.binder.CardZoom;
import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.pricing.RealPrice;
import dev.tcgshop.shop.sealed.SealedKind;
import dev.tcgshop.shop.sealed.SealedProducts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * 2.1.1: client side of the option "Show real-world price (USD)" (ClientSettings.showRealPrice, off by default; mod
 * options and the phone's Settings): one extra line "Real market: $12.34 (TCGplayer market)" in card, pack, booster box
 * and sealed product tooltips, in the Personal Binder hover and in the CardZoom view (extension, order 150), next to the
 * in-game CobbleDollar price. The figures come from {@link RealPrice} over the price tables the server synced on join.
 * <p>No per-frame allocation on a hit: the line is cached per item (one slot for the plain copy, one for the last
 * variant / graded copy), per booster box set and per sealed (kind, set); all caches drop on a new price revision or a
 * language change.
 */
public final class RealPriceClient {
    private static boolean done;

    private RealPriceClient() {}

    /** 2.1.1: client init (BinderUiClient.init): the sealed tooltip line and the CardZoom extension. Cards: TcgShopClient's tooltip. */
    public static void init() {
        if (done) return;
        done = true;
        ClientEvents.TOOLTIP.register((stack, ctx, flag, lines) -> {
            if (CardInfo.isCard(stack)) return; // cards: TcgShopClient's card tooltip calls tooltip() after its price line
            tooltip(stack, lines);
        });
        CardZoom.addExtension("tcgshop:real_price", 150, new ZoomExt());
    }

    public static boolean enabled() {
        return ClientSettings.INSTANCE.showRealPrice;
    }

    /** 2.1.1: appends the real-price line when the option is on and the stack has one (cards, packs, boxes, sealed). */
    public static void tooltip(ItemStack stack, List<Component> lines) {
        if (!enabled()) return;
        Line l = line(stack);
        if (l != null) lines.add(l.component);
    }

    /** 2.1.1: the cached line as a FormattedCharSequence (custom tooltips such as the Personal Binder), or null. */
    @Nullable
    public static FormattedCharSequence sequence(ItemStack stack) {
        if (!enabled()) return null;
        Line l = line(stack);
        return l == null ? null : l.sequence;
    }

    // ------------------------------------------------------------------ cache

    /** A built line: the tooltip component and its visual order text (built once). */
    private record Line(Component component, FormattedCharSequence sequence) {}

    /** Per item: the plain copy (standard print, ungraded) and the last special copy (key = variant * 128 + grade). */
    private static final class Cell {
        Line plain;
        int specialKey = Integer.MIN_VALUE;
        Line special;
    }

    private static final Map<Item, Cell> ITEMS = new IdentityHashMap<>();
    private static final Map<String, Line> BOXES = new HashMap<>();
    private static final Map<SealedKind, Map<String, Line>> SEALED = new EnumMap<>(SealedKind.class);
    private static int rev = Integer.MIN_VALUE;
    private static String lang = "";

    private static void validate() {
        int r = PriceService.revision();
        String l = Minecraft.getInstance().getLanguageManager().getSelected();
        if (r == rev && l.equals(lang)) return;
        rev = r;
        lang = l;
        ITEMS.clear();
        BOXES.clear();
        SEALED.clear();
    }

    @Nullable
    private static Line line(ItemStack st) {
        if (st == null || st.isEmpty()) return null;
        validate();
        if (st.is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM)) {
            String set = st.getOrDefault(dev.tcgshop.shop.TcgBlocks.BOX_SET, "mew151");
            Line l = BOXES.get(set);
            if (l == null) {
                l = build(RealPrice.box(set));
                BOXES.put(set, l);
            }
            return l;
        }
        if (SealedProducts.is(st)) {
            SealedKind k = SealedProducts.kind(st);
            String set = SealedProducts.set(st);
            if (k == null || set == null) return null;
            Map<String, Line> m = SEALED.computeIfAbsent(k, x -> new HashMap<>());
            Line l = m.get(set);
            if (l == null) {
                l = build(RealPrice.sealed(set, k));
                m.put(set, l);
            }
            return l;
        }
        boolean card = CardInfo.isCard(st);
        if (!card && !CardInfo.isPack(st)) return null;
        Cell c = ITEMS.get(st.getItem());
        if (c == null) {
            c = new Cell();
            ITEMS.put(st.getItem(), c);
        }
        int key = 0;
        if (card) {
            int g = dev.tcgshop.grading.Grading.grade(st);
            PrintVariant v = PrintVariant.of(st);
            key = (v == PrintVariant.STANDARD ? 0 : v.ordinal() + 1) * 128 + Math.max(0, Math.min(127, g));
        }
        if (key == 0) {
            if (c.plain == null) c.plain = build(RealPrice.of(st));
            return c.plain;
        }
        if (c.specialKey != key || c.special == null) {
            c.special = build(RealPrice.of(st));
            c.specialKey = key;
        }
        return c.special;
    }

    @Nullable
    private static Line build(@Nullable RealPrice.Info info) {
        if (info == null) return null;
        Component comp = Component.translatable("tcgshop.real_price.line",
                        Component.literal(RealPrice.formatUsd(info.usd())).withStyle(ChatFormatting.GREEN),
                        Component.translatable("tcgshop.real_price.src." + info.source().key))
                .withStyle(ChatFormatting.GRAY);
        return new Line(comp, comp.getVisualOrderText());
    }

    // ------------------------------------------------------------------ CardZoom

    /** 2.1.1: CardZoom box with the real price (left) and today's in-game price (right). Strings cached per card / copy. */
    private static final class ZoomExt implements CardZoom.Extension {
        private static final int H = 14;
        private String key;
        private CardZoom.Context ctx;
        private int rev2 = Integer.MIN_VALUE;
        private long day = Long.MIN_VALUE;
        private String lang2 = "";
        private FormattedCharSequence left;
        private String right;

        private void ensure(Catalog.Card card, CardZoom.Context context) {
            int r = PriceService.revision();
            long d = PriceService.marketDay();
            String l = Minecraft.getInstance().getLanguageManager().getSelected();
            if (card.key().equals(key) && context == ctx && r == rev2 && d == day && l.equals(lang2)) return;
            key = card.key();
            ctx = context;
            rev2 = r;
            day = d;
            lang2 = l;
            ItemStack face = copy(context);
            if (face == null) face = card.stack();
            Line line = line(face);
            left = line == null ? null : line.sequence;
            right = PriceService.format(PriceService.priceCd(face));
        }

        @Nullable
        private static ItemStack copy(CardZoom.Context c) {
            CompoundTag extra = c.extra();
            Minecraft mc = Minecraft.getInstance();
            if (extra == null || !extra.contains("st") || mc.level == null) return null;
            try {
                ItemStack st = ItemStack.parseOptional(mc.level.registryAccess(), extra.getCompound("st"));
                return st.isEmpty() ? null : st;
            } catch (Exception e) {
                return null;
            }
        }

        @Override
        public int height(Catalog.Card card, boolean owned, CardZoom.Context context, int width) {
            if (!enabled()) return 0;
            ensure(card, context);
            if (left == null) return 0;
            var font = Ui.font();
            return font.width(left) + font.width(right) + 14 > width ? H + 10 : H; // too narrow: in-game price on a 2nd row
        }

        @Override
        public void render(GuiGraphics g, Catalog.Card card, boolean owned, CardZoom.Context context, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
            if (!enabled()) return;
            ensure(card, context);
            if (left == null) return;
            var font = Ui.font();
            boolean two = font.width(left) + font.width(right) + 14 > w;
            Ui.round(g, x, y, w, two ? H + 10 : H, 0xCC12141F);
            g.drawString(font, left, x + 5, y + 3, 0xFFAAAAAA, false);
            g.drawString(font, right, x + w - 5 - font.width(right), two ? y + 13 : y + 3, 0xFFFFD34D, false);
        }
    }
}
