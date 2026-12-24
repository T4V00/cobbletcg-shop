package dev.tcgshop.calls;

import dev.masterball.api.platform.Net;
import dev.tcgshop.partners.Partners;
import dev.tcgshop.phone.PhoneConfig;
import dev.tcgshop.phone.PhoneTier;
import dev.tcgshop.phone.PhoneUpgrades;
import dev.tcgshop.progress.Progress;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;

/**
 * 2.4.0: the contacts of the phone's Calls app, server side: who can be called, and why not. The rules live in
 * {@link #state} only (the app shows them, {@link Calls#contact} checks them again).
 */
public final class PhoneContacts {
    private PhoneContacts() {}

    public static final String PARTNER = "partner", OAK = "oak", WHOLESALER = "wholesaler", FURNITURE = "furniture", COLLECTOR = "collector";
    public static final List<String> KEYS = List.of(PARTNER, OAK, WHOLESALER, FURNITURE, COLLECTOR);

    /** why = "" (can be called), "tier" (needs phone tier {@code tier}), "today" (called less than a day ago: {@code left} seconds to go), "off" (turned off by the server) or "hidden" (not in the list). */
    public record State(String why, int tier, int left) {
        static final State READY = new State("", 0, 0), OFF = new State("off", 0, 0), HIDDEN = new State("hidden", 0, 0);

        public boolean ready() { return why.isEmpty(); }
    }

    public static State state(ServerPlayer p, String key) {
        CallsConfig cfg = CallsConfig.INSTANCE;
        PhoneConfig pc = PhoneConfig.INSTANCE;
        return switch (key) {
            case PARTNER -> cfg.enabled && cfg.professorApp ? State.READY : State.OFF;
            case OAK -> who(p, PARTNER).equals(who(p, OAK)) ? State.HIDDEN // Prof. Oak is the partner (or the region's professor) already
                    : cfg.enabled && cfg.professorApp ? State.READY : State.OFF;
            case WHOLESALER -> !cfg.enabled ? State.OFF
                    : dev.tcgshop.scene.SceneRunner.nextWholesaler(p) != null ? State.READY // they have something to say: any tier, no daily call
                    : daily(p, pc.callsEnabled, PhoneTier.CALL_TIER, false); // 2.7.3: the real state, not always «Available»
            case COLLECTOR -> daily(p, pc.callsEnabled, PhoneTier.CALL_TIER, false);
            case FURNITURE -> daily(p, pc.furnitureCallMinTier <= PhoneTier.MAX_LEVEL, pc.furnitureCallMinTier, true);
            default -> State.HIDDEN;
        };
    }

    /** Can the player's daily call bring the Wholesaler over? */
    static boolean visitReady(ServerPlayer p) {
        return daily(p, PhoneConfig.INSTANCE.callsEnabled, PhoneTier.CALL_TIER, false).ready();
    }

    /** Like {@link #who(String, String)} for everyone a call can show ("wholesaler", "don", "wren"... are no partners). */
    private static final java.util.Set<String> STORY_FACES = java.util.Set.of("don", "stranger", "emma", "jenny", "looker");

    /**
     * 2.7.1: Don Cobbledome ("stranger" before he has a name) calls the player, never the other way round: no «Call back»
     * for him anywhere (Recents, chat, phone messages). Takes a face ("don") or the form of the call log ("npc:don").
     */
    public static boolean onlyCallsYou(String who) {
        if (who == null) return false;
        String f = who.startsWith("npc:") ? who.substring(4) : who;
        return f.equals("don") || f.equals("stranger");
    }

    static String face(String face, String prof) {
        return face != null && (face.equals(WHOLESALER) || STORY_FACES.contains(face)) ? "npc:" + face : who(face, prof);
    }

    private static State daily(ServerPlayer p, boolean on, int tier, boolean furniture) {
        if (!on) return State.OFF;
        if (PhoneUpgrades.level(p) < tier) return new State("tier", tier, 0);
        int left = PhoneUpgrades.callLeft(p, furniture);
        return left > 0 ? new State("today", 0, left) : State.READY;
    }

    /** Who a contact is: "partner:&lt;id&gt;", "prof:&lt;id&gt;" or "npc:&lt;key&gt;" (the form of the call log). */
    public static String who(ServerPlayer p, String key) {
        if (key.equals(OAK)) return who(Calls.storyCaller(), "oak");
        if (!key.equals(PARTNER)) return "npc:" + key;
        String region = "";
        try {
            region = Progress.snapshot(p).region();
        } catch (Throwable ignored) {
            // progress unavailable: Prof. Oak
        }
        String partner = Calls.partnerOf(p);
        String prof = Calls.profOf(partner, region);
        return partner.isEmpty() && prof.equals("oak") ? who(p, OAK) : who(partner, prof);
    }

    static String who(String partner, String prof) {
        return partner != null && !partner.isEmpty() && Partners.find(partner) != null ? "partner:" + partner : "prof:" + prof;
    }

    /** The {@code phone} state: silent mode, the call log (newest first, with ages in seconds) and the contacts. */
    static CompoundTag write(ServerPlayer p) {
        CompoundTag t = CallPayloads.act("phone", 0);
        CallState.Entry e = CallState.get(p.server).entry(p.getUUID());
        t.putBoolean("silent", e.silent);
        t.putLong("seen", e.seenRec);
        t.put("log", writeLog(e, System.currentTimeMillis()));
        ListTag cs = new ListTag();
        for (String k : KEYS) {
            State s = state(p, k);
            if (s.why.equals("hidden")) continue;
            CompoundTag c = new CompoundTag();
            c.putString("k", k);
            c.putString("who", who(p, k));
            c.putString("why", s.why);
            c.putInt("tier", s.tier);
            c.putInt("left", s.left);
            cs.add(c);
        }
        t.put("contacts", cs);
        return t;
    }

    /** The log for the client, newest first (its script stays on the server). */
    static ListTag writeLog(CallState.Entry e, long now) {
        ListTag out = new ListTag();
        for (int i = e.log.size() - 1; i >= 0; i--) {
            CallState.Rec r = e.log.get(i);
            CompoundTag c = new CompoundTag();
            c.putLong("id", r.id);
            c.putString("t", r.type);
            c.putString("w", r.who);
            c.putLong("age", Math.max(0, (now - r.ms) / 1000));
            c.putBoolean("r", r.returned);
            out.add(c);
        }
        return out;
    }

    /** Sends the Calls app state (join, every change, and when the client asks). */
    public static void sync(ServerPlayer p) {
        if (p == null || !Net.INSTANCE.canSend(p, CallPayloads.State.ID)) return;
        Net.INSTANCE.send(p, new CallPayloads.State(write(p)));
    }
}
