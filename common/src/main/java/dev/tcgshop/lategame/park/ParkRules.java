package dev.tcgshop.lategame.park;

import dev.tcgshop.TcgShop;
import dev.tcgshop.lategame.EmpireKit;
import dev.tcgshop.lategame.empire.Empire;
import dev.tcgshop.pricing.PriceService;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) the park's block rules (server side):
 * <ul>
 *   <li>licence: park items can only be placed by a player who bought the park licence (Empire system "themepark");</li>
 *   <li>structures ({@link #placeProblem}): inside your own park zone, one gate, at most ParkConfig.maxPerKind of each
 *       kind, and the whole design must fit on free ground (ParkDesign.problem);</li>
 *   <li>{@link #placed}: registers the structure in the park (restoring the upgrades / condition the item carries),
 *       binds its booth and builds the design; {@link #removed}: takes it down and drops the item with its state,
 *       including how many design blocks were missing (paid for when it is placed again: {@link #rebuildCost});</li>
 *   <li>paths and lamps inside a park update that park's counts (and ParkMarks, which recounts them when a zone is
 *       created or grown);</li>
 *   <li>protection ({@link #mayBreak}): the park's own blocks (booths, paths, lamps) can only be broken by the park's
 *       owner, and the blocks of a built structure by nobody (the owner breaks the booth to take it down); creative
 *       players are not limited. Other blocks inside a zone are not protected, so a zone created over someone
 *       else's build never locks them out of it.</li>
 * </ul>
 */
public final class ParkRules {
    private ParkRules() {}

    public record Problem(String key, Object... args) {}

    /** Can this player use park items at all (licence bought and the park enabled)? Server side. */
    public static boolean mayUse(Player p) {
        MinecraftServer s = p.getServer();
        return s != null && ThemePark.licensed(s, p.getUUID());
    }

    /** Park structure / path / lamp items: never sold on shop displays (C7: no park content in shops without the licence). */
    public static boolean isParkItem(ItemStack stack) {
        return stack.getItem() instanceof ParkStructureItem || stack.getItem() instanceof ParkBlocks.ParkPlainItem;
    }

    public static void tellNotForSale(Player p) {
        p.displayClientMessage(Component.translatable("tcgshop.park.err.not_for_sale").withStyle(ChatFormatting.RED), true);
    }

    public static void tellNoLicence(Player p) {
        p.displayClientMessage(Component.translatable("tcgshop.park.err.licence", PriceService.format(ThemePark.licencePrice())).withStyle(ChatFormatting.RED), false);
    }

    /** Missing design blocks the structure item carries (taken down after some were destroyed or moved). */
    public static int missing(ItemStack stack) {
        return Math.max(0, ParkStructureItem.saved(stack).getInt("miss"));
    }

    /** Price of rebuilding the missing design blocks the item carries (0 = nothing missing). */
    public static long rebuildCost(ItemStack stack) {
        return EmpireKit.mul(ParkConfig.INSTANCE.rebuildBlockPrice, missing(stack));
    }

    @Nullable
    public static Problem placeProblem(Level world, BlockPos pos, Direction facing, @Nullable Player player, ParkKind kind, ItemStack stack) {
        if (!(world instanceof ServerLevel sw) || player == null) return new Problem("tcgshop.park.err.licence", PriceService.format(ThemePark.licencePrice()));
        MinecraftServer server = sw.getServer();
        if (!ThemePark.licensed(server, player.getUUID()))
            return new Problem("tcgshop.park.err.licence", PriceService.format(ThemePark.licencePrice()));
        ParkIndex.Zone zone = ParkIndex.of(server, player.getUUID());
        if (zone == null) return new Problem("tcgshop.park.err.no_zone");
        if (!zone.dim().equals(ParkIndex.dimId(sw)) || !zone.contains(pos)) return new Problem("tcgshop.park.err.not_in_park");
        ParkData park = ThemePark.park(server, player.getUUID());
        if (park.count(kind) >= kind.maxPerPark()) return new Problem("tcgshop.park.err.limit", kind.maxPerPark(), Component.translatable(kind.nameKey()));
        ParkDesign d = ParkDesign.get(kind);
        if (d == null) return new Problem("tcgshop.park.err.design");
        ParkDesign.Problem dp = d.problem(sw, pos, facing, zone);
        if (dp != null) return new Problem(dp.key(), dp.pos().getX(), dp.pos().getY(), dp.pos().getZ());
        long rebuild = rebuildCost(stack);
        if (rebuild > 0 && player instanceof ServerPlayer sp && EmpireKit.wallet(sp) < rebuild)
            return new Problem("tcgshop.park.err.rebuild", PriceService.format(rebuild), missing(stack));
        return null;
    }

    public static void explain(Player p, Problem pr) {
        p.displayClientMessage(Component.translatable(pr.key(), pr.args()).withStyle(ChatFormatting.RED), false);
    }

    public static void placed(ServerLevel w, BlockPos pos, Direction facing, ServerPlayer sp, ParkKind kind, ItemStack stack) {
        MinecraftServer server = w.getServer();
        ParkData park = ThemePark.park(server, sp.getUUID());
        ParkData.Struct s = park.add(kind, ParkIndex.dimId(w), pos, facing, EmpireKit.today(server));
        CompoundTag saved = ParkStructureItem.saved(stack);
        if (saved.contains("lv")) {
            int[] lv = saved.getIntArray("lv");
            for (int i = 0; i < Math.min(lv.length, ParkData.TRACKS); i++) s.setLevel(i, lv[i]);
            s.setCond(saved.getDouble("cond"));
            if (saved.getBoolean("broken")) s.e.putBoolean("broken", true);
            if (saved.contains("tk")) s.e.putLong("tk", saved.getLong("tk"));
            if (saved.getBoolean("op")) s.e.putBoolean("op", true);
        }
        long rebuild = rebuildCost(stack);
        if (rebuild > 0) {
            if (EmpireKit.charge(sp, rebuild, "tcgshop.park.title")) {
                park.invest(rebuild);
                sp.displayClientMessage(Component.translatable("tcgshop.park.rebuilt", PriceService.format(rebuild), missing(stack)).withStyle(ChatFormatting.YELLOW), false);
            } else { // the wallet changed since placeProblem (same tick): built anyway, but it starts broken and worn out
                s.e.putBoolean("broken", true);
                s.setCond(0);
                TcgShop.LOGGER.warn("[park] {} could not pay {} to rebuild a {}", sp.getGameProfile().getName(), rebuild, kind.id);
            }
        }
        Empire.dirty(server);
        if (w.getBlockEntity(pos) instanceof ParkCoreBlockEntity be) be.bind(sp.getUUID(), sp.getGameProfile().getName(), s.id());
        ParkDesign d = ParkDesign.get(kind);
        if (d != null) d.build(w, pos, facing);
        w.playSound(null, pos, SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.BLOCKS, 0.8f, 1.1f);
        sp.displayClientMessage(Component.translatable("tcgshop.park.placed", Component.translatable(kind.nameKey())).withStyle(ChatFormatting.GOLD), false);
        if (kind.ride() && !s.operator()) sp.displayClientMessage(Component.translatable("tcgshop.park.placed_operator").withStyle(ChatFormatting.YELLOW), false);
        TcgShop.LOGGER.info("[park] {} placed a {} at {}", sp.getGameProfile().getName(), kind.id, pos.toShortString());
        ParkSim.refreshStructure(w, park, s, sp.getGameProfile().getName());
        ParkNet.send(sp);
    }

    public static void removed(ServerLevel w, BlockPos pos, Direction facing, ParkKind kind, ParkCoreBlockEntity be) {
        MinecraftServer server = w.getServer();
        ItemStack drop = new ItemStack(ParkBlocks.ITEMS.get(kind));
        if (be.owner != null && Empire.peekData(server, be.owner, ThemePark.ID) != null) {
            ParkData park = ThemePark.park(server, be.owner);
            ParkData.Struct s = park.byId(be.structId);
            if (s != null && s.pos().equals(pos)) {
                CompoundTag saved = new CompoundTag();
                int[] lv = new int[ParkData.TRACKS];
                for (int i = 0; i < lv.length; i++) lv[i] = s.level(i);
                saved.putIntArray("lv", lv);
                saved.putDouble("cond", s.cond());
                saved.putBoolean("broken", s.broken());
                if (s.e.contains("tk")) saved.putLong("tk", s.e.getLong("tk"));
                saved.putBoolean("op", s.operator());
                CompoundTag root = new CompoundTag();
                root.put(ParkStructureItem.DATA, saved);
                drop.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
                park.remove(s.id());
                Empire.dirty(server);
            }
        }
        ParkDesign d = ParkDesign.get(kind);
        int missing = d != null ? d.dismantle(w, pos, facing) : 0;
        if (missing > 0) { // rebuilding them is paid when it is placed again (design blocks are never free)
            CustomData cd = drop.get(DataComponents.CUSTOM_DATA);
            CompoundTag root = cd == null ? new CompoundTag() : cd.copyTag();
            CompoundTag saved = root.getCompound(ParkStructureItem.DATA);
            saved.putInt("miss", missing);
            root.put(ParkStructureItem.DATA, saved);
            drop.set(DataComponents.CUSTOM_DATA, CustomData.of(root));
        }
        if (!be.noDrop) Block.popResource(w, pos, drop);
        ServerPlayer owner = be.owner == null ? null : server.getPlayerList().getPlayer(be.owner);
        if (owner != null) ParkNet.send(owner);
    }

    /** Right-click on a booth: the attraction's status. */
    public static void describe(ServerLevel w, ServerPlayer sp, BlockPos pos, ParkKind kind) {
        if (!(w.getBlockEntity(pos) instanceof ParkCoreBlockEntity be) || be.owner == null) return;
        MinecraftServer server = w.getServer();
        ParkData park = ThemePark.park(server, be.owner);
        ParkData.Struct s = park.byId(be.structId);
        Component name = Component.translatable(kind.nameKey()).withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD);
        sp.displayClientMessage(Component.translatable("tcgshop.park.info.head", name, be.ownerName).withStyle(ChatFormatting.GRAY), false);
        if (s == null) return;
        if (kind.ride()) {
            String state = s.broken() ? "broken" : !s.operator() ? "no_operator" : s.closedByOwner() ? "closed" : "running";
            sp.displayClientMessage(Component.translatable("tcgshop.park.info.ride", Component.translatable("tcgshop.park.state." + state),
                    Math.round(s.cond()), Math.round(park.pop(s, ThemePark.night(w))), PriceService.format(s.ticket())).withStyle(ChatFormatting.AQUA), false);
        } else if (kind.stand()) {
            sp.displayClientMessage(Component.translatable("tcgshop.park.info.stand", PriceService.format(park.standPrice(kind.standIndex))).withStyle(ChatFormatting.AQUA), false);
        } else if (kind.decor()) { // C7 part 2: decorations and themed-zone landmarks
            double r = kind.decorIndex < ParkConfig.INSTANCE.decorRating.length ? ParkConfig.INSTANCE.decorRating[kind.decorIndex] : 0;
            sp.displayClientMessage(Component.translatable("tcgshop.park.info.decor", String.format(java.util.Locale.ROOT, "%.2f", r),
                    Math.round(kind.draw() * 100) + "%").withStyle(ChatFormatting.AQUA), false);
            if (kind.landmark >= 0) sp.displayClientMessage(Component.translatable("tcgshop.park.info.landmark",
                    Component.translatable("tcgshop.park.theme." + ParkKind.THEMES[kind.landmark]), park.themeLevel(kind.landmark)).withStyle(ChatFormatting.LIGHT_PURPLE), false);
        } else {
            sp.displayClientMessage(Component.translatable("tcgshop.park.info.gate", String.format(java.util.Locale.ROOT, "%.1f", park.rating()),
                    PriceService.format(park.entryPrice())).withStyle(ChatFormatting.AQUA), false);
        }
        if (sp.getUUID().equals(be.owner)) sp.displayClientMessage(Component.translatable("tcgshop.park.info.owner").withStyle(ChatFormatting.DARK_GRAY), false);
    }

    // ---------------------------------------------------------------- paths and lamps

    public static void countPath(ServerLevel w, BlockPos pos, int delta) {
        count(w, pos, "paths", delta);
    }

    public static void countLamp(ServerLevel w, BlockPos pos, int delta) {
        count(w, pos, "lamps", delta);
    }

    private static void count(ServerLevel w, BlockPos pos, String key, int delta) {
        ParkMarks.get(w).mark(key, pos, delta > 0);
        ParkIndex.Zone z = ParkIndex.at(w, pos);
        if (z == null) return;
        MinecraftServer server = w.getServer();
        CompoundTag d = Empire.data(server, z.owner(), ThemePark.ID);
        d.putInt(key, Math.max(0, d.getInt(key) + delta));
        Empire.dirty(server);
    }

    // ---------------------------------------------------------------- protection

    /**
     * PlayerEvents.BREAK_BLOCK: inside a park, its booths, paths and lamps can only be broken by its owner, and the
     * blocks of a built structure by nobody (break the booth to take the structure down). Creative players are not
     * limited; every other block of the zone is not protected.
     */
    public static boolean mayBreak(Level world, Player player, BlockPos pos, BlockState state) {
        if (!(world instanceof ServerLevel sw) || player.isCreative()) return true;
        ParkIndex.Zone z = ParkIndex.at(world, pos);
        if (z == null) return true;
        ParkKind cell = designCellAt(sw, z.owner(), pos);
        if (cell != null) {
            player.displayClientMessage(Component.translatable("tcgshop.park.err.design_block", Component.translatable(cell.nameKey())).withStyle(ChatFormatting.RED), true);
            return false;
        }
        boolean parkBlock = state.getBlock() instanceof ParkCoreBlock || state.getBlock() instanceof ParkLampBlock || state.is(ParkBlocks.PATH);
        if (!parkBlock || z.owner().equals(player.getUUID())) return true;
        player.displayClientMessage(Component.translatable("tcgshop.park.err.protected").withStyle(ChatFormatting.RED), true);
        return false;
    }

    /** The kind of the owner's built structure whose design has a static block at pos (booths excluded), or null. */
    @Nullable
    public static ParkKind designCellAt(ServerLevel w, UUID owner, BlockPos pos) {
        MinecraftServer server = w.getServer();
        if (Empire.peekData(server, owner, ThemePark.ID) == null) return null;
        String dim = ParkIndex.dimId(w);
        for (ParkData.Struct s : ThemePark.park(server, owner).structures()) {
            ParkKind k = s.kind();
            if (k == null || !s.dim().equals(dim)) continue;
            ParkDesign d = ParkDesign.get(k);
            if (d == null || !d.box(s.pos(), s.facing()).contains(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5)) continue;
            if (d.isDesignCell(s.pos(), s.facing(), pos)) return k;
        }
        return null;
    }

    static UUID ownerOf(ParkCoreBlockEntity be) {
        return be.owner;
    }
}
