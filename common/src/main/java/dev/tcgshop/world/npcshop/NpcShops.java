package dev.tcgshop.world.npcshop;

import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.entity.NpcIdentity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.ShopkeeperEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.entity.TcgNpc;
import dev.tcgshop.network.StoreOpenPayload;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.world.anchor.StructureAnchorBlockEntity;
import dev.tcgshop.world.anchor.StructureAnchors;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0 (Phase 5): village card shops once worldgen has built them. Entry point {@link #register()} (TcgShop.init):
 * items, config, the "shop" anchor handler, the NPC_SHOP protected boxes and the grief protection.
 *
 * <p>Performance: nothing runs per tick. The anchor block entity calls {@link #tick} every 40 ticks with the nearest
 * player within 96 blocks (no scan of players or chunks here); hydration happens once per shop; keeper and guards exist
 * only while a player is within despawnRadius (or an alarm runs) and are never saved.
 */
public final class NpcShops {
    private NpcShops() {}

    public static void register() {
        NpcShopItems.init();
        NpcShopConfig.load();
        StructureAnchors.register("shop", NpcShops::tick);
        ProtectedBoxes.register(ProtectedBoxes.Kind.NPC_SHOP, (level, area, out) -> {
            List<NpcShopState.Shop> l = new ArrayList<>(2);
            NpcShopState.get(level).collect(area, l);
            for (NpcShopState.Shop s : l) out.add(new ProtectedBoxes.Box(ProtectedBoxes.Kind.NPC_SHOP, s.id, s.box));
        });
        NpcShopProtection.register();
        dev.masterball.api.platform.event.PlayerEvents.LEAVE.register(p -> forget(p.getUUID()));
        dev.masterball.api.platform.event.ServerEvents.STOPPING.register(s -> { SHOWN.clear(); GUARD_COOLDOWN.clear(); });
    }

    /** Next game time a shop may top its guards up again (after a guard is lost outside an alarm). Not saved. */
    private static final Map<String, Long> GUARD_COOLDOWN = new HashMap<>();
    private static final long GUARD_REFILL_TICKS = 20 * 60;

    // ------------------------------------------------------------------ anchor handler

    /** StructureAnchors handler for kind "shop" (every 40 ticks per loaded anchor). */
    static void tick(ServerLevel level, BlockPos anchor, StructureAnchorBlockEntity be, @Nullable ServerPlayer nearest, double distSq) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        if (!c.enabled) return;
        NpcShopState st = NpcShopState.get(level);
        NpcShopState.Shop s = st.byId(be.structureId());
        long now = level.getGameTime();
        if (s == null) {
            if (nearest == null) return; // recorded on first sight only
            s = st.add(NpcShopHydrator.create(anchor, be));
        }
        double hyd = (double) c.hydrateRadius * c.hydrateRadius, des = (double) c.despawnRadius * c.despawnRadius;
        boolean near = nearest != null && distSq <= des;
        if (near) s.lastSeen = now;
        if (!s.hydrated) {
            if (nearest == null || distSq > hyd || !NpcShopHydrator.hydrate(level, st, s)) return;
        }
        if (s.crimeSceneUntil != 0 && s.crimeSceneUntil <= now) { // the crime scene is over: reopen
            s.crimeSceneUntil = 0;
            st.setDirty();
            NpcShopHydrator.updateSigns(level, s);
        }
        if (now >= s.nextRestock && !s.alarmed() && s.crimeSceneUntil <= now) NpcShopHydrator.restock(level, st, s);
        if (nearest != null && distSq <= hyd) visits(level, s, hyd);
        if (near || s.alarmed()) ensureNpcs(level, st, s, now);
        else if (shouldDespawn(s.lastSeen, now, s.alarmed())) despawn(level, st, s);
        dev.tcgshop.world.npcshop.events.VillageEvents.onShopTick(level, s, nearest, distSq); // 2.2.0: village events (rotation, sign line, keeper call-outs, visitors)
    }

    /** No player near for despawnSeconds and no alarm. Pure (selftest). */
    public static boolean shouldDespawn(long lastSeen, long now, boolean alarm) {
        return !alarm && now - lastSeen >= NpcShopConfig.INSTANCE.despawnSeconds * 20L;
    }

    private static void visits(ServerLevel level, NpcShopState.Shop s, double hyd) {
        NpcShopState ow = NpcShopState.get(level.getServer().overworld());
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(s.anchor.getCenter()) > hyd) continue;
            int n = ow.visit(p.getUUID(), s.id);
            if (n < 0) continue;
            Component name = s.nameKey.isEmpty() ? Component.translatable("tcgshop.lcs.sign.default") : Component.translatable(s.nameKey);
            p.displayClientMessage(Component.translatable("tcgshop.lcs.welcome", name.copy().withStyle(ChatFormatting.GOLD), n).withStyle(ChatFormatting.YELLOW), false);
            NpcShopDisplays.tip(p); // 2.1.1: the greeting says how stealing works (once per session)
            ShopExclusives.visitAdvancements(p, n);
        }
    }

    // ------------------------------------------------------------------ keeper and guards

    @Nullable
    static ShopkeeperEntity keeper(ServerLevel level, NpcShopState.Shop s) {
        return s.keeper != null && level.getEntity(s.keeper) instanceof ShopkeeperEntity k && k.isAlive() ? k : null;
    }

    private static void ensureNpcs(ServerLevel level, NpcShopState st, NpcShopState.Shop s, long now) {
        boolean closed = s.crimeSceneUntil > now;
        ShopkeeperEntity k = keeper(level, s);
        if (closed && dev.tcgshop.entity.NpcAttention.talking(k)) {
            // 2.4.0: someone has the keeper's window open: the keeper leaves right after
        } else if (closed) {
            if (k != null) k.discard();
            if (s.keeper != null) { s.keeper = null; st.setDirty(); }
        } else if (k == null && s.keeperPos != null && level.isLoaded(s.keeperPos)) {
            spawnKeeper(level, st, s);
        }
        int before = s.guards.size();
        s.guards.removeIf(u -> {
            Entity e = level.getEntity(u);
            return e == null || !e.isAlive();
        });
        if (s.guards.size() != before) {
            st.setDirty();
            if (!s.alarmed()) GUARD_COOLDOWN.put(s.id, now + GUARD_REFILL_TICKS);
        }
        if (!closed && !s.alarmed() && now >= GUARD_COOLDOWN.getOrDefault(s.id, 0L)) spawnGuards(level, st, s);
    }

    private static void spawnKeeper(ServerLevel level, NpcShopState st, NpcShopState.Shop s) {
        ShopkeeperEntity k = TcgEntities.SHOPKEEPER.create(level);
        if (k == null) return;
        RandomSource r = RandomSource.create(s.seed ^ 0x5EEDL); // the same keeper every time the shop is visited
        NpcIdentity.Sex sex = NpcIdentity.randomSex(r);
        k.setup(s.id, s.keeperPos, NpcIdentity.randomSkin(r, sex));
        k.setCustomName(Component.literal(NpcIdentity.randomName(r, sex)));
        k.setCustomNameVisible(true);
        BlockPos look = s.door;
        float yaw = (float) (Mth.atan2(look.getZ() - s.keeperPos.getZ(), look.getX() - s.keeperPos.getX()) * (180 / Math.PI)) - 90f;
        k.moveTo(s.keeperPos.getX() + 0.5, s.keeperPos.getY(), s.keeperPos.getZ() + 0.5, yaw, 0f);
        k.setYHeadRot(yaw);
        if (!level.addFreshEntity(k)) return;
        s.keeper = k.getUUID();
        st.setDirty();
    }

    /** Guards per shop: guardsMin..guardsMax, fixed per shop by its seed. */
    static int guardTarget(NpcShopState.Shop s) {
        NpcShopConfig c = NpcShopConfig.INSTANCE;
        int span = c.guardsMax - c.guardsMin + 1;
        return c.guardsMin + (int) Math.floorMod(s.seed >>> 7, (long) span);
    }

    /** Tops the guards up to the shop's number (LcsGuards.spawn; the first one of a full set carries the crossbow). */
    static void spawnGuards(ServerLevel level, NpcShopState st, NpcShopState.Shop s) {
        int target = guardTarget(s);
        boolean fresh = s.guards.isEmpty();
        for (int i = s.guards.size(); i < target; i++) {
            BlockPos at = s.guardSpots.isEmpty() ? s.door : s.guardSpots.get(i % s.guardSpots.size());
            if (!level.isLoaded(at)) continue;
            try {
                var g = dev.tcgshop.theft.LcsGuards.spawn(level, s, at, fresh && i == 0);
                if (g != null) st.addGuard(s.id, g.getUUID());
            } catch (RuntimeException e) {
                TcgShop.LOGGER.warn("[npcshop] guard spawn failed at {}: {}", at.toShortString(), e.toString());
                return;
            }
        }
    }

    /** Keeper and guards leave; the shop keeps its state. */
    static void despawn(ServerLevel level, NpcShopState st, NpcShopState.Shop s) {
        boolean changed = false;
        ShopkeeperEntity k = keeper(level, s);
        if (k != null) k.discard();
        if (s.keeper != null) { s.keeper = null; changed = true; }
        for (UUID u : s.guards) {
            Entity e = level.getEntity(u);
            if (e != null) e.discard();
        }
        if (!s.guards.isEmpty()) { s.guards.clear(); changed = true; }
        GUARD_COOLDOWN.remove(s.id);
        if (changed) st.setDirty();
    }

    // ------------------------------------------------------------------ alarm effects (called by NpcShopState)

    static void onAlarm(ServerLevel level, NpcShopState.Shop s, boolean fresh) {
        ShopkeeperEntity k = keeper(level, s);
        if (k != null) {
            k.setEmote(TcgNpc.EMOTE_ANGRY);
            if (fresh) NpcLines.speak(k, Component.translatable("tcgshop.lcs.keeper.alarm." + level.random.nextInt(3)));
        }
        if (fresh) level.playSound(null, s.anchor, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2f, 0.8f);
        setDoors(level, s, true);
        GUARD_COOLDOWN.remove(s.id);
        if (s.guards.isEmpty()) spawnGuards(level, NpcShopState.get(level), s);
    }

    static void onAlarmCleared(ServerLevel level, NpcShopState.Shop s) {
        ShopkeeperEntity k = keeper(level, s);
        if (k != null) k.setEmote(TcgNpc.EMOTE_NONE);
    }

    static void onCrimeScene(ServerLevel level, NpcShopState.Shop s) {
        ShopkeeperEntity k = keeper(level, s);
        if (!dev.tcgshop.entity.NpcAttention.talking(k)) { // 2.4.0: mid-conversation the keeper leaves a moment later (ensureNpcs)
            if (k != null) k.discard();
            s.keeper = null;
        }
        NpcShopHydrator.updateSigns(level, s);
    }

    private static void setDoors(ServerLevel level, NpcShopState.Shop s, boolean open) {
        for (BlockPos p : s.doors) {
            if (!level.isLoaded(p)) continue;
            BlockState bs = level.getBlockState(p);
            if (bs.getBlock() instanceof DoorBlock door) door.setOpen(null, level, bs, p, open);
        }
    }

    static void keeperThanks(ServerLevel level, NpcShopState.Shop s, ServerPlayer p) {
        ShopkeeperEntity k = keeper(level, s);
        if (k != null && k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.lcs.keeper.thanks." + level.random.nextInt(4)));
    }

    // ------------------------------------------------------------------ keeper catalog (Store window)

    /** What a player's open Store window shows: the keeper, the shop's restock number and the offer index of each row. */
    private record Shown(int entity, String shopId, int restocks, int[] offers) {}

    private static final Map<UUID, Shown> SHOWN = new HashMap<>();

    public static void openKeeper(ServerPlayer p, ShopkeeperEntity k) {
        ServerLevel w = p.serverLevel();
        NpcShopState.Shop s = NpcShopState.get(w).byId(k.shopId);
        if (s == null) return;
        String why = NpcShopDisplays.refusal(w, p, s);
        if (why != null) {
            p.displayClientMessage(Component.translatable(why).withStyle(ChatFormatting.RED), true);
            if (k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.lcs.keeper.refuse"));
            return;
        }
        if (dev.tcgshop.world.npcshop.events.VillageEvents.onKeeper(p, k, s)) return; // 2.2.0: a live village event shows its event card first
        double wanted = dev.tcgshop.theft.Wanted.priceFactor(w.getServer(), p.getUUID());
        List<ItemStack> goods = new ArrayList<>();
        List<Long> prices = new ArrayList<>();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < s.offers.size(); i++) {
            NpcShopState.Offer o = s.offers.get(i);
            if (o.left == 0) continue;
            ItemStack st = NpcShopStock.stackOf(s, o);
            if (st.isEmpty()) continue;
            goods.add(st);
            prices.add(Math.round(NpcShopStock.offerPrice(o, st) * wanted));
            idx.add(i);
        }
        if (goods.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.lcs.sold_out").withStyle(ChatFormatting.GRAY), true);
            return;
        }
        SHOWN.put(p.getUUID(), new Shown(k.getId(), s.id, s.restocks, idx.stream().mapToInt(Integer::intValue).toArray()));
        if (k.mayTalk()) NpcLines.speak(k, Component.translatable("tcgshop.lcs.keeper.hello." + w.random.nextInt(4)));
        // 1.9.0: the Store window with our own prices (ShopServer.openStore would add the phone-tier boxes and discounts)
        dev.tcgshop.phone.PhoneUpgrades.sync(p, k.getId(), new int[goods.size()]);
        ShopServer.flushZones(p);
        StoreOpenPayload payload = new StoreOpenPayload(k.getId(), goods, prices);
        if (Net.INSTANCE.canSend(p, payload.type())) Net.INSTANCE.send(p, payload);
    }

    public static void keeperBuy(ShopkeeperEntity k, ServerPlayer p, int index, int qtyRaw) {
        if (!k.isAlive() || k.distanceToSqr(p) > 10 * 10) return;
        ServerLevel w = p.serverLevel();
        NpcShopState st = NpcShopState.get(w);
        NpcShopState.Shop s = st.byId(k.shopId);
        Shown shown = SHOWN.get(p.getUUID());
        if (s == null) return;
        if (shown == null || shown.entity() != k.getId() || !shown.shopId().equals(s.id) || shown.restocks() != s.restocks) {
            p.displayClientMessage(Component.translatable("tcgshop.lcs.catalog_changed").withStyle(ChatFormatting.YELLOW), false);
            openKeeper(p, k);
            return;
        }
        if (index < 0 || index >= shown.offers().length || shown.offers()[index] >= s.offers.size()) return;
        String why = NpcShopDisplays.refusal(w, p, s);
        if (why != null) {
            p.displayClientMessage(Component.translatable(why).withStyle(ChatFormatting.RED), true);
            return;
        }
        NpcShopState.Offer o = s.offers.get(shown.offers()[index]);
        if (o.left == 0) {
            p.displayClientMessage(Component.translatable("tcgshop.lcs.sold_out").withStyle(ChatFormatting.GRAY), true);
            openKeeper(p, k);
            return;
        }
        int qty = Math.max(1, Math.min(64, qtyRaw));
        if (o.left > 0) qty = Math.min(qty, o.left);
        ItemStack item = NpcShopStock.stackOf(s, o);
        if (item.isEmpty()) return;
        long unit = Math.round(NpcShopStock.offerPrice(o, item) * dev.tcgshop.theft.Wanted.priceFactor(w.getServer(), p.getUUID()));
        long total;
        try { total = Math.multiplyExact(unit, qty); } catch (ArithmeticException e) { return; }
        if (!CobbleDollarsBridge.isAvailable()) {
            p.displayClientMessage(Component.translatable("tcgshop.sell.no_bank").withStyle(ChatFormatting.RED), true);
            return;
        }
        if (!CobbleDollarsBridge.tryCharge(p, total)) {
            p.displayClientMessage(Component.translatable("tcgshop.shop.no_money", PriceService.format(total)).withStyle(ChatFormatting.RED), true);
            dev.tcgshop.phone.PhoneStore.sendResult(p, dev.tcgshop.phone.PhoneStore.NO_MONEY, k.getId(), item, qty, total, 0);
            return;
        }
        for (int i = 0; i < qty; i++) p.getInventory().placeItemBackInInventory(item.copyWithCount(1));
        if (o.left > 0) o.left -= qty;
        st.setDirty();
        ShopZones.get(w).addCost(p.getUUID(), total); // like the Wholesaler / Engineer: merchandise bought by a shop owner
        p.displayClientMessage(Component.translatable("tcgshop.store.bought", qty, item.getHoverName(),
                Component.literal(PriceService.format(total)).withStyle(ChatFormatting.GOLD)), false);
        w.playSound(null, p.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.PLAYERS, 0.6f, 1.2f);
        dev.tcgshop.phone.PhoneStore.sendResult(p, dev.tcgshop.phone.PhoneStore.BOUGHT, k.getId(), item, qty, total, 0);
        ShopExclusives.onPurchase(p, s, total);
        if (o.left == 0) openKeeper(p, k); // sold out: refresh the window without that row
    }

    /** Drops the per-player window memo (logout). */
    static void forget(UUID player) {
        SHOWN.remove(player);
    }
}
