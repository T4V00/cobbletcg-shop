package dev.tcgshop.client.partners;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.client.art.CardArt;
import dev.masterball.api.client.images.OfficialArt;
import dev.tcgshop.calls.CallScripts;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.calls.CallArt;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Partners;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import dev.tcgshop.partners.Expressions;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.3.0: a partner's picture: the video feed ({@link #draw}) and the round avatar ({@link #head}).
 * <p>
 * The official art is a crop of one of the partner's catalog cards (partners.json), used ONLY when that card is
 * approved, its image is downloaded (OfficialArt, the player's consent) and the player does not use the generated card
 * faces (the same texture id would then serve a generated face with another layout). Otherwise: the legacy pixel
 * professor (oak / elm / birch / rowan, CallArt sprite sheets) or a clean placeholder (accent panel + initials + name).
 */
public final class PartnerPortrait {
    private PartnerPortrait() {}

    private static final Set<String> REQUESTED = new HashSet<>();

    // ------------------------------------------------------------------ identity

    /** The partner's name, or the professor's when no partner (prof = the legacy professor id of the call). */
    public static Component name(String partner, String prof) {
        if (ContactArt.is(partner)) return ContactArt.name(partner); // 2.4.0
        if (partner != null && !partner.isEmpty() && Partners.find(partner) != null) return Component.translatable(Partners.nameKey(partner));
        return Component.translatable("tcgshop.prof." + (prof == null || prof.isEmpty() ? "oak" : prof));
    }

    public static int accent(String partner, String prof) {
        if (ContactArt.is(partner)) return ContactArt.accent(partner); // 2.4.0
        Partners.Partner p = partner == null ? null : Partners.find(partner);
        return p != null ? p.accent() : CallArt.accent(prof == null || prof.isEmpty() ? "oak" : prof);
    }

    /** A call's mood ("neutral", "smile", "thinking") as a partner card mood. */
    public static String mood(String callMood) {
        return switch (callMood == null ? "" : callMood) {
            case "smile", "happy" -> "happy";
            case "thinking" -> "thinking";
            case "serious" -> "serious";
            case "flustered" -> "flustered";
            default -> "neutral";
        };
    }

    // ------------------------------------------------------------------ official art + fan art (2.3.0 phase 4)

    /**
     * 2.3.0 (phase 4): one picture a partner can be drawn with: an approved official card crop or a credited fan art image.
     * aspect = image width / height; credit = "" (official card with no known illustrator) or the name to credit.
     */
    public record Art(String key, ResourceLocation tex, float[] video, float[] face, float aspect, String credit, boolean fan) {}

    /** 2.3.0 (phase 4): the rotation seed (CallScreen sets it per line); the same seed always picks the same picture. */
    private static long seed;
    private record Choice(long seed, String key) {}
    private static final Map<String, Choice> CHOICES = new HashMap<>();
    /** 2.3.0 (phase 4): the picture last drawn per partner (the next pick avoids it when there is another choice). */
    private static final Map<String, String> SHOWN = new HashMap<>();

    /** 2.3.0 (phase 4): a new line / call / screen: the next mood request picks again (Expressions, never the same twice). */
    public static void rotate(long newSeed) {
        seed = newSeed;
    }

    /** The first APPROVED card for this mood, else the first approved card, else null (never an unapproved one). */
    @Nullable
    public static Partners.Card card(String partner, String mood) {
        Partners.Partner p = partner == null ? null : Partners.find(partner);
        if (p == null) return null;
        Partners.Card first = null;
        for (Partners.Card c : p.cards()) {
            if (!c.approved()) continue;
            if (c.mood().equals(mood)) return c;
            if (first == null) first = c;
        }
        return first;
    }

    /** Whether the official crop can be drawn now (asks for the download once per session). */
    public static boolean ready(@Nullable Partners.Card c) {
        if (c == null || !c.approved()) return false;
        // 2.3.0: only remember the key once the request can actually queue (downloads on for its set); while art is off
        // it is retried on later frames (cheap: request is O(1)), so turning downloads on later still fetches it
        try {
            if (!REQUESTED.contains(c.key()) && OfficialArt.enabledFor(c.set())) {
                REQUESTED.add(c.key());
                OfficialArt.request(OfficialArt.Kind.CARD, c.set(), c.leaf());
            }
        } catch (Throwable ignored) {
            // art engine unavailable: fallback art
        }
        try {
            return !CardArt.original() && OfficialArt.has(OfficialArt.Kind.CARD, c.set(), c.leaf());
        } catch (Throwable t) {
            return false;
        }
    }

    private static Art art(Partners.Card c) {
        return new Art(c.key(), texture(c), c.video(), c.face(), Partners.CARD_ASPECT, c.illustrator(), false);
    }

    private static Art art(FanArt.Entry f) {
        return new Art(f.key(), f.tex(), f.meta().video(), f.meta().face(), f.aspect(), f.meta().artist(), true);
    }

    /**
     * 2.3.0 (phase 4): every picture of this mood that can be drawn now (approved + downloaded cards, then fan art; only
     * the fan art when preferFanArt and there is some), else every drawable picture of any mood. Asks for the download of
     * every approved card of the partner (the ones that may be shown).
     */
    public static List<Art> pool(String partner, String mood) {
        Partners.Partner p = partner == null ? null : Partners.find(partner);
        if (p == null) return List.of();
        List<Art> same = new ArrayList<>(), any = new ArrayList<>(), fanSame = new ArrayList<>(), fanAny = new ArrayList<>();
        for (Partners.Card c : p.cards()) {
            if (!ready(c)) continue;
            Art a = art(c);
            any.add(a);
            if (c.mood().equals(mood)) same.add(a);
        }
        for (FanArt.Entry f : FanArt.of(p.id())) {
            Art a = art(f);
            fanAny.add(a);
            if (f.meta().mood().equals(mood)) fanSame.add(a);
        }
        boolean prefer = dev.tcgshop.calls.CallsConfig.INSTANCE.preferFanArt;
        if (prefer && !fanSame.isEmpty()) return fanSame;
        if (!same.isEmpty() || !fanSame.isEmpty()) {
            same.addAll(fanSame);
            return same;
        }
        if (prefer && !fanAny.isEmpty()) return fanAny;
        any.addAll(fanAny);
        return any;
    }

    /** 2.3.0 (phase 4): the picture for a mood under the current rotation seed (stable until the seed changes), or null. */
    @Nullable
    public static Art art(String partner, String mood) {
        List<Art> pool = pool(partner, mood);
        if (pool.isEmpty()) return null;
        String ck = partner + "|" + mood;
        Choice c = CHOICES.get(ck);
        if (c != null && c.seed() == seed) for (Art a : pool) if (a.key().equals(c.key())) return a;
        int avoid = -1;
        String last = SHOWN.get(partner);
        for (int i = 0; i < pool.size() && last != null; i++) if (pool.get(i).key().equals(last)) avoid = i;
        Art a = pool.get(Expressions.pick(pool.size(), seed ^ (ck.hashCode() * 0x9E3779B1L), avoid));
        CHOICES.put(ck, new Choice(seed, a.key()));
        return a;
    }

    /** 2.3.0 (phase 4): the avatar picture: stable (the first neutral picture, any mood otherwise), fan art first if preferred. */
    @Nullable
    public static Art avatar(String partner) {
        List<Art> pool = pool(partner, "neutral");
        return pool.isEmpty() ? null : pool.get(0);
    }

    public static boolean hasOfficial(String partner, String mood) {
        return art(partner, mood) != null;
    }

    /** A legacy pixel professor without official art now: callers keep their animated sprite + lab scene. */
    public static boolean legacyLook(String partner, String mood) {
        return CallScripts.PROFS.contains(partner) && !hasOfficial(partner, mood);
    }

    /** Queues the official images of every approved card of these partners (picker). */
    public static void requestAll(Iterable<Partners.Partner> partners) {
        for (Partners.Partner p : partners) for (Partners.Card c : p.cards()) if (c.approved()) ready(c);
    }

    private static ResourceLocation texture(Partners.Card c) {
        return CardInfo.texture(ResourceLocation.fromNamespaceAndPath("masterball", c.set() + "/cards/" + c.leaf()));
    }

    /**
     * The picture's video crop drawn to cover x, y, w, h (the crop is trimmed to the target's aspect around its centre).
     * zoom >= 1 narrows it further; panX / panY in -1..1 move the narrowed window inside the crop.
     */
    private static void crop(GuiGraphics g, Art art, int x, int y, int w, int h, float zoom, float panX, float panY) {
        float[] v = art.video();
        float u0 = v[0], v0 = v[1], uw = v[2], vh = v[3];
        float target = w / (float) Math.max(1, h), aspect = uw * art.aspect() / vh;
        float cu = u0 + uw / 2, cv = v0 + vh / 2;
        if (aspect > target) uw = vh * target / art.aspect();
        else vh = uw * art.aspect() / target;
        float z = Math.max(1f, zoom);
        float nuw = uw / z, nvh = vh / z;
        cu += (uw - nuw) / 2 * Math.max(-1, Math.min(1, panX));
        cv += (vh - nvh) / 2 * Math.max(-1, Math.min(1, panY));
        float a = Math.max(0, Math.min(1 - nuw, cu - nuw / 2)), b = Math.max(0, Math.min(1 - nvh, cv - nvh / 2));
        g.blit(art.tex(), x, y, w, h, a * 1000f, b * 1000f, Math.max(1, Math.round(nuw * 1000)), Math.max(1, Math.round(nvh * 1000)), 1000, 1000);
    }

    /**
     * 2.3.0 (phase 4): the discreet "Art: &lt;name&gt;" credit in the bottom-right corner of a rect (small font, low alpha,
     * a faint backing so it stays readable on light art). Nothing when the name is unknown.
     */
    public static void credit(GuiGraphics g, @Nullable String name, int x, int y, int w, int h) {
        if (name == null || name.isBlank() || w < 24 || h < 10) return;
        Font font = Minecraft.getInstance().font;
        float s = h >= 120 ? 0.75f : 0.5f;
        String text = Ui.ellipsis(Component.translatable("tcgshop.partner.art_credit", name).getString(), Math.round((w - 4) / s));
        int tw = Math.round(font.width(text) * s), th = Math.round(9 * s);
        int tx = x + w - tw - 3, ty = y + h - th - 2;
        g.flush();
        var pose = g.pose();
        pose.pushPose();
        pose.translate(0, 0, 50);
        g.fill(tx - 1, ty - 1, tx + tw + 1, ty + th, 0x38000000);
        pose.translate(tx, ty, 0);
        pose.scale(s, s, 1);
        g.drawString(font, text, 0, 0, 0x9CFFFFFF, false);
        pose.popPose();
    }

    // ------------------------------------------------------------------ drawing

    /** The video feed picture, still (Professor app, picker preview). */
    public static void draw(GuiGraphics g, String partner, String mood, int x, int y, int w, int h) {
        drawAnimated(g, partner, mood, x, y, w, h, 0, 0);
    }

    /**
     * The video feed picture with a slow pan (t = seconds) and a pulse while talking (talk 0..1). Clipped to the rect.
     * 2.3.0 (phase 4): the picture rotates among the mood's cards / fan art (see {@link #rotate}) and shows its credit.
     */
    public static void drawAnimated(GuiGraphics g, String partner, String mood, int x, int y, int w, int h, double t, float talk) {
        if (ContactArt.is(partner)) { // 2.4.0
            ContactArt.feed(g, partner, x, y, w, h, t);
            return;
        }
        g.enableScissor(x, y, x + w, y + h);
        Art a = art(partner, mood);
        if (a != null) {
            float zoom = 1.06f + talk * 0.012f * (float) Math.abs(Math.sin(t * 9));
            float bob = talk * (float) Math.sin(t * 7) * 0.15f;
            g.flush();
            crop(g, a, x, y, w, h, zoom, (float) Math.sin(t * 0.13), (float) Math.cos(t * 0.11) * 0.6f + bob);
            SHOWN.put(partner, a.key());
            credit(g, a.credit(), x, y, w, h);
        } else if (CallScripts.PROFS.contains(partner)) {
            legacyFeed(g, partner, x, y, w, h, t);
        } else {
            placeholder(g, partner, x, y, w, h);
        }
        g.disableScissor();
    }
    /** 2.4.0: the partner's Pokemon in front of the camera. False when no picture of it is on this computer (yet). */
    public static boolean drawMon(GuiGraphics g, String partner, String species, int x, int y, int w, int h, double t) {
        List<Partners.Card> all = MonArt.cards(partner, species);
        List<Partners.Card> now = new ArrayList<>();
        for (Partners.Card c : all) if (ready(c)) now.add(c);
        if (now.isEmpty()) return false;
        Art a = art(now.get((int) Math.floorMod(seed ^ species.hashCode(), (long) now.size())));
        g.enableScissor(x, y, x + w, y + h);
        g.flush();
        crop(g, a, x, y, w, h, 1.1f, (float) Math.sin(t * 0.35) * 0.8f, (float) Math.cos(t * 0.27) * 0.7f); // held by hand
        g.disableScissor();
        return true;
    }

    private static void legacyFeed(GuiGraphics g, String prof, int x, int y, int w, int h, double t) {
        float s = Math.max(w / (float) CallArt.LAB_W, h / (float) CallArt.LAB_H);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x + (w - CallArt.LAB_W * s) / 2f, y + (h - CallArt.LAB_H * s) / 2f, 0);
        pose.scale(s, s, 1);
        g.blit(CallArt.lab(prof), 0, 0, 0, 0, CallArt.LAB_W, CallArt.LAB_H, CallArt.LAB_W, CallArt.LAB_H);
        pose.popPose();
        float size = Math.min(h * 0.98f, w * 0.8f);
        boolean blink = t > 0 && (t % 4.1) < 0.13;
        CallArt.portrait(g, prof, blink ? CallArt.BLINK : CallArt.NEUTRAL, x + (w - size) / 2f, y + h - size, size);
    }

    /** No approved / downloaded art: the accent colour, big initials and the name. */
    public static void placeholder(GuiGraphics g, String partner, int x, int y, int w, int h) {
        Font font = Minecraft.getInstance().font;
        int acc = accent(partner, "");
        g.fillGradient(x, y, x + w, y + h, Ui.brighten(acc, 18), Ui.darken(acc, 55));
        // soft diagonal stripes
        Draw.managed(g, () -> {
            for (int i = -h; i < w; i += 12) g.fill(x + Math.max(0, i), y, x + Math.max(0, Math.min(w, i + 4)), y + h, 0x0CFFFFFF);
        });
        String name = name(partner, "").getString();
        String ini = initials(name);
        int r = Math.max(8, Math.min(h / 3, w / 4));
        int cx = x + w / 2, cy = y + h / 2 - (h >= 50 ? 6 : 0);
        Ui.rounded(g, cx - r - 1, cy - r - 1, r * 2 + 2, r * 2 + 2, r + 1, 0x60FFFFFF);
        Ui.rounded(g, cx - r, cy - r, r * 2, r * 2, r, Ui.darken(acc, 30));
        float s = Math.max(1f, r / 7f);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        pose.scale(s, s, 1);
        g.drawString(font, ini, -font.width(ini) / 2, -4, 0xFFFFFFFF, true);
        pose.popPose();
        if (h >= 50) g.drawCenteredString(font, Ui.ellipsis(name, w - 6), cx, cy + r + 4, 0xFFFFFFFF);
    }

    /**
     * The round avatar: the avatar picture's face crop (2.3.0 phase 4: fan art too, credited inside the bottom of the circle
     * when the avatar is big enough to read it, r >= 12), the legacy professor's head, or initials on the accent colour.
     */
    public static void head(GuiGraphics g, String partner, int cx, int cy, int r) {
        if (ContactArt.is(partner)) { // 2.4.0
            ContactArt.head(g, partner, cx, cy, r);
            return;
        }
        Art a = avatar(partner);
        if (a != null) {
            float[] f = a.face();
            Ui.rounded(g, cx - r, cy - r, r * 2, r * 2, r, 0xFF20263A);
            Draw.circleTexture(g, a.tex(), cx, cy, r, f[0], f[1], f[2], f[2] * a.aspect());
            if (a.fan() && r >= 12) credit(g, a.credit(), cx - r, cy, r * 2, r);
            return;
        }
        int acc = accent(partner, "");
        if (CallScripts.PROFS.contains(partner)) {
            Ui.rounded(g, cx - r, cy - r, r * 2, r * 2, r, Ui.darken(acc, 50));
            Draw.circleTexture(g, CallArt.prof(partner), cx, cy, r, 48f / CallArt.SHEET_W, 34f / CallArt.FRAME, 20f / CallArt.SHEET_W, 20f / CallArt.FRAME);
            return;
        }
        Ui.rounded(g, cx - r, cy - r, r * 2, r * 2, r, acc);
        Ui.rounded(g, cx - r + 2, cy - r + 2, r * 2 - 4, r * 2 - 4, r - 2, Ui.darken(acc, 25));
        Font font = Minecraft.getInstance().font;
        String ini = initials(name(partner, "").getString());
        float s = Math.max(0.6f, r / 9f);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(cx, cy, 0);
        pose.scale(s, s, 1);
        g.drawString(font, ini, -font.width(ini) / 2, -4, 0xFFFFFFFF, true);
        pose.popPose();
    }

    /** Up to 2 initials, skipping titles that end with a dot ("Prof. Oak" -> "O", "Lt. Surge" -> "S"). */
    static String initials(String name) {
        StringBuilder sb = new StringBuilder();
        for (String w : name.trim().split("\\s+")) {
            if (w.isEmpty() || w.endsWith(".")) continue;
            sb.appendCodePoint(Character.toUpperCase(w.codePointAt(0)));
            if (sb.length() >= 2) break;
        }
        if (sb.length() == 0 && !name.isBlank()) sb.appendCodePoint(Character.toUpperCase(name.trim().codePointAt(0)));
        return sb.toString();
    }
}
