package dev.tcgshop.client.story;

import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.client.calls.ClientCall;
import dev.tcgshop.story.StoryLogic;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/**
 * 2.3.0: the client's copy of the player's story state (synced inside the partner sync, see story.Story#write): mode,
 * prologue seen, older save, What's New answered, act, TCG Champion, Fair Market, finale open. Opens the prologue / What's
 * New over the phone the first time it is used, and swaps the objectives HUD's chapter titles for the act titles while the
 * story is on. Render thread only.
 */
public final class ClientStory {
    private ClientStory() {}

    private static boolean synced, enabled = true, legacy, prologue, champion, fair, finaleOpen;
    private static int mode = StoryLogic.UNDECIDED, act;
    private static String whatsNew = "";
    /** A story screen already opened by itself this session (closed with Esc: it comes back next session). */
    private static boolean shown;

    public static void onSync(CompoundTag t) {
        if (t == null || t.isEmpty()) return;
        enabled = !t.contains("en") || t.getBoolean("en");
        mode = t.getInt("m");
        legacy = t.getBoolean("lg");
        prologue = t.getBoolean("pr");
        whatsNew = t.getString("wn");
        act = t.getInt("act");
        champion = t.getBoolean("ch");
        fair = t.getBoolean("fm");
        finaleOpen = t.getBoolean("fo");
        synced = true;
    }

    public static void reset() {
        synced = false;
        enabled = true;
        legacy = prologue = champion = fair = finaleOpen = false;
        mode = StoryLogic.UNDECIDED;
        act = 0;
        whatsNew = "";
        shown = false;
    }

    public static boolean synced() {
        return synced;
    }

    public static boolean enabled() {
        return enabled;
    }

    public static int mode() {
        return mode;
    }

    public static boolean legacy() {
        return legacy;
    }

    /** Story calls and partners run (story on + prologue seen, or the story system switched off). */
    public static boolean active() {
        return StoryLogic.active(enabled, mode, prologue);
    }

    /** The story is on (its titles and acts are shown). */
    public static boolean on() {
        return enabled && mode == StoryLogic.ON;
    }

    public static boolean champion() {
        return champion;
    }

    public static boolean fairMarket() {
        return fair;
    }

    public static boolean finaleOpen() {
        return on() && prologue && finaleOpen && !champion;
    }

    public static int act() {
        return act;
    }

    /** "Act II · Word of Mouth" for the Professor app (null with the story off or before act 1). */
    public static @Nullable Component actTitle() {
        if (!on() || !prologue || act < StoryLogic.ACT_COUNTER) return null;
        return Component.translatable(StoryLogic.actKey(act));
    }

    // ------------------------------------------------------------------ objectives HUD (client.progress.ClientProgress)

    /** The chapter's title key: the act title with the story on (when the lang has it), the plain chapter name otherwise. */
    public static String chapterKey(int chapter, String plain) {
        String k = StoryLogic.chapterKey(chapter);
        return on() && I18n.exists(k) ? k : plain;
    }

    public static String chapterDescKey(int chapter, String plain) {
        String k = StoryLogic.chapterDescKey(chapter);
        return on() && I18n.exists(k) ? k : plain;
    }

    // ------------------------------------------------------------------ phone

    /**
     * CallsClient tick with the phone open and nothing ringing: opens the prologue / What's New once. True if a story
     * screen was opened (the caller does nothing else this tick).
     */
    public static boolean openOnPhone(Minecraft mc, Screen phone) {
        if (!synced || shown) return false;
        StoryLogic.Screen s = StoryLogic.onPhoneOpen(enabled, mode, legacy, prologue);
        if (s == StoryLogic.Screen.NONE) return false;
        shown = true;
        if (s == StoryLogic.Screen.WHATS_NEW || s == StoryLogic.Screen.PROLOGUE_LEGACY && !whatsNew.equals(StoryLogic.VERSION)) mc.setScreen(new WhatsNewScreen(phone));
        else ring(); // 2.4.0: the phone rings in your hand; answering is up to you
        return true;
    }

    /** 2.4.0: asks the server for the first call (the incoming-call screen opens over the phone when it rings). */
    static void ring() {
        CompoundTag t = CallPayloads.act("story", 0);
        t.putString("op", "prologue");
        ClientCall.send(t);
    }

    /** Settings > Story turned it on: the prologue may play at once (still over the phone). */
    static void allowAgain() {
        shown = false;
    }

    /** C2S story action ({a: "story", op}). Optimistic local update so the next tick does not reopen anything. */
    public static void send(String op) {
        CompoundTag t = CallPayloads.act("story", 0);
        t.putString("op", op);
        ClientCall.send(t);
        if (!op.equals("title") && !op.equals("whatsnew_seen")) mode = StoryLogic.apply(mode, op);
        if (op.equals("prologue_done")) prologue = true;
        if (op.equals("start") || op.equals("keep") || op.equals("prologue_done")) whatsNew = StoryLogic.VERSION;
    }
}
