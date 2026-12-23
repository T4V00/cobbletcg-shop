package dev.tcgshop.social.friends.client;

import dev.tcgshop.client.binder.Catalog;
import dev.tcgshop.client.binder.CardZoom;
import dev.tcgshop.client.binder.ClientCollection;
import dev.tcgshop.client.binder.Ui;
import dev.tcgshop.client.phone.UpgradesPanel;
import dev.tcgshop.network.BinderActionPayload;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.0.0 (Phase 6): CardZoom extension (order 300) for a card someone shared with you (source "share") or seen on a
 * friend's shared binder page ("friend_page"): Wishlist toggle and Make offer (opens the Trade app inviting that friend,
 * asking for this card). 2.0.0: on my own cards (source "binder" / "personal") a Share button instead (share_card).
 */
public final class ShareZoomExt implements CardZoom.Extension {
    private static final Component WISH = Component.translatable("tcgshop.msg.share.wish"),
            UNWISH = Component.translatable("tcgshop.msg.share.unwish"), OFFER = Component.translatable("tcgshop.msg.share.make_offer"),
            SHARE = Component.translatable("tcgshop.msg.share.share_card");

    /** 2.0.0: the exact copy (context extra.st: variant / graded entry) or the card's standard stack. */
    private static net.minecraft.world.item.ItemStack snapshot(Catalog.Card card, CardZoom.Context ctx) {
        Minecraft mc = Minecraft.getInstance();
        if (ctx.extra() != null && ctx.extra().contains("st") && mc.level != null) {
            net.minecraft.world.item.ItemStack st = net.minecraft.world.item.ItemStack.parseOptional(mc.level.registryAccess(), ctx.extra().getCompound("st"));
            if (!st.isEmpty()) return st;
        }
        return card.stack();
    }

    @Nullable
    private static UUID partner(CardZoom.Context ctx) {
        if (ctx.from() != null) return ctx.from();
        if (ctx.fromName() == null || ctx.fromName().isEmpty()) return null;
        for (SocialClientApi.Friend f : SocialClientApi.friends()) if (f.name().equalsIgnoreCase(ctx.fromName())) return f.id();
        return null;
    }

    private static boolean applies(CardZoom.Context ctx) {
        return "share".equals(ctx.source()) || "friend_page".equals(ctx.source());
    }

    /** 2.0.0: one of my own cards (General / Personal Binder zoom): a "Share with a friend" button. */
    private static boolean mine(CardZoom.Context ctx, boolean owned) {
        return owned && ("binder".equals(ctx.source()) || "personal".equals(ctx.source()));
    }

    @Override
    public int height(Catalog.Card card, boolean owned, CardZoom.Context ctx, int width) {
        return applies(ctx) || mine(ctx, owned) ? 22 : 0;
    }

    @Override
    public void render(GuiGraphics g, Catalog.Card card, boolean owned, CardZoom.Context ctx, int x, int y, int w, int mouseX, int mouseY, UpgradesPanel.Sink sink) {
        if (mine(ctx, owned)) { // 2.0.0: share_card (the server checks that this exact copy is owned)
            int bw = Math.min(160, w - 8), bx = x + (w - bw) / 2;
            Ui.button(g, bx, y + 3, bw, 16, SHARE, mouseX, mouseY, true, 0xFF2E6FB8);
            sink.add(bx, y + 3, bw, 16, () -> SocialClientApi.shareCard(snapshot(card, ctx)));
            return;
        }
        if (!applies(ctx)) return;
        String id = card.key();
        UUID who = partner(ctx);
        Minecraft mc = Minecraft.getInstance();
        boolean self = who != null && mc.player != null && who.equals(mc.player.getUUID());
        int bw = Math.min(110, (w - 8) / 2), bx = x + (w - (bw * 2 + 8)) / 2;
        boolean wished = ClientCollection.wishlist.contains(id);
        Ui.button(g, bx, y + 3, bw, 16, wished ? UNWISH : WISH, mouseX, mouseY, true, 0xFFB0702A);
        sink.add(bx, y + 3, bw, 16, () -> ClientCollection.action(BinderActionPayload.WISH_TOGGLE, id, 0));
        boolean can = who != null && !self;
        Ui.button(g, bx + bw + 8, y + 3, bw, 16, OFFER, mouseX, mouseY, can, 0xFF2E8A4A);
        if (can) sink.add(bx + bw + 8, y + 3, bw, 16, () -> SocialClientApi.makeOffer(who, id));
    }
}
