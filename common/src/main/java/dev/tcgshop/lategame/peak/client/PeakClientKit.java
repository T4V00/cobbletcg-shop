package dev.tcgshop.lategame.peak.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 1.3 (C4a) client helpers of the "shop at its peak" panels: the shop picker (the systems that are bought per shop
 * list the player's shops as "shops", see ShopPeak.writeShops), time left of prepaid periods and the info block.
 */
public final class PeakClientKit {
    private PeakClientKit() {}

    /** Game time now (the client level's, which follows the server's overworld clock; the sync's as a fallback). */
    public static long now(CompoundTag d) {
        var lvl = Minecraft.getInstance().level;
        return lvl != null ? lvl.getGameTime() : d.getLong("now");
    }

    /** "3d 4h" left until that game time, or null when it is over. */
    @Nullable
    public static Component left(long now, long until) {
        if (until <= now) return null;
        long t = until - now;
        long days = t / 24000, hours = (t % 24000) / 1000;
        return days > 0 ? Component.translatable("tcgshop.peak.left_dh", days, hours) : Component.translatable("tcgshop.peak.left_h", Math.max(1, hours));
    }

    /** Wrapped info text; returns its height plus a gap. */
    public static int info(GuiGraphics ctx, Component c, int x, int y, int w) {
        PanelKit.wrap(ctx, c, x + 2, y, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        return PanelKit.wrapHeight(c, w - 4) + 4;
    }

    /** Remembers the chosen shop of one panel. */
    public static final class ShopPicker {
        @Nullable private UUID sel;

        /**
         * Draws "< Iron shop (x, z) >" (height 16) and returns the chosen shop's tag, or null when the player owns none
         * (then a hint is drawn instead).
         */
        @Nullable
        public CompoundTag render(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, int x, int y, int w, int mx, int my, int top, int bottom) {
            ListTag shops = d.getList("shops", Tag.TAG_COMPOUND);
            if (shops.isEmpty()) {
                PanelKit.wrap(ctx, Component.translatable("tcgshop.peak.no_shops"), x + 2, y + 3, w - 4, PanelKit.WARN, Integer.MAX_VALUE);
                return null;
            }
            int idx = 0;
            for (int i = 0; i < shops.size(); i++) if (sel != null && shops.getCompound(i).hasUUID("id") && sel.equals(shops.getCompound(i).getUUID("id"))) idx = i;
            CompoundTag s = shops.getCompound(idx);
            if (s.hasUUID("id")) sel = s.getUUID("id");
            int n = shops.size();
            int prev = (idx - 1 + n) % n, next = (idx + 1) % n;
            PanelKit.button(ctx, sink, x, y, 16, 16, Component.literal("<"), mx, my, n > 1, 0xFF3A3F5C, top, bottom, () -> pick(shops, prev));
            PanelKit.button(ctx, sink, x + w - 16, y, 16, 16, Component.literal(">"), mx, my, n > 1, 0xFF3A3F5C, top, bottom, () -> pick(shops, next));
            PanelKit.card(ctx, x + 18, y, w - 36, 16, PanelKit.PURPLE);
            Component label = label(s).copy().append(n > 1 ? " · " + (idx + 1) + "/" + n : "");
            Ui.text(ctx, Component.literal(Ui.ellipsis(label.getString(), w - 44)), x + 18, y + 4, w - 36, 10, PanelKit.TEXT, false);
            return s;
        }

        private void pick(ListTag shops, int i) {
            CompoundTag s = shops.getCompound(i);
            if (s.hasUUID("id")) sel = s.getUUID("id");
        }
    }

    /** "Iron shop (120, -40)" (+ the dimension when it is not the overworld). */
    public static Component label(CompoundTag s) {
        Component tier = Component.translatable("tcgshop.shop.tier." + s.getString("tier"));
        String dim = s.getString("dim");
        return dim.isEmpty() || dim.equals("overworld") ? Component.translatable("tcgshop.peak.shop", tier, s.getInt("x"), s.getInt("z"))
                : Component.translatable("tcgshop.peak.shop_dim", tier, s.getInt("x"), s.getInt("z"), dim);
    }

    public static String pct(long hundredths) {
        return hundredths + "%";
    }

    /** "x1.5" for 150. */
    public static String mult(long hundredths) {
        return "x" + (hundredths % 100 == 0 ? String.valueOf(hundredths / 100) : String.valueOf(hundredths / 100.0));
    }
}
