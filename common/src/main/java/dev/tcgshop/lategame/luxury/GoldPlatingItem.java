package dev.tcgshop.lategame.luxury;

import dev.tcgshop.shop.DecorBlocks;
import dev.tcgshop.shop.ShopZones;
import dev.tcgshop.shop.TcgBlocks;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * 1.3 (C4a item 16) gold plating kit: right-click a cash register inside a shop you own or run (partner) and it
 * becomes gold-plated (DecorBlocks.RegisterBlock.GOLD). It still works as a normal register and adds the luxury
 * decoration points of PeakConfig.luxPoints[6]. Breaking it gives back a plain register (the plating is lost).
 */
public class GoldPlatingItem extends Item {
    public GoldPlatingItem(Properties p) {
        super(p);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        BlockPos pos = ctx.getClickedPos();
        BlockState s = ctx.getLevel().getBlockState(pos);
        if (!s.is(TcgBlocks.CASH_REGISTER) || !s.hasProperty(DecorBlocks.RegisterBlock.GOLD)) return InteractionResult.PASS;
        if (!(ctx.getLevel() instanceof ServerLevel w) || !(ctx.getPlayer() instanceof ServerPlayer sp)) return InteractionResult.SUCCESS;
        if (s.getValue(DecorBlocks.RegisterBlock.GOLD)) {
            sp.displayClientMessage(Component.translatable("tcgshop.lux.plating.already").withStyle(ChatFormatting.YELLOW), true);
            return InteractionResult.CONSUME;
        }
        ShopZones.Zone z = ShopZones.get(w).at(pos);
        if (z == null || !z.canManage(sp.getUUID())) {
            sp.displayClientMessage(Component.translatable("tcgshop.lux.plating.not_shop").withStyle(ChatFormatting.RED), true);
            return InteractionResult.CONSUME;
        }
        w.setBlock(pos, s.setValue(DecorBlocks.RegisterBlock.GOLD, true), Block.UPDATE_ALL);
        if (!sp.isCreative()) ctx.getItemInHand().shrink(1);
        Vec3 c = pos.getCenter();
        w.sendParticles(ParticleTypes.WAX_ON, c.x, c.y, c.z, 18, 0.35, 0.3, 0.35, 0.05);
        w.sendParticles(ParticleTypes.END_ROD, c.x, c.y + 0.3, c.z, 8, 0.3, 0.2, 0.3, 0.01);
        w.playSound(null, pos, SoundEvents.ANVIL_USE, SoundSource.BLOCKS, 0.6f, 1.6f);
        w.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1f, 1.2f);
        sp.displayClientMessage(Component.translatable("tcgshop.lux.plating.done").withStyle(ChatFormatting.GOLD), true);
        return InteractionResult.CONSUME;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tcgshop.lux.plating.tip").withStyle(ChatFormatting.GRAY));
        tip.add(Component.translatable("tcgshop.lux.plating.tip2").withStyle(ChatFormatting.GOLD));
    }
}
