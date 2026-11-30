package dev.tcgshop.lategame.travel.client;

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
 * 1.3 (C6 item 24) Empire app panel of the fast travel network (server: lategame.travel.FastTravel): how it works, the
 * network level and its upgrade, the cooldown / boarding state, the Shuttle stop shop and every destination (your shops,
 * the mansion, the island) with the price of the trip from where you are.
 */
public final class TravelPanel implements EmpirePanel {
    private static final String SYS = "travel";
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
        long wallet = d.getLong("wallet");
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.travel.info", d.getLong("disc") + "%"), x, yy, w);
        int lvl = d.getInt("lvl");
        long[] lp = d.getLongArray("lvlPrice"), lm = d.getLongArray("lvlMult");
        int[] cool = d.getIntArray("cool"), board = d.getIntArray("board");
        PanelKit.card(ctx, x, yy, w, lvl < 2 ? 46 : 28, PanelKit.CYAN);
        ctx.renderItem(new ItemStack(lvl == 0 ? Items.MINECART : lvl == 1 ? Items.ELYTRA : Items.FIREWORK_ROCKET), x + 4, yy + 5);
        ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.travel.level." + lvl).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
        PanelKit.small(ctx, Component.translatable("tcgshop.travel.level_row", lm.length > lvl ? lm[lvl] + "%" : "?", cool.length > lvl ? cool[lvl] : 0,
                board.length > lvl ? board[lvl] : 0), x + 24, yy + 15, w - 28, PanelKit.SOFT);
        if (lvl < 2 && lp.length > lvl + 1) {
            long price = lp[lvl + 1];
            PanelKit.payButton(ctx, sink, arm, "up", x + 4, yy + 27, w - 8, 15, Component.translatable("tcgshop.travel.upgrade",
                    Component.translatable("tcgshop.travel.level." + (lvl + 1)), PanelKit.money(price)), price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom,
                    () -> PanelKit.act(SYS, "upgrade", a -> a.putLong("seen", price)));
        }
        yy += (lvl < 2 ? 46 : 28) + 4;
        long now = PeakClientKit.now(d), next = d.getLong("next");
        if (d.getBoolean("boarding")) {
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.travel.boarding_now"), x, yy, w, PanelKit.GOOD);
            PanelKit.button(ctx, sink, x + 2, yy, w - 4, 14, Component.translatable("tcgshop.travel.cancel"), mx, my, true, 0xFF8A3A3A, top, bottom,
                    () -> PanelKit.act(SYS, "cancel", null));
            yy += 18;
        } else if (next > now) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.travel.cooldown", (next - now + 19) / 20), x, yy, w, PanelKit.WARN);
        long sp = d.getLong("stopPrice");
        PanelKit.payButton(ctx, sink, arm, "stop", x + 2, yy, w - 4, 14, Component.translatable("tcgshop.travel.buy_stop", PanelKit.money(sp)), sp, mx, my, wallet >= sp,
                0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "stop", a -> a.putLong("seen", sp)));
        yy += 18;
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.travel.dests"), x, yy, w);
        ListTag l = d.getList("dests", Tag.TAG_COMPOUND);
        if (l.isEmpty()) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.travel.no_dests"), x, yy, w, PanelKit.WARN);
        boolean ready = next <= now && !d.getBoolean("boarding");
        for (int i = 0; i < l.size(); i++) {
            CompoundTag t = l.getCompound(i);
            if (yy + 40 >= top && yy <= bottom) {
                String kind = t.getString("kind");
                PanelKit.card(ctx, x, yy, w, 36, kind.equals("shop") ? PanelKit.PURPLE : PanelKit.GOLD);
                Component name = kind.equals("shop") ? PeakClientKit.label(t) : Component.translatable("tcgshop.travel.dest." + kind, t.getInt("x"), t.getInt("z"));
                ctx.drawString(PanelKit.font(), Ui.ellipsis(name.getString(), w - 10), x + 6, yy + 4, PanelKit.TEXT, false);
                if (kind.equals("shop"))
                    PanelKit.small(ctx, Component.translatable(t.getBoolean("stop") ? "tcgshop.travel.has_stop" : "tcgshop.travel.no_stop"), x + 6, yy + 14, w - 12, PanelKit.SOFT);
                long price = t.getLong("price");
                Component label = price <= 0 ? Component.translatable("tcgshop.travel.go_free") : Component.translatable("tcgshop.travel.go", PanelKit.money(price));
                Runnable go = () -> PanelKit.act(SYS, "go", a -> {
                    a.putString("kind", kind);
                    if (t.hasUUID("id")) a.putUUID("zone", t.getUUID("id"));
                    a.putLong("seen", price);
                });
                if (price <= 0) PanelKit.button(ctx, sink, x + w / 2, yy + 19, w / 2 - 4, 14, label, mx, my, ready, PanelKit.GREEN, top, bottom, go);
                else PanelKit.payButton(ctx, sink, arm, "go" + i, x + w / 2, yy + 19, w / 2 - 4, 14, label, price, mx, my, ready && wallet >= price, PanelKit.GREEN, top, bottom, go);
            }
            yy += 40;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.travel.trips"), d.getInt("trips") + " · " + PanelKit.money(d.getLong("spent")), x + 2, yy, w - 4, PanelKit.SOFT);
        yy += 14;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
