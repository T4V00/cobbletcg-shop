package dev.tcgshop.events;

import dev.tcgshop.entity.CustomerEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/**
 * Sum of all modifiers of a shop's active events, with the global caps already applied
 * (EventsConfig.clamps). Cached by EventManager.mods(zone) and rebuilt when any event changes.
 * {@link #NONE} = no events (all neutral).
 */
public final class Mods {
    public final double spawnMult, buyMult, perceivedMult, haggleMult, patienceMult, serviceMult, revenueMult;
    public final int maxCustAdd, moodStart, repDelta, lightDelta, decorDelta, lightingOverride;
    /** Weight of each customer type (index = CustomerEntity.Type.ordinal()), 1 = normal. */
    private final double[] typeW;
    private final List<FilteredMult> buyFilters;
    private final Set<Long> disabledDisplays, closedDoors;
    private final Set<String> disabledSlots;
    public final boolean registerDown;
    /** Only for the phone / debugging: some event is active. */
    public final boolean any;

    /** Purchase multiplier that only applies to certain products ("packs", "cards", "fair_price", "newest_set", "set:&lt;id&gt;"). */
    public record FilteredMult(String filter, double mult) {}

    public static final Mods NONE = new Builder().build(false);

    private Mods(Builder b, boolean any) {
        EventsConfig.Clamps c = EventsConfig.INSTANCE.clamps;
        spawnMult = clamp(b.spawnMult, c.spawnMult);
        buyMult = clamp(b.buyMult, c.buyMult);
        perceivedMult = clamp(b.perceivedMult, c.perceivedMult);
        haggleMult = clamp(b.haggleMult, c.haggleMult);
        patienceMult = clamp(b.patienceMult, c.patienceMult);
        serviceMult = clamp(b.serviceMult, c.serviceMult);
        revenueMult = Math.max(1.0, Math.min(Math.min(1.15, c.revenueMultMax), b.revenueMult));
        maxCustAdd = (int) clamp(b.maxCustAdd, c.maxCustAdd);
        moodStart = (int) clamp(b.moodStart, c.moodStart);
        repDelta = (int) clamp(b.repDelta, c.repDelta);
        lightDelta = Math.max(-8, Math.min(8, b.lightDelta));
        decorDelta = Math.max(-10, Math.min(10, b.decorDelta));
        lightingOverride = b.lightingOverride;
        typeW = b.typeW.clone();
        for (int i = 0; i < typeW.length; i++) typeW[i] = Math.max(0, Math.min(c.typeWeightMax, typeW[i]));
        buyFilters = Collections.unmodifiableList(new ArrayList<>(b.buyFilters));
        disabledDisplays = Set.copyOf(b.disabledDisplays);
        disabledSlots = Set.copyOf(b.disabledSlots);
        closedDoors = Set.copyOf(b.closedDoors);
        registerDown = b.registerDown;
        this.any = any;
    }

    private static double clamp(double v, double[] range) {
        if (range == null || range.length < 2) return v;
        return Double.isNaN(v) ? range[0] : Math.max(range[0], Math.min(range[1], v));
    }

    public double typeWeight(CustomerEntity.Type t) { return typeW[t.ordinal()]; }

    public boolean isDisplayDisabled(BlockPos pos, int slot) {
        if (disabledDisplays.isEmpty() && disabledSlots.isEmpty()) return false;
        long l = pos.asLong();
        return disabledDisplays.contains(l) || disabledSlots.contains(l + ":" + slot);
    }

    public boolean isDoorClosed(BlockPos door) { return !closedDoors.isEmpty() && closedDoors.contains(door.asLong()); }

    public boolean hasClosedDoors() { return !closedDoors.isEmpty(); }

    /**
     * Purchase-chance multiplier for that product: the general one times the matching filtered ones, with the global
     * buyMult cap. ratio = displayed price / market.
     */
    public double buyMultFor(ItemStack st, double ratio) {
        double m = buyMult;
        for (FilteredMult f : buyFilters) if (matchesFilter(f.filter(), st, ratio)) m *= f.mult();
        return clamp(m, EventsConfig.INSTANCE.clamps.buyMult);
    }

    public static boolean matchesFilter(String filter, ItemStack st, double ratio) {
        String f = filter.toLowerCase(Locale.ROOT);
        if (f.equals("packs")) return dev.masterball.api.card.CardInfo.isPack(st) || st.is(dev.tcgshop.shop.TcgBlocks.BOOSTER_BOX_ITEM)
                || dev.tcgshop.shop.ShopServer.isSealedProduct(st); // 1.7.0: sealed products are pack products too (vaults are not)
        if (f.equals("cards")) return dev.masterball.api.card.CardInfo.isCard(st);
        if (f.equals("fair_price")) return ratio <= 1.0001;
        if (f.equals("newest_set")) return SetHelper.isNewestSet(st);
        if (f.equals("old_sets")) return SetHelper.isOldSet(st);
        if (f.startsWith("set:")) return f.substring(4).equals(SetHelper.setOf(st));
        if (f.startsWith("species:")) return f.substring(8).equals(dev.tcgshop.collection.Titles.speciesOf(st)); // 2.0.0: card species ("@pick" is resolved by ModifierEffect)
        return false;
    }

    // ------------------------------------------------------------------ building

    /** Accumulator: multipliers are multiplied, addends are added (effects call this in contribute). */
    public static final class Builder {
        public double spawnMult = 1, buyMult = 1, perceivedMult = 1, haggleMult = 1, patienceMult = 1, serviceMult = 1, revenueMult = 1;
        public int maxCustAdd, moodStart, repDelta, lightDelta, decorDelta, lightingOverride = -1;
        public final double[] typeW = new double[CustomerEntity.Type.values().length];
        public final List<FilteredMult> buyFilters = new ArrayList<>();
        public final Set<Long> disabledDisplays = new HashSet<>(), closedDoors = new HashSet<>();
        public final Set<String> disabledSlots = new HashSet<>();
        public boolean registerDown;

        public Builder() {
            java.util.Arrays.fill(typeW, 1.0);
        }

        /** typeName: whale, thief, seller, trader, haggler, picky, regular. */
        public Builder type(String typeName, double mult) {
            try {
                typeW[CustomerEntity.Type.valueOf(typeName.trim().toUpperCase(Locale.ROOT)).ordinal()] *= mult;
            } catch (IllegalArgumentException ignored) {}
            return this;
        }

        /** Adds an instance's locks (displays, doors, register, light). */
        public Builder locks(EventInstance e) {
            disabledDisplays.addAll(e.disabledDisplays);
            disabledSlots.addAll(e.disabledSlots);
            closedDoors.addAll(e.closedDoors);
            registerDown |= e.registerDown;
            if (e.lightingOverride >= 0) lightingOverride = lightingOverride < 0 ? e.lightingOverride : Math.min(lightingOverride, e.lightingOverride);
            return this;
        }

        public Mods build(boolean any) { return new Mods(this, any); }
    }
}
