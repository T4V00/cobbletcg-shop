package dev.tcgshop.client.partners;

import dev.tcgshop.calls.CallPayloads;
import dev.tcgshop.client.calls.ClientCall;
import dev.tcgshop.partners.Partners;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;

/**
 * 2.3.0: the client's copy of the player's partner choice (server-side in CallState, synced by the calls State payload
 * {a: "partner", p, all, on}) and the picker prompt state of this session. Render thread only.
 */
public final class ClientPartners {
    private ClientPartners() {}

    private static String partner = "";
    private static boolean synced, all, callsOn = true;
    /** The picker already opened by itself this session (chosen, «Decide later» or closed). */
    private static boolean prompted;
    private static long askedAt = -1;
    /** 2.3.0 (phase 3): bond per partner, gift already given today, bond switched on (server config). */
    private static final java.util.Map<String, Integer> BOND = new java.util.HashMap<>();
    private static boolean giftToday, bondOn = true;
    /** 2.3.0 (phase 4): hangout / shift days (compared with the client's day), the waiting hangout, app on, calendar. */
    private static long hangoutDay = -1, shiftDay = -1, syncDay = -1;
    private static String waiting = "", lastWhy = "";
    private static boolean hangoutsOn = true;
    private static int monthDays = 8;

    /** 2.4.0: what the bond with the active partner is made of: work for the gates, trust / spar / mischief, talks had. */
    public record Memory(String scene, long day, java.util.List<String> answers) {}

    private static final dev.tcgshop.partners.BondGates.Work NO_WORK = new dev.tcgshop.partners.BondGates.Work(0, 0, 0, 0);
    private static dev.tcgshop.partners.BondGates.Work work = NO_WORK;
    private static int[] axes = new int[3];
    private static String route = "";
    private static final java.util.List<Memory> JOURNAL = new java.util.ArrayList<>();

    public static dev.tcgshop.partners.BondGates.Work work() {
        return work;
    }

    /** trust, spar, mischief. */
    public static int[] axes() {
        return axes;
    }

    /** The route taken ("" = not decided yet). */
    public static String route() {
        return route;
    }

    public static java.util.List<Memory> journal() {
        return JOURNAL;
    }

    /** The chosen partner ("" = not chosen or unknown to this client's roster). */
    public static String current() {
        return partner;
    }

    public static boolean synced() {
        return synced;
    }

    /** Every partner selectable (server config allPartners). */
    public static boolean all() {
        return all;
    }

    public static void onSync(CompoundTag t) {
        String p = t.getString("p");
        partner = Partners.find(p) != null ? p : "";
        all = t.getBoolean("all");
        callsOn = !t.contains("on") || t.getBoolean("on");
        // 2.3.0 (phase 3): bond
        BOND.clear();
        net.minecraft.nbt.CompoundTag b = t.getCompound("bond");
        for (String k : b.getAllKeys()) BOND.put(k, b.getInt(k));
        giftToday = t.getBoolean("gd");
        bondOn = !t.contains("bon") || t.getBoolean("bon");
        // 2.3.0 (phase 4): hangouts
        hangoutDay = t.contains("hgDay") ? t.getLong("hgDay") : -1;
        shiftDay = t.contains("shDay") ? t.getLong("shDay") : -1;
        waiting = t.getString("hk");
        hangoutsOn = !t.contains("hon") || t.getBoolean("hon");
        CompoundTag wk = t.getCompound("work"); // 2.4.0
        int[] w = wk.getIntArray("w");
        work = w.length == 4 ? new dev.tcgshop.partners.BondGates.Work(w[0], w[1], w[2], w[3]) : NO_WORK;
        axes = wk.getIntArray("ax").length == 3 ? wk.getIntArray("ax") : new int[3];
        route = wk.getString("rt");
        JOURNAL.clear();
        net.minecraft.nbt.ListTag j = wk.getList("j", net.minecraft.nbt.Tag.TAG_COMPOUND);
        for (int i = j.size() - 1; i >= 0; i--) { // newest first
            CompoundTag c = j.getCompound(i);
            java.util.List<String> a = new java.util.ArrayList<>();
            net.minecraft.nbt.ListTag al = c.getList("a", net.minecraft.nbt.Tag.TAG_STRING);
            for (int k = 0; k < al.size(); k++) a.add(al.getString(k));
            JOURNAL.add(new Memory(c.getString("s"), c.getLong("d"), java.util.List.copyOf(a)));
        }
        if (t.contains("dpm")) monthDays = Math.max(1, Math.min(31, t.getInt("dpm")));
        syncDay = t.contains("day") ? t.getLong("day") : syncDay;
        synced = true;
    }

    /** The first-phone picker should open over the phone now. */
    public static boolean shouldPrompt() {
        return synced && callsOn && partner.isEmpty() && !prompted && !Partners.get().partners().isEmpty();
    }

    public static void markPrompted() {
        prompted = true;
    }

    /** Asks the server for the partner state (the JOIN sync may have been sent before the channel was open). */
    public static void requestSync() {
        long now = Util.getMillis();
        if (synced || (askedAt > 0 && now - askedAt < 5000)) return;
        askedAt = now;
        ClientCall.send(CallPayloads.act("partner_sync", 0));
    }

    public static void choose(String id) {
        prompted = true;
        CompoundTag t = CallPayloads.act("partner", 0);
        t.putString("p", id);
        ClientCall.send(t);
        partner = id; // optimistic; the server's sync confirms (or reverts) it
    }

    /** «Decide later»: the welcome call stops waiting; the picker opens again next session. */
    public static void skip() {
        prompted = true;
        ClientCall.send(CallPayloads.act("partner_skip", 0));
    }

    /** 2.3.0 (phase 3): the bond with a partner as last synced (0 = none). */
    public static int bond(String id) {
        return id == null ? 0 : BOND.getOrDefault(id, 0);
    }

    /** 2.3.0 (phase 3): the bond with the current partner. */
    public static int bond() {
        return bond(partner);
    }

    public static boolean giftToday() {
        return giftToday;
    }

    public static boolean bondOn() {
        return bondOn;
    }

    /** 2.3.0 (phase 3): a bond change from the server ({a: "bond", p, b, d}); the full sync follows. */
    public static void onBond(CompoundTag t) {
        BOND.put(t.getString("p"), t.getInt("b"));
    }

    /** 2.3.0 (phase 3): the gift answer; a counted gift means no more gifts today. */
    public static void onGift(CompoundTag t) {
        String r = t.getString("r");
        if (!r.equals("none")) giftToday = true;
        if (!partner.isEmpty() && t.getInt("b") > 0) BOND.put(partner, t.getInt("b"));
    }

    /** 2.3.0 (phase 3): sends a gift (inventory slot: 0..35 main, 40 off-hand). */
    public static void gift(int slot) {
        CompoundTag t = CallPayloads.act("gift", 0);
        t.putInt("slot", slot);
        ClientCall.send(t);
    }

    // ------------------------------------------------------------------ 2.3.0 (phase 4): hangouts

    /** The in-game day as the client sees it (the server's at the last sync when no level). */
    public static long today() {
        net.minecraft.client.Minecraft mc = net.minecraft.client.Minecraft.getInstance();
        return mc.level != null ? mc.level.getDayTime() / 24000L : syncDay;
    }

    public static boolean hangoutDone() {
        return hangoutDay >= 0 && hangoutDay == today();
    }

    public static boolean shiftToday() {
        return shiftDay >= 0 && shiftDay == today();
    }

    /** The started hangout still waiting today (pack / photo), "" = none. */
    public static String waiting() {
        return hangoutDone() ? waiting : "";
    }

    public static boolean hangoutsOn() {
        return hangoutsOn && bondOn;
    }

    public static int monthDays() {
        return monthDays;
    }

    /** The last refusal reason of a hangout ("" = none), shown in the Partner app. */
    public static String lastWhy() {
        return lastWhy;
    }

    public static void startHangout(String kind) {
        lastWhy = "";
        CompoundTag t = CallPayloads.act("hangout", 0);
        t.putString("k", kind);
        ClientCall.send(t);
    }

    public static void hangoutFinished(String kind) {
        CompoundTag t = CallPayloads.act("hangout_done", 0);
        t.putString("k", kind);
        ClientCall.send(t);
        if (waiting.equals(kind)) waiting = "";
    }

    /** The server's answer to a hangout start ({a: "hangout", k, why, prompts}). */
    public static void onHangout(CompoundTag t) {
        String k = t.getString("k"), why = t.getString("why");
        if (!why.isEmpty()) {
            lastWhy = why;
            return;
        }
        lastWhy = "";
        hangoutDay = today();
        waiting = k;
        if (dev.tcgshop.partners.Hangouts.SHIFT.equals(k)) {
            shiftDay = today();
            waiting = "";
        }
        if (dev.tcgshop.partners.Hangouts.DUEL.equals(k)) waiting = "";
        Hangout.begin(k, t); // 2.3.0 (story phase 3): + the picked line variants
    }

    /** The partner reacted ({a: "hangout_result", k, r, item, d}). */
    public static void onHangoutResult(CompoundTag t) {
        String k = t.getString("k");
        if (k.equals(waiting)) waiting = "";
        Hangout.result(t);
    }

    public static void reset() {
        work = NO_WORK; // 2.4.0
        axes = new int[3];
        route = "";
        JOURNAL.clear();
        hangoutDay = shiftDay = syncDay = -1; // 2.3.0 (phase 4)
        waiting = "";
        lastWhy = "";
        hangoutsOn = true;
        BOND.clear(); // 2.3.0 (phase 3)
        giftToday = false;
        bondOn = true;
        partner = "";
        synced = false;
        all = false;
        callsOn = true;
        prompted = false;
        askedAt = -1;
    }
}
