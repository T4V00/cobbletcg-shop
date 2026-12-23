package dev.tcgshop.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.DisplayLod;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.Roulette;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.TcgBlocks;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Shop rendering: life-size products on multi-block furniture (cards are drawn with the
 * same system as a vanilla item frame, plus each furniture piece's tilt), highlight of the targeted
 * product, cardboard booster boxes with folds and opening animation, posters, table, register and roulette.
 */
public final class ShopRenderers {
    private static final ResourceLocation WHITE = ResourceLocation.withDefaultNamespace("textures/block/white_concrete.png");
    private static final ResourceLocation MYSTERY = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/mystery_box.png");
    private static final ResourceLocation CARDBOARD = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/cardboard.png");
    private static final ResourceLocation CARDBOARD_EDGE = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/cardboard_edge.png");
    private static final ResourceLocation PRINT = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/box_print.png");
    private static final ResourceLocation WRAP = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/shrink_wrap.png");
    /** 2.2.0: booster box foil band (rows 0-15), perforations (16-23), barcode + age rating (24-31). tools/gen_models_22.py */
    private static final ResourceLocation FOIL = ResourceLocation.fromNamespaceAndPath("tcgshop", "textures/block/box_foil_22.png");
    private static final Map<String, ResourceLocation> PACK_TEX = new HashMap<>();
    private static final int FULL = 0xF000F0;
    /** Height of a card in FIXED mode space (the API's card_template model: 0.85 x scale 2.2). */
    private static final float FRAME_CARD_H = dev.masterball.api.client.CardItemRenderer.FIXED_HEIGHT;

    private ShopRenderers() {}

    /** 1.4.0 (O): the constant render types (memoized by vanilla anyway; built on first use, client only). */
    private static final class T {
        static final RenderType CUT_WHITE = dev.masterball.api.client.RenderTypeCache.entityCutout(WHITE), CUT_NC_WHITE = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(WHITE),
                GLOW = dev.masterball.api.client.RenderTypeCache.entityTranslucentEmissive(WHITE), CUT_CARDBOARD = dev.masterball.api.client.RenderTypeCache.entityCutout(CARDBOARD),
                CUT_NC_CARDBOARD = dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(CARDBOARD), CUT_PRINT = dev.masterball.api.client.RenderTypeCache.entityCutout(PRINT),
                CUT_EDGE = dev.masterball.api.client.RenderTypeCache.entityCutout(CARDBOARD_EDGE), CUT_MYSTERY = dev.masterball.api.client.RenderTypeCache.entityCutout(MYSTERY),
                WRAP_T = dev.masterball.api.client.RenderTypeCache.entityTranslucent(WRAP),
                CUT_FOIL = dev.masterball.api.client.RenderTypeCache.entityCutout(FOIL); // 2.2.0: box foil band / perforations / barcode atlas
    }

    /** 1.4.0 (O, A2-01): the opaque render types ShopBuffers gives fixed buffers (RgbLights, the casino and the Wall of Fame use the same white). */
    static java.util.List<RenderType> batchedTypes() {
        return java.util.List.of(T.CUT_WHITE, T.CUT_NC_WHITE, T.CUT_CARDBOARD, T.CUT_NC_CARDBOARD, T.CUT_PRINT, T.CUT_EDGE, T.CUT_MYSTERY,
                T.CUT_FOIL); // 2.2.0: + the box foil atlas
    }

    /**
     * 1.4.0 (O, A2-01): the translucent batched types, drawn after every opaque batch. GLOW writes no depth and WRAP_T
     * does, so drawing either before opaque geometry behind it would let that geometry cover the glow or be depth-rejected.
     */
    static java.util.List<RenderType> batchedTranslucentTypes() {
        return java.util.List.of(T.GLOW, T.WRAP_T);
    }

    /** 1.4.0 (O): forget the per-session render caches (disconnect). */
    public static void clearClientCaches() {
        DecorRenderer.clearCaches();
        BOX_NAMES.clear();
        BOX_LABELS.clear(); // 2.2.0
        DisplayRenderer.SLAB_LABELS.clear();
    }

    /**
     * The set's sealed pack image. art (2.0): when no image is on disk (old bundle or the official art cache) the generic
     * pack back is returned instead of a missing texture, and the official wrapper is requested (only if the player opted
     * in; throttled, downloaded off-thread). Once it is on disk the API invalidates CardTextures and this returns it.
     */
    public static ResourceLocation packTextureForSet(String set) {
        ResourceLocation tex = PACK_TEX.computeIfAbsent(set, s -> {
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
                if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().startsWith(s + "/sealed_")) return CardInfo.packTexture(id);
            return ResourceLocation.withDefaultNamespace("textures/misc/unknown_pack.png");
        });
        if (!CardInfo.NS.equals(tex.getNamespace()) || dev.masterball.api.client.images.CardTextures.exists(tex)) return tex;
        dev.masterball.api.client.images.PackArt.requestPack(set);
        return dev.masterball.api.client.images.CardTextures.PACK_BACK;
    }

    /**
     * art: draws a pack item flat in a GUI box. Its image when on disk (checked through CardTextures, whose cache the API
     * invalidates when the official wrapper arrives, unlike Draw's), otherwise Draw.pack's placeholder; a missing official
     * wrapper is requested (opt-in, throttled).
     */
    public static void drawPackGui(net.minecraft.client.gui.GuiGraphics ctx, ItemStack st, float x, float y, float w, float h) {
        ResourceLocation id = CardInfo.id(st), tex = CardInfo.packTexture(id);
        if (dev.masterball.api.client.images.CardTextures.exists(tex)) {
            ctx.fill(Math.round(x) + 4, Math.round(y) + 6, Math.round(x + w) + 4, Math.round(y + h) + 6, 0x66000000);
            Draw.texture(ctx, tex, x, y, w, h, 1f);
            return;
        }
        dev.masterball.api.client.images.PackArt.requestPack(CardInfo.setId(id));
        Draw.pack(ctx, tex, st, x, y, w, h, 1f);
    }

    /**
     * art: the official booster box photo of a set (opt-in, on disk now, not a logo), or null (then the generated box art
     * is used; the photo is queued for download).
     */
    @org.jetbrains.annotations.Nullable
    public static ResourceLocation boxPhoto(String set) {
        if (set == null) return null;
        ResourceLocation tex = dev.masterball.api.client.images.ProductArt.ifPresent(set, "booster_box");
        return tex == null || dev.masterball.api.client.images.ProductArt.isLogo(set, "booster_box") ? null : tex;
    }

    /** art: draws the booster box photo flat in a GUI box (contain fit, centered). false if there is none (caller draws its art). */
    public static boolean drawBoxPhotoGui(net.minecraft.client.gui.GuiGraphics ctx, String set, float x, float y, float w, float h) {
        ResourceLocation tex = boxPhoto(set);
        if (tex == null) return false;
        float a = dev.masterball.api.client.images.ProductArt.aspect(set, "booster_box"), qw = w, qh = w / a;
        if (qh > h) { qh = h; qw = h * a; }
        Draw.texture(ctx, tex, x + (w - qw) / 2, y + (h - qh) / 2, qw, qh, 1f);
        return true;
    }

    public static int setColor(String set) {
        float hue = ((set.hashCode() >>> 8) & 0xFF) / 255f;
        return 0xFF000000 | Mth.hsvToRgb(hue, 0.62f, 0.62f);
    }

    // ------------------------------------------------------------------ primitives

    private static void quad(VertexConsumer vc, PoseStack.Pose e, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz, float nx, float ny, float nz,
                             int argb, int light, int overlay, float u0, float v0, float u1, float v1) {
        Matrix4f m = e.pose();
        int a = (argb >>> 24) & 0xFF, r = (argb >> 16) & 0xFF, g = (argb >> 8) & 0xFF, b = argb & 0xFF;
        // the game culls faces whose vertex order is not counter-clockwise seen from outside: they are ordered by the normal
        float e1x = bx - ax, e1y = by - ay, e1z = bz - az, e2x = cx - ax, e2y = cy - ay, e2z = cz - az;
        float gx = e1y * e2z - e1z * e2y, gy = e1z * e2x - e1x * e2z, gz = e1x * e2y - e1y * e2x;
        if (gx * nx + gy * ny + gz * nz >= 0) {
            vc.addVertex(m, ax, ay, az).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, bx, by, bz).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, cx, cy, cz).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, dx, dy, dz).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
        } else {
            vc.addVertex(m, ax, ay, az).setColor(r, g, b, a).setUv(u0, v1).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, dx, dy, dz).setColor(r, g, b, a).setUv(u1, v1).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, cx, cy, cz).setColor(r, g, b, a).setUv(u1, v0).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
            vc.addVertex(m, bx, by, bz).setColor(r, g, b, a).setUv(u0, v0).setOverlay(overlay).setLight(light).setNormal(e, nx, ny, nz);
        }
    }

    /** Vertical rectangle at z, seen from -Z (u from left to right from the viewer's point of view). */
    private static void front(VertexConsumer vc, PoseStack.Pose e, float x0, float y0, float x1, float y1, float z, int argb, int light, int overlay) {
        front(vc, e, x0, y0, x1, y1, z, argb, light, overlay, 0, 0, 1, 1);
    }

    private static void front(VertexConsumer vc, PoseStack.Pose e, float x0, float y0, float x1, float y1, float z, int argb, int light, int overlay,
                              float u0, float v0, float u1, float v1) {
        quad(vc, e, x1, y0, z, x1, y1, z, x0, y1, z, x0, y0, z, 0, 0, -1, argb, light, overlay, u0, v0, u1, v1);
    }

    /**
     * Textured box (cuboid) in block coordinates. tex = null uses plain white; UVs repeat every `tile`
     * blocks so the cardboard does not stretch.
     */
    private static void cuboid(PoseStack m, MultiBufferSource vcp, ResourceLocation tex, float tile, float x0, float y0, float z0,
                               float x1, float y1, float z1, int argb, int light, int overlay) {
        // one consumer for the six faces: nothing else asks for a buffer in between
        VertexConsumer vc = vcp.getBuffer(tex == null ? T.CUT_WHITE : dev.masterball.api.client.RenderTypeCache.entityCutout(tex));
        PoseStack.Pose e = m.last();
        float w = tex == null ? 1 : (x1 - x0) / tile, h = tex == null ? 1 : (y1 - y0) / tile, d = tex == null ? 1 : (z1 - z0) / tile;
        quad(vc, e, x1, y0, z0, x1, y1, z0, x0, y1, z0, x0, y0, z0, 0, 0, -1, argb, light, overlay, 0, 0, w, h);
        quad(vc, e, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, 0, 0, 1, argb, light, overlay, 0, 0, w, h);
        quad(vc, e, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, -1, 0, 0, shade(argb, 0.84f), light, overlay, 0, 0, d, h);
        quad(vc, e, x1, y0, z1, x1, y1, z1, x1, y1, z0, x1, y0, z0, 1, 0, 0, shade(argb, 0.84f), light, overlay, 0, 0, d, h);
        quad(vc, e, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, shade(argb, 1.08f), light, overlay, 0, 0, w, d);
        quad(vc, e, x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, shade(argb, 0.6f), light, overlay, 0, 0, w, d);
    }

    private static void cuboid(PoseStack m, MultiBufferSource vcp, float x0, float y0, float z0, float x1, float y1, float z1, int argb, int light, int overlay) {
        cuboid(m, vcp, null, 1, x0, y0, z0, x1, y1, z1, argb, light, overlay);
    }

    private static int shade(int argb, float k) {
        int r = Math.min(255, (int) (((argb >> 16) & 0xFF) * k)), g = Math.min(255, (int) (((argb >> 8) & 0xFF) * k)), b = Math.min(255, (int) ((argb & 0xFF) * k));
        return (argb & 0xFF000000) | (r << 16) | (g << 8) | b;
    }

    private static void image(PoseStack m, MultiBufferSource vcp, ResourceLocation tex, float w, float h, int light, int overlay) {
        front(vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(tex)), m.last(), -w / 2, -h / 2, w / 2, h / 2, 0, 0xFFFFFFFF, light, overlay);
    }

    /** Card drawn exactly as in an item frame (FIXED mode), centered and `h` blocks tall. */
    public static void frameCard(ItemStack st, PoseStack m, MultiBufferSource vcp, int light, int overlay, float h) {
        Minecraft mc = Minecraft.getInstance();
        float k = h / FRAME_CARD_H;
        m.pushPose();
        m.translate(0, -0.025f * k, 0.025f * k); // the card_template model puts the card 0.025 above and in front of the center
        m.scale(k, k, k);
        mc.getItemRenderer().renderStatic(st, ItemDisplayContext.FIXED, light, OverlayTexture.NO_OVERLAY, m, vcp, mc.level, 0);
        m.popPose();
    }

    private static void glow(PoseStack m, MultiBufferSource vcp, float w, float h, int rgb, float alpha) {
        VertexConsumer vc = vcp.getBuffer(T.GLOW); // fetched once: nothing else asks for a buffer in between
        int a = (int) (alpha * 255);
        for (int i = 3; i >= 1; i--) {
            float g = i * 0.035f;
            front(vc, m.last(), -w / 2 - g, -h / 2 - g, w / 2 + g, h / 2 + g, 0.01f + i * 0.001f, (a / i << 24) | (rgb & 0xFFFFFF), FULL, OverlayTexture.NO_OVERLAY);
        }
    }

    private static void rotateToFacing(PoseStack m, Direction facing) {
        m.translate(0.5, 0, 0.5);
        float deg = switch (facing) {
            case SOUTH -> 180;
            case WEST -> 90;
            case EAST -> -90;
            default -> 0;
        };
        m.mulPose(Axis.YP.rotationDegrees(deg));
        m.translate(-0.5, 0, -0.5);
    }

    private static void text(PoseStack m, MultiBufferSource vcp, Component t, float scale, int color, int bg, int light) {
        text(m, vcp, t, Minecraft.getInstance().font.width(t), scale, color, bg, light);
    }

    /** Same, with the text's width already measured (cached labels). */
    private static void text(PoseStack m, MultiBufferSource vcp, Component t, float w, float scale, int color, int bg, int light) {
        Font tr = Minecraft.getInstance().font;
        m.pushPose();
        m.scale(-scale, -scale, scale);
        tr.drawInBatch(t, -w / 2, 0, color, false, m.last().pose(), vcp, Font.DisplayMode.POLYGON_OFFSET, bg, light);
        m.popPose();
    }

    // ------------------------------------------------------------------ 1.4.0 (O, A2-03): cached box texts

    /** Bold set name of a booster box and its width; plus the other box labels. */
    record BoxText(Component text, int width, int gen) {}

    private static final Map<String, BoxText> BOX_NAMES = new HashMap<>();
    /** 2.2.0: the other cached box labels (ribbon, tear strip, seal, series names, Pocket pill), keyed by kind + argument. */
    private static final Map<String, BoxText> BOX_LABELS = new HashMap<>();

    private static BoxText boxName(String set, Font tr) {
        int gen = RenderCaches.gen();
        BoxText t = BOX_NAMES.get(set);
        if (t == null || t.gen != gen) {
            if (BOX_NAMES.size() > 512) BOX_NAMES.clear(); // a few hundred sets at most
            Component name = Component.translatable("masterball.set." + set).withStyle(ChatFormatting.BOLD);
            t = new BoxText(name, tr.width(name), gen);
            BOX_NAMES.put(set, t);
        }
        return t;
    }

    /** 2.2.0: a cached label; `make` builds the component on a miss (or after a language / resource reload). */
    static BoxText boxLabel(String key, java.util.function.Supplier<Component> make) {
        int gen = RenderCaches.gen();
        BoxText t = BOX_LABELS.get(key);
        if (t == null || t.gen != gen) {
            if (BOX_LABELS.size() > 1024) BOX_LABELS.clear();
            Component c = make.get();
            t = new BoxText(c, Minecraft.getInstance().font.width(c), gen);
            BOX_LABELS.put(key, t);
        }
        return t;
    }

    /** 2.2.0: the series name of a set ("Scarlet & Violet"), or null when the catalog has none. */
    @org.jetbrains.annotations.Nullable
    private static BoxText boxSeries(String set) {
        // 2.2.0: the label key per set is memoized ("" = no series): no catalog lookup / string building per frame
        String key = SERIES_KEYS.get(set);
        if (key == null) {
            dev.masterball.api.card.CardCatalog.SetInfo info = dev.masterball.api.card.CardCatalog.set(set);
            key = info == null || info.series() == null || info.series().isEmpty() ? "" : "series|" + info.series();
            if (SERIES_KEYS.size() > 2048) SERIES_KEYS.clear();
            SERIES_KEYS.put(set, key);
        }
        if (key.isEmpty()) return null;
        String series = key.substring("series|".length());
        return boxLabel(key, () -> Component.translatable("masterball.series." + series).withStyle(ChatFormatting.BOLD));
    }

    private static final Map<String, String> SERIES_KEYS = new java.util.HashMap<>();

    // ------------------------------------------------------------------ booster box (2.2.0: BoxArt22 geometry)

    /** Animation state of a box: lid (0 closed .. 1 open), packs coming out (0..1), plastic wrap (1 = intact). */
    public record BoxAnim(float lid, float packs, float wrap, float shake, float time) {
        public static final BoxAnim SEALED = new BoxAnim(0, 0, 1, 0, 0);
    }

    public static void drawBox(PoseStack m, MultiBufferSource vcp, int light, int overlay, String set, float w, float h, float d) {
        drawBox(m, vcp, light, overlay, set, w, h, d, TEXT_ALL);
    }

    /** 2.2.0: how many printed texts a box draws: none (GUI slots, far shelves), only the front name (mid shelves), all. */
    public static final int TEXT_NONE = 0, TEXT_FRONT = 1, TEXT_ALL = 2;

    /** 2.2.0: a sealed box with that text detail (see {@link #TEXT_ALL}). */
    public static void drawBox(PoseStack m, MultiBufferSource vcp, int light, int overlay, String set, float w, float h, float d, int texts) {
        float time = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        drawBox(m, vcp, light, overlay, set, w, h, d, new BoxAnim(0, 0, 1, 0, time), texts);
    }

    /** 2.2.0: text detail of a shelf box by display LOD (NEAR all, MID the front name, FAR and beyond none). */
    static int boxTexts(int lod) {
        return lod <= DisplayLod.NEAR ? TEXT_ALL : lod == DisplayLod.MID ? TEXT_FRONT : TEXT_NONE;
    }

    /** 2.2.0: TCG Pocket sets get the "digital crate" instead of a cardboard box. */
    static boolean pocketSet(String set) {
        return dev.masterball.api.client.PocketLook.isPocketSet(set);
    }

    /**
     * Booster box (36 packs) centred at (0.5, 0, 0.5), front facing -Z. 2.2.0: the geometry comes from BoxArt22 (built
     * once per set and size, then only emitted): a clean two-tone print with a foil band, a framed fan of packs (or the
     * official photo), name / series plates, the "36 BOOSTER PACKS" ribbon, barcode, a bevelled lid with a perforated
     * tear strip and a seal, a corrugated rim, shrink wrap with corner pinches and a moving specular sweep. TCG Pocket
     * sets are a glass "digital crate" with a floating hologram of the pack. When opening, the lid swings on the back
     * hinge (the crate's glass top lifts and fades), the tray's inside and its dust flaps show and the packs fly out.
     */
    public static void drawBox(PoseStack m, MultiBufferSource vcp, int light, int overlay, String set, float w, float h, float d, BoxAnim a) {
        drawBox(m, vcp, light, overlay, set, w, h, d, a, TEXT_ALL);
    }

    /** 2.2.0: texts = {@link #TEXT_NONE} / {@link #TEXT_FRONT} / {@link #TEXT_ALL} (unreadable texts are skipped). */
    public static void drawBox(PoseStack m, MultiBufferSource vcp, int light, int overlay, String set, float w, float h, float d, BoxAnim a, int texts) {
        boolean pocket = pocketSet(set);
        ResourceLocation photo = pocket ? null : boxPhoto(set); // art: official booster box photo (opt-in)
        float aspect = photo == null ? 1f : dev.masterball.api.client.images.ProductArt.aspect(set, "booster_box");
        BoxArt22.Geo g = BoxArt22.boxCached(set, setColor(set), w, h, d, photo != null, aspect, pocket,
                dev.masterball.api.client.PocketLook.POCKET_ACCENT, dev.masterball.api.client.PocketLook.POCKET_ACCENT_2, RenderCaches.gen());
        BoxArt22.Layout L = g.layout;
        ResourceLocation art = packTextureForSet(set);
        float x0 = 0.5f - w / 2, x1 = 0.5f + w / 2, z0 = 0.5f - d / 2, z1 = 0.5f + d / 2, lidY = L.lidY, ov = L.ov;
        m.pushPose();
        if (a.shake > 0) {
            float s = a.shake * (float) Math.sin(a.time * 2.3f) * 3f;
            m.translate(0.5, 0, 0.5);
            m.mulPose(Axis.ZP.rotationDegrees(s));
            m.mulPose(Axis.XP.rotationDegrees(s * 0.6f));
            m.translate(-0.5, 0, -0.5);
        }
        emitBoxQuads(m.last(), vcp, g.body, art, photo, light, overlay, 1f, 0f);

        // --- interior (visible when open): lining, rim, dust flaps, then three rows of standing packs
        if (a.lid > 0.02f && !pocket) {
            emitBoxQuads(m.last(), vcp, g.inner, art, photo, light, overlay, 1f, 0f);
            float in = 0.012f;
            VertexConsumer pv = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(art)); // one buffer for the 36 packs
            PoseStack.Pose e = m.last();
            int perRow = 12;
            float pw = (w - in * 2) / perRow, ph = lidY * 0.92f;
            for (int row = 0; row < 3; row++) {
                float pz = z0 + in + (d - in * 2) * (row + 0.5f) / 3f;
                for (int i = 0; i < perRow; i++) {
                    float px0 = x0 + in + i * pw, rise = 0;
                    int idx = row * perRow + i;
                    if (a.packs > 0) rise = Mth.clamp(a.packs * 1.6f - (idx % 9) * 0.07f, 0, 1) * h * 0.25f;
                    float top = ph + rise;
                    quad(pv, e, px0 + pw, top - h * 0.3f, pz, px0 + pw, top, pz + 0.004f, px0, top, pz + 0.004f, px0, top - h * 0.3f, pz,
                            0, 0.6f, -0.8f, i % 2 == 0 ? 0xFFFFFFFF : 0xFFE6E6E6, light, overlay, 0, 0, 1, 0.3f);
                }
            }
        }

        // --- lid: swings on the back hinge (the Pocket crate's glass top lifts and fades instead)
        Font tr = Minecraft.getInstance().font;
        m.pushPose();
        float lidAlpha = 1f;
        if (a.lid > 0) {
            float ease = (float) Draw.easeOutCubic(a.lid);
            if (pocket) {
                m.translate(0, ease * h * 0.45f, 0);
                lidAlpha = 1 - ease;
            } else {
                m.translate(0, h, z1 + ov);
                m.mulPose(Axis.XP.rotationDegrees(ease * 112f)); // the front (z0) rises and swings back on the back hinge
                m.translate(0, -h, -(z1 + ov));
            }
        }
        if (lidAlpha > 0.02f) emitBoxQuads(m.last(), vcp, g.lid, art, photo, light, overlay, lidAlpha, 0f);
        if (a.lid < 0.05f && !pocket && texts >= TEXT_ALL) {
            BoxText name = boxName(set, tr);
            slotText(m, vcp, L.topName, name, 0xFFFFFFFF, light, 0, 90, false, 0.0055f * h / 0.6f);
            slotText(m, vcp, L.lidLeft, name, 0xFFFFFFFF, light, 90, 0, false, 0.0055f * h / 0.6f);
            slotText(m, vcp, L.lidRight, name, 0xFFFFFFFF, light, -90, 0, false, 0.0055f * h / 0.6f);
            BoxText series = boxSeries(set);
            if (series != null) slotText(m, vcp, L.topSeries, series, darkText(set), light, 0, 90, false, 0.004f * h / 0.6f);
            BoxText seal = boxLabel("seal", () -> Component.literal(String.valueOf(dev.tcgshop.shop.BoosterBox.PACKS)).withStyle(ChatFormatting.BOLD));
            slotText(m, vcp, L.seal, seal, 0xFF5A3A00, light, 0, 90, false, 0.006f * h / 0.6f);
            BoxText pull = boxLabel("pull", () -> Component.translatable("tcgshop.models22.pull").withStyle(ChatFormatting.BOLD));
            slotText(m, vcp, L.pull, pull, 0xFF2A2A33, light, 0, 0, false, 0.0032f * h / 0.6f);
        }
        m.popPose();

        // --- shrink wrap with a shine sweeping across the box
        if (a.wrap > 0.01f && a.lid < 0.05f && !pocket) {
            float sweep = (a.time * 0.012f) % 2f;
            emitBoxQuads(m.last(), vcp, g.wrap, art, photo, light, overlay, a.wrap, sweep);
            List<BoxArt22.Quad> sheen = texts >= TEXT_ALL ? BoxArt22.wrapSheen(L, a.time, (int) (70 * a.wrap)) : List.of(); // 2.2.0: not in slots / far
            if (!sheen.isEmpty()) emitBoxQuads(m.last(), vcp, sheen, art, photo, light, overlay, 1f, 0f);
        }

        // --- texts printed on the tray
        if (!pocket && texts > TEXT_NONE) {
            BoxText name = boxName(set, tr);
            int dark = darkText(set);
            slotText(m, vcp, L.frontName, name, 0xFFFFFFFF, light, 0, 0, false, 0.0055f * h / 0.6f);
            if (texts >= TEXT_ALL) {
                slotText(m, vcp, L.sideLeft, name, 0xFFFFFFFF, light, 90, 0, true, 0.0048f * h / 0.6f);
                slotText(m, vcp, L.sideRight, name, 0xFFFFFFFF, light, -90, 0, true, 0.0048f * h / 0.6f);
                BoxText series = boxSeries(set);
                if (series != null) slotText(m, vcp, L.frontSeries, series, dark, light, 0, 0, false, 0.0036f * h / 0.6f);
                BoxText ribbon = boxLabel("ribbon", () -> Component.translatable("tcgshop.models22.ribbon", dev.tcgshop.shop.BoosterBox.PACKS).withStyle(ChatFormatting.BOLD));
                slotText(m, vcp, L.ribbon, ribbon, 0xFF3A2A00, light, 0, 0, false, 0.0042f * h / 0.6f);
            }
        } else if (pocket) {
            BoxText pill = boxLabel("pocket", () -> Component.translatable("tcgshop.models22.pocket").withStyle(ChatFormatting.BOLD));
            if (texts > TEXT_NONE) { // 2.2.0: no unreadable texts in slots / far shelves
                slotText(m, vcp, L.pocketPill, pill, 0xFF0B2233, light, 0, 0, false, 0.004f * h / 0.6f);
                slotText(m, vcp, L.pocketName, boxName(set, tr), 0xFFFFFFFF, light, 0, 0, false, 0.0045f * h / 0.6f);
            }
            // the floating hologram of the pack: slowly turning, bobbing, flickering a little; it grows while opening
            float hb = h * 0.13f, open = (float) Draw.easeOutCubic(a.lid);
            float sz = (h - hb) * (0.58f + open * 0.2f), cy = hb + (h - hb) * 0.47f + (float) Math.sin(a.time * 0.08f) * h * 0.015f;
            int alpha = (int) (Mth.clamp(0.72f + 0.08f * (float) Math.sin(a.time * 0.9f), 0, 1) * 255 * (1 - Mth.clamp(a.packs * 1.5f, 0, 1)));
            if (alpha > 4) {
                m.pushPose();
                m.translate(0.5, cy, 0.5);
                m.mulPose(Axis.YP.rotationDegrees(a.time * 1.6f));
                VertexConsumer hv = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityTranslucentEmissive(art));
                int tint = (alpha << 24) | 0xD8F4FF;
                float hw = sz * Draw.PACK_RATIO / 2, hh = sz / 2;
                front(hv, m.last(), -hw, -hh, hw, hh, 0, tint, FULL, overlay);
                m.popPose();
            }
        }

        // --- packs flying out
        if (a.packs > 0) {
            for (int i = 0; i < 8; i++) {
                float p = Mth.clamp(a.packs * 1.4f - i * 0.05f, 0, 1);
                if (p <= 0 || p >= 1) continue;
                float ang = i * 45f + a.time * 2f;
                float rad = p * 0.45f * w;
                m.pushPose();
                m.translate(0.5 + Math.cos(Math.toRadians(ang)) * rad, h + p * 0.9f, 0.5 + Math.sin(Math.toRadians(ang)) * rad);
                m.mulPose(Minecraft.getInstance().getEntityRenderDispatcher().cameraOrientation());
                m.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(a.time * 0.3f + i) * 25));
                float sz = 0.28f * h / 0.6f * (1 - p * 0.3f);
                m.mulPose(Axis.YP.rotationDegrees(180));
                image(m, vcp, art, sz * Draw.PACK_RATIO, sz, FULL, overlay);
                m.popPose();
            }
        }
        m.popPose();
    }

    /** 2.2.0: dark text colour that reads on the light series plates (the set colour, very dark). */
    private static int darkText(String set) {
        return BoxArt22.shade(setColor(set), 0.3f);
    }

    /**
     * 2.2.0: emits BoxArt22 quads (sorted by layer, so each render type is asked for once per run of quads).
     * art = the pack texture (ART), photo = the official box photo (PHOTO, may be null), alphaMul scales the alpha of
     * the translucent layers, du shifts the U of the shrink wrap (the sweeping shine). GLOW is drawn full-bright.
     */
    static void emitBoxQuads(PoseStack.Pose e, MultiBufferSource vcp, List<BoxArt22.Quad> quads, ResourceLocation art,
                             @org.jetbrains.annotations.Nullable ResourceLocation photo, int light, int overlay, float alphaMul, float du) {
        Matrix4f mat = e.pose();
        BoxArt22.Layer cur = null;
        VertexConsumer vc = null;
        for (int i = 0, n = quads.size(); i < n; i++) {
            BoxArt22.Quad q = quads.get(i);
            if (q.layer != cur) {
                cur = q.layer;
                RenderType rt = boxRenderType(cur, art, photo);
                vc = rt == null ? null : vcp.getBuffer(rt);
            }
            if (vc == null) continue;
            boolean tr = cur.translucent();
            int lt = cur == BoxArt22.Layer.GLOW ? FULL : light;
            float shift = cur == BoxArt22.Layer.WRAP ? du : 0;
            for (int k = 0; k < 4; k++) {
                int c = q.c[k], al = (c >>> 24) & 0xFF;
                if (tr && alphaMul < 1f) al = (int) (al * alphaMul);
                vc.addVertex(mat, q.p[k * 3], q.p[k * 3 + 1], q.p[k * 3 + 2]).setColor((c >> 16) & 0xFF, (c >> 8) & 0xFF, c & 0xFF, al)
                        .setUv(q.uv[k * 2] + shift, q.uv[k * 2 + 1]).setOverlay(overlay).setLight(lt).setNormal(e, q.nx, q.ny, q.nz);
            }
        }
    }

    @org.jetbrains.annotations.Nullable
    private static RenderType boxRenderType(BoxArt22.Layer layer, ResourceLocation art, @org.jetbrains.annotations.Nullable ResourceLocation photo) {
        return switch (layer) {
            case PRINT -> T.CUT_PRINT;
            case WHITE -> T.CUT_WHITE;
            case FOIL -> T.CUT_FOIL;
            case CARDBOARD -> T.CUT_CARDBOARD;
            case CARDBOARD_NC -> T.CUT_NC_CARDBOARD;
            case EDGE -> T.CUT_EDGE;
            case ART -> dev.masterball.api.client.RenderTypeCache.entityCutout(art);
            case PHOTO -> photo == null ? null : dev.masterball.api.client.RenderTypeCache.entityCutout(photo);
            case CARD_BACK -> dev.masterball.api.client.RenderTypeCache.entityCutout(dev.masterball.api.client.art.CardArt.back());
            case WRAP -> T.WRAP_T;
            case GLOW -> T.GLOW;
        };
    }

    /**
     * 2.2.0: draws a cached label centred on a BoxArt22 text slot {x, y, z, maxW, maxH}. yaw / pitch turn the text from
     * the front orientation (facing -Z) to the face (yaw 90 = the x0 side, -90 = the x1 side, 180 = +Z; pitch 90 = lying
     * on the top, reading from the front). vertical = runs bottom to top along the slot's long side.
     */
    static void slotText(PoseStack m, MultiBufferSource vcp, @org.jetbrains.annotations.Nullable float[] slot, BoxText t, int color, int light,
                         float yaw, float pitch, boolean vertical, float maxScale) {
        if (slot == null || t.width <= 0) return;
        float s = Math.min(maxScale, Math.min(slot[3] / t.width, slot[4] / 8f));
        if (s <= 0) return;
        m.pushPose();
        m.translate(slot[0], slot[1], slot[2]);
        if (yaw != 0) m.mulPose(Axis.YP.rotationDegrees(yaw));
        if (pitch != 0) m.mulPose(Axis.XP.rotationDegrees(pitch));
        if (vertical) m.mulPose(Axis.ZP.rotationDegrees(-90));
        m.translate(0, 3.5f * s, 0);
        text(m, vcp, t.text, t.width, s, color, 0, light);
        m.popPose();
    }

    private static void mysteryBox(PoseStack m, MultiBufferSource vcp, int light, int overlay, float size) {
        m.pushPose();
        m.translate(-size / 2, -size / 2, -size / 2);
        cuboid(m, vcp, 0, 0, 0, size, size, size, 0xFF5B2A86, light, overlay);
        cuboid(m, vcp, size * 0.42f, -0.002f, -0.004f, size * 0.58f, size + 0.004f, size + 0.004f, 0xFFF2C230, light, overlay); // ribbon
        front(vcp.getBuffer(T.CUT_MYSTERY), m.last(), size * 0.1f, size * 0.15f, size * 0.9f, size * 0.85f, -0.006f, 0xFFFFFFFF, light, overlay);
        m.popPose();
    }

    /** A product centered at the origin, `size` blocks tall, facing -Z. */
    public static void product(ItemStack st, PoseStack m, MultiBufferSource vcp, int light, int overlay, float size) {
        if (CardInfo.isCard(st)) {
            frameCard(st, m, vcp, light, overlay, size);
            return;
        } else if (CardInfo.isPack(st)) {
            if (KitBoxDrawer.drawProduct(st, m, vcp, light, overlay, size)) return; // 2.2.0: trainer kits / promos are 3D on displays too
            ResourceLocation tex = CardInfo.packTexture(CardInfo.id(st));
            if (Draw.textureExists(tex)) { image(m, vcp, tex, size * Draw.PACK_RATIO, size, light, overlay); return; }
        } else if (st.is(TcgBlocks.BOOSTER_BOX_ITEM)) {
            m.pushPose();
            float bw = size * 1.15f;
            m.translate(-0.5 * bw, -bw * 0.31f, -0.5 * bw);
            m.scale(bw, bw, bw);
            drawBox(m, vcp, light, overlay, st.getOrDefault(TcgBlocks.BOX_SET, "mew151"), 1f, 0.62f, 0.8f);
            m.popPose();
            return;
        } else if (st.is(TcgBlocks.MYSTERY_BOX)) {
            mysteryBox(m, vcp, light, overlay, size * 0.75f);
            return;
        }
        // 1.7.0: a sealed product is drawn as its own item (family model), sized by family
        float k = ShopServer.isSealedProduct(st) ? DisplayKind.sealedScale(dev.tcgshop.shop.sealed.SealedProducts.kind(st)) : 1f;
        m.pushPose();
        m.scale(size * 1.2f * k, size * 1.2f * k, size * 1.2f * k);
        Minecraft.getInstance().getItemRenderer().renderStatic(st, ItemDisplayContext.FIXED, light, overlay, m, vcp, Minecraft.getInstance().level, 0);
        m.popPose();
    }

    private static float productWidth(ItemStack st, float size) {
        return CardInfo.isCard(st) ? size * Draw.CARD_RATIO : CardInfo.isPack(st) ? size * Draw.PACK_RATIO : size;
    }

    // ------------------------------------------------------------------ displays

    public static class DisplayRenderer implements BlockEntityRenderer<ShopDisplayBlockEntity> {
        public DisplayRenderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public boolean shouldRenderOffScreen(ShopDisplayBlockEntity be) { return true; }

        /** NeoForge per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox); unused on Fabric. */
        public net.minecraft.world.phys.AABB getRenderBoundingBox(ShopDisplayBlockEntity be) { return cullBox(be); }

        @Override
        public int getViewDistance() { return 96; }

        @Override
        public void render(ShopDisplayBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            BlockState state = be.getBlockState();
            if (!(state.getBlock() instanceof ShopDisplayBlock block) || state.getValue(ShopDisplayBlock.PART) != 0) return;
            DisplayKind kind = block.kind;
            Direction facing = state.getValue(ShopDisplayBlock.FACING);
            Minecraft mc = Minecraft.getInstance();
            BlockPos master = be.getBlockPos();
            float time = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + tickDelta;
            SlotAnim anim = SlotAnim.of(be, time); // before the frustum test: a product placed off screen must not pop in later
            // 1.4.0 (O, A2-02): always-rendered (shouldRenderOffScreen) fixture: skip it when it is off screen
            if (!ClientCull.visible(be, DisplayRenderer::cullBox)) return;
            int lod = lod(mc, master, kind);
            int farLight = -1; // 1.5.0: LOD FAR and beyond: one light lookup for the whole fixture
            int hovered = -1;
            if (mc.hitResult instanceof BlockHitResult bhr && mc.level != null) {
                BlockState hs = mc.level.getBlockState(bhr.getBlockPos());
                if (hs.getBlock() instanceof ShopDisplayBlock hb && hb.master(hs, bhr.getBlockPos()).equals(master))
                    hovered = block.slotFor(state, master, bhr, mc.player == null ? null : mc.player.getEyePosition(), be); // same ray math as the server
            }
            // holding a product and allowed to place it here? -> marked slots and preview (off hand counts with the main hand empty)
            ItemStack held = mc.player == null ? ItemStack.EMPTY : mc.player.getMainHandItem();
            if (held.isEmpty() && mc.player != null && ShopServer.isProduct(mc.player.getOffhandItem())) held = mc.player.getOffhandItem();
            boolean canPlace = !held.isEmpty() && ShopServer.isProduct(held) && mc.player != null && mayPlace(be, mc.player.getUUID(), master);
            m.pushPose();
            rotateToFacing(m, facing);
            facingDeg = switch (facing) { case SOUTH -> 180; case WEST -> 90; case EAST -> -90; default -> 0; };
            if (block.isRgb()) RgbLights.render(be, block, m, vcp, time, overlay); // 1.0 RGB displays: animated LEDs
            for (int i = 0; i < kind.slots.length && i < be.getContainerSize(); i++) {
                ItemStack st = be.getItem(i);
                DisplayKind.Slot s = kind.slots[i];
                boolean hover = i == hovered;
                if (st.isEmpty()) {
                    if (canPlace && lod == DisplayLod.NEAR) placeHint(m, vcp, kind, s, held, hover, time, be, i); // 1.5.0: out of reach anyway
                    continue;
                }
                if (lod == DisplayLod.SEALED && CardInfo.isCard(st)) continue; // 1.5.0: beyond 48 blocks only sealed product
                int sl = lod >= DisplayLod.FAR ? (farLight >= 0 ? farLight : (farLight = slotLight(be, kind, facing, i, light)))
                        : slotLight(be, kind, facing, i, light);
                float pa = anim.progress(i, time);
                float pop = (float) Draw.easeOutBack(pa), ease = (float) Draw.easeOutCubic(pa);
                float bump = anim.bump(i, time);
                float size = (float) s.size() * (hover ? 1.06f : 1f) * (0.55f + 0.45f * ease) * (1 + bump * 0.06f) * be.lookScale(i);
                float drop = (1 - pop) * 0.32f;
                boolean restock = canPlace && hover && ItemStack.isSameItemSameComponents(st, held) && st.getCount() < st.getMaxStackSize();
                m.pushPose();
                if (kind.layout == DisplayKind.Layout.BOXES) {
                    // box resting on its base
                    float bw = (float) s.size(), bh = bw * 0.62f, bd = bw * 0.8f;
                    float k0 = (0.6f + 0.4f * ease) * be.lookScale(i);
                    m.translate(s.x(), s.y() + (hover ? 0.03 : 0) + drop, s.z());
                    if (be.lookRot(i, 1) != 0) m.mulPose(Axis.YP.rotationDegrees(be.lookRot(i, 1)));
                    m.scale(k0, k0, k0);
                    m.translate(-0.5 * bw, 0, -0.5 * bw);
                    m.scale(bw, bw, bw);
                    if (st.is(TcgBlocks.BOOSTER_BOX_ITEM)) {
                        String set = st.getOrDefault(TcgBlocks.BOX_SET, "mew151");
                        // more than one box: stacked behind, slightly offset (1.5.0: not beyond LOD FAR)
                        for (int k = lod >= DisplayLod.FAR ? 0 : Math.min(st.getCount(), 3) - 1; k >= 1; k--) {
                            m.pushPose();
                            m.translate(0.04f * k, 0, 0.16f * k);
                            drawBox(m, vcp, sl, overlay, set, 1f, bh / bw, bd / bw, new BoxAnim(0, 0, 1, 0, time + i * 37 + k * 11), TEXT_NONE); // 2.2.0: hidden behind
                            m.popPose();
                        }
                        drawBox(m, vcp, sl, overlay, set, 1f, bh / bw, bd / bw, new BoxAnim(0, 0, 1, 0, time + i * 37), boxTexts(lod)); // 2.2.0: texts by LOD
                    } else if (ShopServer.isSealedProduct(st)) {
                        // 1.7.0: a sealed product resting on the shelf, its height by family (product() scales it)
                        float k = DisplayKind.sealedScale(dev.tcgshop.shop.sealed.SealedProducts.kind(st));
                        m.translate(0.5, 0.33 * k, 0.45);
                        product(st, m, vcp, sl, overlay, 0.55f);
                    } else { m.translate(0.5, 0.3, 0.5); product(st, m, vcp, sl, overlay, 0.55f); }
                    m.popPose();
                    if (hover && lod == DisplayLod.NEAR) { // 1.5.0: no glows, sparkles or paper tags beyond LOD NEAR
                        m.pushPose();
                        m.translate(s.x(), s.y() + bh * 0.5, s.z() - bd / 2 - 0.02);
                        glow(m, vcp, bw + 0.04f, bh + 0.04f, restock ? 0x6BFF8A : 0xFFD34D, 0.3f + 0.15f * (float) Math.sin(time * 0.3));
                        m.popPose();
                    }
                    if (pa < 1 && lod == DisplayLod.NEAR) sparkle(m, vcp, s.x(), s.y() + bh * 0.5, s.z() - bd / 2 - 0.03, bw, pa, time);
                    if (hover || lod == DisplayLod.NEAR)
                        priceTag(m, vcp, be, i, st, s.x(), s.y() + 0.015, s.z() - bd / 2 - 0.012, 0, hover, s.y() + bh + 0.32, s.x(), s.z() - bd / 2 - 0.15, sl, restock ? held : null);
                    continue;
                }
                m.translate(s.x(), s.y() + drop, s.z());
                if (s.face() < 0) m.mulPose(Axis.YP.rotationDegrees(180));
                if (s.spin()) {
                    m.translate(0, Math.sin(time * 0.06) * 0.05, 0);
                    m.mulPose(Axis.YP.rotationDegrees(time * 1.5f));
                } else if (pa < 1) m.mulPose(Axis.YP.rotationDegrees((1 - ease) * 35f));
                m.mulPose(Axis.XP.rotationDegrees(s.tilt()));
                if (be.hasLook(i)) { // size and rotation chosen by the owner (Edit menu)
                    m.mulPose(Axis.YP.rotationDegrees(be.lookRot(i, 1)));
                    m.mulPose(Axis.XP.rotationDegrees(be.lookRot(i, 0)));
                    m.mulPose(Axis.ZP.rotationDegrees(be.lookRot(i, 2)));
                }
                // a touch of natural messiness: each product slightly rotated (fixed per slot)
                if (!s.spin() && !kind.wallHung()) {
                    float j = jitter(master, i);
                    m.mulPose(Axis.ZP.rotationDegrees(j * (CardInfo.isPack(st) ? 2.6f : 0.9f)));
                }
                int grade = dev.tcgshop.grading.Grading.grade(st);
                if (CardInfo.isCard(st) && grade == 0) {
                    // ungraded: clear case (graded ones bring their slab from ItemRendererMixin)
                    slab(m, vcp, st, size, sl, overlay, 0);
                    if (!kind.wallHung() && !s.spin() && lod < DisplayLod.FAR) standFoot(m, vcp, size, sl, overlay);
                } else if (CardInfo.isCard(st) && !kind.wallHung() && !s.spin() && lod < DisplayLod.FAR) standFoot(m, vcp, size * 1.05f, sl, overlay);
                if (hover) {
                    if (lod == DisplayLod.NEAR) { // 1.5.0: no glows beyond LOD NEAR (the product still steps forward)
                        m.pushPose();
                        m.translate(0, 0, -0.01);
                        int col = restock ? 0xFF6BFF8A : CardInfo.isCard(st) ? Rarity.of(st).color : 0xFFFFD34D;
                        glow(m, vcp, productWidth(st, size), size, col, 0.35f + 0.2f * (float) Math.sin(time * 0.3));
                        m.popPose();
                    }
                    m.translate(0, 0, -0.03);
                }
                if (!hover && lod == DisplayLod.NEAR && CardInfo.isCard(st)) { // premium showcase: rare cards glow softly
                    Rarity rr = Rarity.of(st);
                    if (rr.tier >= 2) {
                        m.pushPose();
                        m.translate(0, 0, 0.02);
                        glow(m, vcp, productWidth(st, size) * 1.15f, size * 1.15f, rr.color, (rr.tier >= 3 ? 0.24f : 0.13f) + 0.06f * (float) Math.sin(time * 0.08 + i));
                        m.popPose();
                    }
                }
                if (lod < DisplayLod.FAR) stackBehind(st, m, vcp, sl, overlay, size, kind.layout == DisplayKind.Layout.LYING);
                // 1.5.0: beyond LOD FAR an ungraded card is its face as one quad (graded ones keep the slab from ItemRendererMixin)
                if (lod >= DisplayLod.FAR && grade == 0 && CardInfo.isCard(st)) flatCard(st, m, vcp, sl, size);
                else product(st, m, vcp, sl, overlay, size);
                if (pa < 1 && lod == DisplayLod.NEAR) {
                    m.pushPose();
                    m.translate(0, 0, -0.02);
                    flash(m, vcp, productWidth(st, size), size, pa);
                    m.popPose();
                }
                m.popPose();
                if (pa < 1 && lod == DisplayLod.NEAR) sparkle(m, vcp, s.x(), s.y(), s.face() < 0 ? s.z() + 0.06 : s.z() - 0.06, (float) s.size(), pa, time);
                // price tag (1.5.0: the paper tag only within LOD NEAR; the hover texts always)
                if (!hover && lod != DisplayLod.NEAR) continue;
                ItemStack rs = restock ? held : null;
                if (kind.layout == DisplayKind.Layout.SPIN) {
                    if (hover) priceTag(m, vcp, be, i, st, 0, 0, 0, 0, true, s.y() + s.size() / 2 + 0.25, s.x(), s.z() - 0.6, sl, rs);
                } else if (kind.layout == DisplayKind.Layout.LYING) {
                    priceTag(m, vcp, be, i, st, s.x(), 0.5, 0.012, 0, hover, 1.45, s.x(), s.z() - 0.35, sl, rs);
                } else {
                    double tz = s.face() < 0 ? s.z() + 0.07 : s.z() - 0.07, ty = s.y() - s.size() / 2 - 0.045;
                    if (kind == DisplayKind.COUNTER) { ty = 0.32; tz = 0.088; }
                    else if (kind == DisplayKind.LEDGE) { ty = 0.16; tz = 0.305; }
                    priceTag(m, vcp, be, i, st, s.x(), ty, tz, s.face() < 0 ? 180 : 0, hover,
                            s.y() + s.size() / 2 + 0.2, s.x(), s.face() < 0 ? s.z() + 0.45 : s.z() - 0.45, sl, rs);
                }
            }
            // pedestal light beam
            // (1.2: the Noir pedestal too, a shorter beam inside its lower dome)
            // (1.5.0: not over a card hidden by LOD SEALED)
            if ((kind == DisplayKind.PEDESTAL || kind == DisplayKind.NOIR_PEDESTAL) && !be.getItem(0).isEmpty()
                    && !(lod == DisplayLod.SEALED && CardInfo.isCard(be.getItem(0)))) {
                boolean noirBeam = kind == DisplayKind.NOIR_PEDESTAL;
                float by0 = noirBeam ? 0.62f : 1.02f, by1 = noirBeam ? 2.0f : 2.7f, bw0 = noirBeam ? 0.32f : 0.4f, bw1 = noirBeam ? 0.06f : 0.08f;
                VertexConsumer beam = vcp.getBuffer(T.GLOW); // nothing else asks for a buffer while the beam is drawn
                float a = 0.16f + 0.06f * (float) Math.sin(time * 0.1);
                int c = ((int) (a * 255) << 24) | 0xFFF2B0;
                for (int k = 0; k < 2; k++) {
                    m.pushPose();
                    m.translate(0.5, 0, 0.5);
                    m.mulPose(Axis.YP.rotationDegrees(45 + k * 90));
                    PoseStack.Pose e = m.last();
                    quad(beam, e, -bw0, by0, 0, -bw1, by1, 0, bw1, by1, 0, bw0, by0, 0, 0, 0, -1, c, FULL, overlay, 0, 0, 1, 1);
                    quad(beam, e, bw0, by0, 0, bw1, by1, 0, -bw1, by1, 0, -bw0, by0, 0, 0, 0, 1, c, FULL, overlay, 0, 0, 1, 1);
                    m.popPose();
                }
            }
            m.popPose();
        }

        private static final BlockPos.MutableBlockPos LIGHT_POS = new BlockPos.MutableBlockPos();

        /**
         * Light of the block the product is in (on tall furniture each shelf has its own). 1.4.0 (O, A2-08): the slot's
         * offset is precomputed per kind and facing and the light is read once (it is never cached across frames).
         */
        private static int slotLight(ShopDisplayBlockEntity be, DisplayKind kind, Direction facing, int slot, int fallback) {
            if (be.getLevel() == null) return fallback;
            double[] rel = kind.slotLightRel(facing);
            BlockPos mp = be.getBlockPos();
            LIGHT_POS.set(Mth.floor(mp.getX() + rel[slot * 3]), Mth.floor(mp.getY() + rel[slot * 3 + 1]), Mth.floor(mp.getZ() + rel[slot * 3 + 2]));
            int lc = LevelRenderer.getLightColor(be.getLevel(), LIGHT_POS);
            return Math.max(fallback & 0xFFFF, lc & 0xFFFF) | Math.max(fallback >>> 16, lc >>> 16) << 16;
        }

        /**
         * 1.5.0: {@link DisplayLod} level of this fixture, measured once per frame from the camera to the master block's
         * centre minus the fixture's diagonal, so no part of a big fixture is ever treated as farther than it is.
         */
        private static int lod(Minecraft mc, BlockPos master, DisplayKind kind) {
            if (mc.gameRenderer == null) return DisplayLod.NEAR;
            Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
            double dx = cam.x - (master.getX() + 0.5), dy = cam.y - (master.getY() + 0.5), dz = cam.z - (master.getZ() + 0.5);
            // full diagonal + 1: safe wherever the master block sits inside the fixture
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz) - Math.sqrt(kind.w * kind.w + kind.h * kind.h + kind.d * kind.d) - 1;
            return d <= 0 ? DisplayLod.NEAR : DisplayLod.level(d * d);
        }

        /** 1.5.0: far LOD of an ungraded card: its face (same art as CardItemRenderer) as one quad where frameCard puts it. */
        private static void flatCard(ItemStack st, PoseStack m, MultiBufferSource vcp, int light, float size) {
            ResourceLocation back = dev.masterball.api.client.art.CardArt.back();
            // same upload throttle as CardItemRenderer, so walking into this band does not load every face in one frame
            ResourceLocation face = dev.masterball.api.client.images.CardTextures.throttled(
                    dev.masterball.api.client.art.CardArt.faceOrBack(CardInfo.id(st)), back);
            float w = size * Draw.CARD_RATIO;
            PoseStack.Pose e = m.last();
            front(vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutout(face)), e, -w / 2, -size / 2, w / 2, size / 2, 0, 0xFFFFFFFF, light, OverlayTexture.NO_OVERLAY);
            // the card back, seen from +Z: spinning pedestals and turned cards must not vanish for half a turn
            quad(vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutout(back)), e, -w / 2, -size / 2, 0.002f, -w / 2, size / 2, 0.002f,
                    w / 2, size / 2, 0.002f, w / 2, -size / 2, 0.002f, 0, 0, 1, 0xFFFFFFFF, light, OverlayTexture.NO_OVERLAY, 1, 0, 0, 1); // u flipped: not mirrored from behind
        }

        /**
         * 1.4.0 (O, A2-02): world box of everything this fixture draws: its blocks, every slot's product (at the largest
         * look scale), the price tags and the floating hover texts above / in front of them, the pedestal beam.
         */
        private static net.minecraft.world.phys.AABB cullBox(ShopDisplayBlockEntity be) {
            BlockPos p = be.getBlockPos();
            BlockState state = be.getBlockState();
            if (!(state.getBlock() instanceof ShopDisplayBlock block) || !state.hasProperty(ShopDisplayBlock.FACING))
                return new net.minecraft.world.phys.AABB(p).inflate(3);
            DisplayKind kind = block.kind;
            Direction facing = state.getValue(ShopDisplayBlock.FACING);
            double x0 = 0, y0 = 0, z0 = 0, x1 = kind.w, y1 = Math.max(kind.h, 1.7), z1 = kind.d;
            for (DisplayKind.Slot s : kind.slots) {
                double r = s.size() * ShopDisplayBlockEntity.MAX_SCALE * 1.2 + 0.1;
                x0 = Math.min(x0, s.x() - r);
                x1 = Math.max(x1, s.x() + r);
                y0 = Math.min(y0, s.y() - r);
                y1 = Math.max(y1, s.y() + r + 0.6);
                z0 = Math.min(z0, s.z() - r - 0.6);
                z1 = Math.max(z1, s.z() + r + 0.6);
            }
            if (kind == DisplayKind.PEDESTAL || kind == DisplayKind.NOIR_PEDESTAL) y1 = Math.max(y1, 2.8);
            Vec3 a = DisplayKind.toWorld(facing, new Vec3(x0, y0, z0)), b = DisplayKind.toWorld(facing, new Vec3(x1, y1, z1));
            return new net.minecraft.world.phys.AABB(p.getX() + a.x, p.getY() + a.y, p.getZ() + a.z, p.getX() + b.x, p.getY() + b.y, p.getZ() + b.z)
                    .inflate(1.5);
        }

        /**
         * Card case, centered on the card (which is `size` tall at z = 0 and faces -Z). No transparent layers
         * in front of the card (they clipped the image): back plate, raised acrylic edges around the
         * window and, if graded, the CobbleGrade label (brand, name, grade, certificate and big score).
         */
        public static void slab(PoseStack m, MultiBufferSource vcp, ItemStack st, float size, int light, int overlay, int grade) {
            float cw = size * Draw.CARD_RATIO, ch = size;
            float side = size * (grade > 0 ? 0.07f : 0.045f), labelH = grade > 0 ? size * 0.24f : 0, gap = size * 0.03f;
            float x0 = -cw / 2 - side, x1 = cw / 2 + side, y0 = -ch / 2 - side;
            float winTop = ch / 2, labelY0 = winTop + gap, labelY1 = labelY0 + labelH, y1 = (grade > 0 ? labelY1 : winTop) + side;
            float t = size * (grade > 0 ? 0.045f : 0.03f), zb = size * 0.012f;
            int rail = grade > 0 ? 0xFFDCE5F0 : 0xFFE4ECF5, back = grade > 0 ? 0xFFC9D5E3 : 0xFFD5DFEA, bevel = 0xFF9FB2C8;
            // back plate
            cuboid(m, vcp, x0, y0, zb, x1, y1, zb + t * 0.6f, back, light, overlay);
            // edges around the card window (they do not cover the card)
            float wx0 = -cw / 2 - size * 0.006f, wx1 = cw / 2 + size * 0.006f, wy0 = -ch / 2 - size * 0.006f, wy1 = winTop + size * 0.006f;
            cuboid(m, vcp, x0, y0, -t, wx0, y1, zb, rail, light, overlay);
            cuboid(m, vcp, wx1, y0, -t, x1, y1, zb, rail, light, overlay);
            cuboid(m, vcp, wx0, y0, -t, wx1, wy0, zb, rail, light, overlay);
            cuboid(m, vcp, wx0, wy1, -t, wx1, y1, zb, rail, light, overlay);
            // dark bevel on the window edge
            PoseStack.Pose e = m.last();
            VertexConsumer solid = vcp.getBuffer(T.CUT_WHITE); // all the plain quads come before the label texts
            float zf = -t - 0.0006f, bw = size * 0.008f;
            front(solid, e, wx0 - bw, wy0 - bw, wx1 + bw, wy0, zf, bevel, light, overlay);
            front(solid, e, wx0 - bw, wy1, wx1 + bw, wy1 + bw, zf, bevel, light, overlay);
            front(solid, e, wx0 - bw, wy0, wx0, wy1, zf, bevel, light, overlay);
            front(solid, e, wx1, wy0, wx1 + bw, wy1, zf, bevel, light, overlay);
            // acrylic shine: light line on the top-left edge
            front(solid, e, x0 + side * 0.25f, y1 - side * 0.45f, x1 - side * 0.25f, y1 - side * 0.3f, zf, 0xFFFFFFFF, light, overlay);
            front(solid, e, x1 - side * 0.45f, y0 + side * 0.3f, x1 - side * 0.3f, y1 - side * 0.3f, zf, 0xFFFFFFFF, light, overlay);
            if (grade <= 0) return;
            // label
            int col = dev.tcgshop.grading.Grading.color(grade) | 0xFF000000;
            float lx0 = wx0, lx1 = wx1, lh = labelY1 - labelY0, zl = zf - 0.0006f;
            front(solid, e, lx0, labelY0, lx1, labelY1, zl, 0xFFFAFAF7, light, overlay);
            front(solid, e, lx0, labelY1 - lh * 0.16f, lx1, labelY1, zl - 0.0004f, col, light, overlay);
            front(solid, e, lx0, labelY0, lx1, labelY0 + lh * 0.05f, zl - 0.0004f, col, light, overlay);
            float boxW = (lx1 - lx0) * 0.27f;
            // +x is the viewer's left: texts on the left, score on the right (like a real slab)
            front(solid, e, lx0 + lh * 0.06f, labelY0 + lh * 0.1f, lx0 + boxW, labelY1 - lh * 0.22f, zl - 0.0004f, col, light, overlay);
            float textW = (lx1 - lx0) - boxW - lh * 0.15f, tcx = -(lx1 - lh * 0.08f - textW / 2);
            SlabLabel sl = slabLabel(st, grade); // 1.4.0 (O, A2-03): texts and widths cached per card / grade / certificate
            labelText(m, vcp, BRAND, sl.wBrand, -tcx, labelY1 - lh * 0.145f, zl - 0.0008f,
                    Math.min(lh * 0.12f / 8f, textW / Math.max(1, sl.wBrand)), 0xFFFFFFFF, light);
            labelText(m, vcp, sl.cname, sl.wName, -tcx, labelY0 + lh * 0.48f, zl - 0.0008f, Math.min(lh * 0.16f / 8f, textW / Math.max(1, sl.wName)), 0xFF1E2A44, light);
            labelText(m, vcp, sl.label, sl.wLabel, -tcx, labelY0 + lh * 0.26f, zl - 0.0008f, Math.min(lh * 0.13f / 8f, textW / Math.max(1, sl.wLabel)), 0xFF4A5468, light);
            labelText(m, vcp, sl.cert, sl.wCert, -tcx, labelY0 + lh * 0.09f, zl - 0.0008f, Math.min(lh * 0.1f / 8f, textW / Math.max(1, sl.wCert)), 0xFF8A93A6, light);
            float bh = labelY1 - lh * 0.22f - (labelY0 + lh * 0.1f), bcx = lx0 + boxW / 2 + lh * 0.03f;
            labelText(m, vcp, sl.num, sl.wNum, bcx, labelY0 + lh * 0.1f + bh * 0.2f, zl - 0.0008f, Math.min(bh * 0.62f / 8f, (boxW * 0.85f) / Math.max(1, sl.wNum)), 0xFFFFFFFF, light);
        }

        /** Label text centered at (x, y) in slab space (text baseline at y), facing -Z; w = the text's width. */
        private static void labelText(PoseStack m, MultiBufferSource vcp, Component t, int w, float x, float y, float z, float scale, int color, int light) {
            m.pushPose();
            m.translate(x, y + scale * 8f, z);
            text(m, vcp, t, w, scale, color, 0, light);
            m.popPose();
        }

        // ---------------------------------------------------------- 1.4.0 (O, A2-03): slab label cache

        private static final Component BRAND = Component.literal("COBBLEGRADE").withStyle(ChatFormatting.BOLD);

        /** What the label texts depend on: the item, grade, certificate and the two name components (by identity). */
        private static final class SlabKey {
            net.minecraft.world.item.Item item;
            int grade, cert, hash;
            Component custom, itemName;

            SlabKey set(net.minecraft.world.item.Item item, int grade, int cert, Component custom, Component itemName) {
                this.item = item;
                this.grade = grade;
                this.cert = cert;
                this.custom = custom;
                this.itemName = itemName;
                hash = ((System.identityHashCode(item) * 31 + grade) * 31 + cert) * 31 + System.identityHashCode(custom) * 17 + System.identityHashCode(itemName);
                return this;
            }

            @Override
            public boolean equals(Object o) {
                return o instanceof SlabKey k && k.item == item && k.grade == grade && k.cert == cert && k.custom == custom && k.itemName == itemName;
            }

            @Override
            public int hashCode() {
                return hash;
            }
        }

        private record SlabLabel(Component cname, Component label, Component cert, Component num, int wBrand, int wName, int wLabel, int wCert,
                                 int wNum, int gen) {}

        static final java.util.LinkedHashMap<SlabKey, SlabLabel> SLAB_LABELS = new java.util.LinkedHashMap<>(256, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<SlabKey, SlabLabel> eldest) {
                return size() > 512;
            }
        };
        private static final SlabKey PROBE = new SlabKey();

        private static SlabLabel slabLabel(ItemStack st, int grade) {
            int gen = RenderCaches.gen();
            int certNo = dev.tcgshop.grading.Grading.cert(st);
            PROBE.set(st.getItem(), grade, certNo, st.get(net.minecraft.core.component.DataComponents.CUSTOM_NAME),
                    st.get(net.minecraft.core.component.DataComponents.ITEM_NAME));
            SlabLabel l = SLAB_LABELS.get(PROBE);
            if (l != null && l.gen == gen) return l;
            Font tr = Minecraft.getInstance().font;
            Component cname = Component.literal(st.getHoverName().getString());
            Component label = Component.translatable(dev.tcgshop.grading.Grading.labelKey(grade));
            Component cert = Component.literal("#" + String.format("%07d", Math.max(0, certNo)));
            Component num = Component.literal(dev.tcgshop.grading.Grading.format(grade)).withStyle(ChatFormatting.BOLD);
            l = new SlabLabel(cname, label, cert, num, tr.width(BRAND), tr.width(cname), tr.width(label), tr.width(cert), tr.width(num), gen);
            SLAB_LABELS.put(new SlabKey().set(PROBE.item, PROBE.grade, PROBE.cert, PROBE.custom, PROBE.itemName), l);
            return l;
        }

        /** Acrylic stand under the card (vertical displays). */
        private static void standFoot(PoseStack m, MultiBufferSource vcp, float size, int light, int overlay) {
            float cw = size * Draw.CARD_RATIO, y = -size / 2 - size * 0.045f;
            cuboid(m, vcp, -cw * 0.42f, y - size * 0.05f, -size * 0.07f, cw * 0.42f, y, size * 0.09f, 0xFFE9F0F8, light, overlay);
            cuboid(m, vcp, -cw * 0.36f, y - size * 0.056f, -size * 0.062f, cw * 0.36f, y - size * 0.05f, size * 0.082f, 0xFFB9C8DA, light, overlay);
        }

        private static int Ui_darken(int argb) {
            int r = Math.max(0, ((argb >> 16) & 0xFF) - 70), g = Math.max(0, ((argb >> 8) & 0xFF) - 70), b = Math.max(0, (argb & 0xFF) - 70);
            return (r << 16) | (g << 8) | b;
        }

        // ------------------------------------------------------------------ placement: animation, slots and preview

        /** Remembers what was in each slot to animate what was just placed or restocked (client only). */
        private static final class SlotAnim {
            private static final java.util.Map<ShopDisplayBlockEntity, SlotAnim> ALL = new java.util.WeakHashMap<>();
            ItemStack[] last;
            float[] placedAt, bumpAt;
            /** 1.4.0 (O, A2-08): the block entity's itemsVersion when the slots were last compared. */
            int version;
            /** 1.4.0 (O, A2-03): the paper price tag of each slot (text and widths). */
            PriceTag[] tags;

            static SlotAnim of(ShopDisplayBlockEntity be, float time) {
                SlotAnim a = ALL.computeIfAbsent(be, k -> new SlotAnim());
                int n = be.getContainerSize();
                boolean first = a.last == null;
                if (first || a.last.length != n) {
                    a.last = new ItemStack[n];
                    a.placedAt = new float[n];
                    a.bumpAt = new float[n];
                    a.tags = new PriceTag[n];
                    a.version = be.itemsVersion;
                    java.util.Arrays.fill(a.placedAt, -1000);
                    java.util.Arrays.fill(a.bumpAt, -1000);
                    for (int i = 0; i < n; i++) a.last[i] = be.getItem(i).copy();
                    return a; // nothing is animated when the world loads
                }
                if (a.version == be.itemsVersion) return a; // no item changed since the last comparison
                a.version = be.itemsVersion;
                for (int i = 0; i < n; i++) {
                    ItemStack now = be.getItem(i), was = a.last[i];
                    if (now.isEmpty() && was.isEmpty()) continue;
                    if (was.isEmpty() || !ItemStack.isSameItemSameComponents(now, was)) {
                        if (!now.isEmpty()) a.placedAt[i] = time;
                        a.last[i] = now.copy();
                    } else if (now.getCount() != was.getCount()) {
                        if (now.getCount() > was.getCount()) a.bumpAt[i] = time;
                        a.last[i] = now.copy();
                    }
                }
                return a;
            }

            /** 0 just placed .. 1 settled (9 ticks). */
            float progress(int i, float time) {
                return Mth.clamp((time - placedAt[i]) / 9f, 0, 1);
            }

            /** Small hop when restocking (1 .. 0 over 6 ticks). */
            float bump(int i, float time) {
                float b = (time - bumpAt[i]) / 6f;
                return b < 0 || b > 1 ? 0 : (float) Math.sin(b * Math.PI);
            }
        }

        /** Can this player place products on the furniture? (home display: its owner; shop display: the shop owner). */
        private static boolean mayPlace(ShopDisplayBlockEntity be, java.util.UUID me, BlockPos master) {
            if (be.isHome()) return be.owner == null || be.owner.equals(me);
            // 1.2: owner or partner. 1.4.0 (O, B6): memoized per block until the zones payload or the player changes
            return dev.tcgshop.client.ShopClient.canManageAt(master, me);
        }

        /** Random but fixed rotation of each slot (-1 .. 1). */
        private static float jitter(BlockPos p, int slot) {
            long h = p.asLong() * 31 + slot * 0x9E3779B97F4A7C15L;
            h ^= h >>> 29;
            h *= 0xBF58476D1CE4E5B9L;
            h ^= h >>> 32;
            return ((h & 0xFFFF) / 32767.5f) - 1f;
        }

        /** Several units in the same slot: shown behind (packs in a row toward the back, cards fanned out). */
        private static void stackBehind(ItemStack st, PoseStack m, MultiBufferSource vcp, int light, int overlay, float size, boolean lying) {
            int extra = Math.min(st.getCount() - 1, CardInfo.isPack(st) ? 5 : 3);
            if (extra <= 0) return;
            ResourceLocation tex = CardInfo.isPack(st) ? CardInfo.packTexture(CardInfo.id(st)) : CardInfo.isCard(st) ? CardInfo.texture(CardInfo.id(st)) : null;
            if (tex == null || !Draw.textureExists(tex)) return;
            float w = productWidth(st, size);
            for (int k = extra; k >= 1; k--) {
                m.pushPose();
                if (CardInfo.isPack(st)) m.translate(0.006f * ((k % 2) * 2 - 1), 0.012f * k, 0.028f * k);
                else if (lying) m.translate(0.018f * k, -0.014f * k, 0.004f * k);
                else m.translate(0.022f * k, 0.004f * k, 0.012f * k);
                m.mulPose(Axis.ZP.rotationDegrees((CardInfo.isPack(st) ? 1.5f : -2.5f) * k));
                int shadeC = shade(0xFFFFFFFF, 0.86f - k * 0.05f);
                VertexConsumer vc = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityCutoutNoCull(tex));
                front(vc, m.last(), -w / 2, -size / 2, w / 2, size / 2, 0, shadeC, light, overlay);
                m.popPose();
            }
        }

        /** White flash that fades out when the product finishes being placed. */
        private static void flash(PoseStack m, MultiBufferSource vcp, float w, float h, float p) {
            float a = (1 - p) * 0.55f;
            if (a <= 0.01f) return;
            VertexConsumer vc = vcp.getBuffer(T.GLOW);
            front(vc, m.last(), -w / 2, -h / 2, w / 2, h / 2, 0, ((int) (a * 255) << 24) | 0xFFFFFF, FULL, OverlayTexture.NO_OVERLAY);
        }

        /** Gold sparks that come out of the product when it is placed. */
        private static void sparkle(PoseStack m, MultiBufferSource vcp, double x, double y, double z, float size, float p, float time) {
            VertexConsumer vc = vcp.getBuffer(T.GLOW);
            float a = 1 - p;
            for (int k = 0; k < 10; k++) {
                double ang = k * Math.PI * 2 / 10 + k * 0.7;
                float rad = size * (0.25f + 0.55f * (float) Draw.easeOutCubic(p)) * (0.7f + 0.3f * ((k * 37) % 10) / 10f);
                float px = (float) (x + Math.cos(ang) * rad), py = (float) (y + Math.sin(ang) * rad * 0.9f);
                float s = 0.025f * a * (k % 3 == 0 ? 1.5f : 1f);
                int col = ((int) (a * 230) << 24) | (k % 2 == 0 ? 0xFFE27A : 0xFFFFFF);
                m.pushPose();
                m.translate(px, py, z);
                m.mulPose(Axis.ZP.rotationDegrees(45 + time * 9 + k * 20));
                front(vc, m.last(), -s, -s, s, s, 0, col, FULL, OverlayTexture.NO_OVERLAY);
                m.popPose();
            }
        }

        /**
         * Free slot while holding a product: marked corners and, on the targeted slot, a translucent
         * preview of the product with its suggested price.
         */
        private static void placeHint(PoseStack m, MultiBufferSource vcp, DisplayKind kind, DisplayKind.Slot s, ItemStack held,
                                      boolean hover, float time, ShopDisplayBlockEntity be, int slot) {
            Minecraft mc = Minecraft.getInstance();
            boolean boxes = kind.layout == DisplayKind.Layout.BOXES;
            float size = (float) s.size(), w = boxes ? size : productWidth(held, size), h = boxes ? size * 0.62f : size;
            m.pushPose();
            if (boxes) m.translate(s.x(), s.y() + h / 2, s.z() - size * 0.4f - 0.01f);
            else {
                m.translate(s.x(), s.y(), s.z());
                if (s.face() < 0) m.mulPose(Axis.YP.rotationDegrees(180));
                m.mulPose(Axis.XP.rotationDegrees(s.tilt()));
                if (kind.layout == DisplayKind.Layout.LYING) m.translate(0, 0, -0.01);
                else m.translate(0, 0, -0.012);
            }
            float pulse = 0.5f + 0.5f * (float) Math.sin(time * 0.25f);
            VertexConsumer vc = vcp.getBuffer(T.GLOW);
            int col = hover ? 0x7CFFB0 : 0xFFFFFF;
            int a = (int) ((hover ? 0.75f : 0.22f + 0.12f * pulse) * 255);
            float cl = Math.min(w, h) * 0.28f, th = hover ? 0.014f : 0.009f;
            float x0 = -w / 2, x1 = w / 2, y0 = -h / 2, y1 = h / 2;
            // corners
            PoseStack.Pose e = m.last();
            int c = (a << 24) | col;
            front(vc, e, x0, y1 - th, x0 + cl, y1, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x0, y1 - cl, x0 + th, y1, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x1 - cl, y1 - th, x1, y1, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x1 - th, y1 - cl, x1, y1, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x0, y0, x0 + cl, y0 + th, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x0, y0, x0 + th, y0 + cl, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x1 - cl, y0, x1, y0 + th, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            front(vc, e, x1 - th, y0, x1, y0 + cl, 0, c, FULL, OverlayTexture.NO_OVERLAY);
            // soft fill
            front(vc, e, x0 + th, y0 + th, x1 - th, y1 - th, 0.001f, ((int) ((hover ? 0.10f : 0.04f) * 255) << 24) | col, FULL, OverlayTexture.NO_OVERLAY);
            if (hover && !boxes) {
                // translucent product preview
                ResourceLocation tex = CardInfo.isPack(held) ? CardInfo.packTexture(CardInfo.id(held)) : CardInfo.isCard(held) ? CardInfo.texture(CardInfo.id(held)) : null;
                if (tex != null && Draw.textureExists(tex)) {
                    float bob = 0.012f * (float) Math.sin(time * 0.2f);
                    VertexConsumer gv = vcp.getBuffer(dev.masterball.api.client.RenderTypeCache.entityTranslucent(tex));
                    float k = 0.94f;
                    front(gv, e, -w / 2 * k, -h / 2 * k + bob, w / 2 * k, h / 2 * k + bob, -0.004f, ((int) ((0.5f + 0.15f * pulse) * 255) << 24) | 0xFFFFFF, FULL, OverlayTexture.NO_OVERLAY);
                }
            }
            m.popPose();
            if (hover) {
                // floating hint: what you are placing and at what price
                double hx = s.x(), hy = boxes ? s.y() + size * 0.62f + 0.3 : s.y() + size / 2 + 0.22, hz = s.face() < 0 ? s.z() + 0.45 : s.z() - 0.45;
                m.pushPose();
                m.translate(hx, hy, hz);
                m.mulPose(Axis.YP.rotationDegrees(-facingDeg));
                m.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                int n = held.getMaxStackSize() > 1 ? held.getCount() : 1;
                Component what = n > 1 ? Component.literal(n + "× ").append(held.getHoverName()) : held.getHoverName().copy();
                facingText(m, vcp, Component.translatable("tcgshop.display.place_here").withStyle(ChatFormatting.BOLD), 0.0095f, 0xFF7CFFB0, 0, 0);
                facingText(m, vcp, what.copy().withStyle(ChatFormatting.WHITE), 0.0085f, 0xFFFFFFFF, -0.1f, 0);
                if (!be.isHome())
                    facingText(m, vcp, Component.translatable("tcgshop.display.suggested", PriceService.format(ShopServer.priceOf(held, 1.0))), 0.0085f, 0xFFFFD34D, -0.19f, 0);
                m.popPose();
            }
        }

        /** Current furniture rotation (to undo it on camera-facing texts). */
        private static float facingDeg;

        /**
         * Paper price tag stuck to the furniture (with the unit count if there are several) or, if you target the product,
         * name + price + hint floating in front and always facing the camera. With the same product in hand: "restock".
         */
        private static void priceTag(PoseStack m, MultiBufferSource vcp, ShopDisplayBlockEntity be, int i, ItemStack st,
                                     double tx, double ty, double tz, float rotY, boolean hover, double hy, double hx, double hz, int light,
                                     @org.jetbrains.annotations.Nullable ItemStack restock) {
            Minecraft mc = Minecraft.getInstance();
            m.pushPose();
            boolean home = be.isHome();
            if (hover && (home || restock != null)) {
                m.translate(hx, hy, hz);
                m.mulPose(Axis.YP.rotationDegrees(-facingDeg));
                m.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                Component name = st.getCount() > 1 ? Component.literal(st.getCount() + "× ").append(st.getHoverName()) : st.getHoverName().copy();
                facingText(m, vcp, name.copy().withStyle(ChatFormatting.WHITE), 0.0105f, 0xFFFFFFFF, 0, 0);
                if (restock != null) {
                    int add = Math.min(restock.getCount(), st.getMaxStackSize() - st.getCount());
                    facingText(m, vcp, Component.translatable("tcgshop.display.restock", add).withStyle(ChatFormatting.BOLD), 0.0095f, 0xFF7CFFB0, -0.115f, 0);
                } else facingText(m, vcp, Component.translatable("tcgshop.home.hover"), 0.0075f, 0xFFB8F5B8, -0.11f, 0);
            } else if (home) {
                // no price tag
            } else if (hover) {
                m.translate(hx, hy, hz);
                m.mulPose(Axis.YP.rotationDegrees(-facingDeg)); // back to world axes
                m.mulPose(mc.getEntityRenderDispatcher().cameraOrientation());
                Component hint = ShopServer.needsCashier(st) ? Component.translatable("tcgshop.display.hint_cashier") : Component.translatable("tcgshop.display.hint");
                Component name = st.getCount() > 1 ? Component.literal(st.getCount() + "× ").append(st.getHoverName()) : st.getHoverName().copy();
                facingText(m, vcp, name.copy().withStyle(ChatFormatting.WHITE), 0.0105f, 0xFFFFFFFF, 0, 0);
                facingText(m, vcp, Component.literal(PriceService.format(be.price(i))).withStyle(ChatFormatting.BOLD), 0.0145f, 0xFFFFD34D, -0.125f, 0);
                facingText(m, vcp, hint, 0.0075f, 0xFFB8F5B8, -0.235f, 0);
            } else {
                m.translate(tx, ty, tz);
                if (rotY != 0) m.mulPose(Axis.YP.rotationDegrees(rotY));
                paperTag(m, vcp, priceTagText(be, i, be.price(i), st.getCount()), CardInfo.isCard(st) ? Rarity.of(st).color : 0xFFE8B730, light);
            }
            m.popPose();
        }

        /** 1.4.0 (O, A2-03): a paper tag's texts and widths, rebuilt when the price, count, currency or fonts change. */
        private record PriceTag(long price, int count, String suffix, int gen, String text, String cnt, int wText, int wCnt) {}

        private static PriceTag priceTagText(ShopDisplayBlockEntity be, int slot, long price, int count) {
            int gen = RenderCaches.gen();
            String suffix = dev.tcgshop.TcgShopConfig.INSTANCE.currencySuffix;
            SlotAnim a = SlotAnim.ALL.get(be);
            PriceTag t = a == null || a.tags == null || slot >= a.tags.length ? null : a.tags[slot];
            if (t != null && t.price == price && t.count == count && t.gen == gen && java.util.Objects.equals(t.suffix, suffix)) return t;
            Font tr = Minecraft.getInstance().font;
            String text = PriceService.format(price), cnt = count > 1 ? " ×" + count : "";
            t = new PriceTag(price, count, suffix, gen, text, cnt, tr.width(text), tr.width(cnt));
            if (a != null && a.tags != null && slot < a.tags.length) a.tags[slot] = t;
            return t;
        }

        /** Paper tag: small white card with a color stripe, price in black and, if there are several units, "×N". */
        private static void paperTag(PoseStack m, MultiBufferSource vcp, PriceTag pt, int accent, int light) {
            Font tr = Minecraft.getInstance().font;
            float sc = 0.0052f;
            String price = pt.text, cnt = pt.cnt;
            float tw = (pt.wText + (cnt.isEmpty() ? 0 : pt.wCnt)) * sc;
            float w = tw + 0.05f, h = 0.068f, y0 = -0.012f;
            // card (slightly offset from the furniture) with shadow
            cuboid(m, vcp, -w / 2 + 0.004f, y0 - 0.004f, 0.0015f, w / 2 + 0.004f, y0 + h - 0.004f, 0.003f, 0xFF2A2A2A, light, OverlayTexture.NO_OVERLAY);
            cuboid(m, vcp, -w / 2, y0, -0.002f, w / 2, y0 + h, 0.0015f, 0xFFF8F5EC, light, OverlayTexture.NO_OVERLAY);
            VertexConsumer vc = vcp.getBuffer(T.CUT_WHITE);
            front(vc, m.last(), w / 2 - 0.014f, y0, w / 2, y0 + h, -0.0026f, accent | 0xFF000000, light, OverlayTexture.NO_OVERLAY);
            front(vc, m.last(), -w / 2, y0 + h - 0.006f, w / 2 - 0.014f, y0 + h, -0.0026f, 0xFFE6E0D0, light, OverlayTexture.NO_OVERLAY);
            m.pushPose();
            m.translate(-0.005f, y0 + (h + 8 * sc) / 2, -0.0032f);
            m.scale(-sc, -sc, sc);
            float x = -(pt.wText + pt.wCnt) / 2f;
            tr.drawInBatch(price, x, 0, 0xFF1E2A44, false, m.last().pose(), vcp, Font.DisplayMode.POLYGON_OFFSET, 0, light);
            if (!cnt.isEmpty()) tr.drawInBatch(cnt, x + pt.wText, 0, 0xFF8A6A10, false, m.last().pose(), vcp, Font.DisplayMode.POLYGON_OFFSET, 0, light);
            m.popPose();
        }

        /** Centered camera-facing text (like entity names), visible through blocks. */
        private static void facingText(PoseStack m, MultiBufferSource vcp, Component t, float scale, int color, float dy, int unused) {
            Font tr = Minecraft.getInstance().font;
            m.pushPose();
            m.translate(0, dy, 0);
            m.scale(scale, -scale, scale);
            float x = -tr.width(t) / 2f;
            Matrix4f mat = m.last().pose();
            tr.drawInBatch(t, x, 0, (color & 0xFFFFFF) | 0x60000000, false, mat, vcp, Font.DisplayMode.SEE_THROUGH, 0xB0000000, FULL);
            tr.drawInBatch(t, x, 0, color, false, mat, vcp, Font.DisplayMode.NORMAL, 0, FULL);
            m.popPose();
        }
    }

    // ------------------------------------------------------------------ booster box (block)

    public static class BoxRenderer implements BlockEntityRenderer<BoosterBox.BoxEntity> {
        public BoxRenderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public boolean shouldRenderOffScreen(BoosterBox.BoxEntity be) { return be.openStart >= 0; }

        /** NeoForge per-renderer frustum box (IBlockEntityRendererExtension#getRenderBoundingBox); unused on Fabric. Covers the pack-opening animation. */
        public net.minecraft.world.phys.AABB getRenderBoundingBox(BoosterBox.BoxEntity be) {
            return new net.minecraft.world.phys.AABB(be.getBlockPos()).inflate(1).expandTowards(0, 2, 0);
        }

        @Override
        public void render(BoosterBox.BoxEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            float now = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + tickDelta;
            BoxAnim anim;
            if (be.openStart >= 0) {
                float t = now - be.openStart;
                anim = new BoxAnim(Mth.clamp((t - 12) / 18f, 0, 1), Mth.clamp((t - 30) / 40f, 0, 1),
                        1 - Mth.clamp(t / 12f, 0, 1), t < 14 ? 1 - t / 14f : 0, now);
            } else anim = new BoxAnim(0, 0, 1, 0, now + be.getBlockPos().hashCode() % 200);
            m.pushPose();
            rotateToFacing(m, be.getBlockState().getValue(BoosterBox.BoxBlock.FACING));
            drawBox(m, vcp, light, overlay, be.set, BoosterBox.W, BoosterBox.H, BoosterBox.D, anim);
            m.popPose();
        }
    }

    // ------------------------------------------------------------------ animated decoration

    public static class DecorRenderer implements BlockEntityRenderer<DecorBlocks.DecorEntity> {
        public DecorRenderer(BlockEntityRendererProvider.Context ctx) {}

        @Override
        public void render(DecorBlocks.DecorEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            BlockState state = be.getBlockState();
            if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) return;
            float now = (be.getLevel() == null ? 0 : be.getLevel().getGameTime()) + tickDelta;
            float since = now - be.animStart;
            m.pushPose();
            rotateToFacing(m, state.getValue(BlockStateProperties.HORIZONTAL_FACING));
            if (state.is(TcgBlocks.POSTER)) poster(be, m, vcp, light, overlay);
            else if (state.is(TcgBlocks.PLAY_TABLE)) table(be, m, vcp, light, overlay, since);
            else if (state.is(TcgBlocks.CASH_REGISTER)) register(m, vcp, light, overlay, since, now);
            else if (state.is(TcgBlocks.ROULETTE)) roulette(be, m, vcp, light, overlay, since, now);
            m.popPose();
        }

        private void poster(DecorBlocks.DecorEntity be, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
            m.pushPose();
            m.translate(0.5, 0.5, 0.925);
            image(m, vcp, packTextureForSet(be.set), 0.52f, 0.92f, light, overlay);
            m.popPose();
        }

        private void table(DecorBlocks.DecorEntity be, PoseStack m, MultiBufferSource vcp, int light, int overlay, float since) {
            if (be.board.size() == 8) { // match in progress: large Active and each player's Bench
                ItemStack[] boardStacks = boardStacks(be); // 1.4.0 (O, A2-09): rebuilt only when the board changes
                for (int side = 0; side < 2; side++) {
                    for (int k = 0; k < 4; k++) {
                        ItemStack card = boardStacks[side * 4 + k];
                        if (card == null) continue;
                        m.pushPose();
                        double x = k == 0 ? 0.5 : 0.2 + (k - 1) * 0.3, z = k == 0 ? (side == 0 ? 0.36 : 0.64) : (side == 0 ? 0.13 : 0.87);
                        m.translate(x, 0.82, z);
                        m.mulPose(Axis.XP.rotationDegrees(90));
                        if (side == 1) m.mulPose(Axis.ZP.rotationDegrees(180));
                        frameCard(card, m, vcp, light, overlay, k == 0 ? 0.3f : 0.2f);
                        m.popPose();
                    }
                }
                cuboid(m, vcp, 0.06f, 0.815f, 0.42f, 0.16f, 0.88f, 0.58f, 0xFF22408F, light, overlay);
                cuboid(m, vcp, 0.84f, 0.815f, 0.42f, 0.94f, 0.88f, 0.58f, 0xFF8F2222, light, overlay);
                return;
            }
            List<ItemStack> cards = tableCards(be.getBlockPos().asLong() + be.value);
            float shuffle = since < 30 ? (float) Math.sin(since * 0.5) * (1 - since / 30f) : 0;
            for (int i = 0; i < cards.size(); i++) {
                int side = i < 3 ? 0 : 1;
                int k = i % 3;
                m.pushPose();
                m.translate(0.28 + k * 0.22 + (side == 0 ? shuffle * 0.05 : -shuffle * 0.05), 0.82, side == 0 ? 0.22 : 0.78);
                m.mulPose(Axis.XP.rotationDegrees(90));
                if (side == 1) m.mulPose(Axis.ZP.rotationDegrees(180));
                frameCard(cards.get(i), m, vcp, light, overlay, 0.22f);
                m.popPose();
            }
            // decks
            cuboid(m, vcp, 0.06f, 0.815f, 0.12f, 0.16f, 0.86f, 0.26f, 0xFF22408F, light, overlay);
            cuboid(m, vcp, 0.84f, 0.815f, 0.74f, 0.94f, 0.86f, 0.88f, 0xFF8F2222, light, overlay);
        }

        /** Random hands by seed (position + value); 1.4.0 (O, A2-09): bounded, and cleared when leaving the world. */
        private static final Map<Long, List<ItemStack>> TABLE_CACHE = new java.util.LinkedHashMap<>(64, 0.75f, true) {
            @Override
            protected boolean removeEldestEntry(Map.Entry<Long, List<ItemStack>> eldest) {
                return size() > 256;
            }
        };
        /** Every card id, in registry order (the item registry is frozen after startup). */
        private static List<ResourceLocation> allCards;

        /** A table's board stacks (null = empty or unknown id), with the board they were made from. */
        private record Board(List<String> ids, ItemStack[] stacks) {}

        private static final Map<DecorBlocks.DecorEntity, Board> BOARDS = new java.util.WeakHashMap<>();

        private static ItemStack[] boardStacks(DecorBlocks.DecorEntity be) {
            Board b = BOARDS.get(be);
            if (b == null || !b.ids.equals(be.board)) {
                List<String> ids = List.copyOf(be.board);
                ItemStack[] st = new ItemStack[ids.size()];
                for (int i = 0; i < st.length; i++) {
                    String id = ids.get(i);
                    ResourceLocation iid = ResourceLocation.tryParse(id);
                    st[i] = id.isEmpty() || iid == null || !BuiltInRegistries.ITEM.containsKey(iid) ? null : new ItemStack(BuiltInRegistries.ITEM.get(iid));
                }
                b = new Board(ids, st);
                BOARDS.put(be, b);
            }
            return b.stacks;
        }

        static void clearCaches() {
            TABLE_CACHE.clear();
            BOARDS.clear();
        }

        private static List<ResourceLocation> allCards() {
            if (allCards == null) {
                List<ResourceLocation> all = new ArrayList<>();
                for (ResourceLocation id : BuiltInRegistries.ITEM.keySet()) if (CardInfo.isCard(id)) all.add(id);
                allCards = all;
            }
            return allCards;
        }

        private static List<ItemStack> tableCards(long seed) {
            return TABLE_CACHE.computeIfAbsent(seed, s -> {
                List<ResourceLocation> all = allCards();
                java.util.Random r = new java.util.Random(s);
                List<ItemStack> out = new ArrayList<>();
                for (int i = 0; i < 6 && !all.isEmpty(); i++) out.add(new ItemStack(BuiltInRegistries.ITEM.get(all.get(r.nextInt(all.size())))));
                return out;
            });
        }

        private void register(PoseStack m, MultiBufferSource vcp, int light, int overlay, float since, float now) {
            float open = since < 8 ? since / 8f : since < 30 ? 1 : since < 38 ? 1 - (since - 30) / 8f : 0;
            float dz = open * 0.22f;
            cuboid(m, vcp, 0.16f, 0.02f, 0.2f - dz, 0.84f, 0.16f, 0.62f - dz, 0xFF3A3F4A, light, overlay); // drawer
            if (open > 0.3f) {
                for (int i = 0; i < 4; i++) cuboid(m, vcp, 0.24f + i * 0.14f, 0.16f, 0.26f - dz, 0.34f + i * 0.14f, 0.18f, 0.36f - dz,
                        i % 2 == 0 ? 0xFFF2C230 : 0xFFD8D8D8, light, overlay);
            }
            m.pushPose();
            m.translate(0.5, 0.56, 0.585);
            m.mulPose(Axis.XP.rotationDegrees(-15));
            int pulse = since < 40 ? 0xFFFFD34D : 0xFF6BE07B;
            text(m, vcp, Component.literal(since < 40 ? "₽ ₽ ₽" : "TCG"), 0.008f, pulse, 0, FULL);
            m.popPose();
        }

        private void roulette(DecorBlocks.DecorEntity be, PoseStack m, MultiBufferSource vcp, int light, int overlay, float since, float now) {
            int idx = 0;
            for (int i = 0; i < Roulette.WHEEL.length; i++) if (Roulette.WHEEL[i] == be.value) idx = i;
            float sector = 360f / 37;
            float target = 360 * 6 + 270 - idx * sector; // the winning number ends up in front of the pointer (north)
            float p = Mth.clamp(since / 100f, 0, 1);
            float ease = 1 - (float) Math.pow(1 - p, 3);
            float angle = be.value < 0 ? now * 0.5f : target * ease;
            m.pushPose();
            m.translate(0.5, 0.885, 0.5);
            m.mulPose(Axis.YP.rotationDegrees(-angle));
            VertexConsumer vc = vcp.getBuffer(T.CUT_WHITE); // the 37 sectors in one consumer
            PoseStack.Pose e = m.last();
            float r0 = 0.12f, r1 = 0.42f;
            for (int i = 0; i < 37; i++) {
                int n = Roulette.WHEEL[i];
                int col = n == 0 ? 0xFF1E8C3A : Roulette.RED.contains(n) ? 0xFFC62828 : 0xFF1B1B1F;
                double a0 = Math.toRadians(i * sector - sector / 2), a1 = Math.toRadians(i * sector + sector / 2);
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                quad(vc, e, c0 * r0, 0, s0 * r0, c0 * r1, 0, s0 * r1, c1 * r1, 0, s1 * r1, c1 * r0, 0, s1 * r0, 0, 1, 0, col, light, overlay, 0, 0, 1, 1);
            }
            cuboid(m, vcp, -r0, -0.005f, -r0, r0, 0.03f, r0, 0xFFC8A040, light, overlay); // gold axle
            m.popPose();
            float ballA = p >= 1 ? 0 : (float) Math.toRadians(now * 9);
            cuboid(m, vcp, 0.5f + (float) Math.sin(ballA) * 0.33f - 0.02f, 0.89f, 0.5f - (float) Math.cos(ballA) * 0.33f - 0.02f,
                    0.5f + (float) Math.sin(ballA) * 0.33f + 0.02f, 0.93f, 0.5f - (float) Math.cos(ballA) * 0.33f + 0.02f, 0xFFFFFFFF, light, overlay);
            cuboid(m, vcp, 0.48f, 0.88f, 0.03f, 0.52f, 0.96f, 0.08f, 0xFFF2C230, light, overlay); // pointer
        }
    }
}
