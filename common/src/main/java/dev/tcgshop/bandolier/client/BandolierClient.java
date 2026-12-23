package dev.tcgshop.bandolier.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.bandolier.BandolierPayloads;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import org.lwjgl.glfw.GLFW;

import java.util.function.Consumer;

/**
 * 2.3.0: client side of the Ball Bandolier: the "Open Ball Bandolier" key (default U; B is Sophisticated Backpacks in
 * Cobbleverse) and the screen. The key asks the server, which opens the bandolier in a hand, the Accessories slot or the
 * inventory (or says there is none).
 */
public final class BandolierClient {
    private BandolierClient() {}

    public static final KeyMapping OPEN = ClientPlatform.INSTANCE.registerKey(new KeyMapping(
            "key.tcgshop.open_bandolier", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, "key.categories.tcgshop"));

    private static boolean ready;

    /** TcgShopClient.init. */
    public static void init() {
        if (ready) return;
        ready = true;
        ClientPlatform.INSTANCE.receive(BandolierPayloads.State.ID, p -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof BandolierScreen s) s.apply(p.data());
            else if (p.data().getBoolean("open")) mc.setScreen(new BandolierScreen(p.data()));
        }));
        ClientEvents.TICK_END.register(client -> {
            while (OPEN.consumeClick()) {
                if (client.screen == null && client.player != null) act("open", t -> {});
            }
        });
    }

    static void act(String action, Consumer<CompoundTag> fill) {
        if (!ClientPlatform.INSTANCE.canSend(BandolierPayloads.Act.ID)) return; // server without the add-on
        CompoundTag d = new CompoundTag();
        d.putString("a", action);
        fill.accept(d);
        ClientPlatform.INSTANCE.send(new BandolierPayloads.Act(d));
    }
}
