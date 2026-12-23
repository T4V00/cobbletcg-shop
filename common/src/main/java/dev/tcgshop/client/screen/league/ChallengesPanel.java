package dev.tcgshop.client.screen.league;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.screen.CosmeticsPanel;
import dev.tcgshop.duel.Cosmetics;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.ptcg.challenge.ChallengePayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

/**
 * 1.8.0: the League "Challenges" rail tab. Top: this week's Challenger (name, your streak, ladder progress) and the
 * run in progress (score, Continue / Abandon). Below: every themed challenge (gyms, Elite Four, Team Rocket, Fossil
 * Week, rule challenges) with its fee, rewards, clears and a Start button. Data: League sync → cos.challenges
 * (ptcg/challenge/Challenges.json); buttons send ChallengePayloads.Act and the server re-checks everything.
 */
public final class ChallengesPanel {
    /** 2.2.1: phone surfaces; the day values, switched to the night palette at the start of each frame ({@link #nightFrame}). */
    private static int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;

    /** 2.2.1: night mode: this frame's surface colours (NightPalette PANEL / PANEL_ALT / BORDER; int writes only). */
    static void nightFrame() {
        SURF = dev.tcgshop.client.ui.NightMode.color(dev.tcgshop.client.ui.NightPalette.PANEL);
        SURF2 = dev.tcgshop.client.ui.NightMode.color(dev.tcgshop.client.ui.NightPalette.PANEL_ALT);
        LINE = dev.tcgshop.client.ui.NightMode.color(dev.tcgshop.client.ui.NightPalette.BORDER);
    }

    private static Font tr() { return Minecraft.getInstance().font; }

    private static JsonObject data(JsonObject L) {
        if (L == null || !L.has("cos")) return new JsonObject();
        JsonObject c = L.getAsJsonObject("cos");
        return c.has("challenges") ? c.getAsJsonObject("challenges") : new JsonObject();
    }

    private static void send(String action, String id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) mc.player.playSound(SoundEvents.UI_BUTTON_CLICK.value(), 0.6f, 1.2f);
        if (ClientPlatform.INSTANCE.canSend(ChallengePayloads.Act.ID)) ClientPlatform.INSTANCE.send(new ChallengePayloads.Act(action, id));
    }

    private static int gi(JsonObject o, String k) { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsInt() : 0; }

    private static long gl(JsonObject o, String k) { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsLong() : 0; }

    private static String gs(JsonObject o, String k) { return o != null && o.has(k) && !o.get(k).isJsonNull() ? o.get(k).getAsString() : ""; }

    private static boolean gb(JsonObject o, String k) { return o != null && o.has(k) && !o.get(k).isJsonNull() && o.get(k).getAsBoolean(); }

    /** Draws the tab; returns the new scroll. */
    public double render(GuiGraphics ctx, JsonObject L, int px, int py, int pw, int ph, int mx, int my, double scroll, CosmeticsPanel.AreaSink areas) {
        nightFrame(); // 2.2.1: night mode surfaces for this frame
        JsonObject d = data(L);
        int y = py + 2;
        // ---- Challenger of the week
        JsonObject ch = d.has("challenger") ? d.getAsJsonObject("challenger") : new JsonObject();
        Ui.roundGradient(ctx, px, y, pw - 4, 34, 0x40D94BC9, 0x202A1840);
        Ui.outline(ctx, px, y, pw - 4, 34, 0x88D94BC9);
        String chName = gs(ch, "name");
        Component head = chName.isEmpty() ? Component.translatable("tcgshop.challenges.no_challenger")
                : Component.translatable("tcgshop.challenges.challenger", Component.literal(chName).withStyle(ChatFormatting.LIGHT_PURPLE),
                Component.translatable("tcgshop.challenger." + gs(ch, "id") + ".epithet"));
        ctx.drawString(tr(), Ui.ellipsis(head.getString(), pw - 12), px + 5, y + 4, 0xFFFFFFFF, false);
        ctx.drawString(tr(), Ui.ellipsis(Component.translatable("tcgshop.challenges.streak", gi(ch, "streak"), gi(ch, "best"), gi(ch, "beaten"), gi(ch, "total")).getString(), pw - 12),
                px + 5, y + 14, 0xFFFFB347, false);
        Component hint = gb(ch, "beatenWeek") ? Component.translatable("tcgshop.challenges.beaten_week")
                : Component.translatable("tcgshop.challenges.find", PriceService.format(gl(ch, "fee")), PriceService.format(gl(ch, "prize")));
        ctx.drawString(tr(), Ui.ellipsis(hint.getString(), pw - 12), px + 5, y + 24, 0xFF9AA0B8, false);
        y += 38;
        // ---- run in progress
        if (d.has("run")) {
            JsonObject r = d.getAsJsonObject("run");
            Ui.roundGradient(ctx, px, y, pw - 4, 34, 0x4026A65A, 0x2026A65A);
            Ui.outline(ctx, px, y, pw - 4, 34, 0x8843C463);
            String id = gs(r, "id");
            Component title = r.has("challenger") ? Component.translatable("tcgshop.challenge.challenger.name", gs(r, "challenger"))
                    : Component.translatable("tcgshop.challenge." + id + ".name");
            String opp = gb(r, "literal") ? gs(r, "opponent") : Component.translatable(gs(r, "opponent")).getString();
            ctx.drawString(tr(), Ui.ellipsis(Component.translatable("tcgshop.challenges.run", title).getString(), pw - 120), px + 5, y + 4, 0xFF8FF0A8, false);
            ctx.drawString(tr(), Ui.ellipsis(Component.translatable("tcgshop.challenges.run_score", gi(r, "stage") + 1, gi(r, "stages"),
                    gi(r, "wins"), gi(r, "losses"), gi(r, "bestOf"), opp).getString(), pw - 120), px + 5, y + 16, 0xFFDDE3F0, false);
            boolean playing = gb(r, "playing");
            int bx = px + pw - 112;
            Ui.button(ctx, bx, y + 8, 54, 16, Component.translatable(playing ? "tcgshop.challenges.playing" : "tcgshop.challenges.continue"), mx, my, !playing, 0xFF2E9E5A);
            if (!playing) areas.add(bx, y + 8, 54, 16, () -> send("continue", ""));
            Ui.button(ctx, bx + 58, y + 8, 50, 16, Component.translatable("tcgshop.challenges.abandon"), mx, my, !playing, 0xFFB83A3A);
            if (!playing) areas.add(bx + 58, y + 8, 50, 16, () -> send("abandon", ""));
            y += 38;
        }
        // ---- themed challenges
        JsonArray list = d.has("list") ? d.getAsJsonArray("list") : new JsonArray();
        if (list.isEmpty()) {
            ctx.drawString(tr(), Component.translatable("tcgshop.challenges.empty"), px + 5, y + 4, Ui.MUTED, false);
            return 0;
        }
        boolean hasRun = d.has("run");
        int rowH = 36, top = y, viewH = py + ph - top;
        scroll = Mth.clamp(scroll, 0, Math.max(0, list.size() * rowH - viewH));
        ctx.enableScissor(px, top, px + pw, top + viewH);
        int i = 0;
        for (JsonElement el : list) {
            JsonObject c = el.getAsJsonObject();
            int ry = top + i++ * rowH - (int) scroll;
            if (ry + rowH < top || ry > top + viewH) continue;
            String id = gs(c, "id"), why = gs(c, "why");
            int color = gi(c, "color") | 0xFF000000, clears = gi(c, "clears");
            boolean done = clears > 0;
            Ui.roundGradient(ctx, px, ry, pw - 6, rowH - 3, done ? 0x3326A65A : SURF2, done ? 0x2226A65A : SURF);
            Ui.outline(ctx, px, ry, pw - 6, rowH - 3, done ? 0x6643C463 : LINE);
            ctx.fill(px + 1, ry + 1, px + 4, ry + rowH - 4, color);
            String name = Component.translatable("tcgshop.challenge." + id + ".name").getString();
            if (done) name = "✔ " + name + (clears > 1 ? " ×" + clears : "");
            ctx.drawString(tr(), Ui.ellipsis(name, pw - 90), px + 8, ry + 3, done ? 0xFF8FF0A8 : 0xFFFFFFFF, false);
            Component info = Component.translatable("tcgshop.challenges.info", Component.translatable("tcgshop.challenges.type." + gs(c, "type")),
                    Component.translatable("tcgshop.challenges.format." + gs(c, "format")), gi(c, "stages"), gi(c, "bestOf"), PriceService.format(gl(c, "fee")));
            ctx.drawString(tr(), Ui.ellipsis(info.getString(), pw - 90), px + 8, ry + 13, 0xFF9AA0B8, false);
            ctx.drawString(tr(), Ui.ellipsis(rewards(c, done).getString(), pw - 90), px + 8, ry + 23, 0xFFFFD34D, false);
            int bx = px + pw - 76;
            if (!why.isEmpty()) Ui.text(ctx, Component.translatable(why), bx, ry + 10, 68, 12, 0xFFFF8A80, false);
            else {
                boolean ok = !hasRun;
                Ui.button(ctx, bx, ry + 8, 66, 16, Component.translatable("tcgshop.challenges.start"), mx, my, ok, color);
                if (ok) {
                    int y0 = Math.max(ry + 8, top), y1 = Math.min(ry + 24, top + viewH);
                    if (y1 > y0) areas.add(bx, y0, 66, y1 - y0, () -> send("start", id));
                }
            }
        }
        ctx.disableScissor();
        return scroll;
    }

    private static Component rewards(JsonObject c, boolean done) {
        if (done) return Component.translatable("tcgshop.challenges.reward_repeat", PriceService.format(gl(c, "repeat")));
        StringBuilder cos = new StringBuilder();
        if (c.has("cosmetics"))
            for (JsonElement k : c.getAsJsonArray("cosmetics")) {
                if (cos.length() > 0) cos.append(", ");
                cos.append(Component.translatable(Cosmetics.nameKey(k.getAsString())).getString());
            }
        return Component.translatable("tcgshop.challenges.reward", PriceService.format(gl(c, "money")), gi(c, "points"), cos.toString());
    }
}
