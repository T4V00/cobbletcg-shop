package dev.tcgshop.shop;

import dev.tcgshop.EconomyConfig;
import dev.tcgshop.TcgShop;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * 1.2 selftest step "shop_core" (D5): the owner's report "removing a shop and placing another one won't let you resell".
 *
 * Reproduction: a shop core is broken -> the shop goes dormant and its core drops linked to it; the dormant shop still
 * counts toward the shop limits, so the next core is refused with "upgrade the one you have" (there is no block left to
 * upgrade); selling the old core is refused while its shop is dormant; abandoning the shop (the only way out) deleted the
 * record but left the link on the item, and the sell grids (phone quick sell, Wholesaler) lock a core linked to a shop they
 * don't know: the old core stayed unsellable forever, with only a tooltip saying why.
 *
 * Checked here: the stale-link state that locked the grids, the server unlinking stale cores (abandon, restore with
 * another copy), the dormant-shop lookup behind the new messages, and the direct upgrade (price, credit, checks, the
 * in-place upgrade on a real block keeping the record).
 */
public final class ShopCoreSelfTest {
    private ShopCoreSelfTest() {}

    private static void check(boolean ok, String what) {
        if (!ok) throw new IllegalStateException(what);
    }

    public static void run(ServerLevel w, BlockPos near) {
        String resale = resale(w, near);
        String path = playerPath(w, near);
        String upgrade = upgrade(w, near);
        TcgShop.LOGGER.info("[selftest] shop_core: {}; {}; {}", resale, path, upgrade);
    }

    /**
     * A player that is not online (no client: packets end up in an in-memory channel and are dropped), for running the real
     * server paths that take a ServerPlayer (placing a core, the sale, the abandon command). Never added to the world.
     * The connection is bound to a netty EmbeddedChannel because NeoForge's channel negotiation lookup (canSend ->
     * hasChannel) reads an attribute of the connection's channel and throws on a connection that has none; with the
     * embedded channel no mod channel is negotiated, so canSend is simply false on both loaders.
     */
    public static ServerPlayer fakePlayer(ServerLevel w, UUID id, String name) {
        GameProfile gp = new GameProfile(id, name);
        ServerPlayer sp = new ServerPlayer(w.getServer(), w, gp, ClientInformation.createDefault());
        Connection conn = new Connection(PacketFlow.SERVERBOUND);
        new io.netty.channel.embedded.EmbeddedChannel(conn); // fires channelActive: the connection takes the channel
        new ServerGamePacketListenerImpl(w.getServer(), conn, sp, CommonListenerCookie.createInitial(gp, false));
        return sp;
    }

    private static int count(ServerPlayer sp, ShopTier t) {
        int n = 0;
        for (int i = 0; i < sp.getInventory().getContainerSize(); i++)
            if (sp.getInventory().getItem(i).is(TcgBlocks.CORE_ITEMS.get(t))) n += sp.getInventory().getItem(i).getCount();
        return n;
    }

    // ------------------------------------------------------------------ the owner's report, step by step, as a player

    /**
     * Break a shop core (dormant shop + its linked key in the inventory), place a different core (refused: the dormant shop
     * counts toward the limit, and the hint names it), then try to resell the old core on the phone and to the Wholesaler
     * through the real sale path (refused, nothing taken), click it in a grid (info only: never sells), a partner holding
     * the key (refused, can't abandon), the owner abandons the shop (key unlinked) and the core sells; a stale copy clicked
     * in a grid is unlinked but not sold; stale keys on the cursor and in the ender chest are unlinked too.
     */
    private static String playerPath(ServerLevel w, BlockPos near) {
        var server = w.getServer();
        ShopZones zones = ShopZones.get(w);
        UUID owner = UUID.randomUUID(), partnerId = UUID.randomUUID();
        ServerPlayer sp = fakePlayer(w, owner, "selftest_owner"), partner = fakePlayer(w, partnerId, "selftest_partner");
        ShopZones.Zone a = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest_owner", near.offset(-4096, 0, -4296), ShopTier.STONE.rank());
        boolean savedOne = EconomyConfig.INSTANCE.oneShopPerPlayer;
        BlockPos at = near.offset(-9, 18, 9);
        BlockState prevAt = w.getBlockState(at);
        zones.add(a);
        try {
            EconomyConfig.INSTANCE.oneShopPerPlayer = true;
            // 1) the shop core is broken: dormant shop, its linked key in the owner's inventory
            ItemStack key = ShopOpenClose.linkedItem(a);
            ItemStack spare = key.copy(); // another copy of the key, for the stale checks later
            zones.makeDormant(a, w.getGameTime());
            sp.getInventory().setItem(0, key.copy());
            // 2) a different (plain Wood) core is placed: refused while the dormant shop counts toward the limit, given back
            ShopCoreBlock wood = TcgBlocks.CORES.get(ShopTier.WOOD);
            w.setBlock(at, wood.defaultBlockState(), Block.UPDATE_ALL);
            wood.setPlacedBy(w, at, w.getBlockState(at), sp, new ItemStack(TcgBlocks.CORE_ITEMS.get(ShopTier.WOOD)));
            check(!(w.getBlockState(at).getBlock() instanceof ShopCoreBlock) && zones.byCore(at) == null, "a second shop opened while the dormant one counts");
            check(count(sp, ShopTier.WOOD) == 1, "the refused core was not given back (" + count(sp, ShopTier.WOOD) + ")");
            check(!ShopCoreBlock.mayOpenAnother(sp), "the dormant shop does not count toward the limit");
            // 3) resell the old core: phone and Wholesaler, the real sale path; refused, the key stays
            CardSales.Sale phone = CardSales.sellSlots(sp, java.util.List.of(0), CardSales.PHONE_RATE, false);
            CardSales.Sale whole = CardSales.sellSlots(sp, java.util.List.of(0), CardSales.WHOLESALER_RATE, true);
            check(phone.count() == 0 && whole.count() == 0, "the dormant shop's key was sold");
            check(a.id.equals(CoreResale.linkedZone(sp.getInventory().getItem(0))), "the refused key changed");
            // 4) a click on the locked key in a grid only explains: never a sale, the key stays linked
            CardSales.explainCore(sp, 0);
            check(a.id.equals(CoreResale.linkedZone(sp.getInventory().getItem(0))), "explaining the key sold or unlinked it");
            // 5) a partner holding the key: refused sale, a click explains, the abandon command does nothing
            a.partners.put(partnerId, "selftest_partner");
            partner.getInventory().setItem(0, key.copy());
            check(CardSales.sellSlots(partner, java.util.List.of(0), CardSales.PHONE_RATE, false).count() == 0, "a partner sold the owner's key");
            CardSales.explainCore(partner, 0);
            ShopOpenClose.askAbandon(partner, a.id);
            ShopOpenClose.abandon(partner, a.id);
            check(ShopOpenClose.find(server, a.id) != null && !partner.getInventory().getItem(0).isEmpty(), "a partner abandoned the owner's shop");
            // 6) the owner abandons the shop (empty till: no bank needed): the key in the inventory becomes a plain core
            ShopOpenClose.abandon(sp, a.id);
            check(ShopOpenClose.find(server, a.id) == null, "the shop was not abandoned");
            ItemStack freed = sp.getInventory().getItem(0);
            check(freed.is(TcgBlocks.CORE_ITEMS.get(ShopTier.STONE)) && CoreResale.linkedZone(freed) == null, "abandoning left the key linked");
            check(ShopCoreBlock.mayOpenAnother(sp), "a new shop is still refused after abandoning");
            // 7) now it sells (phone), at its resale price
            long unit = CoreResale.unitPrice(freed);
            CardSales.Sale sold = CardSales.sellSlots(sp, java.util.List.of(0), CardSales.PHONE_RATE, false);
            if (CoreResale.rate() > 0)
                check(sold.count() == 1 && sold.cores() == 1 && sold.total() == unit && sp.getInventory().getItem(0).isEmpty(), "the freed core did not sell: " + sold);
            // 8) a stale copy clicked in a grid (the client still showed it locked): unlinked, NOT sold; then the Wholesaler buys it
            sp.getInventory().setItem(1, spare.copy());
            CardSales.explainCore(sp, 1);
            ItemStack st1 = sp.getInventory().getItem(1);
            check(!st1.isEmpty() && CoreResale.isCore(st1) && CoreResale.linkedZone(st1) == null, "a click on a stale key sold it or left it linked");
            if (CoreResale.rate() > 0)
                check(CardSales.sellSlots(sp, java.util.List.of(1), CardSales.WHOLESALER_RATE, true).count() == 1 && sp.getInventory().getItem(1).isEmpty(),
                        "the Wholesaler refused a freed core");
            // 9) stale keys on the cursor and in the ender chest
            sp.containerMenu.setCarried(spare.copy());
            sp.getEnderChestInventory().setItem(0, spare.copy());
            check(CoreResale.unlinkStale(server, sp) == 2, "stale keys on the cursor / in the ender chest were not unlinked");
            check(CoreResale.linkedZone(sp.containerMenu.getCarried()) == null && CoreResale.linkedZone(sp.getEnderChestInventory().getItem(0)) == null,
                    "cursor / ender chest key still linked");
            return "player path: new core refused while dormant, phone + Wholesaler sale and grid click refused / info only, partner refused, "
                    + "abandon -> sold $" + unit + ", stale click unlinked not sold, cursor + ender chest unlinked";
        } finally {
            EconomyConfig.INSTANCE.oneShopPerPlayer = savedOne;
            zones.remove(a);
            zones.removeDormant(a);
            if (zones.byCore(at) != null) zones.remove(zones.byCore(at));
            w.setBlock(at, prevAt, Block.UPDATE_ALL);
            sp.getAdvancements().stopListening();
            partner.getAdvancements().stopListening();
        }
    }

    // ------------------------------------------------------------------ resell after removing a shop

    private static String resale(ServerLevel w, BlockPos near) {
        var server = w.getServer();
        ShopZones zones = ShopZones.get(w);
        UUID owner = UUID.randomUUID();
        ShopZones.Zone a = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", near.offset(-4096, 0, -4096), ShopTier.STONE.rank());
        ShopZones.Zone b = new ShopZones.Zone(UUID.randomUUID(), owner, "selftest", near.offset(-4096, 0, -4196), ShopTier.WOOD.rank());
        zones.add(a);
        try {
            // 1) the core is removed: dormant shop + its linked core (the key)
            ItemStack key = ShopOpenClose.linkedItem(a);
            zones.makeDormant(a, w.getGameTime());
            check(CoreResale.dormantOwner(server, key) != null && owner.equals(CoreResale.dormantOwner(server, key)), "the dormant shop's key is not locked to its owner");
            check(!CoreResale.staleLink(server, key), "a live key counts as stale");
            // 2) a new core is refused while the dormant shop counts toward the limits: the new message names that shop
            check(ShopOpenClose.dormantOf(server, owner).contains(a) && ShopZones.ownedBy(server, owner).contains(a), "the dormant shop in the way is not found");
            // 3) the grids lock the key of MY dormant shop (a click now asks the server, which offers "[Abandon it]")
            check("tcgshop.sell.core_locked_tip".equals(CoreResale.gridLockReason(key, id -> id.equals(a.id) ? Boolean.TRUE : null)), "grid: own dormant key");
            // 4) the shop is abandoned: the record goes, the item in the inventory still carries the link
            SimpleContainer inv = new SimpleContainer(key.copy(), new ItemStack(TcgBlocks.CORE_ITEMS.get(ShopTier.WOOD)), key.copy());
            ShopOpenClose.Found fa = ShopOpenClose.find(server, a.id);
            check(fa != null, "dormant shop not found by id");
            ShopOpenClose.deleteDormant(server, fa);
            check(ShopOpenClose.find(server, a.id) == null, "abandoned shop still exists");
            ItemStack stale = inv.getItem(0);
            check(CoreResale.staleLink(server, stale) && CoreResale.dormantOwner(server, stale) == null, "abandoned key not seen as stale");
            // the bug: no client knows the abandoned shop any more, so its grids locked this core for good
            String before = CoreResale.gridLockReason(stale, id -> null);
            check("tcgshop.sell.core_unknown_tip".equals(before), "the reproduction state changed: " + before);
            // the fix: the server turns stale keys into plain cores (abandon, every 2 s, on join, before a sale)
            int n = CoreResale.unlinkStale(server, inv);
            check(n == 2, "unlinkStale changed " + n + " stacks, expected 2");
            for (int i = 0; i < 3; i++) {
                ItemStack st = inv.getItem(i);
                check(CoreResale.linkedZone(st) == null && st.get(TcgBlocks.SHOP_LINK) == null, "slot " + i + " still linked");
                check(CoreResale.gridLockReason(st, id -> null) == null, "slot " + i + " still locked in the grids");
            }
            check(inv.getItem(0).is(TcgBlocks.CORE_ITEMS.get(ShopTier.STONE)), "unlinking changed the tier");
            check(CoreResale.rate() <= 0 || CoreResale.unitPrice(inv.getItem(0)) > 0, "the old core is not bought after abandoning");
            // 5) restored with one copy of the key: any other copy is stale and is unlinked too
            zones.add(b);
            ItemStack k1 = ShopOpenClose.linkedItem(b), k2 = k1.copy();
            zones.makeDormant(b, w.getGameTime());
            SimpleContainer inv2 = new SimpleContainer(k1, k2);
            check(CoreResale.unlinkStale(server, inv2) == 0, "a live key was unlinked");
            zones.restore(b, b.core);
            check(CoreResale.unlinkStale(server, inv2) == 2 && CoreResale.linkedZone(inv2.getItem(1)) == null, "keys of a restored shop not unlinked");
            return "abandoned key " + before.substring(before.lastIndexOf('.') + 1) + " -> plain core (" + CoreResale.unitPrice(inv.getItem(0)) + ")";
        } finally {
            zones.remove(a);
            zones.removeDormant(a);
            zones.remove(b);
            zones.removeDormant(b);
        }
    }

    // ------------------------------------------------------------------ direct upgrade

    private static String upgrade(ServerLevel w, BlockPos near) {
        ShopZones zones = ShopZones.get(w);
        double savedRate = EconomyConfig.INSTANCE.coreUpgradeCreditRate;
        boolean savedOn = EconomyConfig.INSTANCE.directCoreUpgrade;
        BlockPos at = near.offset(9, 16, -7);
        BlockState prev = w.getBlockState(at);
        ShopZones.Zone z = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest", at, ShopTier.WOOD.rank());
        ShopZones.Zone other = new ShopZones.Zone(UUID.randomUUID(), UUID.randomUUID(), "selftest2", at.offset(13, 0, 0), ShopTier.PAPER.rank());
        try {
            // --- price: next core minus the credit of the current one, never negative; crafted tiers give no credit
            long expect = Math.max(0, CoreUpgrade.corePrice(ShopTier.BRICK) - Math.round(CoreUpgrade.corePrice(ShopTier.WOOD) * EconomyConfig.INSTANCE.coreUpgradeCreditRate));
            check(CoreUpgrade.price(z) == expect && CoreUpgrade.next(z) == ShopTier.BRICK, "Wood -> Brick price " + CoreUpgrade.price(z) + " != " + expect);
            check(CoreUpgrade.credit(ShopTier.PAPER) == 0, "a crafted Paper core gives credit");
            EconomyConfig.INSTANCE.coreUpgradeCreditRate = 1.0;
            check(CoreUpgrade.price(ShopTier.STONE, ShopTier.BRICK) == 0, "the upgrade price can be negative");
            EconomyConfig.INSTANCE.coreUpgradeCreditRate = savedRate;

            // --- the in-place upgrade on a real block keeps the record and grows the zone
            w.setBlock(at, TcgBlocks.CORES.get(ShopTier.WOOD).defaultBlockState(), Block.UPDATE_ALL);
            zones.add(z);
            if (zones.overlapsOther(ShopZones.boxFor(at, ShopTier.STONE.size, ShopTier.STONE.up), z)) {
                TcgShop.LOGGER.info("[selftest] shop_core: a real shop is near the test spot, upgrade check limited to prices");
                return "upgrade Wood->Brick $" + expect + " (prices only)";
            }
            z.reputation = 61;
            z.sales = 17;
            z.partners.put(UUID.randomUUID(), "partner");
            z.addReview("selftest", 5, "tcgshop.review.5.0", 0);
            check(CoreUpgrade.check(zones, z, ShopTier.BRICK) == null, "Wood -> Brick refused");
            CompoundTag info = new CompoundTag();
            CoreUpgrade.putInfo(info, zones, z);
            check("brick".equals(info.getString("up_next")) && info.getLong("up_price") == expect && info.getString("up_block").isEmpty(), "status info " + info);
            // --- the request carries the tier the player saw; the block must be there (1.2 review fixes)
            ShopOpenClose.Found found = new ShopOpenClose.Found(w, zones, z);
            check(CoreUpgrade.refusal(found, z.owner, "wood") == null, "a valid direct upgrade refused: " + CoreUpgrade.refusal(found, z.owner, "wood"));
            check(CoreUpgrade.STALE.equals(CoreUpgrade.refusal(found, z.owner, "brick")) && CoreUpgrade.STALE.equals(CoreUpgrade.refusal(found, z.owner, "")),
                    "a request for another tier is accepted");
            check(CoreUpgrade.NOT_MANAGER.equals(CoreUpgrade.refusal(found, UUID.randomUUID(), "wood")), "a stranger may upgrade");
            ShopZones.Zone ghost = new ShopZones.Zone(UUID.randomUUID(), z.owner, "selftest", at.above(3), ShopTier.WOOD.rank()); // no block there
            check(CoreUpgrade.NO_BLOCK.equals(CoreUpgrade.refusal(new ShopOpenClose.Found(w, zones, ghost), z.owner, "wood")), "upgrade allowed with no shop block");
            UUID id = z.id;
            CoreUpgrade.apply(w, zones, z, ShopTier.BRICK, null);
            // a duplicated request (double packet, re-clicked chat line, phone button still armed) is refused, never charged
            check(CoreUpgrade.STALE.equals(CoreUpgrade.refusal(found, z.owner, "wood")), "a duplicated Wood request passes after the upgrade");
            ServerPlayer up = fakePlayer(w, z.owner, "selftest_up");
            check(!CoreUpgrade.direct(up, z.id, "wood", CoreUpgrade.price(z)) && z.tierInfo() == ShopTier.BRICK, "a duplicated request upgraded again");
            up.getAdvancements().stopListening();
            check(z.tierInfo() == ShopTier.BRICK && z.size() == ShopTier.BRICK.size, "tier / size not upgraded");
            check(w.getBlockState(at).is(TcgBlocks.CORES.get(ShopTier.BRICK)), "block not swapped to Brick");
            check(zones.byCore(at) == z && z.id.equals(id) && !z.dormant, "the zone did not survive the block swap");
            check(z.reputation == 61 && z.sales == 17 && z.partners.size() == 1 && z.reviews.size() == 1, "the upgrade lost the shop's record");
            // --- the space check: Brick -> Stone would cover the neighbouring shop
            zones.add(other);
            check(!z.box().intersects(other.box()), "test layout: shops already overlap");
            check(CoreUpgrade.OVERLAP.equals(CoreUpgrade.check(zones, z, ShopTier.STONE)), "an upgrade over another shop is allowed");
            CoreUpgrade.putInfo(info, zones, z);
            check(CoreUpgrade.OVERLAP.equals(info.getString("up_block")), "status info does not explain the overlap");
            zones.remove(other);
            check(CoreUpgrade.check(zones, z, ShopTier.STONE) == null, "Brick -> Stone refused without a neighbour");
            check(CoreUpgrade.NOT_HIGHER.equals(CoreUpgrade.check(zones, z, ShopTier.WOOD)), "a downgrade is allowed");
            // --- switched off in the config, top tier, dormant
            EconomyConfig.INSTANCE.directCoreUpgrade = false;
            CoreUpgrade.putInfo(info, zones, z);
            check(CoreUpgrade.DISABLED.equals(info.getString("up_block")), "the config switch is ignored");
            EconomyConfig.INSTANCE.directCoreUpgrade = savedOn;
            int tier = z.tier;
            z.tier = ShopTier.NETHERITE.rank();
            check(CoreUpgrade.next(z) == null && CoreUpgrade.MAX_TIER.equals(CoreUpgrade.check(zones, z, null)) && CoreUpgrade.price(z) == 0, "top tier");
            z.tier = tier;
            zones.makeDormant(z, w.getGameTime());
            check(CoreUpgrade.DORMANT.equals(CoreUpgrade.check(zones, z, ShopTier.STONE)), "a dormant shop can be upgraded");
            return "upgrade Wood->Brick $" + expect + " in place (record kept), overlap / top tier / dormant / off refused";
        } finally {
            EconomyConfig.INSTANCE.coreUpgradeCreditRate = savedRate;
            EconomyConfig.INSTANCE.directCoreUpgrade = savedOn;
            zones.remove(z);
            zones.removeDormant(z);
            zones.remove(other);
            ShopOpenClose.flushPendingDrops(w.getServer());
            w.setBlock(at, prev, Block.UPDATE_ALL);
            // the block swap back to air would make it dormant via onRemove only if the zone were still active: it is not
            for (var e : w.getEntitiesOfClass(net.minecraft.world.entity.item.ItemEntity.class, new net.minecraft.world.phys.AABB(at).inflate(2),
                    e -> e.getItem().getItem() instanceof ShopCoreItem)) e.discard();
        }
    }
}
