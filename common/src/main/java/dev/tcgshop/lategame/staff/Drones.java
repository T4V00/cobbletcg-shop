package dev.tcgshop.lategame.staff;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.StaffConfig;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.lategame.empire.EmpireSystem;
import dev.tcgshop.lategame.peak.ShopPeak;
import dev.tcgshop.phone.PhoneApps;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopLife;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopZones;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * 1.3 (C4b item 50) Delivery drones (Empire system "drones"): a drone hub per shop (droneHubPrice), drones (dronePrice each,
 * at most maxDrones; each carries one order at a time) and range / speed upgrades (levels 1-4).
 * <p>
 * Phone orders ({@link #orders}, every droneOrderSeconds): a shop with the hub on, open, loaded and with a free drone gets
 * an order with chance droneOrderChance x (1 + droneOrderPerRange x range level). The phone customer picks one product
 * from your displays whose price is at most droneMaxMarkup x market; it is taken off the display at once and a drone
 * flies it to the customer, who lives 16 blocks up to the range away. On arrival (game time, also while you are away or
 * after a restart) the till gets the display price (as an NPC sale, ShopServer.payFromNpc) plus the delivery fee =
 * price x droneFeePct x (distance / 64), at most price x droneFeeMax. A trip takes distance / speed each way; the drone
 * is free again when it is back. Only the first and last 40 blocks of a flight are shown (DroneEntity).
 */
public final class Drones implements EmpireSystem {
    public static final String ID = "drones";
    /** Blocks of a flight shown near the shop. */
    private static final double VISIBLE = 40;

    private static StaffConfig c() {
        return StaffConfig.INSTANCE;
    }

    static void clear() {}

    @Override public String id() { return ID; }
    @Override public int order() { return 60; }
    @Override public long defaultUnlockPrice() { return 2_500_000_000L; }
    @Override public String icon() { return "minecraft:phantom_membrane"; }
    @Override public boolean enabled() { return c().dronesEnabled; }

    static int range(StaffState.ZoneStaff zs) {
        return c().droneRange[Math.max(0, Math.min(4, zs.rangeLevel))];
    }

    static double speed(StaffState.ZoneStaff zs) {
        return c().droneSpeed[Math.max(0, Math.min(4, zs.speedLevel))];
    }

    @Override
    public void writeSync(ServerPlayer p, CompoundTag out) {
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        long now = StaffHub.now(s);
        ShopPeak.writeShops(p, out, (z, t) -> {
            StaffState.ZoneStaff zs = st.peek(z.id);
            boolean hub = zs != null && zs.droneHub;
            t.putBoolean("hub", hub);
            if (!hub) return;
            t.putInt("drones", zs.drones);
            t.putInt("busy", zs.flights.size());
            t.putInt("rl", zs.rangeLevel);
            t.putInt("sl", zs.speedLevel);
            t.putBoolean("on", zs.dronesOn);
            t.putLong("delivered", zs.delivered);
            t.putLong("earned", zs.droneEarned);
            ListTag fl = new ListTag();
            for (StaffState.Delivery d : zs.flights) {
                if (fl.size() >= 8) break;
                CompoundTag f = new CompoundTag();
                f.putString("item", d.item.isEmpty() ? "?" : d.item.getHoverName().getString());
                f.putLong("price", d.price);
                f.putLong("fee", d.fee);
                f.putInt("dist", d.distance);
                f.putLong("eta", Math.max(0, (d.paid ? d.back : d.arrive) - now));
                f.putBoolean("paid", d.paid);
                fl.add(f);
            }
            t.put("flights", fl);
        });
        out.putLong("hubPrice", c().droneHubPrice);
        out.putLong("dronePrice", c().dronePrice);
        out.putInt("max", c().maxDrones);
        out.putLongArray("rangePrice", c().droneRangePrice.clone());
        out.putIntArray("ranges", c().droneRange.clone());
        out.putLongArray("speedPrice", c().droneSpeedPrice.clone());
        int[] sp = new int[c().droneSpeed.length];
        for (int i = 0; i < sp.length; i++) sp[i] = (int) Math.round(c().droneSpeed[i] * 10);
        out.putIntArray("speeds10", sp);
        out.putInt("every", c().droneOrderSeconds);
        out.putDouble("chance", c().droneOrderChance);
        out.putDouble("perRange", c().droneOrderPerRange);
        out.putDouble("markup", c().droneMaxMarkup);
        out.putDouble("feePct", c().droneFeePct);
        out.putDouble("feeMax", c().droneFeeMax);
    }

    @Override
    public void handle(ServerPlayer p, CompoundTag a) {
        String title = "tcgshop.empire.sys.drones.name";
        if (!c().dronesEnabled) {
            PhoneApps.notice(p, "error", title, "tcgshop.cards.err.disabled");
            Empire.send(p);
            return;
        }
        ShopZones.Zone z = ShopPeak.ownShop(p, a);
        if (z == null) { Empire.send(p); return; }
        MinecraftServer s = p.getServer();
        StaffState st = StaffState.get(s);
        StaffState.ZoneStaff zs = st.zone(z.id);
        String op = a.getString("op");
        long price;
        switch (op) {
            case "hub" -> {
                if (zs.droneHub) { Empire.send(p); return; }
                price = c().droneHubPrice;
            }
            case "drone" -> {
                if (!zs.droneHub || zs.drones >= c().maxDrones) { Empire.send(p); return; }
                price = c().dronePrice;
            }
            case "range" -> {
                if (!zs.droneHub || zs.rangeLevel >= 4) { Empire.send(p); return; }
                price = c().droneRangePrice[zs.rangeLevel];
            }
            case "speed" -> {
                if (!zs.droneHub || zs.speedLevel >= 4) { Empire.send(p); return; }
                price = c().droneSpeedPrice[zs.speedLevel];
            }
            case "toggle" -> {
                if (zs.droneHub) {
                    zs.dronesOn = a.getBoolean("on");
                    st.setDirty();
                }
                Empire.send(p);
                return;
            }
            default -> { Empire.send(p); return; }
        }
        if (!ShopPeak.seen(p, a, price) || !StaffHub.pay(p, price, title)) return;
        switch (op) {
            case "hub" -> { zs.droneHub = true; zs.dronesOn = true; if (zs.drones < 1) zs.drones = 1; }
            case "drone" -> zs.drones++;
            case "range" -> zs.rangeLevel++;
            default -> zs.speedLevel++;
        }
        st.setDirty();
        PhoneApps.notice(p, "success", title, "tcgshop.drones.bought." + op, PriceService.format(price), zs.drones, range(zs), speed(zs));
        p.playNotifySound(SoundEvents.BEACON_POWER_SELECT, SoundSource.PLAYERS, 0.7f, 1.4f);
        TcgShop.LOGGER.info("[drones] {} bought {} for {} at {}", p.getGameProfile().getName(), op, price, z.id);
        Empire.send(p);
    }

    // ---------------------------------------------------------------- orders

    private record Slot(ShopDisplayBlockEntity be, int slot) {}

    /** Every droneOrderSeconds: maybe one phone order per shop with a free drone. */
    static void orders(MinecraftServer s) {
        if (!c().dronesEnabled) return;
        StaffState st = StaffState.get(s);
        long now = StaffHub.now(s);
        StaffHub.forEach(s, (w, z, zs) -> {
            if (!zs.droneHub || !zs.dronesOn || zs.flights.size() >= zs.drones || z.closed || z.dormant) return;
            if (w.random.nextDouble() >= c().droneOrderChance * (1 + c().droneOrderPerRange * zs.rangeLevel)) return;
            if (!ShopLife.zoneLoaded(w, z)) return;
            Slot pick = pickProduct(w, z);
            if (pick == null) return;
            long price = Math.max(1, pick.be().price(pick.slot()));
            ItemStack item = pick.be().removeItem(pick.slot(), 1);
            if (item.isEmpty()) return;
            int range = range(zs);
            int dist = 16 + (range > 16 ? w.random.nextInt(range - 15) : 0);
            StaffState.Delivery d = new StaffState.Delivery();
            d.item = item;
            d.price = price;
            d.fee = Math.max(0, Math.min(EmpireKit.mul(price, c().droneFeeMax), EmpireKit.mul(price, c().droneFeePct * dist / 64.0)));
            d.distance = dist;
            d.angle = w.random.nextDouble() * Math.PI * 2;
            long leg = Math.max(20, Math.round(dist / speed(zs) * 20));
            d.depart = now;
            d.arrive = now + leg;
            d.back = d.arrive + leg;
            zs.flights.add(d);
            st.setDirty();
            ShopZones.get(w).setDirty();
            launch(w, z, zs, d, true);
            for (ServerPlayer m : ShopZones.onlineManagers(s, z))
                if (m.serverLevel() == w && z.contains(m.blockPosition()))
                    m.displayClientMessage(Component.translatable("tcgshop.drones.order", item.getHoverName(), PriceService.format(price), dist)
                            .withStyle(ChatFormatting.AQUA), true);
        });
    }

    /** A random display product a phone customer would order (priced at most droneMaxMarkup x market), or null. */
    private static Slot pickProduct(ServerLevel w, ShopZones.Zone z) {
        List<Slot> out = new ArrayList<>();
        dev.tcgshop.events.Mods mods = dev.tcgshop.events.EventManager.mods(z);
        int half = z.size() / 2;
        int cx0 = (z.core.getX() - half) >> 4, cx1 = (z.core.getX() + half) >> 4, cz0 = (z.core.getZ() - half) >> 4, cz1 = (z.core.getZ() + half) >> 4;
        for (int cx = cx0; cx <= cx1; cx++)
            for (int cz = cz0; cz <= cz1; cz++) {
                LevelChunk ch = w.getChunkSource().getChunkNow(cx, cz);
                if (ch == null) continue;
                for (BlockEntity be : ch.getBlockEntities().values()) {
                    if (!(be instanceof ShopDisplayBlockEntity d) || d.isHome() || !z.contains(be.getBlockPos())) continue;
                    for (int i = 0; i < d.getContainerSize(); i++) {
                        ItemStack st = d.getItem(i);
                        if (st.isEmpty() || mods.isDisplayDisabled(d.getBlockPos(), i)) continue;
                        long market = Math.max(1, ShopServer.priceOf(st.copyWithCount(1), 1.0));
                        if (d.price(i) <= market * c().droneMaxMarkup) out.add(new Slot(d, i));
                    }
                }
            }
        return out.isEmpty() ? null : out.get(w.random.nextInt(out.size()));
    }

    // ---------------------------------------------------------------- flights

    /** Every second: deliveries that arrived pay, returning drones show up near the shop, drones that are back are free. */
    static void tick(MinecraftServer s) {
        StaffState st = StaffState.get(s);
        long now = StaffHub.now(s);
        for (Map.Entry<UUID, StaffState.ZoneStaff> e : st.all().entrySet()) {
            StaffState.ZoneStaff zs = e.getValue();
            if (zs.flights.isEmpty()) continue;
            ShopZones.Zone z = ShopPeak.find(s, e.getKey());
            for (Iterator<StaffState.Delivery> it = zs.flights.iterator(); it.hasNext(); ) {
                StaffState.Delivery d = it.next();
                if (z == null) {
                    if (now > d.back + 7 * StaffHub.DAY) { it.remove(); st.setDirty(); } // the shop is gone for good
                    continue;
                }
                ServerLevel w = StaffHub.levelOf(s, z);
                if (w == null) continue;
                if (!d.paid && now >= d.arrive) {
                    d.paid = true;
                    dev.tcgshop.shop.SalesHistory.prepare("", dev.tcgshop.shop.SalesHistory.CLERK_DRONE, "", "delivery"); // 1.3.5 (F4)
                    ShopServer.payFromNpc(w, z, d.item, d.price, z.core, ShopLife.zoneLoaded(w, z)); // unloaded: no register scan (would load chunks)
                    z.balance += d.fee;
                    z.revenue += d.fee;
                    dev.tcgshop.shop.SalesHistory.addTip(s, z, d.fee); // 1.3.5 (F4): the delivery fee is part of that sale's line
                    zs.delivered++;
                    zs.droneEarned = EmpireKit.sat(zs.droneEarned, EmpireKit.sat(d.price, d.fee));
                    st.setDirty();
                    ShopZones.get(w).setDirty();
                    ServerPlayer o = s.getPlayerList().getPlayer(z.owner);
                    if (o != null) o.displayClientMessage(Component.translatable("tcgshop.drones.delivered", d.item.getHoverName(), PriceService.format(d.price),
                            PriceService.format(d.fee)).withStyle(ChatFormatting.GREEN), true);
                }
                long legTicks = Math.max(1, d.back - d.arrive);
                long visTicks = Math.min(legTicks, Math.round(legTicks * Math.min(1.0, VISIBLE / Math.max(1, d.distance))));
                if (d.paid && !d.returnShown && now >= d.back - visTicks) {
                    d.returnShown = true;
                    if (ShopLife.zoneLoaded(w, z)) launch(w, z, zs, d, false);
                }
                if (now >= d.back) { it.remove(); st.setDirty(); }
            }
        }
    }

    /** Shows the visible part of a leg: outbound from the shop or the way back to it. */
    private static void launch(ServerLevel w, ShopZones.Zone z, StaffState.ZoneStaff zs, StaffState.Delivery d, boolean out) {
        double vis = Math.min(VISIBLE, d.distance);
        BlockPos top = z.core.above(3);
        Vec3 home = new Vec3(top.getX() + 0.5, top.getY() + 0.5, top.getZ() + 0.5);
        Vec3 far = home.add(Math.cos(d.angle) * vis, 10 + vis * 0.15, Math.sin(d.angle) * vis);
        int ticks = (int) Math.max(10, Math.round(vis / speed(zs) * 20));
        if (out) DroneEntity.launch(w, home, far, ticks, true);
        else DroneEntity.launch(w, far, home, ticks, false);
        w.playSound(null, out ? home.x : far.x, out ? home.y : far.y, out ? home.z : far.z, SoundEvents.BEE_LOOP, SoundSource.NEUTRAL, 0.6f, 1.6f);
    }
}
