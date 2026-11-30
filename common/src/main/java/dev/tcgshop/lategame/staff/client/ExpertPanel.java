package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 54) Empire app panel of the Card expert (server: lategame.staff.CardExpert). */
public final class ExpertPanel extends StaffPanel {
    @Override protected String sys() { return "cardexpert"; }

    @Override
    protected Component info(CompoundTag d) {
        Component fakes = d.getBoolean("fakesOn") ? Component.translatable("tcgshop.expert.fakes_on", d.getInt("fakeChance") + "%", PanelKit.money(d.getLong("fakeMin")))
                : Component.translatable("tcgshop.expert.fakes_off");
        return Component.translatable("tcgshop.expert.info", d.getInt("det0") + "%", d.getInt("sight0"), fakes);
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        CompoundTag d = c.d;
        ItemStack icon = new ItemStack(Items.SPYGLASS);
        int fakes = s.getInt("fakes");
        y += line(c, y, Component.translatable("tcgshop.expert.losses", fakes, PanelKit.money(s.getLong("loss"))), fakes > 0 ? PanelKit.BAD : PanelKit.MUTED);
        if (!s.getBoolean("hired")) {
            long p = d.getLong("hire");
            y += card(c, y, icon, Component.translatable("tcgshop.expert.title"), 0x553A3F5C,
                    Component.translatable("tcgshop.expert.terms", PanelKit.money(d.getLong("wage")), d.getInt("days"), d.getInt("maxDays"))) + 2;
            return y + pay(c, y, "hire", Component.translatable("tcgshop.expert.hire", PanelKit.money(p)), p, true, PanelKit.ACCENT, s, "hire", null) + 4;
        }
        long until = s.getLong("until");
        boolean paid = PeakClientKit.left(c.now, until) != null;
        y += card(c, y, icon, Component.translatable("tcgshop.expert.name", s.getString("name"), s.getInt("lv")), paid ? 0xAAFFD34D : 0x553A3F5C,
                Component.translatable("tcgshop.expert.paid", left(c, until), PanelKit.money(d.getLong("wage"))),
                Component.translatable(paid ? "tcgshop.expert.st.works" : "tcgshop.expert.st.unpaid").withColor((paid ? PanelKit.GOOD : PanelKit.BAD) & 0xFFFFFF),
                Component.translatable("tcgshop.expert.skill", s.getInt("det") + "%", s.getInt("sight")),
                Component.translatable("tcgshop.expert.stats", s.getInt("caught"), PanelKit.money(s.getLong("saved")))) + 2;
        long ext = d.getLong("ext");
        y += pay(c, y, "ext", Component.translatable("tcgshop.expert.extend", d.getInt("days"), PanelKit.money(ext)), ext, true, PanelKit.GREEN, s, "extend", null);
        return y + line(c, y, Component.translatable("tcgshop.expert.train_hint"), PanelKit.MUTED) + 4;
    }
}
