package dev.tcgshop.compat.client;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import dev.tcgshop.TcgShop;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * 2.0.0: draws an installed Cobblemon species model at runtime (posters, phone icons), by reflection on
 * {@code PokemonGuiUtilsKt#drawProfilePokemon(RenderablePokemon, ...)}. Nothing of Cobblemon is bundled or copied.
 * <p>
 * Two signatures exist (javap): 1.7.x {@code (rp, pose, rot, PoseType, PosableState, pt, scale, applyProfileTransform,
 * applyBaseScale, r, g, b, a, headYaw, headPitch)} and 1.8.x {@code (rp, pose, rot, PoseType, PosableState, pt, scale,
 * ProfileTransformType, applyBaseScale, r, g, b, a, headYaw, headPitch, light)}. Both are adapted once into one
 * {@link MethodHandle} {@code (Object rp, PoseStack, Quaternionf, Object state, float pt, float scale, int light)} called
 * with invokeExact (no boxing per frame). Any failure warns ONCE and turns the feature off for the session.
 * <p>
 * Render thread only. Transforms mirror Cobblemon's summary ModelWidget (66 px box, base scale 2, offset -10, model
 * scale 20, 13 degrees of pitch).
 */
public final class CobblemonModelRender {
    private CobblemonModelRender() {}

    private static final float BOX = 66f;
    private static boolean looked, ok, warned;
    private static MethodHandle draw;
    private static Method getByIdentifier, getImplemented, getIdentifier, getDex, getTranslatedName, getVariations, isImplemented;
    private static Object repository;
    private static java.lang.reflect.Constructor<?> renderableCtor, floatingCtor;

    /** Species path -> species object (cached; invalidated with {@link #invalidate()}). */
    private static final Map<String, Object> SPECIES = new HashMap<>();
    /** (species, aspects) -> renderable + its live animation state. */
    private static final Map<String, Map<Set<String>, Entry>> ENTRIES = new HashMap<>();
    private static List<String> speciesList = List.of();
    private static final Map<String, Boolean> HAS_MODEL = new HashMap<>();
    private static final Map<String, Component> NAMES = new HashMap<>();
    private static final Quaternionf ROT = new Quaternionf();
    private static final Quaternionf CAM = new Quaternionf();

    private record Entry(Object renderable, Object state) {}

    // ------------------------------------------------------------------ lookup

    private static boolean init() {
        if (looked) return ok;
        looked = true;
        try {
            Class<?> species = Class.forName("com.cobblemon.mod.common.api.pokemon.PokemonSpecies");
            Class<?> speciesCls = Class.forName("com.cobblemon.mod.common.pokemon.Species");
            Class<?> renderable = Class.forName("com.cobblemon.mod.common.pokemon.RenderablePokemon");
            Class<?> floating = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.FloatingState");
            Class<?> poseType = Class.forName("com.cobblemon.mod.common.entity.PoseType");
            Class<?> repo = Class.forName("com.cobblemon.mod.common.client.render.models.blockbench.repository.VaryingModelRepository");
            getByIdentifier = species.getMethod("getByIdentifier", ResourceLocation.class);
            getImplemented = species.getMethod("getImplemented");
            getIdentifier = speciesCls.getMethod("getResourceIdentifier");
            getDex = speciesCls.getMethod("getNationalPokedexNumber");
            getTranslatedName = speciesCls.getMethod("getTranslatedName");
            isImplemented = speciesCls.getMethod("getImplemented");
            repository = repo.getField("INSTANCE").get(null);
            getVariations = repo.getMethod("getVariations");
            renderableCtor = renderable.getConstructor(speciesCls, Set.class, net.minecraft.world.item.ItemStack.class);
            floatingCtor = floating.getConstructor();
            Object profile = poseType.getField("PROFILE").get(null);
            Class<?> utils = Class.forName("com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt");
            Method m = null;
            for (Method c : utils.getMethods())
                if (c.getName().equals("drawProfilePokemon") && c.getParameterCount() >= 15 && c.getParameterTypes()[0] == renderable) m = c;
            if (m == null) throw new NoSuchMethodException("drawProfilePokemon(RenderablePokemon, ...)");
            MethodHandle h = MethodHandles.publicLookup().unreflect(m);
            h = MethodHandles.insertArguments(h, 3, profile); // (rp, pose, rot, state, pt, scale, ...)
            Class<?>[] p = m.getParameterTypes();
            if (p.length == 15 && p[7] == boolean.class) { // 1.7.x
                h = MethodHandles.insertArguments(h, 6, true, false, 1f, 1f, 1f, 1f, 0f, 0f);
                h = MethodHandles.dropArguments(h, 6, int.class);
            } else if (p.length == 16 && p[7].isEnum() && p[15] == int.class) { // 1.8.x
                Object transform = p[7].getField("PROFILE").get(null);
                h = MethodHandles.insertArguments(h, 6, transform, false, 1f, 1f, 1f, 1f, 0f, 0f);
            } else throw new NoSuchMethodException("unknown drawProfilePokemon signature " + m);
            draw = h.asType(MethodType.methodType(void.class, Object.class, PoseStack.class, Quaternionf.class, Object.class, float.class, float.class, int.class));
            ok = true;
        } catch (Throwable e) {
            fail("lookup", e);
        }
        return ok;
    }

    private static void fail(String what, Throwable e) {
        ok = false;
        looked = true;
        if (!warned) {
            warned = true;
            TcgShop.LOGGER.warn("[posters] Cobblemon model drawing unavailable ({}: {}); silhouettes are used instead", what, e.toString());
        }
    }

    /** Can species models be drawn at all (Cobblemon present and the API found)? */
    public static boolean available() {
        return init();
    }

    /** Forget cached species (new world / server: Cobblemon re-syncs its species). */
    public static void invalidate() {
        SPECIES.clear();
        ENTRIES.clear();
        HAS_MODEL.clear();
        NAMES.clear();
        speciesList = List.of();
    }

    @Nullable
    private static Object species(String id) {
        if (!init() || id == null || id.isEmpty()) return null;
        Object s = SPECIES.get(id);
        if (s != null || SPECIES.containsKey(id)) return s;
        try {
            ResourceLocation rl = id.indexOf(':') >= 0 ? ResourceLocation.tryParse(id) : ResourceLocation.tryParse("cobblemon:" + id);
            s = rl == null ? null : getByIdentifier.invoke(null, rl);
        } catch (Throwable e) {
            fail("species", e);
            s = null;
        }
        if (s != null || !speciesList.isEmpty()) SPECIES.put(id, s); // before the species sync, do not cache misses
        return s;
    }

    /** Is the species implemented AND does it have a model in the installed Cobblemon? */
    public static boolean hasModel(String species) {
        Boolean b = HAS_MODEL.get(species);
        if (b != null) return b;
        Object s = species(species);
        boolean r = false;
        if (s != null) {
            try {
                Object rl = getIdentifier.invoke(s);
                Object vars = getVariations.invoke(repository);
                r = vars instanceof Map<?, ?> map && map.containsKey(rl) && implemented(s);
            } catch (Throwable e) {
                fail("hasModel", e);
            }
            HAS_MODEL.put(species, r);
        }
        return r;
    }

    private static boolean implemented(Object s) {
        try {
            return (boolean) isImplemented.invoke(s);
        } catch (Throwable e) {
            return true;
        }
    }

    /** Implemented species ids (lowercase path, e.g. "pikachu"), in National Dex order. Cached once non-empty. */
    public static List<String> species() {
        if (!speciesList.isEmpty() || !init()) return speciesList;
        try {
            Collection<?> all = (Collection<?>) getImplemented.invoke(null);
            List<Object> sorted = new ArrayList<>(all);
            sorted.sort(Comparator.comparingInt(CobblemonModelRender::dexOf));
            List<String> out = new ArrayList<>(sorted.size());
            for (Object s : sorted) {
                ResourceLocation rl = (ResourceLocation) getIdentifier.invoke(s);
                out.add(rl.getPath());
                SPECIES.put(rl.getPath(), s);
            }
            speciesList = Collections.unmodifiableList(out);
        } catch (Throwable e) {
            fail("species list", e);
        }
        return speciesList;
    }

    private static int dexOf(Object s) {
        try {
            return (int) getDex.invoke(s);
        } catch (Throwable e) {
            return 9999;
        }
    }

    /** National Dex number, 0 when unknown. */
    public static int dex(String species) {
        Object s = species(species);
        return s == null ? 0 : dexOf(s);
    }

    /** Translated species name (fallback: the id). */
    public static Component name(String species) {
        Component c = NAMES.get(species);
        if (c != null) return c;
        Object s = species(species);
        try {
            c = s == null ? null : (Component) getTranslatedName.invoke(s);
        } catch (Throwable e) {
            c = null;
        }
        if (c == null) {
            String p = species == null ? "?" : species.substring(species.indexOf(':') + 1);
            c = Component.literal(p.isEmpty() ? "?" : Character.toUpperCase(p.charAt(0)) + p.substring(1));
        }
        NAMES.put(species, c);
        return c;
    }

    @Nullable
    private static Entry entry(String species, Set<String> aspects, boolean fresh) {
        Object s = species(species);
        if (s == null) return null;
        try {
            if (fresh) return new Entry(renderableCtor.newInstance(s, aspects, net.minecraft.world.item.ItemStack.EMPTY), floatingCtor.newInstance());
            Map<Set<String>, Entry> m = ENTRIES.computeIfAbsent(species, k -> new HashMap<>());
            Entry e = m.get(aspects);
            if (e == null) {
                if (m.size() > 8) m.clear();
                e = new Entry(renderableCtor.newInstance(s, Set.copyOf(aspects), net.minecraft.world.item.ItemStack.EMPTY), floatingCtor.newInstance());
                m.put(Set.copyOf(aspects), e);
            }
            return e;
        } catch (Throwable e) {
            fail("renderable", e);
            return null;
        }
    }

    // ------------------------------------------------------------------ drawing

    /** GUI: the species centred in the {@code size} x {@code size} box at (x, y), scissored to it. False = not drawn. */
    public static boolean drawGui(GuiGraphics g, String species, Set<String> aspects, int x, int y, int size, float yawDeg) {
        if (!hasModel(species)) return false;
        g.enableScissor(x, y, x + size, y + size);
        try {
            return drawBox(g, species, aspects, x, y, size, yawDeg, false);
        } finally {
            g.disableScissor();
        }
    }

    /**
     * GUI draw without scissor (offscreen bakes, where the target is the box). {@code fresh}: a new animation state
     * (deterministic pose for bakes and the bake test).
     */
    public static boolean drawBox(GuiGraphics g, String species, Set<String> aspects, int x, int y, int size, float yawDeg, boolean fresh) {
        if (!hasModel(species)) return false;
        Entry e = entry(species, aspects, fresh);
        if (e == null) return false;
        g.flush(); // what the GUI batched so far goes under the model (Cobblemon flushes its own buffers)
        PoseStack m = g.pose();
        m.pushPose();
        try {
            float k = size / BOX;
            m.translate(x + size / 2f, y - 10f * k, 100f);
            m.scale(2f * k, 2f * k, 2f * k);
            ROT.rotationXYZ((float) Math.toRadians(13f), (float) Math.toRadians(yawDeg), 0f);
            draw.invokeExact(e.renderable(), m, ROT, e.state(), 0f, 20f, 15);
            return true;
        } catch (Throwable ex) {
            fail("drawGui", ex);
            return false;
        } finally {
            m.popPose();
        }
    }

    /**
     * World (block entity renderer): the species centred on the pose's origin, facing -Z, in a box {@code scale} blocks
     * tall. Cobblemon draws through its own immediate buffers (flushed inside), so {@code buffers} is only flushed
     * first; the level's lighting and the camera orientation are restored afterwards. False = not drawn.
     */
    public static boolean drawWorld(PoseStack pose, MultiBufferSource buffers, String species, Set<String> aspects, float scale, float yawDeg,
                                    float partialTicks, int light) {
        if (!hasModel(species)) return false;
        Entry e = entry(species, aspects, false);
        if (e == null) return false;
        Minecraft mc = Minecraft.getInstance();
        if (buffers instanceof MultiBufferSource.BufferSource bs) bs.endBatch();
        var dispatcher = mc.getEntityRenderDispatcher();
        Quaternionf cam = dispatcher.cameraOrientation();
        if (cam != null) CAM.set(cam);
        pose.pushPose();
        try {
            // GUI space (x right, y down, +z towards the viewer) -> block space seen from -Z (right = -x, up = +y,
            // towards the viewer = -z): a point reflection, so the picture (and face culling on screen) match the GUI
            float k = scale / BOX;
            pose.scale(-k, -k, -k);
            pose.translate(0f, -BOX / 2f - 10f, 0f);
            pose.scale(2f, 2f, 2f);
            ROT.rotationXYZ((float) Math.toRadians(13f), (float) Math.toRadians(yawDeg), 0f);
            draw.invokeExact(e.renderable(), pose, ROT, e.state(), partialTicks, 20f, LightTexture.block(light));
            return true;
        } catch (Throwable ex) {
            fail("drawWorld", ex);
            return false;
        } finally {
            pose.popPose();
            if (cam != null) dispatcher.overrideCameraOrientation(CAM);
            if (mc.level != null && mc.level.effects().constantAmbientLight()) Lighting.setupNetherLevel();
            else Lighting.setupLevel();
        }
    }
}
