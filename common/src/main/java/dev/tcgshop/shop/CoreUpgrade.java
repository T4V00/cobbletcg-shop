package dev.tcgshop.shop;

import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import dev.tcgshop.EconomyConfig;
import dev.tcgshop.economy.CobbleDollarsBridge;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * 1.2 (D5): in-place shop upgrades, shared by the two ways of doing one:
 *  · with a core item (right-click your shop block with a higher-tier core, ShopCoreBlock.useItemOn, since 1.0);
 *  · direct upgrade, no item: "Upgrade to &lt;next tier&gt; for $X" from the status window (right-click the block), the
 *    phone's Shop app or a chat button, where X = next core's price - the credit for the current core
 *    ({@link EconomyConfig#coreUpgradeCreditRate} of its price; crafted tiers like Paper give none), never negative.
 * Both keep the zone (id, stats, staff, reviews, partners, events), grow it to the new tier's side (never shrink; 1.3: from
 * Iron up to the largest allowed side that fits, see ShopSizes) with the same overlap check, swap the block and are open to the owner and the partners. A direct upgrade carries the tier and the
 * price the player saw: if the shop is no longer that tier (a duplicated request) or the price changed meanwhile (config
 * reload, store prices) nothing is charged; it is also refused, uncharged, when the shop block is missing from the world.
 * Also the chat buttons for clients without the add-on: /tcgshop shopcore upgrade|abandon.
 */
public final class CoreUpgrade {
    private CoreUpgrade() {}

    /** Why an upgrade can't be done (lang keys "tcgshop.core_upgrade.block.&lt;key&gt;"), or null when it can. */
    public static final String MAX_TIER = "max_tier", OVERLAP = "overlap", DORMANT = "dormant", DISABLED = "disabled",
            NOT_MANAGER = "not_manager", NOT_HIGHER = "not_higher";

    /** The tier a direct upgrade goes to (null at the top tier). */
    @Nullable
    public static ShopTier next(ShopZones.Zone z) {
        return z.tierInfo().next();
    }

    /** What one core of this tier costs to buy (store price, an admin's itemPrices override included). */
    public static long corePrice(ShopTier t) {
        return ShopServer.priceOf(new ItemStack(TcgBlocks.CORE_ITEMS.get(t)), 1.0);
    }

    /** Credit for handing in a core of this tier in a direct upgrade (0 for crafted tiers). */
    public static long credit(ShopTier t) {
        if (CoreResale.CRAFTED_TIERS.contains(t)) return 0;
        return Math.round(corePrice(t) * Math.max(0, Math.min(1, EconomyConfig.INSTANCE.coreUpgradeCreditRate)));
    }

    /** Direct upgrade price from one tier to a higher one (never negative). */
    public static long price(ShopTier from, ShopTier to) {
        return Math.max(0, corePrice(to) - credit(from));
    }

    /** Price of the direct upgrade to the next tier (0 at the top tier). */
    public static long price(ShopZones.Zone z) {
        ShopTier n = next(z);
        return n == null ? 0 : price(z.tierInfo(), n);
    }

    /**
     * The smallest zone side an upgrade to that tier needs (it only grows: a pre-1.0 16×16 Wood shop stays 16×16). 1.3
     * (C1): from Iron up (ShopSizes) the side is chosen, so this is the new tier's minimum (previous tier's side + 2);
     * below, it is the tier's side as before.
     */
    public static int newSize(ShopZones.Zone z, ShopTier to) {
        return dev.tcgshop.lategame.size.ShopSizes.upgradeNeed(z, to);
    }

    /** 1.3 (C1): the side the shop really gets when upgraded now (largest that fits; {@link #newSize} when none does). */
    public static int sizeAfter(ShopZones zones, ShopZones.Zone z, ShopTier to) {
        int s = dev.tcgshop.lategame.size.ShopSizes.upgradeSize(zones, z, to);
        return s > 0 ? s : newSize(z, to);
    }

    /** Can z (active, in zones) be upgraded in place to that tier? Null = yes, otherwise the reason key. */
    @Nullable
    public static String check(ShopZones zones, ShopZones.Zone z, @Nullable ShopTier to) {
        if (z.dormant) return DORMANT;
        if (to == null) return MAX_TIER;
        if (to.rank() <= z.tierInfo().rank()) return NOT_HIGHER;
        if (dev.tcgshop.lategame.size.ShopSizes.upgradeSize(zones, z, to) < 0) return OVERLAP; // 1.3: not even the smallest allowed side fits
        return null;
    }

    /** The reason as a translated line (with its arguments). */
    public static Component reasonText(String reason, ShopZones.Zone z, @Nullable ShopTier to) {
        int size = to == null ? z.size() : newSize(z, to);
        return Component.translatable("tcgshop.core_upgrade.block." + reason, size, size,
                Component.translatable("tcgshop.shop.tier." + z.tierInfo().key));
    }

    /**
     * The upgrade itself, after the checks (no money, no item): new tier and size, the block swapped (the zone survives the
     * swap: ShopCoreBlock.onRemove keeps it when the new block is also a shop block), sound, message to whoever did it and
     * the multi-shop notice for the owner.
     */
    public static void apply(ServerLevel sw, ShopZones zones, ShopZones.Zone z, ShopTier to, @Nullable ServerPlayer by) {
        // 2.2.0: the owner's first Netherite shop opens the door to counterfeit sellers (checked before the tier changes)
        boolean fakesNow = to == ShopTier.NETHERITE && dev.tcgshop.lategame.staff.StaffHub.netheriteWarnNeeded(sw.getServer(), z.owner);
        int size = sizeAfter(zones, z, to); // 1.3 (C1): the largest side that fits (then the size selector opens)
        z.tier = to.rank();
        z.size = size;
        zones.setDirty();
        ShopCoreBlock block = TcgBlocks.CORES.get(to);
        if (block != null && sw.getBlockState(z.core).getBlock() instanceof ShopCoreBlock)
            sw.setBlock(z.core, block.defaultBlockState(), Block.UPDATE_ALL);
        sw.playSound(null, z.core, SoundEvents.PLAYER_LEVELUP, SoundSource.BLOCKS, 0.8f, 1.1f);
        if (by != null) {
            by.displayClientMessage(Component.translatable("tcgshop.shop.upgraded", Component.translatable("tcgshop.shop.tier." + to.key), size, size)
                    .withStyle(ChatFormatting.GREEN), false);
            if (to == ShopTier.NETHERITE) dev.tcgshop.advancement.CardAdvancements.grant(by, "shop_netherite");
        }
        if (fakesNow) { // 2.2.0: say it once more, now that it is real (the phone path has no warning screen of its own)
            ServerPlayer owner = sw.getServer().getPlayerList().getPlayer(z.owner);
            for (ServerPlayer p : by == null || by == owner ? java.util.Collections.singletonList(owner) : java.util.Arrays.asList(by, owner))
                if (p != null) p.displayClientMessage(Component.translatable("tcgshop.fake.netherite.now").withStyle(ChatFormatting.RED), false);
        }
        ShopZones.notifyMultiShop(sw.getServer(), z.owner, to); // the owner's limits (a partner may do the upgrade)
        ShopServer.syncZones(sw.getServer());
        if (by != null) dev.tcgshop.lategame.size.ShopSizes.offer(by, z, false); // 1.3 (C1): pick a smaller side if wanted
    }

    // ------------------------------------------------------------------ direct upgrade

    /** Refusals of a direct upgrade request that are not tier rules (lang keys "tcgshop.core_upgrade.&lt;key&gt;"). */
    public static final String STALE = "stale", NO_BLOCK = "no_block";

    /**
     * Why this direct upgrade request must be refused before any money moves, or null if it may go on to the price check:
     * rights, config switch, the tier the player saw (fromKey: a duplicated request, a re-clicked chat button or a phone
     * button still armed after the upgrade would otherwise buy a second tier the player never saw), the shop block really
     * being there (a zone whose block was removed without onRemove must not be charged for an upgrade it can't get), and
     * the tier rules ({@link #check}).
     */
    @Nullable
    public static String refusal(ShopOpenClose.Found f, UUID who, String fromKey) {
        ShopZones.Zone z = f.zone();
        if (!z.canManage(who)) return NOT_MANAGER;
        if (!EconomyConfig.INSTANCE.directCoreUpgrade) return DISABLED;
        if (fromKey == null || !fromKey.equals(z.tierInfo().key)) return STALE;
        if (z.dormant) return DORMANT;
        if (!(f.world().getBlockState(z.core).getBlock() instanceof ShopCoreBlock)) return NO_BLOCK;
        return check(f.zones(), z, next(z));
    }

    /**
     * A player asks for the direct upgrade of a shop from the tier they saw to the next one, at the price they were shown.
     * Checks the rights, the config switch, the tier, the block, the tier rules and the money; the price is charged only
     * when everything else is fine.
     */
    public static boolean direct(ServerPlayer sp, UUID zoneId, String fromKey, long seenPrice) {
        ShopOpenClose.Found f = ShopOpenClose.find(sp.getServer(), zoneId);
        if (f == null) return false;
        ShopZones.Zone z = f.zone();
        ShopTier to = next(z);
        String why = refusal(f, sp.getUUID(), fromKey);
        if (STALE.equals(why)) { // already upgraded (or changed) since the button was drawn: nothing charged
            sp.displayClientMessage(Component.translatable("tcgshop.core_upgrade.stale", Component.translatable("tcgshop.shop.tier." + z.tierInfo().key))
                    .withStyle(ChatFormatting.YELLOW), false);
            ShopServer.syncZones(sp);
            return false;
        }
        if (NO_BLOCK.equals(why)) {
            sp.displayClientMessage(Component.translatable("tcgshop.core_upgrade.no_block", z.core.getX(), z.core.getY(), z.core.getZ())
                    .withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (why != null) {
            sp.displayClientMessage(reasonText(why, z, to).copy().withStyle(ChatFormatting.RED), false);
            return false;
        }
        long price = price(z);
        if (price != seenPrice) { // changed since the button was drawn: show the new one, charge nothing
            sp.displayClientMessage(Component.translatable("tcgshop.core_upgrade.price_changed",
                    Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.YELLOW), false);
            ShopServer.syncZones(sp);
            return false;
        }
        if (price > 0) {
            if (!CobbleDollarsBridge.isAvailable()) {
                sp.displayClientMessage(Component.translatable("tcgshop.shop.no_cobbledollars").withStyle(ChatFormatting.RED), false);
                return false;
            }
            if (!CobbleDollarsBridge.tryCharge(sp, price)) {
                sp.displayClientMessage(Component.translatable("tcgshop.core_upgrade.no_money", PriceService.format(price),
                        PriceService.format(CobbleDollarsBridge.getBalance(sp))).withStyle(ChatFormatting.RED), false);
                return false;
            }
        }
        apply(f.world(), f.zones(), z, to, sp);
        if (price > 0) sp.displayClientMessage(Component.translatable("tcgshop.core_upgrade.paid",
                Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.GRAY), false);
        dev.tcgshop.TcgShop.LOGGER.info("[shop] {} upgraded shop {} to {} directly ({})", sp.getGameProfile().getName(), z.id, to.key, PriceService.format(price));
        return true;
    }

    /** Status window / phone sync: what the direct upgrade button shows (next tier, price, credit, and why not). */
    public static void putInfo(CompoundTag out, ShopZones zones, ShopZones.Zone z) {
        ShopTier to = next(z);
        out.putString("up_next", to == null ? "" : to.key);
        out.putLong("up_price", price(z));
        out.putLong("up_credit", credit(z.tierInfo()));
        out.putLong("up_full", to == null ? 0 : corePrice(to));
        String why = !EconomyConfig.INSTANCE.directCoreUpgrade ? DISABLED : check(zones, z, to);
        out.putString("up_block", why == null ? "" : why);
        if (to != null) out.putInt("up_size", sizeAfter(zones, z, to));
        // 2.2.0 (misc): the Netherite counterfeit warning on the upgrade button, and the droppings switches (status window)
        net.minecraft.server.MinecraftServer srv = dev.tcgshop.lategame.staff.StaffHub.server();
        out.putBoolean("up_fake_warn", to == ShopTier.NETHERITE && srv != null && dev.tcgshop.lategame.staff.StaffHub.netheriteWarnNeeded(srv, z.owner));
        out.putBoolean("drop_on", z.droppings);
        out.putBoolean("drop_global", CleanConfig.INSTANCE.poopEnabled);
    }

    // ------------------------------------------------------------------ 2.2.0: Netherite upgrade confirm (core item path)

    /** Seconds a Netherite core upgrade stays armed after the warning. */
    public static final int NETHERITE_CONFIRM_SECONDS = 10;
    private record Armed(UUID zone, long until) {}
    private static final java.util.Map<UUID, Armed> ARMED = new java.util.HashMap<>();

    /**
     * 2.2.0: right-click on a shop block with a Netherite core (ShopCoreBlock.useItemOn). When the owner's first Netherite shop
     * would open the door to counterfeiters, the first click only warns (chat + action bar) and arms a
     * {@link #NETHERITE_CONFIRM_SECONDS}-second confirm; a second click on the same shop in time goes on. True = upgrade now.
     */
    public static boolean confirmNetheriteCore(ServerPlayer sp, ShopZones.Zone z, ShopTier to) {
        if (to != ShopTier.NETHERITE || !dev.tcgshop.lategame.staff.StaffHub.netheriteWarnNeeded(sp.getServer(), z.owner)) return true;
        long now = sp.serverLevel().getGameTime();
        Armed a = ARMED.get(sp.getUUID());
        if (armedFor(a == null ? null : a.zone, a == null ? 0 : a.until, z.id, now)) {
            ARMED.remove(sp.getUUID());
            return true;
        }
        ARMED.put(sp.getUUID(), new Armed(z.id, now + NETHERITE_CONFIRM_SECONDS * 20L));
        sp.displayClientMessage(Component.translatable("tcgshop.fake.netherite.title").withStyle(ChatFormatting.RED, ChatFormatting.BOLD), false);
        sp.displayClientMessage(Component.translatable("tcgshop.fake.netherite.warn").withStyle(ChatFormatting.RED), false);
        sp.displayClientMessage(Component.translatable("tcgshop.fake.netherite.core_confirm", NETHERITE_CONFIRM_SECONDS).withStyle(ChatFormatting.GOLD), false);
        sp.displayClientMessage(Component.translatable("tcgshop.fake.netherite.bar", NETHERITE_CONFIRM_SECONDS).withStyle(ChatFormatting.RED), true);
        sp.serverLevel().playSound(null, z.core, SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.BLOCKS, 0.9f, 0.6f);
        return false;
    }

    /** Pure: is an armed confirm (zone, until) still valid for this zone at game time now? */
    public static boolean armedFor(@Nullable UUID armedZone, long until, UUID zone, long now) {
        return armedZone != null && armedZone.equals(zone) && now <= until && until - now <= NETHERITE_CONFIRM_SECONDS * 20L;
    }

    /** Chat line with a clickable "[Upgrade]" (clients without the status window; right-click on the block). */
    @Nullable
    public static Component offerLine(ShopZones zones, ShopZones.Zone z) {
        ShopTier to = next(z);
        if (!EconomyConfig.INSTANCE.directCoreUpgrade || to == null) return null;
        long price = price(z);
        String why = check(zones, z, to);
        MutableComponent line = Component.translatable("tcgshop.core_upgrade.offer", Component.translatable("tcgshop.shop.tier." + to.key),
                Component.literal(PriceService.format(price)).withStyle(ChatFormatting.GOLD)).withStyle(ChatFormatting.AQUA);
        if (why != null) return line.append(" ").append(reasonText(why, z, to).copy().withStyle(ChatFormatting.RED));
        if (to == ShopTier.NETHERITE && dev.tcgshop.lategame.staff.StaffHub.server() != null
                && dev.tcgshop.lategame.staff.StaffHub.netheriteWarnNeeded(dev.tcgshop.lategame.staff.StaffHub.server(), z.owner))
            line.append(" ").append(Component.translatable("tcgshop.fake.netherite.warn").withStyle(ChatFormatting.RED)); // 2.2.0
        return line.append(" ").append(Component.translatable("tcgshop.core_upgrade.button").withStyle(s -> s.withColor(ChatFormatting.GREEN).withBold(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop shopcore upgrade " + z.id + " " + z.tierInfo().key + " " + price))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.core_upgrade.button_hover",
                        Component.translatable("tcgshop.shop.tier." + to.key), sizeAfter(zones, z, to), sizeAfter(zones, z, to))))));
    }

    /** "/tcgshop shopcore": the chat buttons (direct upgrade; abandoning a dormant shop, with a confirmation). */
    public static LiteralArgumentBuilder<CommandSourceStack> node() {
        return Commands.literal("shopcore")
                // upgrade <zone> <from tier> <price>: the chat line stays clickable in the history, the tier makes a re-click harmless
                .then(Commands.literal("upgrade").then(Commands.argument("zone", StringArgumentType.word())
                        .then(Commands.argument("from", StringArgumentType.word())
                        .then(Commands.argument("price", LongArgumentType.longArg(0)).executes(ctx -> {
                            UUID id = parse(StringArgumentType.getString(ctx, "zone"));
                            return id != null && direct(ctx.getSource().getPlayerOrException(), id, StringArgumentType.getString(ctx, "from"),
                                    LongArgumentType.getLong(ctx, "price")) ? 1 : 0;
                        })))))
                // 1.3 (C1) resize <zone> <side> <side seen>: the size selector's chat buttons (ShopSizes.chatOffer)
                .then(Commands.literal("resize").then(Commands.argument("zone", StringArgumentType.word())
                        .then(Commands.argument("size", com.mojang.brigadier.arguments.IntegerArgumentType.integer(1, 1000))
                        .then(Commands.argument("seen", com.mojang.brigadier.arguments.IntegerArgumentType.integer(0, 1000)).executes(ctx -> {
                            UUID id = parse(StringArgumentType.getString(ctx, "zone"));
                            return id != null && dev.tcgshop.lategame.size.ShopSizes.resize(ctx.getSource().getPlayerOrException(), id,
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "size"),
                                    com.mojang.brigadier.arguments.IntegerArgumentType.getInteger(ctx, "seen")) ? 1 : 0;
                        })))))
                .then(Commands.literal("abandon").then(Commands.argument("zone", StringArgumentType.word())
                        .executes(ctx -> {
                            UUID id = parse(StringArgumentType.getString(ctx, "zone"));
                            if (id != null) ShopOpenClose.askAbandon(ctx.getSource().getPlayerOrException(), id);
                            return 1;
                        })
                        .then(Commands.literal("confirm").executes(ctx -> {
                            UUID id = parse(StringArgumentType.getString(ctx, "zone"));
                            if (id != null) ShopOpenClose.abandon(ctx.getSource().getPlayerOrException(), id);
                            return 1;
                        }))));
    }

    @Nullable
    private static UUID parse(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
