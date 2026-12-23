package dev.tcgshop.visitors.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.entity.TcgEntities;
import dev.tcgshop.pricing.PriceService;
import dev.tcgshop.visitors.SignedCards;
import dev.tcgshop.visitors.VisitorPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

/**
 * 2.0.0 (Phase 6) client side of the visitors: entity renderers (the three visitors with the NPC renderer, the Officer
 * with the uniformed guard renderer), the offer confirmation (VisitorPayloads.Open -> vanilla ConfirmScreen -> Act),
 * the "deck_recipe" phone message kind and the signed-card tooltip line.
 */
public final class VisitorsClient {
    private VisitorsClient() {}

    private static boolean done;

    public static void init() {
        if (done) return;
        done = true;
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.RETIRED_PRO, dev.tcgshop.client.render.TcgNpcRenderer::new);
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.CARD_ARTIST, dev.tcgshop.client.render.TcgNpcRenderer::new);
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.BINDER_KID, dev.tcgshop.client.render.TcgNpcRenderer::new);
        ClientPlatform.INSTANCE.entityRenderer(TcgEntities.OFFICER, dev.tcgshop.client.render.CustomerNpcRenderer::new);
        ClientPlatform.INSTANCE.receive(VisitorPayloads.Open.ID, p -> Minecraft.getInstance().execute(() -> open(p.data())));
        DeckRecipeKind.register();
        ClientEvents.TOOLTIP.register((stack, ctx, flag, lines) -> {
            if (!SignedCards.isSigned(stack)) return;
            lines.add(Math.min(1, lines.size()), Component.translatable("tcgshop.visitor.signed_tooltip", SignedCards.artist(stack))
                    .withStyle(ChatFormatting.LIGHT_PURPLE, ChatFormatting.ITALIC));
        });
    }

    private static ItemStack stack(Minecraft mc, CompoundTag t) {
        if (mc.level == null || t.isEmpty()) return ItemStack.EMPTY;
        return ItemStack.parse(mc.level.registryAccess(), t).orElse(ItemStack.EMPTY);
    }

    /** An offer from a visitor: ask, answer with the nonce. */
    private static void open(CompoundTag d) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        String kind = d.getString("k");
        long nonce = d.getLong("n");
        Component title, body;
        if (kind.equals("card_artist")) {
            ItemStack card = stack(mc, d.getCompound("card"));
            title = Component.translatable("tcgshop.visitor.card_artist.offer_title", d.getString("artist"));
            body = Component.translatable("tcgshop.visitor.card_artist.offer", card.getHoverName(), PriceService.format(d.getLong("fee")),
                    PriceService.format(d.getLong("value")), PriceService.format(d.getLong("signed")));
        } else if (kind.equals("binder_kid")) {
            ListTag give = d.getList("give", Tag.TAG_COMPOUND);
            MutableComponent names = Component.empty();
            for (int i = 0; i < give.size(); i++) {
                if (i > 0) names.append(", ");
                names.append(stack(mc, give.getCompound(i)).getHoverName());
            }
            ItemStack get = stack(mc, d.getCompound("get"));
            title = Component.translatable("tcgshop.visitor.binder_kid.offer_title");
            body = Component.translatable("tcgshop.visitor.binder_kid.offer", names, PriceService.format(d.getLong("giveValue")),
                    get.getHoverName(), PriceService.format(d.getLong("getValue")));
        } else return;
        Screen back = mc.screen;
        mc.setScreen(new ConfirmScreen(yes -> {
            CompoundTag a = new CompoundTag();
            a.putLong("n", nonce);
            a.putString("a", yes ? "accept" : "decline");
            if (ClientPlatform.INSTANCE.canSend(VisitorPayloads.Act.ID)) ClientPlatform.INSTANCE.send(new VisitorPayloads.Act(a));
            mc.setScreen(back);
        }, title, body));
    }
}
