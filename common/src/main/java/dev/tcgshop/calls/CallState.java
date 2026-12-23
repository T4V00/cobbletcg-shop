package dev.tcgshop.calls;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 2.2.0: what the professors remember per player (overworld data/tcgshop_calls.dat): which one-time calls already
 * happened, when they first carried a phone, the last missed call (for «Call back») and a few stats. The live ringing
 * state is runtime-only ({@link CallQueue.Line}).
 */
public final class CallState extends SavedData {
    /** 2.4.0: calls kept per player. */
    public static final int LOG_MAX = 30;
    /** 2.4.0: kinds of a logged call. */
    public static final String IN = "in", OUT = "out", MISSED = "missed", DECLINED = "declined", SILENCED = "silenced";

    /**
     * 2.4.0: one call of the log. who = "partner:&lt;id&gt;", "prof:&lt;id&gt;" or "npc:&lt;contact&gt;" (wholesaler, furniture,
     * collector); script / args = what a call back replays ("" for the contacts without a script).
     */
    public static final class Rec {
        public final long id, ms;
        public final String type, who, script;
        public final List<String> args;
        /** It was called back. */
        public boolean returned;

        Rec(long id, String type, String who, String script, List<String> args, long ms) {
            this.id = id;
            this.type = type;
            this.who = who;
            this.script = script;
            this.args = args;
            this.ms = ms;
        }

        /** Missed, declined or silenced. */
        public boolean unanswered() { return type.equals(MISSED) || type.equals(DECLINED) || type.equals(SILENCED); }

        CompoundTag write() {
            CompoundTag c = new CompoundTag();
            c.putLong("id", id);
            c.putString("t", type);
            c.putString("w", who);
            c.putString("s", script);
            ListTag a = new ListTag();
            for (String s : args) a.add(StringTag.valueOf(s));
            c.put("a", a);
            c.putLong("ms", ms);
            c.putBoolean("r", returned);
            return c;
        }

        static Rec read(CompoundTag c) {
            List<String> a = new ArrayList<>();
            ListTag l = c.getList("a", Tag.TAG_STRING);
            for (int i = 0; i < l.size(); i++) a.add(l.getString(i));
            Rec r = new Rec(c.getLong("id"), c.getString("t"), c.getString("w"), c.getString("s"), List.copyOf(a), c.getLong("ms"));
            r.returned = c.getBoolean("r");
            return r;
        }
    }

    public static final class Entry {
        /** One-time call keys already used ("intro", "first_shop", "region_complete_kanto", "chapter_3"...). */
        public final Set<String> fired = new LinkedHashSet<>();
        /** Game time when the player was first seen carrying a phone (-1 = never). */
        public long phoneSince = -1;
        /** The first scan marks moments that were already true as fired, so an old save does not get a flood of calls. */
        public boolean baselined;
        public int answered, missed, declined, asked, placed;
        /** Done-objective count and game day of the last advice call (one advice per stuck episode). */
        public int lastStuckDone = -1;
        public long lastStuckDay = -1;
        /** Real-time ms of the last call (kept so the cooldown survives a restart). */
        public long lastCallMs;
        /** Last missed call (script, prof, args) for «Call back»; "" = none. */
        public String missedScript = "", missedProf = "";
        public List<String> missedArgs = new ArrayList<>();
        /** 2.3.0: the chosen partner (partners.json id); "" = not chosen yet (calls use the region's professor). */
        public String partner = "";
        /** 2.3.0 (phase 3): bond points per partner id (0..100; kept when the partner changes). */
        public final Map<String, Integer> bond = new HashMap<>();
        /** 2.3.0 (phase 3): one-time tier rewards already given ("iono:45"; see partners.Bond#claimKey). */
        public final Set<String> claimed = new LinkedHashSet<>();
        /** 2.3.0 (phase 3): in-game day of the last counted gift (-1 = never; one gift per day). */
        public long giftDay = -1;
        /** 2.3.0 (phase 3): in-game day and number of calls that gave call bond that day (Bond.CALLS_PER_DAY). */
        public long bondCallDay = -1;
        public int bondCalls;
        /** 2.3.0 (phase 3): in-game day of the last daily check-in call queued (-1 = never). */
        public long checkinDay = -1;
        /** 2.3.0 (phase 3): in-game day of the last bond pack; one shared key (PartnerBond.PACK_KEY), older saves per partner. */
        public final Map<String, Long> packDay = new HashMap<>();
        /** 2.3.0 (phase 4): in-game day of the last hangout (one per day, any kind) and of the last shop shift (-1 = never). */
        public long hangoutDay = -1, shiftDay = -1;
        /** 2.3.0 (phase 4): in-game day a partner's bond started (first point earned; the anniversary boxes count from it). */
        public final Map<String, Long> bondSince = new HashMap<>();
        /** 2.3.0 (phase 4): anniversaries already paid with a sealed box, per partner (bond 65+). */
        public final Map<String, Integer> boxYears = new HashMap<>();
        /** 2.3.0 (phase 4): in-game day of the last shop visit per partner (bond 85+; -1 or absent = due). */
        public final Map<String, Long> visitDay = new HashMap<>();
        /** 2.3.0 (phase 4): in-game day of the last weekly max-bond pack (player-wide like the bond pack) and birthday call. */
        public long weeklyDay = -1, birthdayDay = -1;
        /** 2.3.0 (phase 5): in-game day of the last partner reaction text per topic (PartnerLines.PHASE5_TOPICS; one a day each). */
        public final Map<String, Long> reactDay = new HashMap<>();
        /** 2.3.0 (phase 5): the best single NPC sale so far (CobbleDollars; only a new record above reactSaleMin gets a text). */
        public long saleBest;
        /** 2.3.0 (phase 5): real-time ms the player was last seen online (0 = unknown: no "welcome back" yet). */
        public long lastSeenMs;
        /** 2.3.0 (phase 5): in-game day of the last former partner text or partner switch (-1 = not started). */
        public long formerDay = -1;
        /**
         * 2.3.0 (story phase 3): the living dialogue's "heard" records, one long per line family (partners.LineVariants:
         * bits 0..55 heard variants, 56..62 the last one), keyed by LineVariants#recordKey.
         */
        public final Map<String, Long> heard = new HashMap<>();
        /** 2.3.0 (story phase 3): the reactions bus: in-game day of the counters, texts / calls sent that day, last one (real ms). */
        public long reactCountDay = -1;
        public int reactTexts, reactCalls;
        public long reactLastMs;
        /** 2.3.0 (story phase 3): story calls missed or declined, still to be heard (script -> real ms of the last ring). */
        public final Map<String, Long> storyPending = new HashMap<>();

        /** 2.4.0: silent mode: no call rings (they are logged as silenced and leave a message); texts still arrive. */
        public boolean silent;
        /** 2.4.0: the last {@link #LOG_MAX} calls, oldest first (Calls app, Recents). */
        public final List<Rec> log = new ArrayList<>();
        public long nextRec = 1, seenRec;

        /** 2.4.0: adds a call to the log and returns it. */
        public Rec log(String type, String who, String script, List<String> args, long ms) {
            Rec r = new Rec(nextRec++, type, who, script == null ? "" : script, List.copyOf(args), ms);
            log.add(r);
            while (log.size() > LOG_MAX) log.remove(0);
            return r;
        }

        /** 2.4.0: a logged call by id, or null. */
        public @org.jetbrains.annotations.Nullable Rec rec(long id) {
            for (Rec r : log) if (r.id == id) return r;
            return null;
        }

        /** 2.4.0: the newest missed / declined / silenced call of a script not called back yet is called back now. */
        void returned(String script) {
            for (int i = log.size() - 1; i >= 0; i--) {
                Rec r = log.get(i);
                if (!r.returned && r.unanswered() && r.script.equals(script)) {
                    r.returned = true;
                    return;
                }
            }
        }

        /** 2.3.0 (phase 3): the bond with a partner (0 if none yet). */
        public int bondOf(String id) {
            return id == null ? 0 : bond.getOrDefault(id, 0);
        }

        public CompoundTag write() {
            CompoundTag c = new CompoundTag();
            ListTag f = new ListTag();
            for (String s : fired) f.add(StringTag.valueOf(s));
            c.put("fired", f);
            c.putLong("phone", phoneSince);
            c.putBoolean("base", baselined);
            c.putInt("ans", answered);
            c.putInt("mis", missed);
            c.putInt("dec", declined);
            c.putInt("ask", asked);
            c.putInt("pla", placed);
            c.putInt("sDone", lastStuckDone);
            c.putLong("sDay", lastStuckDay);
            c.putLong("last", lastCallMs);
            c.putString("mS", missedScript);
            c.putString("mP", missedProf);
            ListTag a = new ListTag();
            for (String s : missedArgs) a.add(StringTag.valueOf(s));
            c.put("mA", a);
            c.putString("pt", partner); // 2.3.0
            // 2.3.0 (phase 3): bond
            CompoundTag b = new CompoundTag();
            for (Map.Entry<String, Integer> en : bond.entrySet()) b.putInt(en.getKey(), en.getValue());
            c.put("bond", b);
            ListTag cl = new ListTag();
            for (String s : claimed) cl.add(StringTag.valueOf(s));
            c.put("bCl", cl);
            c.putLong("gDay", giftDay);
            c.putLong("bcDay", bondCallDay);
            c.putInt("bc", bondCalls);
            c.putLong("ciDay", checkinDay);
            CompoundTag pd = new CompoundTag();
            for (Map.Entry<String, Long> en : packDay.entrySet()) pd.putLong(en.getKey(), en.getValue());
            c.put("pDay", pd);
            // 2.3.0 (phase 4)
            c.putLong("hgDay", hangoutDay);
            c.putLong("shDay", shiftDay);
            c.putLong("wkDay", weeklyDay);
            c.putLong("bdDay", birthdayDay);
            CompoundTag since = new CompoundTag();
            for (Map.Entry<String, Long> en : bondSince.entrySet()) since.putLong(en.getKey(), en.getValue());
            c.put("bSince", since);
            CompoundTag years = new CompoundTag();
            for (Map.Entry<String, Integer> en : boxYears.entrySet()) years.putInt(en.getKey(), en.getValue());
            c.put("boxY", years);
            CompoundTag visits = new CompoundTag();
            for (Map.Entry<String, Long> en : visitDay.entrySet()) visits.putLong(en.getKey(), en.getValue());
            c.put("vDay", visits);
            // 2.3.0 (phase 5)
            CompoundTag react = new CompoundTag();
            for (Map.Entry<String, Long> en : reactDay.entrySet()) react.putLong(en.getKey(), en.getValue());
            c.put("rDay", react);
            c.putLong("sBest", saleBest);
            c.putLong("seen", lastSeenMs);
            c.putLong("fDay", formerDay);
            // 2.3.0 (story phase 3)
            CompoundTag hr = new CompoundTag();
            for (Map.Entry<String, Long> en : heard.entrySet()) hr.putLong(en.getKey(), en.getValue());
            c.put("hrd", hr);
            c.putLong("rcDay", reactCountDay);
            c.putInt("rcT", reactTexts);
            c.putInt("rcC", reactCalls);
            c.putLong("rcLast", reactLastMs);
            CompoundTag sp = new CompoundTag();
            for (Map.Entry<String, Long> en : storyPending.entrySet()) sp.putLong(en.getKey(), en.getValue());
            c.put("sPend", sp);
            // 2.4.0
            c.putBoolean("silent", silent);
            ListTag lg = new ListTag();
            for (Rec r : log) lg.add(r.write());
            c.put("log", lg);
            c.putLong("logN", nextRec);
            c.putLong("logS", seenRec);
            return c;
        }

        public static Entry read(CompoundTag c) {
            Entry e = new Entry();
            ListTag f = c.getList("fired", Tag.TAG_STRING);
            for (int i = 0; i < f.size(); i++) e.fired.add(f.getString(i));
            e.phoneSince = c.contains("phone") ? c.getLong("phone") : -1;
            e.baselined = c.getBoolean("base");
            e.answered = c.getInt("ans");
            e.missed = c.getInt("mis");
            e.declined = c.getInt("dec");
            e.asked = c.getInt("ask");
            e.placed = c.getInt("pla");
            e.lastStuckDone = c.contains("sDone") ? c.getInt("sDone") : -1;
            e.lastStuckDay = c.contains("sDay") ? c.getLong("sDay") : -1;
            e.lastCallMs = c.getLong("last");
            e.missedScript = c.getString("mS");
            e.missedProf = c.getString("mP");
            ListTag a = c.getList("mA", Tag.TAG_STRING);
            for (int i = 0; i < a.size(); i++) e.missedArgs.add(a.getString(i));
            e.partner = c.getString("pt"); // 2.3.0: older saves have none = not chosen
            // 2.3.0 (phase 3): bond (older saves: none = 0 everywhere)
            CompoundTag b = c.getCompound("bond");
            for (String k : b.getAllKeys()) e.bond.put(k, Math.max(0, Math.min(100, b.getInt(k))));
            ListTag cl = c.getList("bCl", Tag.TAG_STRING);
            for (int i = 0; i < cl.size(); i++) e.claimed.add(cl.getString(i));
            e.giftDay = c.contains("gDay") ? c.getLong("gDay") : -1;
            e.bondCallDay = c.contains("bcDay") ? c.getLong("bcDay") : -1;
            e.bondCalls = c.getInt("bc");
            e.checkinDay = c.contains("ciDay") ? c.getLong("ciDay") : -1;
            CompoundTag pd = c.getCompound("pDay");
            for (String k : pd.getAllKeys()) e.packDay.put(k, pd.getLong(k));
            // 2.3.0 (phase 4): older saves have none (-1 / empty)
            e.hangoutDay = c.contains("hgDay") ? c.getLong("hgDay") : -1;
            e.shiftDay = c.contains("shDay") ? c.getLong("shDay") : -1;
            e.weeklyDay = c.contains("wkDay") ? c.getLong("wkDay") : -1;
            e.birthdayDay = c.contains("bdDay") ? c.getLong("bdDay") : -1;
            CompoundTag since = c.getCompound("bSince");
            for (String k : since.getAllKeys()) e.bondSince.put(k, since.getLong(k));
            CompoundTag years = c.getCompound("boxY");
            for (String k : years.getAllKeys()) e.boxYears.put(k, Math.max(0, years.getInt(k)));
            CompoundTag visits = c.getCompound("vDay");
            for (String k : visits.getAllKeys()) e.visitDay.put(k, visits.getLong(k));
            // 2.3.0 (phase 5): older saves have none (no reactions yet, no best sale, unknown last seen)
            CompoundTag react = c.getCompound("rDay");
            for (String k : react.getAllKeys()) e.reactDay.put(k, react.getLong(k));
            e.saleBest = Math.max(0, c.getLong("sBest"));
            e.lastSeenMs = Math.max(0, c.getLong("seen"));
            e.formerDay = c.contains("fDay") ? c.getLong("fDay") : -1;
            // 2.3.0 (story phase 3): older saves have none (nothing heard yet, no counters, nothing pending)
            CompoundTag hr = c.getCompound("hrd");
            for (String k : hr.getAllKeys()) e.heard.put(k, hr.getLong(k));
            e.reactCountDay = c.contains("rcDay") ? c.getLong("rcDay") : -1;
            e.reactTexts = Math.max(0, c.getInt("rcT"));
            e.reactCalls = Math.max(0, c.getInt("rcC"));
            e.reactLastMs = Math.max(0, c.getLong("rcLast"));
            CompoundTag sp = c.getCompound("sPend");
            for (String k : sp.getAllKeys()) e.storyPending.put(k, sp.getLong(k));
            // 2.4.0: older saves: not silent, nothing logged
            e.silent = c.getBoolean("silent");
            ListTag lg = c.getList("log", Tag.TAG_COMPOUND);
            for (int i = Math.max(0, lg.size() - LOG_MAX); i < lg.size(); i++) {
                Rec r = Rec.read(lg.getCompound(i));
                e.log.add(r);
                e.nextRec = Math.max(e.nextRec, r.id + 1);
            }
            e.nextRec = Math.max(e.nextRec, c.getLong("logN"));
            e.seenRec = Math.max(0, c.getLong("logS"));
            return e;
        }
    }

    private static final Factory<CallState> TYPE = new Factory<>(CallState::new, CallState::fromNbt, null);

    private final Map<UUID, Entry> players = new HashMap<>();

    public static CallState get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_calls");
    }

    public Entry entry(UUID player) {
        return players.computeIfAbsent(player, k -> new Entry());
    }

    /** 2.3.0 (phase 5): a player's entry if they have one (never creates one; null = none). */
    public @org.jetbrains.annotations.Nullable Entry existing(UUID player) {
        return players.get(player);
    }

    /** Selftest: forget a fake player. */
    public void purge(UUID player) {
        if (players.remove(player) != null) setDirty();
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt("v", 1);
        CompoundTag all = new CompoundTag();
        for (Map.Entry<UUID, Entry> e : players.entrySet()) all.put(e.getKey().toString(), e.getValue().write());
        tag.put("players", all);
        return tag;
    }

    private static CallState fromNbt(CompoundTag tag, HolderLookup.Provider registries) {
        CallState s = new CallState();
        CompoundTag all = tag.getCompound("players");
        for (String k : all.getAllKeys()) {
            try {
                s.players.put(UUID.fromString(k), Entry.read(all.getCompound(k)));
            } catch (IllegalArgumentException ignored) {
                // a broken key is skipped
            }
        }
        return s;
    }

    /** Selftest: an entry's NBT round trip. */
    public static Entry roundTrip(Entry e) { // 2.3.0: public for the partners selftest
        return Entry.read(e.write());
    }
}
