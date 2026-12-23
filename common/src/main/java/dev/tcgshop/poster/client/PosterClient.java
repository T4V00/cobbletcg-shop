package dev.tcgshop.poster.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.compat.client.CobblemonModelRender;
import dev.tcgshop.poster.PosterBlockEntity;
import dev.tcgshop.poster.PosterBlocks;
import dev.tcgshop.poster.PosterPayloads;
import dev.tcgshop.shop.TcgBlocks;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 2.0.0 (Phase 6) client init of the posters: the block entity renderer, the {@code poster_open} receiver (editor, or a
 * silent swap of an upgraded pre-2.0 poster), the per-tick portrait bakes and PNG uploads, the live-model budget per
 * frame, and cleanup on disconnect.
 */
public final class PosterClient {
    private PosterClient() {}

    private static int ticks;
    private static boolean hadSpecies, shaders;
    private static MethodHandle irisInUse;
    private static boolean irisLooked;

    public static void init() {
        ClientPlatform.INSTANCE.blockEntityRenderer(PosterBlocks.BE, PosterRenderer::new);
        ClientPlatform.INSTANCE.receive(PosterPayloads.Open.ID, p -> Minecraft.getInstance().execute(() -> onOpen(p.data())));
        ClientEvents.TICK_END.register(PosterClient::tick);
        ClientEvents.WORLD_AFTER_ENTITIES.register(w -> PosterRenderer.liveBudget = PosterRenderer.LIVE_PER_FRAME);
        ClientEvents.JOIN.register(mc -> {
            CobblemonModelRender.invalidate();
            hadSpecies = false;
            PosterRenderer.epoch++;
        });
        ClientEvents.DISCONNECT.register(mc -> {
            PosterAtlas.clear();
            PosterImages.clear();
            PosterRenderer.clearCaches();
            CobblemonModelRender.invalidate();
            hadSpecies = false;
        });
    }

    private static void tick(Minecraft mc) {
        if (mc.level == null) return;
        PosterImages.tick(mc);
        PosterAtlas.tick(mc);
        if (++ticks % 100 == 0) {
            shaders = checkShaders();
            // Cobblemon syncs its species after joining: rebuild the poster keys once they arrive
            if (!hadSpecies && CobblemonModelRender.available() && !CobblemonModelRender.species().isEmpty()) {
                hadSpecies = true;
                PosterRenderer.epoch++;
            }
        }
    }

    /** Is an Iris / Oculus shader pack active? (live models are then never drawn in the world) */
    static boolean shaderPack() {
        return shaders;
    }

    private static boolean checkShaders() {
        if (!irisLooked) {
            irisLooked = true;
            try {
                Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                Object inst = api.getMethod("getInstance").invoke(null);
                irisInUse = MethodHandles.publicLookup().findVirtual(api, "isShaderPackInUse", MethodType.methodType(boolean.class)).bindTo(inst);
            } catch (Throwable ignored) {
                irisInUse = null;
            }
        }
        if (irisInUse == null) return false;
        try {
            return (boolean) irisInUse.invokeExact();
        } catch (Throwable e) {
            irisInUse = null;
            return false;
        }
    }

    private static void onOpen(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        BlockPos pos = BlockPos.of(d.getLong("pos"));
        BlockState st = mc.level.getBlockState(pos);
        if (!st.is(TcgBlocks.POSTER)) return;
        PosterBlockEntity be;
        if (mc.level.getBlockEntity(pos) instanceof PosterBlockEntity p) be = p;
        else { // an upgraded pre-2.0 poster: the client still has the old block entity
            mc.level.removeBlockEntity(pos);
            be = new PosterBlockEntity(pos, st);
            mc.level.setBlockEntity(be);
        }
        be.data.load(d.getCompound("d"));
        be.renderVersion++;
        if (!d.getBoolean("refresh")) {
            PosterImages.refresh();
            mc.setScreen(new PosterScreen(pos, be.data.copy()));
        }
    }
}
