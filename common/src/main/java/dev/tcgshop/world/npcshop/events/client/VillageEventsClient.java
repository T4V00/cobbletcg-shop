package dev.tcgshop.world.npcshop.events.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.world.npcshop.events.VillageEventPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/** 2.2.0: client side of the village shop events: the event card (VillageEventScreen) and its answers. */
public final class VillageEventsClient {
    private VillageEventsClient() {}

    private static boolean ready;

    /** TcgShopClient.init. */
    public static void init() {
        if (ready) return;
        ready = true;
        ClientPlatform.INSTANCE.receive(VillageEventPayloads.Open.ID, p -> Minecraft.getInstance().execute(() ->
                Minecraft.getInstance().setScreen(new VillageEventScreen(p.data()))));
    }

    /** Sends a card answer ("register", "play", "retry", "cashout", "shop") for that keeper. */
    static void act(String a, int keeper) {
        CompoundTag d = new CompoundTag();
        d.putString("a", a);
        d.putInt("k", keeper);
        if (ClientPlatform.INSTANCE.canSend(VillageEventPayloads.Act.ID)) ClientPlatform.INSTANCE.send(new VillageEventPayloads.Act(d));
    }
}
