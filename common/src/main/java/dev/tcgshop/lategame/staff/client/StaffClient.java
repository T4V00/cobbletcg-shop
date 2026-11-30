package dev.tcgshop.lategame.staff.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.entity.TcgEntities;

/**
 * 1.3 (C4b) client registrations of the late-game staff (called from ShopClient): the general manager / card expert NPC
 * (the mod's NPC renderer with the generated "manager" and "card_expert" skins) and the delivery drone.
 */
public final class StaffClient {
    private StaffClient() {}

    public static void init() {
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.LATE_STAFF, dev.tcgshop.client.render.TcgNpcRenderer::new);
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.DRONE, DroneRenderer::new);
    }
}
