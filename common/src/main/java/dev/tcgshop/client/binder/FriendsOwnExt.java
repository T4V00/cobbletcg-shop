package dev.tcgshop.client.binder;

import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.social.friends.client.SocialClientApi;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 2.0.0: CardZoom extension (order 100): "Friends who own this": friends with copies of the card in their General
 * Binder (SocialClientApi.requestOwners / owners), each with a "Make offer" button that opens the Trade app with that
 * card requested. Asks the server when the card changes and again at most every 10 s while the view stays open.
 * Hidden when you have no friends. Row texts are rebuilt only when the owners list changes.
 */
public final class FriendsOwnExt implements CardZoom.Extension {
    private static final int MAX_ROWS = 4, ROW_H = 14, HEAD_H = 14;
    private static final long REFRESH_MS = 10_000;

    private String asked;
    private long askedAt;
    private List<SocialClientApi.Owner> rowsFor;
    private final List<String> rowNames = new ArrayList<>(), rowCopies = new ArrayList<>();
    private final List<UUID> rowIds = new ArrayList<>();
    private final List<Boolean> rowOnline = new ArrayList<>();
    private int more;
    private boolean failed;

    private static String cardId(Catalog.Card c) {
        return c.id().toString();
    }

    @Override
    public int height(Catalog.Card card, boolean owned, CardZoom.Context ctx, int width) {
        if (failed) return 0;
        try {
            if (SocialClientApi.friends().isEmpty()) return 0;
            String id = cardId(card);
            long now = System.currentTimeMillis();
            if (!id.equals(asked) || now - askedAt > REFRESH_MS) {
                asked = id;
                askedAt = now;
                SocialClientApi.requestOwners(id);
            }
            List<SocialClientApi.Owner> owners = SocialClientApi.owners(id);
            if (owners == null || owners.isEmpty()) return HEAD_H + 12;
            return HEAD_H + Math.min(MAX_ROWS, owners.size()) * ROW_H + (owners.size() > MAX_ROWS ? 10 : 0) + 2;
        } catch (RuntimeException | LinkageError e) { // 2.0.0: social layer unavailable: the extension turns itself off
            failed = true;
            dev.tcgshop.TcgShop.LOGGER.warn("Friends-who-own-this disabled: {}", e.toString());
            return 0;
        }
    }

    private void rebuildRows(List<SocialClientApi.Owner> owners) {
        rowsFor = owners;
        rowNames.clear();
        rowCopies.clear();
        rowIds.clear();
        rowOnline.clear();
        if (owners == null) { more = 0; return; }
        // online friends first, then most copies
        List<SocialClientApi.Owner> sorted = new ArrayList<>(owners);
        sorted.sort((a, b) -> a.online() != b.online() ? (a.online() ? -1 : 1) : Integer.compare(b.copies(), a.copies()));
        for (int i = 0; i < Math.min(MAX_ROWS, sorted.size()); i++) {
            SocialClientApi.Owner o = sorted.get(i);
            rowNames.add(o.name());
            rowCopies.add("x" + o.copies());
            rowIds.add(o.id());
            rowOnline.add(o.online());
        }
        more = Math.max(0, sorted.size() - MAX_ROWS);
    }

    @Override
    public void render(GuiGraphics g, Catalog.Card card, boolean owned, CardZoom.Context ctx, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        var font = Ui.font();
        String id = cardId(card);
        List<SocialClientApi.Owner> owners = SocialClientApi.owners(id);
        if (owners != rowsFor) rebuildRows(owners);
        int h = owners == null || owners.isEmpty() ? HEAD_H + 12
                : HEAD_H + rowNames.size() * ROW_H + (more > 0 ? 10 : 0) + 2;
        Ui.round(g, x, y, w, h, 0xCC12141F);
        g.drawString(font, Component.translatable("tcgshop.binderui.friends_own").withStyle(ChatFormatting.BOLD), x + 5, y + 4, Ui.GOLD, false);
        int ry = y + HEAD_H;
        if (owners == null) {
            g.drawString(font, Component.translatable("tcgshop.binderui.friends_own_loading"), x + 5, ry, Ui.MUTED, false);
            return;
        }
        if (owners.isEmpty()) {
            g.drawString(font, Component.translatable("tcgshop.binderui.friends_own_none"), x + 5, ry, Ui.MUTED, false);
            return;
        }
        boolean canOffer = !"trade".equals(ctx.source());
        Component offer = Component.translatable("tcgshop.binderui.make_offer");
        int bw = font.width(offer) + 10;
        for (int i = 0; i < rowNames.size(); i++) {
            boolean online = rowOnline.get(i);
            g.fill(x + 6, ry + 4, x + 10, ry + 8, online ? 0xFF43C463 : 0xFF6A6F8C);
            String copies = rowCopies.get(i);
            int cx = x + w - (canOffer ? bw + 10 : 6) - font.width(copies);
            g.drawString(font, Ui.ellipsis(rowNames.get(i), cx - x - 20), x + 14, ry + 2, online ? Ui.TEXT : Ui.MUTED, false);
            g.drawString(font, copies, cx, ry + 2, 0xFF8BE08B, false);
            if (canOffer) {
                int bx = x + w - bw - 5;
                Ui.button(g, bx, ry, bw, 12, offer, mouseX, mouseY, true, 0xFF2F6FB0);
                UUID friend = rowIds.get(i);
                sink.add(bx, ry, bw, 12, () -> {
                    try { SocialClientApi.makeOffer(friend, id); } catch (RuntimeException e) {
                        dev.tcgshop.TcgShop.LOGGER.warn("Make offer failed: {}", e.toString());
                    }
                });
            }
            ry += ROW_H;
        }
        if (more > 0) g.drawString(font, Component.translatable("tcgshop.binderui.friends_own_more", more), x + 14, ry, Ui.MUTED, false);
    }
}
