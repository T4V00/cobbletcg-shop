package dev.tcgshop.lategame.cases;

import dev.masterball.api.card.CardCatalog;
import dev.tcgshop.lategame.CollectingConfig;
import dev.tcgshop.shop.TcgBlocks;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/**
 * 1.3 (C3b item 10) a sealed case of 6 (size 0) or 12 (size 1) booster boxes of one set (tcgshop:box_set). Right-click
 * starts the case opening (SealedCases.open). It can be kept, traded or sold like any item. The number of toppers it
 * holds is stored on the item when it is bought (tcgshop:case_toppers, see {@link #toppers}); only a case without that
 * component (e.g. one from the creative tab or a command) falls back to the config's caseToppers.
 */
public class SealedCaseItem extends Item {
    public final int size;

    public SealedCaseItem(int size, Properties settings) {
        super(settings);
        this.size = size;
    }

    public int boxes() {
        return SealedCases.BOXES[size];
    }

    public static String set(ItemStack st) {
        return st.getOrDefault(TcgBlocks.BOX_SET, "mew151");
    }

    static String setName(String set) {
        CardCatalog.SetInfo s = CardCatalog.set(set);
        return s == null ? set : s.name();
    }

    /** Toppers sealed in this case (bought cases carry them; a creative one uses the config). */
    public int toppers(ItemStack st) {
        Integer t = st.get(dev.tcgshop.lategame.cards.CardItems.CASE_TOPPERS);
        return Math.max(0, Math.min(36, t != null ? t : CollectingConfig.INSTANCE.caseToppers[size]));
    }

    @Override
    public Component getName(ItemStack stack) {
        return Component.translatable("item.tcgshop.sealed_case.named", boxes(), setName(set(stack))).withStyle(ChatFormatting.GOLD);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        int toppers = toppers(stack);
        tip.add(Component.translatable("tcgshop.cases.tip.contents", boxes(), boxes() * dev.tcgshop.shop.BoosterBox.PACKS, toppers).withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tcgshop.cases.tip.open").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level world, Player user, InteractionHand hand) {
        ItemStack st = user.getItemInHand(hand);
        if (!world.isClientSide && user instanceof ServerPlayer sp) SealedCases.open(sp, hand, st, this);
        return InteractionResultHolder.sidedSuccess(st, world.isClientSide);
    }
}
