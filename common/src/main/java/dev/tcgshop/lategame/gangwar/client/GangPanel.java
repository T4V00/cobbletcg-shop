package dev.tcgshop.lategame.gangwar.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C5 item 64) Empire app panel of gang wars (server: lategame.gangwar.GangWars): the gang's strength, stash and
 * effect on your thief arrivals, the three security companies (raids, chance against the gang now, what a raid
 * recovers, days hired) and the latest raids.
 */
public final class GangPanel implements EmpirePanel {
    private static final String SYS = "gangwar";
    private static final ItemStack[] ICONS = {new ItemStack(Items.IRON_SWORD), new ItemStack(Items.SHIELD), new ItemStack(Items.NETHERITE_CHESTPLATE)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long now = PeakClientKit.now(d), wallet = d.getLong("wallet");
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.gang.info"), x, yy, w, PanelKit.SOFT);
        int str = d.getInt("str");
        yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.gang.strength"), str + " / 100", str / 100f, x, yy, w, str >= 60 ? PanelKit.BAD : PanelKit.WARN);
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.stash"), PanelKit.money(d.getLong("stash")), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.thieves"), CompeteClientKit.mult(d.getInt("thieves")), x + 2, yy, w - 4,
                d.getInt("thieves") > 100 ? PanelKit.BAD : PanelKit.GOOD);
        yy += 12;
        Component broken = PeakClientKit.left(now, d.getLong("brokenUntil"));
        if (broken != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.gang.broken", broken), x, yy, w, PanelKit.GOOD);
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.gang.companies"), x, yy + 2, w);
        long[] price = d.getLongArray("price"), hired = d.getLongArray("hired"), chance = d.getLongArray("chance"), rec = d.getLongArray("recover"),
                bounty = d.getLongArray("bounty");
        int[] raids = d.getIntArray("raids"), hit = d.getIntArray("hit");
        int best = -1;
        for (int i = 2; i >= 0; i--) if (i < hired.length && hired[i] > now) { best = i; break; }
        for (int i = 0; i < 3 && i < price.length; i++) {
            if (yy + 56 >= top && yy <= bottom) {
                Component left = i < hired.length ? PeakClientKit.left(now, hired[i]) : null;
                PanelKit.card(ctx, x, yy, w, 54, i == best ? 0xAA6BE07B : left != null ? 0x886BA0E0 : 0x553A3F5C);
                ctx.renderItem(ICONS[i], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.gang.co." + i).getString(), w - 80), x + 24, yy + 4, PanelKit.GOLD, false);
                String st = left == null ? Component.translatable("tcgshop.rivalry.off").getString() : left.getString();
                ctx.drawString(PanelKit.font(), st, x + w - 6 - PanelKit.font().width(st), yy + 4, left != null ? PanelKit.GOOD : PanelKit.MUTED, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.gang.row", i < raids.length ? raids[i] : 0, i < chance.length ? chance[i] : 0, i < hit.length ? hit[i] : 0),
                        x + 24, yy + 14, w - 28, PanelKit.TEXT);
                PanelKit.small(ctx, Component.translatable("tcgshop.gang.row2", i < rec.length ? rec[i] : 0, PanelKit.money(i < bounty.length ? bounty[i] : 0)), x + 24, yy + 23,
                        w - 28, PanelKit.SOFT);
                long p = price[i];
                int idx = i;
                PanelKit.payButton(ctx, sink, arm, "hire" + i, x + 4, yy + 35, w - 8, 15, Component.translatable("tcgshop.gang.hire", d.getInt("blockDays"), PanelKit.money(p)), p,
                        mx, my, wallet >= p, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "hire", a -> { a.putInt("i", idx); a.putLong("seen", p); }));
            }
            yy += 58;
        }
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.gang.best_note", PanelKit.money(d.getLong("boss"))), x, yy, w, PanelKit.MUTED);
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.gang.stats"), x, yy + 2, w);
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.raids_won"), d.getInt("raidsWon") + " / " + d.getInt("raidsDone"), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.recovered"), PanelKit.money(d.getLong("recovered")), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.dismantled_n"), String.valueOf(d.getInt("dismantled")), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.gang.caught"), String.valueOf(d.getInt("caught")), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 13;
        ListTag log = d.getList("log", Tag.TAG_COMPOUND);
        for (int i = 0; i < log.size(); i++) {
            CompoundTag e = log.getCompound(i);
            String k = e.getString("k");
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.gang.log." + k, e.getLong("day"), PanelKit.money(e.getLong("a"))), x, yy, w,
                    k.equals("raid_fail") ? PanelKit.MUTED : PanelKit.GOOD);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
