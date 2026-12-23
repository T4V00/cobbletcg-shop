package dev.tcgshop.cobblemon.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.phone.home.MonIconCache;
import dev.tcgshop.client.phone.home.PhoneGlyphs;
import dev.tcgshop.cobblemon.MonPayloads;
import dev.tcgshop.pricing.PriceService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6): the Pokémon trader's screen (MonPayloads.Open). Left: your party with each Pokémon's value; right:
 * the trader's card offer for the selected one (market prices, TradeMeter verdict) and «Trade». The offer itself lives
 * on the server; Trade only names the Pokémon. Everything shown is built once in the constructor (no per-frame lists).
 */
public class MonTradeScreen extends Screen {
    private record Card(ItemStack stack, String price) {}

    private record Mon(UUID id, String species, boolean shiny, Component name, Component sub, String value, String why,
                       List<Card> cards, String total, Component verdict, int verdictColor) {}

    private final UUID trader;
    private final int left;
    private final List<Mon> mons = new ArrayList<>();
    private int selected;
    private boolean sent;
    // layout of the last frame (for clicks)
    private int px, py, pw, ph, rowH = 30, listTop, tradeX, tradeY, tradeW, tradeH;

    public MonTradeScreen(CompoundTag d) {
        super(Component.translatable("tcgshop.mon.trader.title"));
        trader = d.hasUUID("trader") ? d.getUUID("trader") : new UUID(0, 0);
        left = d.getInt("left");
        ListTag l = d.getList("mons", Tag.TAG_COMPOUND);
        for (int i = 0; i < l.size(); i++) {
            CompoundTag m = l.getCompound(i);
            List<Card> cards = new ArrayList<>();
            for (Tag t : m.getList("cards", Tag.TAG_COMPOUND)) {
                CompoundTag c = (CompoundTag) t;
                ResourceLocation id = ResourceLocation.tryParse(c.getString("id"));
                if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) continue;
                cards.add(new Card(new ItemStack(BuiltInRegistries.ITEM.get(id)), PriceService.format(c.getLong("p"))));
            }
            String sp = m.getString("species");
            String vk = m.getString("verdict");
            int vc = vk.equals("fair") ? 0xFF6BE07B : vk.equals("good_you") ? 0xFF4EE2EC : 0xFFFF9F6B;
            mons.add(new Mon(m.getUUID("id"), sp, m.getBoolean("shiny"),
                    Component.translatable("cobblemon.species." + sp + ".name").withStyle(m.getBoolean("shiny") ? ChatFormatting.GOLD : ChatFormatting.WHITE),
                    Component.translatable("tcgshop.mon.trader.level", m.getInt("level")),
                    PriceService.format(m.getLong("value")), m.getString("why"), cards, PriceService.format(m.getLong("total")),
                    vk.isEmpty() ? Component.empty() : Component.translatable("tcgshop.tmeter." + vk), vc));
        }
        for (int i = 0; i < mons.size(); i++) if (mons.get(i).why().isEmpty()) { selected = i; break; }
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void render(GuiGraphics ctx, int mx, int my, float delta) {
        ctx.fillGradient(0, 0, width, height, 0xC010131C, 0xE005060A);
        pw = Math.min(width - 16, 360);
        ph = Math.min(height - 16, 230);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        Ui.roundGradient(ctx, px, py, pw, ph, 0xF0262A36, 0xF014161E);
        Ui.roundGradient(ctx, px, py, pw, 22, 0xFF2E7A50, 0xFF1C4A30);
        Ui.text(ctx, title.copy().withStyle(ChatFormatting.BOLD), px, py + 6, pw, 10, 0xFFEFFFF4, true);
        Ui.text(ctx, Component.translatable("tcgshop.mon.trader.left", left), px, py + 26, pw, 10, left > 0 ? Ui.MUTED : 0xFFFF8A8A, false);

        int lw = Mth.clamp(pw * 2 / 5, 120, 160);
        listTop = py + 40;
        if (mons.isEmpty()) Ui.text(ctx, Component.translatable("tcgshop.mon.trader.no_party"), px, py + ph / 2, pw, 10, Ui.MUTED, false);
        for (int i = 0; i < mons.size(); i++) {
            Mon m = mons.get(i);
            int ry = listTop + i * rowH;
            if (ry + rowH > py + ph - 4) break;
            boolean sel = i == selected, hover = Ui.in(mx, my, px + 6, ry, lw, rowH - 2);
            Ui.rounded(ctx, px + 6, ry, lw, rowH - 2, 5, sel ? 0xFF2A3350 : hover ? 0xFF262B40 : 0xFF1C2030);
            if (sel) Ui.roundedOutline(ctx, px + 6, ry, lw, rowH - 2, 5, Ui.GOLD);
            Hotspots.add(ctx, px + 6, ry, lw, rowH - 2); // 2.3.0: controller hotspot (party row)
            if (!MonIconCache.draw(ctx, m.species(), m.shiny(), px + 9, ry + 4, 20)) PhoneGlyphs.pokeball(ctx, px + 19, ry + 14, 8);
            ctx.drawString(font, m.name(), px + 32, ry + 4, 0xFFFFFFFF, false);
            ctx.drawString(font, m.sub(), px + 32, ry + 15, Ui.MUTED, false);
            ctx.drawString(font, m.value(), px + 6 + lw - 4 - font.width(m.value()), ry + 15, Ui.GOLD, false);
        }

        int rx = px + lw + 14, rw = pw - lw - 20;
        tradeW = 0;
        if (selected < 0 || selected >= mons.size()) return;
        Mon m = mons.get(selected);
        int ty = listTop;
        ctx.drawString(font, Component.translatable("tcgshop.mon.trader.offer").withStyle(ChatFormatting.BOLD), rx, ty, Ui.GOLD, false);
        ty += 12;
        if (!m.why().isEmpty()) {
            Ui.text(ctx, Component.translatable("tcgshop.mon.trader.why." + m.why()), rx, ty + 20, rw, 10, 0xFFFF8A8A, false);
            return;
        }
        int cols = Math.max(1, rw / 22), cell = 22;
        for (int i = 0; i < m.cards().size(); i++) {
            Card c = m.cards().get(i);
            int cx = rx + (i % cols) * cell, cy = ty + (i / cols) * cell;
            Ui.rounded(ctx, cx, cy, cell - 2, cell - 2, 4, 0xFF1C2030);
            ctx.renderItem(c.stack(), cx + 2, cy + 2);
            Hotspots.add(ctx, cx, cy, cell - 2, cell - 2); // 2.3.0: controller hotspot (card tooltip)
            if (Ui.in(mx, my, cx, cy, cell - 2, cell - 2)) ctx.renderTooltip(font, Component.literal(c.stack().getHoverName().getString() + "  " + c.price()), mx, my);
        }
        ty += ((m.cards().size() + cols - 1) / cols) * cell + 6;
        ctx.drawString(font, Component.translatable("tcgshop.mon.trader.total", m.total()), rx, ty, 0xFFE4E8F4, false);
        ty += 11;
        ctx.drawString(font, Component.translatable("tcgshop.mon.trader.your_mon", m.value()), rx, ty, 0xFFE4E8F4, false);
        ty += 11;
        ctx.drawString(font, m.verdict(), rx, ty, m.verdictColor(), false);
        tradeX = rx;
        tradeY = py + ph - 30;
        tradeW = Math.min(rw, 140);
        tradeH = 20;
        boolean can = left > 0 && !sent;
        Ui.button(ctx, tradeX, tradeY, tradeW, tradeH, Component.translatable("tcgshop.mon.trader.accept"), mx, my, can, 0xFF2E9C5A);
        Ui.text(ctx, Component.translatable("tcgshop.mon.trader.warn"), rx, tradeY - 12, rw, 10, 0xFFFFC870, false);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) {
            int lw = Mth.clamp(pw * 2 / 5, 120, 160);
            for (int i = 0; i < mons.size(); i++) {
                int ry = listTop + i * rowH;
                if (ry + rowH > py + ph - 4) break;
                if (Ui.in(mx, my, px + 6, ry, lw, rowH - 2)) {
                    selected = i;
                    return true;
                }
            }
            if (tradeW > 0 && left > 0 && !sent && Ui.in(mx, my, tradeX, tradeY, tradeW, tradeH) && selected >= 0 && selected < mons.size()
                    && mons.get(selected).why().isEmpty()) {
                sent = true;
                CompoundTag a = new CompoundTag();
                a.putString("a", "accept");
                a.putUUID("trader", trader);
                a.putUUID("mon", mons.get(selected).id());
                ClientPlatform.INSTANCE.send(new MonPayloads.Act(a));
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void onClose() {
        if (!sent) {
            CompoundTag a = new CompoundTag();
            a.putString("a", "close");
            ClientPlatform.INSTANCE.send(new MonPayloads.Act(a));
        }
        super.onClose();
    }
}
