package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 49) Empire app panel of the Night shift (server: lategame.staff.NightShift). */
public final class NightShiftPanel extends StaffPanel {
    @Override protected String sys() { return "nightshift"; }

    @Override
    protected Component info(CompoundTag d) {
        return Component.translatable("tcgshop.night.info", pct(d.getDouble("arrivals") - 1), pct(d.getDouble("owls")), d.getInt("owlBrowses"), pct(d.getDouble("owlTip")));
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        CompoundTag d = c.d;
        long cost = s.getLong("cost"), till = s.getLong("till");
        Component breakdown = Component.translatable("tcgshop.night.cost", PanelKit.money(cost), s.getInt("staff"), PanelKit.money(d.getLong("wage")),
                PanelKit.money(d.getLong("lightBase")), s.getInt("size"), s.getInt("size"), PanelKit.money(d.getLong("lightPer")));
        ItemStack icon = new ItemStack(Items.LANTERN);
        if (!s.getBoolean("lic")) {
            y += card(c, y, icon, Component.translatable("tcgshop.night.title"), 0x553A3F5C, breakdown) + 2;
            long p = d.getLong("licence");
            return y + pay(c, y, "lic", Component.translatable("tcgshop.night.buy", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "licence", null) + 4;
        }
        boolean on = s.getBoolean("on"), tonight = s.getBoolean("tonight"), night = s.getBoolean("night");
        Component status = !on ? Component.translatable("tcgshop.night.st.off")
                : tonight ? Component.translatable("tcgshop.night.st.running")
                : night ? Component.translatable("tcgshop.night.st.unpaid")
                : Component.translatable("tcgshop.night.st.waiting");
        int col = !on ? PanelKit.MUTED : tonight ? PanelKit.GOOD : night ? PanelKit.BAD : PanelKit.CYAN;
        Component tillLine = Component.translatable("tcgshop.night.till", PanelKit.money(till)).withColor((till >= cost ? PanelKit.SOFT : PanelKit.WARN) & 0xFFFFFF);
        y += card(c, y, icon, Component.translatable("tcgshop.night.title"), tonight ? 0xAA6BE07B : 0x553A3F5C,
                status.copy().withColor(col & 0xFFFFFF), breakdown, tillLine,
                Component.translatable("tcgshop.night.stats", s.getInt("nights"), PanelKit.money(s.getLong("spent")))) + 2;
        plain(c, c.x + 4, y, c.w - 8, Component.translatable(on ? "tcgshop.night.turn_off" : "tcgshop.night.turn_on"), true, on ? 0xFF3A3F5C : PanelKit.GREEN,
                s, "toggle", a -> a.putBoolean("on", !on));
        return y + 22;
    }
}
