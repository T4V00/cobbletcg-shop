package dev.tcgshop.calls;

import dev.tcgshop.TcgShop;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;

/**
 * 2.2.0: professor call sounds. assets/tcgshop/sounds.json points them to tuned vanilla events (no new audio files):
 * phone.vibrate = a low buzz, phone.ring = a chime note the client plays as a per-professor melody, phone.answer /
 * phone.hangup = UI clicks, phone.blip = the soft talk blip.
 */
public final class CallSounds {
    private CallSounds() {}

    public static final SoundEvent VIBRATE = register("phone.vibrate");
    public static final SoundEvent RING = register("phone.ring");
    public static final SoundEvent ANSWER = register("phone.answer");
    public static final SoundEvent HANGUP = register("phone.hangup");
    public static final SoundEvent BLIP = register("phone.blip");

    private static SoundEvent register(String name) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath(TcgShop.MOD_ID, name);
        return Registry.register(BuiltInRegistries.SOUND_EVENT, id, SoundEvent.createVariableRangeEvent(id));
    }

    /** Loads the class (registers the events) during mod init. */
    public static void init() {}
}
