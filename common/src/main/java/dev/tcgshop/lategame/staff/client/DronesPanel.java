package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 50) Empire app panel of Delivery drones (server: lategame.staff.Drones). */
public final class DronesPanel extends StaffPanel {
    @Override protected String sys() { return "drones"; }

    @Override
    protected Component info(CompoundTag d) {
        return Component.translatable("tcgshop.drones.info", d.getInt("every"), pct(d.getDouble("chance")), pct(d.getDouble("perRange")),
                d.getDouble("markup") + "x", pct(d.getDouble("feePct")), pct(d.getDouble("feeMax")));
    }

    private static String speed(int[] s10, int lv) {
        int v = lv < s10.length ? s10[lv] : 0;
        return v % 10 == 0 ? String.valueOf(v / 10) : String.valueOf(v / 10.0);
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        CompoundTag d = c.d;
        ItemStack icon = new ItemStack(Items.PHANTOM_MEMBRANE);
        if (!s.getBoolean("hub")) {
            long p = d.getLong("hubPrice");
            y += card(c, y, icon, Component.translatable("tcgshop.drones.hub"), 0x553A3F5C, Component.translatable("tcgshop.drones.hub_desc")) + 2;
            return y + pay(c, y, "hub", Component.translatable("tcgshop.drones.buy_hub", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "hub", null) + 4;
        }
        int[] ranges = d.getIntArray("ranges"), s10 = d.getIntArray("speeds10");
        long[] rp = d.getLongArray("rangePrice"), sp = d.getLongArray("speedPrice");
        int drones = s.getInt("drones"), busy = s.getInt("busy"), rl = s.getInt("rl"), sl = s.getInt("sl"), max = d.getInt("max");
        boolean on = s.getBoolean("on");
        y += card(c, y, icon, Component.translatable("tcgshop.drones.hub"), on ? 0xAA4EE2EC : 0x553A3F5C,
                Component.translatable("tcgshop.drones.fleet", drones, max, busy),
                Component.translatable("tcgshop.drones.specs", rl < ranges.length ? ranges[rl] : 0, rl, speed(s10, sl), sl),
                Component.translatable("tcgshop.drones.stats", s.getLong("delivered"), PanelKit.money(s.getLong("earned"))),
                Component.translatable(on ? "tcgshop.drones.st.on" : "tcgshop.drones.st.off").withColor((on ? PanelKit.GOOD : PanelKit.MUTED) & 0xFFFFFF)) + 2;
        if (drones < max) {
            long p = d.getLong("dronePrice");
            y += pay(c, y, "drone", Component.translatable("tcgshop.drones.buy_drone", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "drone", null);
        }
        if (rl < 4 && rl < rp.length) {
            long p = rp[rl];
            y += pay(c, y, "range", Component.translatable("tcgshop.drones.up_range", rl + 1, rl + 1 < ranges.length ? ranges[rl + 1] : 0, PanelKit.money(p)), p, true,
                    PanelKit.ACCENT, s, "range", null);
        }
        if (sl < 4 && sl < sp.length) {
            long p = sp[sl];
            y += pay(c, y, "speed", Component.translatable("tcgshop.drones.up_speed", sl + 1, speed(s10, sl + 1), PanelKit.money(p)), p, true,
                    PanelKit.ACCENT, s, "speed", null);
        }
        plain(c, c.x + 4, y, c.w - 8, Component.translatable(on ? "tcgshop.drones.turn_off" : "tcgshop.drones.turn_on"), true, on ? 0xFF3A3F5C : PanelKit.GREEN,
                s, "toggle", a -> a.putBoolean("on", !on));
        y += 20;
        ListTag fl = s.getList("flights", Tag.TAG_COMPOUND);
        if (fl.isEmpty()) return y + line(c, y, Component.translatable("tcgshop.drones.none_flying"), PanelKit.MUTED) + 4;
        y += line(c, y, Component.translatable("tcgshop.drones.flying"), PanelKit.GOLD);
        for (int i = 0; i < fl.size(); i++) {
            CompoundTag f = fl.getCompound(i);
            long eta = f.getLong("eta");
            Component time = eta >= 24000 ? Component.translatable("tcgshop.peak.left_dh", eta / 24000, (eta % 24000) / 1000)
                    : Component.translatable("tcgshop.drones.secs", Math.max(1, eta / 20));
            y += line(c, y, Component.translatable(f.getBoolean("paid") ? "tcgshop.drones.flight_back" : "tcgshop.drones.flight_out", f.getString("item"),
                    f.getInt("dist"), PanelKit.money(f.getLong("price") + f.getLong("fee")), time), PanelKit.SOFT);
        }
        return y + 4;
    }
}
