package dev.tcgshop.lategame.park.client;

import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C7) the theme park's card in the Empire app once the licence is bought: a short summary (ThemePark.writeSync)
 * and a pointer to the Park app on the home screen, where the park is managed.
 */
public class ParkEmpirePanel implements EmpirePanel {
    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, CompoundTag data, UpgradesPanel.Sink sink) {
        int ly = y + 2;
        if (!data.getBoolean("zone")) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.park.empire.no_zone"), x + 2, ly, w - 4, PanelKit.SOFT, y + h);
            return;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.empire.rating"), String.format(Locale.ROOT, "%.1f / 5", data.getDouble("rating")), x + 2, ly, w - 4, PanelKit.GOLD);
        ly += 12;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.till"), PanelKit.money(data.getLong("till")), x + 2, ly, w - 4, PanelKit.TEXT);
        ly += 12;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.visitors_today"), String.valueOf(data.getLong("dV")), x + 2, ly, w - 4, PanelKit.TEXT);
        ly += 12;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.empire.income"), PanelKit.money(data.getLong("dI")), x + 2, ly, w - 4, PanelKit.GOOD);
        ly += 12;
        PanelKit.kv(ctx, Component.translatable("tcgshop.park.empire.structures"), String.valueOf(data.getInt("structs")), x + 2, ly, w - 4, PanelKit.TEXT);
        ly += 16;
        PanelKit.wrap(ctx, Component.translatable("tcgshop.park.empire.open_app"), x + 2, ly, w - 4, PanelKit.SOFT, y + h);
    }
}
