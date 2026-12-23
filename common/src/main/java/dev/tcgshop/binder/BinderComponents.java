package dev.tcgshop.binder;

import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** 2.0.0: data components of the binder polish (registered on class load, forced by {@link BinderUi#register()}). */
public final class BinderComponents {
    private BinderComponents() {}

    /** 2.0.0: Personal Binder layout (4/9/12) and page names. Absent = {@link PersonalBinderMeta#DEFAULT}. */
    public static final DataComponentType<PersonalBinderMeta> META = Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE,
            ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "personal_binder_meta"),
            DataComponentType.<PersonalBinderMeta>builder().persistent(PersonalBinderMeta.CODEC)
                    .networkSynchronized(PersonalBinderMeta.STREAM_CODEC).build());

    public static void init() {
        // 2.0.0: class load = registration
    }
}
