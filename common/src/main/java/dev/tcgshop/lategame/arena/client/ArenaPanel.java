package dev.tcgshop.lategame.arena.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.lategame.compete.client.CompeteClientKit;
import dev.tcgshop.lategame.empire.client.EmpirePanel;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.lategame.peak.client.PeakClientKit;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 1.3 (C5 item 22) Empire app panel of the Cobbledome arena (server: lategame.arena.CobbledomeArena): the booked show
 * (play your match / showdown under way) or the three shows with the audience and revenue they would bring at the chosen
 * ticket price, the arena upgrades and the totals.
 */
public final class ArenaPanel implements EmpirePanel {
    private static final String SYS = "arena";
    private static final ItemStack[] ICONS = {new ItemStack(Items.ARMOR_STAND), new ItemStack(Items.IRON_SWORD), new ItemStack(Items.NETHERITE_SWORD)};
    private final PanelKit.Arm arm = new PanelKit.Arm();
    private double scroll;
    private int ticket = 1;

    @Override
    public void scroll(double v) {
        scroll -= v * 20;
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, CompoundTag d, UpgradesPanel.Sink sink) {
        int top = y, bottom = y + h;
        ctx.enableScissor(x, top, x + w, bottom);
        int yy = top - (int) scroll;
        long now = PeakClientKit.now(d), wallet = d.getLong("wallet");
        boolean dome = d.getBoolean("dome");
        yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.arena.info"), x, yy, w, PanelKit.SOFT);
        if (!dome) yy = CompeteClientKit.note(ctx, Component.translatable("tcgshop.arena.need_dome"), x, yy, w, 0xAAFF9F6B, PanelKit.WARN);
        PanelKit.kv(ctx, Component.translatable("tcgshop.arena.hype"), CompeteClientKit.mult(d.getInt("hype")), x + 2, yy, w - 4, PanelKit.GOLD);
        yy += 14;
        yy = titleMatch(ctx, sink, d, x, yy, w, mx, my, top, bottom); // 2.3.0 (story)
        int show = d.getInt("show");
        if (show >= 0) {
            Component left = PeakClientKit.left(now, d.getLong("due"));
            Component lt = left == null ? Component.literal("-") : left;
            yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.arena.booked", Component.translatable("tcgshop.arena.show." + show)), x, yy, w);
            PanelKit.kv(ctx, Component.translatable("tcgshop.arena.audience"), String.format("%,d", d.getInt("showAud")), x + 2, yy, w - 4, PanelKit.TEXT);
            yy += 11;
            PanelKit.kv(ctx, Component.translatable("tcgshop.arena.base"), PanelKit.money(d.getLong("base")), x + 2, yy, w - 4, PanelKit.GOLD);
            yy += 13;
            if (show == 0) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.arena.showdown_on", lt), x, yy, w, PanelKit.GOOD);
            else {
                long[] wm = d.getLongArray("winMult"), lm = d.getLongArray("loseMult");
                yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.arena.match_due", lt, CompeteClientKit.mult(show < wm.length ? wm[show] : 100),
                        CompeteClientKit.mult(show < lm.length ? lm[show] : 100), d.getInt("noShow")), x, yy, w, PanelKit.SOFT);
                boolean playing = d.getBoolean("playing");
                PanelKit.button(ctx, sink, x + 4, yy, w - 8, 16, Component.translatable("tcgshop.arena.play"), mx, my, !playing && left != null, PanelKit.GREEN, top, bottom,
                        () -> PanelKit.act(SYS, "play", null));
                yy += 20;
                if (playing) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.compete.playing"), x, yy, w, PanelKit.WARN);
            }
        } else {
            Component cool = PeakClientKit.left(now, d.getLong("next"));
            if (cool != null) yy = CompeteClientKit.text(ctx, Component.translatable("tcgshop.arena.cooldown", cool), x, yy, w, PanelKit.WARN);
            long[] tk = d.getLongArray("ticket");
            Component[] tabs = new Component[3];
            for (int i = 0; i < 3; i++) tabs[i] = Component.translatable("tcgshop.arena.ticket." + i, PanelKit.money(i < tk.length ? tk[i] : 0));
            PanelKit.tabs(ctx, sink, x, yy, w, tabs, ticket, mx, my, i -> ticket = i);
            yy += 18;
            long[] cost = d.getLongArray("cost"), rev = d.getLongArray("rev"), wm = d.getLongArray("winMult"), lm = d.getLongArray("loseMult");
            int[] aud = d.getIntArray("aud");
            for (int i = 0; i < 3 && i < cost.length; i++) {
                if (yy + 56 >= top && yy <= bottom) {
                    PanelKit.card(ctx, x, yy, w, 54, 0x553A3F5C);
                    ctx.renderItem(ICONS[i], x + 4, yy + 4);
                    ctx.drawString(PanelKit.font(), Ui.ellipsis(Component.translatable("tcgshop.arena.show." + i).getString(), w - 30), x + 24, yy + 4, PanelKit.GOLD, false);
                    int k = i * 3 + ticket;
                    PanelKit.small(ctx, Component.translatable("tcgshop.arena.row", String.format("%,d", k < aud.length ? aud[k] : 0), PanelKit.money(k < rev.length ? rev[k] : 0)),
                            x + 24, yy + 14, w - 28, PanelKit.TEXT);
                    PanelKit.small(ctx, i == 0 ? Component.translatable("tcgshop.arena.row_showdown")
                                    : Component.translatable("tcgshop.arena.row_match", CompeteClientKit.mult(i < wm.length ? wm[i] : 100), CompeteClientKit.mult(i < lm.length ? lm[i] : 100)),
                            x + 24, yy + 23, w - 28, PanelKit.SOFT);
                    long price = cost[i];
                    int sh = i, tkt = ticket;
                    PanelKit.payButton(ctx, sink, arm, "book" + i + "_" + ticket, x + 4, yy + 35, w - 8, 15, Component.translatable("tcgshop.arena.book", PanelKit.money(price)), price,
                            mx, my, dome && cool == null && wallet >= price, PanelKit.ACCENT, top, bottom,
                            () -> PanelKit.act(SYS, "book", a -> { a.putInt("show", sh); a.putInt("ticket", tkt); a.putLong("seen", price); }));
                }
                yy += 58;
            }
        }
        // ---- upgrades
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.arena.upgrades"), x, yy + 2, w);
        int seats = d.getInt("seats");
        int[] cap = d.getIntArray("seatCap");
        long[] sp = d.getLongArray("seatPrice");
        PanelKit.kv(ctx, Component.translatable("tcgshop.arena.seats", seats), String.format("%,d", seats < cap.length ? cap[seats] : 0), x + 2, yy, w - 4, PanelKit.TEXT);
        yy += 12;
        if (seats < 3 && seats < sp.length) {
            long price = sp[seats];
            int lv = seats + 1;
            PanelKit.payButton(ctx, sink, arm, "seat", x + 4, yy, w - 8, 15, Component.translatable("tcgshop.arena.seat_buy", lv, String.format("%,d", lv < cap.length ? cap[lv] : 0),
                    PanelKit.money(price)), price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom,
                    () -> PanelKit.act(SYS, "seat", a -> { a.putInt("lv", lv); a.putLong("seen", price); }));
            yy += 19;
        }
        yy = extra(ctx, sink, d, "screen", Component.translatable("tcgshop.arena.screen", d.getInt("screenHype")), d.getLong("screenPrice"), wallet, x, yy, w, mx, my, top, bottom);
        yy = extra(ctx, sink, d, "boxes", Component.translatable("tcgshop.arena.boxes", d.getInt("boxesShare")), d.getLong("boxesPrice"), wallet, x, yy, w, mx, my, top, bottom);
        PanelKit.kv(ctx, Component.translatable("tcgshop.arena.totals", d.getInt("shows")), PanelKit.money(d.getLong("earned")), x + 2, yy + 2, w - 4, PanelKit.GOLD);
        yy += 16;
        ctx.disableScissor();
        scroll = PanelKit.clampScroll(scroll, yy + (int) scroll - top, bottom - top);
    }

    /**
     * 2.3.0 (story): the Title Match against Don Cobbledome (server: story.TitleMatch). Hidden with the story off; shows
     * the two requirements while locked, the challenge button once open, and the title once won.
     */
    private int titleMatch(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, int x, int yy, int w, int mx, int my, int top, int bottom) {
        String why = d.getString("tWhy");
        if (!d.contains("tWhy") || why.equals("story_off") || why.equals("disabled")) return yy;
        yy = CompeteClientKit.header(ctx, Component.translatable("tcgshop.story.arena.title"), x, yy, w);
        if (why.equals("champion")) return CompeteClientKit.text(ctx, Component.translatable("tcgshop.story.arena.champion"), x, yy, w, PanelKit.GOOD) + 4;
        boolean dome = d.getBoolean("tDone"); // 2.6.0: every chapter done
        int badges = d.getInt("tBadges");
        PanelKit.kv(ctx, Component.translatable("tcgshop.story.arena.req_dome"), dome ? "\u2714" : "\u2718", x + 2, yy, w - 4, dome ? PanelKit.GOOD : PanelKit.WARN);
        yy += 11;
        PanelKit.kv(ctx, Component.translatable("tcgshop.story.arena.req_badges"), badges + "/" + dev.tcgshop.story.StoryLogic.CREDENTIAL_BADGES, x + 2, yy, w - 4,
                badges >= dev.tcgshop.story.StoryLogic.CREDENTIAL_BADGES ? PanelKit.GOOD : PanelKit.WARN);
        yy += 13;
        boolean open = why.isEmpty() || why.equals("wait");
        if (open) yy = CompeteClientKit.text(ctx, Component.translatable(why.isEmpty() ? "tcgshop.story.arena.ready" : "tcgshop.story.arena.wait"), x, yy, w, PanelKit.SOFT);
        boolean playing = d.getBoolean("tPlaying");
        PanelKit.button(ctx, sink, x + 4, yy, w - 8, 16, Component.translatable("tcgshop.story.arena.play"), mx, my, why.isEmpty() && !playing, PanelKit.GREEN, top, bottom,
                () -> PanelKit.act(SYS, "title", null));
        return yy + 22;
    }

    private int extra(GuiGraphics ctx, UpgradesPanel.Sink sink, CompoundTag d, String key, Component label, long price, long wallet, int x, int yy, int w, int mx, int my,
                      int top, int bottom) {
        if (d.getBoolean(key)) {
            PanelKit.kv(ctx, label, "✔", x + 2, yy, w - 4, PanelKit.GOOD);
            return yy + 12;
        }
        PanelKit.payButton(ctx, sink, arm, key, x + 4, yy, w - 8, 15, label.copy().append(" · " + PanelKit.money(price)), price, mx, my, wallet >= price, PanelKit.ACCENT, top, bottom,
                () -> PanelKit.act(SYS, key, a -> a.putLong("seen", price)));
        return yy + 19;
    }
}
