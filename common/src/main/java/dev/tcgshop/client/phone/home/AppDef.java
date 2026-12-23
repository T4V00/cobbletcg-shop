package dev.tcgshop.client.phone.home;

import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0: one phone app. Label {@code tcgshop.phone.<key>}; {@code color} = the icon / top bar colour; {@code icon} = the
 * item drawn on the icon (EMPTY = the drawn {@code glyph}, see {@link PhoneGlyphs}); {@code minTier} = the phone tier it
 * needs (on top of PhoneTier.appTier); {@code visible} = shown at all (an invisible app keeps its home slot but is not
 * drawn); {@code badge} = the red number on the icon (0 = none). Built-in apps have no panel and no tap (PhoneScreen
 * handles them); every other app MUST set {@code panel} (an in-phone page) or {@code tap} (an action, e.g. a screen).
 */
public record AppDef(String key, int color, Supplier<ItemStack> icon, String glyph, int minTier, BooleanSupplier visible,
                     IntSupplier badge, @Nullable Supplier<PhoneApp> panel, @Nullable Runnable tap) {
    public AppDef {
        Objects.requireNonNull(key, "key");
        icon = icon == null ? () -> ItemStack.EMPTY : icon;
        glyph = glyph == null || glyph.isEmpty() ? "chart" : glyph;
        visible = visible == null ? () -> true : visible;
        badge = badge == null ? () -> 0 : badge;
    }

    public static Builder builder(String key, int color) { return new Builder(key, color); }

    public static final class Builder {
        private final String key;
        private final int color;
        private Supplier<ItemStack> icon = () -> ItemStack.EMPTY;
        private String glyph = "chart";
        private int minTier;
        private BooleanSupplier visible = () -> true;
        private IntSupplier badge = () -> 0;
        private Supplier<PhoneApp> panel;
        private Runnable tap;

        private Builder(String key, int color) {
            this.key = key;
            this.color = color;
        }

        public Builder icon(Supplier<ItemStack> v) { icon = v; return this; }

        public Builder glyph(String v) { glyph = v; return this; }

        public Builder minTier(int v) { minTier = v; return this; }

        public Builder visible(BooleanSupplier v) { visible = v; return this; }

        public Builder badge(IntSupplier v) { badge = v; return this; }

        /** 2.4.0: default home folder ("folder" or "folder/subfolder", see PhoneLayout.TREE; "" = the first page). */
        public Builder folder(String path) { PhoneLayout.defaultFolder(key, path); return this; }

        public Builder panel(Supplier<PhoneApp> v) { panel = v; return this; }

        public Builder tap(Runnable v) { tap = v; return this; }

        public AppDef build() { return new AppDef(key, color, icon, glyph, minTier, visible, badge, panel, tap); }
    }
}
