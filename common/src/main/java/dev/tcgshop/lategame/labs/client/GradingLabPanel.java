package dev.tcgshop.lategame.labs.client;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.grading.Grading;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.shop.ShopServer;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3 item 7) Empire app panel of your own grading company (server: lategame.labs.GradingLab). Tab «Lab»: the
 * certificate brand (name ‹ ›, colour chips and a preview of the slab label; saving the first brand is free, a change
 * later costs the rebrand fee), level and upgrade, renown, NPC jobs per day, expected net per day, the till and
 * «Collect». Tab «Grade now»: the ungraded, undamaged cards of your inventory (main slots and off hand); click to select
 * (up to the batch size), «Grade now» pays the lab fee and grades them at once with the reveal animation.
 */
public final class GradingLabPanel implements EmpirePanel {
    private static final String SYS = "gradinglab";
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private final Set<Integer> sel = new LinkedHashSet<>();
    private int tab, brand, color;
    private double scroll;

    @Override
    public void onEnter(CompoundTag data) {
        tab = 0;
        scroll = 0;
        brand = data.getInt("brand");
        color = data.getInt("color");
        sel.clear();
    }

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    static long fee(long value, CompoundTag d) {
        long base = d.getLong("feeBase") + Math.round(Math.max(0, value) * d.getDouble("feePct"));
        return Math.max(0, Math.round(base * d.getDouble("disc")));
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.lab.grading.summary", d.getString("brandName"), d.getInt("lvl"), d.getInt("maxLvl")),
                x + 2, y + 4, PanelKit.TEXT, false);
        long till = d.getLong("till");
        int bw = 96;
        PanelKit.button(ctx, sink, x + w - bw, y, bw, 15, Component.translatable("tcgshop.lab.collect", PanelKit.money(till)), mx, my, till > 0, PanelKit.GREEN, y, y + 15,
                () -> PanelKit.act(SYS, "collect", null));
        PanelKit.tabs(ctx, sink, x, y + 18, w, new Component[]{Component.translatable("tcgshop.lab.tab.lab"), Component.translatable("tcgshop.lab.tab.grade")},
                tab, mx, my, i -> { tab = i; scroll = 0; });
        int top = y + 36, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int content = tab == 0 ? lab(ctx, d, x, top, w, bottom, mx, my, sink) : gradeNow(ctx, d, x, top, w, bottom, mx, my, sink);
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, content, bottom - top);
    }

    private int lab(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        int yy = top - (int) scroll;
        long wallet = d.getLong("wallet");
        int n = Math.max(1, d.getInt("brands"));
        int[] colors = d.getIntArray("colors");
        brand = Math.floorMod(brand, n);
        if (colors.length > 0) color = Math.floorMod(color, colors.length);
        // brand card
        PanelKit.card(ctx, x, yy, w, 62, 0x88FFD34D);
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.lab.brand"), x + 5, yy + 4, PanelKit.MUTED, false);
        String player = d.getString("player");
        ListTag names = d.getList("names", net.minecraft.nbt.Tag.TAG_STRING), codes = d.getList("codes", net.minecraft.nbt.Tag.TAG_STRING);
        String name = brand < names.size() ? names.getString(brand) : player, code = brand < codes.size() ? codes.getString(brand) : "?";
        int rgb = colors.length == 0 ? 0xFFFFFF : colors[color];
        int ax = x + 5, ay = yy + 15;
        PanelKit.button(ctx, sink, ax, ay, 14, 14, Component.literal("‹"), mx, my, true, 0xFF3A3F5C, top, bottom, () -> brand = Math.floorMod(brand - 1, n));
        Ui.text(ctx, Component.literal(Ui.ellipsis(name, w - 60)), ax + 16, ay + 2, w - 46, 10, 0xFF000000 | rgb, true);
        PanelKit.button(ctx, sink, x + w - 19, ay, 14, 14, Component.literal("›"), mx, my, true, 0xFF3A3F5C, top, bottom, () -> brand = Math.floorMod(brand + 1, n));
        int cx = x + 5;
        for (int i = 0; i < colors.length; i++) {
            int ci = i, sx = cx + i * 14;
            Ui.rounded(ctx, sx, yy + 32, 12, 10, 3, 0xFF000000 | colors[i]);
            if (i == color) Ui.roundedOutline(ctx, sx - 1, yy + 31, 14, 12, 3, 0xFFFFFFFF);
            PanelKit.clipped(sink, sx, yy + 32, 12, 10, top, bottom, () -> color = ci);
            if (Math.min((yy + 32) + 10, bottom) > Math.max((yy + 32), top)) // 2.3.0: controller hotspot (visible part)
                dev.tcgshop.client.gamepad.Hotspots.add(ctx, sx, Math.max((yy + 32), top), 12, Math.min((yy + 32) + 10, bottom) - Math.max((yy + 32), top));
        }
        String preview = "[" + code + " 9.5]";
        ctx.drawString(PanelKit.font(), preview, x + w - 6 - PanelKit.font().width(preview), yy + 33, Grading.color(95), false);
        boolean branded = d.getBoolean("branded");
        boolean same = branded && brand == d.getInt("brand") && color == d.getInt("color");
        long cost = branded ? d.getLong("rebrand") : 0;
        Component lbl = same ? Component.translatable("tcgshop.lab.brand_current") : cost > 0 ? Component.translatable("tcgshop.lab.brand_change", PanelKit.money(cost))
                : Component.translatable("tcgshop.lab.brand_save");
        int b0 = brand, c0 = color;
        PanelKit.payButton(ctx, sink, arm, "brand", x + 5, yy + 45, w - 10, 14, lbl, cost, mx, my, !same && wallet >= cost, PanelKit.ACCENT, top, bottom,
                () -> PanelKit.act(SYS, "brand", t -> { t.putInt("brand", b0); t.putInt("color", c0); t.putLong("seen", cost); }));
        yy += 66;
        // level, renown and business
        int lvl = d.getInt("lvl"), max = d.getInt("maxLvl");
        PanelKit.card(ctx, x, yy, w, 92, 0x553A6FD8);
        int ky = yy + 5, kw = w - 10;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.level"), lvl + "/" + max, x + 5, ky, kw, PanelKit.GOLD);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.fee_now"), "-" + Math.round((1 - d.getDouble("disc")) * 100) + "%", x + 5, ky, kw, PanelKit.GOOD);
        ky += 11;
        double ren = d.getDouble("renown");
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.renown"), String.valueOf(Math.round(ren)), x + 5, ky, kw, PanelKit.CYAN);
        Ui.progress(ctx, x + 5, ky + 9, kw, 3, (float) (ren / 100.0), PanelKit.CYAN);
        ky += 14;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.npc_jobs"), String.valueOf(d.getLong("jobs")), x + 5, ky, kw, PanelKit.TEXT);
        ky += 11;
        long exp = d.getLong("exp");
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.expected"), (exp < 0 ? "-" : "") + PanelKit.money(Math.abs(exp)), x + 5, ky, kw, exp >= 0 ? PanelKit.GOOD : PanelKit.BAD);
        ky += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.lab.till"), PanelKit.money(d.getLong("till")) + " / " + PanelKit.money(d.getLong("cap")), x + 5, ky, kw, PanelKit.TEXT);
        ky += 11;
        long up = d.getLong("up");
        if (up >= 0) PanelKit.payButton(ctx, sink, arm, "up", x + 5, ky, kw, 14, Component.translatable("tcgshop.lab.upgrade", lvl + 1, PanelKit.money(up)), up, mx, my,
                wallet >= up, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "upgrade", t -> t.putLong("seen", up)));
        else PanelKit.button(ctx, sink, x + 5, ky, kw, 14, Component.translatable("tcgshop.lab.max_level"), mx, my, false, PanelKit.ACCENT, top, bottom, () -> {});
        yy += 96;
        PanelKit.small(ctx, Component.translatable("tcgshop.lab.grading.stats", d.getLong("own"), d.getLong("npc"), PanelKit.money(d.getLong("earned"))), x + 2, yy, w - 4, PanelKit.MUTED);
        yy += 10;
        Component info = Component.translatable("tcgshop.lab.grading.info", Math.round(d.getDouble("decay") * 1000) / 10.0 + "%", d.getInt("tillDays"));
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4);
        return yy + (int) scroll - top;
    }

    private int gradeNow(GuiGraphics ctx, CompoundTag d, int x, int top, int w, int bottom, int mx, int my, UpgradesPanel.Sink sink) {
        Player pl = Minecraft.getInstance().player;
        if (pl == null) return 0;
        List<Integer> slots = new ArrayList<>();
        for (int i = 0; i <= Grading.RESTORE_OFFHAND_SLOT; i++) {
            if (!Grading.restoreSlot(i)) continue;
            ItemStack st = pl.getInventory().getItem(i);
            if (CardInfo.isCard(st) && !Grading.isGraded(st) && !Grading.isDamaged(st)) slots.add(i);
        }
        sel.retainAll(slots);
        int batch = Math.max(1, d.getInt("batch"));
        int yy = top - (int) scroll;
        Component info = Component.translatable("tcgshop.lab.grade.intro", d.getString("brandName"), batch);
        PanelKit.wrap(ctx, info, x + 2, yy, w - 4, PanelKit.SOFT, Integer.MAX_VALUE);
        yy += PanelKit.wrapHeight(info, w - 4) + 3;
        if (slots.isEmpty()) {
            PanelKit.wrap(ctx, Component.translatable("tcgshop.lab.grade.empty"), x + 2, yy, w - 4, PanelKit.MUTED, Integer.MAX_VALUE);
            return yy + 12 + (int) scroll - top;
        }
        long fee = 0;
        for (int s : sel) fee += fee(ShopServer.priceOf(pl.getInventory().getItem(s).copyWithCount(1), 1.0), d);
        long total = fee, wallet = d.getLong("wallet");
        int half = (w - 4) / 2;
        PanelKit.button(ctx, sink, x, yy, half, 15, Component.translatable("tcgshop.lab.grade.all", Math.min(batch, slots.size())), mx, my, true, 0xFF3A3F5C, top, bottom, () -> {
            sel.clear();
            for (int s : slots) if (sel.size() < batch) sel.add(s);
        });
        PanelKit.button(ctx, sink, x + half + 4, yy, half, 15, Component.translatable("tcgshop.lab.grade.none"), mx, my, !sel.isEmpty(), 0xFF3A3F5C, top, bottom, sel::clear);
        yy += 18;
        List<Integer> chosen = new ArrayList<>(sel);
        PanelKit.payButton(ctx, sink, arm, "grade", x, yy, w, 16, sel.isEmpty() ? Component.translatable("tcgshop.lab.grade.pick")
                        : Component.translatable("tcgshop.lab.grade.go", sel.size(), PanelKit.money(total)), total, mx, my, !sel.isEmpty() && wallet >= total, PanelKit.ACCENT, top, bottom,
                () -> {
                    int[] arr = chosen.stream().mapToInt(Integer::intValue).toArray();
                    ListTag ids = new ListTag();
                    for (int s : arr) ids.add(StringTag.valueOf(CardInfo.id(pl.getInventory().getItem(s)).toString()));
                    PanelKit.act(SYS, "grade", t -> { t.putIntArray("slots", arr); t.put("ids", ids); t.putLong("seen", total); });
                    sel.clear();
                });
        yy += 20;
        int rh = 26;
        for (int s : slots) {
            if (yy + rh >= top && yy <= bottom) {
                ItemStack st = pl.getInventory().getItem(s);
                boolean on = sel.contains(s);
                PanelKit.card(ctx, x, yy, w, rh - 3, on ? 0xFFB07CFF : 0x443A3F5C);
                int th = rh - 7, tw = Math.round(th * Draw.CARD_RATIO);
                Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, x + 4, yy + 2, tw, th, 1f);
                ctx.drawString(PanelKit.font(), Ui.ellipsis(st.getHoverName().getString(), w - tw - 80), x + tw + 9, yy + 4, 0xFFFFFFFF, false);
                long value = ShopServer.priceOf(st.copyWithCount(1), 1.0);
                PanelKit.small(ctx, Component.translatable("tcgshop.lab.grade.row", PanelKit.money(value), st.getCount()), x + tw + 9, yy + 14, w - tw - 80, PanelKit.MUTED);
                String f = PanelKit.money(fee(value, d));
                ctx.drawString(PanelKit.font(), f, x + w - 6 - PanelKit.font().width(f), yy + 8, PanelKit.GOLD, false);
                PanelKit.clipped(sink, x, yy, w, rh - 3, top, bottom, () -> { if (!sel.remove(s) && sel.size() < batch) sel.add(s); });
                if (Math.min(yy + (rh - 3), bottom) > Math.max(yy, top)) // 2.3.0: controller hotspot (visible part)
                    dev.tcgshop.client.gamepad.Hotspots.add(ctx, x, Math.max(yy, top), w, Math.min(yy + (rh - 3), bottom) - Math.max(yy, top));
            }
            yy += rh;
        }
        return yy + (int) scroll - top;
    }
}
