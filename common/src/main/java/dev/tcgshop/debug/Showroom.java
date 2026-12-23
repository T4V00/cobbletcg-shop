package dev.tcgshop.debug;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import dev.masterball.api.card.CardCatalog;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.item.CardItems;
import dev.masterball.api.platform.event.ServerEvents;
import dev.tcgshop.shop.BoosterBox;
import dev.tcgshop.shop.DisplayKind;
import dev.tcgshop.shop.ShopDisplayBlock;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import dev.tcgshop.shop.ShopServer;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Operator-only staging helper for trailers and screenshots.
 * <ul>
 *   <li>{@code /tcgshop showroom build} lays out a set of shop fixtures in front of the player, facing them.</li>
 *   <li>{@code /tcgshop showroom fill [radius]} stocks every empty slot of the fixtures around the player with
 *   high-rarity cards, sealed packs or booster boxes (whatever the fixture holds), priced like a normal stocking.</li>
 * </ul>
 */
public final class Showroom {
    private Showroom() {}

    /** Rows of fixtures: {forward distance, right offset, block id}. */
    private static final Object[][] LAYOUT = {
            // back wall
            {13, -15, "noir_grand_gallery"}, {13, -9, "rgb_card_wall"}, {13, -4, "noir_pack_wall"},
            {13, 1, "rgb_grand_wall"}, {13, 6, "card_wall"}, {13, 11, "rgb_box_shelf"},
            // middle row
            {8, -14, "noir_tall_vitrine"}, {8, -11, "showcase"}, {8, -7, "noir_island"}, {8, -2, "rgb_showcase"},
            {8, 2, "noir_counter_case"}, {8, 7, "rgb_showcase"}, {8, 10, "noir_box_tower"}, {8, 13, "noir_tall_vitrine"},
            // front row
            {3, -13, "display_case"}, {3, -8, "rgb_glass_cube"}, {3, -4, "noir_pedestal"}, {3, 3, "noir_jewel_case"},
            {3, 7, "rgb_prism_pedestal"}, {3, 10, "pack_shelf"},
    };

    private static Map<Rarity.Family, List<Item>> byFamily;

    public static void register() {
        ServerEvents.COMMANDS.register((d, access, env) -> d.register(Commands.literal("tcgshop")
                .then(Commands.literal("showroom").requires(src -> src.hasPermission(2))
                        .then(Commands.literal("build").executes(ctx -> build(ctx.getSource().getPlayerOrException())))
                        .then(Commands.literal("gym").then(Commands.argument("type", com.mojang.brigadier.arguments.StringArgumentType.word())
                                .executes(ctx -> gym(ctx.getSource(), ctx.getSource().getPlayerOrException(),
                                        com.mojang.brigadier.arguments.StringArgumentType.getString(ctx, "type")))))
                        .then(Commands.literal("fill")
                                .executes(ctx -> fill(ctx.getSource(), ctx.getSource().getPlayerOrException(), 24))
                                .then(Commands.argument("radius", IntegerArgumentType.integer(1, 96))
                                        .executes(ctx -> fill(ctx.getSource(), ctx.getSource().getPlayerOrException(),
                                                IntegerArgumentType.getInteger(ctx, "radius"))))))));
    }

    /**
     * 2.2.1: builds the current gym design of {@code type} in front of the player, door facing them (staging only: the
     * gym's anchor hydrates it like a generated one, so the leader and trainers appear on the first visit).
     */
    private static int gym(CommandSourceStack src, ServerPlayer p, String type) {
        String id = dev.tcgshop.world.gym.Gyms.designId(type);
        dev.tcgshop.world.design.StructureDesign d = dev.tcgshop.world.design.StructureDesign.get(dev.tcgshop.world.gym.Gyms.FOLDER, id);
        if (d == null) {
            src.sendFailure(Component.literal("No gym design " + id));
            return 0;
        }
        Direction fwd = p.getDirection();
        Direction facing = fwd; // authored forward = south, door on the authored north face: it ends up facing the player
        BlockPos center = p.blockPosition().below().relative(fwd, d.d / 2 + 4);
        BlockPos off = new BlockPos(d.ax - d.w / 2, d.ay, d.az - d.d / 2).rotate(dev.tcgshop.world.design.StructureDesign.rotation(facing));
        BlockPos anchor = center.offset(off);
        // 2.2.1: a rebuild from the same spot reuses the anchor position, hence the structureId (same format as
        // StructureAnchorBlockEntity.structureId()): forget the old gym there (and any gym the new footprint overlaps)
        // first, else the anchor would keep resolving the old type, NPCs and protected box
        ServerLevel level = p.serverLevel();
        String gymId = level.dimension().location().getPath() + "_" + Long.toString(anchor.asLong(), 36);
        int forgotten = dev.tcgshop.world.gym.Gyms.clearForBuild(level, gymId, d.box(anchor, facing));
        int n = dev.tcgshop.world.VillageShopPiece.place(level, net.minecraft.world.level.levelgen.structure.BoundingBox.infinite(),
                d, anchor, facing, dev.tcgshop.world.gym.Gyms.ANCHOR_KIND, p.getRandom().nextLong(), 12);
        src.sendSuccess(() -> Component.literal("Built " + id + " (" + n + " blocks) centred at " + center.toShortString()
                + (forgotten > 0 ? ", replaced " + forgotten + " old gym(s)" : "")), true);
        return 1;
    }

    private static int build(ServerPlayer p) {
        ServerLevel world = p.serverLevel();
        Direction fwd = p.getDirection();
        Direction right = fwd.getClockWise();
        Direction facing = fwd.getOpposite();
        BlockPos origin = p.blockPosition();
        int placed = 0;
        for (Object[] row : LAYOUT) {
            int f = (Integer) row[0], r = (Integer) row[1];
            Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("tcgshop", (String) row[2]));
            if (!(b instanceof ShopDisplayBlock sd)) continue;
            BlockPos master = origin.relative(fwd, f).relative(right, r);
            DisplayKind k = sd.kind;
            for (int part = 0; part < k.parts(); part++) world.setBlockAndUpdate(k.partPos(master, facing, part), Blocks.AIR.defaultBlockState());
            BlockState st = sd.defaultBlockState().setValue(ShopDisplayBlock.FACING, facing).setValue(ShopDisplayBlock.PART, 0);
            world.setBlockAndUpdate(master, st);
            sd.setPlacedBy(world, master, st, p, ItemStack.EMPTY);
            placed++;
        }
        int n = placed;
        p.sendSystemMessage(Component.literal("Showroom: placed " + n + " fixtures"));
        return placed;
    }

    private static int fill(CommandSourceStack src, ServerPlayer p, int radius) {
        ServerLevel world = p.serverLevel();
        RandomSource rnd = world.getRandom();
        load();
        List<String> sets = new ArrayList<>();
        for (CardCatalog.SetInfo s : CardCatalog.sets())
            if (!s.pocket() && CardInfo.sealedOf(s.id()) != null && CardInfo.item(CardInfo.sealedOf(s.id())) != null
                    && !BoosterBox.isRemovedBox(BoosterBox.of(s.id()))) sets.add(s.id());
        BlockPos c = p.blockPosition();
        int stocked = 0, fixtures = 0;
        for (BlockPos pos : BlockPos.betweenClosed(c.offset(-radius, -4, -radius), c.offset(radius, 6, radius))) {
            if (!(world.getBlockEntity(pos) instanceof ShopDisplayBlockEntity be)) continue;
            if (!(world.getBlockState(pos).getBlock() instanceof ShopDisplayBlock sd)) continue;
            fixtures++;
            String name = sd.kind.name();
            boolean boxes = sd.kind.layout == DisplayKind.Layout.BOXES || name.contains("BOX");
            boolean packs = !boxes && name.contains("PACK");
            for (int i = 0; i < be.getContainerSize(); i++) {
                if (!be.getItem(i).isEmpty()) continue;
                ItemStack st;
                if ((boxes || packs) && !sets.isEmpty()) {
                    String set = sets.get(rnd.nextInt(sets.size()));
                    st = boxes ? BoosterBox.of(set) : new ItemStack(CardInfo.item(CardInfo.sealedOf(set)), 1 + rnd.nextInt(6));
                } else st = randomCard(rnd);
                if (st == null || st.isEmpty()) continue;
                be.setItem(i, st);
                be.setPrice(i, ShopServer.priceOf(st, 1.0));
                stocked++;
            }
            be.changed();
        }
        int s = stocked, f = fixtures;
        src.sendSuccess(() -> Component.literal("Showroom: stocked " + s + " slots in " + f + " fixtures"), false);
        return stocked;
    }

    private static ItemStack randomCard(RandomSource rnd) {
        double r = rnd.nextDouble();
        Rarity.Family fam = r < 0.35 ? Rarity.Family.SPECIAL_ILLUSTRATION_RARE : r < 0.55 ? Rarity.Family.HYPER_RARE
                : r < 0.75 ? Rarity.Family.ILLUSTRATION_RARE : r < 0.9 ? Rarity.Family.ULTRA_RARE : Rarity.Family.DOUBLE_RARE;
        List<Item> pool = byFamily.get(fam);
        if (pool == null || pool.isEmpty()) pool = byFamily.values().stream().filter(l -> !l.isEmpty()).findFirst().orElse(List.of());
        return pool.isEmpty() ? ItemStack.EMPTY : new ItemStack(pool.get(rnd.nextInt(pool.size())));
    }

    private static synchronized void load() {
        if (byFamily != null) return;
        Map<Rarity.Family, List<Item>> map = new EnumMap<>(Rarity.Family.class);
        for (Item it : CardItems.cards())
            map.computeIfAbsent(Rarity.of(BuiltInRegistries.ITEM.getKey(it)).family, k -> new ArrayList<>()).add(it);
        byFamily = map;
    }
}
