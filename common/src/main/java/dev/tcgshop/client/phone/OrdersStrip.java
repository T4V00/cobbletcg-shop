package dev.tcgshop.client.phone;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.delivery.DeliveryOrder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.tooltip.DefaultTooltipPositioner;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** 2.4.0: "Orders" strip of the phone Market: every purchase on its way, with a countdown (filled by delivery.Deliveries.sync). */
public final class OrdersStrip {
    private OrdersStrip() {}

    private record Row(ItemStack item, int count, long due, int state) {}

    private static final List<Row> ROWS = new ArrayList<>();

    static void accept(CompoundTag d) {
        ROWS.clear();
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        ListTag l = d.getList("orders", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag c = l.getCompound(i);
            ItemStack st = ItemStack.parse(level.registryAccess(), c.get("item")).orElse(ItemStack.EMPTY);
            if (!st.isEmpty()) ROWS.add(new Row(st, c.getInt("n"), Util.getMillis() + c.getInt("left") * 50L, c.getInt("st")));
        }
    }

    static void reset() {
        ROWS.clear();
    }

    private static Component status(Row r) {
        if (r.state == DeliveryOrder.State.PARCEL.ordinal()) return Component.translatable("tcgshop.courier.strip.held");
        long s = (Math.max(0, r.due - Util.getMillis()) + 999) / 1000;
        if (r.state == DeliveryOrder.State.EN_ROUTE.ordinal() || s <= 0) return Component.translatable("tcgshop.courier.strip.coming");
        return Component.literal(s / 60 + ":" + (s % 60 < 10 ? "0" : "") + s % 60);
    }

    /** Draws the strip; returns the height used (0 without orders). */
    public static int strip(GuiGraphics ctx, int x, int y, int w, int mouseX, int mouseY) {
        if (ROWS.isEmpty()) return 0;
        Font tr = Minecraft.getInstance().font;
        int h = 20;
        Ui.roundGradient(ctx, x, y, w, h, 0xFF16324A, 0xFF0E1E30);
        Ui.outline(ctx, x, y, w, h, 0xFF3C7FB0);
        Component head = Component.translatable("tcgshop.courier.strip", ROWS.size());
        ctx.drawString(tr, head, x + 6, y + 6, 0xFFCDE8FF, false);
        int cx = x + 6 + tr.width(head) + 8, shown = 0;
        for (Row r : ROWS) {
            Component st = status(r);
            String n = "x" + r.count;
            int cw = 18 + tr.width(n) + 4 + tr.width(st) + 4;
            boolean lastOne = shown == ROWS.size() - 1;
            if (cx + cw > x + w - (lastOne ? 4 : 22)) {
                ctx.drawString(tr, "+" + (ROWS.size() - shown), cx, y + 6, 0xFFCDE8FF, false);
                break;
            }
            ctx.renderItem(r.item, cx, y + 2);
            ctx.drawString(tr, n, cx + 18, y + 6, 0xFFFFFFFF, false);
            ctx.drawString(tr, st, cx + 22 + tr.width(n), y + 6, r.state == DeliveryOrder.State.PARCEL.ordinal() ? 0xFFFFC75A : 0xFF9FE0A8, false);
            Hotspots.add(ctx, cx, y + 2, cw, h - 4);
            var screen = Minecraft.getInstance().screen;
            if (screen != null && Ui.in(mouseX, mouseY, cx, y + 2, cw, h - 4)) {
                List<net.minecraft.util.FormattedCharSequence> tip = new ArrayList<>();
                tip.add(Component.translatable("tcgshop.courier.strip.item", r.count, r.item.getHoverName()).getVisualOrderText());
                tip.addAll(tr.split(Component.translatable(r.state == DeliveryOrder.State.PARCEL.ordinal() ? "tcgshop.courier.strip.held_tip"
                        : "tcgshop.courier.strip.tip").withStyle(net.minecraft.ChatFormatting.GRAY), 200));
                screen.setTooltipForNextRenderPass(tip, DefaultTooltipPositioner.INSTANCE, true);
            }
            cx += cw + 6;
            shown++;
        }
        return h + 3;
    }
}
