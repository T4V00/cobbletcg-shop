package dev.tcgshop.folk;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

/**
 * 2.7.0: what a neighbour does for a living. hand: what they carry; armed: it is a weapon and they use it on monsters and
 * attackers; road: also met far from villages; gift: what they hand you once a day (null = only words).
 */
public enum FolkRole {
    FARMER(Items.WHEAT, false, false, Items.BREAD, 3), FISHER(Items.FISHING_ROD, false, true, Items.COOKED_COD, 2),
    MINER(Items.IRON_PICKAXE, false, true, Items.TORCH, 8), LUMBERJACK(Items.IRON_AXE, true, true, Items.OAK_LOG, 6),
    HUNTER(Items.STONE_SWORD, true, true, Items.LEATHER, 2), WATCHMAN(Items.IRON_SWORD, true, false, null, 0),
    MERCENARY(Items.DIAMOND_SWORD, true, true, null, 0), KNIGHT(Items.IRON_SWORD, true, true, null, 0),
    SAILOR(Items.SPYGLASS, false, true, Items.STRING, 4), COOK(Items.BOWL, false, false, Items.MUSHROOM_STEW, 1),
    MEDIC(Items.GLISTERING_MELON_SLICE, false, true, Items.GOLDEN_CARROT, 2), ELDER(Items.STICK, false, false, null, 0),
    KID(Items.SWEET_BERRIES, false, false, Items.COOKIE, 2), TRAVELLER(Items.MAP, false, true, null, 0),
    BARD(Items.GOAT_HORN, false, true, null, 0), HERBALIST(Items.FERN, false, true, Items.GLOW_BERRIES, 4),
    POSTMAN(Items.PAPER, false, true, Items.PAPER, 4), BLACKSMITH(Items.IRON_SHOVEL, true, false, Items.IRON_NUGGET, 9),
    MONK(Items.CANDLE, false, false, Items.CANDLE, 1), PHOTOGRAPHER(Items.SPYGLASS, false, true, null, 0),
    BEEKEEPER(Items.HONEYCOMB, false, false, Items.HONEY_BOTTLE, 1), ARCHAEOLOGIST(Items.BRUSH, false, true, Items.CLAY_BALL, 6),
    EXPLORER(Items.IRON_SWORD, true, true, Items.COMPASS, 1), FLORIST(Items.POPPY, false, false, Items.BONE_MEAL, 4),
    STOREKEEPER(Items.BOOK, false, false, Items.TORCH, 6), RANCHER(Items.LEAD, false, false, Items.HAY_BLOCK, 1);

    public final String key = name().toLowerCase(java.util.Locale.ROOT);
    public final Item hand;
    public final boolean armed, road;
    @Nullable public final Item gift;
    public final int giftCount;

    FolkRole(Item hand, boolean armed, boolean road, @Nullable Item gift, int giftCount) {
        this.hand = hand;
        this.armed = armed;
        this.road = road;
        this.gift = gift;
        this.giftCount = giftCount;
    }

    public static FolkRole byKey(String k) {
        for (FolkRole r : values()) if (r.key.equals(k)) return r;
        return FARMER;
    }
}
