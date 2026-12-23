package dev.tcgshop.lategame.bounty.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.lategame.cards.client.CardsClientKit;
import dev.tcgshop.lategame.empire.client.PanelKit;
import dev.tcgshop.network.UiPayloads;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * 1.3 (C3b item 63) the Bounty Board window (server: BountyBoard.openBoard / handleUi): every open bounty of the server
 * (the ones you can fill first, then the biggest rewards), with the card wanted, the grade asked, the reward, who posted
 * it and the days left. «Deliver» (second click) hands the cheapest matching card of your inventory to the poster and
 * pays you the reward; the server checks everything again and sends the updated board.
 */
public class BountyBoardScreen extends Screen {
    private CompoundTag data;
    private double scroll;
    private final List<Btn> buttons = new ArrayList<>();
    private String armed;
    private long armedAt;

    private record Btn(int x, int y, int w, int h, Runnable r) {}

    public BountyBoardScreen(CompoundTag data) {
        super(Component.translatable("tcgshop.board.title"));
        this.data = data;
    }

    /** From UiPayloads.Open "bounty_board": updates the open window or opens a new one. */
    public static void open(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof BountyBoardScreen s) s.data = d;
        else mc.setScreen(new BountyBoardScreen(d));
    }

    @Override
    public boolean isPauseScreen() { return false; }

    private int panelW() { return Math.min(width - 16, 360); }

    private int panelH() { return Math.min(height - 16, 260); }

    private boolean isArmed(String k) {
        if (armed != null && System.currentTimeMillis() - armedAt > 4000) armed = null;
        return k.equals(armed);
    }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        buttons.clear();
        renderBackground(ctx, mx, my, delta);
        int w = panelW(), h = panelH(), x = (width - w) / 2, y = (height - h) / 2;
        int accent = 0xFFB07A3A;
        ctx.fill(x + 3, y + 4, x + w + 3, y + h + 4, 0x55000000);
        Ui.roundGradient(ctx, x, y, w, h, 0xF02A2218, 0xF0161210);
        Ui.roundGradient(ctx, x, y, w, 22, Ui.brighten(accent, 10), Ui.darken(accent, 70));
        Draw.scaledCentered(ctx, Component.translatable("tcgshop.board.title").withStyle(ChatFormatting.BOLD), x + w / 2f, y + 7, 1f, 0xFFFFFFFF);
        ListTag l = data.getList("list", Tag.TAG_COMPOUND);
        Component head = Component.translatable("tcgshop.board.head", data.getInt("total"));
        ctx.drawString(font, Ui.ellipsis(head.getString(), w - 20), x + 10, y + 28, 0xFFE6D9C4, false);
        int top = y + 42, bottom = y + h - 8;
        ctx.enableScissor(x + 4, top, x + w - 4, bottom);
        int yy = top - (int) scroll;
        if (l.isEmpty()) ctx.drawString(font, Component.translatable("tcgshop.board.empty"), x + 12, yy + 4, 0xFFB8A890, false);
        for (int i = 0; i < l.size(); i++, yy += 30) {
            if (yy + 28 < top || yy > bottom) continue;
            CompoundTag b = l.getCompound(i);
            boolean has = b.getBoolean("has"), own = b.getBoolean("own");
            int rx = x + 8, rw = w - 16;
            Ui.rounded(ctx, rx, yy, rw, 27, 4, has ? 0xFF3A4A2A : 0xFF2E2620);
            Ui.roundedOutline(ctx, rx, yy, rw, 27, 4, has ? 0xFF8BD06B : 0xFF5A4A38);
            ItemStack st = CardsClientKit.card(b.getString("card"));
            if (!st.isEmpty()) ctx.renderItem(st, rx + 4, yy + 5);
            ctx.drawString(font, Ui.ellipsis(b.getString("name"), rw - 140), rx + 24, yy + 4, 0xFFFFFFFF, false);
            Component sub = Component.translatable("tcgshop.board.row", CardsClientKit.grade(b.getInt("grade")), b.getString("poster"), b.getInt("left"));
            PanelKit.small(ctx, sub, rx + 24, yy + 16, rw - 140, 0xFFCDBFA8);
            String reward = PanelKit.money(b.getLong("reward"));
            ctx.drawString(font, reward, rx + rw - 110 - font.width(reward), yy + 9, 0xFFFFD34D, false);
            String key = b.getUUID("owner") + "#" + b.getInt("id");
            boolean armedNow = has && !own && isArmed(key);
            Component label = own ? Component.translatable("tcgshop.board.yours") : armedNow ? Component.translatable("tcgshop.empire.kit.sure")
                    : Component.translatable("tcgshop.board.deliver");
            int bx = rx + rw - 100;
            // 2.3.0: only a fully visible Deliver button is clickable (mouseClicked) and a controller target
            Ui.button(ctx, bx, yy + 5, 94, 17, label, mx, my, has && !own && yy + 5 >= top && yy + 22 <= bottom, armedNow ? 0xFFE0A030 : 0xFF2E8A4A);
            if (has && !own && yy + 5 >= top && yy + 22 <= bottom) {
                UUID owner = b.getUUID("owner");
                int id = b.getInt("id");
                long seen = b.getLong("reward");
                buttons.add(new Btn(bx, yy + 5, 94, 17, () -> {
                    if (!isArmed(key)) { armed = key; armedAt = System.currentTimeMillis(); return; }
                    armed = null;
                    CompoundTag a = new CompoundTag();
                    a.putString("op", "deliver");
                    a.putUUID("owner", owner);
                    a.putInt("id", id);
                    a.putLong("seen", seen);
                    ClientPlatform.INSTANCE.send(new UiPayloads.Act("bounty_board", a));
                }));
            }
        }
        ctx.disableScissor();
        int content = l.size() * 30;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, content - (bottom - top))));
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        for (Btn b : new ArrayList<>(buttons))
            if (Ui.in(mouseX, mouseY, b.x, b.y, b.w, b.h)) {
                b.r.run();
                if (minecraft != null && minecraft.player != null) minecraft.player.playSound(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK.value(), 0.4f, 1.3f);
                return true;
            }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double h, double v) {
        scroll -= v * 20;
        return true;
    }
}
