package dev.tcgshop.client.progress;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.render.RenderCaches;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.progress.Objectives;
import dev.tcgshop.progress.ProgressConfig;
import dev.tcgshop.progress.ProgressMetrics;
import dev.tcgshop.shop.ShopTier;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.2.0: the objectives HUD (2.2.1: top-left by default, movable with {@link HudEditScreen}, translucent panel; always on
 * 2.3.0: its place, size, opacity and visibility come from the HUD layout, tcgshop-hud.json). Body: chapter row with the
 * tag (2.3.0: the pace grade chip is gone), the objective icon + title (chapter accent color) + subtitle, a medium explanation (3 lines, or 4 smaller
 * ones), a progress bar with the numbers and the reward, and, while the details key is unbound, "Assign a key to see
 * details". The details key toggles an expanded panel (steps, chapter checklist, overall %, rewards) that closes by
 * itself. Every text is wrapped once per sync / language / screen change: drawing allocates nothing.
 */
public final class ProgressHud {
    private ProgressHud() {}

    /** 2.2.1: panel colors without alpha; the alpha comes from the background opacity every frame (int math only). */
    private static final int BG_TOP = 0x161925, BG_BOTTOM = 0x0E1019;
    /** 2.2.1: the same at night (NightMode). */
    private static final int BG_TOP_NIGHT = 0x0C0E16, BG_BOTTOM_NIGHT = 0x07080D;
    /** 2.2.1: below this panel opacity the text gets a drop shadow so it stays readable over the world. */
    private static final int SHADOW_BELOW = 60;
    private static final int SUB = 0xFFE4E6EE, DESC = 0xFFA9AEC2, DIM = 0xFF7C8196, GOLD = 0xFFFFD34D, GREEN = 0xFF6BD38A, CYAN = 0xFF63D3E6;

    /** One row of the details panel. kind: 0 text, 1 section header, 2 bar, 3 separator. */
    private record Row(int kind, FormattedCharSequence text, int color, int indent, String right, int rightColor, float fill, int h, String lead) {
        Row(int kind, FormattedCharSequence text, int color, int indent, String right, int rightColor, float fill, int h) {
            this(kind, text, color, indent, right, rightColor, fill, h, "");
        }
    }

    private record Cache(int version, int gen, boolean hint, int screenH, int screenW,
                         int accent, ItemStack icon, String header, String tag, int tagColor,
                         FormattedCharSequence title, float titleScale, List<FormattedCharSequence> sub, List<FormattedCharSequence> desc,
                         boolean descSmall, boolean bar, float fill, String left, String right, int barColor,
                         FormattedCharSequence hintText, int bodyH, List<Row> details, int detailsH, int detailsDx, int detailsDy,
                         int artBottom) {} // 2.2.1: artBottom = DownloadBar.hudBottom() the layout was built for

    private static Cache cache;
    /** System time (ms) when the open details panel closes; 0 = closed. */
    private static long detailsUntil;
    private static long detailsOpenedAt;
    /** 2.2.1: frame state set at the start of each draw from the opacity (no allocation). */
    private static int bgTop, bgBottom, frameA;
    private static boolean shadow;

    static void reset() {
        cache = null;
        detailsUntil = 0;
    }

    public static void invalidate() {
        cache = null;
    }

    static void toggleDetails() {
        if (detailsOpen()) {
            detailsUntil = 0;
        } else {
            detailsOpenedAt = System.currentTimeMillis();
            detailsUntil = detailsOpenedAt + ProgressConfig.INSTANCE.detailsSeconds * 1000L;
        }
    }

    static boolean detailsOpen() {
        return detailsUntil > 0 && System.currentTimeMillis() < detailsUntil;
    }

    static void tickDetails() {
        if (detailsUntil > 0 && System.currentTimeMillis() >= detailsUntil) detailsUntil = 0;
    }

    /** Is the HUD drawn right now? */
    static boolean visible(Minecraft mc) {
        if (!dev.tcgshop.client.hud.Hud.shown(OBJ) || mc.player == null || mc.options.hideGui || mc.screen != null) return false;
        if (mc.getDebugOverlay().showDebugScreen()) return false;
        ClientProgress.View v = ClientProgress.current();
        return v.known() && !v.off();
    }

    // ------------------------------------------------------------------ drawing

    /**
     * 2.2.1: while official art downloads, the API draws its status line, per-set bar and overall bar at the top-left in
     * unscaled GUI px (from y = 4 down to {@link dev.masterball.api.client.images.DownloadBar#hudBottom()}): a top HUD
     * that overlaps them moves just below them instead of covering them. x / y are HUD units (GUI px / hudScale), so the
     * comparison is done in GUI px and the result is rounded up to whole units.
     */
    private static int artShift(int x, int y) {
        int bottom = dev.masterball.api.client.images.DownloadBar.hudBottom();
        if (bottom <= 0 || dev.tcgshop.client.hud.Hud.row(OBJ) == 2) return y; // 2.3.0: bottom-row anchors
        double scale = Math.max(0.1, hudScale());
        int right = dev.masterball.api.client.images.DownloadBar.hudRight(Minecraft.getInstance().getWindow().getGuiScaledWidth());
        if (x * scale >= right || y * scale >= bottom) return y;
        return (int) Math.ceil(bottom / scale);
    }

    static void render(GuiGraphics g, DeltaTracker delta) {
        Minecraft mc = Minecraft.getInstance();
        if (!visible(mc) || dev.tcgshop.client.calls.ClientCall.ringing() != null) return; // 2.4.0: a ringing call has the corner
        double scale = hudScale();
        int sw = HudLayout.units(g.guiWidth(), scale), sh = HudLayout.units(g.guiHeight(), scale);
        Cache c = ensure(mc, sw, sh);
        int x = posX(sw), y = artShift(x, posY(sh, c.bodyH()));
        Font font = mc.font;
        var pose = g.pose();
        pose.pushPose();
        if (scale != 1.0) pose.scale((float) scale, (float) scale, 1f);
        dev.tcgshop.client.hud.Hud.alpha(g, dev.tcgshop.client.hud.Hud.opacity(OBJ)); // 2.3.0: whole-HUD opacity
        frame();
        drawBody(g, font, c, x, y);
        if (detailsOpen() && !c.details().isEmpty()) drawDetails(g, font, c, x + c.detailsDx(), y + c.detailsDy());
        dev.tcgshop.client.hud.Hud.alpha(g, 1f);
        pose.popPose();
    }

    /** 2.3.0: the HUD layout entry of the objectives HUD (tcgshop-hud.json). */
    private static final String OBJ = dev.tcgshop.client.hud.HudElements.OBJECTIVES;

    /** 2.3.0: HUD scale from the HUD layout. */
    public static double hudScale() {
        return Math.max(0.1, dev.tcgshop.client.hud.Hud.scale(OBJ));
    }

    /**
     * 2.3.0: left edge in HUD units (GUI px / scale) from the 9-anchor layout (computed in GUI px, then converted),
     * kept inside the screen of {@code sw} units.
     */
    public static int posX(int sw) {
        double s = hudScale();
        int gx = dev.tcgshop.client.hud.Hud.x(OBJ, HudLayout.W, (int) Math.round(sw * s));
        return Math.max(0, Math.min((int) Math.round(gx / s), sw - HudLayout.W));
    }

    /** 2.3.0: top edge in HUD units for a body {@code bodyH} units tall. */
    public static int posY(int sh, int bodyH) {
        double s = hudScale();
        int gy = dev.tcgshop.client.hud.Hud.y(OBJ, bodyH, (int) Math.round(sh * s));
        return Math.max(0, Math.min((int) Math.round(gy / s), sh - Math.min(bodyH, sh)));
    }

    private static Cache ensure(Minecraft mc, int sw, int sh) {
        ClientProgress.View v = ClientProgress.current();
        Cache c = cache;
        boolean hint = ProgressKeys.unbound();
        int artBottom = dev.masterball.api.client.images.DownloadBar.hudBottom(); // 2.2.1: build() bakes the art shift into the layout
        if (c == null || c.version() != v.version() || c.gen() != RenderCaches.gen() || c.hint() != hint || c.screenH() != sh || c.screenW() != sw
                || c.artBottom() != artBottom)
            cache = c = build(mc, v, hint, sw, sh);
        return c;
    }

    /** 2.2.1: per-frame colors from the configured opacity. */
    private static void frame() {
        int op = dev.tcgshop.client.hud.Hud.bgPct(OBJ), a = HudLayout.bgAlpha(op); // 2.3.0: background opacity of the HUD layout
        boolean night = dev.tcgshop.client.ui.NightMode.active(); // 2.2.1: night mode: deeper panel (same opacity)
        bgTop = (a << 24) | (night ? BG_TOP_NIGHT : BG_TOP);
        bgBottom = (Math.min(255, a + a / 8) << 24) | (night ? BG_BOTTOM_NIGHT : BG_BOTTOM);
        frameA = Math.max(0x30, Math.min(0x99, a));
        shadow = op < SHADOW_BELOW;
    }

    /** 2.2.1: is there HUD data to preview (in the edit screen)? */
    public static boolean hasData() {
        ClientProgress.View v = ClientProgress.current();
        return v.known() && !v.off();
    }

    /** 2.2.1: body height of the HUD for the edit screen (HUD units), or -1 when there is no data to draw. */
    public static int previewHeight(int sw, int sh) {
        return hasData() ? ensure(Minecraft.getInstance(), sw, sh).bodyH() : -1;
    }

    /** 2.2.1: draws the body at (x, y) in HUD units (the caller has applied the HUD scale); the edit screen's preview. */
    public static void drawPreview(GuiGraphics g, int x, int y, int sw, int sh) {
        if (!hasData()) return;
        Cache c = ensure(Minecraft.getInstance(), sw, sh);
        frame();
        drawBody(g, Minecraft.getInstance().font, c, x, y);
    }

    private static void drawBody(GuiGraphics g, Font font, Cache c, int x, int y) {
        int w = HudLayout.W, h = c.bodyH(), a = c.accent();
        if ((bgTop >>> 24) > 0) Ui.roundGradient(g, x, y, w, h, bgTop, bgBottom);
        Ui.outline(g, x, y, w, h, withAlpha(a, frameA));
        g.fill(x + 1, y + 1, x + 4, y + h - 1, a);
        int tx = x + HudLayout.PAD_L, right = x + w - HudLayout.PAD_R;
        int ty = y + 5;
        // chapter row: label (small caps, accent), tag (optional / pinned) on the right (2.3.0: no grade chip)
        small(g, font, c.header(), tx, ty + 1, withAlpha(a, 0xE0), 0.8f);
        if (!c.tag().isEmpty()) {
            int tw = Math.round(font.width(c.tag()) * 0.7f);
            small(g, font, c.tag(), right - tw, ty + 2, c.tagColor(), 0.7f);
        }
        ty += 12;
        // icon + title + subtitle
        g.renderFakeItem(c.icon(), tx, ty + 1);
        int bx = tx + HudLayout.ICON + HudLayout.ICON_GAP;
        if (c.titleScale() < 1f) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(bx, ty + (1 - c.titleScale()) * 4, 0);
            pose.scale(c.titleScale(), c.titleScale(), 1f);
            g.drawString(font, c.title(), 0, 0, a, true);
            pose.popPose();
        } else {
            g.drawString(font, c.title(), bx, ty, a, true);
        }
        int sy = ty + HudLayout.LINE;
        for (FormattedCharSequence s : c.sub()) {
            g.drawString(font, s, bx, sy, SUB, shadow);
            sy += 9;
        }
        ty += Math.max(HudLayout.ICON + 2, HudLayout.LINE + c.sub().size() * 9 + 2);
        // description
        if (!c.desc().isEmpty()) {
            if (c.descSmall()) {
                var pose = g.pose();
                pose.pushPose();
                pose.translate(tx, ty, 0);
                pose.scale(HudLayout.DESC_SMALL, HudLayout.DESC_SMALL, 1f);
                int dy = 0;
                for (FormattedCharSequence s : c.desc()) {
                    g.drawString(font, s, 0, dy, DESC, shadow);
                    dy += HudLayout.LINE;
                }
                pose.popPose();
                ty += c.desc().size() * HudLayout.SMALL_LINE;
            } else {
                for (FormattedCharSequence s : c.desc()) {
                    g.drawString(font, s, tx, ty, DESC, shadow);
                    ty += HudLayout.LINE;
                }
            }
            ty += 3;
        }
        // progress bar + numbers + reward
        if (c.bar()) {
            Ui.progress(g, tx, ty, right - tx, 5, c.fill(), c.barColor());
            ty += 8;
            g.drawString(font, c.left(), tx, ty, 0xFFC8CCDA, shadow);
            if (!c.right().isEmpty()) g.drawString(font, c.right(), right - font.width(c.right()), ty, GOLD, shadow);
            ty += 12;
        }
        if (c.hintText() != null) {
            var pose = g.pose();
            pose.pushPose();
            pose.translate(tx, ty, 0);
            pose.scale(0.8f, 0.8f, 1f);
            g.drawString(font, c.hintText(), 0, 0, DIM, shadow);
            pose.popPose();
        }
    }

    private static void drawDetails(GuiGraphics g, Font font, Cache c, int x, int y) {
        int w = HudLayout.W, h = c.detailsH(), a = c.accent();
        if ((bgTop >>> 24) > 0) Ui.roundGradient(g, x, y, w, h, bgTop, bgBottom);
        Ui.outline(g, x, y, w, h, withAlpha(a, Math.min(0x77, frameA)));
        g.fill(x + 1, y + 1, x + 4, y + h - 1, withAlpha(a, 0xAA));
        int tx = x + HudLayout.PAD_L, right = x + w - HudLayout.PAD_R;
        int ty = y + 5;
        for (Row r : c.details()) {
            switch (r.kind()) {
                case 1 -> {
                    var pose = g.pose();
                    pose.pushPose();
                    pose.translate(tx, ty + 1, 0);
                    pose.scale(0.75f, 0.75f, 1f);
                    g.drawString(font, r.text(), 0, 0, r.color(), shadow);
                    pose.popPose();
                    if (!r.right().isEmpty()) small(g, font, r.right(), right - Math.round(font.width(r.right()) * 0.75f), ty + 1, r.rightColor(), 0.75f);
                }
                case 2 -> Ui.progress(g, tx, ty + 1, right - tx, 4, r.fill(), r.color());
                case 3 -> g.fill(tx, ty + 2, right, ty + 3, 0x22FFFFFF);
                default -> {
                    if (!r.lead().isEmpty()) g.drawString(font, r.lead(), tx, ty, withAlpha(c.accent(), 0xFF), shadow);
                    if (r.text() != null) g.drawString(font, r.text(), tx + r.indent(), ty, r.color(), shadow);
                    if (!r.right().isEmpty()) g.drawString(font, r.right(), right - font.width(r.right()), ty, r.rightColor(), shadow);
                }
            }
            ty += r.h();
        }
        // time left before the panel closes
        long left = detailsUntil - System.currentTimeMillis(), total = Math.max(1, detailsUntil - detailsOpenedAt);
        int tw = (int) Math.max(0, Math.min(w - 8, (w - 8) * left / (double) total));
        g.fill(x + 4, y + h - 2, x + 4 + tw, y + h - 1, withAlpha(a, 0x88));
    }

    private static void small(GuiGraphics g, Font font, String s, int x, int y, int color, float scale) {
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1f);
        g.drawString(font, s, 0, 0, color, shadow);
        pose.popPose();
    }

    // ------------------------------------------------------------------ cache

    private static Cache build(Minecraft mc, ClientProgress.View v, boolean hint, int sw, int sh) {
        Font font = mc.font;
        Objectives.Data data = Objectives.get();
        boolean free = v.freePlay() && (v.id().isEmpty() || v.optional());
        String id = v.id();
        Objectives.Objective ob = data.find(id);
        Objectives.Chapter ch = data.chapter(Math.min(v.chapter(), Math.max(1, data.chapterCount())));
        int accent = free || ch == null ? GOLD : ch.color();
        // chapter row
        String header;
        if (v.freePlay()) header = I18n.get("tcgshop.progress.hud.free").toUpperCase(Locale.ROOT);
        else header = I18n.get("tcgshop.progress.hud.chapter", v.chapter(), v.chapters(), I18n.get(ClientProgress.chapterKey(v.chapter()))).toUpperCase(Locale.ROOT);
        header = Ui.ellipsis(header, (int) ((HudLayout.CONTENT - 16 - 40) / 0.8f));
        String tag = "";
        int tagColor = CYAN;
        if (v.pinned()) tag = I18n.get("tcgshop.progress.hud.pinned").toUpperCase(Locale.ROOT);
        else if (v.optional() && !id.isEmpty()) tag = I18n.get("tcgshop.progress.optional_tag").toUpperCase(Locale.ROOT);
        else if (v.blocked()) { tag = I18n.get("tcgshop.progress.hud.locked").toUpperCase(Locale.ROOT); tagColor = 0xFFFF8A65; }
        // title / subtitle / description
        Component titleC, subC, descC;
        if (id.isEmpty()) {
            titleC = Component.translatable("tcgshop.progress.end.title");
            subC = Component.translatable(v.optTotal() > 0 && v.optDone() < v.optTotal() ? "tcgshop.progress.end.sub" : "tcgshop.progress.end.sub_all");
            descC = Component.translatable("tcgshop.progress.end.desc");
        } else {
            titleC = Component.translatable(ClientProgress.titleKey(id));
            subC = Component.translatable(ClientProgress.subKey(id));
            descC = Component.translatable(ClientProgress.descKey(id));
        }
        Component titleBold = titleC.copy().withStyle(Style.EMPTY.withBold(true));
        int tw = font.width(titleBold);
        float titleScale = 1f;
        int avail = HudLayout.TEXT_BESIDE_ICON;
        if (tw > avail) titleScale = Math.max(0.78f, avail / (float) tw);
        FormattedCharSequence title = Component.literal(Ui.ellipsis(titleC.getString(), (int) (avail / titleScale) - 6))
                .withStyle(Style.EMPTY.withBold(true)).getVisualOrderText();
        if (font.width(titleBold) <= (int) (avail / titleScale)) title = titleBold.getVisualOrderText();
        List<FormattedCharSequence> sub = cap(font, font.split(subC, HudLayout.TEXT_BESIDE_ICON), 2, subC.getString(), HudLayout.TEXT_BESIDE_ICON);
        List<FormattedCharSequence> desc = font.split(descC, HudLayout.CONTENT);
        boolean small = false;
        if (desc.size() > HudLayout.DESC_LINES) {
            int wSmall = (int) Math.floor(HudLayout.CONTENT / HudLayout.DESC_SMALL);
            desc = cap(font, font.split(descC, wSmall), HudLayout.DESC_LINES_SMALL, descC.getString(), wSmall);
            small = true;
        }
        // progress row
        boolean bar = true;
        float fill;
        String left, rightTxt;
        int barColor = accent;
        if (id.isEmpty()) {
            fill = v.optTotal() > 0 ? v.optDone() / (float) v.optTotal() : 1f;
            left = v.optTotal() > 0 ? I18n.get("tcgshop.progress.hud.optional_count", v.optDone(), v.optTotal()) : I18n.get("tcgshop.progress.hud.all_done");
            rightTxt = Math.round(v.pct() * 100) + "%";
            barColor = GOLD;
        } else {
            String metric = ob == null ? v.metric() : ob.metric();
            long cur = v.cur(), tgt = Math.max(1, v.tgt());
            // 2.2.2: an unfinished objective never shows a full bar (rounding hid e.g. 99.97T of 100T)
            fill = (cur < tgt ? Math.min(999, HudLayout.fill(Math.max(0, cur), tgt, 1000)) : HudLayout.fill(Math.max(0, cur), tgt, 1000)) / 1000f;
            if (ProgressMetrics.TIER.contains(metric)) {
                left = (cur < 0 ? I18n.get("tcgshop.progress.hud.no_shop") : tierName((int) cur)) + " → " + tierName((int) tgt);
                fill = cur < 0 ? 0f : Math.min(1f, (cur + 1) / (float) (tgt + 1));
            } else if (ProgressMetrics.MONEY.contains(metric)) {
                String c = compact(cur);
                if (cur < tgt && c.equals(compact(tgt))) c = "<" + c; // 2.2.2: never "100T / 100T" while still short
                left = c + " / " + compact(tgt);
            } else if (tgt == 1) {
                left = I18n.get(v.blocked() ? "tcgshop.progress.hud.locked_hint" : cur >= 1 ? "tcgshop.progress.hud.almost" : "tcgshop.progress.hud.todo");
            } else {
                left = PriceService.groupDots(Math.max(0, cur)) + " / " + PriceService.groupDots(tgt);
            }
            rightTxt = v.reward() > 0 ? "+" + PriceService.format(v.reward()) : "";
            int maxLeft = HudLayout.CONTENT - font.width(rightTxt) - 6;
            left = Ui.ellipsis(left, maxLeft);
        }
        FormattedCharSequence hintText = hint ? Component.translatable("tcgshop.progress.assign_key").withStyle(ChatFormatting.ITALIC).getVisualOrderText() : null;
        int bodyH = HudLayout.bodyHeight(1, sub.size(), desc.size(), small, bar, hint);
        ItemStack icon = icon(ob != null ? ob.icon() : data.endGoal().icon(), ch != null ? ch.icon() : "");
        int x = posX(sw), y = artShift(x, posY(sh, bodyH)); // 2.3.0: HUD layout position
        // 2.2.0: details go under the body; 2.2.1: or above it (HUD near the bottom), or beside it (small GUI), whichever fits
        List<Row> details = new ArrayList<>();
        int full = details(font, v, data, accent, ob, Integer.MAX_VALUE / 2, new ArrayList<>());
        int below = HudLayout.detailsRoom(sh, y, bodyH), above = Math.max(0, y - HudLayout.GAP - 4);
        boolean bottomAligned = dev.tcgshop.client.hud.Hud.row(OBJ) == 2;
        int sideRoom = bottomAligned ? y + bodyH - 4 : sh - y - 4;
        int sideDx = x >= HudLayout.W + HudLayout.GAP ? -HudLayout.W - HudLayout.GAP
                : sw - x - HudLayout.W >= HudLayout.W + HudLayout.GAP ? HudLayout.W + HudLayout.GAP : 0;
        int mode; // 0 below, 1 above, 2 side
        if (full <= below) mode = 0;
        else if (full <= above) mode = 1;
        else if (sideDx != 0 && sideRoom > Math.max(below, above)) mode = 2;
        else mode = above > below ? 1 : 0;
        int room = mode == 0 ? below : mode == 1 ? above : sideRoom;
        int detailsH = details(font, v, data, accent, ob, room, details);
        int dx = mode == 2 ? sideDx : 0;
        int dy = mode == 0 ? bodyH + HudLayout.GAP : mode == 1 ? -HudLayout.GAP - detailsH : bottomAligned ? bodyH - detailsH : 0;
        return new Cache(v.version(), RenderCaches.gen(), hint, sh, sw, accent, icon, header, tag, tagColor,
                title, titleScale, sub, desc, small, bar, fill, left, rightTxt, barColor, hintText, bodyH, List.copyOf(details), detailsH, dx, dy,
                dev.masterball.api.client.images.DownloadBar.hudBottom());
    }

    /** Builds the details rows into {@code out} (cut to fit {@code room}); returns the panel height (0 = no panel). */
    private static int details(Font font, ClientProgress.View v, Objectives.Data data, int accent, Objectives.Objective ob, int room, List<Row> out) {
        if (room < 40) return 0;
        List<Row> rows = new ArrayList<>();
        int wText = HudLayout.CONTENT;
        // 1. steps
        rows.add(section(I18n.get(ob == null ? "tcgshop.progress.hud.legend_steps" : "tcgshop.progress.hud.steps"), accent, "", 0));
        if (ob != null) {
            int n = 0;
            for (int i = 1; i <= 4; i++) {
                String key = ClientProgress.detailKey(ob.id(), i);
                if (!I18n.exists(key)) continue;
                n++;
                List<FormattedCharSequence> lines = font.split(Component.translatable(key), wText - 10);
                for (int j = 0; j < lines.size(); j++)
                    rows.add(new Row(0, lines.get(j), 0xFFD0D4E0, 10, "", 0, 0, 10, j == 0 ? n + "." : ""));
            }
            if (v.blocked()) rows.add(new Row(0, Component.translatable("tcgshop.progress.hud.locked_hint").withStyle(ChatFormatting.ITALIC).getVisualOrderText(),
                    0xFFFF8A65, 0, "", 0, 0, 10));
        } else {
            for (FormattedCharSequence s : font.split(Component.translatable("tcgshop.progress.end.details"), wText)) rows.add(new Row(0, s, 0xFFD0D4E0, 0, "", 0, 0, 10));
        }
        rows.add(new Row(3, null, 0, 0, "", 0, 0, 5));
        // 2. chapter checklist
        String chTitle = v.freePlay() ? I18n.get("tcgshop.progress.hud.optional_list")
                : I18n.get("tcgshop.progress.hud.chapter", v.chapter(), v.chapters(), I18n.get(ClientProgress.chapterKey(v.chapter())));
        int doneHere = 0, countHere = 0;
        for (ClientProgress.Entry e : v.list()) if (!e.optional()) { countHere++; if (e.done() || e.skipped()) doneHere++; }
        rows.add(section(chTitle, accent, v.freePlay() ? v.optDone() + "/" + v.optTotal() : doneHere + "/" + countHere, 0xFFC8CCDA));
        if (!v.freePlay() && I18n.exists(ClientProgress.chapterDescKey(v.chapter())))
            for (FormattedCharSequence s : font.split(Component.translatable(ClientProgress.chapterDescKey(v.chapter())), wText))
                rows.add(new Row(0, s, DIM, 0, "", 0, 0, 10));
        for (ClientProgress.Entry e : v.list()) {
            String glyph = e.done() ? "✔" : e.skipped() ? "–" : e.id().equals(v.id()) ? "▶" : "•";
            int color = e.done() ? GREEN : e.skipped() ? 0xFF5C6070 : e.id().equals(v.id()) ? accent : 0xFFE4E6EE;
            String right = e.skipped() ? I18n.get("tcgshop.progress.hud.skipped") : e.optional() ? I18n.get("tcgshop.progress.optional_tag") : "";
            int rightColor = e.skipped() ? 0xFF5C6070 : CYAN;
            String t = glyph + " " + I18n.get(ClientProgress.titleKey(e.id()));
            t = Ui.ellipsis(t, wText - font.width(right) - 4);
            rows.add(new Row(0, Component.literal(t).getVisualOrderText(), color, 0, right, rightColor, 0, 10));
        }
        rows.add(new Row(3, null, 0, 0, "", 0, 0, 5));
        // 3. overall (2.3.0: no pace grade)
        rows.add(section(I18n.get("tcgshop.progress.hud.overall", v.done(), v.total(), Math.round(v.pct() * 100)), accent, "", 0));
        rows.add(new Row(2, null, accent, 0, "", 0, (float) Math.max(0, Math.min(1, v.pct())), 7));
        // 4. rewards
        rows.add(new Row(3, null, 0, 0, "", 0, 0, 5));
        rows.add(section(I18n.get("tcgshop.progress.hud.rewards"), accent, "", 0));
        if (v.reward() > 0) rows.add(reward(font, "tcgshop.progress.hud.rew_next", v.reward()));
        if (!v.freePlay() && v.chapterRewardLeft() > 0) rows.add(reward(font, "tcgshop.progress.hud.rew_chapter", v.chapterRewardLeft()));
        if (!v.end() && v.endReward() > 0) rows.add(reward(font, "tcgshop.progress.hud.rew_legend", v.endReward()));
        if (v.owed() > 0) rows.add(reward(font, "tcgshop.progress.hud.rew_owed", v.owed()));
        if (v.end()) rows.add(new Row(0, Component.translatable("tcgshop.progress.hud.legend_done").getVisualOrderText(), GOLD, 0, "", 0, 0, 10));
        // fit
        int chrome = 5 + 5;
        int h = chrome;
        Row ellipsis = new Row(0, Component.literal("…").getVisualOrderText(), DIM, 0, "", 0, 0, 10);
        for (int i = 0; i < rows.size(); i++) {
            Row r = rows.get(i);
            if (h + r.h() + (i < rows.size() - 1 ? ellipsis.h() : 0) > room) {
                out.add(ellipsis);
                h += ellipsis.h();
                break;
            }
            out.add(r);
            h += r.h();
        }
        return h;
    }

    private static Row section(String text, int accent, String right, int rightColor) {
        return new Row(1, Component.literal(text.toUpperCase(Locale.ROOT)).getVisualOrderText(), withAlpha(accent, 0xE0), 0, right, rightColor, 0, 10);
    }

    private static Row reward(Font font, String key, long amount) {
        return new Row(0, Component.translatable(key).getVisualOrderText(), 0xFFC8CCDA, 0, "+" + PriceService.format(amount), GOLD, 0, 10);
    }

    /** At most {@code max} lines; the last one ends with "…" when the text was longer. */
    private static List<FormattedCharSequence> cap(Font font, List<FormattedCharSequence> lines, int max, String plain, int width) {
        if (lines.size() <= max) return lines;
        List<FormattedCharSequence> out = new ArrayList<>(lines.subList(0, max - 1));
        // rebuild the last line from the plain text: everything not shown yet, cut with an ellipsis
        StringBuilder shown = new StringBuilder();
        for (FormattedCharSequence l : out) l.accept((i, style, cp) -> { shown.appendCodePoint(cp); return true; });
        String rest = plain.length() > shown.length() ? plain.substring(Math.min(plain.length(), shown.length())).trim() : "";
        out.add(Component.literal(Ui.ellipsis(rest, width)).getVisualOrderText());
        return out;
    }

    private static ItemStack icon(String id, String fallback) {
        Item it = item(id);
        if (it == Items.AIR) it = item(fallback);
        return new ItemStack(it == Items.AIR ? Items.PAPER : it);
    }

    private static Item item(String id) {
        if (id == null || id.isEmpty()) return Items.AIR;
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
    }

    static String tierName(int rank) {
        return I18n.get("tcgshop.shop.tier." + ShopTier.byRank(rank).key);
    }

    /** 9.999 / 12.5k / 1.25M / 3.4B (the HUD row is narrow). */
    static String compact(long v) {
        long a = Math.abs(v);
        if (a < 10_000) return PriceService.groupDots(v);
        String[] u = {"k", "M", "B", "T"};
        double d = v;
        int i = -1;
        while (Math.abs(d) >= 1000 && i < u.length - 1) { d /= 1000; i++; }
        String n = Math.abs(d) >= 100 ? String.format(Locale.ROOT, "%.0f", d) : String.format(Locale.ROOT, "%.1f", d);
        if (n.endsWith(".0")) n = n.substring(0, n.length() - 2);
        return n + u[i];
    }

    static int withAlpha(int argb, int alpha) {
        return (alpha << 24) | (argb & 0xFFFFFF);
    }
}
