package dev.tcgshop.client;

import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.entity.NpcAttention;
import dev.tcgshop.entity.NpcTalkRules;
import dev.tcgshop.network.NpcTalkPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

/**
 * 2.4.0: tells the server that a screen of an NPC is open (one small packet per second), so the NPC stays while you
 * read, haggle or shop. Generic on purpose: the first screen that opens after right-clicking an NPC is its screen,
 * whatever its class, so a new NPC window needs no code here. Screens the NPC opens on its own implement
 * {@link NpcScreen}. Rules: {@link NpcTalkRules.ScreenWatch}.
 */
public final class NpcTalkClient {
    private static final NpcTalkRules.ScreenWatch WATCH = new NpcTalkRules.ScreenWatch();
    private static long ticks;

    private NpcTalkClient() {}

    public static void init() {
        NpcAttention.clientClick = m -> WATCH.click(m.getId(), ticks);
        ClientEvents.TICK_END.register(NpcTalkClient::tick);
        ClientEvents.JOIN.register(mc -> mc.execute(WATCH::reset));
    }

    private static void tick(Minecraft mc) {
        ticks++;
        if (mc.level == null || mc.player == null) {
            WATCH.reset();
            return;
        }
        Screen s = mc.screen;
        WATCH.tick(ticks, kind(s), s instanceof NpcScreen n ? n.npcId() : -1);
        if (WATCH.closed < 0 && WATCH.beat < 0) return;
        if (!ClientPlatform.INSTANCE.canSend(NpcTalkPayload.ID)) return; // server without this version: its 15 s hold still works
        if (WATCH.closed >= 0) ClientPlatform.INSTANCE.send(new NpcTalkPayload(WATCH.closed, false));
        if (WATCH.beat >= 0) ClientPlatform.INSTANCE.send(new NpcTalkPayload(WATCH.beat, true));
    }

    private static int kind(Screen s) {
        if (s == null) return NpcTalkRules.ScreenWatch.NONE;
        if (s instanceof ChatScreen) return NpcTalkRules.ScreenWatch.CHAT; // offers made in chat: [Accept] [Decline]
        // opened by the player, or the conversation already led to something else (a match, a battle)
        if (s instanceof AbstractContainerScreen<?> || s instanceof PauseScreen || s instanceof DeathScreen
                || s instanceof dev.tcgshop.client.screen.PhoneScreen || s instanceof dev.tcgshop.client.screen.PtcgDuelScreen
                || s.getClass().getName().startsWith("com.cobblemon.")) return NpcTalkRules.ScreenWatch.NONE;
        return NpcTalkRules.ScreenWatch.OTHER;
    }
}
