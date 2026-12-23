package dev.tcgshop.social.friends.client;

import dev.masterball.api.card.CardInfo;
import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.CardZoom;
import dev.tcgshop.client.binder.CardZoomScreen;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.PersonalBinderScreen;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.MessageKinds;
import dev.tcgshop.client.phone.PhoneAppsClient;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.network.BinderActionPayload;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): Messages renderers of the social kinds: share_card (View / Wishlist / Make offer), share_page (View
 * page, read-only), gift (what arrived) and trade_invite (Accept / Decline, opens the Trade app). Parsed stacks and
 * snippets are cached per message id (the inbox is at most 60 messages), so drawing allocates nothing new per frame.
 */
public final class ShareMessageKinds {
    private ShareMessageKinds() {}

    private static final Map<Long, ItemStack> STACKS = new HashMap<>();
    private static final Map<Long, Component> SNIPPETS = new HashMap<>();
    private static final int BOX = 0x55102A3A, BOX_LINE = 0xFF4FB4FF;

    static void register() {
        MessageKinds.register("share_card", CARD);
        MessageKinds.register("share_page", PAGE);
        MessageKinds.register("gift", GIFT);
        MessageKinds.register("trade_invite", INVITE);
    }

    static void reset() {
        STACKS.clear();
        SNIPPETS.clear();
    }

    private static Font tr() { return Minecraft.getInstance().font; }

    private static ItemStack stack(PhoneAppsClient.Msg m) {
        if (STACKS.size() > 128) STACKS.clear();
        return STACKS.computeIfAbsent(m.id(), k -> SocialClientApi.load(m.extra().getCompound("st")));
    }

    private static Component snippet(PhoneAppsClient.Msg m, java.util.function.Supplier<Component> make) {
        if (SNIPPETS.size() > 128) SNIPPETS.clear();
        return SNIPPETS.computeIfAbsent(m.id(), k -> make.get());
    }

    @Nullable
    private static UUID from(PhoneAppsClient.Msg m) {
        CompoundTag x = m.extra();
        return x.hasUUID("from") ? x.getUUID("from") : x.hasUUID("owner") ? x.getUUID("owner") : null;
    }

    /** Opens the standalone card zoom over the current screen (the phone), with the message as its context. */
    static void zoom(PhoneAppsClient.Msg m, ItemStack st, String source) {
        if (st.isEmpty() || !CardInfo.isCard(st)) return;
        Catalog.Card c = Catalog.card(CardInfo.id(st).toString());
        if (c == null) return;
        CompoundTag extra = m.extra().copy();
        UUID from = from(m);
        CardZoom.Context ctx = new CardZoom.Context(source, from, m.senderName(), m.id(), extra);
        CardZoomScreen.open(c, ClientCollection.ownedStored(c.key()) > 0, ctx, Minecraft.getInstance().screen);
    }

    /** One card with its name, at (x, y); returns the height used. */
    private static int cardLine(GuiGraphics g, ItemStack st, int x, int y, int w, int mx, int my, String extraText) {
        Font tr = tr();
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2f, 2f, 1f);
        g.renderItem(st, 0, 0);
        g.pose().popPose();
        g.drawString(tr, Ui.ellipsis(st.getHoverName().getString(), w - 44), x + 38, y + 6, 0xFFFFFFFF, false);
        if (!extraText.isEmpty()) g.drawString(tr, Ui.ellipsis(extraText, w - 44), x + 38, y + 18, 0xFF8A8FA8, false);
        return 34;
    }

    // ------------------------------------------------------------------ share_card

    static final MessageKinds.Renderer CARD = new MessageKinds.Renderer() {
        @Override
        public Component snippet(PhoneAppsClient.Msg m) {
            ItemStack st = stack(m);
            return ShareMessageKinds.snippet(m, () -> Component.translatable("tcgshop.msg.share.card_snippet", st.isEmpty() ? Component.literal("?") : st.getHoverName()));
        }

        @Override
        public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
            ItemStack st = stack(m);
            int h = 62;
            Ui.rounded(g, x, y, w, h, 6, BOX);
            Ui.roundedOutline(g, x, y, w, h, 6, BOX_LINE);
            if (st.isEmpty()) return y + h + 4;
            String id = CardInfo.id(st).toString();
            int have = ClientCollection.ownedStored(id);
            cardLine(g, st, x + 6, y + 4, w - 12, mx, my, have > 0 ? Component.translatable("tcgshop.owned.line_have", have).getString()
                    : Component.translatable("tcgshop.owned.line_missing").getString());
            int bw = (w - 24) / 3, by = y + h - 20;
            Ui.button(g, x + 8, by, bw, 16, Component.translatable("tcgshop.msg.share.view"), mx, my, true, 0xFF3A6FD8);
            sink.add(x + 8, by, bw, 16, () -> zoom(m, st, "share"));
            boolean wished = ClientCollection.wishlist.contains(id);
            Ui.button(g, x + 12 + bw, by, bw, 16, Component.translatable(wished ? "tcgshop.msg.share.unwish" : "tcgshop.msg.share.wish"), mx, my, true, 0xFFB0702A);
            sink.add(x + 12 + bw, by, bw, 16, () -> ClientCollection.action(BinderActionPayload.WISH_TOGGLE, id, 0));
            UUID from = from(m);
            Ui.button(g, x + 16 + bw * 2, by, bw, 16, Component.translatable("tcgshop.msg.share.make_offer"), mx, my, from != null, 0xFF2E8A4A);
            if (from != null) sink.add(x + 16 + bw * 2, by, bw, 16, () -> SocialClientApi.makeOffer(from, id));
            return y + h + 4;
        }
    };

    // ------------------------------------------------------------------ share_page

    static final MessageKinds.Renderer PAGE = new MessageKinds.Renderer() {
        @Override
        public Component snippet(PhoneAppsClient.Msg m) {
            return ShareMessageKinds.snippet(m, () -> Component.translatable("tcgshop.msg.share.page_snippet", m.extra().getString("ownerName")));
        }

        @Override
        public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
            CompoundTag e = m.extra();
            int h = 44;
            Ui.rounded(g, x, y, w, h, 6, BOX);
            Ui.roundedOutline(g, x, y, w, h, 6, BOX_LINE);
            String name = e.getString("name");
            int cards = 0;
            ListTag sl = e.getList("slots", Tag.TAG_STRING);
            for (int i = 0; i < sl.size(); i++) if (!sl.getString(i).isEmpty() && !sl.getString(i).startsWith("wish:")) cards++;
            Font tr = tr();
            g.drawString(tr, Ui.ellipsis(name.isEmpty() ? Component.translatable("tcgshop.msg.share.page_untitled").getString() : name, w - 16), x + 8, y + 5, 0xFFFFFFFF, false);
            g.drawString(tr, Component.translatable("tcgshop.msg.share.page_info", cards, e.getInt("layout")), x + 8, y + 15, 0xFF8A8FA8, false);
            int bw = Math.min(110, w - 16), by = y + h - 18;
            Ui.button(g, x + 8, by, bw, 15, Component.translatable("tcgshop.msg.share.view_page"), mx, my, true, 0xFF3A6FD8);
            sink.add(x + 8, by, bw, 15, () -> openPage(m));
            return y + h + 4;
        }
    };

    static void openPage(PhoneAppsClient.Msg m) {
        CompoundTag e = m.extra();
        List<String> slots = new ArrayList<>();
        ListTag sl = e.getList("slots", Tag.TAG_STRING);
        for (int i = 0; i < sl.size(); i++) slots.add(sl.getString(i));
        Map<Integer, ItemStack> specials = new HashMap<>();
        CompoundTag sp = e.getCompound("sp");
        for (String k : sp.getAllKeys()) {
            try {
                ItemStack st = SocialClientApi.load(sp.getCompound(k));
                if (!st.isEmpty()) specials.put(Integer.parseInt(k), st);
            } catch (NumberFormatException ignored) {
                // a bad key is skipped
            }
        }
        int layout = e.getInt("layout");
        if (layout != 4 && layout != 9 && layout != 12) layout = 9;
        PersonalBinderScreen.openReadOnly(e.getString("ownerName"), slots, specials, e.getString("bg"), e.getString("pattern"),
                e.getString("palette"), layout, e.getString("name"), Minecraft.getInstance().screen);
    }

    // ------------------------------------------------------------------ gift

    static final MessageKinds.Renderer GIFT = new MessageKinds.Renderer() {
        @Override
        public Component snippet(PhoneAppsClient.Msg m) {
            ItemStack st = stack(m);
            return ShareMessageKinds.snippet(m, () -> Component.translatable("tcgshop.msg.share.gift_snippet", m.extra().getInt("n"),
                    st.isEmpty() ? Component.literal("?") : st.getHoverName()));
        }

        @Override
        public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
            ItemStack st = stack(m);
            int h = 62;
            Ui.rounded(g, x, y, w, h, 6, 0x553A2A0A);
            Ui.roundedOutline(g, x, y, w, h, 6, Ui.GOLD);
            if (st.isEmpty()) return y + h + 4;
            int n = m.extra().getInt("n");
            cardLine(g, st, x + 6, y + 4, w - 12, mx, my, n > 1 ? Component.translatable("tcgshop.msg.share.gift_more", n - 1).getString() : "");
            Component where = Component.translatable(m.extra().getBoolean("pending") ? "tcgshop.msg.share.gift_on_join" : "tcgshop.msg.share.gift_filed");
            g.drawString(tr(), Ui.ellipsis(where.getString(), w - 100), x + 8, y + h - 15, 0xFFD8C8A0, false);
            int bw = 80, by = y + h - 20;
            Ui.button(g, x + w - 8 - bw, by, bw, 16, Component.translatable("tcgshop.msg.share.view"), mx, my, true, 0xFF3A6FD8);
            sink.add(x + w - 8 - bw, by, bw, 16, () -> zoom(m, st, "other"));
            return y + h + 4;
        }
    };

    // ------------------------------------------------------------------ trade_invite

    static final MessageKinds.Renderer INVITE = new MessageKinds.Renderer() {
        @Override
        @Nullable
        public Component snippet(PhoneAppsClient.Msg m) {
            return null;
        }

        @Override
        public int render(GuiGraphics g, PhoneAppsClient.Msg m, int x, int y, int w, int mx, int my, UpgradesPanel.Sink sink) {
            int h = 26;
            Ui.rounded(g, x, y, w, h, 6, BOX);
            Ui.roundedOutline(g, x, y, w, h, 6, TradeApp.COLOR);
            int bw = (w - 24) / 2, by = y + 5;
            int session = m.extra().getInt("session");
            Ui.button(g, x + 8, by, bw, 16, Component.translatable("tcgshop.social.accept"), mx, my, true, 0xFF2E8A4A);
            sink.add(x + 8, by, bw, 16, () -> {
                CompoundTag d = SocialClientApi.act("trade_accept");
                d.putInt("session", session);
                SocialClientApi.send(d);
                dev.tcgshop.client.screen.PhoneScreen.openTo("trade");
            });
            Ui.button(g, x + 16 + bw, by, bw, 16, Component.translatable("tcgshop.social.decline"), mx, my, true, 0xFF7A2A3A);
            sink.add(x + 16 + bw, by, bw, 16, () -> {
                CompoundTag d = SocialClientApi.act("trade_decline");
                d.putInt("session", session);
                SocialClientApi.send(d);
            });
            return y + h + 4;
        }
    };
}
