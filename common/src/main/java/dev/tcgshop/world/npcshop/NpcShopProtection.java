package dev.tcgshop.world.npcshop;

import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.world.protect.ProtectedBoxes;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BoneMealItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.DiggerItem;
import net.minecraft.world.item.FireChargeItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

/**
 * 1.9.0: world structures nobody may grief (village card shops, the TCG Tower, TCG Gyms: every {@link ProtectedBoxes}
 * box of kind NPC_SHOP, TOWER or GYM). Non-creative players can't break blocks there, place blocks, pour or light
 * anything, strip / till with tools or open containers. Using things stays allowed: displays (buy / steal), doors,
 * buttons, levers, lifts, play tables, signs.
 */
public final class NpcShopProtection {
    private NpcShopProtection() {}

    private static final ProtectedBoxes.Kind[] KINDS = {ProtectedBoxes.Kind.NPC_SHOP, ProtectedBoxes.Kind.TOWER, ProtectedBoxes.Kind.GYM};

    public static void register() {
        PlayerEvents.BREAK_BLOCK.register((world, player, pos, state, be) -> {
            if (!(world instanceof ServerLevel sw) || bypass(player)) return true;
            if (!isProtected(sw, pos)) return true;
            tell(player);
            return false;
        });
        PlayerEvents.USE_BLOCK.register((player, world, hand, hit) -> {
            if (!(world instanceof ServerLevel sw) || bypass(player)) return InteractionResult.PASS;
            BlockPos target = hit.getBlockPos();
            ItemStack held = player.getItemInHand(hand);
            boolean inside = isProtected(sw, target);
            if (inside) {
                BlockEntity be = world.getBlockEntity(target);
                if (be instanceof Container && !(be instanceof ShopDisplayBlockEntity)) { // chests, barrels, furnaces...
                    tell(player);
                    return InteractionResult.FAIL;
                }
                // a held product on a display is a purchase click: the display handles it
                net.minecraft.world.level.block.Block block = world.getBlockState(target).getBlock();
                if (block instanceof ShopDisplayBlock) return InteractionResult.PASS;
                // doors, gates, buttons and levers open as usual (sneaking with an item would place / use it instead)
                if (interactive(block) && !player.isSecondaryUseActive()) return InteractionResult.PASS;
                if (editsTarget(held.getItem())) {
                    tell(player);
                    return InteractionResult.FAIL;
                }
            }
            if (held.getItem() instanceof BlockItem || held.getItem() instanceof BucketItem || held.getItem() instanceof FireChargeItem
                    || held.getItem() instanceof FlintAndSteelItem) {
                BlockPos place = new BlockPlaceContext(player, hand, held, hit).getClickedPos();
                if (isProtected(sw, place)) {
                    tell(player);
                    return InteractionResult.FAIL;
                }
            }
            return InteractionResult.PASS;
        });
    }

    /** Items whose use changes the clicked block itself (stripping, tilling, path making, bone meal, lighting). */
    static boolean editsTarget(Item it) {
        return it instanceof DiggerItem || it instanceof BoneMealItem || it instanceof FlintAndSteelItem || it instanceof FireChargeItem
                || it instanceof BucketItem;
    }

    static boolean interactive(net.minecraft.world.level.block.Block b) {
        return b instanceof net.minecraft.world.level.block.DoorBlock || b instanceof net.minecraft.world.level.block.TrapDoorBlock
                || b instanceof net.minecraft.world.level.block.FenceGateBlock || b instanceof net.minecraft.world.level.block.ButtonBlock
                || b instanceof net.minecraft.world.level.block.LeverBlock;
    }

    private static boolean bypass(Player p) {
        return p.isCreative();
    }

    private static void tell(Player p) {
        p.displayClientMessage(Component.translatable("tcgshop.lcs.protected").withStyle(ChatFormatting.RED), true);
    }

    /** Is that position inside a protected NPC shop / tower / gym box? */
    public static boolean isProtected(ServerLevel w, BlockPos pos) {
        return kindAt(w, pos) != null;
    }

    @Nullable
    public static ProtectedBoxes.Kind kindAt(ServerLevel w, BlockPos pos) {
        List<ProtectedBoxes.Box> boxes = ProtectedBoxes.near(w, new AABB(pos));
        for (ProtectedBoxes.Box b : boxes) {
            if (!b.contains(pos)) continue;
            for (ProtectedBoxes.Kind k : KINDS) if (b.kind() == k) return k;
        }
        return null;
    }
}
