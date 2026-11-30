package dev.tcgshop.lategame.staff.client;

import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** 1.3 (C4b item 46) Empire app panel of the Staff academy (server: lategame.staff.Academy): one card per employee. */
public final class AcademyPanel extends StaffPanel {
    private static final int LEVELS = 5;

    @Override protected String sys() { return "academy"; }

    @Override
    protected Component info(CompoundTag d) {
        return Component.translatable("tcgshop.academy.info", pct(d.getDouble("per")), d.getInt("seats"));
    }

    private static ItemStack icon(String role) {
        return new ItemStack(switch (role) {
            case "guard" -> Items.IRON_SWORD;
            case "janitor" -> Items.BRUSH;
            case "expert" -> Items.SPYGLASS;
            default -> Items.GOLD_INGOT;
        });
    }

    @Override
    protected int body(Ctx c, CompoundTag s, int y) {
        ListTag staff = s.getList("staff", Tag.TAG_COMPOUND);
        int busy = s.getInt("busy"), seats = c.d.getInt("seats");
        y += line(c, y, Component.translatable("tcgshop.academy.seats", busy, seats), busy >= seats ? PanelKit.WARN : PanelKit.MUTED);
        if (staff.isEmpty()) return y + line(c, y, Component.translatable("tcgshop.academy.no_staff"), PanelKit.WARN);
        long[] price = c.d.getLongArray("price");
        int[] days = c.d.getIntArray("days");
        double per = c.d.getDouble("per"), detPer = c.d.getDouble("detPer");
        int sightPer = c.d.getInt("sightPer");
        for (int i = 0; i < staff.size(); i++) {
            CompoundTag t = staff.getCompound(i);
            String role = t.getString("role");
            int lv = t.getInt("lv");
            boolean expert = role.equals("expert");
            Component eff = lv <= 0 ? Component.translatable("tcgshop.academy.eff.none")
                    : expert ? Component.translatable("tcgshop.academy.eff.expert", pct(lv * detPer), lv * sightPer)
                    : Component.translatable("tcgshop.academy.eff.work", pct(lv * per));
            Component status;
            int col;
            boolean studying = t.contains("end");
            if (studying) {
                Component l = PeakClientKit.left(c.now, t.getLong("end"));
                status = Component.translatable("tcgshop.academy.course", t.getInt("to"), l == null ? Component.translatable("tcgshop.academy.soon") : l);
                col = PanelKit.CYAN;
            } else if (lv >= LEVELS) {
                status = Component.translatable("tcgshop.academy.top");
                col = PanelKit.GOOD;
            } else {
                status = Component.translatable("tcgshop.academy.can");
                col = PanelKit.MUTED;
            }
            Component title = Component.translatable("tcgshop.academy.row", t.getString("name"), Component.translatable("tcgshop.academy.role." + role), lv, LEVELS);
            int h = card(c, y, icon(role), title, lv >= LEVELS ? 0xAAFFD34D : 0x553A3F5C, eff, status.copy().withColor(col & 0xFFFFFF));
            y += h + 2;
            if (!studying && lv < LEVELS && lv < price.length) {
                long p = price[lv];
                int dd = lv < days.length ? days[lv] : 1;
                String key = t.getString("key");
                y += pay(c, y, "train" + key, Component.translatable("tcgshop.academy.train", lv + 1, dd, PanelKit.money(p)), p, busy < seats,
                        PanelKit.ACCENT, s, "train", a -> a.putString("key", key));
            }
            y += 4;
        }
        return y + line(c, y, Component.translatable("tcgshop.academy.spent", PanelKit.money(s.getLong("spent"))), PanelKit.MUTED);
    }
}
