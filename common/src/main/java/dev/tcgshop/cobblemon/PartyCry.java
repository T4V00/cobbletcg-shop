package dev.tcgshop.cobblemon;

import dev.tcgshop.collection.Titles;
import dev.tcgshop.compat.CobblemonParty;
import dev.tcgshop.compat.CobblemonSpawn;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.Holder;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): pulling a card of a species that is in your party plays that Pokémon's cry to you
 * (cobblemon:pokemon.&lt;species&gt;.cry, sent as a direct sound so nothing has to be registered). PullEvents listener;
 * one cry per pull at most, partyCryCooldownSeconds per player. Party species are also recorded as caught.
 */
public final class PartyCry {
    private PartyCry() {}

    private static final Map<UUID, Long> LAST = new HashMap<>();
    private static final Map<String, Holder<SoundEvent>> SOUNDS = new HashMap<>();

    static void onPull(ServerPlayer p, List<ItemStack> cards, List<Long> prices) {
        MonConfig c = MonConfig.INSTANCE;
        if (!c.partyCry || !CobblemonSpawn.available() || cards.isEmpty()) return;
        long now = p.getServer().getTickCount();
        Long last = LAST.get(p.getUUID());
        if (last != null && now - last < c.partyCryCooldownSeconds * 20L) return;
        Set<String> pulled = new HashSet<>();
        for (ItemStack st : cards) {
            String sp = Titles.speciesOf(st);
            if (sp != null) pulled.add(MonProgress.norm(sp));
        }
        if (pulled.isEmpty()) return;
        for (CobblemonParty.Mon m : CobblemonParty.list(p)) {
            String key = MonProgress.norm(m.species());
            if (!pulled.contains(key)) continue;
            LAST.put(p.getUUID(), now);
            cry(p, key);
            return;
        }
    }

    static void cry(ServerPlayer p, String species) {
        if (species.isEmpty()) return;
        Holder<SoundEvent> h = SOUNDS.get(species);
        if (h == null) {
            if (SOUNDS.size() > 2048) SOUNDS.clear();
            h = Holder.direct(SoundEvent.createVariableRangeEvent(ResourceLocation.fromNamespaceAndPath("cobblemon", "pokemon." + species + ".cry")));
            SOUNDS.put(species, h);
        }
        p.connection.send(new ClientboundSoundPacket(h, SoundSource.NEUTRAL, p.getX(), p.getY(), p.getZ(), 0.9f, 1.0f, p.getRandom().nextLong()));
    }

    static void forget(UUID p) { LAST.remove(p); }
}
