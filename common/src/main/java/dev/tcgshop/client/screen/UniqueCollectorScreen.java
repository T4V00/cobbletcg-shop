package dev.tcgshop.client.screen;

import dev.masterball.api.platform.Platform;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.network.UiPayloads;
import dev.tcgshop.pricing.PriceService;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

/**
 * 1.0 onboarding: the unique collector's one-time offer. Shows the card he likes, its market value and his offer, with
 * Accept / Decline. The server revalidates everything (UniqueCollectorEntity.answer).
 * 1.2 overhaul: a bigger card (right-click = zoom), how many copies you own, a "good for you / fair / good for them" meter
 * (his money against the card's value) and a confirmation summary before accepting.
 */
public class UniqueCollectorScreen extends Screen {
    private final int id;
    private final ItemStack card;
    private final long offer, value;
    private final double opened = System.nanoTime() / 1e9;
    private int[] acceptRect, declineRect, cardRect;
    private final CardZoom zoom = new CardZoom();
    private final TradeSummary summary = new TradeSummary();

    public UniqueCollectorScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.onb.collector.title"));
        Minecraft mc = Minecraft.getInstance();
        id = d.getInt("id");
        card = mc.level == null || !d.contains("card") ? ItemStack.EMPTY
                : ItemStack.parse(mc.level.registryAccess(), d.get("card")).orElse(ItemStack.EMPTY);
        offer = d.getLong("offer");
        value = d.getLong("value");
        OwnedBadge.refresh(); // 1.2: how many copies of that card you own
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private Component npcName() {
        Minecraft mc = Minecraft.getInstance();
        Entity e = mc.level == null ? null : mc.level.getEntity(id);
        return e != null ? e.getDisplayName() : Component.translatable("tcgshop.onb.collector.name");
    }

    @Override
    public void render(GuiGraphics ctx, int mx0, int my0, float delta) {
        boolean blocked = zoom.isOpen() || summary.isOpen();
        int mx = blocked ? -1000 : mx0, my = blocked ? -1000 : my0;
        double t = System.nanoTime() / 1e9;
        float in = (float) Mth.clamp((t - opened) / 0.35, 0, 1);
        ctx.fillGradient(0, 0, width, height, 0x90101018, 0xC0080810);
        int w = Math.min(330, width - 20), h = Math.min(height - 10, 236), x = (width - w) / 2, y = (height - h) / 2;
        ctx.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x66000000);
        Ui.roundGradient(ctx, x, y, w, h, 0xF0262A20, 0xF0141610);
        Ui.roundGradient(ctx, x, y, w, 22, 0xFF8A7A3A, 0xFF5A4A1E);
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.onb.collector.title").withStyle(ChatFormatting.BOLD), x + w / 2f, y + 7, 1f, 0xFFFFFFFF);
        // the card he likes
        int ch = Math.min(150, h - 86), cw = Math.round(ch * Draw.CARD_RATIO), cx = x + 14, cy = y + 30;
        cardRect = new int[]{cx, cy, cw, ch};
        Draw.glow(ctx, cx + cw / 2f, cy + ch / 2f, cw * 1.4f, ch * 1.2f, Ui.GOLD, (0.25f + 0.1f * (float) Math.sin(t * 2.5)) * in);
        if (!card.isEmpty()) Draw.cardFace(ctx, CardInfo.texture(CardInfo.id(card)), card, cx, cy, cw, ch, in);
        Ui.outline(ctx, cx, cy, cw, ch, 0xFFFFFFFF);
        if (!blocked && !card.isEmpty()) Hotspots.add(ctx, cx, cy, cw, ch); // 2.3.0: controller hotspot (tooltip, X = zoom)
        if (in >= 1) OwnedBadge.draw(ctx, card, cx, cy, cw); // 1.2: how many copies you own
        // text
        int tx = cx + cw + 14, tw = x + w - 12 - tx, ty = y + 30;
        ctx.drawString(font, npcName().copy().withStyle(ChatFormatting.YELLOW), tx, ty, 0xFFFFFFFF);
        ty += 13;
        for (var l : font.split(Component.translatable("tcgshop.onb.collector.ask").withStyle(ChatFormatting.ITALIC), tw)) {
            ctx.drawString(font, l, tx, ty, 0xFFDDD6C8);
            ty += 10;
        }
        ty += 4;
        Component name = Component.literal(Ui.ellipsis(card.isEmpty() ? "?" : card.getHoverName().getString(), tw)).withStyle(ChatFormatting.GOLD);
        ctx.drawString(font, name, tx, ty, 0xFFFFFFFF);
        ty += 14;
        ctx.drawString(font, Component.translatable("tcgshop.onb.collector.value", PriceService.format(value)), tx, ty, 0xFFB8B8C8);
        ty += 12;
        ctx.drawString(font, Component.translatable("tcgshop.onb.collector.offer", PriceService.format(offer)).withStyle(ChatFormatting.BOLD), tx, ty, Ui.GOLD);
        ty += 16;
        if (!card.isEmpty()) { // 1.2: his money against the card's value
            dev.tcgshop.trade.TradeMeter.Verdict v = TradeSummary.meter(ctx, tx, ty, Math.max(40, tw - 4), value, offer, 0, false);
            ctx.drawString(font, Component.translatable("tcgshop.tmeter." + v.key), tx, ty + 10, TradeSummary.color(v), false);
            ctx.drawString(font, Ui.ellipsis(OwnedBadge.line(card).getString(), tw), tx, ty + 22, OwnedBadge.owned(card) > 1 ? 0xFF6BE07B : 0xFFFFB347, false);
        }
        if (Ui.in(mx, my, cx, cy, cw, ch) && !card.isEmpty())
            ctx.renderComponentTooltip(font, java.util.List.of(card.getHoverName(), Component.translatable("tcgshop.zoom.hint").withStyle(ChatFormatting.DARK_GRAY)), mx, my);
        // note + buttons
        int ny = y + h - 52;
        for (var l : font.split(Component.translatable("tcgshop.onb.collector.once"), w - 24)) {
            ctx.drawCenteredString(font, l, x + w / 2, ny, 0xFF8A8478);
            ny += 10;
        }
        int bw = (w - 30) / 2, by = y + h - 26;
        acceptRect = new int[]{x + 10, by, bw, 18};
        declineRect = new int[]{x + 20 + bw, by, bw, 18};
        Ui.button(ctx, acceptRect[0], by, bw, 18, Component.translatable("tcgshop.onb.collector.accept_btn"), mx, my, !card.isEmpty(), 0xFF3A9A4A);
        Ui.button(ctx, declineRect[0], by, bw, 18, Component.translatable("tcgshop.onb.collector.decline_btn"), mx, my, true, 0xFF8A1F1F);
        if (summary.isOpen()) Hotspots.cover(); // 2.3.0: the summary covers the screen: no controller targets underneath
        summary.render(ctx, width, height, mx0, my0);
        if (zoom.isOpen()) Hotspots.cover(); // 2.3.0: the zoomed card covers the screen: no controller targets underneath
        zoom.render(ctx, width, height, mx0, my0);
    }

    private void send(String action) {
        CompoundTag d = new CompoundTag();
        d.putInt("id", id);
        d.putString("action", action);
        ClientPlatform.INSTANCE.send(new UiPayloads.Act("unique_collector", d));
        onClose();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == org.lwjgl.glfw.GLFW.GLFW_KEY_ESCAPE && (zoom.isOpen() || summary.isOpen())) {
            zoom.close();
            summary.close();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (zoom.isOpen()) { zoom.close(); return true; }
        if (summary.mouseClicked(mouseX, mouseY)) return true;
        if (button == 1 && cardRect != null && Ui.in(mouseX, mouseY, cardRect[0], cardRect[1], cardRect[2], cardRect[3])) {
            zoom.open(card, value);
            return true;
        }
        String action = null;
        if (acceptRect != null && !card.isEmpty() && Ui.in(mouseX, mouseY, acceptRect[0], acceptRect[1], acceptRect[2], acceptRect[3])) action = "accept";
        else if (declineRect != null && Ui.in(mouseX, mouseY, declineRect[0], declineRect[1], declineRect[2], declineRect[3])) action = "decline";
        if (action == null) return super.mouseClicked(mouseX, mouseY, button);
        if (action.equals("accept")) { // 1.2: summary first
            summary.open(Component.translatable("tcgshop.tsum.title"),
                    java.util.List.of(new TradeSummary.Line(Component.translatable("tcgshop.tsum.money"), offer)),
                    java.util.List.of(new TradeSummary.Line(card.getHoverName(), value)),
                    dev.tcgshop.trade.TradeMeter.verdict(value, offer, 0), Component.translatable("tcgshop.onb.collector.once"), () -> send("accept"));
            return true;
        }
        send(action);
        return true;
    }
}
