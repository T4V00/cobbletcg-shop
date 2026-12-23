package dev.tcgshop.client.calls;

import com.mojang.blaze3d.platform.InputConstants;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.masterball.api.platform.event.PlayerEvents;
import dev.tcgshop.TcgShop;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallsConfig;
import dev.tcgshop.client.phone.MessageKinds;
import dev.tcgshop.client.phone.home.AppDef;
import dev.tcgshop.client.phone.home.PhoneAppRegistry;
import dev.tcgshop.client.screen.PhoneScreen;
import dev.tcgshop.item.TcgItems;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * 2.2.0: client init of the professor calls. How to answer a ringing call: the answer key (unbound by default, see
 * Controls), right-clicking any phone (sneak + right-click declines), opening the phone (the incoming-call screen
 * replaces it), or the [Answer] button in chat. Also: the ring banner, the vibration / ringtone (2.4.0: the Calls app is a built-in phone app, see CallsApp)
 * and the «Call back» phone messages.
 */
public final class CallsClient {
    private CallsClient() {}

    /** Answer a ringing professor call. Unbound by default (no key conflicts); the phone always works. */
    public static final KeyMapping ANSWER = ClientPlatform.INSTANCE.registerKey(new KeyMapping("key.tcgshop.answer_call",
            InputConstants.UNKNOWN.getValue(), "key.categories.tcgshop"));

    private static boolean done;

    public static void init() {
        if (done) return;
        done = true;
        ClientPlatform.INSTANCE.receive(CallPayloads.Ring.ID, p -> Minecraft.getInstance().execute(() -> ClientCall.onRing(p.data())));
        ClientPlatform.INSTANCE.receive(CallPayloads.State.ID, p -> Minecraft.getInstance().execute(() -> ClientCall.onState(p.data())));
        ClientPlatform.INSTANCE.clientReloadListener(ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, "call_dialogue"), ClientDialog::reload);

        ClientEvents.TICK_END.register(mc -> {
            ClientCall.tick(mc);
            if (mc.screen instanceof PhoneScreen && !ClientCallLog.synced()) ClientCallLog.request(3000); // 2.4.0
            dev.tcgshop.client.partners.Hangout.tick(mc); // 2.3.0 (phase 4): photo walk
            while (ANSWER.consumeClick()) if (ClientCall.ringing() != null) ClientCall.answer();
            // the phone was opened while ringing: the incoming-call screen takes its place (Decline returns to it)
            if (ClientCall.ringing() != null && mc.screen instanceof PhoneScreen ps)
                mc.setScreen(new IncomingCallScreen(ps, ClientCall.ringing()));
            // 2.3.0: the first phone use without a partner opens the partner picker over it (once per session)
            // 2.3.0 (story): before that, the first phone use plays Prof. Oak's prologue (new players) or the What's New
            // screen (players from older versions); the picker follows the prologue, never with the story off
            else if (ClientCall.ringing() == null && mc.screen instanceof PhoneScreen ps && CallsConfig.INSTANCE.enabled) {
                if (!dev.tcgshop.client.partners.ClientPartners.synced()) dev.tcgshop.client.partners.ClientPartners.requestSync();
                else if (dev.tcgshop.client.story.ClientStory.openOnPhone(mc, ps)) {
                    // the story screen took over
                } else if (dev.tcgshop.client.story.ClientStory.active() && dev.tcgshop.client.partners.ClientPartners.shouldPrompt()) {
                    dev.tcgshop.client.partners.ClientPartners.markPrompted();
                    mc.setScreen(new dev.tcgshop.client.partners.PartnerPickerScreen(ps, true));
                }
            }
        });
        ClientEvents.HUD.register((g, delta) -> RingBanner.hud(g));
        ClientEvents.SCREEN_RENDER.register((screen, g, mx, my, delta) -> RingBanner.screen(screen, g));
        // 2.3.0 (phase 4): the photo walk frame and the partner's hangout reactions
        ClientEvents.HUD.register((g, delta) -> {
            dev.tcgshop.client.partners.Hangout.hud(g);
            dev.tcgshop.client.partners.PartnerToast.hud(g);
        });
        ClientEvents.SCREEN_RENDER.register((screen, g, mx, my, delta) -> dev.tcgshop.client.partners.PartnerToast.screen(screen, g));

        // right-click with a phone while it rings: answer (sneak = decline); FAIL keeps the phone UI closed
        PlayerEvents.USE_ITEM.register((player, world, hand) -> {
            ItemStack stack = player.getItemInHand(hand);
            if (!world.isClientSide || ClientCall.ringing() == null) return InteractionResultHolder.pass(stack);
            if (!stack.is(TcgItems.TCG_PHONE) && !stack.is(TcgItems.BASIC_PHONE)) return InteractionResultHolder.pass(stack);
            Minecraft mc = Minecraft.getInstance();
            if (player != mc.player) return InteractionResultHolder.pass(stack);
            if (player.isShiftKeyDown()) mc.execute(ClientCall::decline);
            else mc.execute(ClientCall::answer);
            return InteractionResultHolder.fail(stack);
        });

        ClientEvents.DISCONNECT.register(mc -> mc.execute(() -> {
            ClientCall.reset();
            ClientCallLog.reset(); // 2.4.0
            dev.tcgshop.client.partners.ClientPartners.reset(); // 2.3.0 (not on JOIN: the server's sync may come first)
            dev.tcgshop.client.story.ClientStory.reset(); // 2.3.0 (story)
        }));
        ClientEvents.JOIN.register(mc -> ClientCall.reset());

        MessageKinds.register("call_back", CallBackKind.INSTANCE);
        MessageKinds.register(dev.tcgshop.story.Story.DON_KIND, dev.tcgshop.client.story.CobbledomeKind.INSTANCE); // 2.3.0 (story): Don's messages
        // 2.3.0 (phase 4): the Partner app (hangouts, rewards, fan art)
        PhoneAppRegistry.register(AppDef.builder("partner_app", 0xFFE0559A).icon(() -> new ItemStack(Items.CAKE)).glyph("heart")
                .visible(() -> CallsConfig.INSTANCE.enabled && CallsConfig.INSTANCE.bond && CallsConfig.INSTANCE.hangouts
                        && dev.tcgshop.client.story.ClientStory.active()) // 2.3.0 (story): no Partner app with the story off
                .panel(dev.tcgshop.client.partners.PartnerApp::new).build());
    }
}
