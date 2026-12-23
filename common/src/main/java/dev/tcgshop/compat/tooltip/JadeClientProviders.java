package dev.tcgshop.compat.tooltip;

import dev.tcgshop.compat.client.CompatExtrasClient;
import dev.tcgshop.shop.ShopCoreBlock;
import dev.tcgshop.shop.ShopDisplayBlock;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.PathfinderMob;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.IEntityComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.config.IPluginConfig;

/** 2.1.0: Jade client components (client only; registered from {@link JadePlugin#registerClient}). */
final class JadeClientProviders {
    private JadeClientProviders() {}

    static void register(IWailaClientRegistration reg) {
        reg.registerBlockComponent(Blocks.INSTANCE, ShopCoreBlock.class);
        reg.registerBlockComponent(Blocks.INSTANCE, ShopDisplayBlock.class);
        // 2.1.0: every mod NPC is a PathfinderMob implementing TcgNpc; other mobs get no lines (instanceof check inside)
        reg.registerEntityComponent(Npcs.INSTANCE, PathfinderMob.class);
    }

    enum Blocks implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, BlockAccessor a, IPluginConfig config) {
            for (Component c : CompatExtrasClient.blockLines(a.getPosition(), a.getBlockState(), a.getBlockEntity(), a.getServerData()))
                tooltip.add(c);
        }

        @Override
        public ResourceLocation getUid() { return JadePlugin.BLOCK; }
    }

    enum Npcs implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendTooltip(ITooltip tooltip, EntityAccessor a, IPluginConfig config) {
            for (Component c : CompatExtrasClient.entityLines(a.getEntity(), a.getServerData())) tooltip.add(c);
        }

        @Override
        public ResourceLocation getUid() { return JadePlugin.ENTITY; }
    }
}
