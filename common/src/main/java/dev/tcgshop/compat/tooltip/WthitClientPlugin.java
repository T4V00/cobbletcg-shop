package dev.tcgshop.compat.tooltip;

import dev.tcgshop.compat.client.CompatExtrasClient;
import dev.tcgshop.shop.ShopCoreBlock;
import dev.tcgshop.shop.ShopDisplayBlock;
import mcp.mobius.waila.api.IBlockAccessor;
import mcp.mobius.waila.api.IBlockComponentProvider;
import mcp.mobius.waila.api.IClientRegistrar;
import mcp.mobius.waila.api.IEntityAccessor;
import mcp.mobius.waila.api.IEntityComponentProvider;
import mcp.mobius.waila.api.IPluginConfig;
import mcp.mobius.waila.api.ITooltip;
import mcp.mobius.waila.api.IWailaClientPlugin;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.PathfinderMob;

/** 2.1.0: WTHIT client plugin (declared in /waila_plugins.json): the same lines as the Jade plugin, in the tooltip body. */
public class WthitClientPlugin implements IWailaClientPlugin {
    @Override
    public void register(IClientRegistrar reg) {
        reg.body(Blocks.INSTANCE, ShopCoreBlock.class);
        reg.body(Blocks.INSTANCE, ShopDisplayBlock.class);
        // 2.1.0: every mod NPC is a PathfinderMob implementing TcgNpc; other mobs get no lines (instanceof check inside)
        reg.body(Npcs.INSTANCE, PathfinderMob.class);
    }

    enum Blocks implements IBlockComponentProvider {
        INSTANCE;

        @Override
        public void appendBody(ITooltip tooltip, IBlockAccessor a, IPluginConfig config) {
            for (Component c : CompatExtrasClient.blockLines(a.getPosition(), a.getBlockState(), a.getBlockEntity(), a.getData().raw()))
                tooltip.addLine(c);
        }
    }

    enum Npcs implements IEntityComponentProvider {
        INSTANCE;

        @Override
        public void appendBody(ITooltip tooltip, IEntityAccessor a, IPluginConfig config) {
            for (Component c : CompatExtrasClient.entityLines(a.getEntity(), a.getData().raw())) tooltip.addLine(c);
        }
    }
}
