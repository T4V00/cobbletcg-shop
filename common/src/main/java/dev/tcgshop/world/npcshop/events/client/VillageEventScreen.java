package dev.tcgshop.world.npcshop.events.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.tcgshop.TcgShop;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/**
 * 2.2.0: the event card a village shopkeeper shows while the shop hosts a competitive event (server:
 * VillageEvents.cardData). Header in the format's own look (Pocket Cup: the digital ice-cyan/violet tile with round
 * corners; Standard Open: printed gold on deep red; Expanded Masters: violet and gold), the 3-round bracket (opponent,
 * archetype, AI level as skulls, won / next / lost), the prize pool (the row the player has reached is lit), the fee,
 * the player's Village Cups, and the action: [Register &amp; Play], [Play round N], [Last Chance] + [Take prize],
 * [Shop] (the keeper's Store) and [Close]. Everything is laid out in a fixed 372 x 236 panel, scaled down to fit small
 * windows (mouse coordinates are mapped back).
 */
public class VillageEventScreen extends Screen {
    private static final int W = 372, H = 236;
    private static final ResourceLocation SKULLS = tex("skulls"), NODES = tex("bracket");

    private static ResourceLocation tex(String n) {
        return ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "textures/gui/vevent/" + n + ".png");
    }

    private record Opp(String name, String deck, int level) {}

    private enum State { OPEN, PLAY, IN_MATCH, RETRY, CHAMPION, OUT }

    private final int keeper;
    private final String format;
    private final boolean pocket, lastChance, box, bank, table, reg;
    private final long fee, retryFee, balance, left;
    private final long[] prizes;
    private final int wins, entrants;
    private final int[] cups;
    private final List<Opp> opps = new ArrayList<>(3);
    private final State state;
    private final int accent, accent2;
    private final ResourceLocation emblem;
    // built once (no per-frame allocation of components in render)
    private final Component fmtName, rules, hosted, endsLine, pill, statusLine, recordLine, deckHint, placeHint, elimHint, sneakHint, entrantsLine;
    private boolean sent;
    private float scale = 1f;
    private int ox, oy;

    public VillageEventScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.vevent.title"));
        keeper = d.getInt("k");
        format = d.getString("fmt");
        pocket = "pocket".equals(format);
        fee = d.getLong("fee");
        retryFee = d.getLong("retryFee");
        lastChance = d.getBoolean("lastChance");
        box = d.getBoolean("box");
        long[] p = d.getLongArray("prizes");
        prizes = p.length == 3 ? p : new long[3];
        left = d.getLong("left");
        bank = d.getBoolean("bank");
        balance = d.getLong("balance");
        table = d.getBoolean("table");
        reg = d.getBoolean("reg");
        wins = d.getInt("wins");
        entrants = d.getInt("entrants");
        int[] c = d.getIntArray("cups");
        cups = c.length >= 3 ? c : new int[3];
        ListTag ol = d.getList("opp", Tag.TAG_COMPOUND);
        for (int i = 0; i < ol.size(); i++) {
            CompoundTag o = ol.getCompound(i);
            opps.add(new Opp(o.getString("n"), o.getString("dn"), o.getInt("l")));
        }
        boolean lost = d.getBoolean("lost"), retried = d.getBoolean("retried"), paidOut = d.getBoolean("paidOut"), inMatch = d.getBoolean("inMatch");
        if (!reg) state = State.OPEN;
        else if (inMatch) state = State.IN_MATCH;
        else if (wins >= 3) state = State.CHAMPION;
        else if (lost && !retried && lastChance && !paidOut) state = State.RETRY;
        else if (lost || paidOut) state = State.OUT;
        else state = State.PLAY;
        accent = pocket ? 0xFF7FD8FF : "expanded".equals(format) ? 0xFFB07CFF : 0xFFE8B730;
        accent2 = pocket ? 0xFFB98CFF : "expanded".equals(format) ? 0xFFE8B730 : 0xFFD9343A;
        emblem = tex(switch (format) { case "pocket" -> "pocket"; case "expanded" -> "expanded"; default -> "standard"; });
        fmtName = Component.translatable("tcgshop.vevent.format." + format);
        rules = Component.translatable("tcgshop.vevent.rules." + format);
        hosted = Component.translatable("tcgshop.vevent.hosted", Component.translatable(d.getString("shop")), d.getString("keeper"));
        long hours = left / 1000;
        endsLine = hours >= 1 ? Component.translatable("tcgshop.vevent.ends", hours) : Component.translatable("tcgshop.vevent.ends_soon");
        pill = Component.translatable(pocket ? "tcgshop.vevent.pill.pocket" : "tcgshop.vevent.pill.tcg");
        statusLine = switch (state) {
            case OPEN -> Component.translatable("tcgshop.vevent.state.open");
            case PLAY -> Component.translatable("tcgshop.vevent.state.progress", wins, 3);
            case IN_MATCH -> Component.translatable("tcgshop.vevent.state.in_match");
            case RETRY -> Component.translatable("tcgshop.vevent.state.retry", wins);
            case CHAMPION -> Component.translatable("tcgshop.vevent.state.champion");
            case OUT -> Component.translatable("tcgshop.vevent.state.out", wins);
        };
        recordLine = Component.translatable("tcgshop.vevent.record", cups[0], cups[1], cups[2]);
        deckHint = Component.translatable(pocket ? "tcgshop.vevent.hint.deck.pocket" : "tcgshop.vevent.hint.deck.paper",
                Component.translatable("tcgshop.ptcg.format." + format));
        placeHint = Component.translatable(table ? "tcgshop.vevent.hint.table" : "tcgshop.vevent.hint.phone");
        elimHint = Component.translatable(lastChance ? "tcgshop.vevent.hint.elim" : "tcgshop.vevent.hint.elim_no_retry");
        sneakHint = Component.translatable("tcgshop.vevent.hint.sneak");
        entrantsLine = Component.translatable("tcgshop.vevent.entrants", entrants);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private void layout() {
        scale = Math.min(1f, Math.min((width - 8f) / W, (height - 8f) / H));
        ox = Math.round((width - W * scale) / 2f);
        oy = Math.round((height - H * scale) / 2f);
    }

    private int mx(double x) { return (int) Math.floor((x - ox) / scale); }

    private int my(double y) { return (int) Math.floor((y - oy) / scale); }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xB0101018, 0xD0050508);
        layout();
        int mx = mx(mouseX), my = my(mouseY);
        var m = ctx.pose();
        m.pushPose();
        m.translate(ox, oy, 0);
        m.scale(scale, scale, 1);
        double t = (System.currentTimeMillis() % 100_000L) / 1000.0;
        drawPanel(ctx, t);
        drawHeader(ctx, t);
        drawBracket(ctx, mx, my);
        drawPrizes(ctx);
        drawFooter(ctx, mx, my);
        m.popPose();
    }

    // ------------------------------------------------------------------ panel + header

    private void drawPanel(GuiGraphics ctx, double t) {
        int r = pocket ? 12 : 5;
        Ui.rounded(ctx, -3, -3, W + 6, H + 6, r + 3, Draw.withAlpha(accent, 0.18f + 0.06f * (float) Math.sin(t * 2.2)));
        Ui.roundedGradient(ctx, 0, 0, W, H, r, pocket ? 0xFF16203A : 0xFF241A1C, pocket ? 0xFF0C1022 : 0xFF120C0E);
        if (pocket) { // the "digital" pixel grid of the Pocket look
            for (int x = 6; x < W - 6; x += 12) ctx.fill(x, 48, x + 1, H - 6, 0x0D7FD8FF);
            for (int y = 54; y < H - 6; y += 12) ctx.fill(6, y, W - 6, y + 1, 0x0DB98CFF);
        } else { // printed card stock: a thin inner gold frame
            Ui.outline(ctx, 4, 4, W - 8, H - 8, Draw.withAlpha(accent, 0.35f));
        }
        Ui.roundedOutline(ctx, 0, 0, W, H, r, Draw.withAlpha(accent, 0.9f));
    }

    private void drawHeader(GuiGraphics ctx, double t) {
        int r = pocket ? 12 : 5, hh = 46;
        Ui.roundedGradient(ctx, 1, 1, W - 2, hh, r, Ui.darken(accent, pocket ? 40 : 70), Ui.darken(accent2, pocket ? 70 : 95));
        // moving sheen across the header
        int sx = (int) ((t * 60) % (W + 80)) - 40;
        for (int i = 0; i < 18; i++) {
            int x = sx + i;
            if (x > 4 && x < W - 4) ctx.fill(x, 3, x + 1, hh - 1, Draw.withAlpha(0xFFFFFFFF, 0.05f * (1 - Math.abs(i - 9) / 9f)));
        }
        ctx.fill(1, hh, W - 1, hh + 1, Draw.withAlpha(accent, 0.8f));
        Draw.texture(ctx, emblem, 8, 4, 40, 40, 1f);
        var m = ctx.pose();
        m.pushPose();
        m.translate(54, 7, 0);
        m.scale(1.45f, 1.45f, 1);
        ctx.drawString(font, fmtName.copy().withStyle(ChatFormatting.BOLD), 0, 0, 0xFFFFFFFF, true);
        m.popPose();
        ctx.drawString(font, Ui.ellipsis(hosted.getString(), W - 54 - 86), 54, 22, 0xFFE8E2D6, false);
        PanelKitSmall.small(ctx, rules, 54, 34, W - 54 - 86, Ui.brighten(accent, 40));
        // format pill + time left (right side)
        int pw = font.width(pill) + 12, px = W - pw - 8;
        if (pocket) {
            Ui.roundedGradient(ctx, px, 7, pw, 13, 6, 0xFF7FD8FF, 0xFFB98CFF);
            Ui.roundedOutline(ctx, px, 7, pw, 13, 6, 0xFFFFFFFF);
            ctx.drawString(font, pill, px + 6, 10, 0xFF10142A, false);
        } else {
            Ui.rounded(ctx, px, 7, pw, 13, 2, 0xFF1A1206);
            Ui.outline(ctx, px, 7, pw, 13, 0xFFE8B730);
            ctx.drawString(font, pill, px + 6, 10, 0xFFE8B730, false);
        }
        int ew = font.width(endsLine);
        ctx.drawString(font, endsLine, W - 8 - ew, 25, left < 2000 ? 0xFFFF8A80 : 0xFFF2EEE6, true);
        PanelKitSmall.smallRight(ctx, entrantsLine, W - 8, 37, 0xFFB8BED6);
    }

    // ------------------------------------------------------------------ bracket

    private void drawBracket(GuiGraphics ctx, int mx, int my) {
        int x = 10, y = 54, w = 206;
        ctx.drawString(font, Component.translatable("tcgshop.vevent.bracket").withStyle(ChatFormatting.BOLD), x, y, accent, false);
        int rowH = 34;
        for (int i = 0; i < 3; i++) {
            int ry = y + 12 + i * (rowH + 3), round = i + 1;
            Opp o = i < opps.size() ? opps.get(i) : new Opp("?", "", 3);
            int node = nodeState(round); // 0 won, 1 current, 2 lost, -1 locked
            boolean hot = node == 1;
            int bg1 = hot ? Ui.darken(accent, 95) : 0xFF22263A, bg2 = hot ? Ui.darken(accent, 120) : 0xFF181B29;
            Ui.roundedGradient(ctx, x, ry, w, rowH, pocket ? 7 : 3, bg1, bg2);
            Ui.roundedOutline(ctx, x, ry, w, rowH, pocket ? 7 : 3, hot ? Draw.withAlpha(accent, 0.95f) : node == 0 ? 0xFF2F9A4A : node == 2 ? 0xFFC0303A : 0xFF3A3F58);
            // connector to the next round
            if (i < 2) ctx.fill(x + 13, ry + rowH, x + 15, ry + rowH + 3, node == 0 ? 0xFF2F9A4A : 0xFF3A3F58);
            if (node >= 0) blit(ctx, NODES, x + 6, ry + 9, 16, 16, 0, node * 16, 16, 16, 16, 48);
            else {
                Ui.rounded(ctx, x + 6, ry + 9, 16, 16, 8, 0xFF2A2E40);
                Ui.text(ctx, Component.literal(String.valueOf(round)), x + 6, ry + 9, 16, 16, 0xFF9A9AAE, false);
            }
            int tx = x + 28;
            PanelKitSmall.small(ctx, Component.translatable("tcgshop.vevent.round_label", round,
                    Component.translatable("tcgshop.ptcg.ai_name." + LEVELS[Mth.clamp(o.level(), 0, 4)])), tx, ry + 3, w - 40 - 50, 0xFFB8BED6);
            ctx.drawString(font, Ui.ellipsis(o.name(), w - 40 - 50), tx, ry + 11, 0xFFFFFFFF, true);
            String deck = o.deck().isEmpty() ? Component.translatable("tcgshop.vevent.deck_unknown").getString() : o.deck();
            PanelKitSmall.small(ctx, Component.literal(deck), tx, ry + 23, w - 36, pocket ? 0xFF9EE6FF : 0xFFFFD98A);
            // difficulty: skulls = AI level + 1
            int skulls = Mth.clamp(o.level() + 1, 1, 5);
            for (int s = 0; s < 5; s++) blit(ctx, SKULLS, x + w - 52 + s * 10, ry + 4, 9, 9, s < skulls ? 0 : 9, 0, 9, 9, 18, 9);
        }
    }

    private static final String[] LEVELS = dev.tcgshop.ptcg.PtcgDuels.LEVELS;

    /** 0 = won, 1 = the round to play now, 2 = lost there, -1 = not reached. */
    private int nodeState(int round) {
        if (!reg) return round == 1 ? 1 : -1;
        if (round <= wins) return 0;
        if (round == wins + 1) return state == State.RETRY || state == State.OUT ? 2 : state == State.CHAMPION ? 0 : 1;
        return -1;
    }

    private static void blit(GuiGraphics ctx, ResourceLocation tex, int x, int y, int w, int h, float u, float v, int uw, int vh, int tw, int th) {
        ctx.flush();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        ctx.blit(tex, x, y, w, h, u, v, uw, vh, tw, th);
    }

    // ------------------------------------------------------------------ prizes

    private void drawPrizes(GuiGraphics ctx) {
        int x = 226, y = 54, w = W - x - 10;
        ctx.drawString(font, Component.translatable("tcgshop.vevent.prizes").withStyle(ChatFormatting.BOLD), x, y, accent, false);
        String[] keys = {"tcgshop.vevent.prize.w3", "tcgshop.vevent.prize.w2", "tcgshop.vevent.prize.w1"};
        for (int i = 0; i < 3; i++) {
            int n = 3 - i, ry = y + 12 + i * 17;
            boolean lit = reg && wins >= n;
            boolean reached = reg && wins == n;
            int bg = reached ? Ui.darken(accent, 90) : 0xFF1E2130;
            Ui.rounded(ctx, x, ry, w, 15, pocket ? 5 : 2, bg);
            if (reached) Ui.roundedOutline(ctx, x, ry, w, 15, pocket ? 5 : 2, accent);
            if (n == 3) ctx.drawString(font, "\u2605", x + 4, ry + 4, 0xFFFFD34D, false);
            ctx.drawString(font, Component.translatable(keys[i]), x + (n == 3 ? 13 : 5), ry + 4, lit || reached ? 0xFFFFFFFF : 0xFFC9CCDA, false);
            String v = PriceService.format(prizes[n - 1]);
            ctx.drawString(font, v, x + w - 5 - font.width(v), ry + 4, n == 3 ? 0xFF7BE08F : 0xFFB8F0C4, false);
        }
        int ey = y + 12 + 3 * 17 + 1;
        PanelKitSmall.wrapSmall(ctx, Component.translatable(box ? "tcgshop.vevent.prize.extras" : "tcgshop.vevent.prize.extras_trophy"), x, ey, w, 0xFFFFD98A, 2);
        int fy = ey + 18;
        ctx.fill(x, fy, x + w, fy + 1, 0x403A3F58);
        kv(ctx, Component.translatable("tcgshop.vevent.fee"), PriceService.format(fee), x, fy + 5, w, 0xFFFFE58A);
        if (lastChance) kv(ctx, Component.translatable("tcgshop.vevent.retry_fee"), PriceService.format(retryFee), x, fy + 16, w, 0xFFD8B8FF);
        if (bank) kv(ctx, Component.translatable("tcgshop.vevent.balance"), PriceService.format(balance), x, fy + (lastChance ? 27 : 16), w,
                balance >= fee ? 0xFFB8F0C4 : 0xFFFF8A80);
    }

    private void kv(GuiGraphics ctx, Component k, String v, int x, int y, int w, int color) {
        ctx.drawString(font, Ui.ellipsis(k.getString(), w - font.width(v) - 6), x, y, 0xFF9A9FB8, false);
        ctx.drawString(font, v, x + w - font.width(v), y, color, false);
    }

    // ------------------------------------------------------------------ footer: status, hints, buttons

    private static final int BTN_Y = H - 26, BTN_H = 18;

    private void drawFooter(GuiGraphics ctx, int mx, int my) {
        int y = 186;
        ctx.fill(10, y - 4, W - 10, y - 3, 0x403A3F58);
        int col = switch (state) {
            case CHAMPION -> 0xFFFFD34D;
            case OUT -> 0xFFFF8A80;
            case RETRY -> 0xFFD8B8FF;
            case IN_MATCH -> 0xFF9EE6FF;
            default -> 0xFFF2EEE6;
        };
        ctx.drawString(font, Ui.ellipsis(statusLine.getString(), 206), 10, y, col, true);
        PanelKitSmall.smallRight(ctx, recordLine, W - 10, y + 1, 0xFFB8BED6);
        // the hints take turns every 4 seconds (deck, where you play, the elimination rule, the sneak shortcut)
        Component[] hints = state == State.OPEN || state == State.PLAY ? new Component[]{deckHint, placeHint, elimHint, sneakHint}
                : state == State.RETRY ? new Component[]{elimHint, sneakHint} : new Component[]{sneakHint};
        Component hint = hints[(int) ((System.currentTimeMillis() / 4000L) % hints.length)];
        PanelKitSmall.small(ctx, hint, 10, y + 11, W - 20, 0xFF9A9AAE);
        // buttons
        List<Btn> btns = buttons();
        int x = 10;
        for (Btn b : btns) {
            boolean hover = Ui.button(ctx, x, BTN_Y, b.w, BTN_H, b.label, mx, my, b.enabled && !sent, b.accent);
            if (hover && b.tip != null) tip = b.tip;
            x += b.w + 6;
        }
        if (tip != null) {
            ctx.renderTooltip(font, tip, mx, my - 6);
            tip = null;
        }
    }

    private Component tip;

    private record Btn(String action, Component label, int w, boolean enabled, int accent, Component tip) {}

    private List<Btn> buttons() {
        List<Btn> out = new ArrayList<>(4);
        boolean afford = !bank || balance >= fee, affordRetry = !bank || balance >= retryFee;
        switch (state) {
            case OPEN -> out.add(new Btn("register", Component.translatable("tcgshop.vevent.btn.register", PriceService.format(fee)), 150, bank && afford,
                    accent, !bank ? Component.translatable("tcgshop.sell.no_bank") : afford ? null : Component.translatable("tcgshop.vevent.msg.no_money", PriceService.format(fee))));
            case PLAY -> out.add(new Btn("play", Component.translatable("tcgshop.vevent.btn.play", wins + 1), 150, true, accent, null));
            case RETRY -> {
                out.add(new Btn("retry", Component.translatable("tcgshop.vevent.btn.retry", PriceService.format(retryFee)), 118, bank && affordRetry, 0xFFB98CFF,
                        affordRetry ? null : Component.translatable("tcgshop.vevent.msg.no_money", PriceService.format(retryFee))));
                out.add(new Btn("cashout", Component.translatable("tcgshop.vevent.btn.cashout", PriceService.format(prizes[Math.max(0, Math.min(2, wins - 1))] * (wins > 0 ? 1 : 0))),
                        96, true, 0xFF2F9A4A, null));
            }
            default -> { }
        }
        int used = 10;
        for (Btn b : out) used += b.w + 6;
        int rest = W - 10 - used, each = Math.max(50, (rest - 6) / 2);
        out.add(new Btn("shop", Component.translatable("tcgshop.vevent.btn.shop"), each, true, 0xFF3D7BD9, null));
        out.add(new Btn("close", Component.translatable("tcgshop.vevent.btn.close"), each, true, 0xFF555A70, null));
        return out;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && !sent) {
            layout();
            int mx = mx(mouseX), my = my(mouseY), x = 10;
            for (Btn b : buttons()) {
                if (Ui.in(mx, my, x, BTN_Y, b.w, BTN_H)) {
                    if (!b.enabled) return true;
                    click(b.action);
                    return true;
                }
                x += b.w + 6;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void click(String action) {
        if ("close".equals(action)) {
            onClose();
            return;
        }
        sent = true;
        if (minecraft != null) minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1f));
        VillageEventsClient.act(action, keeper);
        // every action ends this card: a match screen, the Store or the chat result follows
        onClose();
    }

    /** Small helpers (0.75 scale text) local to this screen. */
    private static final class PanelKitSmall {
        static void small(GuiGraphics ctx, Component text, int x, int y, int maxW, int color) {
            var m = ctx.pose();
            m.pushPose();
            m.translate(x, y, 0);
            m.scale(0.75f, 0.75f, 1);
            ctx.drawString(Ui.font(), Ui.ellipsis(text.getString(), (int) (maxW / 0.75f)), 0, 0, color, false);
            m.popPose();
        }

        static void smallRight(GuiGraphics ctx, Component text, int right, int y, int color) {
            int w = Math.round(Ui.font().width(text) * 0.75f);
            small(ctx, text, right - w, y, w + 4, color);
        }

        static void wrapSmall(GuiGraphics ctx, Component text, int x, int y, int w, int color, int maxLines) {
            var lines = Ui.font().split(text, (int) (w / 0.75f));
            var m = ctx.pose();
            m.pushPose();
            m.translate(x, y, 0);
            m.scale(0.75f, 0.75f, 1);
            for (int i = 0; i < lines.size() && i < maxLines; i++) ctx.drawString(Ui.font(), lines.get(i), 0, i * 10, color, false);
            m.popPose();
        }
    }
}
