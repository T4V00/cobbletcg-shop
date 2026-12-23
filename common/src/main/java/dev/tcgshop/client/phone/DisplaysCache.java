package dev.tcgshop.client.phone;

import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.5.0: the rows of the phone's Displays app (one per product on a display case), built from ClientSocial.displays
 * only when the data, the level, the text generation (language, fonts) or the currency suffix change. Until 1.4 the app
 * parsed every slot's ItemStack (codec decode) and formatted its prices every frame. Same rows, same texts. No client
 * classes: GuiCacheSelfTest builds and compares rows on a server.
 */
public final class DisplaysCache {
    /** One displayed product with its texts. The widths are filled by the screen on first use (same text generation). */
    public static final class Row {
        public final long pos, price, market;
        public final int slot;
        public final ItemStack stack;
        public final double diff;
        public final String name, where, priceText, diffText;
        public int priceW = -1, diffW = -1;

        Row(long pos, int slot, ItemStack stack, long price, long market, String block) {
            this.pos = pos;
            this.slot = slot;
            this.stack = stack;
            this.price = price;
            this.market = market;
            this.name = stack.getHoverName().getString();
            BlockPos bp = BlockPos.of(pos);
            this.where = Component.translatable(block).getString() + " · " + bp.getX() + " " + bp.getY() + " " + bp.getZ();
            this.diff = market == 0 ? 0 : (price - market) * 100.0 / market;
            this.priceText = PriceService.format(price);
            this.diffText = String.format(Locale.ROOT, "%+.0f%%", diff);
        }
    }

    private List<Row> rows = List.of();
    private long totalValue;
    private Component summary = Component.empty();
    private boolean zonesEmpty = true, built;
    private int dataGen, textGen, builds;
    private Object level;
    private String suffix;

    /**
     * Rebuilds the rows if any input changed. {@code parse} turns a slot's "item" tag into its stack (null: no level, every
     * stack is empty, as before). Returns true when it rebuilt.
     */
    public boolean update(int dataGen, CompoundTag data, Object level, int textGen, String currencySuffix, Function<Tag, ItemStack> parse) {
        if (built && dataGen == this.dataGen && level == this.level && textGen == this.textGen && Objects.equals(currencySuffix, suffix)) return false;
        List<Row> out = new ArrayList<>();
        long total = 0;
        var zones = data.getList("zones", 10);
        for (int zi = 0; zi < zones.size(); zi++) {
            var ds = zones.getCompound(zi).getList("displays", 10);
            for (int di = 0; di < ds.size(); di++) {
                var d = ds.getCompound(di);
                var sl = d.getList("slots", 10);
                for (int si = 0; si < sl.size(); si++) {
                    var s = sl.getCompound(si);
                    ItemStack st = parse == null ? ItemStack.EMPTY : parse.apply(s.get("item"));
                    out.add(new Row(d.getLong("pos"), s.getInt("i"), st, s.getLong("price"), s.getLong("market"), d.getString("block")));
                    total += s.getLong("price") * Math.max(1, st.getCount());
                }
            }
        }
        rows = out;
        totalValue = total;
        zonesEmpty = zones.isEmpty();
        summary = Component.translatable("tcgshop.displays.summary", out.size(), PriceService.format(total));
        this.dataGen = dataGen;
        this.level = level;
        this.textGen = textGen;
        this.suffix = currencySuffix;
        built = true;
        builds++;
        return true;
    }

    public List<Row> rows() { return rows; }

    public long totalValue() { return totalValue; }

    public boolean zonesEmpty() { return zonesEmpty; }

    /** "N products · total value" line above the list. */
    public Component summary() { return summary; }

    /** How many times the rows were built (selftest). */
    public int builds() { return builds; }
}
