package dev.tcgshop.client.phone.home;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.PhoneWallpaper;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.compat.client.CobblemonModelRender;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

/**
 * 2.0.0: Settings -> App icons. Pick an app on the left, then its icon (its own, a drawn symbol, any item, or a Pokémon
 * head rendered from the installed Cobblemon), its background (the app colour, a colour or a two-colour gradient) and its
 * shape. Saved at once in the client config. Search results are rebuilt only when the query changes.
 */
public final class IconPicker {
    private static final String[] TYPES = {"", "glyph", "item", "mon"};
    private static final String[] SHAPES = {"squircle", "circle", "square"};
    private static final int MAX_ITEMS = 64, MAX_MONS = 60;

    private String app = "market", type = "", itemQuery = "", monQuery = "";
    private boolean searchFocused, gradient, shiny;
    private double appScroll, gridScroll;
    private final List<ItemStack> itemHits = new ArrayList<>();
    private final List<String> itemIds = new ArrayList<>();
    private String itemHitsFor;
    private final List<String> monHits = new ArrayList<>();
    private String monHitsFor;
    private final Map<String, Component> monNames = new HashMap<>();
    private final Map<String, Component> typeLabels = new HashMap<>();
    // last frame
    private int listX, listY, listW, listH, gridX, gridY, gridW, gridH, searchX, searchY, searchW;

    public void onEnter() {
        searchFocused = false;
        AppDef a = PhoneAppRegistry.get(app);
        type = a == null ? "" : PhoneClientConfig.layout().icon(app).kind();
    }

    private Component tr(String key) {
        return typeLabels.computeIfAbsent(key, Component::translatable);
    }

    public void render(GuiGraphics g, int x, int y, int w, int h, int mx, int my, UpgradesPanel.Sink sink) {
        var font = Minecraft.getInstance().font;
        PhoneLayout layout = PhoneClientConfig.layout();
        // ---- app list
        listX = x;
        listY = y;
        listW = Math.min(118, w / 3);
        listH = h;
        List<AppDef> apps = PhoneAppRegistry.all();
        int rowH = 18, total = apps.size() * rowH;
        appScroll = Math.max(0, Math.min(appScroll, Math.max(0, total - h + 4)));
        Ui.roundGradient(g, x, y, listW, h, 0xF01F2333, 0xF0171A26);
        g.enableScissor(x, y + 1, x + listW, y + h - 1);
        int ry = y + 2 - (int) appScroll;
        for (AppDef a : apps) {
            if (ry + rowH >= y && ry <= y + h) {
                boolean sel = a.key().equals(app), hover = Ui.in(mx, my, x + 2, ry, listW - 4, rowH - 2) && Ui.in(mx, my, x, y, listW, h);
                if (sel || hover) Ui.rounded(g, x + 2, ry, listW - 4, rowH - 2, 4, sel ? withA(a.color(), 0.5f) : 0x22FFFFFF);
                HomeGrid.drawApp(g, a, x + 4, ry + 1, 14, false);
                g.drawString(font, Ui.ellipsis(HomeGrid.label(a.key()).getString(), listW - 26), x + 22, ry + 4, PhoneAppRegistry.visible(a) ? 0xFFFFFFFF : 0xFF8A8FA8, false);
                String k = a.key();
                if (ry >= y && ry + rowH <= y + h) sink.add(x + 2, ry, listW - 4, rowH - 2, () -> select(k));
            }
            ry += rowH;
        }
        g.disableScissor();
        AppDef a = PhoneAppRegistry.get(app);
        if (a == null) return;
        IconSpec spec = layout.icon(app);
        // ---- preview, shape, reset
        int rx = x + listW + 8, rw = w - listW - 8, py = y;
        Ui.roundGradient(g, rx, py, 52, 52, 0x66000000, 0x33000000);
        HomeGrid.drawApp(g, a, spec, rx + 8, py + 8, 36, false, false);
        g.drawString(font, HomeGrid.label(app).copy().withStyle(ChatFormatting.BOLD), rx + 58, py + 2, 0xFFFFFFFF, true);
        int cx = rx + 58;
        g.drawString(font, tr("tcgshop.phonehome.shape"), cx, py + 15, 0xFF9A9FB8, false);
        int chx = cx;
        for (String sh : SHAPES) {
            Component l = tr("tcgshop.phonehome.shape." + sh);
            int cw = Ui.chipWidth(l);
            Ui.chip(g, chx, py + 25, cw, 13, l, spec.shape().equals(sh), Ui.in(mx, my, chx, py + 25, cw, 13), a.color(), 0);
            sink.add(chx, py + 25, cw, 13, () -> update(s -> s.withShape(sh)));
            chx += cw + 3;
        }
        Component reset = tr("tcgshop.phonehome.icon_reset");
        int rsw = Ui.chipWidth(reset);
        Ui.button(g, rx + rw - rsw - 2, py, rsw, 13, reset, mx, my, !spec.isDefault(), 0xFF7A2A3A);
        if (!spec.isDefault()) sink.add(rx + rw - rsw - 2, py, rsw, 13, () -> {
            layout.setIcon(app, null);
            PhoneClientConfig.save();
            type = "";
        });
        // ---- icon type
        int ty = py + 56, tx = rx;
        for (String t : TYPES) {
            Component l = tr("tcgshop.phonehome.icon_type." + (t.isEmpty() ? "default" : t));
            int cw = Ui.chipWidth(l);
            Ui.chip(g, tx, ty, cw, 14, l, type.equals(t), Ui.in(mx, my, tx, ty, cw, 14), 0xFF6B4FD8, 0);
            sink.add(tx, ty, cw, 14, () -> {
                type = t;
                gridScroll = 0;
                searchFocused = !t.isEmpty() && !t.equals("glyph");
                if (t.isEmpty()) update(s -> s.withIcon(""));
            });
            tx += cw + 3;
        }
        // ---- background (bottom)
        int bgY = y + h - 26;
        g.drawString(font, tr("tcgshop.phonehome.bg"), rx, bgY, 0xFF9A9FB8, false);
        Component appColour = tr("tcgshop.phonehome.bg.app"), grad = tr("tcgshop.phonehome.bg.gradient");
        int ax = rx + font.width(tr("tcgshop.phonehome.bg")) + 6, aw = Ui.chipWidth(appColour);
        Ui.chip(g, ax, bgY - 2, aw, 12, appColour, spec.bg().isEmpty(), Ui.in(mx, my, ax, bgY - 2, aw, 12), a.color(), 0);
        sink.add(ax, bgY - 2, aw, 12, () -> update(s -> s.withBg("")));
        int gx2 = ax + aw + 4, gw = Ui.chipWidth(grad);
        Ui.chip(g, gx2, bgY - 2, gw, 12, grad, gradient, Ui.in(mx, my, gx2, bgY - 2, gw, 12), 0xFF6B4FD8, 0);
        sink.add(gx2, bgY - 2, gw, 12, () -> gradient = !gradient);
        int sy0 = bgY + 12, sws = Math.max(8, Math.min(12, (rw - 2) / PhoneWallpaper.SWATCHES.length - 2));
        for (int i = 0; i < PhoneWallpaper.SWATCHES.length; i++) {
            int sx0 = rx + i * (sws + 2), rgb = PhoneWallpaper.SWATCHES[i];
            g.fill(sx0, sy0, sx0 + sws, sy0 + sws, 0xFF000000 | rgb);
            boolean on = spec.bg().equals(IconSpec.hex(rgb)) || spec.gradient() && (spec.bgTop(0) & 0xFFFFFF) == rgb || spec.gradient() && (spec.bgBottom(0) & 0xFFFFFF) == rgb;
            Ui.outline(g, sx0 - 1, sy0 - 1, sws + 2, sws + 2, on ? Ui.GOLD : Ui.in(mx, my, sx0, sy0, sws, sws) ? 0xFFFFFFFF : 0x55000000);
            sink.add(sx0, sy0, sws, sws, () -> update(s -> {
                if (!gradient) return s.withBg(IconSpec.hex(rgb));
                int top = s.bg().isEmpty() ? a.color() : s.bgTop(a.color()); // gradient: from the current top colour to this one
                return s.withBg("grad:" + IconSpec.hex(top) + ":" + IconSpec.hex(rgb));
            }));
        }
        // ---- content
        gridX = rx;
        gridY = ty + 18;
        gridW = rw;
        gridH = Math.max(20, bgY - 6 - gridY);
        switch (type) {
            case "glyph" -> glyphs(g, a, spec, mx, my, sink);
            case "item" -> items(g, spec, mx, my, sink);
            case "mon" -> mons(g, spec, mx, my, sink);
            default -> {
                int yy = gridY + 2;
                for (var line : font.split(tr("tcgshop.phonehome.icon_default_hint"), gridW - 4)) {
                    g.drawString(font, line, gridX + 2, yy, Ui.MUTED, false);
                    yy += 10;
                }
            }
        }
    }

    private void glyphs(GuiGraphics g, AppDef a, IconSpec spec, int mx, int my, UpgradesPanel.Sink sink) {
        int s = 22, cols = Math.max(1, gridW / (s + 4));
        for (int i = 0; i < PhoneGlyphs.NAMES.size(); i++) {
            String n = PhoneGlyphs.NAMES.get(i);
            int x = gridX + (i % cols) * (s + 4), y = gridY + (i / cols) * (s + 4);
            if (y + s > gridY + gridH) break;
            boolean on = spec.icon().equals("glyph:" + n), hover = Ui.in(mx, my, x, y, s, s);
            Ui.roundedGradient(g, x, y, s, s, 5, Ui.brighten(a.color(), 40), Ui.darken(a.color(), 35));
            PhoneGlyphs.draw(g, n, x, y, s);
            Ui.roundedOutline(g, x, y, s, s, 5, on ? Ui.GOLD : hover ? 0xFFFFFFFF : 0x33FFFFFF);
            sink.add(x, y, s, s, () -> update(sp -> sp.withIcon("glyph:" + n)));
        }
    }

    private void searchBox(GuiGraphics g, String q, int mx, int my, UpgradesPanel.Sink sink) {
        var font = Minecraft.getInstance().font;
        searchX = gridX;
        searchY = gridY;
        searchW = Math.min(150, gridW - 60);
        Ui.round(g, searchX, searchY, searchW, 14, searchFocused ? 0xEE0E1018 : 0xAA0E1018);
        Ui.outline(g, searchX, searchY, searchW, 14, searchFocused ? 0xFFFFFFFF : 0x66FFFFFF);
        String shown = q.isEmpty() && !searchFocused ? tr("tcgshop.phonehome.search").getString() : q + (searchFocused && (System.nanoTime() / 400_000_000L) % 2 == 0 ? "_" : "");
        g.drawString(font, "⌕ " + Ui.ellipsis(shown, searchW - 16), searchX + 3, searchY + 3, q.isEmpty() && !searchFocused ? 0xFF8A8FA8 : 0xFFFFFFFF, false);
        sink.add(searchX, searchY, searchW, 14, () -> searchFocused = true);
    }

    private void items(GuiGraphics g, IconSpec spec, int mx, int my, UpgradesPanel.Sink sink) {
        searchBox(g, itemQuery, mx, my, sink);
        if (!itemQuery.equals(itemHitsFor)) {
            itemHitsFor = itemQuery;
            itemHits.clear();
            itemIds.clear();
            String q = itemQuery.toLowerCase(Locale.ROOT).trim();
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) {
                if (itemHits.size() >= MAX_ITEMS) break;
                if (id.getPath().equals("air")) continue;
                if (!q.isEmpty() && !id.toString().contains(q)) continue;
                itemHits.add(new ItemStack(BuiltInRegistries.ITEM.get(id)));
                itemIds.add(id.toString());
            }
        }
        int s = 20, top = gridY + 18, h = gridH - 18, cols = Math.max(1, gridW / s), rows = (itemHits.size() + cols - 1) / cols;
        gridScroll = Math.max(0, Math.min(gridScroll, Math.max(0, rows * s - h)));
        g.enableScissor(gridX, top, gridX + gridW, top + h);
        for (int i = 0; i < itemHits.size(); i++) {
            int x = gridX + (i % cols) * s, y = top + (i / cols) * s - (int) gridScroll;
            if (y + s < top || y > top + h) continue;
            String id = itemIds.get(i);
            boolean on = spec.icon().equals("item:" + id), hover = Ui.in(mx, my, x, y, s, s) && Ui.in(mx, my, gridX, top, gridW, h);
            if (on || hover) Ui.round(g, x, y, s, s, on ? 0x88FFD34D : 0x33FFFFFF);
            g.renderItem(itemHits.get(i), x + 2, y + 2);
            if (y >= top && y + s <= top + h) sink.add(x, y, s, s, () -> update(sp -> sp.withIcon("item:" + id)));
        }
        g.disableScissor();
    }

    private void mons(GuiGraphics g, IconSpec spec, int mx, int my, UpgradesPanel.Sink sink) {
        var font = Minecraft.getInstance().font;
        boolean ok;
        try {
            ok = CobblemonModelRender.available();
        } catch (RuntimeException | LinkageError e) {
            ok = false;
        }
        if (!ok) {
            g.drawString(font, tr("tcgshop.phonehome.no_cobblemon"), gridX + 2, gridY + 4, Ui.MUTED, false);
            return;
        }
        searchBox(g, monQuery, mx, my, sink);
        Component sl = tr("tcgshop.phonehome.shiny");
        int shw = Ui.chipWidth(sl), shx = searchX + searchW + 6;
        Ui.chip(g, shx, gridY, shw, 14, sl, shiny, Ui.in(mx, my, shx, gridY, shw, 14), 0xFFFFC233, 0);
        sink.add(shx, gridY, shw, 14, () -> {
            shiny = !shiny;
            if (spec.kind().equals("mon")) update(sp -> sp.withIcon("mon:" + sp.monSpecies() + (shiny ? ":shiny" : "")));
        });
        if (!monQuery.equals(monHitsFor)) {
            monHitsFor = monQuery;
            monHits.clear();
            String q = monQuery.toLowerCase(Locale.ROOT).trim();
            for (String sp : CobblemonModelRender.species()) {
                if (monHits.size() >= MAX_MONS) break;
                if (q.isEmpty() || sp.contains(q)) monHits.add(sp);
            }
        }
        if (PhoneClientConfig.dataSaver()) g.drawString(font, tr("tcgshop.phonehome.mon_saver"), gridX + 2, gridY + gridH - 9, Ui.MUTED, false);
        int s = 26, top = gridY + 18, h = gridH - 18 - (PhoneClientConfig.dataSaver() ? 10 : 0), cols = Math.max(1, gridW / s), rows = (monHits.size() + cols - 1) / cols;
        gridScroll = Math.max(0, Math.min(gridScroll, Math.max(0, rows * s - h)));
        String hovered = null;
        g.enableScissor(gridX, top, gridX + gridW, top + h);
        for (int i = 0; i < monHits.size(); i++) {
            int x = gridX + (i % cols) * s, y = top + (i / cols) * s - (int) gridScroll;
            if (y + s < top || y > top + h) continue;
            String sp = monHits.get(i);
            boolean on = spec.kind().equals("mon") && spec.monSpecies().equals(sp), hover = Ui.in(mx, my, x, y, s, s) && Ui.in(mx, my, gridX, top, gridW, h);
            if (hover) hovered = sp;
            Ui.round(g, x + 1, y + 1, s - 2, s - 2, on ? 0x88FFD34D : hover ? 0x44FFFFFF : 0x22000000);
            if (!MonIconCache.draw(g, sp, shiny, x + 2, y + 2, s - 4)) PhoneGlyphs.pokeball(g, x + s / 2, y + s / 2, s / 4);
            if (y >= top && y + s <= top + h) sink.add(x, y, s, s, () -> update(p -> p.withIcon("mon:" + sp + (shiny ? ":shiny" : ""))));
        }
        g.disableScissor();
        if (hovered != null) {
            String hv = hovered;
            Component n = monNames.computeIfAbsent(hv, k -> {
                try {
                    return CobblemonModelRender.name(k);
                } catch (RuntimeException e) {
                    return Component.literal(k);
                }
            });
            g.drawString(font, n, shx + shw + 6, gridY + 3, 0xFFFFE680, true);
        }
    }

    private void select(String key) {
        app = key;
        searchFocused = false;
        gridScroll = 0;
        IconSpec s = PhoneClientConfig.layout().icon(key);
        type = s.kind();
        shiny = s.monShiny();
        gradient = s.gradient();
    }

    private void update(java.util.function.UnaryOperator<IconSpec> f) {
        PhoneLayout l = PhoneClientConfig.layout();
        l.setIcon(app, f.apply(l.icon(app)));
        PhoneClientConfig.save();
    }

    private static int withA(int c, float a) { return dev.tcgshop.client.screen.Draw.withAlpha(c, a); }

    // ------------------------------------------------------------------ input

    public boolean mouseScrolled(double mx, double my, double v) {
        if (Ui.in(mx, my, listX, listY, listW, listH)) appScroll -= v * 24;
        else gridScroll -= v * 24;
        return true;
    }

    /** A click outside the search box unfocuses it (the sink areas run after this). */
    public boolean mouseClicked(double mx, double my) {
        if (searchFocused && !Ui.in(mx, my, searchX, searchY, searchW, 14)) searchFocused = false;
        return false;
    }

    public boolean charTyped(char c) {
        if (!searchFocused || c < ' ' || c == '§') return false;
        if (type.equals("item") && itemQuery.length() < 32) itemQuery += Character.toLowerCase(c);
        else if (type.equals("mon") && monQuery.length() < 32) monQuery += Character.toLowerCase(c);
        gridScroll = 0;
        return true;
    }

    public boolean keyPressed(int key) {
        if (!searchFocused) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE || key == GLFW.GLFW_KEY_ENTER) {
            searchFocused = false;
            return true;
        }
        if (key == GLFW.GLFW_KEY_BACKSPACE) {
            if (type.equals("item") && !itemQuery.isEmpty()) itemQuery = itemQuery.substring(0, itemQuery.length() - 1);
            else if (type.equals("mon") && !monQuery.isEmpty()) monQuery = monQuery.substring(0, monQuery.length() - 1);
            gridScroll = 0;
        }
        return true;
    }
}
