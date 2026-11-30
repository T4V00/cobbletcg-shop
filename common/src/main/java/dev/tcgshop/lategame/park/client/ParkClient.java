package dev.tcgshop.lategame.park.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.lategame.park.ParkBlocks;
import dev.tcgshop.lategame.park.ParkStructureItem;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) client side of the theme park: registers the booth renderer (animated rides), the park NPCs' renderer, the
 * render types (booth glass and lamp cut out, sign pictograms and lamp glass full-bright) and the moving parts' models;
 * keeps the last Park app sync (PhonePayloads.Apps k = "park", ParkNet.send) and sends the app's actions.
 */
public final class ParkClient {
    private ParkClient() {}

    /** Last Park app sync, or null until it arrives. */
    @Nullable public static CompoundTag data;

    public static void init() {
        ClientPlatform.INSTANCE.blockEntityRenderer(ParkBlocks.CORE_BE, ParkCoreRenderer::new);
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.PARK_NPC, dev.tcgshop.client.render.TcgNpcRenderer::new);
        List<Block> cut = new ArrayList<>(List.of(ParkBlocks.coreBlocks()));
        cut.add(ParkBlocks.LAMP);
        Block[] arr = cut.toArray(new Block[0]);
        ClientPlatform.INSTANCE.blockRenderType(RenderType.cutout(), arr);
        ClientPlatform.INSTANCE.emissiveFaces(arr);
        ClientPlatform.INSTANCE.extraModels(ParkCoreRenderer.models());
    }

    public static void accept(CompoundTag d) {
        data = d;
        ParkStructureItem.clientCfg = d.contains("cfg") ? d.getCompound("cfg") : null;
    }

    public static void reset() {
        data = null;
        ParkStructureItem.clientCfg = null;
    }

    public static void request() {
        send("park", null);
    }

    /** Sends a Park app action ("park_*"; ParkNet.handle). */
    public static void send(String a, @Nullable Consumer<CompoundTag> fill) {
        CompoundTag d = new CompoundTag();
        if (fill != null) fill.accept(d);
        d.putString("a", a);
        PhoneClient.send(d);
    }
}
