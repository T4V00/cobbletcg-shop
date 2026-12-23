package dev.tcgshop.compat;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 1.5.0: integration with Curios (top.theillusivec4, NeoForge only) via reflection, no compile dependency. Queried
 * through {@link AccessoriesCompat}, so an item in a Curios slot counts exactly like one in an Accessories slot.
 * Verified against curios-neoforge 9.6.1 (CuriosApi.getCuriosInventory, ICuriosItemHandler.findCurios/getStacksHandler/
 * setEquippedCurio, SlotResult, SlotContext).
 */
public final class CuriosCompat {
    /** 1.5.0: prefix of a Curios slot id in {@link AccessoriesCompat.Taken#slot()} ('|' never appears in an Accessories slot name). */
    static final String PREFIX = "curios|";
    private static Method getInventory, findCurios, stacksHandler, getStacks, slotCount, stackIn, setEquipped, resultStack, resultContext, ctxId, ctxIndex;
    private static boolean tried;

    private CuriosCompat() {}

    private static boolean init() {
        if (!tried) {
            tried = true;
            // 1.5.0: real Curios on NeoForge only. With Accessories' compat layer the Curios API is a view of the
            // Accessories slots (Fabric shim or NeoForge cclayer), which AccessoriesCompat already reads.
            if ("neoforge".equals(Platform.INSTANCE.loader()) && Platform.INSTANCE.isModLoaded("curios")
                    && !Platform.INSTANCE.isModLoaded("accessories_compat_layer") && !Platform.INSTANCE.isModLoaded("cclayer")) {
                try {
                    Class<?> api = Class.forName("top.theillusivec4.curios.api.CuriosApi");
                    getInventory = api.getMethod("getCuriosInventory", LivingEntity.class);
                    Class<?> handler = Class.forName("top.theillusivec4.curios.api.type.capability.ICuriosItemHandler");
                    findCurios = handler.getMethod("findCurios", Item.class);
                    stacksHandler = handler.getMethod("getStacksHandler", String.class);
                    getStacks = Class.forName("top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler").getMethod("getStacks");
                    Class<?> dyn = Class.forName("top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler");
                    slotCount = dyn.getMethod("getSlots");
                    stackIn = dyn.getMethod("getStackInSlot", int.class);
                    setEquipped = handler.getMethod("setEquippedCurio", String.class, int.class, ItemStack.class);
                    Class<?> result = Class.forName("top.theillusivec4.curios.api.SlotResult");
                    resultStack = result.getMethod("stack");
                    resultContext = result.getMethod("slotContext");
                    Class<?> ctx = Class.forName("top.theillusivec4.curios.api.SlotContext");
                    ctxId = ctx.getMethod("identifier");
                    ctxIndex = ctx.getMethod("index");
                } catch (Throwable t) {
                    TcgShop.LOGGER.warn("Could not link with Curios", t);
                    getInventory = null;
                }
            }
        }
        return getInventory != null;
    }

    private static Object handler(LivingEntity entity) throws Exception {
        Optional<?> inv = (Optional<?>) getInventory.invoke(null, entity);
        return inv == null || inv.isEmpty() ? null : inv.get();
    }

    /** 1.5.0: equipped stacks of that item in Curios slots (live, cosmetic slots excluded by findCurios). */
    static List<ItemStack> equipped(LivingEntity entity, Item item) {
        List<ItemStack> out = new ArrayList<>();
        if (entity == null || !init()) return out;
        try {
            Object h = handler(entity);
            if (h == null) return out;
            for (Object r : (List<?>) findCurios.invoke(h, item)) {
                ItemStack st = (ItemStack) resultStack.invoke(r);
                if (st != null && !st.isEmpty()) out.add(st);
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 1.5.0: takes every equipped stack of that item out of its Curios slot (slot id is prefixed with {@link #PREFIX}). */
    static List<AccessoriesCompat.Taken> take(LivingEntity entity, Item item) {
        List<AccessoriesCompat.Taken> out = new ArrayList<>();
        if (entity == null || !init()) return out;
        try {
            Object h = handler(entity);
            if (h == null) return out;
            for (Object r : (List<?>) findCurios.invoke(h, item)) {
                ItemStack live = (ItemStack) resultStack.invoke(r);
                if (live == null || live.isEmpty()) continue;
                ItemStack copy = live.copy();
                String slot = "";
                int index = -1;
                try {
                    Object ctx = resultContext.invoke(r);
                    String id = (String) ctxId.invoke(ctx);
                    int i = (Integer) ctxIndex.invoke(ctx);
                    setEquipped.invoke(h, id, i, ItemStack.EMPTY);
                    slot = PREFIX + id;
                    index = i;
                } catch (Throwable t) {
                    live.setCount(0); // same fallback as Accessories: empty the live stack, give it back to the inventory
                }
                out.add(new AccessoriesCompat.Taken(slot, index, copy));
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    /** 1.5.0: puts a stack back into that Curios slot if it is empty. False when it could not (then use the inventory). */
    static boolean putBack(LivingEntity entity, String slot, int index, ItemStack stack) {
        if (entity == null || slot == null || !slot.startsWith(PREFIX) || index < 0 || !init()) return false;
        String id = slot.substring(PREFIX.length());
        try {
            Object h = handler(entity);
            if (h == null) return false;
            // 1.5.0: findCurio skips empty slots, so read the slot through its stacks handler
            Optional<?> type = (Optional<?>) stacksHandler.invoke(h, id);
            if (type == null || type.isEmpty()) return false; // slot type no longer exists
            Object stacks = getStacks.invoke(type.get());
            if (index >= (Integer) slotCount.invoke(stacks)) return false;
            ItemStack there = (ItemStack) stackIn.invoke(stacks, index);
            if (there != null && !there.isEmpty()) return false;
            setEquipped.invoke(h, id, index, stack);
            return true;
        } catch (Throwable t) {
            return false;
        }
    }
}
