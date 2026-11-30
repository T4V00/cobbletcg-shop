package dev.tcgshop.lategame.park;

import dev.tcgshop.pricing.PriceService;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C7) item of a park structure (its ticket booth). Tooltip: what it is, its footprint, the ride's numbers and its
 * price (from the server's config as the client last saw it: {@link #clientCfg}, synced with the Park app data, falling
 * back to the local config until then), the upgrades / condition / missing design blocks it carries (custom data
 * "tcgshop_park" written when the structure was taken down) and that it needs the park licence. A placement refused
 * on the server is explained (ParkRules.explain).
 */
public class ParkStructureItem extends BlockItem {
    public static final String DATA = "tcgshop_park";
    /** Client side: the server's tooltip numbers from the last Park sync (ParkNet "cfg"), or null (then the local config). */
    @Nullable public static volatile CompoundTag clientCfg;
    public final ParkKind kind;

    public ParkStructureItem(ParkCoreBlock block, ParkKind kind, Properties settings) {
        super(block, settings);
        this.kind = kind;
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable(getDescriptionId()).withColor(kind.ride() || kind == ParkKind.GATE ? 0xFFE8C25A : 0xFFC9A6FF);
    }

    /** The saved structure state on the item, or an empty tag. */
    public static CompoundTag saved(ItemStack stack) {
        CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
        if (cd == null) return new CompoundTag();
        CompoundTag t = cd.copyTag();
        return t.contains(DATA) ? t.getCompound(DATA) : new CompoundTag();
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag type) {
        tooltip.add(Component.translatable("tcgshop.park.kind." + kind.id + ".tip").withStyle(ChatFormatting.GRAY));
        ParkDesign d = ParkDesign.get(kind);
        if (d != null) tooltip.add(Component.translatable("tcgshop.park.tip.size", d.w, d.d, d.h).withStyle(ChatFormatting.DARK_GRAY));
        CompoundTag cfg = clientCfg;
        ParkConfig c = ParkConfig.INSTANCE;
        if (kind.ride()) {
            int r = kind.rideIndex;
            tooltip.add(Component.translatable("tcgshop.park.tip.ride", num(cfg, "cap", r, c.rideCapacity[r]), num(cfg, "cyc", r, c.rideCycleSeconds[r]),
                    PriceService.format(num(cfg, "tk", r, c.rideTicket[r])), num(cfg, "app", r, c.rideAppeal[r])).withStyle(ChatFormatting.AQUA));
        } else if (kind.stand()) {
            tooltip.add(Component.translatable("tcgshop.park.tip.stand", PriceService.format(num(cfg, "stand", kind.standIndex, c.standPrice[kind.standIndex]))).withStyle(ChatFormatting.AQUA));
        } else if (kind.decor()) { // C7 part 2: rating stars (synced as hundredths) of a decoration / landmark
            long r = num(cfg, "decor", kind.decorIndex, kind.decorIndex < c.decorRating.length ? Math.round(c.decorRating[kind.decorIndex] * 100) : 0);
            tooltip.add(Component.translatable("tcgshop.park.tip.decor", String.format(java.util.Locale.ROOT, "%.2f", r / 100.0)).withStyle(ChatFormatting.AQUA));
            if (kind.landmark >= 0)
                tooltip.add(Component.translatable("tcgshop.park.tip.landmark", Component.translatable("tcgshop.park.theme." + ParkKind.THEMES[kind.landmark])).withStyle(ChatFormatting.LIGHT_PURPLE));
        } else {
            tooltip.add(Component.translatable("tcgshop.park.tip.gate").withStyle(ChatFormatting.AQUA));
        }
        long draw = num(cfg, "draw", kind.ordinal(), Math.round(kind.draw() * 100));
        if (draw > 0) tooltip.add(Component.translatable("tcgshop.park.tip.draw", draw + "%").withStyle(ChatFormatting.GREEN));
        if (kind.theme >= 0 && kind.landmark < 0)
            tooltip.add(Component.translatable("tcgshop.park.tip.theme", Component.translatable("tcgshop.park.theme." + ParkKind.THEMES[kind.theme])).withStyle(ChatFormatting.DARK_AQUA));
        CompoundTag s = saved(stack);
        if (s.contains("lv")) {
            int[] lv = s.getIntArray("lv");
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < lv.length; i++) b.append(i == 0 ? "" : " / ").append(lv[i]);
            tooltip.add(Component.translatable("tcgshop.park.tip.saved", b.toString(), Math.round(s.getDouble("cond"))).withStyle(ChatFormatting.GREEN));
        }
        int miss = s.getInt("miss");
        if (miss > 0) {
            long each = cfg != null && cfg.contains("rebuild") ? cfg.getLong("rebuild") : c.rebuildBlockPrice;
            tooltip.add(Component.translatable("tcgshop.park.tip.missing", miss, PriceService.format(each * miss)).withStyle(ChatFormatting.RED));
        }
        long price = num(cfg, "price", kind.ordinal(), kind.price());
        if (price > 0) tooltip.add(Component.translatable("tcgshop.lux.tip_price", PriceService.format(price)).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.translatable("tcgshop.park.tip.place").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.translatable("tcgshop.park.tip.licence").withStyle(ChatFormatting.DARK_PURPLE));
    }

    /** Entry i of a synced int / long array, or the local fallback. */
    public static long num(@Nullable CompoundTag cfg, String key, int i, long fallback) {
        if (cfg == null) return fallback;
        if (cfg.contains(key, Tag.TAG_LONG_ARRAY)) {
            long[] a = cfg.getLongArray(key);
            return i < a.length ? a[i] : fallback;
        }
        if (cfg.contains(key, Tag.TAG_INT_ARRAY)) {
            int[] a = cfg.getIntArray(key);
            return i < a.length ? a[i] : fallback;
        }
        return fallback;
    }

    @Override
    public InteractionResult place(BlockPlaceContext ctx) {
        InteractionResult r = super.place(ctx);
        if (r == InteractionResult.FAIL && ctx.getPlayer() != null && !ctx.getLevel().isClientSide) {
            BlockPlaceContext pc = updatePlacementContext(ctx);
            if (pc != null) {
                Direction facing = pc.getHorizontalDirection();
                ParkRules.Problem p = ParkRules.placeProblem(pc.getLevel(), pc.getClickedPos(), facing, pc.getPlayer(), kind, pc.getItemInHand());
                if (p != null) ParkRules.explain(pc.getPlayer(), p);
            }
        }
        return r;
    }
}
