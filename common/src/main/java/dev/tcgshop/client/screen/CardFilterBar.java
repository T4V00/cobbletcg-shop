package dev.tcgshop.client.screen;

import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.PrintVariant;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.ClientSettings;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.trade.CardFilter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Supplier;
import java.util.function.ToLongFunction;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * 1.2: the filter bar of the card pickers in the trade screens: a search box, the sort chip (click = next, right-click =
 * previous) and «Filters (n)», which opens a panel with owned / missing, duplicates, graded / ungraded and grade range,
 * rarity, set, type, print variant and a price range. The logic is {@link CardFilter} (pure); this class only draws it,
 * turns cards into {@link CardFilter.Facts} ({@link #facts}) and remembers the state per screen key in
 * ClientSettings.cardFilters.
 */
public final class CardFilterBar {
    private record Area(int x, int y, int w, int h, Runnable left, Runnable right) {}

    public final String key;
    public final CardFilter filter;
    /** Called after every change (the screen drops a selection that is no longer shown, restarts the grid animation). */
    public Runnable onChange = () -> {};
    /** The cards the set / variant cycles offer (before filtering). */
    public Supplier<List<ItemStack>> context = List::of;
    private final List<Area> areas = new ArrayList<>(), panelAreas = new ArrayList<>();
    private EditBox search, minBox, maxBox;
    private boolean open;
    private int px, py, pw, ph;

    public CardFilterBar(String key) {
        this.key = key;
        String saved = ClientSettings.INSTANCE.cardFilters == null ? null : ClientSettings.INSTANCE.cardFilters.get(key);
        this.filter = CardFilter.decode(saved);
    }

    private static Font font() { return Minecraft.getInstance().font; }

    private void ensure() {
        if (search != null) return;
        search = new EditBox(font(), 0, 0, 80, 10, Component.translatable("tcgshop.tfilter.search"));
        search.setMaxLength(48);
        search.setBordered(false);
        search.setHint(Component.translatable("tcgshop.tfilter.search_hint").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(filter.query);
        search.setResponder(v -> { if (!v.equals(filter.query)) { filter.query = v; changed(); } });
        minBox = number(filter.priceMin, v -> filter.priceMin = v);
        maxBox = number(filter.priceMax, v -> filter.priceMax = v);
    }

    private EditBox number(long value, java.util.function.LongConsumer set) {
        EditBox b = new EditBox(font(), 0, 0, 50, 10, Component.literal(""));
        b.setMaxLength(12);
        b.setBordered(false);
        b.setFilter(s -> s.chars().allMatch(Character::isDigit));
        b.setHint(Component.literal("-").withStyle(ChatFormatting.DARK_GRAY));
        if (value >= 0) b.setValue(Long.toString(value));
        b.setResponder(v -> {
            long n;
            try { n = v.isEmpty() ? -1 : Long.parseLong(v); } catch (NumberFormatException e) { n = -1; }
            set.accept(n);
            changed();
        });
        return b;
    }

    private void changed() {
        if (ClientSettings.INSTANCE.cardFilters == null) ClientSettings.INSTANCE.cardFilters = new java.util.LinkedHashMap<>();
        ClientSettings.INSTANCE.cardFilters.put(key, filter.encode());
        onChange.run();
    }

    /** Saves the state to disk (the screen calls it when it closes). */
    public void save() {
        changed();
        ClientSettings.save();
    }

    public boolean isOpen() { return open; }

    public boolean typing() {
        return search != null && (search.isFocused() || minBox.isFocused() || maxBox.isFocused());
    }

    // ------------------------------------------------------------------ facts

    /** A card as the filter sees it: price from the screen, owned copies from Group A's badge, kind from the League data or the name. */
    public static CardFilter.Facts facts(ItemStack st, long price, int order) {
        if (!CardInfo.isCard(st)) return null;
        CardFilter.Facts base = baseFacts(st);
        return new CardFilter.Facts(base.name(), base.search(), base.setId(), base.setName(), base.rarityRank(), base.family(), base.kind(), price,
                OwnedBadge.owned(st), base.grade(), base.variant(), base.year(), base.number(), order, base.rarity());
    }

    /**
     * 1.2 (X1): the price / owned / order independent part of a card's facts, per stack instance (inventory stacks, the
     * Binder's shared view stacks, a stock list). Building them resolves the hover name and three translations, so doing it
     * for every card on every recompute was the main cost of the filter. Weak keys: stacks that are gone drop out. Cleared
     * when the selected language changes (names and search text are translated).
     */
    private static final java.util.Map<ItemStack, CardFilter.Facts> FACTS = new java.util.WeakHashMap<>();
    private static String factsLang = "";

    private static CardFilter.Facts baseFacts(ItemStack st) {
        String lang = Minecraft.getInstance().getLanguageManager().getSelected();
        if (!lang.equals(factsLang)) { FACTS.clear(); factsLang = lang; }
        CardFilter.Facts f = FACTS.get(st); // ItemStack has identity equals / hashCode
        if (f != null) return f;
        var id = CardInfo.id(st);
        String setId = CardInfo.setId(id);
        CardCatalog.SetInfo si = CardCatalog.set(setId);
        String setName = si != null ? si.name() : setId;
        Rarity r = Rarity.of(st);
        PrintVariant v = PrintVariant.of(st);
        String name = st.getHoverName().getString();
        int kind = dev.tcgshop.client.ClientPtcg.kindOfItem(id.toString());
        if (kind < 1) kind = CardFilter.kindOf(name);
        int grade = Grading.grade(st);
        String search = r.displayName().getString() + " " + r.family.displayName().getString() + " " + v.displayName().getString()
                + (grade > 0 ? " " + Component.translatable("tcgshop.tfilter.graded").getString() : "");
        f = new CardFilter.Facts(name, search, setId, setName, r.rank, r.family.key, kind, 0, 0, grade, v.key,
                dev.tcgshop.pricing.GradeModel.year(id), CardInfo.cardNumber(id), 0, r.key);
        FACTS.put(st, f);
        return f;
    }

    /** Last {@link #apply} result and what it was computed from (screens call it several times per frame). */
    private List<Integer> cacheIn, cacheInRef, cacheOut;
    /** 1.4.0 (O, A1-12): the facts of cacheOut, in its order (the safety net re-prices only these). */
    private List<CardFilter.Facts> cacheFacts;
    private String cacheFilter;
    private long cacheStamp, cacheAt;

    /**
     * Filters and sorts slots of a picker (price = the screen's price of each card). Cached: recomputed only when the
     * filter, the slot list, the stacks in plain slots (inventory / a screen's stock list: identity and count), the Binder
     * sync, the price table / market day (PriceService.revision) or, as a safety net for other price inputs, at most every
     * 10 seconds changed. Binder slots (rebuilt stacks) are covered by ClientCollection.revision.
     */
    public List<Integer> apply(List<Integer> slots, java.util.function.IntFunction<ItemStack> stackAt, ToLongFunction<ItemStack> price) {
        String fk = filter.encode() + "|" + filter.query;
        long stamp = 1469598103934665603L ^ dev.tcgshop.client.binder.ClientCollection.revision;
        stamp = stamp * 1099511628211L ^ dev.tcgshop.pricing.PriceService.revision();
        stamp = stamp * 1099511628211L ^ dev.tcgshop.client.binder.ClientBinderSlots.version();
        for (int s : slots) {
            if (dev.tcgshop.collection.BinderSlots.isBinder(s)) continue;
            ItemStack st = stackAt.apply(s);
            stamp = (stamp * 1099511628211L) ^ (System.identityHashCode(st) * 31L + st.getCount());
        }
        long now = System.currentTimeMillis();
        boolean same = cacheOut != null && stamp == cacheStamp && fk.equals(cacheFilter) && (slots == cacheInRef || slots.equals(cacheIn));
        if (same && now - cacheAt < 10_000 && now >= cacheAt) return cacheOut;
        // 1.4.0 (O, A1-12): the 10 s safety net, when nothing in the stamp changed: without a price range the shown set
        // cannot depend on prices (matches() reads the price only for min / max), so re-price the shown cards and sort them
        // again (every sort ends on the source order, so this is the order a full recompute gives) instead of rebuilding
        // the facts of every card
        if (same && cacheFacts != null && filter.priceMin < 0 && filter.priceMax < 0) {
            List<CardFilter.Facts> fs = new ArrayList<>(cacheFacts.size());
            java.util.Map<CardFilter.Facts, Integer> back = new java.util.IdentityHashMap<>();
            for (int i = 0; i < cacheFacts.size(); i++) {
                CardFilter.Facts o = cacheFacts.get(i);
                int slot = cacheOut.get(i);
                long p = price.applyAsLong(stackAt.apply(slot));
                CardFilter.Facts nf = p == o.price() ? o : new CardFilter.Facts(o.name(), o.search(), o.setId(), o.setName(), o.rarityRank(), o.family(),
                        o.kind(), p, o.owned(), o.grade(), o.variant(), o.year(), o.number(), o.order(), o.rarity());
                fs.add(nf);
                back.put(nf, slot);
            }
            fs.sort(filter.comparator());
            List<Integer> out = new ArrayList<>(fs.size());
            for (CardFilter.Facts nf : fs) out.add(back.get(nf));
            cacheFacts = fs;
            cacheAt = now;
            if (!out.equals(cacheOut)) cacheOut = java.util.Collections.unmodifiableList(out);
            return cacheOut;
        }
        List<Integer> out = compute(slots, stackAt, price);
        cacheIn = new ArrayList<>(slots);
        cacheInRef = slots;
        cacheFilter = fk;
        cacheStamp = stamp;
        cacheAt = now;
        cacheOut = java.util.Collections.unmodifiableList(out);
        return cacheOut;
    }

    /** Drops the cached result (e.g. the screen's stock list was replaced in place). */
    public void invalidate() { cacheOut = null; cacheFacts = null; }

    private List<Integer> compute(List<Integer> slots, java.util.function.IntFunction<ItemStack> stackAt, ToLongFunction<ItemStack> price) {
        List<Integer> out = new ArrayList<>();
        List<CardFilter.Facts> fs = new ArrayList<>();
        java.util.Map<CardFilter.Facts, Integer> back = new java.util.IdentityHashMap<>();
        for (int k = 0; k < slots.size(); k++) {
            ItemStack st = stackAt.apply(slots.get(k));
            CardFilter.Facts f = facts(st, price.applyAsLong(st), k);
            if (f == null) { // not a card (the Wholesaler's vanilla items): only the search applies
                if (filter.query.isBlank() || CardFilter.norm(st.getHoverName().getString()).contains(CardFilter.norm(filter.query))) {
                    f = new CardFilter.Facts(st.getHoverName().getString(), "", "", "", -1, "", 0, price.applyAsLong(st), 0, 0, "", 0, 0, k);
                    if (filter.activeCount() > 0) continue;
                    fs.add(f);
                    back.put(f, slots.get(k));
                }
                continue;
            }
            if (!filter.matches(f)) continue;
            fs.add(f);
            back.put(f, slots.get(k));
        }
        fs.sort(filter.comparator());
        for (CardFilter.Facts f : fs) out.add(back.get(f));
        cacheFacts = fs;
        return out;
    }

    /** Does this card pass the filter (for small fixed lists like the collector's stall)? */
    public boolean test(ItemStack st, long price) {
        CardFilter.Facts f = facts(st, price, 0);
        return f != null && filter.matches(f);
    }

    // ------------------------------------------------------------------ drawing

    /** The bar (one row, 13 px). Returns its height. */
    public int render(GuiGraphics ctx, int x, int y, int w, int mx, int my, float delta) {
        ensure();
        areas.clear();
        Component sortL = Component.translatable("tcgshop.tfilter.sort", Component.translatable("tcgshop.tfilter.sort." + CardFilter.SORT_KEYS[filter.sort]));
        int n = filter.activeCount();
        Component filtL = Component.translatable(n > 0 ? "tcgshop.tfilter.filters_n" : "tcgshop.tfilter.filters", n);
        int fw = Ui.chipWidth(filtL), sw = Math.min(Ui.chipWidth(sortL), Math.max(40, w / 3));
        int bx = x + w - fw, sx = bx - 3 - sw, ew = Math.max(30, sx - 3 - x);
        Ui.round(ctx, x, y, ew, 12, search.isFocused() ? 0xEE0E1018 : 0xAA0E1018);
        Ui.outline(ctx, x, y, ew, 12, search.isFocused() ? 0xFFFFFFFF : 0x55FFFFFF);
        ctx.drawString(font(), "⌕", x + 2, y + 2, 0xFF9A9FB8, false);
        search.setX(x + 11);
        search.setY(y + 2);
        search.setWidth(ew - 14);
        search.render(ctx, mx, my, delta);
        areas.add(new Area(x, y, ew, 12, () -> focus(search), null));
        Hotspots.add(ctx, x, y, ew, 12); // 2.3.0: the search field is a controller target (the chips register themselves)
        Ui.chip(ctx, sx, y, sw, 12, Component.literal(Ui.ellipsis(sortL.getString(), sw - 8)), filter.sort != CardFilter.SORT_DEFAULT, Ui.in(mx, my, sx, y, sw, 12), 0xFF6BC5FF, 0);
        areas.add(new Area(sx, y, sw, 12, () -> { filter.sort = (filter.sort + 1) % CardFilter.SORT_KEYS.length; changed(); },
                () -> { filter.sort = Math.floorMod(filter.sort - 1, CardFilter.SORT_KEYS.length); changed(); }));
        Ui.chip(ctx, bx, y, fw, 12, filtL, open || n > 0, Ui.in(mx, my, bx, y, fw, 12), Ui.GOLD, 0);
        areas.add(new Area(bx, y, fw, 12, () -> { open = !open; px = Math.max(4, x + w - 228); py = y + 15; unfocus(); }, null));
        return 13;
    }

    /** The filter panel, drawn last (on top of the screen). Nothing when closed. */
    public void renderPanel(GuiGraphics ctx, int mx, int my, float delta, int screenW, int screenH) {
        panelAreas.clear();
        if (!open) return;
        ensure();
        // 2.3.0: the panel covers the screen (a click outside it only closes it): drop the controller targets under it,
        // keeping this bar's own areas (clicks there still work while the panel is open)
        Hotspots.cover();
        for (Area a : areas) Hotspots.add(ctx, a.x, a.y, a.w, a.h);
        Font tr = font();
        pw = 228;
        ph = 167;
        px = Math.max(4, Math.min(screenW - pw - 4, px));
        py = Math.max(4, Math.min(screenH - ph - 4, py));
        var pose = ctx.pose();
        pose.pushPose();
        pose.translate(0, 0, 400);
        ctx.fill(px + 3, py + 4, px + pw + 3, py + ph + 4, 0x77000000);
        Ui.roundedGradient(ctx, px, py, pw, ph, 6, 0xF8232838, 0xF8161A26);
        Ui.roundedOutline(ctx, px, py, pw, ph, 6, Ui.GOLD);
        ctx.drawString(tr, Component.translatable("tcgshop.tfilter.title").withStyle(ChatFormatting.BOLD), px + 8, py + 6, Ui.GOLD, false);
        int lx = px + 8, cx0 = px + 62, y = py + 19;
        // owned / missing + duplicates
        label(ctx, "owned", lx, y);
        int cx = choice(ctx, cx0, y, mx, my, new String[]{"any", "owned", "missing"}, filter.owned, i -> filter.owned = i);
        toggle(ctx, cx + 4, y, mx, my, "dupes", filter.dupes, () -> filter.dupes = !filter.dupes);
        y += 15;
        label(ctx, "graded", lx, y);
        choice(ctx, cx0, y, mx, my, new String[]{"any", "graded_only", "raw"}, filter.graded, i -> filter.graded = i);
        y += 15;
        label(ctx, "grade", lx, y);
        int gx = stepper(ctx, cx0, y, mx, my, grade(filter.gradeMin), () -> filter.gradeMin = Math.max(CardFilter.GRADE_LO, filter.gradeMin - 5),
                () -> filter.gradeMin = Math.min(filter.gradeMax, filter.gradeMin + 5));
        ctx.drawString(tr, "-", gx + 3, y + 2, 0xFF9A9FB8, false);
        stepper(ctx, gx + 10, y, mx, my, grade(filter.gradeMax), () -> filter.gradeMax = Math.max(filter.gradeMin, filter.gradeMax - 5),
                () -> filter.gradeMax = Math.min(CardFilter.GRADE_HI, filter.gradeMax + 5));
        y += 15;
        label(ctx, "rarity", lx, y);
        List<String> fams = new ArrayList<>();
        fams.add("");
        for (Rarity.Family f : Rarity.Family.values()) fams.add(f.key);
        cycle(ctx, cx0, y, pw - 70, mx, my, fams, filter.family, v -> filter.family = v,
                v -> v.isEmpty() ? Component.translatable("tcgshop.tfilter.any") : Component.translatable("masterball.rarity.family." + v));
        y += 15;
        // 1.2: one exact rarity (of the 42) among the cards on offer (inside the chosen family, if any), rarest last
        label(ctx, "rarity_exact", lx, y);
        PanelLists pl = panelLists();
        List<String> rars = new ArrayList<>();
        rars.add("");
        for (Rarity r : pl.rarities()) if (filter.family.isEmpty() || r.family.key.equals(filter.family)) rars.add(r.key);
        if (!filter.rarity.isEmpty() && !rars.contains(filter.rarity)) rars.add(filter.rarity);
        cycle(ctx, cx0, y, pw - 70, mx, my, rars, filter.rarity, v -> filter.rarity = v,
                v -> v.isEmpty() ? Component.translatable("tcgshop.tfilter.any") : Rarity.byKey(v).displayName());
        y += 15;
        label(ctx, "set", lx, y);
        java.util.Map<String, String> setNames = pl.setNames();
        List<String> setIds = new ArrayList<>();
        setIds.add("");
        setIds.addAll(pl.setIds());
        if (!filter.set.isEmpty() && !setIds.contains(filter.set)) setIds.add(filter.set);
        cycle(ctx, cx0, y, pw - 70, mx, my, setIds, filter.set, v -> filter.set = v,
                v -> v.isEmpty() ? Component.translatable("tcgshop.tfilter.any") : Component.literal(setNames.getOrDefault(v, v)));
        y += 15;
        label(ctx, "kind", lx, y);
        choice(ctx, cx0, y, mx, my, CardFilter.KIND_KEYS, filter.kind, i -> filter.kind = i);
        y += 15;
        label(ctx, "variant", lx, y);
        List<String> vars = new ArrayList<>();
        vars.add("");
        for (PrintVariant v : PrintVariant.values()) vars.add(v.key);
        cycle(ctx, cx0, y, pw - 70, mx, my, vars, filter.variant, v -> filter.variant = v,
                v -> v.isEmpty() ? Component.translatable("tcgshop.tfilter.any") : (PrintVariant.byKey(v) != null ? PrintVariant.byKey(v).displayName() : Component.literal(v)));
        y += 15;
        label(ctx, "price", lx, y);
        field(ctx, minBox, cx0, y, 64, mx, my, delta);
        ctx.drawString(tr, "-", cx0 + 68, y + 2, 0xFF9A9FB8, false);
        field(ctx, maxBox, cx0 + 76, y, 64, mx, my, delta);
        y += 17;
        int bw = (pw - 24) / 2;
        Ui.button(ctx, px + 8, y, bw, 14, Component.translatable("tcgshop.tfilter.reset"), mx, my, filter.activeCount() > 0 || !filter.query.isEmpty(), 0xFF7A2A3A);
        panelAreas.add(new Area(px + 8, y, bw, 14, () -> {
            filter.reset();
            search.setValue("");
            minBox.setValue("");
            maxBox.setValue("");
            changed();
        }, null));
        Ui.button(ctx, px + 16 + bw, y, bw, 14, Component.translatable("tcgshop.tfilter.close"), mx, my, true, 0xFF39415E);
        panelAreas.add(new Area(px + 16 + bw, y, bw, 14, () -> { open = false; unfocus(); }, null));
        pose.popPose();
    }

    /** 1.2 (X1): the rarities and sets present among the context cards (the panel's cycles). */
    private record PanelLists(List<Rarity> rarities, List<String> setIds, java.util.Map<String, String> setNames) {}

    private PanelLists panelLists;
    private long panelListsAt;
    private int panelListsRev;

    /**
     * Built from {@link #context} at most once a second (or after a collection sync) instead of twice per frame: the
     * context is every card of the picker (the whole Binder included), so scanning it each frame while the panel was open
     * cost two full passes over thousands of cards per frame.
     */
    private PanelLists panelLists() {
        long now = System.currentTimeMillis();
        int rev = dev.tcgshop.client.binder.ClientCollection.revision;
        if (panelLists != null && rev == panelListsRev && now - panelListsAt < 1000 && now >= panelListsAt) return panelLists;
        java.util.TreeSet<Rarity> present = new java.util.TreeSet<>(java.util.Comparator.comparingInt((Rarity r) -> r.rank).thenComparing(r -> r.key));
        TreeMap<String, String> sets = new TreeMap<>();
        java.util.Map<String, String> setNames = new java.util.HashMap<>();
        for (ItemStack st : context.get()) {
            if (!CardInfo.isCard(st)) continue;
            present.add(Rarity.of(st));
            String sid = CardInfo.setId(CardInfo.id(st));
            if (setNames.containsKey(sid)) continue;
            CardCatalog.SetInfo si = CardCatalog.set(sid);
            String nm = si != null ? si.name() : sid;
            sets.put(nm.toLowerCase(Locale.ROOT) + "|" + sid, sid);
            setNames.put(sid, nm);
        }
        panelLists = new PanelLists(List.copyOf(present), List.copyOf(sets.values()), setNames);
        panelListsAt = now;
        panelListsRev = rev;
        return panelLists;
    }

    private static String grade(int g) {
        return String.format(Locale.ROOT, "%.1f", g / 10.0);
    }

    private void label(GuiGraphics ctx, String k, int x, int y) {
        ctx.drawString(font(), Ui.ellipsis(Component.translatable("tcgshop.tfilter." + k).getString(), 52), x, y + 2, 0xFFB8C0D8, false);
    }

    /** One-of chips; returns the x after the last chip. */
    private int choice(GuiGraphics ctx, int x, int y, int mx, int my, String[] keys, int sel, java.util.function.IntConsumer set) {
        for (int i = 0; i < keys.length; i++) {
            Component l = Component.translatable("tcgshop.tfilter.opt." + keys[i]);
            int w = Ui.chipWidth(l);
            Ui.chip(ctx, x, y, w, 12, l, sel == i, Ui.in(mx, my, x, y, w, 12), 0xFF6BC5FF, 0);
            int fi = i;
            panelAreas.add(new Area(x, y, w, 12, () -> { set.accept(fi); changed(); }, null));
            x += w + 2;
        }
        return x;
    }

    private void toggle(GuiGraphics ctx, int x, int y, int mx, int my, String k, boolean on, Runnable flip) {
        Component l = Component.literal((on ? "✔ " : "") + Component.translatable("tcgshop.tfilter.opt." + k).getString());
        int w = Ui.chipWidth(l);
        if (x + w > px + pw - 4) return;
        Ui.chip(ctx, x, y, w, 12, l, on, Ui.in(mx, my, x, y, w, 12), Ui.GOLD, 0);
        panelAreas.add(new Area(x, y, w, 12, () -> { flip.run(); changed(); }, null));
    }

    /** [-] value [+]; returns the x after it. */
    private int stepper(GuiGraphics ctx, int x, int y, int mx, int my, String value, Runnable minus, Runnable plus) {
        Ui.button(ctx, x, y, 12, 12, Component.literal("-"), mx, my, true, 0xFF39415E);
        panelAreas.add(new Area(x, y, 12, 12, () -> { minus.run(); changed(); }, null));
        Ui.text(ctx, Component.literal(value), x + 12, y, 26, 12, 0xFFFFFFFF, false);
        Ui.button(ctx, x + 38, y, 12, 12, Component.literal("+"), mx, my, true, 0xFF39415E);
        panelAreas.add(new Area(x + 38, y, 12, 12, () -> { plus.run(); changed(); }, null));
        return x + 50;
    }

    /** ‹ value › chip that cycles through values (click = next, right-click = previous). */
    private void cycle(GuiGraphics ctx, int x, int y, int w, int mx, int my, List<String> values, String cur, java.util.function.Consumer<String> set,
                       java.util.function.Function<String, Component> name) {
        int i = Math.max(0, values.indexOf(cur));
        Component l = Component.literal("‹ " + Ui.ellipsis(name.apply(cur).getString(), w - 26) + " ›");
        Ui.chip(ctx, x, y, w, 12, l, !cur.isEmpty(), Ui.in(mx, my, x, y, w, 12), 0xFF6BC5FF, 0);
        panelAreas.add(new Area(x, y, w, 12, () -> { set.accept(values.get((i + 1) % values.size())); changed(); },
                () -> { set.accept(values.get(Math.floorMod(i - 1, values.size()))); changed(); }));
    }

    private void field(GuiGraphics ctx, EditBox f, int x, int y, int w, int mx, int my, float delta) {
        Ui.round(ctx, x, y, w, 12, f.isFocused() ? 0xEE0E1018 : 0xAA0E1018);
        Ui.outline(ctx, x, y, w, 12, f.isFocused() ? 0xFFFFFFFF : 0x55FFFFFF);
        f.setX(x + 3);
        f.setY(y + 2);
        f.setWidth(w - 6);
        f.render(ctx, mx, my, delta);
        panelAreas.add(new Area(x, y, w, 12, () -> focus(f), null));
        Hotspots.add(ctx, x, y, w, 12); // 2.3.0: price fields are controller targets
    }

    private void focus(EditBox f) {
        ensure();
        for (EditBox b : new EditBox[]{search, minBox, maxBox}) b.setFocused(b == f);
    }

    private void unfocus() {
        if (search == null) return;
        for (EditBox b : new EditBox[]{search, minBox, maxBox}) b.setFocused(false);
    }

    // ------------------------------------------------------------------ input

    /** Clicks: the open panel first (a click outside it closes it), then the bar. True if consumed. */
    public boolean mouseClicked(double mx, double my, int button) {
        if (open) {
            if (Ui.in(mx, my, px, py, pw, ph)) {
                for (int i = panelAreas.size() - 1; i >= 0; i--) {
                    Area a = panelAreas.get(i);
                    if (!Ui.in(mx, my, a.x, a.y, a.w, a.h)) continue;
                    Runnable r = button == 1 && a.right != null ? a.right : a.left;
                    r.run();
                    if (search.isFocused() || minBox.isFocused() || maxBox.isFocused()) {
                        EditBox f = search.isFocused() ? search : minBox.isFocused() ? minBox : maxBox;
                        f.mouseClicked(mx, my, 0);
                    }
                    return true;
                }
                unfocus();
                return true;
            }
            boolean onBar = false;
            for (Area a : areas) if (Ui.in(mx, my, a.x, a.y, a.w, a.h)) onBar = true;
            if (!onBar) { open = false; unfocus(); return true; }
        }
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (!Ui.in(mx, my, a.x, a.y, a.w, a.h)) continue;
            Runnable r = button == 1 && a.right != null ? a.right : a.left;
            r.run();
            if (search != null && search.isFocused()) search.mouseClicked(mx, my, 0);
            return true;
        }
        unfocus();
        return false;
    }

    public boolean charTyped(char c, int modifiers) {
        if (!typing()) return false;
        EditBox f = search.isFocused() ? search : minBox.isFocused() ? minBox : maxBox;
        return f.charTyped(c, modifiers);
    }

    /** While typing every key goes to the box (Esc / Enter leave it). */
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!typing()) {
            if (open && keyCode == GLFW.GLFW_KEY_ESCAPE) { open = false; return true; }
            return false;
        }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
            unfocus();
            return true;
        }
        EditBox f = search.isFocused() ? search : minBox.isFocused() ? minBox : maxBox;
        f.keyPressed(keyCode, scanCode, modifiers);
        return true;
    }
}
