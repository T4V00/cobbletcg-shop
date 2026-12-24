package dev.tcgshop.client.calls;

import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.calls.CallState;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/**
 * 2.4.0: the client's copy of the Calls app state (server: calls.PhoneContacts): silent mode, the last calls and the
 * contacts with why they cannot be called. Render thread only.
 */
public final class ClientCallLog {
    private ClientCallLog() {}

    /** One logged call; type and who as in CallState.Rec; age = seconds when it was received. */
    public record Rec(long id, String type, String who, long age, boolean returned) {
        public boolean unanswered() {
            return type.equals(CallState.MISSED) || type.equals(CallState.DECLINED) || type.equals(CallState.SILENCED);
        }
    }

    /** A contact; why = "", "tier", "today" or "off" (PhoneContacts.State); left = seconds to wait when it was received. */
    public record Contact(String key, String who, String why, int tier, int left) {}

    private static boolean synced, silent;
    private static long seen, receivedMs, requestedMs = -100_000;
    private static List<Rec> log = List.of();
    private static List<Contact> contacts = List.of();

    public static boolean synced() { return synced; }

    public static boolean silent() { return silent; }

    /** Newest first. */
    public static List<Rec> log() { return log; }

    public static List<Contact> contacts() { return contacts; }

    /** Seconds since a call, now. */
    public static long age(Rec r) { return r.age() + (Util.getMillis() - receivedMs) / 1000; }

    /** 2.7.3: minutes until that contact can be called again, now (at least 1). */
    public static int minutesLeft(Contact c) {
        return dev.tcgshop.phone.PhoneUpgrades.minutes(c.left() - (int) ((Util.getMillis() - receivedMs) / 1000));
    }

    /** Calls the player did not hear and has not looked at (badge of the Calls app). */
    public static int unseen() {
        int n = 0;
        for (Rec r : log) if (r.id() > seen && !r.returned() && (r.type().equals(CallState.MISSED) || r.type().equals(CallState.SILENCED))) n++;
        return n;
    }

    static void onSync(CompoundTag t) {
        synced = true;
        silent = t.getBoolean("silent");
        seen = t.getLong("seen");
        receivedMs = Util.getMillis();
        List<Rec> l = new ArrayList<>();
        ListTag lt = t.getList("log", Tag.TAG_COMPOUND);
        for (int i = 0; i < lt.size(); i++) {
            CompoundTag c = lt.getCompound(i);
            l.add(new Rec(c.getLong("id"), c.getString("t"), c.getString("w"), c.getLong("age"), c.getBoolean("r")));
        }
        log = l;
        List<Contact> cs = new ArrayList<>();
        ListTag ct = t.getList("contacts", Tag.TAG_COMPOUND);
        for (int i = 0; i < ct.size(); i++) {
            CompoundTag c = ct.getCompound(i);
            cs.add(new Contact(c.getString("k"), c.getString("who"), c.getString("why"), c.getInt("tier"), c.getInt("left")));
        }
        contacts = cs;
    }

    static void reset() {
        synced = silent = false;
        seen = 0;
        log = List.of();
        contacts = List.of();
        requestedMs = -100_000;
    }

    /** Asks for a fresh state, at most once every {@code everyMs}. */
    public static void request(long everyMs) {
        long now = Util.getMillis();
        if (now - requestedMs < everyMs) return;
        requestedMs = now;
        ClientCall.send(CallPayloads.act("phone_sync", 0));
    }

    /** Silent mode on / off (Calls app, status bar, Settings): shown at once, stored by the server. */
    public static void setSilent(boolean on) {
        if (!synced) { // no answer from the server yet: nothing to toggle
            request(1000);
            return;
        }
        silent = on;
        CompoundTag t = CallPayloads.act("silent", 0);
        t.putBoolean("on", on);
        ClientCall.send(t);
    }

    public static void contact(String key) {
        CompoundTag t = CallPayloads.act("contact", 0);
        t.putString("k", key);
        ClientCall.send(t);
    }

    static void callBack(Rec r) {
        CompoundTag t = CallPayloads.act("recent", 0);
        t.putLong("n", r.id());
        ClientCall.send(t);
    }

    static void markSeen() {
        if (unseen() == 0) return;
        seen = log.get(0).id();
        ClientCall.send(CallPayloads.act("recents_seen", 0));
    }
}
