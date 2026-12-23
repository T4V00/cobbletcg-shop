package dev.tcgshop.client.binder;

import dev.masterball.api.card.PrintVariant;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.Card3D;
import dev.tcgshop.client.screen.Draw;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import dev.tcgshop.TcgSounds;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static dev.tcgshop.client.screen.Draw.withAlpha;

/**
 * Zoomed view of a card inside the binders (overlay on the SAME screen, so the binder keeps its
 * scroll, filters and page). Dimmed background, the card centered at the largest scale that fits (63:88 ratio) with
 * a slight tilt that follows the mouse and holo foil depending on rarity, and below it name, set, rarity and variant.
 * Closed with ESC, right-click or a click outside the card.
 * 2.0.0: a {@link Context} says where the card comes from (binder, a shared message, a friend's page...) and registered
 * {@link Extension}s draw extra boxes under the info lines (friends who own it, price history, share actions).
 */
public final class CardZoom {
    private static final double OPEN_S = 0.18;
    /** 2.0.0: width of the extension boxes and the gap between them. */
    private static final int EXT_W = 280, EXT_GAP = 4;

    /** 2.0.0: where the zoomed card comes from. extra.st (ItemStack NBT) = that exact copy (variant / grade line). */
    public record Context(String source /* binder|personal|share|friend_page|trade|other */, @Nullable UUID from, String fromName, long msgId, CompoundTag extra) {
        public static final Context NONE = new Context("other", null, "", -1, new CompoundTag());
    }

    /** 2.0.0: an extra box under the info lines. height 0 = hidden this frame. Called on the render thread. */
    public interface Extension {
        int height(Catalog.Card card, boolean owned, Context ctx, int width);
        void render(GuiGraphics g, Catalog.Card card, boolean owned, Context ctx, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink);
    }

    private record Ext(String id, int order, Extension e) {}

    /** 2.0.0: registered extensions, sorted by order (client init only; replaced as a whole on change). */
    private static volatile List<Ext> EXTENSIONS = List.of();

    /** 2.0.0: client init; the same id replaces the previous one. Drawn under the info lines, by ascending order. */
    public static synchronized void addExtension(String id, int order, Extension e) {
        List<Ext> l = new ArrayList<>(EXTENSIONS);
        l.removeIf(x -> x.id().equals(id));
        if (e != null) l.add(new Ext(id, order, e));
        l.sort((a, b) -> a.order() != b.order() ? Integer.compare(a.order(), b.order()) : a.id().compareTo(b.id()));
        EXTENSIONS = List.copyOf(l);
    }

    private record Area(int x, int y, int w, int h, Runnable action) {}

    private Catalog.Card card;
    private boolean owned;
    private Context context = Context.NONE;
    /** 2.0.0: the exact copy from context.extra.st (parsed once on open), or null. */
    private ItemStack copy;
    /** 2.0.0: the grade / damage line of that copy (built once on open), or null. */
    private Component copyLine;
    private double openedAt;
    private float rx, ry;
    private double lastT;
    /** Current card rectangle (to know whether a click lands inside or outside). */
    private int cardX, cardY, cardW, cardH;
    /** 2.0.0: rectangle of the extension boxes (clicks there never close the view) and their click areas. */
    private int extX, extY, extW, extH;
    private final List<Area> areas = new ArrayList<>();
    /** 2.3.0: the GuiGraphics of the frame being drawn (for the sink's controller targets), null outside render. */
    @Nullable private GuiGraphics frameCtx;
    private final UpgradesPanel.Sink sink = (x, y, w, h, action) -> {
        areas.add(new Area(x, y, w, h, action));
        Hotspots.add(frameCtx, x, y, w, h); // 2.3.0: extension click areas are controller targets
    };
    /** 2.0.0: per-frame extension heights (reused array: no allocation while rendering). */
    private int[] extHeights = new int[0];

    public boolean isOpen() {
        return card != null;
    }

    public void open(Catalog.Card c, boolean owned) {
        open(c, owned, Context.NONE);
    }

    /** 2.0.0: open with a context (source, sender, message, extra data). */
    public void open(Catalog.Card c, boolean owned, Context ctx) {
        if (c == null) return;
        this.card = c;
        this.owned = owned;
        this.context = ctx == null ? Context.NONE : ctx;
        this.copy = parseCopy(this.context);
        List<Component> cl = copy == null ? List.of() : SpecialCards.lines(copy);
        this.copyLine = cl.isEmpty() ? null : cl.get(cl.size() - 1);
        this.openedAt = now();
        this.rx = 0;
        this.ry = 0;
        this.lastT = openedAt;
        areas.clear();
        sound(1.25f);
    }

    public Context context() {
        return context;
    }

    /** 2.0.0: the copy carried by the context (extra.st), or null. */
    @Nullable
    private static ItemStack parseCopy(Context ctx) {
        if (ctx.extra() == null || !ctx.extra().contains("st")) return null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        try {
            ItemStack st = ItemStack.parseOptional(mc.level.registryAccess(), ctx.extra().getCompound("st"));
            return st.isEmpty() ? null : st;
        } catch (Exception e) {
            return null;
        }
    }

    public void close() {
        if (card == null) return;
        card = null;
        areas.clear();
        sound(0.9f);
    }

    private static double now() {
        return System.nanoTime() / 1e9;
    }

    private static void sound(float pitch) {
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().play(SimpleSoundInstance.forUI(TcgSounds.CARD_FLIP, pitch, 0.6f));
    }

    // ------------------------------------------------------------------ render

    public void render(GuiGraphics ctx, int width, int height, int mouseX, int mouseY) {
        if (card == null) return;
        double t = now();
        float open = (float) Math.min(1.0, (t - openedAt) / OPEN_S);
        float ease = (float) Draw.easeOutCubic(open);
        var font = Ui.font();
        areas.clear();
        Hotspots.cover(); // 2.3.0: the veil covers the host screen: only the zoom's own controller targets stay

        // 2.0.0: extension boxes under the info lines (at most ~45% of the screen; the card shrinks to make room)
        List<Ext> exts = EXTENSIONS;
        if (extHeights.length < exts.size()) extHeights = new int[exts.size()];
        int ew = Math.min(EXT_W, width - 40);
        int extTotal = 0, extCap = Math.round(height * 0.45f);
        for (int i = 0; i < exts.size(); i++) {
            int h = 0;
            try { h = Math.max(0, exts.get(i).e().height(card, owned, context, ew)); } catch (RuntimeException ignored) {}
            if (h > 0 && extTotal + h + EXT_GAP > extCap) h = 0; // no room left: hidden this frame
            extHeights[i] = h;
            if (h > 0) extTotal += h + EXT_GAP;
        }

        // space reserved for the text below
        int textH = 48 + (copyLine != null ? 10 : 0) + extTotal;
        int maxH = Math.max(60, Math.min(height - 24 - textH, Math.round(height * 0.86f) - textH));
        int maxW = Math.max(40, width - 40);
        int ch = maxH, cw = Math.round(ch * Draw.CARD_RATIO);
        if (cw > maxW) { cw = maxW; ch = Math.round(cw / Draw.CARD_RATIO); }
        int top = Math.max(4, (height - ch - textH) / 2);
        int cx = width / 2, cy = top + ch / 2;
        cardX = cx - cw / 2;
        cardY = top;
        cardW = cw;
        cardH = ch;
        Hotspots.add(ctx, cardX, cardY, cardW, cardH); // 2.3.0: the card itself (a click there keeps the view open)
        ItemStack face = copy != null ? copy : card.stack();

        var m = ctx.pose();
        m.pushPose();
        m.translate(0, 0, 600);
        ctx.fill(0, 0, width, height, withAlpha(0xE0050508, ease));
        int rc = card.rarity().color;
        if (card.rarity().tier > 0 && owned) Draw.glow(ctx, cx, cy, cw * 1.05f, ch * 1.05f, rc, 0.35f * ease);
        ctx.flush();

        // gentle tilt: follows the mouse if it is over the card; otherwise, a slow sway
        boolean over = Ui.in(mouseX, mouseY, cardX, cardY, cardW, cardH);
        float tx, ty;
        if (over) {
            ty = Mth.clamp((mouseX - cx) / (cw / 2f), -1, 1) * 11f;
            tx = -Mth.clamp((mouseY - cy) / (ch / 2f), -1, 1) * 8f;
        } else {
            ty = (float) Math.sin(t * 0.9) * 3f;
            tx = (float) Math.cos(t * 0.7) * 1.5f;
        }
        float dt = (float) Mth.clamp(t - lastT, 0, 0.1);
        lastT = t;
        float k = 1f - (float) Math.exp(-dt * 10f);
        rx += (tx - rx) * k;
        ry += (ty - ry) * k;

        float scale = 0.85f + 0.15f * ease;
        m.pushPose();
        m.translate(cx, cy, 10);
        m.scale(scale, scale, 1);
        if (Draw.textureExists(card.texture())) {
            int tier = card.rarity().tier;
            int foil = !owned ? 0 : tier >= 3 ? 2 : tier >= 1 ? 1 : 0;
            Card3D.shadow(ctx, cw, ch, rx, ry, 0.6f, ease);
            Card3D.draw(ctx, card.texture(), cw, ch, rx, ry, ease, foil, 0, owned ? 0f : 0.55f, t);
        } else {
            ctx.fill(-cw / 2 + 4, -ch / 2 + 6, cw / 2 + 4, ch / 2 + 6, withAlpha(0xFF000000, 0.45f * ease));
            Draw.cardFace(ctx, card.texture(), face, -cw / 2f, -ch / 2f, cw, ch, ease);
            Ui.outline(ctx, -cw / 2, -ch / 2, cw, ch, withAlpha(rc, ease));
        }
        dev.tcgshop.client.partners.SignedOverlay.face(ctx, face, -cw / 2f, -ch / 2f, cw, ch, ease); // 2.3.0: gold signature + "To <player>"
        if (!owned) {
            ctx.flush();
            m.translate(0, 0, 5);
            int bw = Math.min(cw - 10, font.width(Component.translatable("tcgshop.binder.not_owned")) + 20);
            Ui.roundedGradient(ctx, -bw / 2, -9, bw, 18, 6, withAlpha(0xFF1A1D2A, 0.85f * ease), withAlpha(0xFF0E1018, 0.85f * ease));
            Ui.text(ctx, Component.translatable("tcgshop.binder.not_owned"), -bw / 2, -9, bw, 18, withAlpha(0xFFDDDDDD, Math.max(0.05f, ease)), true);
        }
        m.popPose();

        // text: name, set, rarity and variant
        int a = Math.max(5, Math.round(255 * ease)) << 24;
        int y = top + ch + 8;
        Draw.scaledCentered(ctx, card.name().copy().withStyle(ChatFormatting.BOLD), cx, y, 1.25f, (Ui.TEXT & 0xFFFFFF) | a);
        y += 15;
        Component info = Component.translatable("masterball.set." + card.set()).copy();
        if (card.number() >= 0) info = info.copy().append(Component.literal("  #" + String.format(java.util.Locale.ROOT, "%03d", card.number())));
        ctx.drawCenteredString(font, info, cx, y, (Ui.MUTED & 0xFFFFFF) | a);
        y += 11;
        Component rar = card.rarity().displayName().copy();
        PrintVariant v = PrintVariant.of(face);
        if (v != PrintVariant.STANDARD && v != PrintVariant.UNLIMITED) rar = rar.copy().append(Component.literal("  ·  ")).append(v.displayName());
        ctx.drawCenteredString(font, rar, cx, y, (rc & 0xFFFFFF) | a);
        y += 11;
        if (copyLine != null) { // 2.0.0: that copy's grade / damage line
            ctx.drawCenteredString(font, copyLine, cx, y, 0xFFFFFF | a);
            y += 10;
        }

        // 2.0.0: extensions
        extX = cx - ew / 2;
        extY = y + 2;
        extW = ew;
        extH = extTotal;
        int ey = extY;
        frameCtx = ctx;
        for (int i = 0; i < exts.size(); i++) {
            int h = extHeights[i];
            if (h <= 0) continue;
            ctx.flush();
            m.pushPose();
            m.translate(0, 0, 20);
            try {
                exts.get(i).e().render(ctx, card, owned, context, extX, ey, ew, mouseX, mouseY, sink);
            } catch (RuntimeException ex) {
                dev.tcgshop.TcgShop.LOGGER.warn("CardZoom extension {} failed: {}", exts.get(i).id(), ex.toString());
                addExtension(exts.get(i).id(), exts.get(i).order(), null); // 2.0.0: a broken extension is dropped, once
            }
            m.popPose();
            ey += h + EXT_GAP;
        }
        frameCtx = null;

        Component hint = Component.translatable("tcgshop.binder.zoom_close");
        Draw.scaledCentered(ctx, hint, cx, height - 12, 0.75f, (0x8A8FA8) | (Math.round(200 * ease) << 24));
        m.popPose();
    }

    // ------------------------------------------------------------------ input

    /** While the view is open it consumes all clicks: a right-click or a click outside the card closes it. */
    public boolean mouseClicked(double mx, double my, int button) {
        if (card == null) return false;
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            for (int i = areas.size() - 1; i >= 0; i--) {
                Area ar = areas.get(i);
                if (Ui.in(mx, my, ar.x(), ar.y(), ar.w(), ar.h())) {
                    ar.action().run();
                    return true;
                }
            }
            if (extH > 0 && Ui.in(mx, my, extX, extY, extW, extH)) return true; // 2.0.0: clicks on the boxes keep the view
        }
        if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT || !Ui.in(mx, my, cardX, cardY, cardW, cardH)) close();
        return true;
    }

    /** ESC (or the binder key) closes the view; all other keys are ignored while it is open. */
    public boolean keyPressed(int keyCode, int scanCode) {
        if (card == null) return false;
        if (keyCode == GLFW.GLFW_KEY_ESCAPE || keyCode == GLFW.GLFW_KEY_BACKSPACE || dev.tcgshop.client.TcgShopClient.OPEN_BINDER.matches(keyCode, scanCode)) close();
        return true;
    }
}
