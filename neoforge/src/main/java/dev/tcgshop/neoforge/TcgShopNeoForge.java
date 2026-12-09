package dev.tcgshop.neoforge;

import dev.masterball.api.neoforge.MasterballApiNeoForge;
import dev.tcgshop.TcgShop;
import dev.tcgshop.entity.TcgEntities;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.registries.RegisterEvent;

/**
 * NeoForge entry point. The shared init registers blocks, items and entities with vanilla Registry.register, which
 * NeoForge only allows while its registries are unfrozen (the RegisterEvent window), and it must run after the API's
 * init (MasterballApiNeoForge.afterInit).
 *
 * <p>The init runs from the first RegisterEvent after the attribute one (normally data_component_type), so every
 * mod's attributes are bound; every registry is still unfrozen for the whole window. Since 1.4.1 the entities'
 * AttributeSupplier.Builders are not built in the init but in EntityAttributeCreationEvent (onAttributes).
 */
@Mod(TcgShop.MOD_ID)
public final class TcgShopNeoForge {
    private static final ResourceLocation NEOFORGE_ATTRIBUTE = ResourceLocation.fromNamespaceAndPath("neoforge", "swim_speed");
    private static boolean started;

    public TcgShopNeoForge(IEventBus modBus, ModContainer container) {
        modBus.addListener(RegisterEvent.class, TcgShopNeoForge::onRegister);
        modBus.addListener(EntityAttributeCreationEvent.class, TcgShopNeoForge::onAttributes);
    }

    /**
     * 1.4.1: the entities' attributes are built here, after every registry is filled. Building them in the shared
     * init (a RegisterEvent) crashed packs where another mod adds its own attribute to every mob (Eternal Starlight in
     * All the Mons): that attribute was not bound yet.
     */
    private static void onAttributes(EntityAttributeCreationEvent event) {
        TcgEntities.registerAttributes(new TcgEntities.AttributeSink() {
            @Override
            public <T extends LivingEntity> void accept(EntityType<T> type, AttributeSupplier.Builder builder) {
                event.put(type, builder.build());
            }
        });
    }

    private static void onRegister(RegisterEvent event) {
        // 1.4.1: never inside the attribute RegisterEvent itself. NeoForge's attributes can already be there (its own
        // listener ran first) while other mods' attributes are still unbound, and an exception here would stop the
        // event before those mods register theirs (which then crashed Farming for Blockheads in All the Mons too)
        if (started || event.getRegistryKey().equals(Registries.ATTRIBUTE)
                || !BuiltInRegistries.ATTRIBUTE.containsKey(NEOFORGE_ATTRIBUTE)) return;
        started = true;
        TcgShop.LOGGER.debug("Running the shared init from RegisterEvent {}", event.getRegistryKey().location());
        MasterballApiNeoForge.afterInit(TcgShop::init);
    }
}
