package dev.tcgshop.cobblemon;

import dev.masterball.api.card.CardInfo;
import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.compat.CobblemonMonInfo;
import dev.tcgshop.compat.CobblemonSpawn;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.life.LifeMons;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhoneMessages;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.shop.PackLock;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): shop helper Pokémon (phone app "helpers"). A player assigns one of their party Pokémon to one of
 * their own shops (one helper per shop, helpersPerPlayer at most, a Pokémon helps one shop); it is shown at the shop
 * through LifeMons (prefix "helper:", an uncatchable look-alike; the real one stays in the party) and helps by type /
 * ability:
 * <ul>
 *   <li>Pickup ability: one random unlocked sealed pack per in-game day (helperPickupPacksPerDay per player);</li>
 *   <li>Psychic type: {@link #gradeRoll} (Grading.roll) rolls a grading result again with helperPsychicGradeChance and
 *   keeps the better one, for the owner's grading (matched by the owner's own RandomSource, no per-roll lookup);</li>
 *   <li>Fighting or Dark type: {@link #guardSpots} (CustomerEntity theft check) spots a thief the guard missed.</li>
 * </ul>
 * While the owner is online the helper is checked every minute: a Pokémon no longer in the party stops helping.
 */
public final class ShopHelpers {
    private ShopHelpers() {}

    /** Owners' RandomSources (ServerPlayer.getRandom) with a Psychic helper; identity semantics, weak keys. */
    private static final Map<RandomSource, Boolean> PSYCHIC = Collections.synchronizedMap(new WeakHashMap<>());
    private static volatile boolean anyPsychic;
    private static volatile List<ResourceLocation> sealedIds;
    private static boolean shownMons;

    // ------------------------------------------------------------------ phone

    /** PhoneApps.handle: every "a" starting with "mon_". */
    public static void handlePhone(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        switch (a) {
            case "mon_helpers" -> send(p);
            case "mon_assign" -> {
                if (d.hasUUID("zone") && d.hasUUID("mon")) assign(p, d.getUUID("zone"), d.getUUID("mon"));
                send(p);
            }
            case "mon_unassign" -> {
                if (d.hasUUID("zone")) unassign(p, d.getUUID("zone"));
                send(p);
            }
            default -> {}
        }
    }

    /** Helpers app sync (PhonePayloads.Apps k = "mon_helpers"). */
    public static void send(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        MinecraftServer s = p.getServer();
        MonProgress mp = MonProgress.get(s);
        MonConfig c = MonConfig.INSTANCE;
        CompoundTag out = new CompoundTag();
        out.putString("k", "mon_helpers");
        out.putBoolean("enabled", c.helpersEnabled);
        out.putBoolean("cobblemon", CobblemonSpawn.available());
        out.putInt("max", c.helpersPerPlayer);
        Map<UUID, UUID> monAt = new HashMap<>();
        for (MonProgress.Helper h : mp.helpers.values()) if (h.owner.equals(p.getUUID())) monAt.put(h.mon, h.zone);
        ListTag party = new ListTag();
        for (CobblemonMonInfo.Details d : CobblemonMonInfo.party(p)) {
            CompoundTag m = monTag(d.uuid(), d.info().species(), d.info().level(), d.info().shiny(), d.info().types(), d.info().ability());
            UUID at = monAt.get(d.uuid());
            if (at != null) m.putUUID("at", at);
            party.add(m);
        }
        out.put("party", party);
        ListTag shops = new ListTag();
        for (ServerLevel w : s.getAllLevels())
            for (ShopZones.Zone z : ShopZones.get(w).all()) {
                if (!z.owner.equals(p.getUUID())) continue;
                CompoundTag t = new CompoundTag();
                t.putUUID("id", z.id);
                t.putString("tier", dev.tcgshop.shop.ShopTier.byRank(z.tier).key);
                t.putInt("x", z.core.getX());
                t.putInt("y", z.core.getY());
                t.putInt("z", z.core.getZ());
                t.putString("dim", w.dimension().location().toString());
                MonProgress.Helper h = mp.helpers.get(z.id);
                if (h != null) {
                    CompoundTag ht = monTag(h.mon, h.species, h.level, h.shiny, h.types, h.ability);
                    ListTag fx = new ListTag();
                    for (String e : effects(h)) fx.add(StringTag.valueOf(e));
                    ht.put("fx", fx);
                    t.put("helper", ht);
                }
                shops.add(t);
                if (shops.size() >= 32) break;
            }
        out.put("shops", shops);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(out));
    }

    private static CompoundTag monTag(UUID id, String species, int level, boolean shiny, List<String> types, String ability) {
        CompoundTag m = new CompoundTag();
        m.putUUID("mon", id);
        m.putString("species", species);
        m.putInt("level", level);
        m.putBoolean("shiny", shiny);
        ListTag ts = new ListTag();
        for (String t : types) ts.add(StringTag.valueOf(t));
        m.put("types", ts);
        m.putString("ability", ability);
        return m;
    }

    /** What a helper does: "pickup", "psychic", "guard" (lang tcgshop.mon.helpers.fx.*). */
    public static List<String> effects(MonProgress.Helper h) {
        return effectsOf(h.types, h.ability);
    }

    public static List<String> effectsOf(List<String> types, String ability) {
        List<String> out = new ArrayList<>(3);
        if ("pickup".equals(ability)) out.add("pickup");
        if (types.contains("psychic")) out.add("psychic");
        if (types.contains("fighting") || types.contains("dark")) out.add("guard");
        return out;
    }

    static void assign(ServerPlayer p, UUID zoneId, UUID mon) {
        MonConfig c = MonConfig.INSTANCE;
        MinecraftServer s = p.getServer();
        if (!c.helpersEnabled || !CobblemonSpawn.available()) { say(p, "off"); return; }
        ShopZones.Zone z = ShopPeak.find(s, zoneId);
        if (z == null || !z.owner.equals(p.getUUID())) { say(p, "not_yours"); return; }
        CobblemonMonInfo.Details d = CobblemonMonInfo.details(p, mon);
        if (d == null) { say(p, "no_mon"); return; }
        MonProgress mp = MonProgress.get(s);
        int mine = 0;
        for (Iterator<MonProgress.Helper> it = mp.helpers.values().iterator(); it.hasNext(); ) {
            MonProgress.Helper h = it.next();
            if (!h.owner.equals(p.getUUID())) continue;
            if (h.mon.equals(mon) && !h.zone.equals(zoneId)) { it.remove(); continue; } // moves to the new shop
            if (!h.zone.equals(zoneId)) mine++;
        }
        if (mine >= c.helpersPerPlayer) { say(p, "max"); return; }
        MonProgress.Helper h = new MonProgress.Helper();
        h.owner = p.getUUID();
        h.mon = mon;
        h.zone = zoneId;
        snapshot(h, d);
        mp.helpers.put(zoneId, h);
        mp.setDirty();
        refreshPsychic(s);
        CardAdvancements.grant(p, "mon_helper");
        p.displayClientMessage(Component.translatable("tcgshop.mon.helpers.assigned",
                Component.translatable("cobblemon.species." + h.species + ".name")).withStyle(ChatFormatting.GREEN), true);
    }

    private static void snapshot(MonProgress.Helper h, CobblemonMonInfo.Details d) {
        h.species = d.info().species();
        h.level = d.info().level();
        h.shiny = d.info().shiny();
        h.types = new ArrayList<>(d.info().types());
        h.ability = d.info().ability();
    }

    static void unassign(ServerPlayer p, UUID zoneId) {
        MonProgress mp = MonProgress.get(p.getServer());
        MonProgress.Helper h = mp.helpers.get(zoneId);
        if (h == null || !h.owner.equals(p.getUUID())) return;
        mp.helpers.remove(zoneId);
        mp.setDirty();
        refreshPsychic(p.getServer());
    }

    private static void say(ServerPlayer p, String key) {
        p.displayClientMessage(Component.translatable("tcgshop.mon.helpers.err." + key).withStyle(ChatFormatting.RED), true);
    }

    // ------------------------------------------------------------------ tick

    static void tick(MinecraftServer s) {
        int t = s.getTickCount();
        if (t % 200 == 11) {
            refreshPsychic(s);
            syncMons(s);
        }
        if (t % 1200 == 31) checkOwners(s);
    }

    /** Every minute: online owners' helpers still in the party (snapshot refreshed), Pickup packs. */
    private static void checkOwners(MinecraftServer s) {
        MonConfig c = MonConfig.INSTANCE;
        if (!c.helpersEnabled || !CobblemonSpawn.available()) return;
        MonProgress mp = MonProgress.get(s);
        if (mp.helpers.isEmpty()) return;
        long day = PhoneMessages.day(s);
        boolean dirty = false;
        for (Iterator<MonProgress.Helper> it = mp.helpers.values().iterator(); it.hasNext(); ) {
            MonProgress.Helper h = it.next();
            ServerPlayer p = s.getPlayerList().getPlayer(h.owner);
            if (p == null) continue;
            if (ShopPeak.find(s, h.zone) == null) { it.remove(); dirty = true; continue; } // shop gone or dormant
            CobblemonMonInfo.Details d = CobblemonMonInfo.details(p, h.mon);
            if (d == null) {
                it.remove();
                dirty = true;
                p.displayClientMessage(Component.translatable("tcgshop.mon.helpers.left",
                        Component.translatable("cobblemon.species." + h.species + ".name")).withStyle(ChatFormatting.GRAY), false);
                continue;
            }
            if (!d.info().species().equals(h.species) || d.info().level() != h.level || !d.info().ability().equals(h.ability)) {
                snapshot(h, d); // evolved / levelled
                dirty = true;
            }
            if ("pickup".equals(h.ability) && c.helperPickupPacksPerDay > 0) {
                MonProgress.Player pl = mp.of(h.owner);
                if (pl.pickupDay != day) {
                    pl.pickupDay = day;
                    pl.pickupsToday = 0;
                }
                if (pl.pickupsToday < c.helperPickupPacksPerDay) {
                    ItemStack pack = randomPack(p.getRandom());
                    if (!pack.isEmpty()) {
                        pl.pickupsToday++;
                        dirty = true;
                        p.getInventory().placeItemBackInInventory(pack.copy());
                        PhoneApps.noticeCat(p, "shop", "success", "tcgshop.mon.helpers.pickup_title", "tcgshop.mon.helpers.pickup_body",
                                PhoneApps.KEY_ARG + "cobblemon.species." + h.species + ".name");
                        p.displayClientMessage(Component.translatable("tcgshop.mon.helpers.pickup",
                                Component.translatable("cobblemon.species." + h.species + ".name"), pack.getHoverName()).withStyle(ChatFormatting.GOLD), false);
                        TcgShop.LOGGER.info("[mon] Pickup helper of {} found {}", p.getGameProfile().getName(), BuiltInRegistries.ITEM.getKey(pack.getItem()));
                    }
                }
            }
        }
        if (dirty) {
            mp.setDirty();
            refreshPsychic(s);
        }
    }

    private static ItemStack randomPack(RandomSource r) {
        List<ResourceLocation> ids = sealedIds;
        if (ids == null) {
            List<ResourceLocation> l = new ArrayList<>();
            for (ResourceLocation id : BuiltInRegistries.ITEM.keySet())
                if (CardInfo.NS.equals(id.getNamespace()) && id.getPath().contains("/sealed_")) l.add(id);
            ids = List.copyOf(l);
            sealedIds = ids;
        }
        if (ids.isEmpty()) return ItemStack.EMPTY;
        for (int i = 0; i < 16; i++) {
            ResourceLocation id = ids.get(r.nextInt(ids.size()));
            if (PackLock.locked(id)) continue;
            Item it = BuiltInRegistries.ITEM.get(id);
            return new ItemStack(it);
        }
        return ItemStack.EMPTY;
    }

    /** The helpers shown at their shops (LifeMons, prefix "helper:"), every 10 s. */
    private static void syncMons(MinecraftServer s) {
        MonConfig c = MonConfig.INSTANCE;
        MonProgress mp = MonProgress.get(s);
        boolean show = c.helpersEnabled && c.helperShowInShop && CobblemonSpawn.available();
        if (!show || mp.helpers.isEmpty()) {
            if (shownMons) LifeMons.clear(s, "helper:");
            shownMons = false;
            return;
        }
        Map<String, LifeMons.Want> want = new HashMap<>();
        for (MonProgress.Helper h : mp.helpers.values()) {
            ShopZones.Zone z = ShopPeak.find(s, h.zone);
            ServerLevel w = z == null ? null : ShopPeak.levelOf(s, z);
            if (w == null || h.species.isEmpty()) continue;
            want.put("helper:" + h.zone, new LifeMons.Want(h.species, Math.max(1, h.level), w.dimension(),
                    new Vec3(z.core.getX() + 0.5, z.core.getY() + 1, z.core.getZ() + 0.5), 5));
        }
        LifeMons.sync(s, "helper:", want);
        shownMons = true;
    }

    static void refreshPsychic(MinecraftServer s) {
        MonProgress mp = MonProgress.get(s);
        PSYCHIC.clear();
        if (MonConfig.INSTANCE.helpersEnabled && MonConfig.INSTANCE.helperPsychicGradeChance > 0)
            for (MonProgress.Helper h : mp.helpers.values()) {
                if (!h.hasType("psychic")) continue;
                ServerPlayer p = s.getPlayerList().getPlayer(h.owner);
                if (p != null) PSYCHIC.put(p.getRandom(), Boolean.TRUE);
            }
        anyPsychic = !PSYCHIC.isEmpty();
    }

    static void clear() {
        PSYCHIC.clear();
        anyPsychic = false;
        shownMons = false;
    }

    // ------------------------------------------------------------------ effects used by other systems (one line each)

    /**
     * Grading.roll(RandomSource, card): g = the normal roll. With a Psychic helper (r is its owner's RandomSource), a
     * second roll with helperPsychicGradeChance; the better one is kept. Never recursive (rolls the tables directly).
     */
    public static int gradeRoll(RandomSource r, ResourceLocation card, int g) {
        if (!anyPsychic || r == null || !PSYCHIC.containsKey(r)) return g;
        if (r.nextDouble() >= MonConfig.INSTANCE.helperPsychicGradeChance) return g;
        int g2 = Grading.decimalize(r, Grading.pickWhole(r, Grading.isOldPrint(card) ? Grading.OLD_WHOLE : Grading.MODERN_WHOLE));
        return Math.max(g, g2);
    }

    /** CustomerEntity theft check: a Fighting / Dark helper at this shop spots a thief the guard missed. */
    public static boolean guardSpots(ServerLevel world, @Nullable ShopZones.Zone z, RandomSource random) {
        try {
            if (z == null || !MonConfig.INSTANCE.helpersEnabled || MonConfig.INSTANCE.helperGuardSpotChance <= 0) return false;
            MonProgress.Helper h = MonProgress.get(world.getServer()).helpers.get(z.id);
            if (h == null || !(h.hasType("fighting") || h.hasType("dark"))) return false;
            if (random.nextDouble() >= MonConfig.INSTANCE.helperGuardSpotChance) return false;
            ServerPlayer owner = world.getServer().getPlayerList().getPlayer(z.owner);
            if (owner != null) owner.displayClientMessage(Component.translatable("tcgshop.mon.helpers.spotted",
                    Component.translatable("cobblemon.species." + h.species + ".name")).withStyle(ChatFormatting.GOLD), false);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }

    /** For the selftest. */
    static boolean psychicActive(RandomSource r) { return anyPsychic && PSYCHIC.containsKey(r); }

    static void markPsychicForTest(RandomSource r, boolean on) {
        if (on) PSYCHIC.put(r, Boolean.TRUE);
        else PSYCHIC.remove(r);
        anyPsychic = !PSYCHIC.isEmpty();
    }
}
