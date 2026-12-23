package dev.tcgshop.cobblemon.client;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.client.phone.home.MonIconCache;
import dev.tcgshop.client.phone.home.PhoneApp;
import dev.tcgshop.client.phone.home.PhoneGlyphs;
import dev.tcgshop.lategame.empire.client.PanelKit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * 2.0.0 (Phase 6): the phone's «Helpers» app (server: ShopHelpers). Left: your shops, each with its helper Pokémon and
 * what it does (Pickup daily pack, Psychic grading, Fighting/Dark thief spotting). Right: your party; a click assigns
 * that Pokémon to the selected shop. Rows (components) are rebuilt only when a new sync arrives, not per frame.
 */
public final class HelpersApp implements PhoneApp {
    private static final int SURF = 0xF0171A26, SURF2 = 0xF01F2333, LINE = 0xFF2C3149;

    private record Mon(UUID id, String species, boolean shiny, Component name, Component sub, Component fx, UUID at) {}

    private record Shop(UUID id, Component title, Component where, Mon helper) {}

    private final List<Shop> shops = new ArrayList<>();
    private final List<Mon> party = new ArrayList<>();
    private CompoundTag built;
    private boolean enabled, cobblemon;
    private int max, selected;
    private double scrollL, scrollR, lastRequest;

    private static double now() { return System.nanoTime() / 1e9; }

    @Override
    public void onEnter() {
        scrollL = scrollR = 0;
        lastRequest = now();
        MonClient.request();
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double v) {
        scrollL -= v * 20;
        scrollR -= v * 20;
        return true;
    }

    private void rebuild(CompoundTag d) {
        built = d;
        shops.clear();
        party.clear();
        enabled = d.getBoolean("enabled");
        cobblemon = d.getBoolean("cobblemon");
        max = d.getInt("max");
        ListTag ps = d.getList("party", Tag.TAG_COMPOUND);
        for (int i = 0; i < ps.size(); i++) party.add(mon(ps.getCompound(i)));
        ListTag ss = d.getList("shops", Tag.TAG_COMPOUND);
        for (int i = 0; i < ss.size(); i++) {
            CompoundTag s = ss.getCompound(i);
            Component title = Component.translatable("tcgshop.mon.helpers.shop", Component.translatable("tcgshop.shop.tier." + s.getString("tier")));
            String dim = s.getString("dim");
            Component where = Component.literal("X " + s.getInt("x") + "  Y " + s.getInt("y") + "  Z " + s.getInt("z")
                    + (dim.endsWith(":overworld") ? "" : "  (" + dim.substring(dim.indexOf(':') + 1) + ")"));
            shops.add(new Shop(s.getUUID("id"), title, where, s.contains("helper") ? mon(s.getCompound("helper")) : null));
        }
        selected = Mth.clamp(selected, 0, Math.max(0, shops.size() - 1));
    }

    private static Mon mon(CompoundTag m) {
        String sp = m.getString("species");
        Component name = Component.translatable("cobblemon.species." + sp + ".name").withStyle(m.getBoolean("shiny") ? ChatFormatting.GOLD : ChatFormatting.WHITE);
        StringBuilder types = new StringBuilder();
        for (Tag t : m.getList("types", Tag.TAG_STRING)) {
            if (!types.isEmpty()) types.append('/');
            String s = t.getAsString();
            types.append(s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1));
        }
        Component sub = Component.translatable("tcgshop.mon.helpers.sub", m.getInt("level"), types.toString());
        List<String> fx = new ArrayList<>();
        ListTag fl = m.getList("fx", Tag.TAG_STRING);
        if (!fl.isEmpty()) for (Tag t : fl) fx.add(t.getAsString());
        else {
            List<String> ts = new ArrayList<>();
            for (Tag t : m.getList("types", Tag.TAG_STRING)) ts.add(t.getAsString());
            fx.addAll(dev.tcgshop.cobblemon.ShopHelpers.effectsOf(ts, m.getString("ability")));
        }
        Component fxc;
        if (fx.isEmpty()) fxc = Component.translatable("tcgshop.mon.helpers.fx.none");
        else {
            net.minecraft.network.chat.MutableComponent c = Component.empty();
            for (int i = 0; i < fx.size(); i++) {
                if (i > 0) c.append(", ");
                c.append(Component.translatable("tcgshop.mon.helpers.fx." + fx.get(i)));
            }
            fxc = c;
        }
        return new Mon(m.getUUID("mon"), sp, m.getBoolean("shiny"), name, sub, fxc, m.hasUUID("at") ? m.getUUID("at") : null);
    }

    private static void card(GuiGraphics ctx, int x, int y, int w, int h) {
        Ui.roundedGradient(ctx, x, y, w, h, 8, SURF2, SURF);
        Ui.roundedOutline(ctx, x, y, w, h, 8, LINE);
    }

    private static void icon(GuiGraphics ctx, Mon m, int x, int y, int s) {
        if (!MonIconCache.draw(ctx, m.species(), m.shiny(), x, y, s)) PhoneGlyphs.pokeball(ctx, x + s / 2, y + s / 2, s / 2 - 1);
    }

    @Override
    public void render(GuiGraphics ctx, int x, int y, int w, int h, int mx, int my, float delta, UpgradesPanel.Sink sink) {
        if (now() - lastRequest > 6) {
            lastRequest = now();
            MonClient.request();
        }
        CompoundTag d = MonClient.helpers;
        if (d == null) {
            Ui.text(ctx, Component.translatable("tcgshop.stats.loading"), x, y + h / 2 - 5, w, 10, Ui.MUTED, false);
            return;
        }
        if (d != built) rebuild(d);
        if (!cobblemon || !enabled) {
            PanelKit.wrap(ctx, Component.translatable(cobblemon ? "tcgshop.mon.helpers.disabled" : "tcgshop.mon.helpers.no_cobblemon"),
                    x + 8, y + 8, w - 16, PanelKit.MUTED, y + h);
            return;
        }
        int lw = Mth.clamp(Math.round(w * 0.52f), 160, 260);
        card(ctx, x, y, lw, h);
        int used = 0;
        for (Shop s : shops) if (s.helper() != null) used++;
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.mon.helpers.title", used, max).withStyle(ChatFormatting.BOLD), x + 8, y + 6, PanelKit.GOLD, true);
        int top = y + 20, bottom = y + h - 4, rowH = 40;
        if (shops.isEmpty()) PanelKit.wrap(ctx, Component.translatable("tcgshop.mon.helpers.no_shops"), x + 8, top, lw - 16, PanelKit.MUTED, bottom);
        scrollL = PanelKit.clampScroll(scrollL, shops.size() * rowH, bottom - top);
        ctx.enableScissor(x + 2, top, x + lw - 2, bottom);
        int ry = top - (int) scrollL;
        for (int i = 0; i < shops.size(); i++, ry += rowH) {
            if (ry + rowH < top || ry > bottom) continue;
            Shop s = shops.get(i);
            boolean sel = i == selected;
            Ui.rounded(ctx, x + 4, ry, lw - 8, rowH - 3, 6, sel ? 0xFF2A3350 : 0xFF1C2030);
            if (sel) Ui.roundedOutline(ctx, x + 4, ry, lw - 8, rowH - 3, 6, PanelKit.GOLD);
            Mon hm = s.helper();
            // 2.1.1: the shop title stops before the helper's icon (x + lw - 32) and the position line inside the row:
            // on a 160 px column (GUI 320-480 wide) the Spanish "Tienda ..." title ran under the icon
            String st = Ui.ellipsis(s.title().getString(), lw - 16 - (hm != null ? 30 : 0));
            ctx.drawString(PanelKit.font(), st, x + 10, ry + 3, PanelKit.TEXT, false);
            ctx.drawString(PanelKit.font(), Ui.ellipsis(s.where().getString(), lw - 16), x + 10, ry + 13, PanelKit.MUTED, false);
            var scr = net.minecraft.client.Minecraft.getInstance().screen;
            if (scr != null && !st.equals(s.title().getString()) && Ui.in(mx, my, x + 4, ry, lw - 40, 12) && my >= top && my < bottom)
                scr.setTooltipForNextRenderPass(s.title());
            if (hm != null) {
                icon(ctx, hm, x + lw - 32, ry + 3, 18);
                PanelKit.small(ctx, hm.name(), x + 10, ry + 24, lw - 90, PanelKit.SOFT);
                int idx = i;
                PanelKit.button(ctx, sink, x + lw - 56, ry + 22, 46, 13, Component.translatable("tcgshop.mon.helpers.remove"), mx, my, true, PanelKit.BAD, top, bottom, () -> {
                    CompoundTag t = new CompoundTag();
                    t.putUUID("zone", shops.get(idx).id());
                    MonClient.act("mon_unassign", t);
                });
            } else PanelKit.small(ctx, Component.translatable("tcgshop.mon.helpers.empty"), x + 10, ry + 24, lw - 20, PanelKit.MUTED);
            int idx = i;
            PanelKit.clipped(sink, x + 4, ry, lw - 64, rowH - 3, top, bottom, () -> selected = idx);
        }
        ctx.disableScissor();

        int rx = x + lw + 8, rw = w - lw - 8;
        card(ctx, rx, y, rw, h);
        ctx.drawString(PanelKit.font(), Component.translatable("tcgshop.mon.helpers.party").withStyle(ChatFormatting.BOLD), rx + 8, y + 6, PanelKit.GOLD, true);
        int pTop = y + 20, pRow = 34;
        if (party.isEmpty()) PanelKit.wrap(ctx, Component.translatable("tcgshop.mon.helpers.no_party"), rx + 8, pTop, rw - 16, PanelKit.MUTED, bottom);
        scrollR = PanelKit.clampScroll(scrollR, party.size() * pRow + 30, bottom - pTop);
        ctx.enableScissor(rx + 2, pTop, rx + rw - 2, bottom);
        int py = pTop - (int) scrollR;
        Shop target = shops.isEmpty() ? null : shops.get(selected);
        for (Mon m : party) {
            boolean here = target != null && target.id().equals(m.at());
            boolean hover = Ui.in(mx, my, rx + 4, py, rw - 8, pRow - 3) && my >= pTop && my < bottom;
            Ui.rounded(ctx, rx + 4, py, rw - 8, pRow - 3, 6, here ? 0xFF24402E : hover ? 0xFF262B40 : 0xFF1C2030);
            icon(ctx, m, rx + 8, py + 6, 18);
            PanelKit.small(ctx, m.name(), rx + 30, py + 3, rw - 40, PanelKit.TEXT);
            PanelKit.small(ctx, m.sub(), rx + 30, py + 12, rw - 40, PanelKit.MUTED);
            PanelKit.small(ctx, m.fx(), rx + 30, py + 21, rw - 40, PanelKit.CYAN);
            if (target != null && !here) {
                UUID zone = target.id(), id = m.id();
                PanelKit.clipped(sink, rx + 4, py, rw - 8, pRow - 3, pTop, bottom, () -> {
                    CompoundTag t = new CompoundTag();
                    t.putUUID("zone", zone);
                    t.putUUID("mon", id);
                    MonClient.act("mon_assign", t);
                });
            }
            py += pRow;
        }
        PanelKit.wrap(ctx, Component.translatable("tcgshop.mon.helpers.hint"), rx + 8, py + 4, rw - 16, PanelKit.MUTED, bottom);
        ctx.disableScissor();
    }
}
