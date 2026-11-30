package dev.tcgshop.lategame.size;

import dev.masterball.api.platform.Net;
import dev.tcgshop.lategame.LateGameConfig;
import dev.tcgshop.lategame.hall.CustomersHall;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.shop.ShopOpenClose;
import dev.tcgshop.shop.ShopServer;
import dev.tcgshop.shop.ShopTier;
import dev.tcgshop.shop.ShopZones;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C1): the owner chooses the shop's side from Iron up (LateGameConfig.sizeChoiceFromTier).
 * <p>
 * The tier sets the maximum (its own side); the minimum is the previous tier's side + 2, in steps of 2 (the zone is
 * centred on the core, so an even side keeps it symmetric): Iron 34-40, Gold 42-48, Lapis 50-56, Diamond 58-64,
 * Amethyst 66-72, Emerald 74-80, Netherite 82-100. Only the area changes: capacity, staff caps and display limits keep
 * coming from the tier (ShopZones.Zone.baseCapacity takes the tier's capacity when the side is smaller); everything
 * measured on the area (overlaps, protection, decoration k, cleanliness caps, staff reach) uses the real side.
 * <ul>
 *   <li>Placing a core of such a tier creates the shop with the largest side that does not overlap another shop (so a
 *       core fits where the full side would not) and opens the selector ({@link #offer}).</li>
 *   <li>Upgrading to such a tier grows the shop to the largest side that fits (never smaller than it already was) and
 *       opens the selector too (CoreUpgrade.apply).</li>
 *   <li>Later, the phone's Shop app (and the chat buttons) can resize it: any allowed side that does not overlap
 *       another shop and still holds the shop's Customer's Hall. Shrinking leaves the blocks past the new edge outside
 *       the shop (unprotected, not counted).</li>
 * </ul>
 * Shops below the choice tier, and every shop when chooseShopSize is false, keep the old rule (the tier's side; an
 * upgrade only grows).
 */
public final class ShopSizes {
    private ShopSizes() {}

    public static final int STEP = 2;

    /** Why a resize is refused (lang "tcgshop.size.err.&lt;key&gt;"). */
    public static final String NOT_MANAGER = "not_manager", DORMANT = "dormant", NO_CHOICE = "no_choice", RANGE = "range", OVERLAP = "overlap",
            HALL = "hall", SAME = "same";

    /** Does this tier let the owner choose the side? */
    public static boolean choosable(ShopTier t) {
        LateGameConfig c = LateGameConfig.INSTANCE;
        return c.chooseShopSize && t != null && t.rank() > 0 && t.atLeast(c.sizeTier());
    }

    /**
     * Smallest side of the tier's range: previous tier's side + 2, rounded up onto the 2-block grid counted from the tier's
     * side (e.g. Wood 10 after Paper 5: 8); the tier's own side without a choice.
     */
    public static int min(ShopTier t) {
        if (!choosable(t)) return t.size;
        int floor = LateGameConfig.INSTANCE.minShopSide; // 0 = previous tier's side + 2
        int raw = Math.min(t.size, floor > 0 ? floor : ShopTier.byRank(t.rank() - 1).size + STEP);
        return t.size - ((t.size - raw) / STEP) * STEP; // snapped up onto the grid counted from the maximum
    }

    /** Largest side of the tier's range: the tier's own side. */
    public static int max(ShopTier t) {
        return t.size;
    }

    /** Is this an allowed side for the tier (in range, on the 2-block grid counted from the maximum)? */
    public static boolean allowed(ShopTier t, int size) {
        return size >= min(t) && size <= max(t) && (max(t) - size) % STEP == 0;
    }

    /** Snaps a side into the tier's range and onto its grid (rounding down). */
    public static int snap(ShopTier t, int size) {
        int lo = min(t), hi = max(t);
        int s = Math.max(lo, Math.min(hi, size));
        s = hi - ((hi - s + STEP - 1) / STEP) * STEP; // round toward the minimum onto the grid
        return Math.max(lo, s);
    }

    /** Does a zone of that side around core overlap any shop other than self (null = any shop)? */
    private static boolean overlaps(ShopZones zones, BlockPos core, int size, int up, @Nullable ShopZones.Zone self) {
        var box = ShopZones.boxFor(core, size, up);
        return self == null ? zones.overlaps(box) : zones.overlapsOther(box, self);
    }

    /**
     * Side a NEW shop of tier t at core gets: the tier's side when there is no choice (or -1 when it overlaps), otherwise
     * the largest allowed side that fits (-1 when not even the minimum fits).
     */
    public static int placementSize(ShopZones zones, BlockPos core, ShopTier t) {
        if (!choosable(t)) return overlaps(zones, core, t.size, t.up, null) ? -1 : t.size;
        for (int s = max(t); s >= min(t); s -= STEP) if (!overlaps(zones, core, s, t.up, null)) return s;
        return -1;
    }

    /**
     * Side zone z gets when upgraded in place to tier to: without a choice, max(current side, tier's side) (-1 when that
     * overlaps); with one, the largest allowed side that fits and is not smaller than the current one (-1 when none fits).
     */
    public static int upgradeSize(ShopZones zones, ShopZones.Zone z, ShopTier to) {
        int floor = Math.max(z.size(), min(to));
        if (!choosable(to) || floor >= max(to)) {
            int s = Math.max(z.size(), to.size);
            return overlaps(zones, z.core, s, to.up, z) ? -1 : s;
        }
        for (int s = max(to); s >= floor; s -= STEP) if (!overlaps(zones, z.core, s, to.up, z)) return s;
        return -1;
    }

    /** The smallest side a too-tight upgrade would still need (for the "would overlap NxN" message). */
    public static int upgradeNeed(ShopZones.Zone z, ShopTier to) {
        return choosable(to) ? Math.max(z.size(), min(to)) : Math.max(z.size(), to.size);
    }

    /** Largest allowed side of z's tier that does not overlap another shop (-1 = none). */
    public static int fitMax(ShopZones zones, ShopZones.Zone z) {
        ShopTier t = z.tierInfo();
        for (int s = max(t); s >= min(t); s -= STEP) if (!overlaps(zones, z.core, s, t.up, z)) return s;
        return -1;
    }

    /** Smallest allowed side that still holds the shop's Customer's Hall (the tier's minimum without a hall). */
    public static int hallMin(ServerLevel world, ShopZones.Zone z) {
        ShopTier t = z.tierInfo();
        int need = CustomersHall.sideNeeded(world, z);
        if (need <= 0) return min(t);
        for (int s = min(t); s <= max(t); s += STEP) if (s >= need) return s;
        return Integer.MAX_VALUE;
    }

    /** Why z can't be given that side (null = it can). */
    @Nullable
    public static String refusal(ServerLevel world, ShopZones zones, ShopZones.Zone z, UUID who, int size) {
        if (!z.canManage(who)) return NOT_MANAGER;
        if (z.dormant) return DORMANT;
        ShopTier t = z.tierInfo();
        if (!choosable(t)) return NO_CHOICE;
        if (!allowed(t, size)) return RANGE;
        if (size == z.size()) return SAME;
        if (overlaps(zones, z.core, size, t.up, z)) return OVERLAP;
        if (size < hallMin(world, z)) return HALL;
        return null;
    }

    /** Resizes the shop (selector screen, phone, chat button). seenSize = the side the player saw (a repeated click is ignored). */
    public static boolean resize(ServerPlayer sp, UUID zoneId, int size, int seenSize) {
        ShopOpenClose.Found f = ShopOpenClose.find(sp.getServer(), zoneId);
        if (f == null) return false;
        ShopZones.Zone z = f.zone();
        if (seenSize > 0 && seenSize != z.size() && size == z.size()) return false; // already done (double click)
        String why = refusal(f.world(), f.zones(), z, sp.getUUID(), size);
        if (SAME.equals(why)) return false;
        if (why != null) {
            sp.displayClientMessage(Component.translatable("tcgshop.size.err." + why, size, size, min(z.tierInfo()), max(z.tierInfo()))
                    .withStyle(ChatFormatting.RED), false);
            ShopServer.syncZones(sp);
            return false;
        }
        int before = z.size();
        z.size = size;
        f.zones().setDirty();
        f.world().playSound(null, z.core, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.9f, size > before ? 1.2f : 0.8f);
        sp.displayClientMessage(Component.translatable("tcgshop.size.done", size, size, before, before).withStyle(ChatFormatting.GREEN), false);
        if (size < before) sp.displayClientMessage(Component.translatable("tcgshop.size.shrunk_hint").withStyle(ChatFormatting.GRAY), false);
        dev.tcgshop.TcgShop.LOGGER.info("[shop] {} resized shop {} from {} to {}", sp.getGameProfile().getName(), z.id, before, size);
        ShopServer.syncZones(sp.getServer());
        return true;
    }

    /** Zone sync (phone) and selector data: range, current side, the largest side that fits and the smallest that keeps the hall. */
    public static void putInfo(CompoundTag out, ServerLevel world, ShopZones zones, ShopZones.Zone z) {
        ShopTier t = z.tierInfo();
        if (z.dormant || !choosable(t)) return;
        out.putInt("sz_min", min(t));
        out.putInt("sz_max", max(t));
        out.putInt("sz_fit", fitMax(zones, z));
        int hm = hallMin(world, z);
        out.putInt("sz_hall", hm == Integer.MAX_VALUE ? -1 : hm);
        out.putBoolean("sz_has_hall", CustomersHall.sideNeeded(world, z) > 0);
    }

    /**
     * Right after placing or upgrading a core of a choosable tier: opens the size selector on clients with the add-on,
     * or prints clickable sizes in chat. justPlaced only changes the heading.
     */
    public static void offer(ServerPlayer sp, ShopZones.Zone z, boolean justPlaced) {
        if (!choosable(z.tierInfo()) || sp.getServer() == null) return;
        ShopOpenClose.Found f = ShopOpenClose.find(sp.getServer(), z.id);
        if (f == null) return;
        if (Net.INSTANCE.canSend(sp, UiPayloads.Open.ID)) {
            CompoundTag d = new CompoundTag();
            d.putUUID("zone", z.id);
            d.putString("tier", z.tierInfo().key);
            d.putInt("size", z.size());
            d.putBoolean("placed", justPlaced);
            putInfo(d, f.world(), f.zones(), z);
            dev.tcgshop.shop.ShopServer.flushZones(sp); // 1.4.0 (O, A4-07): a zone sync due this tick goes out before the window opens
            Net.INSTANCE.send(sp, new UiPayloads.Open("shop_size", d));
            return;
        }
        chatOffer(sp, f.world(), f.zones(), z);
    }

    /** Chat fallback: "[34] [36] [38] [40]" buttons running /tcgshop shopcore resize. */
    public static void chatOffer(ServerPlayer sp, ServerLevel world, ShopZones zones, ShopZones.Zone z) {
        ShopTier t = z.tierInfo();
        int fit = fitMax(zones, z), hm = hallMin(world, z);
        MutableComponent line = Component.translatable("tcgshop.size.chat", min(t), max(t)).withStyle(ChatFormatting.AQUA);
        for (int s = min(t); s <= max(t); s += STEP) {
            boolean ok = s <= fit && s >= hm;
            final int side = s;
            MutableComponent b = Component.literal(" [" + s + "]");
            if (s == z.size()) b.withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
            else if (!ok) b.withStyle(ChatFormatting.DARK_GRAY);
            else b.withStyle(st -> st.withColor(ChatFormatting.GREEN)
                    .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/tcgshop shopcore resize " + z.id + " " + side + " " + z.size()))
                    .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.translatable("tcgshop.size.chat_hover", side, side))));
            line.append(b);
        }
        sp.displayClientMessage(line, false);
    }
}
