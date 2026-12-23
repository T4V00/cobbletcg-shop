package dev.tcgshop.duel.quests.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.duel.quests.QuestPayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 1.8.0 (Phase 4, item 18): the League app "Quests" tab. Left: duel pass (tier, XP bar, next rewards), season reward
 * preview, first win of the day, Easy AI count and Dex bonus. Right: daily and weekly quests with progress. Read only:
 * every reward is paid by the server as it is earned. Data from {@link QuestPayloads.Sync}, refreshed every 5 s while open.
 */
public final class QuestsPanel {
    public static final QuestsPanel INSTANCE = new QuestsPanel();

    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;
    private static final int PASS = 0xFFB983FF, DONE = 0xFF6BE07B, TEXT = 0xFFE4E8F4;

    @Nullable private static CompoundTag data;
    private static boolean registered;
    private long lastRequest;

    private QuestsPanel() {}

    /** 1.8.0: the client receiver is registered on first use (both loaders accept late client receivers). */
    private static void ensureReceiver() {
        if (registered) return;
        registered = true;
        ClientPlatform.INSTANCE.receive(QuestPayloads.Sync.ID, p -> Minecraft.getInstance().execute(() -> data = p.data()));
    }

    private void request() {
        ensureReceiver();
        long now = System.currentTimeMillis();
        if (now - lastRequest < 5000) return;
        lastRequest = now;
        if (!ClientPlatform.INSTANCE.canSend(QuestPayloads.Act.ID)) return;
        CompoundTag d = new CompoundTag();
        d.putString("a", "sync");
        ClientPlatform.INSTANCE.send(new QuestPayloads.Act(d));
    }

    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mouseX, int mouseY) {
        request();
        Font tr = Minecraft.getInstance().font;
        CompoundTag s = data;
        if (s == null) {
            Ui.text(ctx, Component.translatable("tcgshop.quests.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        ctx.enableScissor(x, y, x + w, y + h);
        int lw = Math.max(120, Math.min(170, w * 2 / 5));
        left(ctx, tr, s, x, y, lw, h);
        int rx = x + lw + 6, rw = w - lw - 6;
        int cy = y;
        cy = section(ctx, tr, Component.translatable("tcgshop.quests.daily", hoursLeft()),
                s.getList("daily", Tag.TAG_COMPOUND), rx, cy, rw);
        cy += 4;
        section(ctx, tr, Component.translatable("tcgshop.quests.weekly", s.getInt("weekDays")), s.getList("weekly", Tag.TAG_COMPOUND), rx, cy, rw);
        ctx.disableScissor();
    }

    private static int hoursLeft() {
        java.time.ZonedDateTime n = java.time.ZonedDateTime.now(java.time.ZoneOffset.UTC);
        return 24 - n.getHour();
    }

    private static void left(GuiGraphics ctx, Font tr, CompoundTag s, int x, int y, int w, int h) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
        int ix = x + 7, iw = w - 14, cy = y + 6;
        ctx.drawString(tr, Component.translatable("tcgshop.quests.pass").withStyle(ChatFormatting.BOLD), ix, cy, PASS, true);
        cy += 12;
        int tier = s.getInt("tier"), max = s.getInt("maxTier"), xp = s.getInt("xp"), from = s.getInt("tierFrom"), to = s.getInt("tierTo");
        ctx.drawString(tr, Component.translatable("tcgshop.quests.tier", tier, max), ix, cy, TEXT, false);
        cy += 11;
        float f = tier >= max ? 1f : (xp - from) / (float) Math.max(1, to - from);
        Ui.progress(ctx, ix, cy, iw, 6, f, PASS);
        cy += 8;
        ctx.drawString(tr, Ui.ellipsis(tier >= max ? Component.translatable("tcgshop.quests.pass_done").getString()
                : Component.translatable("tcgshop.quests.xp_bar", xp - from, to - from).getString(), iw), ix, cy, Ui.MUTED, false);
        cy += 12;
        ListTag next = s.getList("next", Tag.TAG_COMPOUND);
        if (!next.isEmpty()) {
            ctx.drawString(tr, Component.translatable("tcgshop.quests.next"), ix, cy, Ui.MUTED, false);
            cy += 10;
            for (int i = 0; i < next.size(); i++) {
                CompoundTag c = next.getCompound(i);
                String k = c.getString("k");
                Component r = k.equals("money") ? Component.literal(PriceService.format(c.getLong("m")))
                        : Component.translatable("tcgshop.quests.r_" + k);
                String line = c.getInt("t") + ". " + r.getString();
                ctx.drawString(tr, Ui.ellipsis(line, iw), ix + 4, cy, k.equals("cosmetic") ? Ui.GOLD : TEXT, false);
                cy += 10;
            }
        }
        cy += 4;
        Component rank = Component.translatable("tcgshop.league.rank." + s.getInt("rank"));
        cy = para(ctx, tr, Component.translatable("tcgshop.quests.season", s.getString("season"), s.getInt("seasonDays")), ix, cy, iw, 0xFF6BC5FF);
        cy = para(ctx, tr, Component.translatable("tcgshop.quests.rank_reward", rank, PriceService.format(s.getLong("rankMoney")), s.getInt("rankPacks")),
                ix, cy, iw, TEXT);
        cy = para(ctx, tr, Component.translatable("tcgshop.quests.ranked_need", s.getInt("ranked"), s.getInt("rankedMin")), ix, cy, iw,
                s.getInt("ranked") >= s.getInt("rankedMin") ? DONE : Ui.MUTED);
        if (s.contains("rankedOppsMin")) // 1.8.0: distinct League opponents needed for the season reward
            cy = para(ctx, tr, Component.translatable("tcgshop.quests.ranked_opps", s.getInt("rankedOpps"), s.getInt("rankedOppsMin")), ix, cy, iw,
                    s.getInt("rankedOpps") >= s.getInt("rankedOppsMin") ? DONE : Ui.MUTED);
        cy += 3;
        cy = para(ctx, tr, Component.translatable(s.getBoolean("firstWin") ? "tcgshop.quests.first_win_done" : "tcgshop.quests.first_win_ready"),
                ix, cy, iw, s.getBoolean("firstWin") ? Ui.MUTED : Ui.GOLD);
        cy = para(ctx, tr, Component.translatable("tcgshop.quests.easy", s.getInt("easy"), s.getInt("easyCap")), ix, cy, iw, Ui.MUTED);
        para(ctx, tr, Component.translatable("tcgshop.quests.dex", s.getInt("dex"), s.getInt("dexXp")), ix, cy, iw, s.getInt("dex") > 0 ? DONE : Ui.MUTED);
    }

    private static int para(GuiGraphics ctx, Font tr, Component t, int x, int y, int w, int color) {
        for (var line : tr.split(t, w)) {
            ctx.drawString(tr, line, x, y, color, false);
            y += 10;
        }
        return y + 1;
    }

    private static int section(GuiGraphics ctx, Font tr, Component title, ListTag qs, int x, int y, int w) {
        ctx.drawString(tr, title.copy().withStyle(ChatFormatting.BOLD), x, y, 0xFFFFFFFF, true);
        y += 12;
        for (int i = 0; i < qs.size(); i++) {
            CompoundTag q = qs.getCompound(i);
            int rh = 24;
            boolean done = q.getBoolean("done");
            Ui.roundedGradient(ctx, x, y, w, rh, 6, SURF2, SURF);
            Ui.roundedOutline(ctx, x, y, w, rh, 6, done ? 0xFF2F7A3E : LINE);
            Component text = Component.translatable("tcgshop.quests.k." + q.getString("k"), q.getInt("target"), argName(q.getString("k"), q.getString("arg")));
            ctx.drawString(tr, Ui.ellipsis((done ? "✔ " : "") + text.getString(), w - 12), x + 6, y + 3, done ? DONE : TEXT, false);
            int target = Math.max(1, q.getInt("target")), prog = Math.min(target, q.getInt("prog"));
            int bw = Math.max(30, w - 110);
            Ui.progress(ctx, x + 6, y + 14, bw, 5, done ? 1f : prog / (float) target, done ? DONE : 0xFF4FB4FF);
            ctx.drawString(tr, prog + "/" + target, x + 10 + bw, y + 13, Ui.MUTED, false);
            String rew = "+" + q.getInt("xp") + " XP · " + PriceService.format(q.getLong("money"));
            ctx.drawString(tr, rew, x + w - 6 - tr.width(rew), y + 13, Ui.GOLD, false);
            y += rh + 3;
        }
        return y;
    }

    private static Component argName(String kind, String arg) {
        return switch (kind) {
            case "win_type" -> Component.translatable("tcgshop.quests.type." + arg);
            case "win_level" -> Component.translatable("tcgshop.quests.level." + arg);
            case "win_format" -> Component.translatable("tcgshop.quests.format." + arg);
            default -> Component.literal(arg);
        };
    }
}
