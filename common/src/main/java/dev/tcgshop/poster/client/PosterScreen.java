package dev.tcgshop.poster.client;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.render.ShopRenderers;
import dev.tcgshop.compat.client.CobblemonModelRender;
import dev.tcgshop.poster.PosterData;
import dev.tcgshop.poster.PosterPayloads;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/**
 * 2.0.0: the poster editor. Kind (pack art / Pokemon / own PNG), species search over
 * {@link CobblemonModelRender#species()} (Dex order, name or number), shiny and turn, the pack set, the PNG list from
 * {@code config/tcgshop/posters/pokemon/}, then background / shape / frame / type / width / height pickers and a live
 * preview. Save sends one {@code poster_edit}; the server validates everything again (and the free space for the size).
 */
public class PosterScreen extends Screen {
    private record Mon(String id, int dex, Component label, String search) {}

    private static final int ACCENT = 0xFF4F7BD9;
    private static final int ROW_H = 11, LIST_ROWS = 9;
    private final BlockPos pos;
    private final PosterData d;
    private final List<Mon> mons = new ArrayList<>();
    private final List<Mon> shown = new ArrayList<>();
    private final List<String> sets = new ArrayList<>();
    private final List<String> bgs = new ArrayList<>();
    private List<String> pngs = List.of();
    private EditBox search;
    private int scroll;
    // layout (init)
    private int px, py, pw, ph, cx, cy, cw;

    public PosterScreen(BlockPos pos, PosterData data) {
        super(Component.translatable("tcgshop.poster.title"));
        this.pos = pos;
        this.d = data;
        Set<String> s = new LinkedHashSet<>();
        for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
            if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_")) s.add(CardInfo.setId(id));
        sets.addAll(s);
        if (!sets.contains(d.set)) sets.add(0, d.set);
        for (String id : CobblemonModelRender.species()) {
            Component name = CobblemonModelRender.name(id);
            int dex = CobblemonModelRender.dex(id);
            String label = String.format(Locale.ROOT, "#%04d ", dex);
            mons.add(new Mon(id, dex, Component.literal(label).withStyle(ChatFormatting.GRAY).append(name.copy().withStyle(ChatFormatting.WHITE)),
                    (dex + " " + id + " " + name.getString()).toLowerCase(Locale.ROOT)));
        }
        reloadFiles();
    }

    private void reloadFiles() {
        PosterImages.refresh();
        pngs = PosterImages.list(PosterImages.ART);
        bgs.clear();
        bgs.add("none");
        bgs.addAll(PosterData.BACKGROUNDS);
        for (String f : PosterImages.list(PosterImages.BACKGROUNDS)) bgs.add("png:" + f);
        if (!bgs.contains(d.bg)) bgs.add(d.bg);
    }

    @Override
    protected void init() {
        int w = Math.min(width - 20, 420), h = Math.min(height - 20, 250);
        px = (width - w) / 2;
        py = (height - h) / 2;
        pw = w;
        ph = h;
        cx = px + 150;
        cy = py + 30;
        cw = pw - 160;
        search = new EditBox(font, cx, cy + 16, cw, 12, Component.translatable("tcgshop.poster.search"));
        search.setHint(Component.translatable("tcgshop.poster.search").withStyle(ChatFormatting.DARK_GRAY));
        search.setMaxLength(32);
        search.setResponder(s -> filter());
        addWidget(search);
        filter();
    }

    private void filter() {
        shown.clear();
        String q = search == null ? "" : search.getValue().trim().toLowerCase(Locale.ROOT);
        for (Mon m : mons) if (q.isEmpty() || m.search.contains(q)) shown.add(m);
        scroll = 0;
        if (q.isEmpty()) { // show the current species
            for (int i = 0; i < shown.size(); i++)
                if (shown.get(i).id.equals(d.species)) scroll = Math.max(0, Math.min(i - 2, shown.size() - LIST_ROWS));
        }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    // ------------------------------------------------------------------ render

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0101418, 0xD0050708);
        Ui.leather(g, px, py, pw, ph, 0xFF2C3550, 0xFF171B29);
        g.drawString(font, title.copy().withStyle(ChatFormatting.BOLD), px + 10, py + 8, Ui.GOLD);
        preview(g, px + 10, py + 26, 130, Math.max(60, ph - 92 - 32));
        // kind chips
        int x = cx;
        for (String k : PosterData.KINDS) {
            Component c = Component.translatable("tcgshop.poster.kind." + k);
            int w = Ui.chipWidth(c);
            Ui.chip(g, x, cy, w, 12, c, d.kind.equals(k), Ui.in(mx, my, x, cy, w, 12), ACCENT, 0);
            x += w + 4;
        }
        int y = cy + 16;
        switch (d.kind) {
            case "mon" -> {
                search.render(g, mx, my, delta);
                Hotspots.add(g, search.getX(), search.getY(), search.getWidth(), search.getHeight()); // 2.3.0
                listMons(g, cx, y + 15, cw, mx, my);
                y += 15 + LIST_ROWS * ROW_H + 3;
                Component sh = Component.translatable("tcgshop.poster.shiny");
                Ui.chip(g, cx, y, Ui.chipWidth(sh), 12, sh, d.aspects.contains("shiny"), Ui.in(mx, my, cx, y, Ui.chipWidth(sh), 12), 0xFFE0B020, 0);
                cycler(g, cx + Ui.chipWidth(sh) + 6, y, cw - Ui.chipWidth(sh) - 6, Component.translatable("tcgshop.poster.yaw"),
                        Component.literal(d.yaw + "°"), mx, my);
            }
            case "pack" -> cycler(g, cx, y, cw, Component.translatable("tcgshop.poster.set"), Component.literal(d.set), mx, my);
            default -> {
                if (pngs.isEmpty()) {
                    g.drawWordWrap(font, Component.translatable("tcgshop.poster.no_png", "config/tcgshop/posters/pokemon"), cx, y + 2, cw, Ui.MUTED);
                } else cycler(g, cx, y, cw, Component.translatable("tcgshop.poster.png"), Component.literal(d.png.isEmpty() ? "-" : d.png), mx, my);
                Ui.button(g, cx, y + 26, cw / 2 - 2, 13, Component.translatable("tcgshop.poster.open_folder"), mx, my, true, 0xFF3D6B4F);
                Ui.button(g, cx + cw / 2 + 2, y + 26, cw / 2 - 2, 13, Component.translatable("tcgshop.poster.refresh"), mx, my, true, 0xFF3D6B4F);
            }
        }
        // shared pickers
        int ry = py + ph - 92;
        cycler(g, px + 10, ry, 130, Component.translatable("tcgshop.poster.bg"), bgName(d.bg), mx, my);
        cycler(g, px + 10, ry + 16, 130, Component.translatable("tcgshop.poster.shape"), Component.translatable("tcgshop.poster.shape." + d.shape), mx, my);
        cycler(g, px + 10, ry + 32, 130, Component.translatable("tcgshop.poster.frame"), Component.translatable("tcgshop.poster.frame." + d.frame), mx, my);
        cycler(g, px + 10, ry + 48, 130, Component.translatable("tcgshop.poster.type"), Component.translatable("tcgshop.poster.type." + d.type), mx, my);
        cycler(g, cx, ry + 32, cw / 2 - 2, Component.translatable("tcgshop.poster.width"), Component.literal(String.valueOf(d.w)), mx, my);
        cycler(g, cx + cw / 2 + 2, ry + 32, cw / 2 - 2, Component.translatable("tcgshop.poster.height"), Component.literal(String.valueOf(d.h)), mx, my);
        Ui.button(g, cx, ry + 66, cw / 2 - 2, 16, Component.translatable("tcgshop.poster.save"), mx, my, true, ACCENT);
        Ui.button(g, cx + cw / 2 + 2, ry + 66, cw / 2 - 2, 16, Component.translatable("tcgshop.poster.cancel"), mx, my, true, 0xFF6B3D3D);
    }

    private Component bgName(String bg) {
        if (bg.startsWith("png:")) return Component.literal(bg.substring(4));
        return Component.translatable("tcgshop.poster.bg." + bg);
    }

    /** "Label  ‹ value ›" row: the arrows are 12 px wide at both ends. */
    private void cycler(GuiGraphics g, int x, int y, int w, Component label, Component value, int mx, int my) {
        g.drawString(font, label, x, y + 2, Ui.MUTED, false);
        int lw = Math.min(font.width(label) + 4, w / 2);
        int bx = x + lw, bw = w - lw;
        Ui.button(g, bx, y, 12, 12, Component.literal("‹"), mx, my, true, ACCENT);
        Ui.button(g, bx + bw - 12, y, 12, 12, Component.literal("›"), mx, my, true, ACCENT);
        Ui.text(g, value, bx + 12, y, bw - 24, 12, Ui.TEXT, false);
    }

    /** -1 = left arrow, +1 = right arrow, 0 = miss. */
    private int cyclerHit(double mx, double my, int x, int y, int w, Component label) {
        int lw = Math.min(font.width(label) + 4, w / 2);
        int bx = x + lw, bw = w - lw;
        if (Ui.in(mx, my, bx, y, 12, 12)) return -1;
        if (Ui.in(mx, my, bx + bw - 12, y, 12, 12)) return 1;
        return 0;
    }

    private void listMons(GuiGraphics g, int x, int y, int w, int mx, int my) {
        g.fill(x, y, x + w, y + LIST_ROWS * ROW_H, 0xC0101320);
        if (mons.isEmpty()) {
            g.drawWordWrap(font, Component.translatable("tcgshop.poster.no_cobblemon"), x + 3, y + 3, w - 6, Ui.MUTED);
            return;
        }
        if (shown.isEmpty()) {
            g.drawString(font, Component.translatable("tcgshop.poster.no_match"), x + 3, y + 3, Ui.MUTED, false);
            return;
        }
        for (int i = 0; i < LIST_ROWS && scroll + i < shown.size(); i++) {
            Mon m = shown.get(scroll + i);
            int ry = y + i * ROW_H;
            boolean sel = m.id.equals(d.species), hover = Ui.in(mx, my, x, ry, w, ROW_H);
            Hotspots.add(g, x, ry, w, ROW_H); // 2.3.0
            if (sel) g.fill(x, ry, x + w, ry + ROW_H, 0xFF34508F);
            else if (hover) g.fill(x, ry, x + w, ry + ROW_H, 0x40FFFFFF);
            g.drawString(font, m.label, x + 3, ry + 2, 0xFFFFFFFF, false);
            if (!CobblemonModelRender.hasModel(m.id)) g.drawString(font, "◌", x + w - 9, ry + 2, Ui.MUTED, false);
        }
    }

    private void preview(GuiGraphics g, int x, int y, int w, int h) {
        g.fill(x, y, x + w, y + h, 0xFF0E1018);
        // the poster's aspect inside the preview box
        float aspect = d.w / (float) d.h;
        int bw = w - 8, bh = Math.round(bw / aspect);
        if (bh > h - 8) {
            bh = h - 8;
            bw = Math.round(bh * aspect);
        }
        int bx = x + (w - bw) / 2, by = y + (h - bh) / 2;
        if (!d.type.equals("cutout")) {
            if (d.bg.startsWith("png:")) {
                PosterImages.Img i = PosterImages.get(PosterImages.BACKGROUNDS, d.bg.substring(4));
                if (i != null) g.blit(i.tex(), bx, by, 0, 0, bw, bh, bw, bh);
            } else if (PosterData.BACKGROUNDS.contains(d.bg)) g.blit(PosterBackgrounds.texture(d.bg), bx, by, 0, 0, bw, bh, bw, bh);
        }
        int s = Math.min(bw, bh);
        int ax = bx + (bw - s) / 2, ay = by + (bh - s) / 2;
        switch (d.kind) {
            case "pack" -> {
                int ih = bh, iw = Math.round(ih * 0.565f);
                if (iw > bw) {
                    iw = bw;
                    ih = Math.round(iw / 0.565f);
                }
                g.blit(ShopRenderers.packTextureForSet(d.set), bx + (bw - iw) / 2, by + (bh - ih) / 2, 0, 0, iw, ih, iw, ih);
            }
            case "mon" -> {
                if (!d.species.isEmpty() && !CobblemonModelRender.drawGui(g, d.species, Set.copyOf(d.aspects), ax, ay, s, d.yaw))
                    Ui.text(g, CobblemonModelRender.name(d.species), ax, ay + s / 2 - 6, s, 12, Ui.MUTED, true);
            }
            default -> {
                PosterImages.Img i = d.png.isEmpty() ? null : PosterImages.get(PosterImages.ART, d.png);
                if (i != null) {
                    int iw = bw, ih = Math.round(bw / i.aspect());
                    if (ih > bh) {
                        ih = bh;
                        iw = Math.round(bh * i.aspect());
                    }
                    g.blit(i.tex(), bx + (bw - iw) / 2, by + (bh - ih) / 2, 0, 0, iw, ih, iw, ih);
                }
            }
        }
        if (!d.frame.equals("none") && !d.type.equals("cutout")) {
            int c = switch (d.frame) {
                case "wood" -> 0xFF7A5230;
                case "gold" -> 0xFFE2B33C;
                case "neon" -> 0xFF000000 | net.minecraft.util.Mth.hsvToRgb((System.currentTimeMillis() % 4000) / 4000f, 0.85f, 1f);
                case "pokeball" -> 0xFFE03A3A;
                default -> 0xFFB8E0FF;
            };
            g.fill(bx - 3, by - 3, bx + bw + 3, by, c);
            g.fill(bx - 3, by + bh, bx + bw + 3, by + bh + 3, d.frame.equals("pokeball") ? 0xFFF2F2F2 : c);
            g.fill(bx - 3, by, bx, by + bh, c);
            g.fill(bx + bw, by, bx + bw + 3, by + bh, c);
        }
        g.drawString(font, d.w + "×" + d.h, x + 3, y + h - 10, Ui.MUTED, false);
    }

    // ------------------------------------------------------------------ input

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button != 0) return super.mouseClicked(mx, my, button);
        int x = cx;
        for (String k : PosterData.KINDS) {
            int w = Ui.chipWidth(Component.translatable("tcgshop.poster.kind." + k));
            if (Ui.in(mx, my, x, cy, w, 12)) {
                setKind(k);
                click();
                return true;
            }
            x += w + 4;
        }
        int y = cy + 16;
        switch (d.kind) {
            case "mon" -> {
                if (search.mouseClicked(mx, my, button)) {
                    setFocused(search);
                    return true;
                }
                search.setFocused(false);
                int ly = y + 15;
                if (Ui.in(mx, my, cx, ly, cw, LIST_ROWS * ROW_H)) {
                    int i = scroll + (int) ((my - ly) / ROW_H);
                    if (i >= 0 && i < shown.size()) {
                        d.species = shown.get(i).id;
                        click();
                    }
                    return true;
                }
                y += 15 + LIST_ROWS * ROW_H + 3;
                Component sh = Component.translatable("tcgshop.poster.shiny");
                if (Ui.in(mx, my, cx, y, Ui.chipWidth(sh), 12)) {
                    if (!d.aspects.remove("shiny")) d.aspects.add("shiny");
                    click();
                    return true;
                }
                int k = cyclerHit(mx, my, cx + Ui.chipWidth(sh) + 6, y, cw - Ui.chipWidth(sh) - 6, Component.translatable("tcgshop.poster.yaw"));
                if (k != 0) {
                    d.yaw = Math.floorMod(d.yaw + 180 + k * 15, 360) - 180;
                    click();
                    return true;
                }
            }
            case "pack" -> {
                int k = cyclerHit(mx, my, cx, y, cw, Component.translatable("tcgshop.poster.set"));
                if (k != 0 && !sets.isEmpty()) {
                    d.set = cycle(sets, d.set, k);
                    click();
                    return true;
                }
            }
            default -> {
                if (!pngs.isEmpty()) {
                    int k = cyclerHit(mx, my, cx, y, cw, Component.translatable("tcgshop.poster.png"));
                    if (k != 0) {
                        d.png = cycle(pngs, d.png, k);
                        click();
                        return true;
                    }
                }
                if (Ui.in(mx, my, cx, y + 26, cw / 2 - 2, 13)) {
                    java.nio.file.Path dir = PosterImages.dir(PosterImages.ART);
                    try {
                        java.nio.file.Files.createDirectories(dir);
                        java.nio.file.Files.createDirectories(PosterImages.dir(PosterImages.BACKGROUNDS));
                    } catch (java.io.IOException ignored) {}
                    Util.getPlatform().openPath(dir);
                    return true;
                }
                if (Ui.in(mx, my, cx + cw / 2 + 2, y + 26, cw / 2 - 2, 13)) {
                    reloadFiles();
                    if (!pngs.contains(d.png)) d.png = pngs.isEmpty() ? "" : pngs.get(0);
                    click();
                    return true;
                }
            }
        }
        int ry = py + ph - 92, k;
        if ((k = cyclerHit(mx, my, px + 10, ry, 130, Component.translatable("tcgshop.poster.bg"))) != 0) d.bg = cycle(bgs, d.bg, k);
        else if ((k = cyclerHit(mx, my, px + 10, ry + 16, 130, Component.translatable("tcgshop.poster.shape"))) != 0) d.shape = cycle(PosterData.SHAPES, d.shape, k);
        else if ((k = cyclerHit(mx, my, px + 10, ry + 32, 130, Component.translatable("tcgshop.poster.frame"))) != 0) d.frame = cycle(PosterData.FRAMES, d.frame, k);
        else if ((k = cyclerHit(mx, my, px + 10, ry + 48, 130, Component.translatable("tcgshop.poster.type"))) != 0) d.type = cycle(PosterData.TYPES, d.type, k);
        else if ((k = cyclerHit(mx, my, cx, ry + 32, cw / 2 - 2, Component.translatable("tcgshop.poster.width"))) != 0) d.w = Math.floorMod(d.w - 1 + k, PosterData.MAX_SIZE) + 1;
        else if ((k = cyclerHit(mx, my, cx + cw / 2 + 2, ry + 32, cw / 2 - 2, Component.translatable("tcgshop.poster.height"))) != 0) d.h = Math.floorMod(d.h - 1 + k, PosterData.MAX_SIZE) + 1;
        else if (Ui.in(mx, my, cx, ry + 66, cw / 2 - 2, 16)) {
            save();
            return true;
        } else if (Ui.in(mx, my, cx + cw / 2 + 2, ry + 66, cw / 2 - 2, 16)) {
            onClose();
            return true;
        } else return super.mouseClicked(mx, my, button);
        click();
        return true;
    }

    /** Switches the poster kind, picking a first PNG / species when there is none yet (2.3.0: shared with Page Up / Down). */
    private void setKind(String k) {
        d.kind = k;
        if (k.equals("png") && d.png.isEmpty() && !pngs.isEmpty()) d.png = pngs.get(0);
        if (k.equals("mon") && d.species.isEmpty() && !mons.isEmpty()) d.species = mons.get(0).id;
    }

    private static String cycle(List<String> l, String cur, int dir) {
        if (l.isEmpty()) return cur;
        int i = l.indexOf(cur);
        return l.get(Math.floorMod((i < 0 ? 0 : i + dir), l.size()));
    }

    private void click() {
        if (minecraft != null)
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
    }

    private void save() {
        if (d.kind.equals("mon") && d.species.isEmpty()) return;
        if (d.kind.equals("png") && d.png.isEmpty()) return;
        CompoundTag t = new CompoundTag();
        t.putLong("pos", pos.asLong());
        t.put("d", d.toTag());
        if (ClientPlatform.INSTANCE.canSend(PosterPayloads.Edit.ID)) ClientPlatform.INSTANCE.send(new PosterPayloads.Edit(t));
        onClose();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double h, double v) {
        if (d.kind.equals("mon")) {
            scroll = Math.max(0, Math.min(scroll - (int) Math.signum(v) * 3, Math.max(0, shown.size() - LIST_ROWS)));
            return true;
        }
        return super.mouseScrolled(mx, my, h, v);
    }

    @Override
    public boolean charTyped(char chr, int modifiers) {
        return d.kind.equals("mon") && search.isFocused() && search.charTyped(chr, modifiers);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_PAGE_UP || keyCode == GLFW.GLFW_KEY_PAGE_DOWN) { // 2.3.0: controller LB / RB = previous / next kind
            String k = cycle(PosterData.KINDS, d.kind, keyCode == GLFW.GLFW_KEY_PAGE_DOWN ? 1 : -1);
            if (!k.equals(d.kind)) {
                setKind(k);
                if (!k.equals("mon")) search.setFocused(false);
                click();
            }
            return true;
        }
        if (d.kind.equals("mon") && search.isFocused() && keyCode != GLFW.GLFW_KEY_ESCAPE) return search.keyPressed(keyCode, scanCode, modifiers) || true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }
}
