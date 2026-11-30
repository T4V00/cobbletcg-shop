package dev.tcgshop.lategame.vending.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.Locale;
import java.util.UUID;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 3) Empire app panel of the village vending machines (server: lategame.vending.VendingMachines): buy a
 * machine (the item), collect every machine's earnings, and per machine its place, stock, earnings, markup (- / +) and
 * the capacity / security / looks upgrades. An unplaced machine whose item was lost can be recalled.
 */
public final class VendingPanel implements EmpirePanel {
    private static final String SYS = "vending";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ListTag list = d.getList("list", Tag.TAG_COMPOUND);
        long wallet = d.getLong("wallet"), earn = d.getLong("earn"), price = d.getLong("price");
        int max = d.getInt("max");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.vending.summary", list.size(), max), x + 2, y + 4, PanelKit.TEXT, false);
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.vending.collect_all", PanelKit.money(earn)), mx, my, earn > 0,
                PanelKit.GREEN, y, y + 15, () -> PanelKit.act(SYS, "collect", null));
        PanelKit.payButton(ctx, sink, arm, "buy", x, y + 18, w, 15, Component.translatable("tcgshop.vending.buy", PanelKit.money(price)), price, mx, my,
                list.size() < max && wallet >= price, PanelKit.ACCENT, y + 18, y + 33, () -> PanelKit.act(SYS, "buy", t -> t.putLong("seen", price)));
        int top = y + 37, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        Component info = Component.translatable(d.getBoolean("village") ? "tcgshop.vending.info" : "tcgshop.vending.info_anywhere",
                PanelKit.pct(d.getDouble("mult") - 1));
        int ih = PanelKit.wrapHeight(info, w - 4);
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += ih + 4;
        double mkMin = d.getDouble("mkMin"), mkMax = d.getDouble("mkMax");
        int ch = 66;
        for (int i = 0; i < list.size(); i++, yy += ch + 4) {
            CompoundTag m = list.getCompound(i);
            if (yy + ch < top || yy > bottom) continue;
            UUID id = m.getUUID("id");
            boolean placed = m.getBoolean("placed");
            PanelKit.card(ctx, x, yy, w, ch, placed ? 0x664EE2EC : 0x66FF9F6B);
            String where = placed ? Component.translatable("tcgshop.vending.where", m.getInt("x"), m.getInt("y"), m.getInt("z"), shortDim(m.getString("dim"))).getString()
                    : Component.translatable("tcgshop.vending.unplaced").getString();
            ctx.drawString(PanelKit.font(), Ui.ellipsis("#" + (i + 1) + " " + where, w - 70), x + 5, yy + 4, placed ? 0xFFFFFFFF : PanelKit.WARN, false);
            String stock = m.getInt("units") + "/" + m.getInt("capN");
            ctx.drawString(PanelKit.font(), stock, x + w - 5 - PanelKit.font().width(stock), yy + 4, PanelKit.CYAN, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.vending.row", PanelKit.money(m.getLong("earn")), m.getLong("sold"), m.getInt("thefts")),
                    x + 5, yy + 14, w - 10, PanelKit.SOFT);
            PanelKit.small(ctx, Component.translatable(!placed ? "tcgshop.vending.state.unplaced" : m.getBoolean("away") ? "tcgshop.vending.state.selling"
                    : "tcgshop.vending.state.paused"), x + 5, yy + 22, w - 10, !placed ? PanelKit.WARN : m.getBoolean("away") ? PanelKit.GOOD : PanelKit.WARN);
            // markup
            double mk = m.getDouble("mk");
            int ry = yy + 31;
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.vending.markup"), x + 5, ry + 2, PanelKit.MUTED, false);
            int mxs = x + 5 + PanelKit.font().width(Component.translatable("tcgshop.vending.markup")) + 4;
            PanelKit.button(ctx, sink, mxs, ry, 14, 12, Component.literal("-"), mx, my, mk > mkMin + 1e-6, 0xFF3A3F5C, top, bottom,
                    () -> PanelKit.act(SYS, "markup", t -> { t.putUUID("mid", id); t.putDouble("v", mk - 0.25); }));
            String ms = String.format(Locale.ROOT, "x%.2f", mk);
            ctx.drawString(PanelKit.font(), ms, mxs + 18, ry + 2, PanelKit.GOLD, false);
            int plus = mxs + 22 + PanelKit.font().width(ms);
            PanelKit.button(ctx, sink, plus, ry, 14, 12, Component.literal("+"), mx, my, mk < mkMax - 1e-6, 0xFF3A3F5C, top, bottom,
                    () -> PanelKit.act(SYS, "markup", t -> { t.putUUID("mid", id); t.putDouble("v", mk + 0.25); }));
            if (!placed) PanelKit.button(ctx, sink, x + w - 84, ry - 1, 80, 13, Component.translatable("tcgshop.vending.recall"), mx, my, true, 0xFF8A6A2A, top, bottom,
                    () -> PanelKit.act(SYS, "recall", t -> t.putUUID("mid", id)));
            // upgrades
            String[] kinds = {"cap", "sec", "looks"};
            String[] keys = {"upCap", "upSec", "upLooks"};
            int uw = (w - 8 - 4) / 3, ux = x + 4;
            for (int k = 0; k < 3; k++) {
                String kind = kinds[k];
                long cost = m.getLong(keys[k]);
                int lvl = m.getInt(kind);
                Component label = cost < 0 ? Component.translatable("tcgshop.vending.up_max", Component.translatable("tcgshop.vending.up." + kind))
                        : Component.translatable("tcgshop.vending.up_btn", Component.translatable("tcgshop.vending.up." + kind), lvl + 1, PanelKit.money(cost));
                if (cost < 0) PanelKit.button(ctx, sink, ux, yy + 47, uw, 15, label, mx, my, false, PanelKit.ACCENT, top, bottom, () -> {});
                else PanelKit.payButton(ctx, sink, arm, kind + id, ux, yy + 47, uw, 15, label, cost, mx, my, wallet >= cost, PanelKit.ACCENT, top, bottom,
                        () -> PanelKit.act(SYS, "up", t -> { t.putUUID("mid", id); t.putString("kind", kind); t.putLong("seen", cost); }));
                ux += uw + 2;
            }
        }
        if (list.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.vending.none"), x + 2, yy, w - 4, PanelKit.MUTED, bottom);
            yy += 20;
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    private static String shortDim(String dim) {
        int i = dim.indexOf(':');
        return i >= 0 ? dim.substring(i + 1) : dim;
    }
}
