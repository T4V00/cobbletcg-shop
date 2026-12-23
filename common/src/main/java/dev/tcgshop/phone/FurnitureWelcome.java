package dev.tcgshop.phone;

import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.entity.FurnitureSellerEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.4.0: the Furniture Seller comes once by himself shortly after a player opens their first shop, because the first displays
 * and the cash register are sold by nobody else. Free, once per player, and it does not use up the daily phone call.
 * Kept in PhoneState (Entry.furnWelcome): 0 = never, above 0 = ticks left, -1 = done. Counts only while online.
 */
public final class FurnitureWelcome {
    private FurnitureWelcome() {}

    static final int DELAY = 800, RETRY = 400, STEP = 20;

    public static void register() {
        ServerEvents.TICK_END.register(FurnitureWelcome::tick);
    }

    /** ShopCoreBlock.createZoneFor: a shop was just created. */
    public static void onShopCreated(ServerPlayer p) {
        PhoneState.Entry e = PhoneState.get(p.getServer()).getOrCreate(p.getUUID());
        int next = start(e.furnWelcome, dev.tcgshop.onboarding.Onboarding.ownedShops(p));
        if (next == e.furnWelcome) return;
        e.furnWelcome = next;
        PhoneState.get(p.getServer()).setDirty();
    }

    /** Pure: only the first shop of a player who never had the visit starts it. */
    static int start(int state, int shops) {
        return state == 0 && shops <= 1 ? DELAY : state;
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % STEP != 0) return;
        PhoneState st = PhoneState.get(s);
        for (ServerPlayer p : s.getPlayerList().getPlayers()) {
            PhoneState.Entry e = st.find(p.getUUID());
            if (e == null || e.furnWelcome <= 0 || !p.isAlive() || p.isSpectator()) continue;
            e.furnWelcome = Math.max(0, e.furnWelcome - STEP);
            st.setDirty();
            if (e.furnWelcome > 0) continue;
            String why = FurnitureSellerEntity.spawnFor(p.serverLevel(), p); // its own chat line says he has arrived
            if (why != null && why.endsWith("no_room")) {
                e.furnWelcome = RETRY;
                continue;
            }
            e.furnWelcome = -1; // a seller already there counts too
            p.displayClientMessage(Component.translatable("tcgshop.furn.welcome").withStyle(ChatFormatting.GRAY), false);
        }
    }
}
