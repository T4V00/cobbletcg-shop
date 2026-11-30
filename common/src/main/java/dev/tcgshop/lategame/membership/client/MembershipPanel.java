package dev.tcgshop.lategame.membership.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.life.client.LifeClientKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C6 item 25) Empire app panel of the VIP membership (server: lategame.membership.Membership): how it works, the
 * current tier with its days left, auto-renew and the card, the three tiers with their perks and fee, and what the
 * membership paid back so far.
 */
public final class MembershipPanel implements EmpirePanel {
    private static final String SYS = "membership";
    private static final int[] COLORS = {0xFFC9D1E0, 0xFFFFD34D, 0xFFB0B0B0};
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
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.member.info", d.getInt("days"), d.getInt("maxDays")), x, yy, w);
        int tier = d.getInt("tier");
        long now = PeakClientKit.now(d), wallet = d.getLong("wallet");
        Component left = tier >= 0 ? PeakClientKit.left(now, d.getLong("until")) : null;
        if (tier >= 0 && left != null) {
            yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.member.now", Component.translatable("tcgshop.member.tier." + tier), left), x, yy, w);
            PanelKit.button(ctx, sink, x + 2, yy, (w - 6) / 2, 14, Component.translatable(d.getBoolean("auto") ? "tcgshop.member.auto_on" : "tcgshop.member.auto_off"), mx, my,
                    true, d.getBoolean("auto") ? PanelKit.GREEN : 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "auto", a -> a.putBoolean("on", !d.getBoolean("auto"))));
            PanelKit.button(ctx, sink, x + 4 + (w - 6) / 2, yy, (w - 6) / 2, 14, Component.translatable("tcgshop.member.card_btn"), mx, my, true, 0xFF3A3F5C, top, bottom,
                    () -> PanelKit.act(SYS, "card", null));
            yy += 18;
        } else yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.member.none"), x, yy, w, PanelKit.WARN);
        long[] fee = d.getLongArray("fee"), cb = d.getLongArray("cb"), sb = d.getLongArray("sb"), td = d.getLongArray("td");
        int[] lt = d.getIntArray("lt");
        for (int i = 0; i < 3 && i < fee.length; i++) {
            if (yy + 64 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 60, COLORS[i]);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.member.tier." + i).getString(), w - 10), x + 6, yy + 4, COLORS[i], false);
                PanelKit.small(ctx, Component.translatable("tcgshop.member.perks1", LifeClientKit.permille(i < cb.length ? cb[i] : 0),
                        LifeClientKit.permille(i < sb.length ? sb[i] : 0)), x + 6, yy + 15, w - 12, PanelKit.TEXT);
                PanelKit.small(ctx, Component.translatable("tcgshop.member.perks2", (i < td.length ? td[i] : 0) + "%", i < lt.length ? lt[i] : 0), x + 6, yy + 24, w - 12,
                        PanelKit.TEXT);
                long price = fee[i];
                int t = i;
                String key = tier == i ? "tcgshop.member.extend" : tier >= 0 ? "tcgshop.member.switch" : "tcgshop.member.join";
                PanelKit.payButton(ctx, sink, arm, "join" + i, x + 4, yy + 40, w - 8, 15, Component.translatable(key, PanelKit.money(price), d.getInt("days")), price, mx, my,
                        wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "join", a -> { a.putInt("t", t); a.putLong("seen", price); }));
            }
            yy += 64;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.member.cash_total"), PanelKit.money(d.getLong("cash")), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.member.bonus_total"), PanelKit.money(d.getLong("bonus")), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 14;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
