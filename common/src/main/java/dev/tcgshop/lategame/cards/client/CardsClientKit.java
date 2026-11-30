package dev.tcgshop.lategame.cards.client;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b) client helpers of the card-chase panels: card icons by id, items from sync NBT, grade labels, the claims
 * box row («Collect») and the target picker shared by the pop bounty and bounty board panels.
 */
public final class CardsClientKit {
    private CardsClientKit() {}

    private static final Map<String, ItemStack> ICONS = new HashMap<>();

    public static ItemStack card(String id) {
        return ICONS.computeIfAbsent(id, k -> {
            ResourceLocation rl = ResourceLocation.tryParse(k);
            Item it = rl == null ? null : CardInfo.item(rl);
            return it == null ? ItemStack.EMPTY : new ItemStack(it);
        });
    }

    public static ItemStack item(CompoundTag t) {
        var level = Minecraft.getInstance().level;
        if (level == null || t == null || t.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.parse(level.registryAccess(), t).orElse(ItemStack.EMPTY);
    }

    /** "any copy" for 0, otherwise "9.5+" / "10". */
    public static Component grade(int g) {
        if (g <= 0) return Component.translatable("tcgshop.cards.grade.any");
        return Component.literal(g >= 100 ? "10" : dev.tcgshop.grading.Grading.format(g) + "+");
    }

    public static String pct(double v) {
        double p = v * 100;
        return (p == Math.floor(p) ? String.valueOf((long) p) : String.format(Locale.ROOT, "%.1f", p)) + "%";
    }

    /**
     * Claims box: a row with the items waiting (icons) and the money owed, and «Collect». Returns its height (0 when
     * there is nothing).
     */
    public static int claims(GuiGraphics ctx, UpgradesPanel.Sink sink, String sys, CompoundTag d, int x, int y, int w, int top, int bottom, int mx, int my) {
        ListTag cl = d.getList("claims", Tag.TAG_COMPOUND);
        long owed = d.getLong("owed");
        if (cl.isEmpty() && owed <= 0) return 0;
        PanelKit.card(ctx, x, y, w, 26, 0xAA6BE07B);
        int ix = x + 4;
        for (int i = 0; i < Math.min(cl.size(), Math.max(1, (w - 110) / 17)); i++, ix += 17) {
            ItemStack st = item(cl.getCompound(i).getCompound("item"));
            if (!st.isEmpty() && y + 5 >= top && y + 21 <= bottom) ctx.renderItem(st, ix, y + 5);
        }
        Component label = cl.isEmpty() ? Component.translatable("tcgshop.cards.owed", PanelKit.money(owed))
                : Component.translatable("tcgshop.cards.claims", cl.size());
        if (cl.isEmpty()) ctx.drawString(PanelKit.font(), Ui.ellipsis(label.getString(), w - 110), x + 6, y + 9, PanelKit.GOOD, false);
        PanelKit.button(ctx, sink, x + w - 100, y + 5, 96, 16, Component.translatable("tcgshop.cards.collect"), mx, my, true, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(sys, "collect", null));
        return 30;
    }
}
