package dev.tcgshop.cobblemon.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.Platform;
import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.client.phone.home.AppDef;
import dev.tcgshop.client.phone.home.PhoneAppRegistry;
import dev.tcgshop.cobblemon.MonPayloads;
import dev.tcgshop.entity.TcgEntities;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): client side of the Cobblemon features: the mon_trader renderer, the phone app "helpers" (HelpersApp,
 * only listed with Cobblemon installed), the Helpers app sync (PhoneAppsClient k = "mon_helpers") and the trade screen
 * (MonPayloads.Open).
 */
public final class MonClient {
    private MonClient() {}

    public static final int COLOR = 0xFF3FA66B;

    /** Last Helpers app sync, or null until it arrives. */
    @Nullable public static CompoundTag helpers;

    public static void init() {
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.MON_TRADER, dev.tcgshop.client.render.TcgNpcRenderer::new);
        boolean cobblemon = Platform.INSTANCE.isModLoaded("cobblemon");
        PhoneAppRegistry.register(AppDef.builder("helpers", COLOR).glyph("helpers").visible(() -> cobblemon).panel(HelpersApp::new).build());
        ClientPlatform.INSTANCE.receive(MonPayloads.Open.ID, p -> Minecraft.getInstance().execute(() -> onOpen(p.data())));
    }

    /** PhoneAppsClient routes k = "mon_helpers" here. */
    public static void accept(CompoundTag d) {
        helpers = d;
    }

    public static void request() {
        CompoundTag d = new CompoundTag();
        d.putString("a", "mon_helpers");
        PhoneClient.send(d);
    }

    static void act(String a, CompoundTag extra) {
        CompoundTag d = extra == null ? new CompoundTag() : extra.copy();
        d.putString("a", a);
        PhoneClient.send(d);
    }

    private static void onOpen(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (d.getBoolean("done")) {
            if (mc.screen instanceof MonTradeScreen) mc.setScreen(null);
            return;
        }
        mc.setScreen(new MonTradeScreen(d));
    }
}
