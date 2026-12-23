package dev.tcgshop.client.calls;

import dev.masterball.api.platform.ClientPlatform;
import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallQueue;
import dev.tcgshop.calls.CallSounds;
import dev.tcgshop.calls.CallsConfig;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import org.jetbrains.annotations.Nullable;

/**
 * 2.2.0: the client's phone line: the call that is ringing (banner, vibration, ringtone), the last context the server
 * sent and the actions (answer / decline / dial / call back). Render thread only.
 */
public final class ClientCall {
    private ClientCall() {}

    private static @Nullable CallQueue.Call ringing;
    private static CompoundTag ringCtx = new CompoundTag();
    private static long ringStartMs, ringMs;
    /** The last context received (Professor app header, call back box). */
    private static CompoundTag lastCtx = new CompoundTag();
    private static int lastBuzz = -1, lastNote = -1;

    // ------------------------------------------------------------------ state

    public static @Nullable CallQueue.Call ringing() {
        return ringing;
    }

    public static CompoundTag ringCtx() {
        return ringCtx;
    }

    public static CompoundTag lastCtx() {
        return lastCtx;
    }

    /** 0..1 of the ring time left. */
    public static float ringLeft() {
        if (ringing == null || ringMs <= 0) return 0;
        return Math.max(0, 1f - (Util.getMillis() - ringStartMs) / (float) ringMs);
    }

    public static long ringElapsedMs() {
        return ringing == null ? 0 : Util.getMillis() - ringStartMs;
    }

    public static void reset() {
        ringing = null;
        ringCtx = new CompoundTag();
        lastCtx = new CompoundTag();
    }

    // ------------------------------------------------------------------ server messages

    static void onRing(CompoundTag t) {
        CallQueue.Call c = CallPayloads.readCall(t);
        CompoundTag ctx = t.getCompound("ctx");
        lastCtx = ctx;
        if (c.direct()) { // the player placed it: straight to the call screen, "Calling Prof. X..."
            ringing = null;
            Minecraft.getInstance().setScreen(new CallScreen(c, ctx, CallScreen.Mode.DIALING));
            return;
        }
        ringing = c;
        ringCtx = ctx;
        ringStartMs = Util.getMillis();
        ringMs = Math.max(1000, t.getInt("ringTicks") * 50L);
        lastBuzz = -1;
        lastNote = -1;
    }

    static void onState(CompoundTag t) {
        String a = t.getString("a");
        long id = t.getLong("id");
        Minecraft mc = Minecraft.getInstance();
        switch (a) {
            case "stop", "missed" -> {
                if (ringing != null && ringing.id() == id) {
                    ringing = null;
                    if (mc.screen instanceof IncomingCallScreen s) s.ringEnded();
                    ui(CallSounds.HANGUP, 1.3f, 0.5f);
                }
                if (mc.screen instanceof CallScreen s && s.callId() == id) s.serverEnded();
            }
            case "answered" -> { // answered from the chat button: open the screen without sending the answer again
                if (ringing != null && ringing.id() == id) {
                    CallQueue.Call c = ringing;
                    ringing = null;
                    mc.setScreen(new CallScreen(c, ringCtx, CallScreen.Mode.INCOMING));
                }
            }
            case "partner" -> {
                dev.tcgshop.client.partners.ClientPartners.onSync(t); // 2.3.0
                dev.tcgshop.client.story.ClientStory.onSync(t.getCompound("story")); // 2.3.0 (story)
            }
            case "bond" -> { // 2.3.0 (phase 3): bond changed (the call screen shows the hearts gained)
                dev.tcgshop.client.partners.ClientPartners.onBond(t);
                if (mc.screen instanceof CallScreen s) s.bondGained(t.getInt("d"));
            }
            case "gift" -> { // 2.3.0 (phase 3): the partner's reaction to a gift
                dev.tcgshop.client.partners.ClientPartners.onGift(t);
                if (mc.screen instanceof dev.tcgshop.client.partners.GiftScreen s) s.onResult(t);
            }
            case "phone" -> ClientCallLog.onSync(t); // 2.4.0: Calls app
            case "hangout" -> dev.tcgshop.client.partners.ClientPartners.onHangout(t); // 2.3.0 (phase 4)
            case "hangout_result" -> dev.tcgshop.client.partners.ClientPartners.onHangoutResult(t);
            case "scene" -> { // 2.4.0: what they say next and what you may answer
                if (mc.screen instanceof CallScreen s && s.callId() == id) s.onScene(t);
            }
            case "refused" -> {
                if (mc.screen instanceof CallScreen s && s.dialing()) s.noAnswer();
                else if (mc.screen instanceof dev.tcgshop.client.screen.PhoneScreen) CallsApp.refused(t.getInt("s"));
            }
            default -> {}
        }
    }

    // ------------------------------------------------------------------ player actions

    public static void answer() {
        if (ringing == null) return;
        CallQueue.Call c = ringing;
        ringing = null;
        send(CallPayloads.act("answer", c.id()));
        ui(CallSounds.ANSWER, 1f, 0.8f);
        Minecraft.getInstance().setScreen(new CallScreen(c, ringCtx, CallScreen.Mode.INCOMING));
    }

    public static void decline() {
        if (ringing == null) return;
        long id = ringing.id();
        ringing = null;
        send(CallPayloads.act("decline", id));
        ui(CallSounds.HANGUP, 0.9f, 0.8f);
    }

    public static void callBack(long msgId) {
        CompoundTag t = CallPayloads.act("callback", 0);
        t.putLong("msg", msgId);
        send(t);
    }

    public static void send(CompoundTag t) { // 2.3.0: public (partner picker)
        if (ClientPlatform.INSTANCE.canSend(CallPayloads.Act.ID)) ClientPlatform.INSTANCE.send(new CallPayloads.Act(t));
    }

    static void ui(SoundEvent e, float pitch, float vol) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(e, pitch, vol));
    }

    // ------------------------------------------------------------------ ringing sounds (client tick)

    /** Ringtone of each professor: semitones above F#3 (note-block pitch 2^((n-12)/12)), one note every 150 ms. */
    private static int[] melody(String prof) {
        return switch (prof) {
            case "elm" -> new int[]{14, 17, 21, 17, 14, 21};
            case "birch" -> new int[]{9, 13, 16, 21, 16, 13};
            case "rowan" -> new int[]{7, 12, 10, 7, 5, 7};
            default -> new int[]{12, 16, 19, 24, 19, 16};
        };
    }

    /**
     * 2.3.0: a non-legacy partner's ringtone from partners.json (voice.ring), else the professor's melody.
     * 2.3.0 (phase 3): the partner's own ringtone is a bond reward (Acquaintance, bond 10+; the ring context's "bond").
     */
    static int[] ringtone(String partner, String prof, int bond) {
        dev.tcgshop.partners.Partners.Partner p = dev.tcgshop.partners.Partners.find(partner);
        if (p != null && (!p.legacy() || dev.tcgshop.partners.PartnerLines.voiced(p.id())) && p.voice().ring() != null && dev.tcgshop.partners.Bond.ringtone(bond)) return p.voice().ring();
        return melody(prof);
    }

    static void tick(Minecraft mc) {
        if (ringing == null) return;
        long el = ringElapsedMs();
        if (el > ringMs + 2000) { // the server's "missed" never came (lag / old server): drop it locally
            ringing = null;
            return;
        }
        // vibration: two short buzzes every 1.2 s
        int buzz = (int) (el / 250);
        if (buzz != lastBuzz) {
            lastBuzz = buzz;
            int phase = (int) ((el % 1200) / 250);
            if (phase == 0 || phase == 1) ui(CallSounds.VIBRATE, 1.0f, 0.55f);
        }
        // ringtone: the professor's 6-note melody in the first 900 ms of every 2.4 s
        float vol = (float) CallsConfig.INSTANCE.ringtoneVolume;
        if (vol > 0.01f) {
            int note = (int) (el / 150);
            if (note != lastNote) {
                lastNote = note;
                int step = (int) ((el % 2400) / 150);
                int[] m = ringtone(ringCtx.getString("partner"), ringing.prof(), ringCtx.getInt("bond")); // 2.3.0: the partner's own ringtone (bond 10+)
                if (step < m.length) ui(CallSounds.RING, (float) Math.pow(2, (m[step] - 12) / 12.0), vol * 0.6f);
            }
        }
    }
}
