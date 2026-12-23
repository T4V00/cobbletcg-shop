package dev.tcgshop.client.phone.home;

import dev.masterball.api.platform.event.ClientEvents;

/**
 * 2.0.0: client init of the phone home 2.0 (called once from TcgShopClient, before the add-on apps register theirs):
 * registers the built-in apps in their pre-2.0 order and frees the baked Pokémon icons on disconnect. The home layout
 * (config/tcgshop-phone-client.json, "home") is read lazily by {@link PhoneClientConfig} once every app has registered.
 */
public final class PhoneHome {
    private PhoneHome() {}

    private static boolean done;

    public static void init() {
        if (done) return;
        done = true;
        BuiltinApps.register();
        ClientEvents.DISCONNECT.register(client -> client.execute(() -> {
            MonIconCache.clear();
            PhoneClientConfig.forgetLocks(); // 2.4.0
        }));
    }
}
