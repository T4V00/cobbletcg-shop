package dev.tcgshop.lategame.contracts.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C2 item 4) Empire app panel of the distribution contracts (server: lategame.contracts.Contracts): slots, display
 * stock against the stock the contracts need, «Collect». Tab «Active»: partner, daily income, stock to keep, days left,
 * strikes, «Cancel». Tab «Offers»: today's offers with fee, daily income and stock; «Sign» pays the fee.
 */
public final class ContractsPanel implements EmpirePanel {
    private static final String SYS = "contracts";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private int tab;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = data.getList("list", Tag.TAG_COMPOUND).isEmpty() ? 1 : 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ListTag list = d.getList("list", Tag.TAG_COMPOUND), offers = d.getList("offers", Tag.TAG_COMPOUND);
        long stock = d.getLong("stock"), need = d.getLong("need"), till = d.getLong("till"), wallet = d.getLong("wallet");
        int slots = d.getInt("slots");
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.contract.summary", list.size(), slots), x + 2, y + 1, PanelKit.TEXT, false);
        PanelKit.small(ctx, Component.translatable("tcgshop.contract.stock", PanelKit.money(stock), PanelKit.money(need)), x + 2, y + 11, w - 104,
                stock >= need ? PanelKit.GOOD : PanelKit.BAD);
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.contract.collect", PanelKit.money(till)), mx, my, till > 0,
                PanelKit.GREEN, y, y + 15, () -> PanelKit.act(SYS, "collect", null));
        PanelKit.tabs(ctx, sink, x, y + 19, w, new Component[]{Component.translatable("tcgshop.contract.tab.active", list.size()),
                Component.translatable("tcgshop.contract.tab.offers")}, tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 37, bottom = y + h, rh = 42;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        if (tab == 0) {
            if (list.isEmpty()) {
                PanelKit.wrap(ctx, Component.translatable("tcgshop.contract.none"), x + 2, yy, w - 4, PanelKit.MUTED, bottom);
                yy += 20;
            }
            for (int i = 0; i < list.size(); i++, yy += rh) {
                CompoundTag c = list.getCompound(i);
                if (yy + rh < top || yy > bottom) continue;
                int npc = c.getInt("npc");
                boolean ok = c.getBoolean("ok");
                PanelKit.card(ctx, x, yy, w, rh - 4, ok ? 0x886BE07B : 0x88FF6B6B);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(PhoneAppsClient.arg(c.getString("name")).getString(), w - 90), x + 5, yy + 4, 0xFFFFFFFF, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.contract.row", PanelKit.money(c.getLong("daily")), PanelKit.money(c.getLong("stock"))),
                        x + 5, yy + 15, w - 90, PanelKit.SOFT);
                PanelKit.small(ctx, Component.translatable("tcgshop.contract.row2", c.getLong("left"), c.getInt("strikes"), d.getInt("maxStrikes"),
                        PanelKit.money(c.getLong("paid"))), x + 5, yy + 25, w - 90, ok ? PanelKit.MUTED : PanelKit.WARN);
                PanelKit.confirmButton(ctx, sink, arm, "cancel" + npc, x + w - 80, yy + 10, 76, 16, Component.translatable("tcgshop.contract.cancel"), mx, my,
                        true, 0xFF8A3A3A, top, bottom, () -> PanelKit.act(SYS, "cancel", t -> t.putInt("npc", npc)));
            }
        } else {
            Component info = Component.translatable("tcgshop.contract.info", d.getInt("days"), d.getInt("maxStrikes"), PanelKit.pct(d.getDouble("mult") - 1));
            int ih = PanelKit.wrapHeight(info, w - 4);
            PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
            yy += ih + 4;
            boolean full = list.size() >= slots;
            for (int i = 0; i < offers.size(); i++, yy += rh) {
                CompoundTag o = offers.getCompound(i);
                if (yy + rh < top || yy > bottom) continue;
                int npc = o.getInt("npc");
                long fee = o.getLong("fee");
                boolean signed = o.getBoolean("signed");
                PanelKit.card(ctx, x, yy, w, rh - 4, npc < 10 ? 0xAAFFD34D : 0x553A6FD8);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(PhoneAppsClient.arg(o.getString("name")).getString(), w - 110), x + 5, yy + 4,
                        npc < 10 ? PanelKit.GOLD : 0xFFFFFFFF, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.contract.offer_row", PanelKit.money(o.getLong("daily")), d.getInt("days")), x + 5, yy + 15,
                        w - 110, PanelKit.SOFT);
                PanelKit.small(ctx, Component.translatable("tcgshop.contract.offer_stock", PanelKit.money(o.getLong("stock"))), x + 5, yy + 25, w - 110, PanelKit.MUTED);
                if (signed) Ui.text(ctx, Component.translatable("tcgshop.contract.signed_tag"), x + w - 100, yy + 13, 96, 10, PanelKit.GOOD, false);
                else PanelKit.payButton(ctx, sink, arm, "sign" + npc, x + w - 100, yy + 10, 96, 16, Component.translatable("tcgshop.contract.sign", PanelKit.money(fee)),
                        fee, mx, my, !full && wallet >= fee, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "sign", t -> { t.putInt("npc", npc); t.putLong("seen", fee); }));
            }
            if (full) {
                ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.contract.err.slots", slots), x + 2, yy + 2, PanelKit.WARN, false);
                yy += 12;
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
