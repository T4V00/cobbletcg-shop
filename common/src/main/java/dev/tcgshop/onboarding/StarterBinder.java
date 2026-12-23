package dev.tcgshop.onboarding;

import dev.masterball.api.platform.Platform;
import dev.tcgshop.TcgShop;
import dev.tcgshop.collection.BinderTag;
import dev.tcgshop.collection.CollectionService;
import dev.tcgshop.compat.AccessoriesCompat;
import dev.tcgshop.item.TcgItems;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import java.lang.reflect.Method;

/**
 * Starter binder put straight into an Accessories slot (both binders are tagged for the belt/charm slots in
 * data/accessories/tags), via reflection so there is no compile-time dependency. Without Accessories, or if no slot
 * takes it, it goes to the inventory.
 * 2.1.0: new players start with a General Binder (unlimited, holds the whole collection) already bound to them,
 * instead of the 25-pocket Personal Binder of 1.0.
 */
public final class StarterBinder {
    private static Method get, equip;
    private static boolean tried;

    private StarterBinder() {}

    private static boolean init() {
        if (!tried) {
            tried = true;
            if (Platform.INSTANCE.isModLoaded("accessories")) {
                try {
                    Class<?> cap = Class.forName("io.wispforest.accessories.api.AccessoriesCapability");
                    get = cap.getMethod("get", LivingEntity.class);
                    equip = cap.getMethod("equipAccessory", ItemStack.class, boolean.class);
                } catch (Throwable t) {
                    TcgShop.LOGGER.warn("Could not link with Accessories to equip the starter binder", t);
                    get = null;
                }
            }
        }
        return get != null && equip != null;
    }

    /** Gives the player their starter binder. true if it ended up equipped in an Accessories slot. */
    public static boolean give(ServerPlayer player) {
        ItemStack binder = createStarter(player);
        if (tryEquip(player, binder)) return true;
        player.getInventory().placeItemBackInInventory(binder);
        return false;
    }

    /**
     * 2.1.0: a General Binder bound to the player right away (same as opening it the first time: BinderTag + an empty
     * entry in the BinderRegistry), so pack cards are filed into it from the first pack and nobody else can use it.
     */
    public static ItemStack createStarter(ServerPlayer player) {
        ItemStack st = new ItemStack(TcgItems.GENERAL_BINDER);
        CollectionService.bind(player, st); // a brand-new stack has no tag: always binds to this player
        return st;
    }

    /**
     * Tries to equip a COPY of the binder (never swapping out what is already worn). Whether it worked is checked by
     * looking for that exact binder (same binder id) among the equipped ones, so the original is only handed out when
     * it was not equipped: never two binders, never none.
     */
    private static boolean tryEquip(ServerPlayer player, ItemStack binder) {
        if (!init()) return false;
        BinderTag tag = binder.get(TcgItems.BINDER_TAG);
        if (tag == null) return false;
        try {
            Object cap = get.invoke(null, player);
            if (cap == null) return false;
            equip.invoke(cap, binder.copy(), false);
        } catch (Throwable t) {
            TcgShop.LOGGER.warn("Could not equip the starter binder in an Accessories slot", t);
        }
        for (ItemStack st : AccessoriesCompat.equipped(player, binder.getItem()) /* 2.1.0: the General Binder now */) {
            BinderTag t = st.get(TcgItems.BINDER_TAG);
            if (t != null && t.id().equals(tag.id())) return true;
        }
        return false;
    }
}
