package dev.tcgshop.coins.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.coins.CoinPayloads;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;

/** 2.2.1: client side of the collector coins: the Coin Case screen and its "Use in duels" answer. */
public final class CoinsClient {
    private CoinsClient() {}

    private static boolean ready;

    /** TcgShopClient.init. */
    public static void init() {
        if (ready) return;
        ready = true;
        ClientPlatform.INSTANCE.receive(CoinPayloads.Open.ID, p -> Minecraft.getInstance().execute(() -> {
            Minecraft mc = Minecraft.getInstance();
            if (mc.screen instanceof CoinCaseScreen s) s.apply(p.data());
            else mc.setScreen(new CoinCaseScreen(p.data()));
        }));
    }

    static void equip(String id) {
        CompoundTag d = new CompoundTag();
        d.putString("a", "equip");
        d.putString("id", id);
        if (ClientPlatform.INSTANCE.canSend(CoinPayloads.Act.ID)) ClientPlatform.INSTANCE.send(new CoinPayloads.Act(d));
    }
}
