package dev.tcgshop.bandolier;

import dev.masterball.api.platform.Net;
import dev.tcgshop.TcgShop;
import dev.tcgshop.compat.AccessoriesCompat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.Rarity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 2.3.0: the Ball Bandolier (tcgshop:ball_bandolier): a leather strap that stores MASSIVE amounts of Poke Balls, one
 * place per ball type, up to {@link BandolierConfig#maxPerType} (300) each. The contents live in the data component
 * tcgshop:bandolier ({@link BandolierData}), never in vanilla slots, so counts above 64 are fine.
 * <ul>
 *   <li>Accepted: every item of the #cobblemon:poke_balls tag and every subclass of Cobblemon's PokeBallItem (modded
 *       balls), as plain stacks (a renamed / customised ball stays an item so nothing is lost).</li>
 *   <li>Open: right-click it, or the "Open Ball Bandolier" key (U) while it is equipped in an Accessories slot or in the
 *       inventory. Sneak + right-click toggles ground pickup.</li>
 *   <li>Ground pickup (mixin.BandolierPickupMixin): ball item entities (also the balls of failed captures) go into a
 *       carried bandolier first, respecting the cap.</li>
 *   <li>Inventory: balls on the cursor clicked onto the bandolier go in; the bandolier on the cursor right-clicked onto a
 *       ball stack takes it (like a bundle).</li>
 *   <li>Everything is server-authoritative ({@link #act}): counts are re-validated, the take is limited to the free room of
 *       the inventory, nothing can go negative or past the cap.</li>
 * </ul>
 */
public final class BallBandolier {
    private BallBandolier() {}

    public static final DataComponentType<BandolierData> DATA = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "bandolier"),
            DataComponentType.<BandolierData>builder().persistent(BandolierData.CODEC).networkSynchronized(BandolierData.PACKET_CODEC.cast()).build());

    public static final Item ITEM = Registry.register(BuiltInRegistries.ITEM,
            ResourceKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "ball_bandolier")),
            new BallBandolierItem(new Item.Properties().stacksTo(1).rarity(Rarity.UNCOMMON).component(DATA, BandolierData.EMPTY)));

    /** Cobblemon's Poke Ball tag (also holds #cobblemon:ancient_poke_balls). */
    public static final TagKey<Item> POKE_BALLS = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_balls"));
    private static final String POKE_BALL_CLASS = "com.cobblemon.mod.common.item.PokeBallItem";
    private static final Map<Class<?>, Boolean> CLASS_IS_BALL = new ConcurrentHashMap<>();

    /** Forces the static registration above (TcgItems.init). */
    public static void init() {}

    private static boolean registered;

    /** TcgShop.init: payloads + config. */
    public static void register() {
        if (registered) return;
        registered = true;
        BandolierConfig.load();
        Net.INSTANCE.s2c(BandolierPayloads.State.ID, BandolierPayloads.State.CODEC);
        Net.INSTANCE.c2s(BandolierPayloads.Act.ID, BandolierPayloads.Act.CODEC);
        Net.INSTANCE.receive(BandolierPayloads.Act.ID, (pl, player) -> player.server.execute(() -> {
            try {
                act(player, pl.data());
            } catch (RuntimeException ex) {
                TcgShop.LOGGER.warn("[bandolier] action failed: {}", ex.toString());
            }
        }));
    }

    public static int cap() {
        return BandolierConfig.INSTANCE.cap();
    }

    // ------------------------------------------------------------------ balls

    public static boolean isBallItem(@Nullable Item item) {
        if (item == null || item == Items.AIR || item == ITEM) return false;
        if (item.builtInRegistryHolder().is(POKE_BALLS)) return true;
        return CLASS_IS_BALL.computeIfAbsent(item.getClass(), c -> {
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass())
                if (k.getName().equals(POKE_BALL_CLASS)) return true;
            return false;
        });
    }

    /** A stack the bandolier takes: a ball with no custom data (name, enchantments...), so storing it loses nothing. */
    public static boolean accepts(@Nullable ItemStack st) {
        return st != null && !st.isEmpty() && isBallItem(st.getItem()) && st.getComponentsPatch().isEmpty();
    }

    public static String key(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    @Nullable
    public static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id == null ? "" : id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return null;
        Item it = BuiltInRegistries.ITEM.get(rl);
        return it == Items.AIR ? null : it;
    }

    /** Every ball the game knows: the tag order first (Poke, apricorn, Great, Ultra...), then other PokeBallItem subclasses. */
    public static List<String> allBallIds() {
        Set<String> out = new LinkedHashSet<>();
        for (Holder<Item> h : BuiltInRegistries.ITEM.getTagOrEmpty(POKE_BALLS)) out.add(key(h.value()));
        for (Item it : BuiltInRegistries.ITEM) if (isBallItem(it)) out.add(key(it));
        return new ArrayList<>(out);
    }

    // ------------------------------------------------------------------ finding the bandolier

    public static boolean isBandolier(@Nullable ItemStack st) {
        return st != null && !st.isEmpty() && st.is(ITEM);
    }

    public static BandolierData data(ItemStack st) {
        BandolierData d = st.get(DATA);
        return d == null ? BandolierData.EMPTY : d;
    }

    /** Every bandolier the player carries: Accessories / Curios slots first, then the hands and the inventory (live stacks). */
    public static List<ItemStack> carried(Player p) {
        List<ItemStack> out = new ArrayList<>();
        for (ItemStack st : AccessoriesCompat.equipped(p, ITEM)) if (isBandolier(st)) out.add(st);
        Inventory inv = p.getInventory();
        addIf(out, inv.getSelected());
        addIf(out, inv.offhand.get(0));
        for (ItemStack st : inv.items) addIf(out, st);
        return out;
    }

    private static void addIf(List<ItemStack> out, ItemStack st) {
        if (!isBandolier(st)) return;
        for (ItemStack o : out) if (o == st) return;
        out.add(st);
    }

    /** The bandolier the screen works on: the one in a hand, else the equipped one, else the first in the inventory. */
    public static ItemStack find(Player p) {
        Inventory inv = p.getInventory();
        if (isBandolier(inv.getSelected())) return inv.getSelected();
        if (isBandolier(inv.offhand.get(0))) return inv.offhand.get(0);
        List<ItemStack> all = carried(p);
        return all.isEmpty() ? ItemStack.EMPTY : all.get(0);
    }

    // ------------------------------------------------------------------ screen

    public static void open(ServerPlayer p) {
        ItemStack b = find(p);
        if (b.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.none").withStyle(ChatFormatting.RED), true);
            return;
        }
        sendState(p, b, true);
    }

    static void sendState(ServerPlayer p, ItemStack b, boolean open) {
        if (!Net.INSTANCE.canSend(p, BandolierPayloads.State.ID)) return;
        BandolierData d = data(b);
        CompoundTag t = new CompoundTag();
        CompoundTag balls = new CompoundTag();
        for (Map.Entry<String, Integer> e : d.balls().entrySet()) balls.putInt(e.getKey(), e.getValue());
        t.put("balls", balls);
        t.putBoolean("auto", d.autoPickup());
        t.putInt("cap", cap());
        t.putBoolean("ground", BandolierConfig.INSTANCE.groundPickup);
        ListTag types = new ListTag();
        for (String id : allBallIds()) types.add(StringTag.valueOf(id));
        t.put("types", types);
        t.putBoolean("open", open);
        Net.INSTANCE.send(p, new BandolierPayloads.State(t));
    }

    /**
     * Client actions: open; take {id, n: "stack" | "all" | "one"}; deposit {slot, all}; deposit_all {hotbar}; hold {id};
     * auto. Answers with the new state (refresh only).
     */
    public static void act(ServerPlayer p, CompoundTag d) {
        String a = d.getString("a");
        if (a.equals("open")) {
            open(p);
            return;
        }
        ItemStack b = find(p);
        if (b.isEmpty()) {
            p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.none").withStyle(ChatFormatting.RED), true);
            return;
        }
        switch (a) {
            case "take" -> take(p, b, d.getString("id"), d.getString("n"));
            case "deposit" -> depositSlot(p, b, d.getInt("slot"), d.getBoolean("all"));
            case "deposit_all" -> depositAll(p, b, d.getBoolean("hotbar"));
            case "hold" -> hold(p, b, d.getString("id"));
            case "auto" -> toggleAuto(p, b);
            default -> { return; }
        }
        sendState(p, b, false);
    }

    static void toggleAuto(Player p, ItemStack b) {
        BandolierData d = data(b);
        b.set(DATA, d.withAutoPickup(!d.autoPickup()));
        p.displayClientMessage(Component.translatable(d.autoPickup() ? "tcgshop.bandolier.msg.auto_off" : "tcgshop.bandolier.msg.auto_on")
                .withStyle(d.autoPickup() ? ChatFormatting.GRAY : ChatFormatting.GREEN), true);
        sound(p, SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, d.autoPickup() ? 0.8f : 1.3f);
    }

    /** Free room for that exact stack in the 36 main slots (never more than {@link Inventory#add} will place). */
    static int room(Inventory inv, ItemStack like) {
        long room = 0;
        int max = like.getMaxStackSize();
        for (ItemStack st : inv.items) {
            if (st.isEmpty()) room += max;
            else if (ItemStack.isSameItemSameComponents(st, like)) room += Math.max(0, Math.min(max, st.getMaxStackSize()) - st.getCount());
        }
        return (int) Math.min(Integer.MAX_VALUE, room);
    }

    static void take(ServerPlayer p, ItemStack b, String id, String mode) {
        Item item = item(id);
        if (item == null) return;
        BandolierData d = data(b);
        int stored = d.count(id);
        int max = new ItemStack(item).getMaxStackSize();
        int want = switch (mode) {
            case "one" -> 1;
            case "all" -> stored;
            default -> max;
        };
        int n = BandolierMath.withdrawable(stored, want);
        if (n <= 0) return;
        ItemStack give = new ItemStack(item, 1);
        n = Math.min(n, room(p.getInventory(), give));
        if (n <= 0) {
            p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.inv_full").withStyle(ChatFormatting.RED), true);
            return;
        }
        give.setCount(n);
        p.getInventory().add(give);
        int taken = n - give.getCount();
        if (taken <= 0) return;
        b.set(DATA, d.add(id, -taken, cap()));
        sound(p, SoundEvents.BUNDLE_REMOVE_ONE, 0.6f, 1.1f);
    }

    static void depositSlot(ServerPlayer p, ItemStack b, int slot, boolean all) {
        Inventory inv = p.getInventory();
        if (!validSlot(slot)) return;
        ItemStack st = inv.getItem(slot);
        if (!accepts(st)) return;
        Item item = st.getItem();
        int moved = 0;
        if (all) {
            for (int s = 0; s < 36; s++) moved += depositFrom(inv, s, b, item);
            moved += depositFrom(inv, Inventory.SLOT_OFFHAND, b, item);
        } else moved = depositFrom(inv, slot, b, item);
        afterDeposit(p, moved, item);
    }

    static void depositAll(ServerPlayer p, ItemStack b, boolean hotbar) {
        Inventory inv = p.getInventory();
        int moved = 0;
        for (int s = hotbar ? 0 : 9; s < 36; s++) {
            ItemStack st = inv.getItem(s);
            if (accepts(st)) moved += depositFrom(inv, s, b, st.getItem());
        }
        if (hotbar && accepts(inv.getItem(Inventory.SLOT_OFFHAND))) moved += depositFrom(inv, Inventory.SLOT_OFFHAND, b, inv.getItem(Inventory.SLOT_OFFHAND).getItem());
        afterDeposit(p, moved, null);
    }

    private static boolean validSlot(int slot) {
        return (slot >= 0 && slot < 36) || slot == Inventory.SLOT_OFFHAND;
    }

    /** Moves balls of that item from one slot into the bandolier (up to the cap). Returns how many moved. */
    private static int depositFrom(Inventory inv, int slot, ItemStack b, Item item) {
        ItemStack st = inv.getItem(slot);
        if (!accepts(st) || !st.is(item)) return 0;
        String id = key(item);
        BandolierData d = data(b);
        int n = BandolierMath.acceptable(d.count(id), st.getCount(), cap());
        if (n <= 0) return 0;
        st.shrink(n);
        if (st.isEmpty()) inv.setItem(slot, ItemStack.EMPTY);
        b.set(DATA, d.add(id, n, cap()));
        inv.setChanged();
        return n;
    }

    private static void afterDeposit(ServerPlayer p, int moved, @Nullable Item item) {
        if (moved > 0) {
            sound(p, SoundEvents.BUNDLE_INSERT, 0.6f, 1f);
            p.displayClientMessage(item == null
                    ? Component.translatable("tcgshop.bandolier.msg.stored_all", moved).withStyle(ChatFormatting.GREEN)
                    : Component.translatable("tcgshop.bandolier.msg.stored", moved, item.getDescription()).withStyle(ChatFormatting.GREEN), true);
        } else p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.full").withStyle(ChatFormatting.YELLOW), true);
    }

    /** Puts a stack of that ball in the main hand; what was there goes to a free inventory slot. */
    static void hold(ServerPlayer p, ItemStack b, String id) {
        Item item = item(id);
        if (item == null) return;
        BandolierData d = data(b);
        int stored = d.count(id);
        if (stored <= 0) return;
        Inventory inv = p.getInventory();
        int sel = inv.selected;
        if (!Inventory.isHotbarSlot(sel)) return;
        ItemStack cur = inv.getItem(sel);
        ItemStack fresh = new ItemStack(item);
        int max = fresh.getMaxStackSize();
        int n;
        if (cur.isEmpty()) {
            n = BandolierMath.withdrawable(stored, max);
            fresh.setCount(n);
            inv.setItem(sel, fresh);
        } else if (ItemStack.isSameItemSameComponents(cur, fresh)) {
            n = BandolierMath.withdrawable(stored, max - cur.getCount());
            if (n <= 0) return;
            cur.grow(n);
        } else {
            int free = -1;
            for (int s = 0; s < 36; s++) if (s != sel && inv.items.get(s).isEmpty()) { free = s; break; }
            if (free < 0) {
                p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.inv_full").withStyle(ChatFormatting.RED), true);
                return;
            }
            n = BandolierMath.withdrawable(stored, max);
            fresh.setCount(n);
            inv.setItem(free, cur); // the same stack object moves (also when it is this bandolier: b stays valid)
            inv.setItem(sel, fresh);
        }
        b.set(DATA, d.add(id, -n, cap()));
        inv.setChanged();
        sound(p, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6f, 1.2f);
        p.displayClientMessage(Component.translatable("tcgshop.bandolier.msg.hold", n, item.getDescription()).withStyle(ChatFormatting.AQUA), true);
    }

    // ------------------------------------------------------------------ ground pickup

    /**
     * Server: a ball item entity touching the player goes into carried bandoliers with ground pickup on (cap respected).
     * Returns true when the whole stack was taken (the caller cancels the vanilla pickup); otherwise the entity keeps the
     * rest and vanilla picks that up as usual.
     */
    public static boolean pickup(ItemEntity e, Player p) {
        if (!(p instanceof ServerPlayer sp) || !BandolierConfig.INSTANCE.groundPickup || sp.isSpectator()) return false;
        ItemStack st = e.getItem();
        if (!accepts(st)) return false;
        List<ItemStack> bands = carried(sp);
        if (bands.isEmpty()) return false;
        Item item = st.getItem();
        String id = key(item);
        int left = st.getCount(), taken = 0;
        for (ItemStack b : bands) {
            BandolierData d = data(b);
            if (!d.autoPickup()) continue;
            int n = BandolierMath.acceptable(d.count(id), left, cap());
            if (n <= 0) continue;
            b.set(DATA, d.add(id, n, cap()));
            left -= n;
            taken += n;
            if (left <= 0) break;
        }
        if (taken <= 0) return false;
        sp.awardStat(Stats.ITEM_PICKED_UP.get(item), taken);
        if (left <= 0) {
            sp.take(e, taken);
            sp.onItemPickup(e);
            e.discard();
        } else e.setItem(st.copyWithCount(left));
        float vol = (float) Math.max(0, Math.min(1, BandolierConfig.INSTANCE.pickupSoundVolume));
        if (vol > 0) sp.level().playSound(null, sp.getX(), sp.getY(), sp.getZ(), SoundEvents.BUNDLE_INSERT, SoundSource.PLAYERS,
                vol, 0.9f + sp.getRandom().nextFloat() * 0.3f);
        return left <= 0;
    }

    private static void sound(Player p, SoundEvent s, float vol, float pitch) {
        p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, vol, pitch);
    }
}
