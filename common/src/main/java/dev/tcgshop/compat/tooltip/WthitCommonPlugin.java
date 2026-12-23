package dev.tcgshop.compat.tooltip;

import dev.tcgshop.compat.CompatExtras;
import dev.tcgshop.entity.LcsGuardEntity;
import dev.tcgshop.entity.ShopkeeperEntity;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import mcp.mobius.waila.api.ICommonRegistrar;
import mcp.mobius.waila.api.IDataProvider;
import mcp.mobius.waila.api.IDataWriter;
import mcp.mobius.waila.api.IPluginConfig;
import mcp.mobius.waila.api.IServerAccessor;
import mcp.mobius.waila.api.IWailaCommonPlugin;
import net.minecraft.world.entity.Entity;

/**
 * 2.1.0: WTHIT common plugin (declared in /waila_plugins.json, both loaders). Server data only: the village card shop of a
 * display / keeper / guard and a home display's owner name, as raw NBT ({@link CompatExtras#KEY}). WTHIT only syncs
 * server data for block entities, so the shop core's lines come from the client's synced zones. Compiled against
 * WTHIT 12.10.x (1.21.1).
 */
public class WthitCommonPlugin implements IWailaCommonPlugin {
    @Override
    public void register(ICommonRegistrar reg) {
        reg.blockData(Displays.INSTANCE, ShopDisplayBlockEntity.class);
        reg.entityData(Npcs.INSTANCE, ShopkeeperEntity.class);
        reg.entityData(Npcs.INSTANCE, LcsGuardEntity.class);
    }

    enum Displays implements IDataProvider<ShopDisplayBlockEntity> {
        INSTANCE;

        @Override
        public void appendData(IDataWriter data, IServerAccessor<ShopDisplayBlockEntity> a, IPluginConfig config) {
            ShopDisplayBlockEntity be = a.getTarget();
            if (be != null) CompatExtras.blockData(data.raw(), a.getLevel(), be.getBlockPos(), be);
        }
    }

    enum Npcs implements IDataProvider<Entity> {
        INSTANCE;

        @Override
        public void appendData(IDataWriter data, IServerAccessor<Entity> a, IPluginConfig config) {
            Entity e = a.getTarget();
            if (e != null) CompatExtras.entityData(data.raw(), a.getLevel(), e);
        }
    }
}
