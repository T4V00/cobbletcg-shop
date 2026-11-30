package dev.tcgshop.lategame.worlds.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

/**
 * 1.3 (C5 item 58) Empire app panel of the world championship (server: lategame.worlds.WorldChampionship): this year's
 * championship (when it opens and closes), registration, the bracket of rounds with their rivals and the prize ladder,
 * this year's champions and your titles.
 */
public final class WorldsPanel implements EmpirePanel {
    private static final String SYS = "worlds";
    private static final String[] LEVEL = {"easy", "normal", "hard", "champion"};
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
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.worlds.info"), x, yy, w, PanelKit.SOFT);
        long year = d.getLong("year"), day = d.getLong("day"), open = d.getLong("openDay"), close = d.getLong("closeDay");
        boolean isOpen = d.getBoolean("open");
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.worlds.year", year + 1), x, yy, w);
        yy = CompeteClientKit.text(ctx, isOpen ? Component.translatable("tcgshop.worlds.open_now", close - day)
                : Component.translatable("tcgshop.worlds.opens", open, open - day), x, yy, w, isOpen ? PanelKit.GOOD : PanelKit.TEXT);
        int rating = d.getInt("rating"), min = d.getInt("minRating");
        PanelKit.kv(ctx, Component.translatable("tcgshop.worlds.rating", min), String.valueOf(rating), x + 2, yy, w - 4, rating >= min ? PanelKit.GOOD : PanelKit.BAD);
        yy += 14;
        long fee = d.getLong("fee");
        int[] lv = d.getIntArray("levels");
        long[] pm = d.getLongArray("prizeMult");
        ListTag rivals = d.getList("rivals", Tag.TAG_STRING);
        boolean reg = d.getBoolean("reg");
        int won = reg ? d.getInt("won") : 0;
        boolean out = reg && d.getBoolean("out");
        if (!reg) {
            PanelKit.payButton(ctx, sink, arm, "reg", x + 4, yy, w - 8, 16, Component.translatable("tcgshop.worlds.register", PanelKit.money(fee)), fee, mx, my,
                    rating >= min && d.getLong("wallet") >= fee, PanelKit.ACCENT, top, bottom, () -> PanelKit.act(SYS, "register", a -> a.putLong("seen", fee)));
            yy += 20;
        } else {
            yy = CompeteClientKit.text(ctx, Component.translatable(out ? "tcgshop.worlds.status_out" : won >= lv.length ? "tcgshop.worlds.status_champ" : "tcgshop.worlds.status_in",
                    won, lv.length), x, yy, w, out ? PanelKit.BAD : won >= lv.length ? PanelKit.GOLD : PanelKit.GOOD);
        }
        // bracket
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.worlds.bracket"), x, yy + 2, w);
        for (int i = 0; i < lv.length; i++) {
            if (yy + 20 >= top && yy <= bottom) {
                boolean done = reg && i < won, cur = reg && !out && i == won && won < lv.length;
                PanelKit.card(ctx, x, yy, w, 18, done ? 0xAA6BE07B : cur ? 0xAAFFD34D : 0x553A3F5C);
                String rv = i < rivals.size() ? rivals.getString(i) : "?";
                String lvl = Component.translatable("tcgshop.worlds.level." + LEVEL[Math.max(0, Math.min(3, lv[i]))]).getString();
                ctx.drawString(PanelKit.font(), Ui.ellipsis((i + 1) + ". " + rv + " · " + lvl, w - 70), x + 6, yy + 5, done ? PanelKit.GOOD : PanelKit.TEXT, false);
                String prize = i + 1 < pm.length ? PanelKit.money(fee * pm[i + 1] / 100) : "";
                ctx.drawString(PanelKit.font(), prize, x + w - 6 - PanelKit.font().width(prize), yy + 5, PanelKit.GOLD, false);
            }
            yy += 20;
        }
        if (reg && !out && won < lv.length) {
            boolean playing = d.getBoolean("playing");
            PanelKit.button(ctx, sink, x + 4, yy, w - 8, 16, Component.translatable("tcgshop.worlds.play", won + 1), mx, my, isOpen && !playing, PanelKit.GREEN, top, bottom,
                    () -> PanelKit.act(SYS, "play", null));
            yy += 20;
            if (!isOpen) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.worlds.wait_open"), x, yy, w, PanelKit.WARN);
            if (playing) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.compete.playing"), x, yy, w, PanelKit.WARN);
        }
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.worlds.prize_note", d.getInt("rep")), x, yy, w, PanelKit.MUTED);
        // champions
        ListTag champs = d.getList("champs", Tag.TAG_STRING);
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.worlds.champions", year + 1), x, yy + 2, w);
        if (champs.isEmpty()) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.worlds.no_champ"), x, yy, w, PanelKit.MUTED);
        for (int i = 0; i < champs.size(); i++) {
            ctx.drawString(PanelKit.font(), Ui.ellipsis("★ " + champs.getString(i), w - 8), x + 4, yy, PanelKit.GOLD, false);
            yy += 11;
        }
        ListTag titles = d.getList("titles", Tag.TAG_INT);
        if (!titles.isEmpty()) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < titles.size(); i++) b.append(i > 0 ? ", " : "").append(titles.getInt(i));
            yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.worlds.titles", b.toString()), x, yy + 2, w, PanelKit.GOLD);
        }
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }
}
