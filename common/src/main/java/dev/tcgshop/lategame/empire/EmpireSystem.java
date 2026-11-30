package dev.tcgshop.lategame.empire;

import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * 1.3 (C2+) one late-game system of the Empire app (franchises, buying out Don Cobbledome, vending machines...).
 * <p>
 * How a system plugs in:
 * <ol>
 *   <li>Server: implement this interface in its own package (dev.tcgshop.lategame.&lt;feature&gt;) and register it with
 *       {@link Empire#register} from {@code LateGame.registerSystems()} (before the config loads, so its unlock price is
 *       written into config/tcgshop-lategame.json, key = {@link #id()}).</li>
 *   <li>Client: register its screen with {@code EmpireClient.registerPanel(id, factory)} (dev.tcgshop.lategame.empire.client),
 *       from {@code EmpireClient.registerPanels()}. A system without a panel is listed and can be unlocked, the hub then
 *       shows its description.</li>
 *   <li>Lang: {@code tcgshop.empire.sys.<id>.name}, {@code .desc} (one line for the hub card) and {@code .info} (the
 *       longer text shown before it is unlocked).</li>
 * </ol>
 * The hub lists every {@link #enabled()} system with its unlock price; unlocking needs the late game (Ranking capital of
 * LateGameConfig.lateGameCapital reached once) and is paid from the wallet. Each player keeps a persistent compound per
 * system ({@link Empire#data}) for its own state; whatever it writes in {@link #writeSync} reaches its client panel as
 * the entry's "data" tag, and the panel's actions arrive in {@link #handle}.
 */
public interface EmpireSystem {
    /** Stable id (lowercase, a-z0-9_): config key, lang key part and save key. */
    String id();

    /** Position in the hub (lower first). */
    default int order() {
        return 100;
    }

    /** Unlock price when the config has none (config/tcgshop-lategame.json empireUnlockPrices overrides it). */
    long defaultUnlockPrice();

    /** Item id shown on the hub card (e.g. "minecraft:gold_block"). */
    default String icon() {
        return "minecraft:gold_block";
    }

    /** false = hidden from the hub (turned off by its own config); stays unlocked for players who already paid. */
    default boolean enabled() {
        return true;
    }

    /** Called once right after the player paid the unlock price. */
    default void onUnlock(ServerPlayer player) {}

    /** The system's data for the player's panel (only called once it is unlocked). */
    default void writeSync(ServerPlayer player, CompoundTag out) {}

    /** A panel action (PhonePayloads.Act a = "emp_act", "sys" = id; only reaches unlocked systems). */
    default void handle(ServerPlayer player, CompoundTag data) {}

    /**
     * Ranking.refresh hook (every minute for online players and whenever the Ranking app asks), called for EVERY
     * registered system whether or not the player unlocked it (e.g. the trillionaire milestones watch the capital).
     */
    default void onCapital(ServerPlayer player, long capital) {}

    /** Value this system adds to the player's Ranking capital (assets: franchises, vending machines...). */
    default long assetValue(MinecraftServer server, UUID player) {
        return 0;
    }
}
