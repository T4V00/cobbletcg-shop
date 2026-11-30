package dev.tcgshop.shop;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/**
 * 1.2 (C3): the big storefront shutters (3x4, 3x5, 5x5 and 5x6, width x height). Everything (iron-door rules, one
 * multiblock, space checks, shop door detection, the roll animation) comes from {@link WideDoorBlock}; this class only
 * addresses the cells with two integer properties instead of the triple door's left/center/right + lower/upper:
 * {@code col} 0..width-1 (left to right, the center column is width/2) and {@code row} 0..height-1 from the floor.
 * HALF is kept in step (row 0 = LOWER, the rest UPPER) so vanilla door code and the shop's door scan see one door.
 * The main part is the bottom center cell. Models and textures: tools/gen_clean_assets.py (doors).
 */
public class BigDoorBlock extends WideDoorBlock {
    public static final MapCodec<BigDoorBlock> CODEC = RecordCodecBuilder.mapCodec(i -> i.group(propertiesCodec(),
            Codec.INT.fieldOf("width").forGetter(BigDoorBlock::width), Codec.INT.fieldOf("height").forGetter(BigDoorBlock::height))
            .apply(i, BigDoorBlock::new));

    private static final Map<Integer, IntegerProperty> COLS = new HashMap<>(), ROWS = new HashMap<>();
    /** The size being built: createBlockStateDefinition runs inside the Block constructor, before any field is set. */
    private static final ThreadLocal<int[]> BUILDING = new ThreadLocal<>();

    public BigDoorBlock(Properties settings, int width, int height) {
        super(stash(settings, width, height), width, height);
        BUILDING.remove();
    }

    private static Properties stash(Properties settings, int width, int height) {
        if (width < 3 || width % 2 == 0 || height < 2) throw new IllegalArgumentException("bad door size " + width + "x" + height);
        BUILDING.set(new int[]{width, height});
        return settings;
    }

    public static synchronized IntegerProperty colProperty(int width) {
        return COLS.computeIfAbsent(width, w -> IntegerProperty.create("col", 0, w - 1));
    }

    public static synchronized IntegerProperty rowProperty(int height) {
        return ROWS.computeIfAbsent(height, h -> IntegerProperty.create("row", 0, h - 1));
    }

    @Override
    public MapCodec<? extends DoorBlock> codec() { return CODEC; }

    @Override
    protected void addCellProperties(StateDefinition.Builder<Block, BlockState> builder) {
        int[] size = BUILDING.get();
        builder.add(colProperty(size[0]), rowProperty(size[1]));
    }

    @Override
    public int offsetOf(BlockState s) { return s.getValue(colProperty(width())) - halfWidth(); }

    @Override
    public int rowOf(BlockState s) { return s.getValue(rowProperty(height())); }

    @Override
    public BlockState withCell(BlockState base, int offset, int row) {
        return base.setValue(colProperty(width()), offset + halfWidth()).setValue(rowProperty(height()), row)
                .setValue(HALF, row == 0 ? DoubleBlockHalf.LOWER : DoubleBlockHalf.UPPER);
    }
}
