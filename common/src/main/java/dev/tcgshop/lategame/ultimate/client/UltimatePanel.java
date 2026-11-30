package dev.tcgshop.lategame.ultimate.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.cards.client.CardsClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 72) Empire app panel of the Ultimate collection challenge (server: lategame.ultimate.UltimateChallenge):
 * the progress (top cards owned at Grade 10 / sets), «Claim» once everything is there, and every set's top card,
 * missing ones first.
 */
public final class UltimatePanel implements EmpirePanel {
    private static final String SYS = "ultimate";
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
        int have = d.getInt("have"), need = d.getInt("need");
        boolean done = d.getBoolean("done");
        Component info = Component.translatable("tcgshop.ultimate.info", need, PanelKit.money(d.getLong("reward")));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4) + 4;
        PanelKit.card(ctx, x, yy, w, 30, done ? 0xCCFFD34D : 0x553A6FD8);
        ctx.drawString(PanelKit.font(), done ? Component.translatable("tcgshop.ultimate.done", d.getInt("n")) : Component.translatable("tcgshop.ultimate.progress", have, need),
                x + 5, yy + 4, done ? PanelKit.GOLD : 0xFFFFFFFF, false);
        Ui.progress(ctx, x + 5, yy + 18, w - 112, 4, need <= 0 ? 0 : have / (float) need, done ? PanelKit.GOLD : PanelKit.CYAN);
        if (!done) {
            boolean ok = need > 0 && have >= need;
            PanelKit.button(ctx, sink, x + w - 102, yy + 7, 98, 16, Component.translatable("tcgshop.ultimate.claim"), mx, my, ok, PanelKit.GREEN, top, bottom,
                    () -> PanelKit.act(SYS, "claim", null));
        }
        yy += 34;
        PanelKit.button(ctx, sink, x, yy, w, 14, Component.translatable("tcgshop.museum.check"), mx, my, true, 0xFF3A3F5C, top, bottom, () -> PanelKit.act(SYS, "check", null));
        yy += 18;
        ListTag sets = d.getList("sets", Tag.TAG_COMPOUND);
        for (int i = 0; i < sets.size(); i++, yy += 22) {
            if (yy + 20 < top || yy > bottom) continue;
            CompoundTag t = sets.getCompound(i);
            boolean ok = t.getBoolean("ok");
            Ui.rounded(ctx, x, yy, w, 20, 3, ok ? 0x3343D9A0 : 0x22FFFFFF);
            ItemStack st = CardsClientKit.card(t.getString("card"));
            if (!st.isEmpty()) ctx.renderItem(st, x + 2, yy + 2);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(t.getString("name"), w - 40), x + 21, yy + 2, ok ? PanelKit.GOOD : 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.literal(t.getString("set")), x + 21, yy + 12, w - 40, PanelKit.MUTED);
            String mark = ok ? "✔ 10" : "✖";
            ctx.drawString(PanelKit.font(), mark, x + w - 5 - PanelKit.font().width(mark), yy + 6, ok ? PanelKit.GOOD : PanelKit.BAD, false);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
