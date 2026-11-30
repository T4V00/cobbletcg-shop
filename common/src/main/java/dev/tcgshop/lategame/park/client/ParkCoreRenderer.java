package dev.tcgshop.lategame.park.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.park.ParkCoreBlock;
import dev.tcgshop.lategame.park.ParkCoreBlockEntity;
import dev.tcgshop.lategame.park.ParkDesign;
import dev.tcgshop.lategame.park.ParkKind;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;

/**
 * 1.3 (C7) draws the moving parts of the park structures from their booth (the design's "anim" object, see
 * tools/gen_park_14_assets.py), in the design's grid coordinates rotated to the booth's facing:
 * <ul>
 *   <li>gate: the giant holo card spinning above the arch and the park's name in gold on the sign board;</li>
 *   <li>card slide: three sleds per lane wait on the top deck and whoosh down the chutes (riders aboard by occupancy);</li>
 *   <li>roller coaster: two trains of three pack cars run the track (slow on the copper lift hill, faster the lower
 *       they are, slowly through the station);</li>
 *   <li>Ferris wheel: the wheel's blocks turn around the axle, the gondolas hang upright; with the lights upgrade the
 *       froglight lamps chase through three colours;</li>
 *   <li>carousel: holo-card mounts on glowing poles circle and bob, their foil shifting colour;</li>
 *   <li>stands: a giant snack / booster box spins over the roof (C7 part 2: the design's "item" picks what spins);</li>
 *   <li>C7 part 2: drop tower (four seat benches ride up the tower, hold, drop and bounce), haunted ride (ghost cards
 *       circle the mansion, coffin carts roll through the graveyard), log flume (boats on the water track with a splash
 *       at the drop), arcade hall (spinning token, chasing marquee lights), fountain (water jets, spinning card),
 *       lighthouse beam, clock tower hands that follow the time of day, orbiting shards / ghosts and spinning cards.
 *       A design may add more moving parts in anim.parts (each one drawn like a top-level anim).</li>
 * </ul>
 * The animation speed eases in and out when a ride starts or stops (stopped = broken, closed, no operator, park
 * closed); the server sends running / occupancy / lights through the block entity (ParkSim). Riders are drawn in a
 * share of the cars / gondolas / mounts equal to the ride's occupancy.
 */
public class ParkCoreRenderer implements BlockEntityRenderer<ParkCoreBlockEntity> {
    public static final ResourceLocation GATE_CARD = id("gate_card"), CAR = id("coaster_car"), RIDERS = id("riders"), MOUNT = id("carousel_mount");
    public static final ResourceLocation[] GONDOLAS = {id("wheel_gondola_0"), id("wheel_gondola_1"), id("wheel_gondola_2"), id("wheel_gondola_3")};
    public static final ResourceLocation[] SLEDS = {id("slide_sled_0"), id("slide_sled_1")};
    /** C7 part 2 moving parts. */
    public static final ResourceLocation DROP_SEAT = id("drop_seat"), GHOST = id("ghost_card"), CART = id("haunted_cart"), BOAT = id("flume_boat"),
            TOKEN = id("arcade_token"), BEAM = id("lighthouse_beam"), HAND_H = id("clock_hour"), HAND_M = id("clock_minute"), SHARD = id("prism_shard");
    private static final int FULL = LightTexture.FULL_BRIGHT;

    private static ResourceLocation id(String n) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "block/park/" + n);
    }

    public static List<ResourceLocation> models() {
        List<ResourceLocation> l = new ArrayList<>(List.of(GATE_CARD, CAR, RIDERS, MOUNT));
        l.addAll(List.of(GONDOLAS));
        l.addAll(List.of(SLEDS));
        l.addAll(List.of(DROP_SEAT, GHOST, CART, BOAT, TOKEN, BEAM, HAND_H, HAND_M, SHARD));
        return l;
    }

    /** Pre-computed paths per design (arc length and, for the coaster, travel time). */
    private static final Map<ParkKind, Track[]> TRACKS = new EnumMap<>(ParkKind.class);

    public ParkCoreRenderer(BlockEntityRendererProvider.Context ctx) {}

    @Override
    public boolean shouldRenderOffScreen(ParkCoreBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 192;
    }

    public AABB getRenderBoundingBox(ParkCoreBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(40, 48, 40);
    }

    @Override
    public void render(ParkCoreBlockEntity be, float tickDelta, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof ParkCoreBlock block)) return;
        ParkKind kind = block.kind;
        ParkDesign d = ParkDesign.get(kind);
        if (d == null) return;
        Direction facing = be.getBlockState().getValue(ParkCoreBlock.FACING);
        // ease the speed toward running (1) or stopped (0) and advance the phase in real time
        long now = System.nanoTime();
        double dt = be.clientLastNanos == 0 ? 0 : Math.min(0.1, (now - be.clientLastNanos) / 1e9);
        be.clientLastNanos = now;
        double target = be.running() ? 1 : 0;
        be.clientSpeed += Mth.clamp(target - be.clientSpeed, -dt * 0.6, dt * 0.6);
        be.clientPhase += dt * be.clientSpeed;
        double phase = be.clientPhase;
        Anim an = anim(kind, d);
        // 1.4.0 (O, A2-02): off screen, only the particle parts run (the phase above keeps advancing either way)
        if (!dev.tcgshop.client.render.ClientCull.visible(be, ParkCoreRenderer::cullBox)) {
            particlesOnly(be, d, facing, an.root);
            for (Part p : an.parts) particlesOnly(be, d, facing, p);
            return;
        }
        int lit = LightTexture.pack(Math.max(LightTexture.block(light), be.lights() > 0 ? 10 : 5), LightTexture.sky(light));
        m.pushPose();
        m.translate(0.5, 0, 0.5);
        m.mulPose(Axis.YP.rotationDegrees(ParkDesign.yawDegrees(facing)));
        m.translate(-0.5 - d.cx, -d.cy, -0.5 - d.cz);
        try {
            part(be, kind, d, facing, an.root, phase, m, vcp, lit, overlay);
            for (Part p : an.parts) part(be, kind, d, facing, p, phase, m, vcp, lit, overlay);
        } finally {
            m.popPose();
        }
    }

    private static net.minecraft.world.phys.AABB cullBox(ParkCoreBlockEntity be) {
        return new AABB(be.getBlockPos()).inflate(40, 48, 40); // the NeoForge render box (getRenderBoundingBox)
    }

    private void particlesOnly(ParkCoreBlockEntity be, ParkDesign d, Direction facing, Part a) {
        if (a.type == T_JETS) jets(be, d, facing, a);
        else if (a.type == T_FLUME) splash(be, d, facing, a);
    }

    private void part(ParkCoreBlockEntity be, ParkKind kind, ParkDesign d, Direction facing, Part a, double phase, PoseStack m, MultiBufferSource vcp, int lit, int overlay) {
        switch (a.type) {
            case T_GATE -> gate(be, a, phase, m, vcp, lit, overlay);
            case T_SLIDE -> slide(be, kind, a, phase, m, vcp, lit, overlay);
            case T_COASTER -> coaster(be, kind, a, phase, m, vcp, lit, overlay, CAR, 1.15, 0.05f);
            case T_CARTS -> coaster(be, kind, a, phase, m, vcp, lit, overlay, CART, 1.3, 0.1f);
            case T_FLUME -> {
                coaster(be, kind, a, phase, m, vcp, lit, overlay, BOAT, 1.6, 0.12f);
                splash(be, d, facing, a);
            }
            case T_WHEEL -> wheel(be, d, a, phase, m, vcp, lit, overlay);
            case T_CAROUSEL -> carousel(be, a, phase, m, vcp, lit, overlay);
            case T_STAND -> stand(kind, a, phase, m, vcp, lit, overlay);
            case T_DROP -> drop(be, a, phase, m, vcp, lit, overlay);
            case T_ORBIT -> orbit(be, a, phase, m, vcp, lit, overlay);
            case T_SPIN -> spin(a, phase, m, vcp, overlay);
            case T_LIGHTS -> lights(be, d, phase, m, vcp, lit, overlay);
            case T_JETS -> jets(be, d, facing, a);
            case T_BEAM -> beam(be, a, phase, m, vcp, overlay);
            case T_CLOCK -> clock(be, a, m, vcp, lit, overlay);
            default -> {}
        }
    }

    // ---------------------------------------------------------------- 1.4.0 (O, A2-05): the anim JSON, parsed once

    private static final int T_NONE = 0, T_GATE = 1, T_SLIDE = 2, T_COASTER = 3, T_CARTS = 4, T_FLUME = 5, T_WHEEL = 6, T_CAROUSEL = 7, T_STAND = 8,
            T_DROP = 9, T_ORBIT = 10, T_SPIN = 11, T_LIGHTS = 12, T_JETS = 13, T_BEAM = 14, T_CLOCK = 15;

    private static int typeOf(String t) {
        return switch (t) {
            case "gate" -> T_GATE;
            case "slide" -> T_SLIDE;
            case "coaster" -> T_COASTER;
            case "carts" -> T_CARTS;
            case "flume" -> T_FLUME;
            case "wheel" -> T_WHEEL;
            case "carousel" -> T_CAROUSEL;
            case "stand" -> T_STAND;
            case "drop" -> T_DROP;
            case "orbit" -> T_ORBIT;
            case "spin" -> T_SPIN;
            case "lights" -> T_LIGHTS;
            case "jets" -> T_JETS;
            case "beam" -> T_BEAM;
            case "clock" -> T_CLOCK;
            default -> T_NONE;
        };
    }

    /**
     * One anim object (the design's top-level "anim" or one of its "parts") with every field the renderer reads,
     * parsed once. Optional numbers are null when absent: each drawing method applies its own default, as before.
     * The raw object stays for the paths, which are already parsed once into {@link #TRACKS}.
     */
    private static final class Part {
        final JsonObject raw;
        final int type;
        @org.jetbrains.annotations.Nullable final float[] pivot, sign, splashAt;
        @org.jetbrains.annotations.Nullable final Float signWidth, radius, scale, bottom, top, length;
        @org.jetbrains.annotations.Nullable final Integer sleds, trains, cars, gondolas, count;
        @org.jetbrains.annotations.Nullable final Double period, speed;
        final boolean always, holo;
        @org.jetbrains.annotations.Nullable final String item, model;
        /** Carousel rings: radius, mount count, pole top. */
        @org.jetbrains.annotations.Nullable final float[] ringRadius;
        @org.jetbrains.annotations.Nullable final int[] ringCount, ringPoleTop;
        /** Clock faces: x, y, z, yaw. */
        @org.jetbrains.annotations.Nullable final float[][] faces;
        /** Fountain jets: x, y, z, up. */
        @org.jetbrains.annotations.Nullable final double[][] points;

        Part(JsonObject a) {
            raw = a;
            type = typeOf(a.has("type") ? a.get("type").getAsString() : "");
            pivot = a.has("pivot") ? vec(a, "pivot") : null;
            sign = a.has("sign") ? vec(a, "sign") : null;
            splashAt = a.has("splashAt") ? vec(a, "splashAt") : null;
            signWidth = f(a, "signWidth");
            radius = f(a, "radius");
            scale = f(a, "scale");
            bottom = f(a, "bottom");
            top = f(a, "top");
            length = f(a, "length");
            sleds = i(a, "sleds");
            trains = i(a, "trains");
            cars = i(a, "cars");
            gondolas = i(a, "gondolas");
            count = i(a, "count");
            period = a.has("period") ? a.get("period").getAsDouble() : null;
            speed = a.has("speed") ? a.get("speed").getAsDouble() : null;
            always = a.has("always") && a.get("always").getAsBoolean();
            holo = a.has("holo") && a.get("holo").getAsBoolean();
            item = a.has("item") ? a.get("item").getAsString() : null;
            model = a.has("model") ? a.get("model").getAsString() : null;
            if (type == T_CAROUSEL && a.has("rings")) {
                JsonArray rings = a.getAsJsonArray("rings");
                ringRadius = new float[rings.size()];
                ringCount = new int[rings.size()];
                ringPoleTop = new int[rings.size()];
                for (int r = 0; r < rings.size(); r++) {
                    JsonArray ring = rings.get(r).getAsJsonArray();
                    ringRadius[r] = ring.get(0).getAsFloat();
                    ringCount[r] = ring.get(1).getAsInt();
                    ringPoleTop[r] = ring.size() > 2 ? ring.get(2).getAsInt() : 9;
                }
            } else {
                ringRadius = null;
                ringCount = ringPoleTop = null;
            }
            if (type == T_CLOCK && a.has("faces")) {
                JsonArray fs = a.getAsJsonArray("faces");
                faces = new float[fs.size()][];
                for (int k = 0; k < faces.length; k++) {
                    JsonArray q = fs.get(k).getAsJsonArray();
                    faces[k] = new float[]{q.get(0).getAsFloat(), q.get(1).getAsFloat(), q.get(2).getAsFloat(), q.get(3).getAsFloat()};
                }
            } else faces = null;
            if (type == T_JETS && a.has("points")) {
                JsonArray ps = a.getAsJsonArray("points");
                points = new double[ps.size()][];
                for (int k = 0; k < points.length; k++) {
                    JsonArray q = ps.get(k).getAsJsonArray();
                    points[k] = new double[]{q.get(0).getAsDouble(), q.get(1).getAsDouble(), q.get(2).getAsDouble(), q.size() > 3 ? q.get(3).getAsDouble() : 0.5};
                }
            } else points = null;
        }

        private static Float f(JsonObject a, String k) {
            return a.has(k) ? a.get(k).getAsFloat() : null;
        }

        private static Integer i(JsonObject a, String k) {
            return a.has(k) ? a.get(k).getAsInt() : null;
        }
    }

    /** A design's parsed anim: the top-level object and its extra "parts" (rebuilt when the design object changes: data reload). */
    private record Anim(ParkDesign design, Part root, List<Part> parts) {}

    private static final Map<ParkKind, Anim> ANIMS = new EnumMap<>(ParkKind.class);

    private static Anim anim(ParkKind kind, ParkDesign d) {
        Anim an = ANIMS.get(kind);
        if (an == null || an.design != d) {
            JsonObject a = d.anim;
            List<Part> parts = new ArrayList<>();
            if (a.has("parts")) for (var p : a.getAsJsonArray("parts")) parts.add(new Part(p.getAsJsonObject()));
            an = new Anim(d, new Part(a), List.copyOf(parts));
            ANIMS.put(kind, an);
        }
        return an;
    }

    // ---------------------------------------------------------------- helpers

    private static float[] vec(JsonObject a, String k) {
        JsonArray j = a.getAsJsonArray(k);
        return new float[]{j.get(0).getAsFloat(), j.get(1).getAsFloat(), j.get(2).getAsFloat()};
    }

    private static void model(ResourceLocation id, PoseStack m, MultiBufferSource vcp, int light, int overlay, float r, float g, float b) {
        BakedModel bm = ClientPlatform.INSTANCE.extraModel(id);
        if (bm == null) return;
        Minecraft.getInstance().getBlockRenderer().getModelRenderer()
                .renderModel(m.last(), vcp.getBuffer(Sheets.cutoutBlockSheet()), null, bm, r, g, b, light, overlay);
    }

    /**
     * 1.4.0 (O, A2-05): the quads BlockRenderDispatcher.renderSingleBlock draws for a block state (every direction then
     * the unculled ones, each with the seed 42 vanilla uses), and the block colour, kept per state. Rebuilt when the
     * state's baked model changes (F3+T / resource packs bake new models).
     */
    private record BlockQuads(BakedModel model, net.minecraft.client.renderer.block.model.BakedQuad[] quads, float r, float g, float b) {}

    private static final Map<BlockState, BlockQuads> QUADS = new java.util.IdentityHashMap<>();
    private static final Direction[] DIRS = Direction.values();

    private static BlockQuads quads(BlockState s, BakedModel model) {
        List<net.minecraft.client.renderer.block.model.BakedQuad> all = new ArrayList<>();
        net.minecraft.util.RandomSource random = net.minecraft.util.RandomSource.create();
        for (Direction dir : DIRS) {
            random.setSeed(42L);
            all.addAll(model.getQuads(s, dir, random));
        }
        random.setSeed(42L);
        all.addAll(model.getQuads(s, null, random));
        int k = Minecraft.getInstance().getBlockColors().getColor(s, null, null, 0);
        return new BlockQuads(model, all.toArray(new net.minecraft.client.renderer.block.model.BakedQuad[0]),
                (float) (k >> 16 & 0xFF) / 255.0F, (float) (k >> 8 & 0xFF) / 255.0F, (float) (k & 0xFF) / 255.0F);
    }

    private static void block(BlockState s, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        BlockRenderDispatcher br = Minecraft.getInstance().getBlockRenderer();
        int l = s.getLightEmission() > 0 ? FULL : light;
        if (s.getRenderShape() != net.minecraft.world.level.block.RenderShape.MODEL) { // invisible / animated: the vanilla call
            br.renderSingleBlock(s, m, vcp, l, overlay);
            return;
        }
        // same output as renderSingleBlock (MODEL shape): same quads, colours, render type, light and overlay
        BakedModel model = br.getBlockModel(s);
        BlockQuads q = QUADS.get(s);
        if (q == null || q.model != model) {
            q = quads(s, model);
            QUADS.put(s, q);
        }
        var vc = vcp.getBuffer(net.minecraft.client.renderer.ItemBlockRenderTypes.getRenderType(s, false));
        PoseStack.Pose pose = m.last();
        float r = Mth.clamp(q.r, 0.0F, 1.0F), g = Mth.clamp(q.g, 0.0F, 1.0F), b = Mth.clamp(q.b, 0.0F, 1.0F);
        for (var quad : q.quads) {
            if (quad.isTinted()) vc.putBulkData(pose, quad, r, g, b, 1.0F, l, overlay);
            else vc.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, l, overlay);
        }
    }

    /** 1.4.0 (O): reused result of {@link #holo} (read right away by the caller; render thread). */
    private static final float[] HOLO = new float[3];
    private static final float[] PALE = {0.86f, 0.94f, 1f};

    private static float[] holo(double t) {
        float h = (float) (t - Math.floor(t));
        int rgb = Mth.hsvToRgb(h, 0.45f, 1f);
        HOLO[0] = ((rgb >> 16) & 255) / 255f;
        HOLO[1] = ((rgb >> 8) & 255) / 255f;
        HOLO[2] = (rgb & 255) / 255f;
        return HOLO;
    }

    // ---------------------------------------------------------------- gate

    private void gate(ParkCoreBlockEntity be, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        m.pushPose();
        m.translate(p[0], p[1] + Mth.sin((float) phase * 1.2f) * 0.12f, p[2]);
        m.mulPose(Axis.YP.rotationDegrees((float) (phase * 60 % 360)));
        m.translate(-0.5, 0, -0.5);
        float[] c = holo(phase * 0.15);
        model(GATE_CARD, m, vcp, FULL, overlay, c[0], c[1], c[2]);
        m.popPose();
        if (a.sign == null) return;
        float[] s = a.sign;
        float width = a.signWidth != null ? a.signWidth : 6f;
        Font f = Minecraft.getInstance().font;
        String owner = be.ownerName();
        Component text = owner.isEmpty() ? Component.translatable("tcgshop.park.gate.sign_plain") : Component.translatable("tcgshop.park.gate.sign", owner);
        int tw = Math.max(1, f.width(text));
        float scale = Math.min(0.03f, (width - 0.4f) / tw);
        m.pushPose();
        m.translate(s[0], s[1], s[2]);
        m.mulPose(Axis.YP.rotationDegrees(180));
        m.scale(scale, -scale, scale);
        Matrix4f mat = m.last().pose();
        f.drawInBatch(text, -tw / 2f + 0.6f, -4f + 0.6f, 0xFF5A3A00, false, mat, vcp, Font.DisplayMode.POLYGON_OFFSET, 0, FULL);
        f.drawInBatch(text, -tw / 2f, -4f, 0xFFFFD34D, false, mat, vcp, Font.DisplayMode.POLYGON_OFFSET, 0, FULL);
        m.popPose();
    }

    // ---------------------------------------------------------------- paths

    /** A polyline with arc lengths, and per point a travel time (coaster) or just the length (slide). */
    private static final class Track {
        final float[][] pts;
        final double[] len, time;
        final double total, totalTime;

        Track(float[][] pts, double[] speed) {
            this.pts = pts;
            int n = pts.length;
            len = new double[n];
            time = new double[n];
            for (int i = 1; i < n; i++) {
                double dl = dist(pts[i - 1], pts[i]);
                len[i] = len[i - 1] + dl;
                time[i] = time[i - 1] + dl / Math.max(0.5, speed == null ? 1 : speed[i]);
            }
            total = len[n - 1];
            totalTime = time[n - 1];
        }

        static double dist(float[] a, float[] b) {
            double dx = a[0] - b[0], dy = a[1] - b[1], dz = a[2] - b[2];
            return Math.sqrt(dx * dx + dy * dy + dz * dz);
        }

        /** Point at arc length s (clamped; loop = wraps around through the closing segment). */
        float[] at(double s, boolean loop) {
            int n = pts.length;
            double full = loop ? total + dist(pts[n - 1], pts[0]) : total;
            if (loop) s = ((s % full) + full) % full;
            else s = Mth.clamp(s, 0, total);
            if (loop && s > total) {
                double t = (s - total) / Math.max(1e-6, full - total);
                return lerp(pts[n - 1], pts[0], t);
            }
            int lo = 0, hi = n - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (len[mid] <= s) lo = mid;
                else hi = mid;
            }
            double seg = len[hi] - len[lo];
            return lerp(pts[lo], pts[hi], seg <= 0 ? 0 : (s - len[lo]) / seg);
        }

        /** Arc length reached after t seconds (coaster timing; loops). */
        double lengthAtTime(double t) {
            int n = pts.length;
            double closeLen = dist(pts[n - 1], pts[0]), loopTime = totalTime + closeLen / 3.0;
            t = ((t % loopTime) + loopTime) % loopTime;
            if (t > totalTime) return total + (t - totalTime) * 3.0;
            int lo = 0, hi = n - 1;
            while (hi - lo > 1) {
                int mid = (lo + hi) >>> 1;
                if (time[mid] <= t) lo = mid;
                else hi = mid;
            }
            double seg = time[hi] - time[lo];
            return len[lo] + (len[hi] - len[lo]) * (seg <= 0 ? 0 : (t - time[lo]) / seg);
        }

        static float[] lerp(float[] a, float[] b, double t) {
            return new float[]{(float) (a[0] + (b[0] - a[0]) * t), (float) (a[1] + (b[1] - a[1]) * t), (float) (a[2] + (b[2] - a[2]) * t)};
        }
    }

    private static float[][] points(JsonArray arr) {
        float[][] p = new float[arr.size()][];
        for (int i = 0; i < p.length; i++) {
            JsonArray q = arr.get(i).getAsJsonArray();
            p[i] = new float[]{q.get(0).getAsFloat(), q.get(1).getAsFloat(), q.get(2).getAsFloat()};
        }
        return p;
    }

    /** Places the pose at a point of the track looking along it (yaw + pitch), origin at the bottom centre. */
    private static void orient(PoseStack m, float[] here, float[] ahead, float[] behind) {
        m.translate(here[0], here[1], here[2]);
        double dx = ahead[0] - behind[0], dy = ahead[1] - behind[1], dz = ahead[2] - behind[2];
        double h = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
        float pitch = (float) Math.toDegrees(Math.atan2(dy, Math.max(1e-4, h)));
        m.mulPose(Axis.YP.rotationDegrees(yaw));
        m.mulPose(Axis.XP.rotationDegrees(-pitch));
        m.translate(-0.5, 0, -0.5);
    }

    // ---------------------------------------------------------------- slide

    private void slide(ParkCoreBlockEntity be, ParkKind kind, Part part, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        JsonObject a = part.raw;
        Track[] tracks = TRACKS.computeIfAbsent(kind, k -> {
            JsonArray paths = a.getAsJsonArray("paths");
            Track[] t = new Track[paths.size()];
            for (int i = 0; i < t.length; i++) t[i] = new Track(points(paths.get(i).getAsJsonArray()), null);
            return t;
        });
        int sleds = part.sleds != null ? part.sleds : 3;
        double period = 6.0;
        for (int lane = 0; lane < tracks.length; lane++) {
            Track t = tracks[lane];
            double wait = t.len.length > 1 ? t.len[1] : 0;
            for (int i = 0; i < sleds; i++) {
                double u = phase / period + (i + lane * 0.5) / sleds;
                u -= Math.floor(u);
                double s;
                if (u < 0.35) s = wait * (u / 0.35);
                else {
                    double v = (u - 0.35) / 0.65;
                    s = wait + (t.total - wait) * v * v; // accelerating down the chute
                }
                if (be.clientSpeed < 0.05) s = wait * i / Math.max(1, sleds); // parked on the deck
                float[] here = t.at(s, false), ahead = t.at(s + 0.6, false), behind = t.at(s - 0.6, false);
                m.pushPose();
                orient(m, here, ahead, behind);
                model(SLEDS[lane % SLEDS.length], m, vcp, light, overlay, 1, 1, 1);
                if (be.occupancy() > (i + 0.5) / sleds) {
                    m.translate(0.15, 0.02, 0.1);
                    m.scale(0.7f, 0.7f, 0.7f);
                    model(RIDERS, m, vcp, light, overlay, 1, 1, 1);
                }
                m.popPose();
            }
        }
    }

    // ---------------------------------------------------------------- coaster

    private void coaster(ParkCoreBlockEntity be, ParkKind kind, Part part, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay,
                         ResourceLocation carModel, double gapLen, float riderY) {
        JsonObject a = part.raw;
        Track[] tracks = TRACKS.computeIfAbsent(kind, k -> {
            float[][] pts = points(a.getAsJsonArray("path"));
            JsonArray lift = a.getAsJsonArray("lift");
            int l0 = lift.get(0).getAsInt(), l1 = lift.get(1).getAsInt();
            JsonArray station = a.has("station") ? a.getAsJsonArray("station") : null;
            int s0 = station == null ? -1 : station.get(0).getAsInt(), s1 = station == null ? -1 : station.get(1).getAsInt();
            float top = 0;
            for (float[] p : pts) top = Math.max(top, p[1]);
            double[] speed = new double[pts.length];
            for (int i = 0; i < pts.length; i++) {
                if (i >= l0 && i <= l1 + 1) speed[i] = 2.2; // chain lift
                else if (i >= s0 && i <= s1) speed[i] = 1.6; // through the station
                else speed[i] = 3.0 + 1.6 * Math.sqrt(Math.max(0, top - pts[i][1]));
            }
            return new Track[]{new Track(pts, speed)};
        });
        Track t = tracks[0];
        int trains = part.trains != null ? part.trains : 2, cars = part.cars != null ? part.cars : 3;
        double loopTime = t.totalTime + Track.dist(t.pts[t.pts.length - 1], t.pts[0]) / 3.0;
        for (int tr = 0; tr < trains; tr++) {
            double head = t.lengthAtTime(phase + loopTime * tr / trains) + gapLen * cars;
            for (int cIdx = 0; cIdx < cars; cIdx++) {
                double s = head - cIdx * gapLen;
                float[] here = t.at(s, true), ahead = t.at(s + 0.5, true), behind = t.at(s - 0.5, true);
                m.pushPose();
                orient(m, here, ahead, behind);
                model(carModel, m, vcp, light, overlay, 1, 1, 1);
                int seat = tr * cars + cIdx;
                if (be.occupancy() > (seat + 0.5) / (trains * cars)) {
                    m.translate(0.06, riderY, 0.15);
                    m.scale(0.9f, 0.9f, 0.9f);
                    model(RIDERS, m, vcp, light, overlay, 1, 1, 1);
                }
                m.popPose();
            }
        }
    }

    // ---------------------------------------------------------------- Ferris wheel

    private static final BlockState[] FROG = {Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState(), Blocks.VERDANT_FROGLIGHT.defaultBlockState(),
            Blocks.OCHRE_FROGLIGHT.defaultBlockState()};

    private void wheel(ParkCoreBlockEntity be, ParkDesign d, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        float radius = a.radius != null ? a.radius : 11f;
        int gondolas = a.gondolas != null ? a.gondolas : 12;
        double period = 40.0;
        float angle = (float) (phase / period * 360 % 360);
        int chase = (int) Math.floor(phase * 3);
        int[] mv = d.moving;
        m.pushPose();
        m.translate(p[0], p[1], 0);
        m.mulPose(Axis.ZP.rotationDegrees(angle));
        for (int i = 0; i + 3 < mv.length; i += 4) {
            BlockState s = mv[i + 3] < d.palette.length ? d.palette[mv[i + 3]] : Blocks.AIR.defaultBlockState();
            if (s.isAir()) continue;
            if (be.lights() > 0 && s.getBlock() == Blocks.PEARLESCENT_FROGLIGHT || be.lights() > 0 && s.getBlock() == Blocks.VERDANT_FROGLIGHT
                    || be.lights() > 0 && s.getBlock() == Blocks.OCHRE_FROGLIGHT)
                s = FROG[Math.floorMod(i / 4 + chase, 3)];
            m.pushPose();
            m.translate(mv[i] - p[0], mv[i + 1] - p[1], mv[i + 2]);
            block(s, m, vcp, light, overlay);
            m.popPose();
        }
        m.popPose();
        double rad = Math.toRadians(angle);
        for (int g = 0; g < gondolas; g++) {
            double ga = rad + Math.PI * 2 * g / gondolas;
            float gx = (float) (p[0] + Math.cos(ga) * radius), gy = (float) (p[1] + Math.sin(ga) * radius);
            float sway = Mth.sin((float) (phase * 1.7 + g)) * 3f * (float) be.clientSpeed;
            m.pushPose();
            m.translate(gx, gy, p[2]);
            m.mulPose(Axis.ZP.rotationDegrees(sway));
            m.translate(-0.5, -2, -0.5);
            model(GONDOLAS[g % GONDOLAS.length], m, vcp, light, overlay, 1, 1, 1);
            if (be.occupancy() > (g + 0.5) / gondolas) {
                m.translate(0.1, 0.3, 0.1);
                m.scale(0.8f, 0.8f, 0.8f);
                model(RIDERS, m, vcp, light, overlay, 1, 1, 1);
            }
            m.popPose();
        }
    }

    // ---------------------------------------------------------------- carousel

    private static final BlockState ROD = Blocks.END_ROD.defaultBlockState();

    private void carousel(ParkCoreBlockEntity be, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        float[] ringRadius = java.util.Objects.requireNonNull(a.ringRadius, "rings");
        double period = 18.0;
        double base = phase / period * Math.PI * 2;
        int seat = 0, seats = 0;
        for (int r = 0; r < ringRadius.length; r++) seats += a.ringCount[r];
        for (int r = 0; r < ringRadius.length; r++) {
            float radius = ringRadius[r];
            int count = a.ringCount[r], poleTop = a.ringPoleTop[r];
            for (int j = 0; j < count; j++, seat++) {
                double ang = base + Math.PI * 2 * j / count + r * 0.4;
                float x = (float) (p[0] + Math.cos(ang) * radius), z = (float) (p[2] + Math.sin(ang) * radius);
                float bob = Mth.sin((float) (phase * 2.2 + j * 1.3 + r)) * 0.35f * (float) Math.min(1, be.clientSpeed * 2);
                for (int y = 2; y < poleTop; y++) { // glowing pole
                    m.pushPose();
                    m.translate(x - 0.5, y, z - 0.5);
                    block(ROD, m, vcp, light, overlay);
                    m.popPose();
                }
                m.pushPose();
                m.translate(x, 3.0 + bob, z);
                m.mulPose(Axis.YP.rotationDegrees((float) -Math.toDegrees(ang)));
                m.translate(-0.5, 0, -0.5);
                float[] c = holo(phase * 0.25 + j / (double) count + r * 0.5);
                model(MOUNT, m, vcp, light, overlay, c[0], c[1], c[2]);
                if (be.occupancy() > (seat + 0.5) / seats) {
                    m.translate(0.1, 0.62, 0.1);
                    m.scale(0.8f, 0.8f, 0.8f);
                    model(RIDERS, m, vcp, light, overlay, 1, 1, 1);
                }
                m.popPose();
            }
        }
    }

    // ---------------------------------------------------------------- stands

    private static final Map<String, ItemStack> ITEM_CACHE = new java.util.HashMap<>();

    private void stand(ParkKind kind, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        ItemStack st;
        if (a.item != null) { // C7 part 2: the design names the spinning item ("booster" = a booster box)
            String item = a.item;
            st = ITEM_CACHE.computeIfAbsent(item, i -> i.equals("booster") ? dev.tcgshop.shop.BoosterBox.of("mew151")
                    : new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(ResourceLocation.parse(i))));
        } else st = kind == ParkKind.SOUVENIR ? dev.tcgshop.shop.BoosterBox.of("mew151") : new ItemStack(Items.CAKE);
        float sc = a.scale != null ? a.scale : 1.8f;
        m.pushPose();
        m.translate(p[0], p[1] + Mth.sin((float) (System.nanoTime() / 1e9 * 1.5)) * 0.1f, p[2]);
        m.mulPose(Axis.YP.rotationDegrees((float) ((System.nanoTime() / 1e9 * 45) % 360)));
        m.scale(sc, sc, sc);
        var lvl = Minecraft.getInstance().level;
        Minecraft.getInstance().getItemRenderer().renderStatic(st, ItemDisplayContext.FIXED, FULL, overlay, m, vcp, lvl, 0);
        m.popPose();
    }

    // ---------------------------------------------------------------- C7 part 2

    /** Drop tower: four seat benches around the tower ride up, hold at the top, drop and bounce (parked at the bottom when stopped). */
    private void drop(ParkCoreBlockEntity be, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        float bottom = a.bottom, top = a.top, radius = a.radius;
        double period = a.period != null ? a.period : 14.0;
        double u = phase / period;
        u -= Math.floor(u);
        double y, yaw = 0, shake = 0;
        if (u < 0.2) y = bottom;
        else if (u < 0.55) {
            double t = (u - 0.2) / 0.35;
            y = bottom + (top - bottom) * t * t * (3 - 2 * t);
            yaw = t * 90;
        } else if (u < 0.68) {
            y = top;
            yaw = 90;
            shake = Math.sin(phase * 40) * 0.03;
        } else if (u < 0.76) {
            double t = (u - 0.68) / 0.08;
            y = top - (top - bottom) * t * t;
            yaw = 90;
        } else if (u < 0.86) {
            double t = (u - 0.76) / 0.1;
            y = bottom + Math.abs(Math.sin(t * Math.PI * 2)) * 1.2 * (1 - t);
            yaw = 90;
        } else {
            y = bottom;
            yaw = 90 * (1 - (u - 0.86) / 0.14);
        }
        if (be.clientSpeed < 0.05) { y = bottom; yaw = 0; }
        for (int side = 0; side < 4; side++) {
            m.pushPose();
            m.translate(p[0] + shake, y, p[2]);
            m.mulPose(Axis.YP.rotationDegrees((float) (side * 90 + yaw)));
            m.translate(-0.5, 0, radius - 0.5);
            model(DROP_SEAT, m, vcp, light, overlay, 1, 1, 1);
            if (be.occupancy() > (side + 0.5) / 4) {
                m.translate(0.05, 0.08, 0.2);
                m.scale(0.9f, 0.9f, 0.9f);
                model(RIDERS, m, vcp, light, overlay, 1, 1, 1);
            }
            m.popPose();
        }
    }

    private static ResourceLocation partModel(Part a, ResourceLocation def) {
        if (a.model == null) return def;
        return switch (a.model) {
            case "ghost" -> GHOST;
            case "shard" -> SHARD;
            case "token" -> TOKEN;
            case "card" -> GATE_CARD;
            case "mount" -> MOUNT;
            default -> def;
        };
    }

    /** Models circling a pivot (ghost cards, prism shards...), bobbing; they slow down and stop with the ride (decorations always move). */
    private void orbit(ParkCoreBlockEntity be, Part a, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        float[] p = a.pivot;
        float radius = a.radius, scale = a.scale != null ? a.scale : 1f;
        int count = a.count != null ? a.count : 4;
        double speed = a.speed != null ? a.speed : 0.5;
        double t = a.always ? System.nanoTime() / 1e9 : phase;
        ResourceLocation mdl = partModel(a, GHOST);
        boolean holo = a.holo;
        for (int j = 0; j < count; j++) {
            double ang = t * speed + Math.PI * 2 * j / count;
            float bob = Mth.sin((float) (t * 1.7 + j * 2.1)) * 0.4f;
            m.pushPose();
            m.translate(p[0] + Math.cos(ang) * radius, p[1] + bob, p[2] + Math.sin(ang) * radius);
            m.mulPose(Axis.YP.rotationDegrees((float) (-Math.toDegrees(ang))));
            m.scale(scale, scale, scale);
            m.translate(-0.5, 0, -0.5);
            float[] c = holo ? holo(t * 0.2 + j / (double) count) : PALE;
            model(mdl, m, vcp, holo ? FULL : light, overlay, c[0], c[1], c[2]);
            m.popPose();
        }
    }

    /** A model spinning on its own axis at a pivot (always moving: decorations). */
    private void spin(Part a, double phase, PoseStack m, MultiBufferSource vcp, int overlay) {
        float[] p = a.pivot;
        float scale = a.scale != null ? a.scale : 1f;
        double t = System.nanoTime() / 1e9, speed = a.speed != null ? a.speed : 40;
        m.pushPose();
        m.translate(p[0], p[1] + Mth.sin((float) t * 1.2f) * 0.12f, p[2]);
        m.mulPose(Axis.YP.rotationDegrees((float) (t * speed % 360)));
        m.scale(scale, scale, scale);
        m.translate(-0.5, 0, -0.5);
        float[] c = holo(t * 0.12);
        model(partModel(a, GATE_CARD), m, vcp, FULL, overlay, c[0], c[1], c[2]);
        m.popPose();
    }

    /** The design's moving blocks drawn in place; froglights chase through three colours while it runs (marquees). */
    private void lights(ParkCoreBlockEntity be, ParkDesign d, double phase, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        int chase = (int) Math.floor(phase * 4);
        int[] mv = d.moving;
        for (int i = 0; i + 3 < mv.length; i += 4) {
            BlockState s = mv[i + 3] < d.palette.length ? d.palette[mv[i + 3]] : Blocks.AIR.defaultBlockState();
            if (s.isAir()) continue;
            boolean frog = s.getBlock() == Blocks.PEARLESCENT_FROGLIGHT || s.getBlock() == Blocks.VERDANT_FROGLIGHT || s.getBlock() == Blocks.OCHRE_FROGLIGHT;
            if (frog && be.clientSpeed > 0.05) s = FROG[Math.floorMod(i / 4 + chase, 3)];
            m.pushPose();
            m.translate(mv[i], mv[i + 1], mv[i + 2]);
            block(s, m, vcp, light, overlay);
            m.popPose();
        }
    }

    /** At most one particle burst every 60 ms per booth. */
    private static boolean fxReady(ParkCoreBlockEntity be) {
        long now = System.nanoTime();
        if (now - be.clientFx < 60_000_000L) return false;
        be.clientFx = now;
        return true;
    }

    /** Fountain jets: water particles shoot up from each jet point. */
    private void jets(ParkCoreBlockEntity be, ParkDesign d, Direction facing, Part a) {
        var lvl = Minecraft.getInstance().level;
        if (lvl == null || !fxReady(be) || Minecraft.getInstance().isPaused()) return;
        for (double[] q : java.util.Objects.requireNonNull(a.points, "points")) {
            net.minecraft.world.phys.Vec3 w = d.world(be.getBlockPos(), facing, q[0], q[1], q[2]);
            double up = q[3];
            lvl.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, w.x, w.y, w.z, 0, 0, 0);
            lvl.addParticle(net.minecraft.core.particles.ParticleTypes.FALLING_WATER, w.x + (lvl.random.nextDouble() - 0.5) * 0.6, w.y + up * 4,
                    w.z + (lvl.random.nextDouble() - 0.5) * 0.6, 0, 0, 0);
            lvl.addParticle(net.minecraft.core.particles.ParticleTypes.BUBBLE_POP, w.x, w.y + lvl.random.nextDouble() * up * 3, w.z, 0, up * 0.3, 0);
        }
    }

    /** Log flume: splash particles where the boats hit the pool. */
    private void splash(ParkCoreBlockEntity be, ParkDesign d, Direction facing, Part a) {
        if (a.splashAt == null || be.clientSpeed < 0.3 || !be.running()) return;
        var lvl = Minecraft.getInstance().level;
        if (lvl == null || !fxReady(be) || Minecraft.getInstance().isPaused()) return;
        float[] s = a.splashAt;
        net.minecraft.world.phys.Vec3 w = d.world(be.getBlockPos(), facing, s[0], s[1], s[2]);
        for (int i = 0; i < 3; i++)
            lvl.addParticle(net.minecraft.core.particles.ParticleTypes.SPLASH, w.x + (lvl.random.nextDouble() - 0.5) * 2, w.y + 0.2, w.z + (lvl.random.nextDouble() - 0.5) * 2, 0, 0.2, 0);
    }

    /** Lighthouse: a light beam sweeping around (always on at night, slow during the day). */
    private void beam(ParkCoreBlockEntity be, Part a, double phase, PoseStack m, MultiBufferSource vcp, int overlay) {
        float[] p = a.pivot;
        double t = System.nanoTime() / 1e9;
        float len = a.length != null ? a.length : 6f;
        for (int k = 0; k < 2; k++) {
            m.pushPose();
            m.translate(p[0], p[1], p[2]);
            m.mulPose(Axis.YP.rotationDegrees((float) ((t * 36 + k * 180) % 360)));
            m.scale(1, 1, len);
            m.translate(-0.5, -0.5, 0);
            model(BEAM, m, vcp, FULL, overlay, 1, 0.96f, 0.78f);
            m.popPose();
        }
    }

    /** Clock tower: hour and minute hands on every face follow the level's time of day (06:00 = day time 0). */
    private void clock(ParkCoreBlockEntity be, Part a, PoseStack m, MultiBufferSource vcp, int light, int overlay) {
        long time = be.getLevel() == null ? 0 : be.getLevel().getDayTime() % 24000;
        double hours = (time / 1000.0 + 6) % 12;
        float hourAng = (float) (hours * 30), minAng = (float) ((time % 1000) / 1000.0 * 360);
        float sc = a.scale != null ? a.scale : 1f;
        for (float[] q : java.util.Objects.requireNonNull(a.faces, "faces")) {
            for (int h = 0; h < 2; h++) {
                m.pushPose();
                m.translate(q[0], q[1], q[2]);
                m.mulPose(Axis.YP.rotationDegrees(q[3]));
                m.mulPose(Axis.ZP.rotationDegrees(h == 0 ? hourAng : minAng)); // clockwise as seen from the front of the face
                m.scale(sc, sc, sc);
                m.translate(-0.5, -0.5, -0.5);
                model(h == 0 ? HAND_H : HAND_M, m, vcp, FULL, overlay, 1, 1, 1);
                m.popPose();
            }
        }
    }
}
