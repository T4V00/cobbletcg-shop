package dev.tcgshop.lategame.empire.client;

import dev.tcgshop.client.phone.UpgradesPanel;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;

/**
 * 1.3 client screen of one late-game system inside the Empire app (registered with {@link EmpireClient#registerPanel}).
 * It draws inside the area the hub gives it (below the system's title row) and adds its click areas to the sink. data =
 * what its EmpireSystem.writeSync sent; actions go back with {@link EmpireClient#act}.
 */
public interface EmpirePanel {
    /** The player opened the panel (data may be empty until the next sync arrives). */
    default void onEnter(CompoundTag data) {}

    void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY, CompoundTag data, UpgradesPanel.Sink sink);

    /** Mouse wheel over the phone while the panel is open. */
    default void scroll(double v) {}
}
