package dev.tcgshop.lategame.cases.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 10) Empire app panel of the Sealed cases (server: lategame.cases.SealedCases): how a case and its
 * opening work, the player's stats, and every set with booster boxes with the price of its 6-box and 12-box cases
 * (paying buttons need a second click).
 */
public final class CasesPanel implements EmpirePanel {
    private static final String SYS = "cases";
    private final PanelKit.Arm arm = new PanelKit.Arm();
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
        int[] toppers = d.getIntArray("toppers");
        Component info = Component.translatable("tcgshop.cases.info", toppers.length > 0 ? toppers[0] : 0, toppers.length > 1 ? toppers[1] : 0,
                String.format(java.util.Locale.ROOT, "%.1f", d.getInt("ticks") / 20.0));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4) + 3;
        if (!d.getBoolean("binder")) {
            Component warn = Component.translatable("tcgshop.cases.need_binder");
            PanelKit.wrap(ctx, warn, x + 2, yy, w - 4, PanelKit.WARN, Integer.MAX_VALUE);
            yy += PanelKit.wrapHeight(warn, w - 4) + 3;
        }
        String best = d.getString("bestName");
        Component stats = Component.translatable("tcgshop.cases.stats", d.getInt("bought"), d.getInt("opened"),
                best.isEmpty() ? "-" : best + " (" + PanelKit.money(d.getLong("best")) + ")");
        PanelKit.wrap(ctx, stats, x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(stats, w - 4) + 4;
        long wallet = d.getLong("wallet");
        int bw = Math.min(84, (w - 12) / 3);
        // 1.7.0: the two vaults (SealedCases "vaults" sync list), bought with op "buy_vault" {collectors, seen}
        ListTag vaults = d.getList("vaults", Tag.TAG_COMPOUND);
        if (!vaults.isEmpty()) {
            ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.cases.vaults"), x + 2, yy, PanelKit.GOLD, false);
            yy += 12;
            for (int i = 0; i < vaults.size(); i++, yy += 34) {
                if (yy + 32 < top || yy > bottom) continue;
                CompoundTag v = vaults.getCompound(i);
                boolean collectors = v.getBoolean("collectors");
                long price = v.getLong("price");
                ItemStack icon = vaultIcon(v.getString("item"));
                PanelKit.card(ctx, x, yy, w, 30, 0x66B388FF);
                int tx = x + 5;
                if (!icon.isEmpty()) {
                    ctx.renderItem(icon, x + 4, yy + 7);
                    tx += 20;
                }
                int textW = x + w - bw - 8 - tx;
                Component name = icon.isEmpty() ? Component.translatable(collectors ? "item.tcgshop.collectors_vault" : "item.tcgshop.pack_vault") : icon.getHoverName();
                ctx.drawString(PanelKit.font(), Ui.ellipsis(name.getString(), textW), tx, yy + 5, 0xFFFFFFFF, false);
                PanelKit.small(ctx, Component.translatable(collectors ? "tcgshop.vault.collectors.tip" : "tcgshop.vault.pack.tip"), tx, yy + 18, textW, PanelKit.SOFT);
                PanelKit.payButton(ctx, sink, arm, "vault" + collectors, x + w - bw - 4, yy + 7, bw, 16,
                        Component.translatable("tcgshop.cases.buy_vault", PanelKit.money(price)), price,
                        mx, my, wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy_vault", t -> {
                            t.putBoolean("collectors", collectors);
                            t.putLong("seen", price);
                        }));
            }
            yy += 2;
        }
        ListTag sets = d.getList("sets", Tag.TAG_COMPOUND);
        for (int i = 0; i < sets.size(); i++, yy += 34) {
            if (yy + 32 < top || yy > bottom) continue;
            CompoundTag s = sets.getCompound(i);
            String set = s.getString("set");
            PanelKit.card(ctx, x, yy, w, 30, 0x66FFD34D);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(s.getString("name"), w - 2 * bw - 16), x + 5, yy + 5, 0xFFFFFFFF, false);
            PanelKit.small(ctx, Component.translatable("tcgshop.cases.box_price", PanelKit.money(s.getLong("box"))), x + 5, yy + 18, w - 2 * bw - 16, PanelKit.SOFT);
            for (int k = 0; k < 2; k++) {
                long price = s.getLong("p" + k);
                int size = k, bx = x + w - (2 - k) * (bw + 3) - 1;
                PanelKit.payButton(ctx, sink, arm, set + k, bx, yy + 7, bw, 16, Component.translatable("tcgshop.cases.buy", k == 0 ? 6 : 12, PanelKit.money(price)), price,
                        mx, my, wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "buy", t -> {
                            t.putString("set", set);
                            t.putInt("size", size);
                            t.putLong("seen", price);
                        }));
            }
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    /** 1.7.0: the vault item for its sync id, or EMPTY if unknown. */
    private static ItemStack vaultIcon(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        if (rl == null || !BuiltInRegistries.ITEM.containsKey(rl)) return ItemStack.EMPTY;
        return new ItemStack(BuiltInRegistries.ITEM.get(rl));
    }
}
