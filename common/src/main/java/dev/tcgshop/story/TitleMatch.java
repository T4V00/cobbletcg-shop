package dev.tcgshop.story;

import dev.tcgshop.TcgShop;
import dev.tcgshop.ptcg.PtcgDuels;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/**
 * 2.3.0: the finale, the Title Match at the Cobbledome. Opens once every chapter is done and the
 * player holds all 15 TCG Gym badges, with the story on. Started from the Empire app (Cobbledome
 * Arena -> Title Match) or /tcgshop story titlematch: one TCG game against Don Cobbledome on the phone screen, with the
 * duel engine's AI at StoryConfig.titleMatchLevel (4 = challenger, the strongest search) playing his forced pool deck
 * StoryConfig.titleMatchDeck ("don_portfolio": the top Standard list, every card in its most expensive print). After
 * the cards he wants a Pokemon battle ({@link StoryFoes}): whoever wins both is TCG Champion ({@link Story#crown}); a loss gets a cold line from him and a retry after titleMatchRetryMinutes.
 */
public final class TitleMatch {
    private TitleMatch() {}

    /** Players whose Title Match is being played (runtime). */
    private static final Set<UUID> PLAYING = new HashSet<>();

    static void clear() {
        PLAYING.clear();
    }

    public static boolean playing(UUID u) {
        return PLAYING.contains(u);
    }

    /** Why the Title Match cannot start now ("" = it can). Lang key suffix of tcgshop.story.title.err.*. */
    public static String why(ServerPlayer p) {
        MinecraftServer s = p.server;
        UUID u = p.getUUID();
        if (!Story.enabled()) return "disabled";
        StoryState.Entry e = StoryState.get(s).entry(u);
        if (e.mode != StoryLogic.ON || !e.prologue) return "story_off";
        if (Story.champion(s, u)) return "champion";
        if (!StoryLogic.willPlay(Story.chapter(p))) return "dome";
        if (Story.tcgBadges(s, u) < StoryLogic.CREDENTIAL_BADGES) return "badges";
        if (PLAYING.contains(u)) return "playing";
        long wait = e.lastTry + StoryConfig.INSTANCE.titleMatchRetryMinutes * 60_000L - System.currentTimeMillis();
        if (e.titleLosses > 0 && wait > 0) return "wait";
        return "";
    }

    /** Starts the match (true) or tells the player why not (false). */
    public static boolean start(ServerPlayer p) {
        if (p == null) return false;
        String why = why(p);
        if (!why.isEmpty()) {
            StoryState.Entry e = StoryState.get(p.server).entry(p.getUUID());
            long mins = Math.max(1, (e.lastTry + StoryConfig.INSTANCE.titleMatchRetryMinutes * 60_000L - System.currentTimeMillis() + 59_999) / 60_000L);
            p.displayClientMessage(Component.translatable("tcgshop.story.title.err." + why, Story.tcgBadges(p.server, p.getUUID()),
                    StoryLogic.CREDENTIAL_BADGES, mins).withStyle(ChatFormatting.RED), false);
            return false;
        }
        if (StoryState.get(p.server).entry(p.getUUID()).beats.contains(StoryFoes.TITLE_CARDS)) return StoryFoes.don(p); // 2.6.0: the cards are won, the Pokemon battle is not
        StoryConfig c = StoryConfig.INSTANCE;
        MinecraftServer server = p.server;
        UUID who = p.getUUID();
        StoryState st = StoryState.get(server);
        StoryState.Entry e = st.entry(who);
        e.lastTry = System.currentTimeMillis();
        e.titleTries++;
        st.setDirty();
        PLAYING.add(who);
        p.sendSystemMessage(Component.translatable("tcgshop.story.title.start").withStyle(ChatFormatting.GOLD, ChatFormatting.BOLD));
        p.playNotifySound(SoundEvents.RAID_HORN.value(), SoundSource.PLAYERS, 0.6f, 1.4f);
        String opponent = "Don Cobbledome"; // a name, like the other AI opponents (the server has no client language)
        boolean ok;
        try {
            ok = PtcgDuels.startAi(p, null, PtcgDuels.Mode.CHALLENGE, c.titleMatchLevel, opponent, c.titleMatchFormat,
                    c.titleMatchDeck.isBlank() ? null : c.titleMatchDeck, null,
                    (winner, outcome) -> server.execute(() -> ended(server, who, winner, outcome)));
        } catch (RuntimeException ex) {
            TcgShop.LOGGER.warn("[story] the Title Match could not start: {}", ex.toString());
            ok = false;
        }
        if (!ok) PLAYING.remove(who);
        return ok;
    }

    private static void ended(MinecraftServer server, UUID who, java.util.UUID winner, int outcome) {
        PLAYING.remove(who);
        ServerPlayer p = server.getPlayerList().getPlayer(who);
        StoryState st = StoryState.get(server);
        StoryState.Entry e = st.entry(who);
        if (outcome == -2) { // never started (no deck for the format, engine loading, busy): the player was told why
            e.lastTry = 0;
            st.setDirty();
            return;
        }
        if (outcome != 1) { // a draw or an aborted match: free retry
            e.lastTry = 0;
            st.setDirty();
            if (p != null) p.sendSystemMessage(Component.translatable("tcgshop.story.title.void").withStyle(ChatFormatting.GRAY));
            return;
        }
        if (who.equals(winner)) {
            // 2.6.0: half of it. He does not leave it there: the same evening, a Pokemon battle (kept if they are offline now)
            e.beats.add(StoryFoes.TITLE_CARDS);
            e.lastTry = 0;
            e.titleLosses = 0;
            st.setDirty();
            if (p != null) {
                p.playNotifySound(SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 1f, 0.8f);
                p.sendSystemMessage(Component.translatable("tcgshop.story.title.half").withStyle(ChatFormatting.GOLD));
                StoryFoes.don(p);
            }
            TcgShop.LOGGER.info("[story] {} won the card half of the Title Match", who);
            return;
        }
        e.titleLosses++;
        st.setDirty();
        if (p != null) {
            long mins = StoryConfig.INSTANCE.titleMatchRetryMinutes;
            p.sendSystemMessage(Component.translatable("tcgshop.story.title.lost", mins).withStyle(ChatFormatting.GRAY));
        }
        if (StoryConfig.INSTANCE.donMessages) Story.don(server, who, e.titleLosses == 1 ? "don_lost" : "don_lost_again");
        if (p != null) {
            try {
                dev.tcgshop.partners.PartnerReactions.onTitleLost(p, e.titleLosses); // 2.3.0 (story phase 3)
            } catch (Throwable ignored) {
                // partners unavailable
            }
        }
    }
}
