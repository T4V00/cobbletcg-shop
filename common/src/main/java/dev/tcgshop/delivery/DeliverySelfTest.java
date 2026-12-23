package dev.tcgshop.delivery;

import dev.tcgshop.TcgShop;
import dev.tcgshop.delivery.DeliveryOrder.Act;
import dev.tcgshop.delivery.DeliveryOrder.Situation;
import dev.tcgshop.delivery.DeliveryOrder.State;
import dev.tcgshop.entity.CourierEntity;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.item.TcgItems;
import dev.tcgshop.shop.ShopCoreSelfTest;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.4.0 selftest "deliveries": the order state machine, saving (goods of a removed mod included), the insertion into a full /
 * half-full / free inventory (no item lost or made), the hand-over of a real order to a player and the fallback without a
 * courier, and that couriers are not saved and shrug off /kill. Nothing of it stays in the world.
 */
public final class DeliverySelfTest {
    private DeliverySelfTest() {}

    public static String run(ServerLevel w) {
        List<String> bad = new ArrayList<>();
        try {
            machine(bad);
            insertion(bad);
            saving(w, bad);
            handOver(w, bad);
            courier(w, bad);
        } catch (Throwable t) {
            TcgShop.LOGGER.error("[selftest] deliveries", t);
            bad.add(t.toString());
        }
        for (String b : bad) TcgShop.LOGGER.warn("[selftest] deliveries FAIL: {}", b);
        return bad.isEmpty() ? "OK (machine, saving, insertion, hand-over, courier)" : "FAIL (" + bad.size() + "): " + String.join("; ", bad);
    }

    private static Situation sit(boolean enabled, boolean online, boolean reachable, boolean busy, boolean courier, boolean slot) {
        return new Situation(enabled, online, reachable, busy, courier, slot, 3, 900);
    }

    private static void expect(List<String> bad, String what, Act want, State st, int left, int tries, int route, Situation s) {
        Act a = DeliveryOrder.decide(st, left, tries, route, s);
        if (a != want) bad.add(what + ": " + a + ", expected " + want);
    }

    private static void machine(List<String> bad) {
        Situation ok = sit(true, true, true, false, true, true);
        expect(bad, "waiting", Act.COUNT, State.PENDING, 1200, 0, 0, ok);
        expect(bad, "offline: the clock stops", Act.NONE, State.PENDING, 1200, 0, 0, sit(true, false, false, false, false, false));
        expect(bad, "due", Act.SPAWN, State.PENDING, 0, 0, 0, ok);
        expect(bad, "due but dead or spectating", Act.NONE, State.PENDING, 0, 0, 0, sit(true, true, false, false, false, true));
        expect(bad, "due, six couriers already", Act.NONE, State.PENDING, 0, 0, 0, sit(true, true, true, false, false, false));
        expect(bad, "due while busy: comes and waits", Act.SPAWN, State.PENDING, 0, 0, 0, sit(true, true, true, true, false, true));
        expect(bad, "no ground three times", Act.DROP, State.PENDING, 0, 3, 0, ok);
        expect(bad, "drop-off waits for a busy player", Act.NONE, State.PENDING, 0, 3, 0, sit(true, true, true, true, false, true));
        expect(bad, "turned off in the config", Act.DROP, State.PENDING, 600, 0, 0, sit(false, true, true, false, false, true));
        expect(bad, "walking", Act.DRIVE, State.EN_ROUTE, 0, 0, 100, ok);
        expect(bad, "courier gone (/kill, unloaded, other dimension)", Act.RETRY, State.EN_ROUTE, 0, 0, 100, sit(true, true, true, false, false, true));
        expect(bad, "buyer died on the way", Act.RECALL, State.EN_ROUTE, 0, 0, 100, sit(true, true, false, false, true, true));
        expect(bad, "buyer left on the way", Act.RECALL, State.EN_ROUTE, 0, 0, 100, sit(true, false, false, false, false, true));
        expect(bad, "blocked for too long", Act.DROP, State.EN_ROUTE, 0, 0, 900, ok);
        expect(bad, "too long, but the buyer is busy", Act.DRIVE, State.EN_ROUTE, 0, 0, 900, sit(true, true, true, true, true, true));
        expect(bad, "parcel", Act.UNPACK, State.PARCEL, 0, 0, 0, ok);
        expect(bad, "parcel, offline", Act.NONE, State.PARCEL, 0, 0, 0, sit(true, false, false, false, false, true));
        expect(bad, "parcel, dead", Act.NONE, State.PARCEL, 0, 0, 0, sit(true, true, false, false, false, true));
    }

    private static int count(List<ItemStack> l) {
        int n = 0;
        for (ItemStack s : l) n += s.getCount();
        return n;
    }

    private static void insertion(List<String> bad) {
        List<ItemStack> split = DeliveryOrder.split(new ItemStack(Items.PAPER), 64);
        if (split.size() != 1 || count(split) != 64) bad.add("64 paper split into " + split.size());
        split = DeliveryOrder.split(new ItemStack(TcgItems.TCG_PHONE), 5);
        if (split.size() != 5 || count(split) != 5) bad.add("5 phones split into " + split.size() + " stacks / " + count(split));
        // free, half full (merging) and full inventories: what goes in + what stays = what there was
        for (int used : new int[]{0, 30, 35, 36})
            for (int qty : new int[]{1, 64, 200}) {
                NonNullList<ItemStack> inv = NonNullList.withSize(36, ItemStack.EMPTY);
                for (int i = 0; i < used; i++) inv.set(i, i == 0 ? new ItemStack(Items.PAPER, 60) : new ItemStack(Items.STONE, 64));
                int had = count(inv);
                List<ItemStack> goods = DeliveryOrder.split(new ItemStack(Items.PAPER), qty);
                int moved = DeliveryOrder.insert(inv, goods);
                int room = (36 - used) * 64 + (used > 0 ? 4 : 0);
                if (moved != Math.min(qty, room)) bad.add("moved " + moved + " of " + qty + " with " + used + " slots used");
                if (count(inv) != had + moved || count(goods) != qty - moved) bad.add("items lost or made: " + qty + " into " + used);
                for (ItemStack s : inv) if (s.getCount() > s.getMaxStackSize()) bad.add("overfull stack");
            }
    }

    private static void saving(ServerLevel w, List<String> bad) {
        var reg = w.registryAccess();
        Deliveries d = new Deliveries();
        DeliveryOrder a = new DeliveryOrder(UUID.randomUUID(), UUID.randomUUID(), 1234, 777), b = new DeliveryOrder(UUID.randomUUID(), a.owner, 5, 0);
        a.stacks.addAll(DeliveryOrder.split(new ItemStack(Items.PAPER), 130));
        a.state = State.EN_ROUTE; // the server stops with the courier on its way
        a.attempts = 2;
        b.stacks.add(new ItemStack(TcgItems.MOP));
        b.state = State.PARCEL;
        CompoundTag gone = new CompoundTag();
        gone.putString("id", "no_such_mod:thing");
        gone.putInt("count", 3);
        b.unreadable.add(gone);
        d.addForTest(a);
        d.addForTest(b);
        Deliveries r = Deliveries.fromNbt(d.save(new CompoundTag(), reg), reg);
        List<DeliveryOrder> l = r.of(a.owner);
        if (l.size() != 2) {
            bad.add("saved 2 orders, read " + l.size());
            return;
        }
        DeliveryOrder x = l.get(0), y = l.get(1);
        if (!x.id.equals(a.id) || x.state != State.PENDING || x.remaining != 777 || x.attempts != 2 || x.cost != 1234 || x.count() != 130) bad.add("order changed by saving");
        if (y.state != State.PARCEL || y.count() != 1 || y.unreadable.size() != 1) bad.add("parcel changed by saving");
        ListTag g = y.write(reg).getList("goods", Tag.TAG_COMPOUND);
        if (g.size() != 2 || !g.contains(gone)) bad.add("goods of a removed mod lost");
        CompoundTag junk = new CompoundTag();
        ListTag jl = new ListTag();
        jl.add(new CompoundTag());
        junk.put("orders", jl);
        junk.put("x", StringTag.valueOf("y"));
        if (!Deliveries.fromNbt(junk, reg).of(a.owner).isEmpty()) bad.add("broken entry read as an order");
    }

    private static void handOver(ServerLevel w, List<String> bad) {
        ServerPlayer p = ShopCoreSelfTest.fakePlayer(w, UUID.randomUUID(), "selftest_buyer");
        Deliveries d = new Deliveries();
        DeliveryOrder o = new DeliveryOrder(UUID.randomUUID(), p.getUUID(), 0, 0);
        o.stacks.addAll(DeliveryOrder.split(new ItemStack(Items.PAPER), 100));
        d.addForTest(o);
        // a full inventory except for one slot: 64 go in, 36 are kept
        for (int i = 0; i < 35; i++) p.getInventory().items.set(i, new ItemStack(Items.STONE, 64));
        d.handOver(o, p, null);
        if (p.getInventory().countItem(Items.PAPER) != 64 || o.count() != 36 || o.state != State.PARCEL || !d.holds(o)) bad.add("full inventory: "
                + p.getInventory().countItem(Items.PAPER) + " handed over, " + o.count() + " kept, " + o.state);
        if (d.unpack(o, p) != 0 || p.getInventory().countItem(Items.PAPER) != 64) bad.add("unpacked into a full inventory");
        p.getInventory().items.set(0, ItemStack.EMPTY);
        if (d.unpack(o, p) != 36 || p.getInventory().countItem(Items.PAPER) != 100 || d.holds(o)) bad.add("the rest of the parcel was not handed over once");
        if (d.unpack(o, p) != 0 || p.getInventory().countItem(Items.PAPER) != 100) bad.add("an order was handed over twice");
    }

    private static void courier(ServerLevel w, List<String> bad) {
        if (TcgEntities.COURIER.canSerialize()) bad.add("couriers would be saved with the world");
        CourierEntity a = TcgEntities.COURIER.create(w), b = TcgEntities.COURIER.create(w);
        if (a == null || b == null) {
            bad.add("courier not created");
            return;
        }
        a.prepare(UUID.randomUUID(), java.util.Set.of());
        b.prepare(a.buyer(), java.util.Set.of(a.getName().getString()));
        if (a.getName().getString().equals(b.getName().getString())) bad.add("two couriers with the same name");
        if (a.hurt(w.damageSources().generic(), 1000) || a.isDeadOrDying()) bad.add("a courier was hurt");
        a.kill();
        if (!a.isRemoved() || a.isDeadOrDying()) bad.add("/kill does not simply remove a courier");
        b.discard();
    }
}
