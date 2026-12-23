package dev.tcgshop.delivery;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: one confirmed phone purchase on its way. {@link #decide} is the whole state machine (pure, see DeliverySelfTest);
 * Deliveries carries out what it says. The goods live here, and only here, until they are in the buyer's inventory.
 */
public final class DeliveryOrder {
    /** PARCEL = arrived, but the inventory was full: kept for the buyer and handed over as soon as there is room. */
    public enum State { PENDING, EN_ROUTE, PARCEL }

    public enum Act { NONE, COUNT, SPAWN, DRIVE, RECALL, RETRY, DROP, UNPACK }

    /** Everything a decision depends on. */
    public record Situation(boolean enabled, boolean online, boolean reachable, boolean busy, boolean courierHere, boolean slotFree, int maxAttempts,
                            int timeout) {}

    public final UUID id, owner;
    public final List<ItemStack> stacks = new ArrayList<>();
    /** Saved stacks that could not be read (a removed mod): kept as they are, so they come back with the mod. */
    final List<Tag> unreadable = new ArrayList<>();
    public final long cost;
    public State state = State.PENDING;
    /** Ticks until the next courier. */
    public int remaining;
    public int attempts;
    /** Ticks the current courier has been walking (not saved: a courier never outlives a restart). */
    int route;

    public DeliveryOrder(UUID id, UUID owner, long cost, int remaining) {
        this.id = id;
        this.owner = owner;
        this.cost = cost;
        this.remaining = remaining;
    }

    public static Act decide(State st, int remaining, int attempts, int route, Situation s) {
        if (!s.online) return st == State.EN_ROUTE ? Act.RECALL : Act.NONE;
        switch (st) {
            case PARCEL -> {
                return s.reachable ? Act.UNPACK : Act.NONE;
            }
            case PENDING -> {
                if (remaining > 0 && s.enabled) return Act.COUNT;
                if (!s.reachable) return Act.NONE; // dead or spectating: the goods wait
                if (!s.enabled || attempts >= s.maxAttempts) return s.busy ? Act.NONE : Act.DROP;
                return s.slotFree ? Act.SPAWN : Act.NONE;
            }
            default -> {
                if (!s.reachable) return Act.RECALL;
                if (!s.courierHere) return Act.RETRY; // removed or unloaded
                return route >= s.timeout && !s.busy ? Act.DROP : Act.DRIVE;
            }
        }
    }

    /** Total number of items. */
    public int count() {
        int n = 0;
        for (ItemStack s : stacks) n += s.getCount();
        return n;
    }

    public boolean empty() {
        return stacks.isEmpty();
    }

    /** `qty` single items of a catalog entry as normal stacks. */
    public static List<ItemStack> split(ItemStack item, int qty) {
        List<ItemStack> out = new ArrayList<>();
        int max = Math.max(1, item.getMaxStackSize());
        for (int left = qty; left > 0; left -= max) out.add(item.copyWithCount(Math.min(max, left)));
        return out;
    }

    /**
     * Moves as much as fits from `goods` into the inventory slots (first onto equal stacks, then into empty slots). What is
     * moved leaves `goods` in the same call; what does not fit stays there. Nothing is ever dropped. Returns the items moved.
     */
    public static int insert(List<ItemStack> slots, List<ItemStack> goods) {
        int moved = 0;
        for (ItemStack g : goods) {
            for (int pass = 0; pass < 2; pass++)
                for (int i = 0; i < slots.size() && !g.isEmpty(); i++) {
                    ItemStack in = slots.get(i);
                    if (pass == 0) {
                        if (in.isEmpty() || !ItemStack.isSameItemSameComponents(in, g)) continue;
                        int n = Math.min(g.getCount(), in.getMaxStackSize() - in.getCount());
                        if (n <= 0) continue;
                        in.grow(n);
                        in.setPopTime(5);
                        g.shrink(n);
                        moved += n;
                    } else if (in.isEmpty()) {
                        ItemStack put = g.split(g.getMaxStackSize());
                        put.setPopTime(5);
                        moved += put.getCount();
                        slots.set(i, put);
                    }
                }
        }
        goods.removeIf(ItemStack::isEmpty);
        return moved;
    }

    CompoundTag write(HolderLookup.Provider reg) {
        CompoundTag c = new CompoundTag();
        c.putUUID("id", id);
        c.putUUID("owner", owner);
        c.putLong("cost", cost);
        c.putInt("left", remaining);
        c.putInt("tries", attempts);
        // no courier survives a restart: an order on its way is saved as waiting
        c.putBoolean("parcel", state == State.PARCEL);
        ListTag l = new ListTag();
        for (ItemStack s : stacks) if (!s.isEmpty()) l.add(s.save(reg));
        l.addAll(unreadable);
        c.put("goods", l);
        return c;
    }

    @Nullable
    static DeliveryOrder read(CompoundTag c, HolderLookup.Provider reg) {
        if (!c.hasUUID("id") || !c.hasUUID("owner")) return null;
        DeliveryOrder o = new DeliveryOrder(c.getUUID("id"), c.getUUID("owner"), c.getLong("cost"), Math.max(0, c.getInt("left")));
        o.attempts = c.getInt("tries");
        o.state = c.getBoolean("parcel") ? State.PARCEL : State.PENDING;
        ListTag l = c.getList("goods", Tag.TAG_COMPOUND);
        for (Tag t : l) ItemStack.parse(reg, t).filter(s -> !s.isEmpty()).ifPresentOrElse(o.stacks::add, () -> o.unreadable.add(t));
        return o;
    }
}
