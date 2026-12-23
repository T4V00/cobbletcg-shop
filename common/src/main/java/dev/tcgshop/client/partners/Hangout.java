package dev.tcgshop.client.partners;

import com.mojang.blaze3d.platform.InputConstants;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.screen.Draw;
import dev.tcgshop.partners.Hangouts;
import dev.tcgshop.partners.PartnerCalendar;
import dev.tcgshop.partners.PartnerLines;
import dev.tcgshop.partners.Partners;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * 2.3.0 (partners phase 4): the client side of a started hangout: opens its scene (pack night), shows the
 * partner's reactions (toast), and runs the photo walk: a frame over the HUD (the partner's live portrait in a corner
 * with its discreet art credit, their name and the date) until the player takes a screenshot (the screenshot key, F2 by
 * default), which completes the hangout.
 */
public final class Hangout {
    private Hangout() {}

    private static boolean photo;
    private static long photoAt = -1, shotAt = -1;
    private static boolean shotKeyWasDown;

    /** 2.3.0 (story phase 3): t = the start payload ("lk" = the opener variant). */
    static void begin(String kind, CompoundTag t) {
        Minecraft mc = Minecraft.getInstance();
        String partner = ClientPartners.current();
        String lk = t.getString("lk");
        switch (kind) {
            case Hangouts.PACK -> mc.setScreen(new HangoutScreen(kind, lk));
            case Hangouts.DUEL -> PartnerToast.show(partner, picked(lk, partner, "hangout_duel"), 0);
            case Hangouts.PHOTO -> {
                mc.setScreen(null);
                photo = true;
                photoAt = Util.getMillis();
                shotAt = -1;
                PartnerToast.show(partner, picked(lk, partner, "hangout_photo"), 0);
            }
            default -> {}
        }
    }

    /** The partner's reaction to a hangout's outcome. */
    static void result(CompoundTag t) {
        String kind = t.getString("k"), r = t.getString("r"), partner = t.getString("p");
        int d = t.getInt("d");
        String lk = t.getString("lk"); // 2.3.0 (story phase 3): the variant the server picked
        Component line = switch (kind) {
            case Hangouts.PACK -> Component.translatable(!lk.isEmpty() && I18n.exists(lk) ? lk
                    : PartnerLines.bondOrGeneric(partner, "pull_" + r, I18n::exists), itemName(t.getString("item")));
            case Hangouts.DUEL -> picked(lk, partner, "lose".equals(r) ? "duel_lose" : "duel_win");
            case Hangouts.SHIFT -> picked(lk, partner, "hangout_shift");
            default -> Component.translatable("tcgshop.hangout.result." + kind, Component.translatable(Partners.nameKey(partner)));
        };
        PartnerToast.show(partner, line, d);
    }

    /** 2.3.0 (story phase 3): the server's pick when this client has it, else the 2.3.0 phase 4 line. */
    static Component picked(String lk, String partner, String topic) {
        return lk != null && !lk.isEmpty() && I18n.exists(lk) ? Component.translatable(lk) : line(partner, topic);
    }

    private static Component line(String partner, String topic) {
        return Component.translatable(PartnerLines.bondOrGeneric(partner, topic, I18n::exists));
    }

    private static Component itemName(String id) {
        try {
            ResourceLocation rl = ResourceLocation.tryParse(id);
            Item item = rl == null ? null : BuiltInRegistries.ITEM.get(rl);
            if (item != null) return new ItemStack(item).getHoverName();
        } catch (RuntimeException ignored) {
            // unknown item: a neutral word
        }
        return Component.translatable("tcgshop.hangout.pack.card");
    }

    public static boolean photoActive() {
        return photo;
    }

    public static void cancelPhoto() {
        photo = false;
    }

    /** Client tick: the screenshot key ends the photo walk (the frame stays a moment so it is in the picture). */
    public static void tick(Minecraft mc) {
        if (!photo) return;
        if (mc.player == null || !ClientPartners.hangoutsOn()) {
            photo = false;
            return;
        }
        long now = Util.getMillis();
        if (shotAt > 0) {
            if (now - shotAt > 1500) photo = false;
            return;
        }
        boolean down;
        try {
            InputConstants.Key key = InputConstants.getKey(mc.options.keyScreenshot.saveString());
            down = key.getType() == InputConstants.Type.KEYSYM && InputConstants.isKeyDown(mc.getWindow().getWindow(), key.getValue());
        } catch (RuntimeException ex) {
            down = false;
        }
        if (down && !shotKeyWasDown && mc.screen == null) {
            shotAt = now;
            ClientPartners.hangoutFinished(Hangouts.PHOTO);
        }
        shotKeyWasDown = down;
    }

    /** HUD: the photo frame. */
    public static void hud(GuiGraphics g) {
        Minecraft mc = Minecraft.getInstance();
        if (!photo || mc.options.hideGui || mc.screen != null) return;
        String partner = ClientPartners.current();
        Partners.Partner p = Partners.find(partner);
        if (p == null) {
            photo = false;
            return;
        }
        Font font = mc.font;
        int W = g.guiWidth(), H = g.guiHeight(), acc = p.accent();
        long el = Util.getMillis() - photoAt;
        int b = Math.max(6, Math.min(W, H) / 40);
        String id = dev.tcgshop.client.hud.HudElements.HANGOUT;
        if (dev.tcgshop.client.hud.Hud.shown(id)) { // 2.3.0: HUD layout (switch, opacity, frame = background opacity, portrait place)
            dev.tcgshop.client.hud.Hud.alpha(g, dev.tcgshop.client.hud.Hud.opacity(id));
            // the frame: a soft white border with the partner's colour inside
            int fc = dev.tcgshop.client.hud.Hud.bg(id, 0xE6F6F4EE);
            g.fill(0, 0, W, b, fc);
            g.fill(0, H - b, W, H, fc);
            g.fill(0, b, b, H - b, fc);
            g.fill(W - b, b, W, H - b, fc);
            Ui.outline(g, b, b, W - 2 * b, H - 2 * b, Draw.withAlpha(acc, 0.9f));
            dev.tcgshop.client.hud.Hud.alpha(g, 1f);
            // the partner (4:3 live portrait with the art credit), bottom-right by default; the caption sits above it
            int pw = dev.tcgshop.client.hud.HudElements.hangoutW(W), ph = pw * 3 / 4;
            dev.tcgshop.client.hud.Hud.begin(g, id, dev.tcgshop.client.hud.Hud.x(id, pw, W), dev.tcgshop.client.hud.Hud.y(id, ph + 12, H));
            try {
                int px = 0, py = 12;
                Ui.rounded(g, px - 2, py - 2, pw + 4, ph + 4, 6, 0xFFF6F4EE);
                PartnerPortrait.drawAnimated(g, partner, "happy", px, py, pw, ph, el / 1000.0, 0);
                dev.tcgshop.client.hud.Hud.reapply(g);
                Ui.cornerMask(g, px, py, pw, ph, 5, 0xFFF6F4EE);
                HangoutScreen.liveBadge(g, font, px + 4, py + 4, el / 1000.0); // 2.3.0 (story phase 3): a screenshot of the video call
                // caption: name + in-game date
                long day = ClientPartners.today();
                int dpm = ClientPartners.monthDays();
                Component date = Component.translatable("tcgshop.hangout.calendar.date", PartnerCalendar.dayOfMonth(day, dpm),
                        Component.translatable("tcgshop.partner.month." + PartnerCalendar.month(day, dpm)));
                Component cap = Component.translatable(p.nameKey()).copy().append(" \u00B7 ").append(date);
                int cw = font.width(cap);
                g.drawString(font, cap, px + pw - cw, py - 12, 0xFFFFFFFF, true);
            } finally {
                dev.tcgshop.client.hud.Hud.end(g);
            }
        }
        // the hint fades out after a few seconds (so it is not in most pictures)
        if (shotAt < 0 && el < 6000) {
            float a = el < 4500 ? 1f : 1f - (el - 4500) / 1500f;
            Component hint = Component.translatable("tcgshop.hangout.photo.hint", mc.options.keyScreenshot.getTranslatedKeyMessage());
            int hw = font.width(hint) + 12;
            Ui.rounded(g, (W - hw) / 2, b + 8, hw, 14, 5, Draw.withAlpha(0xC0101420, a));
            g.drawCenteredString(font, hint, W / 2, b + 11, Draw.withAlpha(0xFFFFFFFF, a));
        }
    }
}
