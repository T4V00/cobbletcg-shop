package dev.tcgshop.compat.tooltip;

import dev.tcgshop.compat.CompatExtras;
import dev.tcgshop.entity.LcsGuardEntity;
import dev.tcgshop.entity.ShopkeeperEntity;
import dev.tcgshop.shop.ShopDisplayBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.EntityAccessor;
import snownee.jade.api.IServerDataProvider;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaCommonRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;

/**
 * 2.1.0: Jade plugin (NeoForge: found by the {@link WailaPlugin} annotation; Fabric: the {@code "jade"} entrypoint in
 * fabric.mod.json). Nothing else references this package, so the mod loads without Jade. Read-only: shop blocks
 * (owner, open/closed), displays / cases (filled slots), mod NPCs (role, shop). Client providers live in
 * {@link JadeClientProviders} so a dedicated server never loads client classes. Compiled against Jade 15.10.x (1.21.1).
 */
@WailaPlugin
public class JadePlugin implements IWailaPlugin {
    static final ResourceLocation BLOCK = ResourceLocation.fromNamespaceAndPath("tcgshop", "shop_block");
    static final ResourceLocation ENTITY = ResourceLocation.fromNamespaceAndPath("tcgshop", "shop_npc");

    @Override
    public void register(IWailaCommonRegistration reg) {
        reg.registerBlockDataProvider(BlockData.INSTANCE, ShopDisplayBlockEntity.class);
        reg.registerEntityDataProvider(EntityData.INSTANCE, ShopkeeperEntity.class);
        reg.registerEntityDataProvider(EntityData.INSTANCE, LcsGuardEntity.class);
    }

    @Override
    public void registerClient(IWailaClientRegistration reg) {
        JadeClientProviders.register(reg);
    }

    enum BlockData implements IServerDataProvider<BlockAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, BlockAccessor accessor) {
            if (accessor.getLevel() instanceof ServerLevel sl) CompatExtras.blockData(data, sl, accessor.getPosition(), accessor.getBlockEntity());
        }

        @Override
        public ResourceLocation getUid() { return BLOCK; }
    }

    enum EntityData implements IServerDataProvider<EntityAccessor> {
        INSTANCE;

        @Override
        public void appendServerData(CompoundTag data, EntityAccessor accessor) {
            if (accessor.getLevel() instanceof ServerLevel sl) CompatExtras.entityData(data, sl, accessor.getEntity());
        }

        @Override
        public ResourceLocation getUid() { return ENTITY; }
    }
}
