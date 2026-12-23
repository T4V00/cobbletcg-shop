package dev.tcgshop.client.screen;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.masterball.api.card.CardInfo;
import dev.masterball.api.card.Rarity;
import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.TcgSounds;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.network.PackWatchPayloads;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import static dev.tcgshop.client.screen.Draw.*;

/**
 * 1.2 pack-opening spectator view: a read-only mirror of another player's opening (server: PackSpectators). It shows
 * the packs being torn one by one, then the same cards in the same order as the opener reveals them, and the group
 * summary. It never sends anything but "stop watching": there is nothing to take or click. It only opens over no screen
 * or the chat (review fix): a state that arrives while the player is busy in another screen is answered with UNWATCH.
 */
public class PackSpectateScreen extends Screen {
    private static String closedOpener = "";
    private static long closedAt;

    private final String opener;
    private int phase, pack, card, group;
    private List<ResourceLocation> ripped = List.of();
    private List<Integer> tiers = List.of();
    private List<List<ItemStack>> cards = List.of();
    private List<List<Long>> prices = List.of();
    private List<Boolean> damaged = List.of();
    /** PACKS phase: which packs the opener already tore. */
    private boolean[] torn = new boolean[0];
    private int tornCount;
    private String subtitle = "";
    private String endReason = "";
    private boolean ended;
    private double shownAt = -1, lastChange;
    private String lastKey = "";

    private PackSpectateScreen(String opener) {
        super(Component.translatable("tcgshop.watch.title", opener));
        this.opener = opener;
    }

    /** Client handler of PackWatchPayloads.State. */
    public static void handle(PackWatchPayloads.State s) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof PackSpectateScreen ps && ps.opener.equals(s.opener())) {
            ps.apply(s);
            return;
        }
        if (s.kind() != PackWatchPayloads.FULL) return;
        // a state that was already on its way when the view was closed must not reopen it, and the view never covers
        // another screen (your own opening, a container...): the server is told to stop sending
        boolean recentlyClosed = s.opener().equals(closedOpener) && System.currentTimeMillis() - closedAt < 1500;
        boolean free = mc.screen == null || mc.screen instanceof ChatScreen || mc.screen instanceof PackSpectateScreen;
        if (recentlyClosed || !free) {
            unwatch(s.opener());
            return;
        }
        PackSpectateScreen ps = new PackSpectateScreen(s.opener());
        ps.apply(s);
        mc.setScreen(ps);
    }

    private static void unwatch(String opener) {
        if (ClientPlatform.INSTANCE.canSend(PackWatchPayloads.Act.ID))
            ClientPlatform.INSTANCE.send(new PackWatchPayloads.Act(PackWatchPayloads.UNWATCH, 0, 0, opener.hashCode(), true));
    }

    private void apply(PackWatchPayloads.State s) {
        switch (s.kind()) {
            case PackWatchPayloads.FULL -> {
                ripped = s.ripped();
                tiers = s.tiers();
                cards = s.cards();
                prices = s.prices();
                subtitle = s.reason();
                torn = new boolean[ripped.size()];
                tornCount = 0;
                if (cards.isEmpty()) { // before the cut the damaged slot carries the packs already torn
                    for (int i = 0; i < torn.length && i < s.damaged().size(); i++) if (s.damaged().get(i)) { torn[i] = true; tornCount++; }
                    damaged = List.of();
                } else damaged = s.damaged();
                group = s.group();
                ended = false;
                progress(s.phase(), s.pack(), s.card());
            }
            case PackWatchPayloads.PROGRESS -> {
                if (s.phase() == PackWatchPayloads.PACKS && s.group() == group && s.pack() >= 0 && s.pack() < torn.length) {
                    torn[s.pack()] = true;
                    tornCount = Math.max(tornCount, s.card());
                }
                progress(s.phase(), s.pack(), s.card());
            }
            default -> {
                ended = true;
                endReason = s.reason();
            }
        }
    }

    private void progress(int ph, int pk, int cd) {
        phase = ph;
        pack = pk;
        card = cd;
        String key = group + ":" + ph + ":" + pk + ":" + cd;
        if (key.equals(lastKey)) return;
        lastKey = key;
        lastChange = now();
        ItemStack c = current();
        if (ph == PackWatchPayloads.REVEAL && !c.isEmpty()) {
            int tier = Rarity.of(c).tier;
            play(tier >= 3 ? TcgSounds.CARD_LEGENDARY : tier >= 2 ? TcgSounds.CARD_EPIC : tier >= 1 ? TcgSounds.CARD_RARE : TcgSounds.CARD_FLIP, 1f, 0.5f);
        } else if (ph == PackWatchPayloads.PACKS) play(pk >= 0 && pk < torn.length && torn[pk] ? TcgSounds.PACK_TEAR : TcgSounds.CARD_SLIDE, 1f, 0.5f);
    }

    private ItemStack current() {
        if (pack < 0 || pack >= cards.size()) return ItemStack.EMPTY;
        List<ItemStack> l = cards.get(pack);
        return card >= 0 && card < l.size() ? l.get(card) : ItemStack.EMPTY;
    }

    private long price(int p, int c) {
        if (p < 0 || p >= prices.size()) return 0;
        List<Long> l = prices.get(p);
        return c >= 0 && c < l.size() ? l.get(c) : 0;
    }

    private boolean ruined(int p) {
        return p >= 0 && p < damaged.size() && damaged.get(p);
    }

    @Override
    protected void init() {
        if (shownAt < 0) shownAt = now();
        addRenderableWidget(Button.builder(Component.translatable("tcgshop.watch.stop"), b -> onClose())
                .bounds(width - 92, 8, 84, 18).build());
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        super.removed();
        closedOpener = opener;
        closedAt = System.currentTimeMillis();
        unwatch(opener); // also after the end: the server then does not re-attach this view to the opener's next opening
    }

    @Override
    public void renderBackground(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xD80B0B14, 0xEE040408);
        ItemStack c = current();
        int col = phase == PackWatchPayloads.REVEAL && !c.isEmpty() ? Rarity.of(c).color : 0xFF303050;
        ctx.fillGradient(0, height / 2, width, height, 0x00000000, withAlpha(col, 0.16f));
    }

    @Override
    public void render(GuiGraphics ctx, int mouseX, int mouseY, float delta) {
        renderBackground(ctx, mouseX, mouseY, delta);
        double t = now();
        // header: who you are watching (an eye badge) and a "read-only" hint
        scaledCentered(ctx, Component.translatable("tcgshop.watch.title", opener), width / 2f, 10, 1.3f, 0xFFFFFFFF);
        ctx.drawCenteredString(font, Component.translatable("tcgshop.watch.readonly"), width / 2, 26, 0xFF8A90A8);
        int dot = (int) (t * 2) % 2 == 0 ? 0xFFFF4D4D : 0xFF802020;
        ctx.fill(10, 12, 16, 18, dot);
        ctx.drawString(font, Component.translatable("tcgshop.watch.live").withStyle(ChatFormatting.BOLD), 20, 11, 0xFFFF8080, false);
        switch (phase) {
            case PackWatchPayloads.PREPARING, PackWatchPayloads.PACKS -> renderPacks(ctx, t);
            case PackWatchPayloads.REVEAL -> renderReveal(ctx, t);
            default -> renderSummary(ctx, mouseX, mouseY);
        }
        if (ended) {
            int w = Math.min(width - 40, 300), x = (width - w) / 2, y = height - 64;
            ctx.fill(x, y, x + w, y + 40, 0xE0101018);
            ctx.renderOutline(x, y, w, 40, 0xFF5A6078);
            ctx.drawCenteredString(font, Component.translatable("tcgshop.watch.ended", opener).withStyle(ChatFormatting.BOLD), width / 2, y + 8, 0xFFFFFFFF);
            if (!endReason.isEmpty()) ctx.drawCenteredString(font, Component.translatable(endReason), width / 2, y + 22, 0xFFAAAAAA);
        }
        for (var child : children()) if (child instanceof Button b) b.render(ctx, mouseX, mouseY, delta);
    }

    private void renderPacks(GuiGraphics ctx, double t) {
        int n = ripped.size();
        if (n == 0) {
            ctx.drawCenteredString(font, Component.translatable("tcgshop.watch.waiting", opener), width / 2, height / 2, 0xFFAAAAAA);
            return;
        }
        int cols = n <= 20 ? Math.min(n, 5) : Math.min(20, (int) Math.ceil(Math.sqrt(n * 2.4))), rows = (n + cols - 1) / cols;
        float ph = Math.min((height - 110f) / rows - 10f, Math.min((width - 40f) / cols / PACK_RATIO - 10f, 190f));
        float pw = ph * PACK_RATIO, gap = Math.max(6f, pw * 0.12f);
        float totalH = rows * ph + (rows - 1) * gap, y0 = (height - totalH) / 2f + 8;
        float pulse = 0.5f + 0.5f * (float) Math.sin(t * 3);
        for (int i = 0; i < n; i++) {
            int r = i / cols, c = i % cols, inRow = Math.min(cols, n - r * cols);
            float rowX0 = (width - (inRow * pw + (inRow - 1) * gap)) / 2f;
            float x = rowX0 + c * (pw + gap), y = y0 + r * (ph + gap) + (float) Math.sin(t * 2 + i * 0.6) * 2;
            int tier = i < tiers.size() ? Mth.clamp(tiers.get(i), 0, 3) : 1;
            if (tier == 0) continue; // a pack that could not be opened
            Item item = CardInfo.item(ripped.get(i));
            if (i < torn.length && torn[i]) { // already torn: faded, with the tear line across the top
                pack(ctx, CardInfo.sealedTexture(ripped.get(i)), item == null ? ItemStack.EMPTY : new ItemStack(item), x, y, pw, ph, 0.4f);
                int ty = Math.round(y + ph * 0.16f);
                for (int k = 0; k < 8; k++) {
                    float sx = x + pw * k / 8f, ex = x + pw * (k + 1) / 8f;
                    int off = (k % 2 == 0) ? -1 : 1;
                    ctx.fill(Math.round(sx), ty + off, Math.round(ex), ty + off + 2, 0xDDFFFFFF);
                }
                continue;
            }
            int aura = tier == 3 ? 0xFFFFD34D : tier == 2 ? 0xFFC77DFF : 0xFFFFFFFF;
            if (tier >= 2) rays(ctx, x + pw / 2, y + ph / 2, ph * 0.8f, t * 15 + i * 20, aura, 0.06f + pulse * 0.05f, 12);
            glow(ctx, x + pw / 2, y + ph / 2, pw, ph, aura, tier >= 2 ? 0.25f + 0.2f * pulse : 0.08f);
            pack(ctx, CardInfo.sealedTexture(ripped.get(i)), item == null ? ItemStack.EMPTY : new ItemStack(item), x, y, pw, ph, 1f);
        }
        String dots = ".".repeat(1 + (int) (t * 3) % 3);
        int real = 0;
        for (int i = 0; i < n; i++) if (i >= tiers.size() || tiers.get(i) > 0) real++;
        Component label = real > 1 ? Component.translatable("tcgshop.watch.tearing_n", opener, tornCount, real) : Component.translatable("tcgshop.watch.tearing", opener);
        ctx.drawCenteredString(font, label.copy().append(dots), width / 2, height - 22, 0xFFCCCCCC);
    }

    private void renderReveal(GuiGraphics ctx, double t) {
        ItemStack c = current();
        if (c.isEmpty()) { renderSummary(ctx, -1, -1); return; }
        List<ItemStack> inPack = cards.get(pack);
        Rarity r = Rarity.of(c);
        float ch = Math.min(height * 0.56f, 240f), cw = ch * CARD_RATIO, cx = width / 2f, cy = height / 2f - 4;
        float enter = (float) easeOutBack(Mth.clamp((t - lastChange) / 0.35, 0, 1));
        // already revealed cards of this pack, small, on the left; the ones still face down on the right
        float sh = ch * 0.42f, sw = sh * CARD_RATIO;
        for (int k = 0; k < card; k++) {
            ItemStack o = inPack.get(k);
            float x = cx - cw / 2 - 16 - (card - k) * (sw * 0.55f) - sw / 2;
            cardFace(ctx, CardInfo.texture(CardInfo.id(o)), o, x, cy - sh / 2, sw, sh, 0.85f);
        }
        PoseStack m = ctx.pose();
        for (int k = inPack.size() - 1; k > card; k--) {
            m.pushPose();
            m.translate(cx + cw / 2 + 16 + (k - card) * (sw * 0.55f), cy, 0);
            cardBack(ctx, sw, sh, 0.85f, 0, t);
            m.popPose();
        }
        if (r.tier >= 2) rays(ctx, cx, cy, ch * 1.1f, t * 20, r.color, 0.12f, r.tier >= 3 ? 18 : 10);
        if (r.tier >= 1) glow(ctx, cx, cy, cw, ch, r.color, 0.35f);
        m.pushPose();
        m.translate(cx, cy + (1 - enter) * 24, 0);
        m.scale(enter, enter, 1);
        int x0 = Math.round(-cw / 2), y0 = Math.round(-ch / 2);
        ctx.fill(x0 + 3, y0 + 5, x0 + Math.round(cw) + 3, y0 + Math.round(ch) + 5, 0x73000000);
        cardFace(ctx, CardInfo.texture(CardInfo.id(c)), c, x0, y0, Math.round(cw), Math.round(ch), 1f);
        ctx.renderOutline(x0, y0, Math.round(cw), Math.round(ch), r.tier > 0 ? r.color : 0xFF202020);
        m.popPose();
        int ty = (int) (cy + ch / 2 + 8);
        ctx.drawCenteredString(font, c.getHoverName(), width / 2, ty, 0xFFFFFFFF);
        ctx.drawCenteredString(font, r.displayName(), width / 2, ty + 11, r.color);
        if (ruined(pack)) ctx.drawCenteredString(font, Component.translatable("tcgshop.watch.ruined"), width / 2, ty + 22, 0xFFFF6B6B);
        else ctx.drawCenteredString(font, Component.literal(PriceService.format(price(pack, card))), width / 2, ty + 22, 0xFFFFD34D);
        int opened = 0;
        for (List<ItemStack> l : cards) if (!l.isEmpty()) opened++;
        String counter = (opened > 1 ? Component.translatable("tcgshop.open.reveal_pack", pack + 1, cards.size()).getString() + "  ·  " : "")
                + (card + 1) + " / " + inPack.size();
        ctx.drawCenteredString(font, counter, width / 2, 40, 0xAAFFFFFF);
    }

    private void renderSummary(GuiGraphics ctx, int mouseX, int mouseY) {
        List<Integer> shown = new ArrayList<>();
        long total = 0;
        for (int i = 0; i < cards.size(); i++) {
            if (cards.get(i).isEmpty()) continue;
            shown.add(i);
            if (!ruined(i)) for (int k = 0; k < cards.get(i).size(); k++) total += price(i, k);
        }
        scaledCentered(ctx, Component.translatable("tcgshop.watch.summary", opener), width / 2f, 44, 1.2f, 0xFFFFFFFF);
        if (!subtitle.isEmpty()) ctx.drawCenteredString(font, Component.translatable(subtitle), width / 2, 60, 0xFFAAB4D0); // e.g. a box opening: best pulls only
        else ctx.drawCenteredString(font, Component.translatable("tcgshop.open.total", PriceService.format(total)), width / 2, 60, 0xFFFFD34D);
        if (shown.isEmpty()) return;
        int top = 76, bottom = height - (ended ? 70 : 12);
        int perRow = 0;
        for (int i : shown) perRow = Math.max(perRow, cards.get(i).size());
        float rowH = Math.min(84, Math.max(30, (bottom - top) / (float) shown.size()));
        float chh = rowH - 6, cww = chh * CARD_RATIO;
        if (cww * perRow + 8 * perRow > width - 30) { cww = (width - 30f) / perRow - 8; chh = cww / CARD_RATIO; }
        ItemStack hovered = ItemStack.EMPTY;
        long hoveredPrice = 0;
        for (int r = 0; r < shown.size(); r++) {
            int i = shown.get(r);
            float y = top + r * rowH;
            if (y + chh > bottom) break;
            List<ItemStack> l = cards.get(i);
            float x = (width - l.size() * (cww + 8)) / 2f;
            for (int k = 0; k < l.size(); k++) {
                ItemStack st = l.get(k);
                float cx = x + k * (cww + 8);
                cardFace(ctx, CardInfo.texture(CardInfo.id(st)), st, cx, y, cww, chh, ruined(i) ? 0.35f : 1f);
                Rarity rr = Rarity.of(st);
                ctx.renderOutline(Math.round(cx), Math.round(y), Math.round(cww), Math.round(chh), ruined(i) ? 0xFFB02020 : rr.tier > 0 ? rr.color : 0xFF202020);
                Hotspots.add(ctx, cx, y, cww, chh); // 2.3.0: controller: tooltip cards
                if (mouseX >= cx && mouseX < cx + cww && mouseY >= y && mouseY < y + chh) { hovered = st; hoveredPrice = price(i, k); }
            }
        }
        if (!hovered.isEmpty()) {
            Rarity rr = Rarity.of(hovered);
            ctx.renderComponentTooltip(font, List.of(hovered.getHoverName(), rr.displayName().copy().withColor(rr.color & 0xFFFFFF),
                    Component.literal(PriceService.format(hoveredPrice)).withColor(0xFFD34D)), mouseX, mouseY);
        }
    }

    private void play(SoundEvent sound, float pitch, float volume) {
        if (minecraft == null && Minecraft.getInstance() == null) return;
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch, volume));
    }

    private static double now() {
        return System.nanoTime() / 1.0e9;
    }
}
