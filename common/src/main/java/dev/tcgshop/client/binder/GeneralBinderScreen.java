package dev.tcgshop.client.binder;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.ClientSettings;
import dev.tcgshop.client.gamepad.GamepadClient;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.collection.BinderData;
import dev.tcgshop.collection.Titles;
import dev.tcgshop.network.BinderActionPayload;
import dev.tcgshop.pricing.PriceService;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * General Binder: all your cards in a single inventory.
 *  · Side tabs: ★ All, ♥ Wishlist, ✦ New, ◆ Variants & graded and one per pack (with progress).
 *  · Top tabs by rarity (global or within the selected pack), search box and placeholders for missing cards.
 *  · Price row (1.0): preset ranges, min / max and sort by price; combined with pack, rarity, search and missing filters.
 *  · Multi-select (1.0): Ctrl+click (or Ctrl+drag) toggles cards, Shift+click selects a range, Ctrl+A / «Select all»
 *    picks every card shown; «Take 1 of each» / «Take all» withdraws the selection in one go (only what fits).
 *    2.3.0: the controller's right-click (X) toggles a card too (a real right-click keeps its old meaning), and
 *    Page Up / Page Down (controller LB / RB) switch the rarity tab.
 *  · ★ notifications: cleared after ~1.5 s of hovering, or when leaving «New» / closing (the ones you looked at);
 *    new cards stay in «New» while the binder is open. Double-clicking a tab clears all of its notifications.
 *  · Detail panel (price, 7-day trend, wishlist, withdraw cards) and title picker.
 *  · 2.0.0: «Duplicates» filter (2+ copies), sort «recently obtained» (RecentObtained; one list across all sets), «♥
 *    Missing» wishlists the missing cards of the view (WISH_MANY), and the selection can be sent as a gift, offered in
 *    a trade or added to a deck (SocialClientApi / PhoneScreen.openDeckBuilder).
 */
public class GeneralBinderScreen extends Screen {
    private static final Rarity.Family[] RARITY_TABS = Rarity.Family.values();
    private static final int GAP = 5, HEADER_H = 20;
    /** 1.6.0: cell sizes S / M / L ({w, h}); M is the old fixed 36x50. Saved in ClientSettings.cardFilters. */
    private static final int[][] CELL_SIZES = {{27, 37}, {36, 50}, {46, 64}};
    private static final String PREF_CELL = "general_binder.cell_size", PREF_COLLAPSED = "general_binder.collapsed";
    private int cellSize = 1, cellW = 36, cellH = 50;
    /** Hover time needed to count a new card as seen, and duration of the glow fade-out. */
    private static final long SEEN_HOVER_MS = 1500, FADE_MS = 700;
    /** Price filter presets (in the shop currency): any, < 100, 100-1K, 1K-10K, 10K-100K, 100K+. */
    private static final long[][] PRICE_PRESETS = {
            {0, Long.MAX_VALUE}, {0, 99}, {100, 999}, {1_000, 9_999}, {10_000, 99_999}, {100_000, Long.MAX_VALUE}};
    /** Batch withdraw: max entries / characters per packet (the server caps entries too). */
    private static final int BATCH_ENTRIES = 300, BATCH_CHARS = 30_000;

    private enum Mode { SET, WISH, NEW, SPECIAL }

    private record Area(int x, int y, int w, int h, Runnable action) {}

    /** cards == null: set header; matched / value = cards shown in that set and their value (price filter summary). */
    private record Row(Catalog.CardSet set, List<Catalog.Card> cards, int y, int h, int matched, long value) {}

    private final List<Area> areas = new ArrayList<>();
    private Mode mode = Mode.SET;
    private String selectedSet;
    private Rarity.Family selectedRarity;
    /** Empty slots of missing cards: off when the binder opens, so the first thing you see is the cards you own. */
    private boolean showMissing = false;
    private String selectedCard;
    private EditBox search, minField, maxField;
    private double scroll, sideScroll;
    private List<Row> rows = new ArrayList<>();
    private int contentHeight;
    private boolean dirty = true, titlesOpen;
    private double titlesScroll;
    private String lastClickedTab;
    private long lastClickTime;
    /** Cards that have been new while the binder is open: «New» keeps them even after they have been seen. */
    private final TrackedSet<String> sessionNew = new TrackedSet<>();
    /** New cards you looked at (even briefly): marked as seen when leaving «New» or closing. */
    private final Set<String> glanced = new HashSet<>();
    /** Moment each card was marked as seen, to fade its glow out instead of removing it abruptly. */
    private final Map<String, Long> fadeStart = new HashMap<>();
    private String hoverKey;
    /** Zoomed view of the right-panel card (overlay: the binder keeps scroll, filters and tab). */
    private final CardZoom zoom = new CardZoom();
    private long hoverSince;

    // price filter / sort (1.0)
    private int pricePreset;
    /** 0 = card number, 1 = price high to low, 2 = price low to high, 3 = recently obtained (2.0.0). */
    private int sortMode;
    /** 2.0.0: only cards with 2+ copies. */
    private boolean dupesOnly;
    /** 2.0.0: RecentObtained.version() the layout was built with (sort 3 relayouts when it changes). */
    private int recentVersion = Integer.MIN_VALUE;
    private final Map<String, Long> priceCache = new HashMap<>();
    /** Special cards (variants / graded) as catalog entries, key "#" + signature. Rebuilt on every layout. */
    private final Map<String, Catalog.Card> specialCards = new LinkedHashMap<>();

    // multi-select (1.0)
    private final TrackedSet<String> selection = new TrackedSet<>();
    /** Cards shown, in display order (for Shift ranges and «Select all»). */
    private List<Catalog.Card> visible = new ArrayList<>();
    private String anchorKey;
    /** Ctrl+drag over cells: true = adding, false = removing, null = not painting. */
    private Boolean paintSelect;

    private int px, py, pw, ph, sideX, sideY, sideW, sideH, gridX, gridY, gridW, gridH, detX, detW, priceY;
    /**
     * 1.1 review fix: the «Closest to completion» panel is docked at the bottom of the left sidebar (always visible, also
     * while a card is hovered or selected) when the screen is tall enough; listH is then the height left for the set list.
     * On very small screens it falls back to the empty detail panel.
     */
    private static final int CLOSEST_H = 128;
    private int listH;
    private boolean closestDocked;

    public GeneralBinderScreen() {
        super(Component.translatable("tcgshop.binder.general"));
    }

    @Override
    protected void init() {
        loadPrefs();
        dev.masterball.api.client.images.OfficialArt.promptIfNeeded(this); // art: asks once (opt-in official art), right after init
        // 1.6.0: GUI-scale-aware panel. width / height are in GUI units, so at GUI scale 1-2 on a large monitor the old fixed
        // 700x420 cap left most of the screen empty; with ~250 sets and ~30k cards the panel now takes ~88% x 90% of the
        // screen (never less than the old cap when that fits, at most 1400x840 GUI units). At GUI scale 3+ (or any screen
        // up to ~795x466 GUI units) the result is the same as before (within a few pixels).
        // 2.1.1: the panel numbers come from UiLayout.generalBinder (same formula; the "ui_layout" selftest checks them)
        int[] gb = dev.tcgshop.client.layout.UiLayout.generalBinder(width, height);
        pw = gb[0];
        ph = gb[1];
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        sideX = px + 8;
        sideY = py + 36;
        sideW = gb[2];
        sideH = ph - 44;
        closestDocked = sideH - CLOSEST_H - 4 >= 150;
        listH = closestDocked ? sideH - CLOSEST_H - 4 : sideH;
        detW = gb[3];
        detX = px + pw - detW - 8;
        gridX = sideX + sideW + 8;
        // 2.1.1: on narrow panels (GUI 320-640 wide: gridW 154-346) the 8 rarity chips (min 24 px each) and the
        // «Duplicates» / «♥ Missing» / «Gaps» chips did not fit in one row and were drawn over each other; then the
        // three chips get their own row under the rarity tabs and the price row and grid move down by one row
        extrasRow = extrasWrap(gb[4]);
        priceY = py + 58 + (extrasRow ? EXTRAS_ROW_H : 0);
        gridY = py + 77 + (extrasRow ? EXTRAS_ROW_H : 0);
        gridW = detX - 8 - gridX;
        gridH = py + ph - 8 - gridY;
        String prev = search == null ? "" : search.getValue();
        int sw = Math.min(160, pw / 4);
        search = new EditBox(font, px + pw / 2 - sw / 2, py + 10, sw, 14, Component.translatable("tcgshop.binder.search"));
        search.setHint(Component.translatable("tcgshop.binder.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setValue(prev);
        search.setResponder(s -> { dirty = true; scroll = 0; });
        addWidget(search);
        // price row: [preset] [min] [max] [sort]
        String prevMin = minField == null ? "" : minField.getValue(), prevMax = maxField == null ? "" : maxField.getValue();
        int fieldW = Math.max(26, gridW * 15 / 100);
        minField = priceField(gridX + presetW() + 3, fieldW, "tcgshop.binder.price_min", prevMin);
        maxField = priceField(gridX + presetW() + 6 + fieldW, fieldW, "tcgshop.binder.price_max", prevMax);
        // 1.6.0: set search box, fixed at the top of the set sidebar (the list scrolls under it)
        String prevSet = setSearch == null ? "" : setSearch.getValue();
        setSearch = new EditBox(font, sideX + 3, sideY + 3, sideW - 6, 14, Component.translatable("tcgshop.binder.set_search"));
        setSearch.setHint(Component.translatable("tcgshop.binder.set_search").withStyle(ChatFormatting.DARK_GRAY));
        setSearch.setValue(prevSet);
        setSearch.setResponder(s -> { sideDirty = true; sideScroll = 0; });
        addWidget(setSearch);
        listTop = sideY + SET_SEARCH_H;
        sideDirty = true;
        dirty = true;
    }

    // ------------------------------------------------------------------ 1.6.0: preferences (cell size, collapsed series)

    private void loadPrefs() {
        Map<String, String> p = ClientSettings.INSTANCE.cardFilters;
        String size = p == null ? null : p.get(PREF_CELL);
        int s = 1;
        if (size != null) try { s = Mth.clamp(Integer.parseInt(size.trim()), 0, CELL_SIZES.length - 1); } catch (NumberFormatException ignored) {}
        applyCellSize(s);
        if (!prefsLoaded) { // collapsed series: read once per screen (the screen is the only writer while it is open)
            SetGroups.decode(p == null ? null : p.get(PREF_COLLAPSED), collapsed);
            prefsLoaded = true;
        }
    }

    private void applyCellSize(int s) {
        cellSize = s;
        cellW = CELL_SIZES[s][0];
        cellH = CELL_SIZES[s][1];
    }

    private static void savePref(String key, String value) {
        if (ClientSettings.INSTANCE.cardFilters == null) ClientSettings.INSTANCE.cardFilters = new LinkedHashMap<>();
        ClientSettings.INSTANCE.cardFilters.put(key, value);
        ClientSettings.save();
    }

    private void cycleCellSize(boolean back) {
        applyCellSize(Math.floorMod(cellSize + (back ? -1 : 1), CELL_SIZES.length));
        savePref(PREF_CELL, String.valueOf(cellSize));
        scroll = 0;
        dirty = true;
    }

    /** Click on a series header: open / close it. Shift+click: open only that series (again: open all). */
    private void toggleSeries(String series) {
        if (hasShiftDown()) {
            boolean solo = !collapsed.contains(series);
            for (String s : SetGroups.SERIES_ORDER) if (!s.equals(series) && !collapsed.contains(s)) { solo = false; break; }
            collapsed.clear();
            if (!solo) for (String s : SetGroups.SERIES_ORDER) if (!s.equals(series)) collapsed.add(s);
        } else if (!collapsed.remove(series)) collapsed.add(series);
        savePref(PREF_COLLAPSED, SetGroups.encode(collapsed));
        sideDirty = true;
    }

    // ------------------------------------------------------------------ 1.6.0: grouped set list (built once per change)

    private static final int SET_SEARCH_H = 20, SERIES_H = 16, SET_ROW_H = 26, SPECIAL_TABS = 4;
    private EditBox setSearch;
    /** First y of the scrolling sidebar list (under the set search box). */
    private int listTop;
    private boolean prefsLoaded, sideDirty = true;
    private final Set<String> collapsed = new HashSet<>();
    private List<SetGroups.Line<Catalog.CardSet>> sideLines = List.of();
    /** y offset of every sideLines entry from the first set line, and the total height of the list (special tabs included). */
    private int[] sideLineY = new int[0];
    private int sideTotal;
    private int sideCatalog = -1, sideTextGen = Integer.MIN_VALUE;
    /** Lowercase set names, per catalog version and text generation. */
    private final List<SetGroups.Entry<Catalog.CardSet>> setEntries = new ArrayList<>();

    private void ensureSideLines() {
        int cat = Catalog.version(), gen = dev.tcgshop.client.render.RenderCaches.gen();
        if (cat != sideCatalog || gen != sideTextGen) {
            sideCatalog = cat;
            sideTextGen = gen;
            setEntries.clear();
            for (Catalog.CardSet s : Catalog.sets())
                setEntries.add(new SetGroups.Entry<>(s, s.id(), s.series(), s.name().getString().toLowerCase(Locale.ROOT),
                        s.code().toLowerCase(Locale.ROOT)));
            sideDirty = true;
        }
        if (!sideDirty) return;
        sideDirty = false;
        String q = setSearch == null ? "" : setSearch.getValue().trim().toLowerCase(Locale.ROOT);
        sideLines = SetGroups.lines(setEntries, collapsed, q);
        sideLineY = new int[sideLines.size()];
        int y = 0;
        for (int i = 0; i < sideLines.size(); i++) {
            sideLineY[i] = y;
            y += sideLines.get(i).header() ? SERIES_H : SET_ROW_H;
        }
        sideTotal = SPECIAL_TABS * SET_ROW_H + 6 + y + 6;
    }

    private EditBox priceField(int x, int w, String key, String text) {
        EditBox f = new EditBox(font, x, priceY, w, 14, Component.translatable(key));
        f.setHint(Component.translatable(key).withStyle(ChatFormatting.DARK_GRAY));
        f.setFilter(s -> s.matches("\\d{0,12}"));
        f.setValue(text);
        f.setResponder(s -> { dirty = true; scroll = 0; });
        addWidget(f);
        return f;
    }

    private int presetW() { return Math.max(56, gridW * 34 / 100); }

    /** 2.1.1: the «Duplicates» / «♥ Missing» / «Gaps» chips are on their own row (narrow panels); see init. */
    private boolean extrasRow;
    private static final int EXTRAS_ROW_H = 19, RARITY_MIN_W = 16;

    /** 2.1.1: true when the rarity chips (RARITY_MIN_W each) plus the three extra chips do not fit in gridW. */
    private boolean extrasWrap(int gw) {
        int n = RARITY_TABS.length + 1;
        int rar = n * RARITY_MIN_W + (n - 1) * 3;
        int extras = Math.max(Ui.chipWidth(Component.translatable("tcgshop.binder.missing_on")), Ui.chipWidth(Component.translatable("tcgshop.binder.missing_off")))
                + Ui.chipWidth(Component.translatable("tcgshop.binderui.dupes")) + Ui.chipWidth(Component.translatable("tcgshop.binderui.wish_missing")) + 6;
        return rar + 6 + extras > gw;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ------------------------------------------------------------------ filters and layout

    /**
     * 1.4.0 (O, A1-07): the search text and the price range are read once per layout (they were re-read and re-parsed for
     * every one of the 11,767 cards), and card names come lowercased from Catalog.lowerName. Same results.
     */
    private boolean matches(Catalog.Card c, String q, long pMin, long pMax, boolean pFiltered) {
        if (selectedRarity != null && c.rarity().family != selectedRarity) return false;
        boolean owned = ClientCollection.count(c.key()) > 0;
        if (mode == Mode.WISH && !ClientCollection.wishlist.contains(c.key())) return false;
        if (mode == Mode.NEW && !sessionNew.contains(c.key())) return false;
        if (mode == Mode.SET && !owned && !showMissing) return false;
        if (dupesOnly && !dev.tcgshop.binder.BinderUi.duplicate(ClientCollection.count(c.key()))) return false; // 2.0.0
        if (pFiltered) {
            long p = price(c);
            if (p < pMin || p > pMax) return false;
        }
        return q.isEmpty() || Catalog.lowerName(c).contains(q);
    }

    /** Current price of that card (its own variant / grade for special cards), cached per layout. */
    private long price(Catalog.Card c) {
        Long p = priceCache.get(c.key());
        if (p == null) {
            p = PriceService.priceCd(c.stack());
            priceCache.put(c.key(), p);
        }
        return p;
    }

    private static long parse(EditBox f, long fallback) {
        String s = f == null ? "" : f.getValue().trim();
        if (s.isEmpty()) return fallback;
        try { return Long.parseLong(s); } catch (NumberFormatException e) { return fallback; }
    }

    private long priceMin() { return Math.max(PRICE_PRESETS[pricePreset][0], parse(minField, 0)); }

    private long priceMax() { return Math.min(PRICE_PRESETS[pricePreset][1], parse(maxField, Long.MAX_VALUE)); }

    private boolean priceFiltered() { return priceMin() > 0 || priceMax() < Long.MAX_VALUE; }

    private void rebuildSpecials() {
        specialCards.clear();
        for (ItemStack st : ClientCollection.specials) {
            if (st.isEmpty() || !CardInfo.isCard(st)) continue;
            Catalog.Card base = Catalog.card(CardInfo.id(st).toString());
            if (base == null) continue;
            String key = "#" + BinderData.signature(st);
            specialCards.putIfAbsent(key, new Catalog.Card(base.id(), key, st, base.rarity(), base.number(), base.texture(), base.set()));
        }
    }

    /** Catalog entry of a key (plain card id, or "#" + signature for a special card). */
    private Catalog.Card cardFor(String key) {
        if (key == null) return null;
        return key.startsWith("#") ? specialCards.get(key) : Catalog.card(key);
    }

    /** priceFiltered() as of the last layout (every input of it marks the layout dirty). */
    private boolean layoutPriceFiltered;

    private void layout() {
        rows = new ArrayList<>();
        visible = new ArrayList<>();
        priceCache.clear();
        rebuildSpecials();
        String q = search.getValue().trim().toLowerCase(Locale.ROOT);
        long pMin = priceMin(), pMax = priceMax();
        boolean pFiltered = pMin > 0 || pMax < Long.MAX_VALUE; // = priceFiltered()
        layoutPriceFiltered = pFiltered;
        Catalog.syncNames();
        Map<String, List<Catalog.Card>> specialsBySet = new HashMap<>();
        if (mode == Mode.SPECIAL) for (Catalog.Card c : specialCards.values()) specialsBySet.computeIfAbsent(c.set(), k -> new ArrayList<>()).add(c);
        int cols = Math.max(1, (gridW - 10 + GAP) / (cellW + GAP));
        int y = 0;
        // 1.6.0: a selected set is looked up directly instead of skipping through every set of the catalog
        boolean one = (mode == Mode.SET || mode == Mode.SPECIAL) && selectedSet != null;
        Catalog.CardSet only = one ? Catalog.set(selectedSet) : null;
        recentVersion = RecentObtained.version();
        if (sortMode == 3 && !one) { // 2.0.0: recently obtained = one list across every set
            List<Catalog.Card> list = new ArrayList<>();
            for (Catalog.CardSet set : Catalog.sets()) {
                List<Catalog.Card> source = mode == Mode.SPECIAL ? specialsBySet.getOrDefault(set.id(), List.of()) : set.cards();
                for (Catalog.Card c : source) if (matches(c, q, pMin, pMax, pFiltered)) list.add(c);
            }
            if (!list.isEmpty()) {
                list.sort(RECENT_ORDER);
                long value = 0;
                for (Catalog.Card c : list) value += price(c) * Math.max(0, ClientCollection.count(c.key()));
                rows.add(new Row(null, null, y, HEADER_H, list.size(), value));
                y += HEADER_H;
                for (int i = 0; i < list.size(); i += cols) {
                    rows.add(new Row(null, list.subList(i, Math.min(list.size(), i + cols)), y, cellH + GAP, 0, 0));
                    y += cellH + GAP;
                }
                visible.addAll(list);
                y += 6;
            }
            contentHeight = y;
            scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight - gridH + 8));
            dirty = false;
            return;
        }
        for (Catalog.CardSet set : one ? (only == null ? List.<Catalog.CardSet>of() : List.of(only)) : Catalog.sets()) {
            List<Catalog.Card> source = mode == Mode.SPECIAL ? specialsBySet.getOrDefault(set.id(), List.of()) : set.cards();
            List<Catalog.Card> list = new ArrayList<>();
            for (Catalog.Card c : source) if (matches(c, q, pMin, pMax, pFiltered)) list.add(c);
            if (list.isEmpty()) continue;
            if (sortMode == 1) list.sort(Comparator.<Catalog.Card>comparingLong(this::price).reversed().thenComparing(Catalog.Card::key));
            else if (sortMode == 2) list.sort(Comparator.<Catalog.Card>comparingLong(this::price).thenComparing(Catalog.Card::key));
            else if (sortMode == 3) list.sort(RECENT_ORDER); // 2.0.0
            long value = 0;
            for (Catalog.Card c : list) value += price(c) * Math.max(0, ClientCollection.count(c.key()));
            rows.add(new Row(set, null, y, HEADER_H, list.size(), value));
            y += HEADER_H;
            for (int i = 0; i < list.size(); i += cols) {
                rows.add(new Row(set, list.subList(i, Math.min(list.size(), i + cols)), y, cellH + GAP, 0, 0));
                y += cellH + GAP;
            }
            visible.addAll(list);
            y += 6;
        }
        contentHeight = y;
        scroll = Mth.clamp(scroll, 0, Math.max(0, contentHeight - gridH + 8));
        dirty = false;
    }

    /** 2.0.0: newest first (RecentObtained times), never-seen cards last in card order. */
    private static final Comparator<Catalog.Card> RECENT_ORDER = Comparator.<Catalog.Card>comparingLong(c -> -RecentObtained.time(c.key()))
            .thenComparing(Catalog.Card::key);

    // ------------------------------------------------------------------ render

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0x90101018, 0xB0050508);
        dev.tcgshop.client.ui.NightMode.veil(ctx, 0, 0, width, height); // 2.2.1: night mode
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        int realX = mouseX, realY = mouseY;
        if (zoom.isOpen()) { mouseX = -10000; mouseY = -10000; } // no hover or tooltips underneath the zoomed view
        ClientCollection.tick();
        sessionNew.addAll(ClientCollection.fresh); // cards that arrive while the binder is open stay too
        checkStamp();
        if (dirty) layout();
        areas.clear();
        double t = System.nanoTime() / 1e9;

        renderBackground(ctx, mouseX, mouseY, delta);
        // 1.8.0: the equipped binder cover (League sync) dresses the frame; classic = the red leather
        if (!dev.tcgshop.client.screen.CosmeticSkins.binderCover(ctx,
                dev.tcgshop.client.screen.CosmeticSkins.equipped(dev.tcgshop.duel.Cosmetics.Kind.BINDER_COVER), px, py, pw, ph))
            Ui.leather(ctx, px, py, pw, ph, 0xFF7A2328, 0xFF471216); // 2.2.1: Ui.leather dims itself at night (covers too)
        boolean night = dev.tcgshop.client.ui.NightMode.active();
        ctx.fillGradient(px + 6, py + 32, px + pw - 6, py + ph - 6, night ? 0xFF181B28 : 0xFF262A3C, night ? 0xFF10121B : 0xFF1A1D2A);
        Ui.outline(ctx, px + 6, py + 32, pw - 12, ph - 38, 0xFF0B0C12);

        renderHeader(ctx, mouseX, mouseY);
        Map<String, Integer> freshBySet = new HashMap<>();
        Map<Rarity.Family, Integer> freshByRarity = new HashMap<>();
        for (String k : ClientCollection.fresh) {
            Catalog.Card c = Catalog.card(k);
            if (c == null) continue;
            freshBySet.merge(c.set(), 1, Integer::sum);
            if (mode != Mode.SET || selectedSet == null || selectedSet.equals(c.set())) freshByRarity.merge(c.rarity().family, 1, Integer::sum);
        }
        renderSidebar(ctx, mouseX, mouseY, freshBySet);
        renderRarityTabs(ctx, mouseX, mouseY, freshByRarity);
        renderPriceRow(ctx, mouseX, mouseY);
        Catalog.Card hovered = titlesOpen ? null : renderGrid(ctx, mouseX, mouseY, t);
        if (titlesOpen) { renderGridFrameOnly(ctx); trackHover(null); }
        renderDetail(ctx, mouseX, mouseY, hovered, t);
        search.render(ctx, mouseX, mouseY, delta);
        setSearch.render(ctx, mouseX, mouseY, delta);
        minField.render(ctx, mouseX, mouseY, delta);
        maxField.render(ctx, mouseX, mouseY, delta);
        if (Hotspots.collecting()) { // 2.3.0: the four text boxes are controller targets (no per-frame work without a pad)
            for (EditBox f : new EditBox[]{search, setSearch, minField, maxField}) hot(ctx, f.getX(), f.getY(), f.getWidth(), f.getHeight());
        }
        if (titlesOpen) renderTitles(ctx, mouseX, mouseY);
        if (zoom.isOpen()) {
            Hotspots.cover(); // 2.3.0: the zoomed view covers the binder: no controller targets underneath
            zoom.render(ctx, width, height, realX, realY);
        }
    }

    /** 2.3.0: controller support: a custom click area drawn this frame (Ui.button / Ui.chip register themselves). */
    private void hot(GuiGraphics ctx, int x, int y, int w, int h) {
        if (w > 0 && h > 0 && Hotspots.collecting()) Hotspots.add(ctx, x, y, w, h);
    }

    // 1.4.0 (O, A1-03 / A3-10): what the screen derives from the collection is rebuilt only when it really changes.
    // ClientCollection.apply() replaces counts, wishlist and specials on every sync (with revision++) and nothing edits
    // them in place, so their identities plus the revision and the catalog version are a complete stamp; it replaces the
    // per-frame hashing of every owned entry. sessionNew only changes through add / removeIf / retainAll (TrackedSet).
    private int stRev = Integer.MIN_VALUE, stCounts, stWish, stSpecials, stCatalog = -1, stNewMods = -1;
    /** Bumped whenever the collection stamp changed (keys the caches below). */
    private int collGen;
    /** Owned cards (count > 0) per set id, and the «Closest to completion» list (sorted), as of collGen. */
    private final Map<String, Integer> ownedBySet = new HashMap<>();
    private record Near(Catalog.CardSet set, int own, int total) {}
    private List<Near> nearSets = List.of();
    private int ownedGen = -1;
    /** Copies in the selection (renderSelectionControls), as of (selection.mods(), collGen). */
    private int copiesMods = -1, copiesGen = -1, copies;

    private void checkStamp() {
        int rev = ClientCollection.revision, counts = System.identityHashCode(ClientCollection.counts),
                wish = System.identityHashCode(ClientCollection.wishlist), specials = System.identityHashCode(ClientCollection.specials),
                cat = Catalog.version();
        if (rev != stRev || counts != stCounts || wish != stWish || specials != stSpecials || cat != stCatalog) {
            stRev = rev;
            stCounts = counts;
            stWish = wish;
            stSpecials = specials;
            stCatalog = cat;
            collGen++;
            dirty = true;
            selection.removeIf(k -> ClientCollection.count(k) <= 0); // taken out / no longer owned (only a sync changes counts)
        }
        if (sortMode == 3 && RecentObtained.version() != recentVersion) dirty = true; // 2.0.0: new arrivals move to the front
        int newMods = mode == Mode.NEW ? sessionNew.mods() : -1; // «New» lists sessionNew
        if (newMods != stNewMods) {
            stNewMods = newMods;
            dirty = true;
        }
    }

    /** Owned cards in a set (count > 0), from one pass over counts per collection change. */
    private int ownedIn(Catalog.CardSet s) {
        ensureOwned();
        return ownedBySet.getOrDefault(s.id(), 0);
    }

    private void ensureOwned() {
        if (ownedGen == collGen) return;
        ownedGen = collGen;
        ownedBySet.clear();
        // each owned key is at most one catalog card: this equals counting the set's cards with count > 0
        for (Map.Entry<String, Integer> e : ClientCollection.counts.entrySet()) {
            if (e.getValue() == null || e.getValue() <= 0) continue;
            Catalog.Card c = Catalog.card(e.getKey());
            if (c != null) ownedBySet.merge(c.set(), 1, Integer::sum);
        }
        List<Near> near = new ArrayList<>();
        for (Catalog.CardSet s : Catalog.sets()) {
            int own = ownedBySet.getOrDefault(s.id(), 0);
            if (own > 0 && own < s.cards().size()) near.add(new Near(s, own, s.cards().size()));
        }
        near.sort(Comparator.<Near>comparingDouble(n -> -n.own() / (double) n.total()).thenComparingInt(n -> n.total() - n.own()));
        nearSets = near;
    }

    /** 1.2 (X1): cached header stats (see renderHeader). */
    private long headerKey, headerValue;
    private int headerOwned = -1;

    private void renderHeader(GuiGraphics ctx, int mouseX, int mouseY) {
        // emblem
        StylePainter.circle(ctx, px + 18, py + 16, 8, 0xFF151515);
        StylePainter.circle(ctx, px + 18, py + 16, 7, 0xFFE8463C);
        ctx.fill(px + 11, py + 16, px + 26, py + 23, 0xFFF5F5F5);
        ctx.fill(px + 11, py + 15, px + 26, py + 17, 0xFF151515);
        StylePainter.circle(ctx, px + 18, py + 16, 2, 0xFFF5F5F5);
        // 2.1.1: title and owner line stop before the search box (at a GUI width of 320 the box starts ~84 px after the
        // title, and the bold "General Binder" / "Binder General" is ~98 px): cut with "…", full text as the tooltip
        int titleMax = search.getX() - 6 - (px + 32);
        Component gTitle = Component.translatable("tcgshop.binder.general");
        String owner = minecraft != null && minecraft.player != null ? minecraft.player.getName().getString() : "";
        Component ofLine = Component.translatable("tcgshop.binder.of", owner);
        String gShown = Ui.ellipsis(gTitle.getString(), titleMax - gTitle.getString().length()); // bold: +1 px per letter
        ctx.drawString(font, Component.literal(gShown).withStyle(ChatFormatting.BOLD), px + 32, py + 8, Ui.GOLD);
        String ofShown = Ui.ellipsis(ofLine.getString(), titleMax);
        ctx.drawString(font, ofShown, px + 32, py + 19, 0xFFE8C8C0, false);
        boolean cut = !gShown.equals(gTitle.getString()) || !ofShown.equals(ofLine.getString());
        if (cut) hot(ctx, px + 32, py + 6, titleMax, 22); // 2.3.0: the full title is a hover tooltip
        if (cut && Ui.in(mouseX, mouseY, px + 32, py + 6, titleMax, 22))
            setTooltipForNextRenderPass(List.of(gTitle.getVisualOrderText(), ofLine.getVisualOrderText()));

        int total = Catalog.totalCards();
        // 1.2 (X1): owned cards and collection value are summed again only after a sync or a price change, not every frame
        // (pricing every owned card each frame was a big part of the binder's lag with thousands of cards)
        long hk = ((long) ClientCollection.revision * 31 + System.identityHashCode(ClientCollection.counts)) * 31
                + System.identityHashCode(ClientCollection.specials);
        hk = hk * 31 + dev.tcgshop.pricing.PriceService.revision();
        if (hk != headerKey || headerOwned < 0) {
            int ow = 0;
            long val = 0;
            for (Map.Entry<String, Integer> e : ClientCollection.counts.entrySet()) {
                Catalog.Card c = Catalog.card(e.getKey());
                if (c == null) continue;
                ow++;
                val += PriceService.priceCd(c.stack()) * e.getValue();
            }
            for (int i = 0; i < ClientCollection.specials.size(); i++)
                val += PriceService.priceCd(ClientCollection.specials.get(i)) * ClientCollection.specialCounts.get(i);
            headerKey = hk;
            headerOwned = ow;
            headerValue = val;
        }
        int owned = headerOwned;
        long value = headerValue;
        // title button
        Component tb = Component.translatable("tcgshop.binder.title_button");
        int tbw = Ui.chipWidth(tb) + 4, tbx = px + pw - tbw - 10;
        Ui.button(ctx, tbx, py + 8, tbw, 16, tb, mouseX, mouseY, true, 0xFF8E44AD);
        areas.add(new Area(tbx, py + 8, tbw, 16, () -> titlesOpen = !titlesOpen));
        // stat pills
        String pct = String.format(Locale.ROOT, "%.1f%%", total == 0 ? 0 : owned * 100.0 / total);
        int x = tbx - 6;
        x = pill(ctx, x, py + 8, Component.literal("₽ " + PriceService.format(value)), 0xFF8A6A1C);
        x = pill(ctx, x, py + 8, Component.literal(pct), 0xFF2F6FB0);
        pill(ctx, x, py + 8, Component.literal(owned + "/" + total), 0xFF2E7D3A);
    }

    /** Right-aligned pill ending at x; returns the new x. */
    private int pill(GuiGraphics ctx, int right, int y, Component text, int color) {
        int w = font.width(text) + 10;
        int x = right - w;
        if (x < search.getX() + search.getWidth() + 6) return right;
        Ui.roundGradient(ctx, x, y, w, 16, Ui.brighten(color, 20), Ui.darken(color, 20));
        Ui.outline(ctx, x, y, w, 16, 0xFF0B0C12);
        ctx.drawString(font, text, x + 5, y + 4, 0xFFFFFFFF, true);
        return x - 4;
    }

    private void renderSidebar(GuiGraphics ctx, int mouseX, int mouseY, Map<String, Integer> freshBySet) {
        if (closestDocked) { // 1.1: «Closest to completion» + reward, always on screen
            int cy = sideY + listH + 4;
            Ui.round(ctx, sideX, cy, sideW, CLOSEST_H, 0xFF12141F);
            ctx.enableScissor(sideX, cy, sideX + sideW, cy + CLOSEST_H);
            closestSets(ctx, mouseX, mouseY, sideX + 6, cy + 6, sideW - 12);
            ctx.disableScissor();
        }
        Ui.round(ctx, sideX, sideY, sideW, listH, 0xFF12141F);
        int rowH = SET_ROW_H;
        // 1.6.0: series headers + sets, built once per catalog / search / collapse change (ensureSideLines)
        ensureSideLines();
        int viewH = sideY + listH - listTop;
        sideScroll = Mth.clamp(sideScroll, 0, Math.max(0, sideTotal - viewH + 4));
        ctx.enableScissor(sideX, listTop, sideX + sideW, sideY + listH - 2);
        int y = listTop + 1 - (int) sideScroll;
        drawSpecialTab(ctx, Mode.SET, null, Component.translatable("tcgshop.binder.all_sets"), 0xFFE0B33C, sideX + 3, y, sideW - 6, rowH - 3, mouseX, mouseY,
                ClientCollection.fresh.size());
        y += rowH;
        drawSpecialTab(ctx, Mode.WISH, null, Component.translatable("tcgshop.binder.wishlist", ClientCollection.wishlist.size()), 0xFFFF6FA8,
                sideX + 3, y, sideW - 6, rowH - 3, mouseX, mouseY, 0);
        y += rowH;
        drawSpecialTab(ctx, Mode.NEW, null, Component.translatable("tcgshop.binder.new_cards"), 0xFFFFE066, sideX + 3, y, sideW - 6, rowH - 3,
                mouseX, mouseY, ClientCollection.fresh.size());
        y += rowH;
        int specialCopies = 0;
        for (int n : ClientCollection.specialCounts) specialCopies += n;
        drawSpecialTab(ctx, Mode.SPECIAL, null, Component.translatable("tcgshop.binder.specials", specialCopies), 0xFF7FE3FF, sideX + 3, y, sideW - 6, rowH - 3,
                mouseX, mouseY, 0);
        if (Ui.in(mouseX, mouseY, sideX + 3, y, sideW - 6, rowH - 3) && mouseY >= listTop && mouseY < sideY + listH)
            setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.specials_tip"));
        y += rowH + 6;
        if (sideLines.isEmpty()) {
            for (var line : font.split(Component.translatable("tcgshop.binder.set_search_none"), sideW - 12)) {
                ctx.drawString(font, line, sideX + 6, y + 2, Ui.MUTED, false);
                y += 10;
            }
        }
        Map<String, Integer> freshBySeries = null;
        // only the visible lines (binary search for the first one: ~270 lines with catalog 2.0)
        int first = firstVisibleLine(listTop - y - SET_ROW_H);
        for (int i = first; i < sideLines.size(); i++) {
            SetGroups.Line<Catalog.CardSet> line = sideLines.get(i);
            int ly = y + sideLineY[i];
            if (ly > sideY + listH) break;
            if (line.header()) {
                if (freshBySeries == null) freshBySeries = freshBySeries(freshBySet);
                drawSeriesHeader(ctx, line, sideX + 3, ly, sideW - 6, SERIES_H - 3, mouseX, mouseY,
                        line.collapsed() ? freshBySeries.getOrDefault(line.series(), 0) : 0);
                continue;
            }
            Catalog.CardSet s = line.set();
            drawSetTab(ctx, s, sideX + 3, ly, sideW - 6, rowH - 3, mouseX, mouseY, freshBySet.getOrDefault(s.id(), 0), ownedIn(s), s.cards().size());
        }
        ctx.disableScissor();
    }

    /** Index of the first side line whose offset is at least minOffset - one row (lines above it are off screen). */
    private int firstVisibleLine(int minOffset) {
        int lo = 0, hi = sideLineY.length;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (sideLineY[mid] < minOffset) lo = mid + 1;
            else hi = mid;
        }
        return Math.max(0, lo - 1);
    }

    /** «New» cards per series (only for collapsed headers: their sets' badges are hidden). freshBySet is small. */
    private static Map<String, Integer> freshBySeries(Map<String, Integer> freshBySet) {
        Map<String, Integer> out = new HashMap<>();
        for (Map.Entry<String, Integer> e : freshBySet.entrySet()) {
            Catalog.CardSet s = Catalog.set(e.getKey());
            if (s != null) out.merge(s.series(), e.getValue(), Integer::sum);
        }
        return out;
    }

    /** English fallback names of the series while the API's masterball.series.* keys are missing. */
    private static final Map<String, String> SERIES_FALLBACK = Map.ofEntries(
            Map.entry("wotc", "Wizards of the Coast"), Map.entry("ecard", "e-Card"), Map.entry("ex", "EX"),
            Map.entry("dp", "Diamond & Pearl"), Map.entry("pt", "Platinum"), Map.entry("hgss", "HeartGold & SoulSilver"),
            Map.entry("col", "Call of Legends"), Map.entry("bw", "Black & White"), Map.entry("xy", "XY"),
            Map.entry("sm", "Sun & Moon"), Map.entry("swsh", "Sword & Shield"), Map.entry("sv", "Scarlet & Violet"),
            Map.entry("me", "Mega Evolution"), Map.entry("promo", "Promos"), Map.entry("mcd", "McDonald's"),
            Map.entry("pop", "POP Series"), Map.entry("kits", "Trainer Kits"), Map.entry("pocket", "TCG Pocket"),
            Map.entry("other", "Other"));

    private static Component seriesName(String key) {
        return Component.translatableWithFallback("masterball.series." + key, SERIES_FALLBACK.getOrDefault(key, key));
    }

    /** 1.6.0: a collapsible series header of the set list (click: open / close; Shift+click: only this one). */
    private void drawSeriesHeader(GuiGraphics ctx, SetGroups.Line<Catalog.CardSet> line, int x, int y, int w, int h, int mx, int my, int fresh) {
        boolean hover = Ui.in(mx, my, x, y, w, h) && my >= listTop && my < sideY + listH;
        Ui.roundGradient(ctx, x, y, w, h, hover ? 0xFF3A3150 : 0xFF2A2F44, hover ? 0xFF2A2440 : 0xFF1F2333);
        ctx.drawString(font, line.collapsed() ? "▸" : "▾", x + 3, y + (h - 8) / 2, Ui.GOLD, false);
        String cnt = String.valueOf(line.count());
        int cw = font.width(cnt);
        ctx.drawString(font, cnt, x + w - cw - 4, y + (h - 8) / 2, Ui.MUTED, false);
        int tx = x + 12, tw = w - (tx - x) - cw - 8;
        ctx.drawString(font, Ui.ellipsis(seriesName(line.series()).getString(), tw), tx, y + (h - 8) / 2, Ui.GOLD, false);
        if (fresh > 0) Ui.badge(ctx, x + w - cw - 10, y + 1, fresh);
        if (hover) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.series_tip"));
        String series = line.series();
        sideArea(ctx, x, y, w, h, () -> toggleSeries(series));
    }

    private void drawSpecialTab(GuiGraphics ctx, Mode m, String id, Component label, int accent, int x, int y, int w, int h, int mx, int my, int fresh) {
        boolean sel = mode == m && (m != Mode.SET || selectedSet == null);
        boolean hover = Ui.in(mx, my, x, y, w, h) && my >= listTop && my < sideY + listH;
        Ui.roundGradient(ctx, x, y, w, h, sel ? withAlpha(accent, 0.55f) : hover ? 0xFF30354B : 0xFF1F2333, sel ? withAlpha(accent, 0.3f) : 0xFF181B28);
        Ui.outline(ctx, x, y, w, h, sel ? accent : 0xFF2B3045);
        Ui.text(ctx, label, x, y, w, h, 0xFFFFFFFF, true);
        if (fresh > 0 && m == Mode.SET) Ui.badge(ctx, x + w - 6, y + 1, fresh);
        String key = switch (m) {
            case SET -> "all";
            case NEW -> "new";
            case SPECIAL -> "special";
            default -> "wish";
        };
        sideArea(ctx, x, y, w, h, () -> {
            if (isDoubleClick(key) && m != Mode.WISH && m != Mode.SPECIAL) clearFresh("all");
            else { switchMode(m); selectedSet = null; selectedRarity = null; scroll = 0; dirty = true; }
        });
    }

    /**
     * Click area of a sidebar row, clipped to the visible set list (so it never covers the docked panel below). 2.3.0: also
     * a controller target.
     */
    private void sideArea(GuiGraphics ctx, int x, int y, int w, int h, Runnable action) {
        int top = Math.max(y, listTop), bottom = Math.min(y + h, sideY + listH);
        if (bottom > top) {
            areas.add(new Area(x, top, w, bottom - top, action));
            hot(ctx, x, top, w, bottom - top);
        }
    }

    private void drawSetTab(GuiGraphics ctx, Catalog.CardSet set, int x, int y, int w, int h, int mx, int my, int fresh, int own, int total) {
        boolean sel = mode == Mode.SET && set.id().equals(selectedSet);
        boolean hover = Ui.in(mx, my, x, y, w, h) && my >= listTop && my < sideY + listH;
        Ui.roundGradient(ctx, x, y, w, h, sel ? 0xFF8A6A1C : hover ? 0xFF30354B : 0xFF1F2333, sel ? 0xFF5C4410 : 0xFF181B28);
        Ui.outline(ctx, x, y, w, h, sel ? Ui.GOLD : 0xFF2B3045);
        float pph = h - 4;
        Draw.pack(ctx, set.packTexture(), set.packStack(), x + 3, y + 2, pph * Draw.PACK_RATIO, pph, 1f);
        int tx = x + 6 + Math.round(pph * Draw.PACK_RATIO), tw = w - (tx - x) - 4;
        Component name = set.name();
        float s = Math.min(1f, tw / (float) Math.max(1, font.width(name)));
        s = Math.max(0.65f, s);
        var m = ctx.pose();
        m.pushPose();
        m.translate(tx, y + 3, 0);
        m.scale(s, s, 1);
        ctx.drawString(font, Ui.ellipsis(name.getString(), (int) (tw / s)), 0, 0, Ui.TEXT, true);
        m.popPose();
        Ui.progress(ctx, tx, y + h - 8, tw - 22, 5, total == 0 ? 0 : own / (float) total, own == total ? 0xFF43C463 : 0xFF3A7BD5);
        String pct = (total == 0 ? 0 : own * 100 / total) + "%";
        m.pushPose();
        m.translate(x + w - 3 - font.width(pct) * 0.7f, y + h - 9, 0);
        m.scale(0.7f, 0.7f, 1);
        ctx.drawString(font, pct, 0, 0, own == total ? 0xFF43C463 : Ui.MUTED, false);
        m.popPose();
        if (fresh > 0) Ui.badge(ctx, x + w - 6, y + 1, fresh);
        if (hover) setTooltipForNextRenderPass(Component.literal(set.name().getString() + "  ·  " + own + "/" + total));
        String tabKey = "set:" + set.id();
        sideArea(ctx, x, y, w, h, () -> {
            if (isDoubleClick(tabKey)) clearFresh(tabKey);
            else { switchMode(Mode.SET); selectedSet = set.id(); selectedRarity = null; scroll = 0; dirty = true; }
        });
    }

    private void renderRarityTabs(GuiGraphics ctx, int mouseX, int mouseY, Map<Rarity.Family, Integer> freshByRarity) {
        int y = py + 38, h = 16;
        List<Component> labels = new ArrayList<>();
        labels.add(Component.translatable("tcgshop.binder.all_rarities"));
        for (Rarity.Family r : RARITY_TABS) labels.add(r.shortName());
        Component missing = Component.translatable(showMissing ? "tcgshop.binder.missing_on" : "tcgshop.binder.missing_off");
        int missW = mode == Mode.SET ? Ui.chipWidth(missing) : 0;
        // 2.0.0: «Duplicates» and «♥ Missing» chips at the right of the row
        Component dupes = Component.translatable("tcgshop.binderui.dupes");
        Component wishMissing = Component.translatable("tcgshop.binderui.wish_missing");
        int dupW = Ui.chipWidth(dupes), wmW = mode == Mode.SET ? Ui.chipWidth(wishMissing) : 0;
        int extraW = dupW + 3 + (wmW > 0 ? wmW + 3 : 0);
        // 2.1.1: the rarity chips share exactly the room left (UiLayout.fitWidths: shrink toward RARITY_MIN_W, labels
        // scale down, the full name is the tooltip); the old max(24, ...) floor pushed them over the chips at the right.
        // With extrasRow the right-hand chips are drawn one row lower and the rarity chips get the whole width.
        int extraRowDy = extrasRow ? EXTRAS_ROW_H : 0;
        if (extrasRow) { // 2.1.1: on their own row the three chips still share gridW (154 px at GUI 320 wide: labels scale down)
            int[] ew = dev.tcgshop.client.layout.UiLayout.fitWidths(gridW, 3, new int[]{missW, wmW, dupW},
                    new int[]{Math.min(missW, 40), Math.min(wmW, 40), Math.min(dupW, 40)});
            missW = ew[0];
            wmW = ew[1];
            dupW = Math.max(ew[2], Math.min(dupW, 40));
        }
        int rarAvail = extrasRow ? gridW : gridW - missW - extraW - 6;
        int[] pref = new int[labels.size()], mins = new int[labels.size()];
        for (int i = 0; i < labels.size(); i++) { pref[i] = Ui.chipWidth(labels.get(i)); mins[i] = Math.min(pref[i], RARITY_MIN_W); }
        int[] rw = dev.tcgshop.client.layout.UiLayout.fitWidths(rarAvail, 3, pref, mins);
        int x = gridX;
        int totalFresh = 0;
        for (int v : freshByRarity.values()) totalFresh += v;
        for (int i = 0; i < labels.size(); i++) {
            int w = rw[i];
            if (w <= 0) continue;
            Rarity.Family r = i == 0 ? null : RARITY_TABS[i - 1];
            boolean sel = selectedRarity == r;
            int accent = r == null ? 0xFFCCCCCC : r.color;
            Ui.chip(ctx, x, y, w, h, labels.get(i), sel, Ui.in(mouseX, mouseY, x, y, w, h), accent, r == null ? totalFresh : freshByRarity.getOrDefault(r, 0));
            if (r != null && Ui.in(mouseX, mouseY, x, y, w, h)) setTooltipForNextRenderPass(r.displayName());
            else if (r == null && w < pref[i] && Ui.in(mouseX, mouseY, x, y, w, h)) setTooltipForNextRenderPass(labels.get(i)); // 2.1.1
            String key = r == null ? (mode == Mode.SET && selectedSet != null ? "set:" + selectedSet : "all") : "rarity:" + r.key;
            areas.add(new Area(x, y, w, h, () -> {
                if (isDoubleClick("r:" + key)) clearFresh(key);
                else { selectedRarity = r; dirty = true; scroll = 0; }
            }));
            x += w + 3;
        }
        y += extraRowDy; // 2.1.1: own row on narrow panels
        if (mode == Mode.SET) {
            int tx = gridX + gridW - missW;
            Ui.chip(ctx, tx, y, missW, h, missing, false, Ui.in(mouseX, mouseY, tx, y, missW, h), 0xFF7A7A90, 0);
            areas.add(new Area(tx, y, missW, h, () -> { showMissing = !showMissing; dirty = true; }));
        }
        // 2.0.0: duplicates filter and «wishlist missing»
        int ex = gridX + gridW - missW - (missW > 0 ? 3 : 0);
        if (wmW > 0) {
            ex -= wmW;
            boolean hoverW = Ui.in(mouseX, mouseY, ex, y, wmW, h);
            Ui.chip(ctx, ex, y, wmW, h, wishMissing, false, hoverW, 0xFFFF6FA8, 0);
            areas.add(new Area(ex, y, wmW, h, this::wishlistMissing));
            if (hoverW) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.wish_missing_tip"));
            ex -= 3;
        }
        ex -= dupW;
        boolean hoverD = Ui.in(mouseX, mouseY, ex, y, dupW, h);
        Ui.chip(ctx, ex, y, dupW, h, dupes, dupesOnly, hoverD, 0xFFE0B33C, 0);
        areas.add(new Area(ex, y, dupW, h, () -> { dupesOnly = !dupesOnly; dirty = true; scroll = 0; }));
        if (hoverD) setTooltipForNextRenderPass(Component.translatable("tcgshop.binderui.dupes_tip"));
    }

    /**
     * 2.0.0: «♥ Missing»: every card you don't own in the open set (rarity tab applied), or in the view when no set is
     * open, goes to the wishlist (server WISH_MANY, at most 500 per click).
     */
    private void wishlistMissing() {
        List<String> ids = new ArrayList<>();
        Catalog.CardSet s = mode == Mode.SET && selectedSet != null ? Catalog.set(selectedSet) : null;
        Iterable<Catalog.Card> source = s != null ? s.cards() : visible;
        for (Catalog.Card c : source) {
            if (c.key().startsWith("#")) continue;
            if (selectedRarity != null && c.rarity().family != selectedRarity) continue;
            if (ClientCollection.count(c.key()) > 0 || ClientCollection.wishlist.contains(c.key())) continue;
            ids.add(c.key());
            if (ids.size() >= dev.tcgshop.binder.BinderUi.MAX_IDS_PER_ACTION) break;
        }
        if (ids.isEmpty()) {
            if (minecraft != null && minecraft.player != null)
                minecraft.player.displayClientMessage(Component.translatable(s == null && !showMissing ? "tcgshop.binderui.wish_missing_none_hint"
                        : "tcgshop.binderui.wish_missing_none"), true);
            return;
        }
        ClientCollection.action(BinderActionPayload.WISH_MANY, String.join(",", ids), 0);
    }

    /** Price row (1.0): preset range, min / max fields (drawn by the widgets) and sort. */
    private void renderPriceRow(GuiGraphics ctx, int mouseX, int mouseY) {
        int h = 14, pw0 = presetW();
        Component label = Component.translatable("tcgshop.binder.price", presetLabel(pricePreset));
        boolean hoverP = Ui.in(mouseX, mouseY, gridX, priceY, pw0, h);
        Ui.chip(ctx, gridX, priceY, pw0, h, label, pricePreset != 0, hoverP, 0xFFE0B33C, 0);
        areas.add(new Area(gridX, priceY, pw0, h, () -> {
            pricePreset = Math.floorMod(pricePreset + (hasShiftDown() ? -1 : 1), PRICE_PRESETS.length);
            dirty = true;
            scroll = 0;
        }));
        if (hoverP) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.price_tip"));
        int sx = maxField.getX() + maxField.getWidth() + 3, sw = gridX + gridW - sx;
        // 1.6.0: cell size chip (S / M / L) at the end of the row; the sort chip keeps the rest
        Component size = Component.translatable("tcgshop.binder.cell_size", Component.translatable("tcgshop.binder.cell_size." + cellSize));
        int zw = Ui.chipWidth(size);
        if (sw - zw - 3 >= 24) {
            int zx = gridX + gridW - zw;
            boolean hoverZ = Ui.in(mouseX, mouseY, zx, priceY, zw, h);
            Ui.chip(ctx, zx, priceY, zw, h, size, cellSize != 1, hoverZ, 0xFF7A7A90, 0);
            areas.add(new Area(zx, priceY, zw, h, () -> cycleCellSize(hasShiftDown())));
            if (hoverZ) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.cell_size_tip"));
            sw -= zw + 3;
        }
        if (sw >= 24) {
            Component sort = Component.translatable("tcgshop.binder.sort", sortMode == 3 ? Component.translatable("tcgshop.binderui.sort_recent")
                    : Component.translatable("tcgshop.binder.sort." + sortMode)); // 2.0.0: + recently obtained
            boolean hoverS = Ui.in(mouseX, mouseY, sx, priceY, sw, h);
            Ui.chip(ctx, sx, priceY, sw, h, sort, sortMode != 0, hoverS, 0xFF3A7BD5, 0);
            areas.add(new Area(sx, priceY, sw, h, () -> { sortMode = (sortMode + 1) % 4; dirty = true; scroll = 0; }));
        }
        if (Ui.in(mouseX, mouseY, minField.getX(), priceY, maxField.getX() + maxField.getWidth() - minField.getX(), h))
            setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.price_minmax_tip"));
    }

    private static Component presetLabel(int i) {
        if (i == 0) return Component.translatable("tcgshop.binder.price_any");
        long lo = PRICE_PRESETS[i][0], hi = PRICE_PRESETS[i][1];
        if (lo == 0) return Component.literal("< " + shortNum(hi + 1));
        if (hi == Long.MAX_VALUE) return Component.literal(shortNum(lo) + "+");
        return Component.literal(shortNum(lo) + "–" + shortNum(hi + 1));
    }

    private static String shortNum(long v) {
        if (v >= 1_000_000 && v % 1_000_000 == 0) return v / 1_000_000 + "M";
        if (v >= 1_000 && v % 1_000 == 0) return v / 1_000 + "K";
        return String.valueOf(v);
    }

    private void renderGridFrameOnly(GuiGraphics ctx) {
        Ui.round(ctx, gridX, gridY, gridW, gridH, 0xFF10121B);
    }

    private Catalog.Card renderGrid(GuiGraphics ctx, int mouseX, int mouseY, double t) {
        Ui.round(ctx, gridX, gridY, gridW, gridH, 0xFF10121B);
        if (rows.isEmpty()) {
            String key = mode == Mode.WISH ? "tcgshop.binder.empty_wish" : mode == Mode.NEW ? "tcgshop.binder.empty_new"
                    : mode == Mode.SPECIAL ? "tcgshop.binder.empty_special" : "tcgshop.binder.empty";
            int y = gridY + gridH / 2 - 10;
            for (var line : font.split(Component.translatable(key), gridW - 30)) {
                ctx.drawCenteredString(font, line, gridX + gridW / 2, y, Ui.MUTED);
                y += 10;
            }
            trackHover(null);
            return null;
        }
        Catalog.Card hovered = null;
        int hx = 0, hy = 0;
        ctx.enableScissor(gridX + 1, gridY + 1, gridX + gridW - 1, gridY + gridH - 1);
        int baseY = gridY + 5 - (int) scroll;
        poolUsed = 0;
        batch.clear();
        for (Row row : rows) {
            int y = baseY + row.y;
            if (y + row.h < gridY || y > gridY + gridH) continue;
            if (row.cards == null) {
                drawBatch(ctx, t); // the cells above are drawn before the header, as before
                Ui.roundGradient(ctx, gridX + 4, y + 1, gridW - 8, HEADER_H - 4, 0xFF2A2F44, 0xFF1F2333);
                if (row.set == null) { // 2.0.0: the flat «recently obtained» list
                    ctx.drawString(font, Component.translatable("tcgshop.binderui.recent_header").withStyle(ChatFormatting.BOLD), gridX + 9, y + 5, Ui.GOLD);
                    Component sum = Component.translatable("tcgshop.binder.price_summary", row.matched, PriceService.format(row.value));
                    ctx.drawString(font, sum, gridX + gridW - font.width(sum) - 10, y + 5, Ui.MUTED);
                    continue;
                }
                ctx.drawString(font, row.set.name().copy().withStyle(ChatFormatting.BOLD), gridX + 9, y + 5, Ui.GOLD);
                if (layoutPriceFiltered || mode == Mode.SPECIAL) { // summary of what the filter shows within this pack
                    Component sum = Component.translatable("tcgshop.binder.price_summary", row.matched, PriceService.format(row.value));
                    int sw = font.width(sum);
                    ctx.drawString(font, sum, gridX + gridW - sw - 10, y + 5, Ui.MUTED);
                    continue;
                }
                int own = ownedIn(row.set);
                int total = row.set.cards().size();
                String prog = own + " / " + total;
                int pwd = font.width(prog);
                ctx.drawString(font, prog, gridX + gridW - pwd - 76, y + 5, own == total ? 0xFF43C463 : Ui.MUTED);
                Ui.progress(ctx, gridX + gridW - 70, y + 6, 60, 6, total == 0 ? 0 : own / (float) total, own == total ? 0xFF43C463 : 0xFF3A7BD5);
                continue;
            }
            int x = gridX + 7;
            for (Catalog.Card c : row.cards) {
                boolean hover = Ui.in(mouseX, mouseY, x, y, cellW, cellH) && Ui.in(mouseX, mouseY, gridX, gridY, gridW, gridH);
                if (hover) { hovered = c; hx = x; hy = y; }
                else {
                    Cell k = cell(c, x, y);
                    if (glows(k)) drawBatch(ctx, t); // a glow only covers the cells drawn before it, as before
                    batch.add(k);
                }
                String key = c.key();
                if (y >= gridY - cellH && y <= gridY + gridH) {
                    areas.add(new Area(x, Math.max(y, gridY), cellW, Math.min(cellH, gridY + gridH - Math.max(y, gridY)), () -> clickCell(key)));
                    int ht = Math.max(y, gridY);
                    hot(ctx, x, ht, cellW, Math.min(y + cellH, gridY + gridH) - ht); // 2.3.0: the visible part of the cell
                }
                x += cellW + GAP;
            }
        }
        drawBatch(ctx, t);
        trackHover(hovered == null ? null : hovered.key());
        if (hovered != null) drawCell(ctx, hovered, hx, hy - 2, true, t); // on top, raised
        ctx.disableScissor();
        if (contentHeight > gridH) {
            int barH = Math.max(16, gridH * gridH / contentHeight);
            int barY = gridY + (int) ((gridH - barH) * (scroll / Math.max(1, contentHeight - gridH + 8)));
            Ui.round(ctx, gridX + gridW - 5, barY, 3, barH, 0x99FFFFFF);
        }
        return hovered;
    }

    /**
     * 1.4.0 (O, A1-04): a grid cell of this frame (pooled) with the per-cell state drawCell used to compute inline. The
     * visible cells are drawn in batches: every underlay (glow, drop shadow), one flush, all the card faces back to back
     * (no flush per face), then every overlay. Cells never overlap each other (shadows reach 2-3 px into the 5 px gap,
     * outlines 1 px), so only the glow halos care about the order: a glowing cell starts a new batch, so its halo covers
     * the cells drawn before it and lies under the ones after it, exactly as when each cell was drawn on its own. Section
     * headers end the batch too, and the hovered cell is still drawn last.
     */
    private static final class Cell {
        Catalog.Card c;
        int x, y, count;
        boolean fresh;
        float freshA;
        // 1.5.0: the labels this pooled cell drew last and their widths, reused while the count / card and the text
        // generation (language, fonts) stay the same: the same cells come back to the same pool slots frame after frame
        int textGen = Integer.MIN_VALUE, countFor = -1, countW, numW;
        String countText, numText;
        Catalog.Card numFor;

        void checkTextGen() {
            int g = dev.tcgshop.client.render.RenderCaches.gen();
            if (g != textGen) {
                textGen = g;
                countFor = -1;
                numFor = null;
            }
        }
    }

    private final List<Cell> cellPool = new ArrayList<>();
    private final List<Cell> batch = new ArrayList<>();
    private int poolUsed;

    private Cell cell(Catalog.Card c, int x, int y) {
        if (poolUsed == cellPool.size()) cellPool.add(new Cell());
        Cell k = cellPool.get(poolUsed++);
        k.c = c;
        k.x = x;
        k.y = y;
        k.count = ClientCollection.count(c.key());
        k.fresh = ClientCollection.fresh.contains(c.key());
        k.freshA = k.fresh ? 1f : fadeAlpha(c.key()); // «new» glow (fades out after it is seen); once per cell and frame
        return k;
    }

    private static boolean glows(Cell k) {
        return k.count > 0 && k.freshA > 0;
    }

    private void drawBatch(GuiGraphics ctx, double t) {
        if (batch.isEmpty()) return;
        Draw.managed(ctx, () -> { // 1.5.0: every underlay (glow rings, shadows: fill-only) in one draw call
            for (Cell k : batch) drawUnder(ctx, k, t);
        });
        ctx.flush();
        for (Cell k : batch) if (k.count > 0) Draw.cardFaceNoFlush(ctx, k.c.texture(), k.c.stack(), k.x, k.y, cellW, cellH, 1f);
        for (Cell k : batch) drawOver(ctx, k, false, t);
        batch.clear();
    }

    private void drawCell(GuiGraphics ctx, Catalog.Card c, int x, int y, boolean hover, double t) {
        Cell k = cell(c, x, y);
        drawUnder(ctx, k, t);
        if (k.count > 0) Draw.cardFace(ctx, c.texture(), c.stack(), x, y, cellW, cellH, 1f);
        drawOver(ctx, k, hover, t);
    }

    /** What goes under the card face: the «new» glow and the drop shadow (owned cards only). */
    private void drawUnder(GuiGraphics ctx, Cell k, double t) {
        if (k.count <= 0) return;
        int x = k.x, y = k.y;
        if (k.freshA > 0) Draw.glow(ctx, x + cellW / 2f, y + cellH / 2f, cellW, cellH, 0xFFFFE066, (0.35f + 0.25f * (float) Math.sin(t * 5)) * k.freshA);
        ctx.fill(x + 2, y + 3, x + cellW + 2, y + cellH + 3, 0x77000000);
    }

    /** Everything over the card face (or the empty slot of a missing card). */
    private void drawOver(GuiGraphics ctx, Cell k, boolean hover, double t) {
        Catalog.Card c = k.c;
        int x = k.x, y = k.y, count = k.count;
        boolean fresh = k.fresh;
        float freshA = k.freshA;
        boolean selected = c.key().equals(selectedCard);
        boolean wish = ClientCollection.wishlist.contains(c.key());
        boolean picked = selection.contains(c.key());
        if (count > 0) {
            if (hover && c.rarity().tier > 0) Draw.holo(ctx, x, y, cellW, cellH, c.rarity().tier, c.rarity().color, t, x + cellW / 2);
            if (c.key().startsWith("#")) SpecialCards.badge(ctx, font, c.stack(), x, y, cellW);
            Ui.outline(ctx, x, y, cellW, cellH, selected ? 0xFFFFFFFF : c.rarity().tier > 0 ? c.rarity().color : 0xFF000000);
            if (count > 1) {
                k.checkTextGen();
                if (k.countFor != count) { // 1.5.0: cached in the pooled cell
                    k.countText = CellLabels.count(count);
                    k.countW = font.width(k.countText);
                    k.countFor = count;
                }
                String s = k.countText;
                int w = k.countW + 3;
                ctx.fill(x + cellW - w, y + cellH - 9, x + cellW, y + cellH, 0xCC000000);
                ctx.drawString(font, s, x + cellW - w + 2, y + cellH - 8, 0xFFFFFFFF, false);
            }
            if (freshA > 0.05f) ctx.drawString(font, "★", x + 2, y + 2, withAlpha(0xFFFFE066, (0.6f + 0.4f * (float) Math.sin(t * 6)) * freshA), true);
            if (fresh && hover && c.key().equals(hoverKey)) { // «seen» bar while you keep hovering
                float p = Math.min(1f, (System.currentTimeMillis() - hoverSince) / (float) SEEN_HOVER_MS);
                ctx.fill(x + 1, y + cellH - 3, x + 1 + Math.round((cellW - 2) * p), y + cellH - 1, 0xFFFFE066);
            }
            if (picked) { // multi-select mark
                ctx.fill(x, y, x + cellW, y + cellH, 0x403A7BD5);
                Ui.outline(ctx, x - 1, y - 1, cellW + 2, cellH + 2, Ui.GOLD);
                ctx.fill(x + cellW - 10, y + 1, x + cellW - 1, y + 10, 0xE0101018);
                ctx.drawString(font, "✔", x + cellW - 9, y + 2, Ui.GOLD, false);
            }
        } else {
            Ui.roundGradient(ctx, x, y, cellW, cellH, 0xFF22263A, 0xFF181B28);
            Ui.outline(ctx, x, y, cellW, cellH, selected ? 0xFFFFFFFF : withAlpha(c.rarity().color, 0.45f));
            k.checkTextGen();
            if (k.numFor != c) { // 1.5.0: cached in the pooled cell
                k.numText = CellLabels.number(c.number());
                k.numW = font.width(k.numText);
                k.numFor = c;
            }
            String num = k.numText;
            ctx.drawString(font, num, x + (cellW - k.numW) / 2, y + cellH / 2 - 4, 0xFF6A6F8C, false);
            ctx.fill(x + 3, y + cellH - 5, x + cellW - 3, y + cellH - 3, withAlpha(c.rarity().color, 0.5f));
        }
        if (wish) ctx.drawString(font, "♥", x + cellW - 8, y + 2, 0xFFFF6FA8, true);
        if (hover) Ui.outline(ctx, x - 1, y - 1, cellW + 2, cellH + 2, 0xFFFFFFFF);
    }

    /**
     * 1.1: «Closest to completion»: the three unfinished sets with the highest share of cards owned (click one to open
     * it), and the reward for completing a set (Master Ball + CobbleDollars, as configured on the server). Returns the
     * next free y.
     */
    private int closestSets(GuiGraphics ctx, int mouseX, int mouseY, int x, int y, int w) {
        ensureOwned();
        List<Near> near = nearSets;
        ctx.drawString(font, Component.translatable("tcgshop.binder.closest").withStyle(ChatFormatting.BOLD), x, y, Ui.GOLD, false);
        y += 12;
        if (near.isEmpty()) {
            for (var line : font.split(Component.translatable("tcgshop.binder.closest_none"), w)) {
                ctx.drawString(font, line, x, y, Ui.MUTED, false);
                y += 10;
            }
        }
        for (int i = 0; i < Math.min(3, near.size()); i++) {
            Near n = near.get(i);
            int rowH = 22;
            boolean hover = Ui.in(mouseX, mouseY, x - 2, y - 1, w + 4, rowH);
            Ui.round(ctx, x - 2, y - 1, w + 4, rowH, hover ? 0xFF2A3046 : 0xFF1A1D2B);
            String cnt = n.own() + "/" + n.total();
            ctx.drawString(font, (i + 1) + ".", x + 1, y + 2, 0xFFFFE066, false);
            ctx.drawString(font, Ui.ellipsis(n.set().name().getString(), w - 16 - font.width(cnt) - 6), x + 13, y + 2, Ui.TEXT, false);
            ctx.drawString(font, cnt, x + w - font.width(cnt), y + 2, 0xFF8BE08B, false);
            Ui.progress(ctx, x + 1, y + 13, w - 2, 5, n.own() / (float) n.total(), 0xFF3A7BD5);
            String id = n.set().id();
            areas.add(new Area(x - 2, y - 1, w + 4, rowH, () -> { switchMode(Mode.SET); selectedSet = id; selectedRarity = null; scroll = 0; dirty = true; }));
            hot(ctx, x - 2, y - 1, w + 4, rowH); // 2.3.0
            if (hover) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.closest_tip", n.total() - n.own()));
            y += rowH + 2;
        }
        long money = ClientCollection.rewardMoney, balls = ClientCollection.rewardBalls;
        if (money > 0 || balls > 0) {
            y += 2;
            Component reward = balls > 0 && money > 0 ? Component.translatable("tcgshop.binder.reward", balls, PriceService.format(money))
                    : balls > 0 ? Component.translatable("tcgshop.binder.reward_balls", balls)
                    : Component.translatable("tcgshop.binder.reward_money", PriceService.format(money));
            List<net.minecraft.util.FormattedCharSequence> lines = font.split(reward, w - 4);
            Ui.round(ctx, x - 2, y - 2, w + 4, lines.size() * 10 + 4, 0x664A3A10);
            for (var line : lines) {
                ctx.drawString(font, line, x, y, 0xFFFFD34D, false);
                y += 10;
            }
            y += 2;
        }
        return y;
    }

    private void renderDetail(GuiGraphics ctx, int mouseX, int mouseY, Catalog.Card hovered, double t) {
        Ui.round(ctx, detX, sideY, detW, sideH, 0xFF12141F);
        Catalog.Card c = hovered != null ? hovered : cardFor(selectedCard);
        int x = detX + 6, w = detW - 12;
        int bottomH = selection.isEmpty() ? 20 : 66; // multi-select controls above the deposit button (2.0.0: + social row)
        if (c == null) {
            // 1.1: the 3 sets closest to completion + the reward (here only when the sidebar has no room for them)
            int y = closestDocked ? sideY + 8 : closestSets(ctx, mouseX, mouseY, x, sideY + 8, w) + 4;
            for (String k : List.of("tcgshop.binder.tip1", "tcgshop.binder.tip2", "tcgshop.binder.tip3", "tcgshop.binder.tip4", "tcgshop.binder.tip5")) {
                for (var line : font.split(Component.translatable(k), w)) {
                    if (y > sideY + sideH - 30 - bottomH) break;
                    ctx.drawString(font, line, x, y, Ui.MUTED);
                    y += 10;
                }
                y += 6;
            }
        } else {
            boolean special = c.key().startsWith("#");
            int count = ClientCollection.count(c.key());
            int cw = Math.min(w, 100), ch = Math.round(cw / Draw.CARD_RATIO);
            // 2.1.1: the card is sized from what is really drawn under it (name lines, set, rarity, special lines, price,
            // count, wishlist and take buttons) and from the controls that are really stacked over the deposit button
            // (the select-all row is always there: 19 px; with a selection +2 rows and the info line: 67 px). The old
            // fixed budget ignored a 2-3 line name and the select-all row, so on GUI heights of 240-270 the "Take" buttons
            // were drawn over "Select all" / the selection buttons.
            int nameLines = font.split(c.name(), w).size();
            int specialLines = special ? SpecialCards.lines(c.stack()).size() : 0;
            int belowH = 10 + nameLines * 10 + 20 + specialLines * 10 + 10 + 13 + (special ? 0 : 18) + 15 + 2;
            int controlsTop = sideY + sideH - 22 - (selection.isEmpty() ? 21 : 69);
            int fitH = dev.tcgshop.client.layout.UiLayout.detailCardH(ch, sideY + 8, controlsTop, belowH, 20);
            if (fitH < ch) { ch = fitH; cw = Math.round(ch * Draw.CARD_RATIO); }
            int cx = detX + (detW - cw) / 2, cy = sideY + 8;
            if (ch <= 0) { cy = sideY - 2; cw = 0; } // no room for the picture: the text starts at the top
            else if (count > 0) {
                if (c.rarity().tier > 0) Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw, ch, c.rarity().color, 0.3f);
                ctx.fill(cx + 3, cy + 4, cx + cw + 3, cy + ch + 4, 0x77000000);
                Draw.cardFace(ctx, c.texture(), c.stack(), cx, cy, cw, ch, 1f);
                if (c.rarity().tier > 0) Draw.holo(ctx, cx, cy, cw, ch, c.rarity().tier, c.rarity().color, t, mouseX);
            } else {
                Draw.cardFace(ctx, c.texture(), c.stack(), cx, cy, cw, ch, 1f);
                ctx.fill(cx, cy, cx + cw, cy + ch, 0xC0101018); // veiled: you don't own it yet
                Ui.outline(ctx, cx, cy, cw, ch, withAlpha(c.rarity().color, 0.5f));
                Ui.text(ctx, Component.translatable("tcgshop.binder.not_owned"), cx, cy + ch / 2 - 6, cw, 12, 0xFFDDDDDD, true);
            }
            // click on the large card = view it zoomed in
            boolean overCard = !titlesOpen && Ui.in(mouseX, mouseY, cx, cy, cw, ch);
            if (overCard) Ui.outline(ctx, cx - 1, cy - 1, cw + 2, ch + 2, 0xFFFFFFFF);
            final Catalog.Card zc = c;
            final boolean zOwned = count > 0;
            areas.add(new Area(cx, cy, cw, ch, () -> zoom.open(zc, zOwned, zoomContext(zc))));
            hot(ctx, cx, cy, cw, ch); // 2.3.0: click = zoom
            if (ch > 0) Draw.scaledCentered(ctx, Component.translatable("tcgshop.binder.zoom_hint"), cx + cw / 2f, cy + ch + 2, 0.7f, overCard ? Ui.GOLD : Ui.MUTED);
            int y = cy + ch + 10;
            for (var line : font.split(c.name(), w)) {
                ctx.drawString(font, line, x, y, Ui.TEXT);
                y += 10;
            }
            // 2.1.1: set and rarity names cut to the column (a 50-62 px column at GUI 320-427 wide; long set names ran
            // over the grid)
            ctx.drawString(font, Ui.ellipsis(Component.translatable("masterball.set." + c.set()).getString(), w), x, y, Ui.MUTED, false);
            y += 10;
            ctx.drawString(font, Ui.ellipsis(c.rarity().displayName().getString(), w), x, y, c.rarity().color);
            y += 10;
            if (special) for (Component line : SpecialCards.lines(c.stack())) {
                ctx.drawString(font, line, x, y, 0xFFFFFFFF);
                y += 10;
            }
            long now = PriceService.priceCd(c.stack());
            long week = PriceService.priceCdOnDay(c.id(), c.rarity(), Math.max(0, PriceService.marketDay() - 7));
            long weekNow = PriceService.priceCd(c.id(), c.rarity());
            double ch7 = week == 0 ? 0 : (weekNow - week) * 100.0 / week; // trend of the card itself (variants follow it)
            String nowText = PriceService.format(now);
            ctx.drawString(font, Component.literal(nowText), x, y, Ui.GOLD);
            String trend = String.format(Locale.ROOT, "%+.1f%%", ch7);
            // 2.1.1: the 7-day trend only when it does not run into the price (narrow detail column)
            if (font.width(nowText) + 4 + font.width(trend) <= w) ctx.drawString(font, trend, x + w - font.width(trend), y, ch7 >= 0 ? 0xFF6BE07B : 0xFFFF6B6B);
            y += 10;
            ctx.drawString(font, Component.translatable("tcgshop.binder.have", count), x, y, count > 0 ? 0xFF8BE08B : Ui.MUTED);
            y += 13;
            String key = c.key();
            if (!special) { // the wishlist is per card, not per variant / slab
                boolean wished = ClientCollection.wishlist.contains(key);
                Component wl = Component.translatable(wished ? "tcgshop.binder.wished" : "tcgshop.binder.wish");
                Ui.button(ctx, x, y, w, 15, wl, mouseX, mouseY, true, wished ? 0xFFB0306A : 0xFF4A3550);
                areas.add(new Area(x, y, w, 15, () -> ClientCollection.action(BinderActionPayload.WISH_TOGGLE, key, 0)));
                y += 18;
            }
            int bw = (w - 4) / 2;
            Ui.button(ctx, x, y, bw, 15, Component.translatable("tcgshop.binder.take1"), mouseX, mouseY, count > 0, 0xFF2F6FB0);
            if (count > 0) areas.add(new Area(x, y, bw, 15, () -> ClientCollection.action(BinderActionPayload.WITHDRAW, key, 1)));
            Ui.button(ctx, x + bw + 4, y, bw, 15, Component.translatable("tcgshop.binder.take_all"), mouseX, mouseY, count > 0, 0xFF2F6FB0);
            if (count > 0) areas.add(new Area(x + bw + 4, y, bw, 15, () -> ClientCollection.action(BinderActionPayload.WITHDRAW, key, count)));
        }
        int by = sideY + sideH - 22;
        renderSelectionControls(ctx, mouseX, mouseY, x, w, by);
        Ui.button(ctx, x, by, w, 18, Component.translatable("tcgshop.binder.deposit"), mouseX, mouseY, true, 0xFF3C8A4A);
        areas.add(new Area(x, by, w, 18, () -> ClientCollection.action(BinderActionPayload.DEPOSIT_ALL, "", 0)));
        if (Ui.in(mouseX, mouseY, x, by, w, 18)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.deposit_tip"));
    }

    /** Multi-select controls (1.0), stacked above the deposit button at y = by. */
    private void renderSelectionControls(GuiGraphics ctx, int mouseX, int mouseY, int x, int w, int by) {
        int bw = (w - 4) / 2, h = 15;
        int y = by - h - 4;
        Ui.button(ctx, x, y, bw, h, Component.translatable("tcgshop.binder.sel_all"), mouseX, mouseY, !visible.isEmpty(), 0xFF444A60);
        if (!visible.isEmpty()) areas.add(new Area(x, y, bw, h, this::selectAllVisible));
        if (Ui.in(mouseX, mouseY, x, y, bw, h)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.sel_all_tip"));
        boolean any = !selection.isEmpty();
        Ui.button(ctx, x + bw + 4, y, bw, h, Component.translatable("tcgshop.binder.sel_clear"), mouseX, mouseY, any, 0xFF444A60);
        if (any) areas.add(new Area(x + bw + 4, y, bw, h, selection::clear));
        if (!any) return;
        y -= h + 3;
        Ui.button(ctx, x, y, bw, h, Component.translatable("tcgshop.binder.sel_take1"), mouseX, mouseY, true, 0xFF2F6FB0);
        areas.add(new Area(x, y, bw, h, () -> takeSelected(false)));
        if (Ui.in(mouseX, mouseY, x, y, bw, h)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.sel_take1_tip"));
        Ui.button(ctx, x + bw + 4, y, bw, h, Component.translatable("tcgshop.binder.sel_take_all"), mouseX, mouseY, true, 0xFF2F6FB0);
        areas.add(new Area(x + bw + 4, y, bw, h, () -> takeSelected(true)));
        if (Ui.in(mouseX, mouseY, x + bw + 4, y, bw, h)) setTooltipForNextRenderPass(Component.translatable("tcgshop.binder.sel_take_all_tip"));
        // 2.0.0: Send (gift) / Offer (trade) / Deck
        y -= h + 3;
        int tw = (w - 6) / 3;
        for (int i = 0; i < 3; i++) {
            int bx = x + i * (tw + 3);
            Ui.button(ctx, bx, y, tw, h, Component.translatable(SOCIAL_KEYS[i]), mouseX, mouseY, true, SOCIAL_COLORS[i]);
            areas.add(new Area(bx, y, tw, h, socialActs[i]));
            if (Ui.in(mouseX, mouseY, bx, y, tw, h)) setTooltipForNextRenderPass(Component.translatable(SOCIAL_KEYS[i] + "_tip"));
        }
        if (copiesMods != selection.mods() || copiesGen != collGen) {
            copiesMods = selection.mods();
            copiesGen = collGen;
            int n = 0;
            for (String k : selection) n += ClientCollection.count(k);
            copies = n;
        }
        Component info = Component.translatable("tcgshop.binder.sel_info", selection.size(), copies);
        Draw.scaledCentered(ctx, info, x + w / 2f, y - 10, Math.min(1f, (w - 2f) / Math.max(1, font.width(info))), Ui.GOLD);
    }

    private void renderTitles(GuiGraphics ctx, int mouseX, int mouseY) {
        int w = Math.min(260, gridW - 20), h = Math.min(230, gridH - 10);
        int x = gridX + (gridW - w) / 2, y = gridY + 5;
        Ui.leather(ctx, x, y, w, h, 0xFF3A2650, 0xFF22162F);
        Ui.text(ctx, Component.translatable("tcgshop.binder.titles").withStyle(ChatFormatting.BOLD), x, y + 4, w, 12, Ui.GOLD, true);
        int ry = y + 22;
        List<String> options = new ArrayList<>();
        options.add("");
        options.addAll(ClientCollection.titles);
        if (ClientCollection.titles.isEmpty()) {
            for (var line : font.split(Component.translatable("tcgshop.binder.no_titles"), w - 16)) {
                ctx.drawString(font, line, x + 8, ry + 22, Ui.MUTED);
                ry += 10;
            }
        }
        // 2.7.2: the list scrolls (titles past the bottom of the panel could not be chosen)
        int top = ry, bottom = y + h - 24, max = Math.max(0, options.size() * 17 - 2 - (bottom - top));
        titlesScroll = net.minecraft.util.Mth.clamp(titlesScroll, 0, max);
        ctx.enableScissor(x, top, x + w, bottom);
        boolean inList = Ui.in(mouseX, mouseY, x, top, w, bottom - top);
        ry -= (int) titlesScroll;
        for (String opt : options) {
            if (ry >= bottom) break;
            if (ry + 15 <= top) { ry += 17; continue; }
            boolean sel = opt.equals(ClientCollection.title);
            Component label = opt.isEmpty() ? Component.translatable("tcgshop.binder.no_title") : Titles.display(opt);
            Ui.chip(ctx, x + 8, ry, w - 16, 15, label, sel, inList && Ui.in(mouseX, mouseY, x + 8, ry, w - 16, 15), 0xFFB983FF, 0);
            int ay = Math.max(ry, top), ah = Math.min(ry + 15, bottom) - ay;
            areas.add(new Area(x + 8, ay, w - 16, ah, () -> ClientCollection.action(BinderActionPayload.TITLE_SET, opt, 0)));
            ry += 17;
        }
        ctx.disableScissor();
        if (max > 0) {
            int track = bottom - top, bar = Math.max(14, track * track / (track + max)), by = top + (int) ((track - bar) * titlesScroll / max);
            ctx.fill(x + w - 5, top, x + w - 3, bottom, 0x33FFFFFF);
            ctx.fill(x + w - 5, by, x + w - 3, by + bar, 0xFFB983FF);
        }
        Ui.button(ctx, x + w - 58, y + h - 20, 50, 15, Component.translatable("gui.done"), mouseX, mouseY, true, 0xFF3C8A4A);
        areas.add(new Area(x + w - 58, y + h - 20, 50, 15, () -> titlesOpen = false));
    }

    // ------------------------------------------------------------------ multi-select

    /** Click on a cell: Shift = select the range from the last clicked card; otherwise show it in the detail panel. */
    private void clickCell(String key) {
        if (hasShiftDown() && anchorKey != null && !anchorKey.equals(key)) {
            selectRange(anchorKey, key);
            return;
        }
        selectedCard = key;
        anchorKey = key;
    }

    private void toggle(String key) {
        if (ClientCollection.count(key) <= 0) return; // only cards you have can be taken out
        if (!selection.remove(key)) selection.add(key);
    }

    private void selectRange(String from, String to) {
        int a = -1, b = -1;
        for (int i = 0; i < visible.size(); i++) {
            String k = visible.get(i).key();
            if (k.equals(from)) a = i;
            if (k.equals(to)) b = i;
        }
        if (a < 0 || b < 0) { toggle(to); anchorKey = to; return; }
        for (int i = Math.min(a, b); i <= Math.max(a, b); i++) {
            String k = visible.get(i).key();
            if (ClientCollection.count(k) > 0) selection.add(k);
        }
        anchorKey = to;
    }

    private void selectAllVisible() {
        for (Catalog.Card c : visible) if (ClientCollection.count(c.key()) > 0) selection.add(c.key());
    }

    /** 2.0.0: the selection's Send / Offer / Deck buttons. */
    private static final String[] SOCIAL_KEYS = {"tcgshop.binderui.sel_send", "tcgshop.binderui.sel_offer", "tcgshop.binderui.sel_deck"};
    private static final int[] SOCIAL_COLORS = {0xFFB0306A, 0xFF8E44AD, 0xFF3C8A4A};
    private final Runnable[] socialActs = {this::sendSelected, this::offerSelected, this::deckSelected};

    /** 2.0.0: binder keys of the selection that are still owned (card ids, "#" + signature for special copies). */
    private List<String> selectedKeys() {
        List<String> out = new ArrayList<>();
        for (String k : selection) if (ClientCollection.count(k) > 0) out.add(k);
        return out;
    }

    /** 2.0.0: gift the selected cards to a friend (friend picker, General Binder copies; daily limit on the server). */
    private void sendSelected() {
        List<String> keys = selectedKeys();
        keys.removeIf(k -> k.startsWith("#")); // 2.0.0: gifts take plain card ids only (special copies go through a trade)
        if (keys.isEmpty()) return;
        try { dev.tcgshop.social.friends.client.SocialClientApi.gift(keys); }
        catch (RuntimeException | LinkageError e) { dev.tcgshop.TcgShop.LOGGER.warn("Gift failed: {}", e.toString()); }
    }

    /** 2.0.0: open the Trade app with the selection (first 5) as my side. */
    private void offerSelected() {
        List<String> keys = selectedKeys();
        if (keys.isEmpty()) return;
        if (keys.size() > 5) keys = new ArrayList<>(keys.subList(0, 5));
        try { dev.tcgshop.social.friends.client.SocialClientApi.offer(keys); }
        catch (RuntimeException | LinkageError e) { dev.tcgshop.TcgShop.LOGGER.warn("Offer failed: {}", e.toString()); }
    }

    /** 2.0.0: add the selected cards (their base card ids) to the League app's deck builder. */
    private void deckSelected() {
        List<String> ids = new ArrayList<>();
        for (String k : selectedKeys()) {
            Catalog.Card c = cardFor(k);
            String id = c == null ? k : c.id().toString();
            if (!id.startsWith("#") && !ids.contains(id)) ids.add(id);
        }
        if (ids.isEmpty()) return;
        try { dev.tcgshop.client.screen.PhoneScreen.openDeckBuilder(ids); }
        catch (RuntimeException | LinkageError e) { dev.tcgshop.TcgShop.LOGGER.warn("Add to deck failed: {}", e.toString()); }
    }

    /** 2.0.0: zoom context "binder", with the exact copy for a variant / graded entry. */
    private CardZoom.Context zoomContext(Catalog.Card c) {
        net.minecraft.nbt.CompoundTag extra = new net.minecraft.nbt.CompoundTag();
        if (c.key().startsWith("#") && minecraft != null && minecraft.level != null) {
            try { extra.put("st", c.stack().save(minecraft.level.registryAccess())); } catch (RuntimeException ignored) {}
        }
        return new CardZoom.Context("binder", null, "", -1, extra);
    }

    /** Sends the selection to the server in batches: 1 copy of each card, or every copy. */
    private void takeSelected(boolean all) {
        List<String> parts = new ArrayList<>();
        for (String k : selection) {
            int n = ClientCollection.count(k);
            if (n > 0) parts.add(k + "=" + (all ? n : 1));
        }
        StringBuilder sb = new StringBuilder();
        int entries = 0;
        for (String part : parts) {
            if (entries > 0 && (entries >= BATCH_ENTRIES || sb.length() + part.length() + 1 > BATCH_CHARS)) {
                ClientCollection.action(BinderActionPayload.WITHDRAW_MANY, sb.toString(), 0);
                sb.setLength(0);
                entries = 0;
            }
            if (entries > 0) sb.append(';');
            sb.append(part);
            entries++;
        }
        if (entries > 0) ClientCollection.action(BinderActionPayload.WITHDRAW_MANY, sb.toString(), 0);
        if (all) selection.clear();
    }

    /** Card cell under the mouse, or null. */
    private String cellAt(double mx, double my) {
        if (titlesOpen || !Ui.in(mx, my, gridX, gridY, gridW, gridH)) return null;
        int baseY = gridY + 5 - (int) scroll;
        for (Row row : rows) {
            if (row.cards == null) continue;
            int y = baseY + row.y;
            if (my < y || my >= y + cellH) continue;
            int x = gridX + 7;
            for (Catalog.Card c : row.cards) {
                if (Ui.in(mx, my, x, y, cellW, cellH)) return c.key();
                x += cellW + GAP;
            }
        }
        return null;
    }

    // ------------------------------------------------------------------ input

    private boolean isDoubleClick(String tabKey) {
        long now = System.currentTimeMillis();
        boolean dbl = tabKey.equals(lastClickedTab) && now - lastClickTime < 350;
        lastClickedTab = tabKey;
        lastClickTime = now;
        return dbl;
    }

    private void clearFresh(String filter) {
        Predicate<String> cleared = filter.equals("all") ? k -> true : k -> {
            Catalog.Card c = Catalog.card(k);
            if (c == null) return false;
            if (filter.startsWith("set:")) return c.set().equals(filter.substring(4));
            if (filter.startsWith("rarity:")) return c.rarity().family.key.equals(filter.substring(7))
                    && (mode != Mode.SET || selectedSet == null || c.set().equals(selectedSet));
            return false;
        };
        ClientCollection.fresh.removeIf(cleared);
        // clearing on purpose does remove them from «New» (unlike just looking at them)
        sessionNew.removeIf(cleared);
        glanced.removeIf(cleared);
        if (filter.startsWith("rarity:") && mode == Mode.SET && selectedSet != null) {
            List<String> ids = new ArrayList<>();
            Catalog.CardSet s = Catalog.set(selectedSet); // 1.6.0: direct lookup
            if (s != null) for (Catalog.Card c : s.cards()) if (c.rarity().family.key.equals(filter.substring(7))) ids.add(c.key());
            ClientCollection.action(BinderActionPayload.MARK_SEEN, String.join(",", ids), 0);
            return;
        }
        ClientCollection.action(BinderActionPayload.CLEAR_FRESH, filter, 0);
    }

    /** Switches tab; if you leave «New», the ones you looked at count as seen and are removed from the list. */
    private void switchMode(Mode next) {
        if (mode == Mode.NEW && next != Mode.NEW) {
            commitGlanced();
            sessionNew.retainAll(ClientCollection.fresh);
        }
        mode = next;
    }

    /** Cursor tracking: a new card counts as seen after SEEN_HOVER_MS of continuous hovering, never instantly. */
    private void trackHover(String key) {
        long now = System.currentTimeMillis();
        if (key == null) { hoverKey = null; return; }
        if (!key.equals(hoverKey)) { hoverKey = key; hoverSince = now; }
        if (!ClientCollection.fresh.contains(key)) return;
        glanced.add(key);
        if (now - hoverSince >= SEEN_HOVER_MS) seen(key, now);
    }

    private void seen(String key, long now) {
        if (ClientCollection.fresh.contains(key)) {
            ClientCollection.markSeen(key);
            fadeStart.put(key, now);
        }
        glanced.remove(key);
    }

    private void commitGlanced() {
        long now = System.currentTimeMillis();
        for (String k : new ArrayList<>(glanced)) seen(k, now);
        glanced.clear();
        ClientCollection.flushSeen();
    }

    private float fadeAlpha(String key) {
        Long st = fadeStart.get(key);
        if (st == null) return 0f;
        long dt = System.currentTimeMillis() - st;
        if (dt >= FADE_MS) { fadeStart.remove(key); return 0f; }
        return 1f - dt / (float) FADE_MS;
    }

    @Override
    public void removed() {
        commitGlanced(); // on close: the ones you looked at stay seen
        RecentObtained.flush(); // 2.0.0
        super.removed();
    }

    private EditBox focusedField() {
        if (search != null && search.isFocused()) return search;
        if (minField != null && minField.isFocused()) return minField;
        if (maxField != null && maxField.isFocused()) return maxField;
        if (setSearch != null && setSearch.isFocused()) return setSearch;
        return null;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (zoom.isOpen()) return zoom.mouseClicked(mouseX, mouseY, button);
        for (EditBox f : List.of(search, minField, maxField, setSearch)) {
            if (f.mouseClicked(mouseX, mouseY, button)) {
                for (EditBox o : List.of(search, minField, maxField, setSearch)) if (o != f) o.setFocused(false);
                setFocused(f);
                return true;
            }
        }
        search.setFocused(false);
        minField.setFocused(false);
        maxField.setFocused(false);
        setSearch.setFocused(false);
        paintSelect = null;
        // Ctrl+click / Ctrl+drag: multi-select; 2.3.0: the controller's right-click (X) toggles a card too (no Ctrl there)
        if ((button == GLFW.GLFW_MOUSE_BUTTON_LEFT && hasControlDown()) || (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && controllerRightClick())) {
            String key = cellAt(mouseX, mouseY);
            if (key != null && ClientCollection.count(key) > 0) {
                paintSelect = !selection.contains(key);
                toggle(key);
                anchorKey = key;
                return true;
            }
        }
        for (int i = areas.size() - 1; i >= 0; i--) {
            Area a = areas.get(i);
            if (Ui.in(mouseX, mouseY, a.x, a.y, a.w, a.h)) {
                a.action.run();
                return true;
            }
        }
        return false;
    }

    /**
     * 2.3.0: a right-click sent by the controller (X), not by the real mouse: GLFW records a real button as held before
     * its callback runs, a synthetic press never touches that state. A real right-click keeps acting like a left-click.
     */
    private boolean controllerRightClick() {
        if (!GamepadClient.active() || minecraft == null) return false;
        return GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), GLFW.GLFW_MOUSE_BUTTON_RIGHT) != GLFW.GLFW_PRESS;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (zoom.isOpen()) return true;
        if (paintSelect != null) {
            String key = cellAt(mouseX, mouseY);
            if (key != null && ClientCollection.count(key) > 0) {
                if (paintSelect) selection.add(key);
                else selection.remove(key);
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (paintSelect != null) {
            paintSelect = null;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        if (zoom.isOpen()) return true;
        if (titlesOpen && !Ui.in(mouseX, mouseY, sideX, sideY, sideW, listH)) titlesScroll -= v * 34; // 2.7.2
        else if (Ui.in(mouseX, mouseY, sideX, sideY, sideW, listH)) sideScroll -= v * SET_ROW_H;
        else scroll = Mth.clamp(scroll - v * (cellH + GAP), 0, Math.max(0, contentHeight - gridH + 8));
        return true;
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        if (zoom.isOpen()) return true;
        EditBox f = focusedField();
        return f != null && f.charTyped(chr, modifiers);
    }

    /** 2.3.0: previous / next rarity tab («All» first), wrapping around (controller LB / RB = Page Up / Page Down). */
    private void cycleRarity(int dir) {
        int i = selectedRarity == null ? 0 : selectedRarity.ordinal() + 1;
        i = Math.floorMod(i + dir, RARITY_TABS.length + 1);
        selectedRarity = i == 0 ? null : RARITY_TABS[i - 1];
        dirty = true;
        scroll = 0;
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (zoom.isOpen()) return zoom.keyPressed(keyCode, scanCode);
        if ((keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) && !titlesOpen) { // 2.3.0: LB / RB
            cycleRarity(keyCode == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1);
            return true;
        }
        EditBox f = focusedField();
        if (f != null && keyCode != GLFW.GLFW_KEY_ESCAPE) return f.keyPressed(keyCode, scanCode, modifiers) || true;
        if (titlesOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) { titlesOpen = false; return true; }
        if (keyCode == GLFW.GLFW_KEY_A && hasControlDown()) { selectAllVisible(); return true; }
        if (keyCode == GLFW.GLFW_KEY_ESCAPE && !selection.isEmpty()) { selection.clear(); return true; }
        if (dev.tcgshop.client.TcgShopClient.OPEN_BINDER.matches(keyCode, scanCode)) {
            onClose();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
