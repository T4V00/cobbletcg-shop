package dev.tcgshop.world.gym.client;

import dev.tcgshop.client.phone.PhoneClient;
import dev.tcgshop.compat.XaeroWaypoints;
import dev.tcgshop.world.gym.GymLeaders;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5b): client side of the TCG Gyms. Keeps the last Gyms app sync (PhonePayloads.Apps k = "gyms",
 * Gyms.sendPhone) and adds a Xaero's Minimap waypoint when the server says a gym was found (k = "gyms_wp"; silently
 * skipped without Xaero, see XaeroWaypoints).
 */
public final class GymsClient {
    private GymsClient() {}

    /** Last Gyms app sync, or null until it arrives. */
    @Nullable public static CompoundTag data;

    /** PhoneAppsClient routes k = "gyms" and k = "gyms_wp" here. */
    public static void accept(CompoundTag d) {
        if ("gyms_wp".equals(d.getString("k"))) {
            waypoint(d);
            return;
        }
        data = d;
    }

    public static void reset() {
        data = null;
    }

    public static void request() {
        CompoundTag d = new CompoundTag();
        d.putString("a", "gyms");
        PhoneClient.send(d);
    }

    private static void waypoint(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !mc.level.dimension().location().toString().equals(d.getString("dim"))) return;
        GymLeaders.Leader l = GymLeaders.byType(d.getString("type"));
        if (l == null) return;
        String name = Component.translatable(l.gymKey()).getString();
        XaeroWaypoints.add(d.getInt("x"), d.getInt("y"), d.getInt("z"), name, l.type().substring(0, 1).toUpperCase(java.util.Locale.ROOT), l.color());
    }
}
