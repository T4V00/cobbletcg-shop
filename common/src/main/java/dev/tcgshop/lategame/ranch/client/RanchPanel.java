package dev.tcgshop.lategame.ranch.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.life.client.LifeClientKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import dev.tcgshop.lategame.ranch.PokemonRanch;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C6 item 23) Empire app panel of the Pokémon ranch (server: lategame.ranch.PokemonRanch): how it works, the
 * ranch totals (residents, visitors, income, till, basket, fame bonus) and the six habitats with their level, residents
 * (click a resident twice to release it) and the build / upgrade / invite buttons.
 */
public final class RanchPanel implements EmpirePanel {
    private static final String SYS = "ranch";
    private static final ItemStack[] ICONS = {new ItemStack(Items.SHORT_GRASS), new ItemStack(Items.OAK_SAPLING), new ItemStack(Items.LILY_PAD),
            new ItemStack(Items.COBBLESTONE), new ItemStack(Items.MAGMA_BLOCK), new ItemStack(Items.FEATHER)};
    private static final int[] RARITY = {0xFFE4E8F4, 0xFF6BE07B, 0xFFFFD34D};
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
        long wallet = d.getLong("wallet");
        int[] vis = d.getIntArray("visitors");
        yy += PeakClientKit.info(ctx, Component.translatable(d.getBoolean("mons") ? "tcgshop.ranch.info" : "tcgshop.ranch.info_nomon", d.getLong("move") + "%",
                vis.length > 2 ? vis[0] : 0, vis.length > 2 ? vis[1] : 0, vis.length > 2 ? vis[2] : 0, LifeClientKit.permille(d.getLong("arrPer")),
                LifeClientKit.permille(d.getLong("arrMax"))), x, yy, w);
        if (!d.getBoolean("mansion")) yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.ranch.need_mansion"), x, yy, w, PanelKit.BAD, PanelKit.WARN);
        PanelKit.kv(ctx, Component.translatable("tcgshop.ranch.residents"), String.valueOf(d.getInt("res")), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.ranch.visitors"), d.getInt("vis") + " · " + PanelKit.money(d.getLong("exp")), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.ranch.fame"), "+" + LifeClientKit.permille(d.getLong("arr")), x + 2, yy, w - 4, PanelKit.GOOD);
        yy += 12;
        long till = d.getLong("till");
        int bw = (w - 6) / 2;
        PanelKit.button(ctx, sink, x + 2, yy, bw, 14, Component.translatable("tcgshop.ranch.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(SYS, "collect", null));
        int items = d.getInt("basket");
        PanelKit.button(ctx, sink, x + 4 + bw, yy, bw, 14, Component.translatable("tcgshop.ranch.basket", items), mx, my, items > 0, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(SYS, "basket", null));
        yy += 18;
        ListTag hab = d.getList("hab", Tag.TAG_COMPOUND);
        boolean mansion = d.getBoolean("mansion");
        for (int i = 0; i < hab.size(); i++) {
            CompoundTag t = hab.getCompound(i);
            int lvl = t.getInt("lvl");
            ListTag res = t.getList("res", Tag.TAG_COMPOUND);
            int ch = lvl > 0 ? 62 + (res.size() > 3 ? 10 : 0) : 40;
            if (yy + ch + 4 >= top && yy <= bottom) {
                PanelKit.card(ctx, x, yy, w, ch, lvl > 0 ? PanelKit.GOOD : 0x55B36BFF);
                ctx.renderItem(ICONS[i % ICONS.length], x + 4, yy + 4);
                Component name = Component.translatable("tcgshop.ranch.hab." + i);
                ctx.drawString(PanelKit.font(), Ui.ellipsis((lvl > 0 ? Component.translatable("tcgshop.ranch.hab_lvl", name, lvl) : name).getString(), w - 30), x + 24, yy + 4,
                        PanelKit.GOLD, false);
                PanelKit.small(ctx, Component.translatable("tcgshop.ranch.hab_row", t.getInt("slots"), PanelKit.money(t.getLong("ticket"))), x + 24, yy + 14, w - 28, PanelKit.SOFT);
                int hb = i;
                if (lvl <= 0) {
                    long price = t.getLong("price");
                    PanelKit.payButton(ctx, sink, arm, "b" + i, x + 4, yy + 22, w - 8, 14, Component.translatable("tcgshop.ranch.build", PanelKit.money(price)), price, mx, my,
                            mansion && wallet >= price, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "build", a -> { a.putInt("h", hb); a.putLong("seen", price); }));
                } else {
                    int cx = x + 6, cy = yy + 24;
                    for (int k = 0; k < res.size(); k++) {
                        CompoundTag r = res.getCompound(k);
                        String nm = PokemonRanch.cap(r.getString("sp"));
                        int tw = PanelKit.font().width(nm) + 6;
                        if (cx + tw > x + w - 4) {
                            cx = x + 6;
                            cy += 11;
                        }
                        String key = "r" + i + "_" + r.getInt("id");
                        boolean armed = arm.armed(key);
                        Ui.rounded(ctx, cx, cy, tw, 10, 3, armed ? 0xFF8A3A3A : 0xFF2E3350);
                        ctx.drawString(PanelKit.font(), nm, cx + 3, cy + 1, RARITY[Math.max(0, Math.min(2, r.getInt("r")))], false);
                        int id = r.getInt("id");
                        PanelKit.clipped(sink, cx, cy, tw, 10, top, bottom, () -> { if (arm.click(key)) PanelKit.act(SYS, "release", a -> { a.putInt("h", hb); a.putInt("id", id); }); });
                        if (Math.min(cy + 10, bottom) > Math.max(cy, top)) // 2.3.0: controller hotspot (visible part)
                            dev.tcgshop.client.gamepad.Hotspots.add(ctx, cx, Math.max(cy, top), tw, Math.min(cy + 10, bottom) - Math.max(cy, top));
                        cx += tw + 2;
                    }
                    if (res.isEmpty()) PanelKit.small(ctx, Component.translatable("tcgshop.ranch.empty"), cx, cy + 1, w - 12, PanelKit.MUTED);
                    int by = yy + ch - 18;
                    long up = t.getLong("up"), inv = t.getLong("invite");
                    boolean full = res.size() >= t.getInt("slots");
                    PanelKit.payButton(ctx, sink, arm, "u" + i, x + 4, by, bw - 2, 14, up < 0 ? Component.translatable("tcgshop.ranch.max")
                                    : Component.translatable("tcgshop.ranch.upgrade", PanelKit.money(up)), Math.max(0, up), mx, my, up >= 0 && wallet >= up, PanelKit.ACCENT, top, bottom,
                            () -> PanelKit.act(SYS, "upgrade", a -> { a.putInt("h", hb); a.putLong("seen", up); }));
                    PanelKit.payButton(ctx, sink, arm, "i" + i, x + 4 + bw, by, bw - 2, 14, Component.translatable("tcgshop.ranch.invite", PanelKit.money(inv)), inv, mx, my,
                            !full && mansion && wallet >= inv, PanelKit.GREEN, top, bottom, () -> PanelKit.act(SYS, "invite", a -> { a.putInt("h", hb); a.putLong("seen", inv); }));
                }
            }
            yy += ch + 4;
        }
        PanelKit.kv(ctx, Component.translatable("tcgshop.ranch.earned"), PanelKit.money(d.getLong("earned")), x + 2, yy, w - 4, PanelKit.SOFT);
        yy += 14;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
