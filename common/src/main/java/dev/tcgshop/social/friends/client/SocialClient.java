package dev.tcgshop.social.friends.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.client.binder.CardZoom;
import dev.tcgshop.client.phone.home.AppDef;
import dev.tcgshop.client.phone.home.PhoneAppRegistry;
import dev.tcgshop.social.friends.FriendPayloads;
import dev.tcgshop.social.friends.Gifts;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;

/**
 * 2.0.0 (Phase 6): client init of the friends features: friend_sync receiver, the Trade and Wonder Pick phone apps,
 * the Messages renderers of the social kinds, the CardZoom share extension and the "Gift from" tooltip line.
 */
public final class SocialClient {
    private SocialClient() {}

    private static boolean done;

    public static void init() {
        if (done) return;
        done = true;
        ClientPlatform.INSTANCE.receive(FriendPayloads.Sync.ID, p -> SocialClientApi.accept(p.data()));
        PhoneAppRegistry.register(AppDef.builder("trade", TradeApp.COLOR).icon(() -> new ItemStack(Items.EMERALD)).glyph("trade")
                .panel(TradeApp::new).build());
        PhoneAppRegistry.register(AppDef.builder("wonder", WonderApp.COLOR).icon(() -> new ItemStack(Items.AMETHYST_SHARD)).glyph("wonder")
                .panel(WonderApp::new).build());
        ShareMessageKinds.register();
        CardZoom.addExtension("social_share", 300, new ShareZoomExt());
        ClientEvents.DISCONNECT.register(mc -> {
            SocialClientApi.reset();
            ShareMessageKinds.reset();
        });
        ClientEvents.TOOLTIP.register((stack, ctx, flag, lines) -> {
            CustomData cd = stack.get(DataComponents.CUSTOM_DATA);
            if (cd == null || !cd.contains(Gifts.GIFT_FROM)) return;
            String from = cd.copyTag().getString(Gifts.GIFT_FROM); // only for gifted cards (rare), so the copy is fine
            lines.add(Component.translatable("tcgshop.social.gift_from", from).withStyle(ChatFormatting.LIGHT_PURPLE));
        });
    }
}
