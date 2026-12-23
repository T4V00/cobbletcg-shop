package dev.tcgshop.delivery;

import dev.masterball.api.platform.Net;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.delivery.DeliveryOrder.Act;
import dev.tcgshop.delivery.DeliveryOrder.State;
import dev.tcgshop.entity.CourierEntity;
import dev.tcgshop.entity.NpcLines;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.phone.PhonePayloads;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.visitors.PelipperCourier;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: phone deliveries. One confirmed purchase = one {@link DeliveryOrder} = one courier ({@link CourierEntity}), who comes
 * a minute later, hands the goods over and leaves. The orders are saved with the overworld (data/tcgshop_deliveries.dat);
 * couriers never are. Rules that keep the goods safe:
 * <ul>
 * <li>they leave the order in the same tick they enter the buyer's inventory ({@link DeliveryOrder#insert}); a courier
 * carries nothing, so killing, blocking or unloading one loses nothing;</li>
 * <li>they are never items on the ground: with a full inventory the rest stays in the order and goes in by itself later;</li>
 * <li>when a buyer whose orders changed logs out (their inventory is written then), the order file is written too, so a crash
 * afterwards neither repeats nor loses a delivery.</li>
 * </ul>
 * The Pelipper Courier (visitors) no longer flies for every phone order: it brings the ones no courier could.
 */
public final class Deliveries extends SavedData {
    private static final Factory<Deliveries> TYPE = new Factory<>(Deliveries::new, Deliveries::fromNbt, null);
    private static final int STEP = 10, GAP = 20, REJOIN_DELAY = 200, UNPACK_EVERY = 100;

    private final List<DeliveryOrder> orders = new ArrayList<>();

    /** Couriers on their way (order id -> courier) and, per buyer, when the last one was sent. */
    private static final Map<UUID, CourierEntity> COURIERS = new HashMap<>();
    private static final Map<UUID, Long> LAST_SENT = new HashMap<>();
    /** Buyers whose orders changed since they joined (see the class comment). */
    private static final Set<UUID> TOUCHED = new HashSet<>();

    public static Deliveries get(MinecraftServer s) {
        return s.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_deliveries");
    }

    public static void register() {
        DeliveryConfig.load();
        ServerEvents.TICK_END.register(Deliveries::tick);
        PlayerEvents.JOIN.register(p -> {
            for (DeliveryOrder o : get(p.getServer()).of(p.getUUID()))
                if (o.state == State.PENDING) o.remaining = Math.max(o.remaining, REJOIN_DELAY); // time to load in
            sync(p);
        });
        PlayerEvents.LEAVE.register(p -> {
            MinecraftServer s = p.getServer();
            for (DeliveryOrder o : get(s).of(p.getUUID())) if (o.state == State.EN_ROUTE) recall(o);
            LAST_SENT.remove(p.getUUID());
            if (TOUCHED.remove(p.getUUID())) {
                get(s).setDirty();
                s.overworld().getDataStorage().save();
            }
        });
        ServerEvents.STOPPING.register(s -> {
            for (CourierEntity c : List.copyOf(COURIERS.values())) c.discard();
        });
        ServerEvents.STOPPED.register(s -> {
            COURIERS.clear();
            LAST_SENT.clear();
            TOUCHED.clear();
        });
    }

    // ------------------------------------------------------------------ public API

    /** Do phone purchases travel (config)? When false, hand the goods over yourself. */
    public static boolean on() {
        return DeliveryConfig.INSTANCE.enabled;
    }

    /** Seconds until the courier of an order placed now. */
    public static int delaySeconds() {
        return (DeliveryConfig.INSTANCE.delayTicks + 19) / 20;
    }

    /**
     * Sends goods already paid for to the player: one call = one order = one courier. The stacks are copied. `cost` is only
     * kept for the record. Throws if the order cannot be created (then nothing was stored: refund).
     */
    public static DeliveryOrder send(ServerPlayer buyer, List<ItemStack> goods, long cost) {
        DeliveryOrder o = new DeliveryOrder(UUID.randomUUID(), buyer.getUUID(), cost, DeliveryConfig.INSTANCE.delayTicks);
        for (ItemStack g : goods) if (!g.isEmpty()) o.stacks.add(g.copy());
        if (o.empty()) throw new IllegalArgumentException("empty order");
        Deliveries d = get(buyer.getServer());
        d.orders.add(o);
        d.touch(o);
        sync(buyer);
        return o;
    }

    /** That player's orders, oldest first (a copy). */
    public List<DeliveryOrder> of(UUID player) {
        List<DeliveryOrder> out = new ArrayList<>();
        for (DeliveryOrder o : orders) if (o.owner.equals(player)) out.add(o);
        return out;
    }

    // ------------------------------------------------------------------ the machine

    private void touch(DeliveryOrder o) {
        TOUCHED.add(o.owner);
        setDirty();
    }

    private static void tick(MinecraftServer s) {
        if (s.getTickCount() % STEP != 0) return;
        Deliveries d = get(s);
        if (d.orders.isEmpty()) return;
        Map<UUID, Boolean> busy = new HashMap<>();
        Set<UUID> changed = new HashSet<>();
        for (DeliveryOrder o : List.copyOf(d.orders)) {
            ServerPlayer p = s.getPlayerList().getPlayer(o.owner);
            try {
                if (d.step(s, o, p, p != null && busy.computeIfAbsent(o.owner, k -> busy(p)))) changed.add(o.owner);
            } catch (Throwable t) { // one bad order never stops the others; its goods stay saved
                if (s.getTickCount() % 1200 < STEP) TcgShop.LOGGER.error("[delivery] order {} of {} failed, trying again", o.id, o.owner, t);
            }
        }
        for (UUID u : changed) {
            ServerPlayer p = s.getPlayerList().getPlayer(u);
            if (p != null) sync(p);
        }
    }

    /** One step of an order. true = its strip on the phone changed. */
    boolean step(MinecraftServer s, DeliveryOrder o, @Nullable ServerPlayer p, boolean busy) {
        if (o.empty()) return false; // only goods of a removed mod: kept until they can be read again
        DeliveryConfig cfg = DeliveryConfig.INSTANCE;
        CourierEntity c = COURIERS.get(o.id);
        boolean here = c != null && !c.isRemoved() && p != null && c.level() == p.level();
        boolean moved = c != null && !c.isRemoved() && p != null && c.level() != p.level(); // changed dimension: called back, not a failed try
        long now = s.getTickCount();
        Act act = DeliveryOrder.decide(o.state, o.remaining, o.attempts, o.route, new DeliveryOrder.Situation(cfg.enabled, p != null,
                p != null && p.isAlive() && !p.isSpectator() && !moved, busy, here, p != null && slotFree(p.getUUID(), now), cfg.maxAttempts, cfg.courierTimeoutTicks));
        switch (act) {
            case NONE -> {
                return false;
            }
            case COUNT -> {
                o.remaining = Math.max(0, o.remaining - STEP);
                setDirty();
                return false; // the phone counts down by itself
            }
            case SPAWN -> {
                LAST_SENT.put(o.owner, now);
                CourierEntity n = spawn(p, o);
                if (n == null) {
                    o.attempts++;
                    o.remaining = cfg.retryTicks;
                    setDirty();
                    return true;
                }
                COURIERS.put(o.id, n);
                o.state = State.EN_ROUTE;
                o.route = 0;
                PhoneApps.noticeCat(p, "shop", "info", "tcgshop.courier.notice.title", "tcgshop.courier.notice.body", n.getName().getString(), o.count(),
                        PhoneApps.KEY_ARG + o.stacks.get(0).getDescriptionId());
                return true;
            }
            case DRIVE -> {
                if (!busy) o.route += STEP;
                if (!c.drive(p, busy)) return false;
                handOver(o, p, c);
                return true;
            }
            case RECALL -> {
                recall(o);
                return true;
            }
            case RETRY -> {
                recall(o);
                o.attempts++;
                o.remaining = cfg.retryTicks;
                setDirty();
                return true;
            }
            case DROP -> {
                COURIERS.remove(o.id);
                if (c != null) c.vanish();
                handOver(o, p, null);
                return true;
            }
            case UNPACK -> {
                if (now % UNPACK_EVERY >= STEP) return false;
                int n = unpack(o, p);
                if (n == 0 && !o.empty()) return false;
                p.displayClientMessage(Component.translatable(o.empty() ? "tcgshop.courier.unpacked" : "tcgshop.courier.unpacked_part", n, o.count())
                        .withStyle(ChatFormatting.AQUA), true);
                return true;
            }
        }
        return false;
    }

    private static boolean slotFree(UUID owner, long now) {
        Long last = LAST_SENT.get(owner);
        if (last != null && now >= last && now - last < GAP) return false;
        int n = 0;
        for (CourierEntity c : COURIERS.values()) if (!c.isRemoved() && owner.equals(c.buyer())) n++;
        return n < DeliveryConfig.INSTANCE.maxCouriersPerPlayer;
    }

    /** Back to waiting: the buyer left, died or changed dimension. Not counted as a failed try. */
    private static void recall(DeliveryOrder o) {
        CourierEntity c = COURIERS.remove(o.id);
        if (c != null) c.vanish();
        o.state = State.PENDING;
        o.route = 0;
        o.remaining = Math.max(o.remaining, REJOIN_DELAY);
    }

    /** Moves what fits; an order with nothing left is over (unreadable stacks keep it, silently). */
    int unpack(DeliveryOrder o, ServerPlayer p) {
        int n = DeliveryOrder.insert(p.getInventory().items, o.stacks);
        if (n > 0) {
            p.getInventory().setChanged();
            p.level().playSound(null, p.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 1.1f);
        }
        o.state = State.PARCEL;
        if (o.empty() && o.unreadable.isEmpty()) orders.remove(o);
        if (n > 0 || o.empty()) touch(o);
        return n;
    }

    /** The courier is here (or the goods come without one). Whatever happens, the order ends as handed over or as a parcel. */
    void handOver(DeliveryOrder o, ServerPlayer p, @Nullable CourierEntity c) {
        Component what = o.stacks.get(0).getHoverName();
        int total = o.count();
        COURIERS.remove(o.id);
        unpack(o, p);
        boolean full = !o.empty();
        if (c != null) {
            NpcLines.speak(c, Component.translatable("tcgshop.courier.say." + (full ? "full" : 1 + p.getRandom().nextInt(4)), p.getName()));
            dev.tcgshop.scene.SceneRunner.delivered(p, servingNow(p)); // the Wholesaler may call one day
            c.leave();
        } else PelipperCourier.flyTo(p.serverLevel(), p.position(), p.getUUID(), false); // only to be seen
        p.displayClientMessage(Component.translatable(c != null ? "tcgshop.courier.handed" : "tcgshop.courier.dropped", total, what)
                .withStyle(ChatFormatting.GREEN), false);
        if (full) p.displayClientMessage(Component.translatable("tcgshop.courier.held", o.count()).withStyle(ChatFormatting.GOLD), false);
    }

    /** How many Wholesaler couriers are with that buyer at this moment: walking up, handing over or just leaving. */
    public static int servingNow(ServerPlayer p) {
        return p.serverLevel().getEntitiesOfClass(CourierEntity.class, p.getBoundingBox().inflate(32), c -> p.getUUID().equals(c.buyer())).size();
    }

    // ------------------------------------------------------------------ couriers

    @Nullable
    private static CourierEntity spawn(ServerPlayer p, DeliveryOrder o) {
        ServerLevel w = p.serverLevel();
        BlockPos at = spot(w, p.blockPosition(), 8, 14);
        if (at == null) at = spot(w, p.blockPosition(), 4, 8);
        if (at == null) at = spot(w, p.blockPosition(), 1, 4);
        if (at == null) return null;
        CourierEntity c = TcgEntities.COURIER.create(w);
        if (c == null) return null;
        Set<String> taken = new HashSet<>();
        for (CourierEntity x : COURIERS.values()) taken.add(x.getName().getString());
        c.prepare(p.getUUID(), taken);
        c.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, w.random.nextFloat() * 360f, 0f);
        if (!w.addFreshEntity(c)) return null; // another mod refused it
        w.sendParticles(ParticleTypes.POOF, c.getX(), c.getY() + 1, c.getZ(), 10, 0.3, 0.5, 0.3, 0.02);
        return c;
    }

    /** A place to stand between minD and maxD blocks from there and at about the same height (caves, rooms, the Nether), or null. */
    @Nullable
    public static BlockPos spot(ServerLevel w, BlockPos c, int minD, int maxD) {
        RandomSource r = w.random;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int i = 0; i < 32; i++) {
            double a = r.nextDouble() * Math.PI * 2, d = minD + r.nextDouble() * (maxD - minD);
            int x = (int) Math.round(c.getX() + Math.cos(a) * d), z = (int) Math.round(c.getZ() + Math.sin(a) * d);
            if (!w.getChunkSource().hasChunk(x >> 4, z >> 4)) continue;
            for (int k = 0; k < 9; k++) { // 0, +1, -1, +2, -2...
                m.set(x, c.getY() + ((k & 1) == 1 ? (k + 1) / 2 : -k / 2), z);
                if (standable(w, m)) return m.immutable();
            }
        }
        return null;
    }

    static boolean standable(ServerLevel w, BlockPos p) {
        if (p.getY() <= w.getMinBuildHeight() || p.getY() >= w.getMaxBuildHeight() - 2 || !w.getWorldBorder().isWithinBounds(p)) return false;
        BlockState floor = w.getBlockState(p.below());
        if (!floor.isFaceSturdy(w, p.below(), Direction.UP) || !w.getFluidState(p.below()).isEmpty()) return false;
        for (BlockPos q : new BlockPos[]{p, p.above()}) {
            BlockState s = w.getBlockState(q);
            if (!s.getCollisionShape(w, q).isEmpty() || !s.getFluidState().isEmpty() || s.is(net.minecraft.tags.BlockTags.FIRE)
                    || s.is(net.minecraft.tags.BlockTags.PORTALS)) return false;
        }
        return !ShopZones.isShopRoof(w, p);
    }

    // ------------------------------------------------------------------ is the buyer busy?

    private static Method battleOf;
    private static boolean battleTried;

    /** In a container screen, a card duel, a trade or a Cobblemon battle: the courier waits beside them. */
    static boolean busy(ServerPlayer p) {
        return p.containerMenu != p.inventoryMenu || p.isSleeping() || dev.tcgshop.ptcg.PtcgDuels.busy(p.getUUID())
                || dev.tcgshop.trade.TradeManager.busy(p.getUUID()) || inBattle(p);
    }

    private static boolean inBattle(ServerPlayer p) {
        if (!battleTried) {
            battleTried = true;
            try {
                battleOf = Class.forName("com.cobblemon.mod.common.battles.BattleRegistry").getMethod("getBattleByParticipatingPlayer", ServerPlayer.class);
            } catch (Throwable t) {
                battleOf = null; // no Cobblemon
            }
        }
        if (battleOf == null) return false;
        try {
            return battleOf.invoke(null, p) != null;
        } catch (Throwable t) {
            battleOf = null;
            TcgShop.LOGGER.warn("[delivery] Cobblemon battles cannot be read: {}", t.toString());
            return false;
        }
    }

    // ------------------------------------------------------------------ phone strip

    /** The buyer's orders for the "Orders" strip of the Market. */
    public static void sync(ServerPlayer p) {
        if (!Net.INSTANCE.canSend(p, PhonePayloads.Apps.ID)) return;
        CompoundTag d = new CompoundTag();
        d.putString("k", "orders");
        ListTag l = new ListTag();
        for (DeliveryOrder o : get(p.getServer()).of(p.getUUID())) {
            if (o.empty() || l.size() >= 32) continue;
            CompoundTag c = new CompoundTag();
            try {
                c.put("item", o.stacks.get(0).copyWithCount(1).save(p.registryAccess()));
            } catch (Exception e) {
                continue; // cannot be shown; it still arrives
            }
            c.putInt("n", o.count());
            c.putInt("left", o.remaining);
            c.putInt("st", o.state.ordinal());
            l.add(c);
        }
        d.put("orders", l);
        Net.INSTANCE.send(p, new PhonePayloads.Apps(d));
    }

    // ------------------------------------------------------------------ saving

    static Deliveries fromNbt(CompoundTag nbt, HolderLookup.Provider reg) {
        Deliveries d = new Deliveries();
        ListTag l = nbt.getList("orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            DeliveryOrder o = DeliveryOrder.read(l.getCompound(i), reg);
            if (o != null) d.orders.add(o);
        }
        return d;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider reg) {
        ListTag l = new ListTag();
        for (DeliveryOrder o : orders) l.add(o.write(reg));
        nbt.put("orders", l);
        return nbt;
    }

    /** Selftest: an order that is not announced to anybody. */
    void addForTest(DeliveryOrder o) {
        orders.add(o);
    }

    boolean holds(DeliveryOrder o) {
        return orders.contains(o);
    }
}
