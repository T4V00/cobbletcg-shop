package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 47) Empire app panel of Staff happiness (server: lategame.staff.Happiness). */
public final class HappinessPanel extends StaffPanel {
    private static final ItemStack[] UNI = {new ItemStack(Items.LEATHER_CHESTPLATE), new ItemStack(Items.CHAINMAIL_CHESTPLATE), new ItemStack(Items.GOLDEN_CHESTPLATE)};

    @Override protected String sys() { return "happiness"; }

    @Override
    protected Component info(CompoundTag d) {
        return Component.translatable("tcgshop.happy.info");
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        CompoundTag d = c.d;
        int n = s.getInt("n"), avg = s.getInt("avg");
        int moodCol = avg >= 80 ? PanelKit.GOOD : avg >= 50 ? PanelKit.WARN : PanelKit.BAD;
        y += card(c, y, new ItemStack(Items.CAKE), Component.translatable("tcgshop.happy.summary", n), moodCol | 0xAA000000,
                Component.translatable("tcgshop.happy.morale", avg, s.getInt("low")),
                Component.translatable("tcgshop.happy.effects", pct(s.getDouble("work")), s.getInt("delay"), s.getInt("cut"))) + 4;
        // break room
        boolean room = s.getBoolean("room");
        y += card(c, y, new ItemStack(Items.BREWING_STAND), Component.translatable("tcgshop.happy.room"), room ? 0xAA6BE07B : 0x553A3F5C,
                Component.translatable("tcgshop.happy.room_eff", pct(d.getDouble("roomWork")), d.getInt("roomMorale"), d.getInt("roomDays"), d.getInt("roomCut")),
                room ? Component.translatable("tcgshop.happy.owned").withColor(PanelKit.GOOD & 0xFFFFFF) : Component.empty()) + 2;
        if (!room) {
            long p = d.getLong("roomPrice");
            y += pay(c, y, "room", Component.translatable("tcgshop.happy.build", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "room", null);
        }
        y += 4;
        // uniforms
        long[] up = d.getLongArray("uniPrice");
        int[] uw = d.getIntArray("uniWork"), ud = d.getIntArray("uniDays"), uc = d.getIntArray("uniCut");
        int cur = s.getInt("uni");
        for (int u = 0; u < up.length && u < 3; u++) {
            boolean have = u <= cur;
            Component eff = Component.translatable("tcgshop.happy.uniform_eff", (u < uw.length ? uw[u] : 0) + "%", u < ud.length ? ud[u] : 0, u < uc.length ? uc[u] : 0);
            Component st = u == cur ? Component.translatable("tcgshop.happy.wearing").withColor(PanelKit.GOOD & 0xFFFFFF)
                    : u < cur ? Component.translatable("tcgshop.happy.replaced").withColor(PanelKit.MUTED & 0xFFFFFF) : Component.empty();
            y += card(c, y, UNI[u], Component.translatable("tcgshop.happy.uniform." + u), u == cur ? 0xAAFFD34D : 0x553A3F5C, eff, st) + 2;
            if (!have) {
                long p = up[u];
                int tier = u;
                y += pay(c, y, "uni" + u, Component.translatable(cur >= 0 ? "tcgshop.happy.upgrade" : "tcgshop.happy.buy", PanelKit.money(p)), p, true, PanelKit.ACCENT,
                        s, "uniform", a -> a.putInt("tier", tier));
            }
            y += 2;
        }
        y += 2;
        // bonus
        Component l = PeakClientKit.left(c.now, s.getLong("bonusUntil"));
        y += card(c, y, new ItemStack(Items.EMERALD), Component.translatable("tcgshop.happy.bonus"), l != null ? 0xAA6BE07B : 0x553A3F5C,
                Component.translatable("tcgshop.happy.bonus_eff", PanelKit.money(d.getLong("perStaff")), d.getInt("bonusMorale"), pct(d.getDouble("bonusWork")), d.getInt("bonusDays")),
                l != null ? Component.translatable("tcgshop.happy.bonus_left", l).withColor(PanelKit.GOOD & 0xFFFFFF) : Component.empty()) + 2;
        long bp = s.getLong("bonusPrice");
        if (n > 0) y += pay(c, y, "bonus", Component.translatable("tcgshop.happy.pay_bonus", n, PanelKit.money(bp)), bp, true, PanelKit.GREEN, s, "bonus", null);
        else y += line(c, y, Component.translatable("tcgshop.happy.err.no_staff"), PanelKit.WARN);
        return y + 4;
    }
}
