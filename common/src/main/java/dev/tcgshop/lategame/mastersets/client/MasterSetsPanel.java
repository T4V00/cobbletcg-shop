package dev.tcgshop.lategame.mastersets.client;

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
 * 1.3 (C3b item 11) Empire app panel of the Master sets (server: lategame.mastersets.MasterSets): the rules, the
 * claimed count and money earned, «Check my cards», and every set with its master-set progress (prints owned / needed),
 * the first missing prints of the sets already started, and «Claim» with the reward of complete ones.
 */
public final class MasterSetsPanel implements EmpirePanel {
    private static final String SYS = "mastersets";
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        scroll = 0;
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        Component info = Component.translatable("tcgshop.mastersets.info", PanelKit.money(d.getLong("base")), Math.round(d.getDouble("share") * 100) + "%");
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4) + 3;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.mastersets.summary", d.getInt("claimedN"), PanelKit.money(d.getLong("earned"))), x + 2, yy + 3,
                PanelKit.GOLD, false);
        PanelKit.button(ctx, sink, x + w - 90, yy, 90, 14, Component.translatable("tcgshop.museum.check"), mx, my, true, 0xFF3A3F5C, top, bottom,
                () -> PanelKit.act(SYS, "check", null));
        yy += 18;
        ListTag sets = d.getList("sets", Tag.TAG_COMPOUND);
        for (int i = 0; i < sets.size(); i++) {
            CompoundTag s = sets.getCompound(i);
            ListTag miss = s.getList("missing", Tag.TAG_STRING);
            boolean claimable = s.contains("reward"), claimed = s.getBoolean("claimed");
            int rowH = 28 + (claimable || claimed ? 0 : Math.min(3, miss.size()) * 8);
            if (yy + rowH >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, rowH, claimable ? 0xCC6BE07B : claimed ? 0x88FFD34D : 0x553A6FD8);
                int have = s.getInt("have"), need = s.getInt("need");
                ctx.drawString(PanelKit.font(), Ui.ellipsis(s.getString("name"), w - 110), x + 5, yy + 4, claimed ? PanelKit.GOLD : 0xFFFFFFFF, false);
                Ui.progress(ctx, x + 5, yy + 15, w - 112, 3, need <= 0 ? 0 : have / (float) need, claimable || claimed ? PanelKit.GOOD : PanelKit.CYAN);
                PanelKit.small(ctx, Component.translatable("tcgshop.mastersets.row", have, need), x + 5, yy + 20, w - 112, PanelKit.SOFT);
                String set = s.getString("set");
                if (claimable) {
                    long reward = s.getLong("reward");
                    PanelKit.button(ctx, sink, x + w - 102, yy + 6, 98, 16, Component.translatable("tcgshop.mastersets.claim", PanelKit.money(reward)), mx, my, true,
                            PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "claim", t -> t.putString("set", set)));
                } else if (claimed) {
                    String l = Component.translatable("tcgshop.mastersets.claimed_row").getString();
                    ctx.drawString(PanelKit.font(), l, x + w - 6 - PanelKit.font().width(l), yy + 10, PanelKit.GOOD, false);
                } else {
                    String pct = need <= 0 ? "0%" : Math.round(100.0 * have / need) + "%";
                    ctx.drawString(PanelKit.font(), pct, x + w - 6 - PanelKit.font().width(pct), yy + 10, PanelKit.MUTED, false);
                    for (int k = 0; k < Math.min(3, miss.size()); k++) {
                        String e = miss.getString(k);
                        int bar = e.lastIndexOf('|');
                        ItemStack st = CardsClientKit.card(e.substring(0, Math.max(0, bar)));
                        Component v = Component.translatable("masterball.print." + e.substring(bar + 1));
                        Component line = Component.translatable("tcgshop.mastersets.missing", st.isEmpty() ? e : st.getHoverName().getString(), v);
                        PanelKit.small(ctx, line, x + 8, yy + 28 + k * 8, w - 14, PanelKit.WARN);
                    }
                }
            }
            yy += rowH + 4;
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
