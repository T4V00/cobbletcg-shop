package dev.tcgshop.client.partners;

import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.gamepad.Hotspots;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Bond;
import dev.tcgshop.partners.PartnerBond;
import dev.tcgshop.partners.PartnerLines;
import dev.tcgshop.partners.Partners;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0 (partners phase 3): «Send gift» (phone Settings -> Partner). The player's inventory as a slot grid (main rows,
 * hotbar, off-hand); pick one item and Give: the server takes ONE of it and the partner reacts in their own words
 * (PartnerLines gift_&lt;reaction&gt;, generic line for partners without one) with the bond gained. One gift per
 * in-game day counts; the phones cannot be given. Layout from the screen size only (fits GUI scale 4 at 720p).
 */
public class GiftScreen extends Screen {
    private static final int BG_TOP = 0xF0182030, BG_BOTTOM = 0xF00C1018, SLOT = 18;

    private final @Nullable Screen back;
    private int selected = -1;
    private boolean waiting;
    /** The reaction shown (lang key + arg), when it started typing and the bond gained. */
    private @Nullable Component reaction;
    private String reactionMood = "neutral";
    private double reactionAt;
    private int gained;

    private record Hit(int x, int y, int w, int h, Runnable action) {}

    private final List<Hit> hits = new ArrayList<>();
    private int px, py, pw, ph, gx, gy;

    public GiftScreen(@Nullable Screen back) {
        super(Component.translatable("tcgshop.bond.gift.title"));
        this.back = back;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    protected void init() {
        pw = Math.min(width - 12, 300);
        ph = Math.min(height - 12, 228);
        px = (width - pw) / 2;
        py = (height - ph) / 2;
        gx = px + 10;
        gy = py + 30;
    }

    /** Slot index of grid cell (col, row): rows 0..2 = main inventory 9..35, row 3 = hotbar 0..8. */
    private static int slotAt(int col, int row) {
        return row < 3 ? 9 + row * 9 + col : col;
    }

    private ItemStack stack(int slot) {
        if (minecraft == null || minecraft.player == null || slot < 0) return ItemStack.EMPTY;
        var inv = minecraft.player.getInventory();
        return slot < inv.getContainerSize() ? inv.getItem(slot) : ItemStack.EMPTY;
    }

    private boolean canGive() {
        ItemStack st = stack(selected);
        return !waiting && !ClientPartners.giftToday() && !st.isEmpty() && PartnerBond.giftable(st)
                && Partners.find(ClientPartners.current()) != null && ClientPartners.bondOn();
    }

    private void give() {
        if (!canGive()) return;
        waiting = true;
        ClientPartners.gift(selected);
        minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(dev.tcgshop.TcgSounds.PHONE_TAP, 1.2f, 0.5f));
    }

    /** The server's answer ({a: "gift", r, d, b}). */
    public void onResult(CompoundTag t) {
        waiting = false;
        String r = t.getString("r");
        String partner = ClientPartners.current();
        Component name = Component.translatable(Partners.nameKey(partner));
        gained = t.getInt("d");
        reactionAt = Util.getMillis() / 1000.0;
        PartnerPortrait.rotate(dev.tcgshop.partners.Expressions.seed(Util.getMillis(), 3)); // 2.3.0 (phase 4): a fresh expression
        switch (r) {
            case "already" -> reaction = Component.translatable("tcgshop.bond.gift.already", name);
            case "none" -> reaction = Component.translatable("tcgshop.bond.gift.none");
            default -> {
                String lk = t.getString("lk"); // 2.3.0 (story phase 3): the variant the server picked
                String own = !lk.isEmpty() && I18n.exists(lk) ? lk : PartnerLines.bond(partner, "gift_" + r, I18n::exists);
                reaction = own != null ? Component.translatable(own) : Component.translatable("tcgshop.bond.gift." + r, name);
                reactionMood = switch (r) {
                    case "loved" -> "happy";
                    case "disliked" -> "flustered";
                    default -> "neutral";
                };
                selected = -1;
            }
        }
    }

    @Override
    public void onClose() {
        minecraft.setScreen(back);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            onClose();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
            give();
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0) for (Hit h : List.copyOf(hits)) {
            if (Ui.in(mx, my, h.x, h.y, h.w, h.h)) {
                h.action.run();
                return true;
            }
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float delta) {
        g.fillGradient(0, 0, width, height, 0xB0060810, 0xD0060810);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float delta) {
        super.render(g, mx, my, delta);
        hits.clear();
        double t = Util.getMillis() / 1000.0;
        String partner = ClientPartners.current();
        Partners.Partner p = Partners.find(partner);
        int acc = p != null ? p.accent() : 0xFF3A6FD8;
        Ui.rounded(g, px + 2, py + 3, pw, ph, 8, 0x66000000);
        Ui.roundedGradient(g, px, py, pw, ph, 8, BG_TOP, BG_BOTTOM);
        Ui.roundedOutline(g, px, py, pw, ph, 8, Draw.withAlpha(acc, 0.8f));
        // header: partner head, title, hearts
        int hr = 10;
        if (p != null) {
            Ui.rounded(g, px + 8, py + 4, hr * 2 + 2, hr * 2 + 2, hr + 1, 0xFFFFFFFF);
            PartnerPortrait.head(g, partner, px + 9 + hr, py + 5 + hr, hr);
        }
        int tx = px + 14 + hr * 2;
        Component title = p == null ? this.title : Component.translatable("tcgshop.bond.gift.to", Component.translatable(p.nameKey()));
        g.drawString(font, Ui.ellipsis(title.getString(), pw - (tx - px) - 8), tx, py + 6, 0xFFFFFFFF, true);
        if (p != null) BondHearts.draw(g, font, tx, py + 17, ClientPartners.bond(partner), true);
        // inventory grid
        ItemStack hover = ItemStack.EMPTY;
        for (int row = 0; row < 4; row++) {
            for (int col = 0; col < 9; col++) {
                int slot = slotAt(col, row), x = gx + col * SLOT, y = gy + row * SLOT + (row == 3 ? 4 : 0);
                hover = slotCell(g, slot, x, y, mx, my, acc, hover);
            }
        }
        int ox = gx + 9 * SLOT + 8, oy = gy + 3 * SLOT + 4; // off-hand beside the hotbar
        hover = slotCell(g, 40, ox, oy, mx, my, acc, hover);
        // the selected item + Give / Close
        int infoY = gy + 4 * SLOT + 10;
        ItemStack sel = stack(selected);
        Component info;
        int infoCol = Ui.MUTED;
        if (ClientPartners.giftToday() && reaction == null) {
            info = Component.translatable("tcgshop.bond.gift.today");
            infoCol = 0xFFFFC0DA;
        } else if (!sel.isEmpty() && !PartnerBond.giftable(sel)) {
            info = Component.translatable("tcgshop.bond.gift.phone");
            infoCol = 0xFFFF8A80;
        } else if (!sel.isEmpty()) info = Component.translatable("tcgshop.bond.gift.one", sel.getHoverName());
        else info = Component.translatable("tcgshop.bond.gift.pick");
        int barY = py + ph - 24;
        // reaction (typed) replaces the info line once the partner answered
        if (reaction != null) {
            String full = reaction.getString();
            double cps = Math.max(10, dev.tcgshop.calls.CallsConfig.INSTANCE.textSpeed) * (p != null ? p.voice().speed() : 1f);
            int shown = (int) Mth.clamp((t - reactionAt) * cps, 0, full.length());
            int ry = infoY, rh = Math.max(20, barY - 4 - ry);
            Ui.rounded(g, px + 8, ry, pw - 16, rh, 5, 0xFFF4F6FC);
            Ui.roundedOutline(g, px + 8, ry, pw - 16, rh, 5, Draw.withAlpha(acc, 0.7f));
            int fh = Math.min(rh - 4, 28), fw = Math.round(fh * 4 / 3f);
            if (p != null) {
                PartnerPortrait.draw(g, partner, reactionMood, px + 11, ry + (rh - fh) / 2, fw, fh);
                Ui.cornerMask(g, px + 11, ry + (rh - fh) / 2, fw, fh, 3, 0xFFF4F6FC);
            }
            int lx = px + 15 + fw, lw = pw - 16 - (lx - px) - 6;
            int ly = ry + 3;
            for (FormattedText ft : font.getSplitter().splitLines(full.substring(0, shown), Math.max(20, lw), Style.EMPTY)) {
                if (ly + 9 > ry + rh) break;
                g.drawString(font, ft.getString(), lx, ly, 0xFF262A36, false);
                ly += 10;
            }
            if (gained > 0 && shown >= full.length())
                g.drawString(font, "+" + gained + " \u2665", px + pw - 16 - font.width("+" + gained + " \u2665"), ry + rh - 11, 0xFFE0407A, false);
        } else {
            int ly = infoY;
            for (FormattedText ft : font.getSplitter().splitLines(info, pw - 20, Style.EMPTY)) {
                if (ly + 9 > barY - 2) break;
                g.drawString(font, ft.getString(), px + 10, ly, infoCol, false);
                ly += 10;
            }
        }
        int bw = Math.min(90, (pw - 24) / 3), bxR = px + pw - 8 - bw, bxL = bxR - 4 - bw;
        boolean can = canGive();
        Ui.button(g, bxR, barY + 3, bw, 18, Component.translatable(waiting ? "tcgshop.bond.gift.sending" : "tcgshop.bond.gift.give"), mx, my, can, 0xFFE0407A);
        if (can) hits.add(new Hit(bxR, barY + 3, bw, 18, this::give));
        Ui.button(g, bxL, barY + 3, bw, 18, Component.translatable("tcgshop.bond.gift.close"), mx, my, true, 0xFF4A5068);
        hits.add(new Hit(bxL, barY + 3, bw, 18, this::onClose));
        if (!hover.isEmpty()) g.renderTooltip(font, hover, mx, my);
    }

    private ItemStack slotCell(GuiGraphics g, int slot, int x, int y, int mx, int my, int acc, ItemStack hover) {
        ItemStack st = stack(slot);
        boolean on = slot == selected, in = Ui.in(mx, my, x, y, SLOT, SLOT);
        g.fill(x, y, x + SLOT - 1, y + SLOT - 1, on ? Draw.withAlpha(acc, 0.85f) : in ? 0x60FFFFFF : 0x40000000);
        Ui.outline(g, x, y, SLOT - 1, SLOT - 1, on ? 0xFFFFFFFF : 0x30FFFFFF);
        if (!st.isEmpty()) {
            g.renderItem(st, x, y);
            g.renderItemDecorations(font, st, x, y);
            if (!PartnerBond.giftable(st)) g.fill(x, y, x + SLOT - 1, y + SLOT - 1, 0x90202020);
            if (in) hover = st;
            Hotspots.add(g, x, y, SLOT, SLOT); // 2.3.0: controller: inventory slot
            hits.add(new Hit(x, y, SLOT, SLOT, () -> {
                selected = slot;
                reaction = null;
            }));
        }
        return hover;
    }
}
