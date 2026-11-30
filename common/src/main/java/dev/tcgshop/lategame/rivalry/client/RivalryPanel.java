package dev.tcgshop.lategame.rivalry.client;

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

/**
 * 1.3 (C5 item 61) Empire app panel of the rivalry with Don Cobbledome (server: lategame.rivalry.DonRivalry), the "war
 * room": his heat and today's sabotage chance, what is hitting you now (price wars, smear, a poaching offer to answer),
 * the three defences, the three counterattacks (stealing customers goes to the picked shop) and the latest events.
 */
public final class RivalryPanel implements EmpirePanel {
    private static final String SYS = "rivalry";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final PeakClientKit.ShopPicker picker = new PeakClientKit.ShopPicker();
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
        if (d.getBoolean("over")) {
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.rivalry.over"), x, yy, w, 0xAAFFD34D, PanelKit.GOLD);
            ctx.disableScissor();
            scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
            return;
        }
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.info"), x, yy, w, PanelKit.SOFT);
        int heat = d.getInt("heat");
        yy = CompeteClientKit.meter(ctx, Component.translatable("tcgshop.rivalry.heat"), heat + " / 100", heat / 100f, x, yy, w, heat >= 60 ? PanelKit.BAD : PanelKit.WARN);
        PanelKit.kv(ctx, Component.translatable("tcgshop.rivalry.chance"), d.getInt("chance") + "%", x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 13;
        // what is going on now
        Component blitz = PeakClientKit.left(now, d.getLong("blitzUntil")), expose = PeakClientKit.left(now, d.getLong("exposeUntil")),
                smear = PeakClientKit.left(now, d.getLong("smearUntil"));
        if (blitz != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.now.blitz", d.getInt("blitz"), blitz), x, yy, w, PanelKit.GOOD);
        if (expose != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.now.expose", expose), x, yy, w, PanelKit.GOOD);
        if (smear != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.now.smear", smear), x, yy, w, PanelKit.BAD);
        ListTag shops = d.getList("shops", Tag.TAG_COMPOUND);
        for (int i = 0; i < shops.size(); i++) {
            CompoundTag s = shops.getCompound(i);
            Component war = PeakClientKit.left(now, s.getLong("war"));
            if (war != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.now.war", PeakClientKit.label(s), war), x, yy, w, PanelKit.BAD);
            if (s.getInt("stealLeft") > 0)
                yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.now.steal", PeakClientKit.label(s), s.getInt("stealLeft")), x, yy, w, PanelKit.GOOD);
        }
        if (d.contains("poach", Tag.TAG_COMPOUND)) {
            CompoundTag po = d.getCompound("poach");
            Component left = PeakClientKit.left(now, po.getLong("until"));
            yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.rivalry.poach_card", po.getString("name"), Component.translatable("tcgshop.rivalry.role." + po.getString("role")),
                    left == null ? Component.literal("-") : left), x, yy, w, 0xAAFF6B6B, PanelKit.TEXT);
            long price = po.getLong("price");
            PanelKit.payButton(ctx, sink, arm, "retain", x + 4, yy, w - 8, 15, Component.translatable("tcgshop.rivalry.retain", PanelKit.money(price)), price, mx, my,
                    wallet >= price, PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "retain", a -> a.putLong("seen", price)));
            yy += 19;
        }
        // defences
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.rivalry.defences"), x, yy + 2, w);
        long[] dp = d.getLongArray("defPrice"), du = d.getLongArray("defUntil");
        for (int i = 0; i < 3 && i < dp.length; i++) {
            if (yy + 40 >= top && yy <= bottom) {
                Component left = i < du.length ? PeakClientKit.left(now, du[i]) : null;
                PanelKit.card(ctx, x, yy, w, 38, left != null ? 0xAA6BE07B : 0x553A3F5C);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.rivalry.def." + i).getString(), w - 70), x + 6, yy + 4, PanelKit.GOLD, false);
                String st = left == null ? Component.translatable("tcgshop.rivalry.off").getString() : left.getString();
                ctx.drawString(PanelKit.font(), st, x + w - 6 - PanelKit.font().width(st), yy + 4, left != null ? PanelKit.GOOD : PanelKit.MUTED, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.rivalry.def_desc." + i), x + 6, yy + 14, w - 12, PanelKit.SOFT);
                long price = dp[i];
                int idx = i;
                PanelKit.payButton(ctx, sink, arm, "def" + i, x + 4, yy + 21, w - 8, 14, Component.translatable("tcgshop.rivalry.def_buy", d.getInt("defDays"), PanelKit.money(price)),
                        price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "defend", a -> { a.putInt("i", idx); a.putLong("seen", price); }));
            }
            yy += 42;
        }
        // counterattacks
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.rivalry.attacks"), x, yy + 2, w);
        CompoundTag shop = picker.render(ctx, sink, d, x, yy, w, mx, my, top, bottom);
        yy += 20;
        long[] ap = d.getLongArray("atkPrice");
        int[] ah = d.getIntArray("atkHeat");
        Object[][] args = {{d.getInt("blitz"), d.getInt("blitzHours")}, {d.getInt("steal")}, {d.getInt("exposeDays"), d.getInt("exposeRep")}};
        for (int i = 0; i < 3 && i < ap.length; i++) {
            if (yy + 40 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 38, 0x55FF6B6B);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.rivalry.atk." + i).getString(), w - 50), x + 6, yy + 4, PanelKit.GOLD, false);
                String hs = "-" + (i < ah.length ? ah[i] : 0);
                ctx.drawString(PanelKit.font(), hs, x + w - 6 - PanelKit.font().width(hs), yy + 4, PanelKit.CYAN, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.rivalry.atk_desc." + i, args[i]), x + 6, yy + 14, w - 12, PanelKit.SOFT);
                long price = ap[i];
                int idx = i;
                boolean ok = wallet >= price && (i != 1 || shop != null);
                PanelKit.payButton(ctx, sink, arm, "atk" + i, x + 4, yy + 21, w - 8, 14, Component.translatable("tcgshop.rivalry.atk_buy", PanelKit.money(price)), price, mx, my, ok,
                        0xFF8A3A3A, top, bottom, () -> PanelKit.act(SYS, "attack", a -> {
                            a.putInt("i", idx);
                            a.putLong("seen", price);
                            if (shop != null && shop.hasUUID("id")) a.putUUID("zone", shop.getUUID("id"));
                        }));
            }
            yy += 42;
        }
        // log
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.rivalry.log_title", d.getInt("sabotages"), d.getInt("blocked")), x, yy + 2, w);
        ListTag log = d.getList("log", Tag.TAG_COMPOUND);
        if (log.isEmpty()) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.log_none"), x, yy, w, PanelKit.MUTED);
        for (int i = 0; i < log.size(); i++) {
            CompoundTag e = log.getCompound(i);
            String k = e.getString("k");
            int col = k.startsWith("sab") ? PanelKit.BAD : PanelKit.GOOD;
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.rivalry.log", e.getLong("day"), Component.translatable("tcgshop.rivalry.log." + k)), x, yy, w, col);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
