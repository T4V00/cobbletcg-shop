package dev.tcgshop.client.partners.games;

import dev.masterball.api.client.art.CardArt;
import dev.masterball.api.platform.ClientPlatform;
import dev.masterball.api.platform.event.ClientEvents;
import dev.tcgshop.partners.games.GamePayloads;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

/**
 * 2.4.0: client side of the partner games: the summary of the last sync (for menus) and the way into the screens
 * ({@link #openDaily}, {@link #openPractice}, {@link #openQuiz}, {@link #openFavours}). Render thread only.
 */
public final class PartnerGamesClient {
    private PartnerGamesClient() {}

    private static CompoundTag sum = new CompoundTag();
    private static long sumAt;

    public static void init() {
        ClientPlatform.INSTANCE.receive(GamePayloads.State.ID, p -> Minecraft.getInstance().execute(() -> onState(p.data())));
        ClientEvents.DISCONNECT.register(mc -> mc.execute(() -> sum = new CompoundTag()));
    }

    // ------------------------------------------------------------------ entry points (back = the screen Escape returns to)

    public static void openDaily(@Nullable Screen back) {
        Minecraft.getInstance().setScreen(new PuzzleScreen(back, false, ""));
    }

    public static void openPractice(@Nullable Screen back) {
        Minecraft.getInstance().setScreen(new PracticeScreen(back));
    }

    public static void openQuiz(@Nullable Screen back) {
        Minecraft.getInstance().setScreen(new QuizScreen(back));
    }

    public static void openFavours(@Nullable Screen back) {
        Minecraft.getInstance().setScreen(new FavoursScreen(back));
    }

    // ------------------------------------------------------------------ summary (PartnerGames.write)

    /** Reads what PartnerGames.write put into a sync tag (nothing happens when it is not there). */
    public static void read(CompoundTag t) {
        if (!t.contains("games")) return;
        sum = t.getCompound("games");
        sumAt = Util.getMillis();
    }

    /** The games are on and there is a partner to play with. */
    public static boolean available() {
        return sum.getBoolean("on") && !sum.getString("p").isEmpty();
    }

    public static boolean practiceOn() { return available() && sum.getBoolean("practice"); }

    public static boolean shareOn() { return sum.getBoolean("share"); }

    /** This partner has a quiz and it is unlocked. */
    public static boolean quizOffered() { return available() && sum.getBoolean("quiz"); }

    public static boolean favoursOffered() { return available() && sum.getBoolean("fav"); }

    /** Today's puzzle: 0 = waiting, 1 = started, 2 = won, 3 = lost. */
    public static int today() { return secondsLeft() <= 0 ? 0 : sum.getInt("day"); }

    public static boolean quizDoneToday() { return secondsLeft() > 0 && sum.getBoolean("qday"); }

    private static int of(String partner, String k) { return sum.getCompound("each").getCompound(partner).getInt(k); }

    public static int wins(String partner) { return of(partner, "w"); }

    public static int streak(String partner) { return of(partner, "s"); }

    public static int bestStreak(String partner) { return of(partner, "b"); }

    public static int quizBest(String partner) { return of(partner, "q"); }

    public static int favours(String partner) { return of(partner, "f"); }

    public static int favourCount() { return sum.getInt("fn"); }

    /** Real seconds until the next in-game day at normal speed (sleeping makes it shorter: the next sync corrects it). */
    public static int secondsLeft() {
        return (int) Math.max(0, sum.getInt("left") / 20 - (Util.getMillis() - sumAt) / 1000);
    }

    // ------------------------------------------------------------------ network

    /** Can this client show official card pictures at all? (The generated faces do not show the Pokemon.) */
    static boolean art() {
        try {
            return !CardArt.original();
        } catch (Throwable t) {
            return false;
        }
    }

    static void send(String what, String text, int n, boolean practice) {
        if (ClientPlatform.INSTANCE.canSend(GamePayloads.Act.ID)) ClientPlatform.INSTANCE.send(new GamePayloads.Act(what, text, n, practice));
    }

    private static void onState(CompoundTag t) {
        read(t);
        if (Minecraft.getInstance().screen instanceof GameScreen s) s.onState(t);
    }
}
