package dev.tcgshop.lategame.delivery.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C6 item 66) Empire app panel of the Pokémon delivery service (server: lategame.delivery.PokeDelivery): how it
 * works, the till, what is in your hand, every courier (route between two branches with its daily bonus, a shipment to
 * one end of its route, fire) and the three courier types to hire. Route ends are picked by clicking through your
 * branches; the shipment's branch by clicking between the two ends of the saved route.
 */
public final class DeliveryPanel implements EmpirePanel {
    private static final String SYS = "delivery";
    private static final ItemStack[] ICONS = {new ItemStack(Items.FEATHER), new ItemStack(Items.ORANGE_DYE), new ItemStack(Items.PHANTOM_MEMBRANE)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    /** Picks per courier: route from, route to (indexes in the branch list, -1 = none), shipment end (0 = a, 1 = b). */
    private final Map<Integer, int[]> pick = new HashMap<>();
    private double scroll;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    private static int indexOf(ListTag br, int fid) {
        for (int i = 0; i < br.size(); i++) if (br.getCompound(i).getInt("id") == fid) return i;
        return -1;
    }

    private static String name(ListTag br, int idx) {
        return idx < 0 || idx >= br.size() ? "—" : br.getCompound(idx).getString("name");
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet"), now = PeakClientKit.now(d);
        yy += PeakClientKit.info(ctx, Component.translatable("tcgshop.delivery.info", d.getInt("trips")), x, yy, w);
        ListTag br = d.getList("branches", Tag.TAG_COMPOUND);
        if (br.isEmpty()) yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.delivery.no_branches"), x, yy, w, PanelKit.BAD, PanelKit.WARN);
        long till = d.getLong("till");
        PanelKit.button(ctx, sink, x + 2, yy, w - 4, 14, Component.translatable("tcgshop.delivery.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(SYS, "collect", null));
        yy += 18;
        boolean handOk = d.getBoolean("handOk");
        yy = CompeteClientKit.text(ctx, handOk ? Component.translatable("tcgshop.delivery.hand", d.getInt("handN"), d.getString("handName"),
                PanelKit.money(d.getLong("handUnit") * d.getInt("handN"))) : Component.translatable("tcgshop.delivery.hand_none"), x, yy, w, handOk ? PanelKit.TEXT : PanelKit.MUTED);
        ListTag l = d.getList("list", Tag.TAG_COMPOUND);
        long[] wage = d.getLongArray("wage"), hire = d.getLongArray("hire"), rb = d.getLongArray("rb");
        int[] cap = d.getIntArray("cap"), hours = d.getIntArray("hours"), used = d.getIntArray("used");
        int trips = d.getInt("trips");
        for (int i = 0; i < l.size(); i++) {
            CompoundTag k = l.getCompound(i);
            int t = Math.max(0, Math.min(2, k.getInt("t"))), id = k.getInt("id");
            int[] p = pick.computeIfAbsent(id, q -> new int[]{indexOf(br, k.getInt("a")), indexOf(br, k.getInt("b")), 0});
            boolean busy = k.contains("load");
            int ch = 78;
            if (yy + ch + 4 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, ch, busy ? PanelKit.CYAN : k.getBoolean("strike") ? PanelKit.BAD : PanelKit.PURPLE);
                ctx.renderItem(ICONS[t], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.delivery.tier." + t).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                Component status;
                if (busy) {
                    CompoundTag load = k.getCompound("load");
                    Component left = PeakClientKit.left(now, k.getLong("busy"));
                    status = Component.translatable("tcgshop.delivery.on_way", load.getInt("n"), load.getString("to"), left == null ? Component.translatable("tcgshop.delivery.landing") : left);
                } else if (k.getBoolean("strike")) status = Component.translatable("tcgshop.delivery.strike");
                else if (k.getLong("bonus") > 0) status = Component.translatable("tcgshop.delivery.route_pays", PanelKit.money(k.getLong("bonus")));
                else status = Component.translatable("tcgshop.delivery.idle");
                PanelKit.small(ctx, status, x + 24, yy + 14, w - 28, busy ? PanelKit.CYAN : PanelKit.SOFT);
                PanelKit.small(ctx, Component.translatable("tcgshop.delivery.stats", PanelKit.money(t < wage.length ? wage[t] : 0), t < cap.length ? cap[t] : 0,
                        t < hours.length ? hours[t] : 0), x + 24, yy + 22, w - 28, PanelKit.MUTED);
                int n = br.size(), bw = (w - 10) / 3;
                int ry = yy + 31;
                PanelKit.button(ctx, sink, x + 4, ry, bw, 13, Component.literal(Ui.ellipsis(name(br, p[0]), bw - 6)), mx, my, n > 0, 0xFF3A3F5C, top, bottom,
                        () -> p[0] = n == 0 ? -1 : (p[0] + 2) % (n + 1) - 1);
                PanelKit.button(ctx, sink, x + 6 + bw, ry, bw, 13, Component.literal(Ui.ellipsis(name(br, p[1]), bw - 6)), mx, my, n > 0, 0xFF3A3F5C, top, bottom,
                        () -> p[1] = n == 0 ? -1 : (p[1] + 2) % (n + 1) - 1);
                boolean clear = p[0] < 0 && p[1] < 0;
                boolean okRoute = clear || p[0] >= 0 && p[1] >= 0 && p[0] != p[1];
                PanelKit.button(ctx, sink, x + 8 + 2 * bw, ry, bw, 13, Component.translatable(clear ? "tcgshop.delivery.route_clear" : "tcgshop.delivery.route_set"), mx, my, okRoute,
                        PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "route", a -> {
                            a.putInt("k", id);
                            a.putInt("a", p[0] < 0 ? 0 : br.getCompound(p[0]).getInt("id"));
                            a.putInt("b", p[1] < 0 ? 0 : br.getCompound(p[1]).getInt("id"));
                        }));
                ry += 16;
                int ra = k.getInt("a"), rb2 = k.getInt("b");
                boolean routed = ra > 0 && rb2 > 0 && ra != rb2 && indexOf(br, ra) >= 0 && indexOf(br, rb2) >= 0;
                int dest = p[2] == 0 ? ra : rb2;
                boolean tripsLeft = (i < used.length ? used[i] : 0) < trips;
                PanelKit.button(ctx, sink, x + 4, ry, bw, 13, Component.literal(Ui.ellipsis(routed ? name(br, indexOf(br, dest)) : "—", bw - 6)), mx, my, routed, 0xFF3A3F5C, top, bottom,
                        () -> p[2] ^= 1);
                PanelKit.button(ctx, sink, x + 6 + bw, ry, bw, 13, Component.translatable("tcgshop.delivery.ship"), mx, my, !busy && handOk && routed && tripsLeft, PanelKit.GREEN, top, bottom,
                        () -> PanelKit.act(SYS, "ship", a -> { a.putInt("k", id); a.putInt("f", dest); }));
                PanelKit.confirmButton(ctx, sink, arm, "fire" + id, x + 8 + 2 * bw, ry, bw, 13, Component.translatable("tcgshop.delivery.fire"), mx, my, !busy, 0xFF8A3A3A, top, bottom,
                        () -> PanelKit.act(SYS, "fire", a -> a.putInt("k", id)));
            }
            yy += ch + 4;
        }
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.delivery.hire_title", l.size(), d.getInt("max")), x, yy, w);
        for (int t = 0; t < 3 && t < hire.length; t++) {
            if (yy + 44 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, 40, 0x55B36BFF);
                ctx.renderItem(ICONS[t], x + 4, yy + 4);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.delivery.tier." + t).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.delivery.tier_row", t < rb.length ? rb[t] + "%" : "?", PanelKit.money(t < wage.length ? wage[t] : 0),
                        t < cap.length ? cap[t] : 0, t < hours.length ? hours[t] : 0), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                long price = hire[t];
                int tt = t;
                PanelKit.payButton(ctx, sink, arm, "h" + t, x + 4, yy + 23, w - 8, 14, Component.translatable("tcgshop.delivery.hire", PanelKit.money(price)), price, mx, my,
                        wallet >= price && l.size() < d.getInt("max"), PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "hire", a -> { a.putInt("t", tt); a.putLong("seen", price); }));
            }
            yy += 44;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.delivery.earned"), PanelKit.money(d.getLong("earned")), x + 2, yy, w - 4, PanelKit.SOFT);
        yy += 14;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
