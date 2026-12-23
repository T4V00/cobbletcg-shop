package dev.tcgshop.client.binder;

/**
 * 2.0.0 (Phase 6, binder polish), client init (TcgShopClient.init): the binder's own CardZoom extensions. SOCIAL adds
 * its ShareZoomExt (order 300) from its own client init.
 */
public final class BinderUiClient {
    private static boolean done;

    private BinderUiClient() {}

    public static void init() {
        if (done) return;
        done = true;
        CardZoom.addExtension("tcgshop:friends_own", 100, new FriendsOwnExt());
        CardZoom.addExtension("tcgshop:price_history", 200, new PriceHistoryExt());
        dev.tcgshop.client.RealPriceClient.init(); // 2.1.1: real-world price (sealed tooltips + CardZoom extension, order 150)
    }
}
