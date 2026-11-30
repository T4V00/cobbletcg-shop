package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 48) Empire app panel of the General manager (server: lategame.staff.GeneralManager). */
public final class ManagerPanel extends StaffPanel {
    @Override protected String sys() { return "gmanager"; }

    @Override
    protected Component info(CompoundTag d) {
        return Component.translatable("tcgshop.gm.info", d.getInt("range"), d.getInt("round"), d.getInt("moves"));
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        CompoundTag d = c.d;
        ItemStack icon = new ItemStack(Items.WRITABLE_BOOK);
        if (!s.getBoolean("hired")) {
            long p = d.getLong("hire");
            y += card(c, y, icon, Component.translatable("tcgshop.gm.title"), 0x553A3F5C,
                    Component.translatable("tcgshop.gm.terms", PanelKit.money(d.getLong("wage")), d.getInt("days"), d.getInt("maxDays"))) + 2;
            return y + pay(c, y, "hire", Component.translatable("tcgshop.gm.hire", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "hire", null) + 4;
        }
        long until = s.getLong("until");
        boolean paid = PeakClientKit.left(c.now, until) != null;
        String idle = s.getString("idle");
        Component status = !paid ? Component.translatable("tcgshop.gm.st.unpaid")
                : idle.isEmpty() ? Component.translatable("tcgshop.gm.st.works")
                : Component.translatable("tcgshop.gm.st." + idle);
        int col = !paid ? PanelKit.BAD : idle.isEmpty() ? PanelKit.GOOD : PanelKit.WARN;
        y += card(c, y, icon, Component.translatable("tcgshop.gm.name", s.getString("name")), paid ? 0xAAFFD34D : 0x553A3F5C,
                Component.translatable("tcgshop.gm.paid", left(c, until), PanelKit.money(d.getLong("wage"))),
                status.copy().withColor(col & 0xFFFFFF),
                Component.translatable("tcgshop.gm.stats", s.getLong("restocked"), s.getLong("repriced"))) + 2;
        long ext = d.getLong("ext");
        y += pay(c, y, "ext", Component.translatable("tcgshop.gm.extend", d.getInt("days"), PanelKit.money(ext)), ext, true, PanelKit.GREEN, s, "extend", null) + 2;
        // price policy
        y += line(c, y, Component.translatable("tcgshop.gm.policy"), PanelKit.GOLD);
        int[] mk = d.getIntArray("markups");
        int n = mk.length + 1, policy = s.getInt("policy");
        int bw = (c.w - 8 - (n - 1) * 2) / Math.max(1, n);
        if (c.visible(y, 15)) for (int i = -1; i < mk.length; i++) {
            int bx = c.x + 4 + (i + 1) * (bw + 2);
            Component label = i < 0 ? Component.translatable("tcgshop.gm.policy.off") : Component.literal(signed(mk[i]));
            int pol = i;
            plain(c, bx, y, bw, label, true, policy == i ? PanelKit.PURPLE : 0xFF3A3F5C, s, "policy", a -> a.putInt("policy", pol));
        }
        y += 18;
        y += line(c, y, policy < 0 ? Component.translatable("tcgshop.gm.policy.off_desc")
                : Component.translatable("tcgshop.gm.policy.desc", signed(policy < mk.length ? mk[policy] : 0)), PanelKit.SOFT);
        boolean fill = s.getBoolean("fill");
        plain(c, c.x + 4, y, c.w - 8, Component.translatable(fill ? "tcgshop.gm.fill_on" : "tcgshop.gm.fill_off"), true, fill ? PanelKit.GREEN : 0xFF3A3F5C,
                s, "fill", a -> a.putBoolean("on", !fill));
        y += 18;
        return y + line(c, y, Component.translatable("tcgshop.gm.fill_desc"), PanelKit.MUTED) + 4;
    }

    private static String signed(int pct) {
        return (pct > 0 ? "+" : pct == 0 ? "±" : "") + pct + "%";
    }
}
