package dev.tcgshop.phone;

import dev.tcgshop.shop.ShopServer;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

/**
 * 2.0.0: {@code phone_act {a:"open_phone"}}: a link elsewhere (a message, a binder button...) asks to open a phone app
 * (client PhoneScreen.openTo). The server opens the phone catalog exactly like using the phone item, only when the
 * player carries a TCG phone, at most twice a second per player.
 */
public final class PhoneOpen {
    private PhoneOpen() {}

    private static final Map<UUID, Long> LAST = new HashMap<>();

    static void handle(ServerPlayer p, CompoundTag d) {
        if (p.isSpectator() || !p.isAlive()) return;
        long now = p.server.getTickCount();
        Long last = LAST.get(p.getUUID());
        if (last != null && now - last >= 0 && now - last < 10) return;
        if (LAST.size() > 512) LAST.clear(); // tiny anti-spam map, never grows
        LAST.put(p.getUUID(), now);
        if (!PhoneUpgrades.hasPhone(p)) {
            p.displayClientMessage(Component.translatable("tcgshop.phonehome.need_phone"), true);
            return;
        }
        // the same as PhoneItem.use
        ShopServer.syncZones(p);
        dev.tcgshop.collection.CollectionService.sync(p);
        ShopServer.openStore(p, -1, ShopServer.phoneCatalog(), ShopServer.PHONE_FACTOR);
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.PLAYERS, 0.5f, 1.8f);
    }
}
