package dev.tcgshop.client.progress;

import com.mojang.blaze3d.platform.InputConstants;
import dev.masterball.api.platform.ClientPlatform;
import net.minecraft.client.KeyMapping;

/**
 * 2.2.0: the objectives HUD key. It ships UNBOUND (no default key, to avoid conflicts): until the player binds it in
 * Controls, the HUD shows "Assign a key to see details" in its footer.
 */
public final class ProgressKeys {
    public static final KeyMapping DETAILS = ClientPlatform.INSTANCE.registerKey(new KeyMapping(
            "key.tcgshop.progress_details", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.tcgshop"));
    /** 2.2.1: opens the "Move objectives HUD" screen; unbound by default (also reachable from the mod options). */
    public static final KeyMapping MOVE = ClientPlatform.INSTANCE.registerKey(new KeyMapping(
            "key.tcgshop.progress_move", InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.tcgshop"));

    private ProgressKeys() {}

    /** Forces the class (and so the key registration) to load during client init. */
    static void init() { }

    public static boolean unbound() {
        return DETAILS.isUnbound();
    }
}
