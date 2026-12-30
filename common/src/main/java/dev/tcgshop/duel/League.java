package dev.tcgshop.duel;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** TCG League: ELO rating (starts at 1000), wins / losses, wins against the house and each player's saved decks (1.8.0: one per format). */
public final class League extends SavedData {
    private static final Factory<League> TYPE = new Factory<>(League::new, League::fromNbt, null);
    public static final int[] RANK_AT = {0, 1100, 1250, 1400, 1550, 1700};
    /** 1.8.0: play formats (engine keys); a saved deck per format, standard first (the pre-1.8 deck). */
    public static final String[] FORMATS = {"standard", "expanded", "unlimited", "glc", "retro", "pocket"}; // 2.1.0: + pocket (appended)

    /** 1.8.0: a known format key, else "standard". */
    public static String format(@org.jetbrains.annotations.Nullable String f) {
        if (f != null) for (String k : FORMATS) if (k.equals(f)) return k;
        return FORMATS[0];
    }

    public static final class Entry {
        public String name = "";
        public int rating = 1000, wins, losses, aiWins;
        /** Best rating reached, current / best win streak and finished matches (any mode). */
        public int peak = 1000, streak, bestStreak, played;
        /** The saved deck of the selected {@link #format} (the same list object as decks.get(format)). */
        public final List<String> deck = new ArrayList<>();
        /** 1.8.0: one saved deck per format; the entry of the selected format is {@link #deck} itself. */
        public final Map<String, List<String>> decks = new java.util.LinkedHashMap<>();
        /** 1.8.0: the selected format (League play, Check / Save in the deck builder). */
        public String format = FORMATS[0];
        /** 2.1.0: Energy Zone types (engine ZONE_KEYS, 1-3) of the Pocket deck (decks.get("pocket")). */
        public final List<String> pocketZone = new ArrayList<>();

        public Entry() {
            decks.put(format, deck);
        }

        /** 1.8.0: the saved deck of a format (a live list for the selected one, empty if none). */
        public List<String> deckFor(String f) {
            f = League.format(f);
            return f.equals(format) ? deck : decks.getOrDefault(f, new ArrayList<>());
        }

        /** 1.8.0: replaces the saved deck of a format. */
        public void setDeck(String f, List<String> cards) {
            f = League.format(f);
            List<String> copy = new ArrayList<>(cards);
            if (f.equals(format)) { deck.clear(); deck.addAll(copy); }
            else decks.put(f, copy);
        }

        /** 1.8.0: selects a format: {@link #deck} now holds that format's saved deck. Returns false if it was already selected. */
        public boolean selectFormat(String f) {
            f = League.format(f);
            if (f.equals(format)) return false;
            decks.put(format, new ArrayList<>(deck));
            deck.clear();
            deck.addAll(decks.getOrDefault(f, List.of()));
            decks.put(f, deck);
            format = f;
            return true;
        }

        // ---- 2.8.0: several named decks per format. The deck in use is always deckFor(format) (plus pocketZone); its slot
        // in the library is refreshed from there by library(), so everything that reads deckFor keeps working unchanged.
        private final Map<String, List<SavedDeck>> library = new HashMap<>();
        private final Map<String, Integer> inUse = new HashMap<>();

        /** 2.8.0: the saved decks of a format (at least one), the one in use up to date. */
        public List<SavedDeck> library(String f) {
            f = League.format(f);
            List<SavedDeck> l = library.computeIfAbsent(f, k -> new ArrayList<>());
            if (l.isEmpty()) l.add(new SavedDeck(1, ""));
            SavedDeck cur = find(l, inUse.getOrDefault(f, 0));
            if (cur == null) cur = l.get(0);
            inUse.put(f, cur.id);
            cur.cards.clear();
            cur.cards.addAll(deckFor(f));
            if (dev.tcgshop.ptcg.pocket.PocketRules.isPocket(f)) { cur.zone.clear(); cur.zone.addAll(pocketZone); }
            return l;
        }

        /** 2.8.0: id of the deck in use in a format. */
        public int deckId(String f) {
            library(f);
            return inUse.get(League.format(f));
        }

        private static @org.jetbrains.annotations.Nullable SavedDeck find(List<SavedDeck> l, int id) {
            for (SavedDeck d : l) if (d.id == id) return d;
            return null;
        }

        /** 2.8.0: puts another saved deck in use. */
        public boolean useDeck(String f, int id) {
            f = League.format(f);
            SavedDeck d = find(library(f), id);
            if (d == null || inUse.get(f) == id) return false;
            inUse.put(f, id);
            load(f, d);
            return true;
        }

        private void load(String f, SavedDeck d) {
            setDeck(f, d.cards);
            if (dev.tcgshop.ptcg.pocket.PocketRules.isPocket(f)) { pocketZone.clear(); pocketZone.addAll(d.zone); }
        }

        /** 2.8.0: adds a deck (empty, or a copy of the one in use) and puts it in use; false when the format is full. */
        public boolean addDeck(String f, boolean copy) {
            f = League.format(f);
            List<SavedDeck> l = library(f);
            if (l.size() >= MAX_DECKS) return false;
            int id = 1;
            for (SavedDeck d : l) id = Math.max(id, d.id + 1);
            SavedDeck n = new SavedDeck(id, "");
            SavedDeck cur = find(l, inUse.get(f));
            if (copy && cur != null) {
                n.cards.addAll(cur.cards);
                n.zone.addAll(cur.zone);
                if (!cur.name.isEmpty()) n.name = cleanDeckName(cur.name.substring(0, Math.min(cur.name.length(), DECK_NAME_MAX - 2)) + " 2");
            }
            l.add(cur == null ? l.size() : l.indexOf(cur) + 1, n);
            inUse.put(f, id);
            load(f, n);
            return true;
        }

        /** 2.8.0: removes a deck; the one next to it is used if it was in use. The last one cannot be removed (it can be cleared). */
        public boolean removeDeck(String f, int id) {
            f = League.format(f);
            List<SavedDeck> l = library(f);
            SavedDeck d = find(l, id);
            if (d == null || l.size() < 2) return false;
            int at = l.indexOf(d);
            l.remove(at);
            if (inUse.get(f) == id) {
                SavedDeck n = l.get(Math.min(at, l.size() - 1));
                inUse.put(f, n.id);
                load(f, n);
            }
            return true;
        }

        public boolean renameDeck(String f, int id, String name) {
            SavedDeck d = find(library(f), id);
            if (d == null) return false;
            d.name = cleanDeckName(name);
            return true;
        }

        /** 2.8.0: writes a deck by id, in use or not (a save whose reply arrives after switching decks); false if it is gone. */
        public boolean writeDeck(String f, int id, List<String> cards, List<String> zone) {
            f = League.format(f);
            SavedDeck d = find(library(f), id);
            if (d == null) return false;
            List<String> c = new ArrayList<>(cards), z = new ArrayList<>(zone);
            d.cards.clear();
            d.cards.addAll(c);
            d.zone.clear();
            d.zone.addAll(z);
            if (inUse.get(f) == id) load(f, d);
            return true;
        }
        /** Unlocked ("coin:id" / "board:id") and equipped cosmetics. */
        public final java.util.Set<String> unlocked = new java.util.LinkedHashSet<>();
        public String coin = "gold", board = "classic";
        /**
         * 1.3: daily counters by real day (UTC epoch day, PtcgDuels.realDay): PvP house bonus wins paid that day and the
         * opponent of each one; house prizes (wins against the AI) paid that day.
         */
        public long bonusDay = -1;
        public int bonusWins;
        public final List<UUID> bonusOpponents = new ArrayList<>();
        public long prizeDay = -1;
        public int prizePaid;
        /**
         * 1.8.0: League points won in PvE challenges / the Challenger, kept apart from {@link #rating} (which only matches
         * change) so they never feed the rank, the season reward or the AI level locks. Shown in the Ranking app.
         */
        public int challengePoints;
        /**
         * 1.8.0: a pre-1.8 save whose deck still has to be checked against strict Standard (set on load; the first League
         * sync or match clears it). A copy of that deck is also in the "unlimited" slot so it is never lost.
         */
        public boolean legacyCheck;
        /** 1.8.0: the pre-1.8 deck was not legal in strict Standard: it was moved to Unlimited (deck builder notice until the next Standard save). */
        public boolean legacyDeck;

        /** End of a match for this player (any mode): streak and counter. */
        public void finished(boolean won, boolean ranked) {
            played++;
            if (ranked) { // streaks only count in league matches
                if (won) { streak++; bestStreak = Math.max(bestStreak, streak); }
                else streak = 0;
            }
            peak = Math.max(peak, rating);
        }
    }

    /** 2.8.0: decks a player can keep in each format, and letters of a deck name. */
    public static final int MAX_DECKS = 20, DECK_NAME_MAX = 24;

    /** 2.8.0: a saved deck; an empty name is shown as "Deck n". */
    public static final class SavedDeck {
        public final int id;
        public String name;
        public final List<String> cards = new ArrayList<>(), zone = new ArrayList<>();

        SavedDeck(int id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    /** 2.8.0: a deck name without control or formatting characters, trimmed to the limit. */
    public static String cleanDeckName(String s) {
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) if (c >= ' ' && c != 127 && c != '\u00a7') b.append(c);
        String t = b.toString().strip();
        return t.length() > DECK_NAME_MAX ? t.substring(0, DECK_NAME_MAX).strip() : t;
    }

    private static List<String> strings(ListTag l) {
        List<String> out = new ArrayList<>();
        for (int i = 0; i < l.size(); i++) out.add(l.getString(i));
        return out;
    }

    private static ListTag tags(List<String> l) {
        ListTag t = new ListTag();
        for (String s : l) t.add(StringTag.valueOf(s));
        return t;
    }

    private final Map<UUID, Entry> players = new HashMap<>();

    public static League get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(TYPE, "tcgshop_league");
    }

    public Entry entry(UUID id, String name) {
        Entry e = players.computeIfAbsent(id, k -> new Entry());
        if (name != null && !name.isEmpty()) e.name = name;
        return e;
    }

    public static int rank(int rating) {
        int r = 0;
        for (int i = 0; i < RANK_AT.length; i++) if (rating >= RANK_AT[i]) r = i;
        return r;
    }

    /** Result of a league match. Returns the winner's rating change. */
    public int record(UUID winner, String wName, UUID loser, String lName) {
        Entry w = entry(winner, wName), l = entry(loser, lName);
        double expected = 1 / (1 + Math.pow(10, (l.rating - w.rating) / 400.0));
        int delta = Math.max(4, (int) Math.round(32 * (1 - expected)));
        w.rating += delta;
        l.rating = Math.max(100, l.rating - delta);
        w.wins++;
        l.losses++;
        setDirty();
        return delta;
    }

    /**
     * League points against the AI: fixed table per level (beating the Champion is worth much more than several easy ones, and losing
     * to the easy one hurts more than losing to the Champion).
     */
    public static final int[] AI_WIN = {4, 9, 16, 28, 40}; // 1.8.0: 5th entry = Challenger
    public static final int[] AI_LOSS = {16, 12, 10, 10, 8};
    /** Minimum rank (index into RANK_AT) from which each level is no longer allowed in league matches. */
    public static final int[] AI_BLOCKED_FROM = {2, 3, 4, 99, 99}; // Gold+ no easy, Platinum+ no normal, Diamond+ Champion / Challenger only

    public static boolean aiLevelAllowed(int rating, int level) {
        level = Math.max(0, Math.min(AI_WIN.length - 1, level));
        return rank(rating) < AI_BLOCKED_FROM[level];
    }

    /** League match against the AI. Returns the player's change (positive or negative). */
    public int recordVsAi(UUID player, String name, int level, boolean won) {
        Entry e = entry(player, name);
        level = Math.max(0, Math.min(AI_WIN.length - 1, level));
        int delta = won ? AI_WIN[level] : -AI_LOSS[level];
        e.rating = Math.max(100, e.rating + delta);
        if (won) { e.wins++; e.aiWins++; }
        else e.losses++;
        setDirty();
        return delta;
    }

    public List<Map.Entry<UUID, Entry>> top(int n) {
        List<Map.Entry<UUID, Entry>> l = new ArrayList<>(players.entrySet());
        l.removeIf(e -> e.getValue().wins + e.getValue().losses == 0);
        l.sort(Comparator.comparingInt((Map.Entry<UUID, Entry> e) -> e.getValue().rating).reversed());
        return l.subList(0, Math.min(n, l.size()));
    }

    /**
     * 1.8.0 selftest ("formats"): decks per format survive save / load and format switches, pre-1.8 saves load as the
     * standard deck, and the AI tables have the Challenger entry. Returns "ok ..." or the first problem.
     */
    public static String selfTest() {
        if (AI_WIN.length != 5 || AI_LOSS.length != 5 || AI_BLOCKED_FROM.length != 5) return "FAIL AI tables need 5 entries";
        if (AI_WIN[4] != 40 || AI_LOSS[4] != 8 || AI_BLOCKED_FROM[4] != 99) return "FAIL Challenger AI entry";
        League lg = new League();
        UUID id = new UUID(18, 0);
        Entry e = lg.entry(id, "t");
        e.deck.add("A");
        if (!e.selectFormat("expanded") || !e.deck.isEmpty()) return "FAIL switching to an empty format";
        e.deck.add("B");
        e.setDeck("glc", List.of("G"));
        if (!e.deckFor("standard").equals(List.of("A")) || !e.deckFor("glc").equals(List.of("G"))) return "FAIL decks of other formats";
        League back = fromNbt(lg.save(new CompoundTag(), null), null);
        Entry b = back.players.get(id);
        if (b == null || !b.format.equals("expanded") || !b.deck.equals(List.of("B")) || b.decks.get("expanded") != b.deck)
            return "FAIL round trip of the selected format";
        if (!b.deckFor("standard").equals(List.of("A")) || !b.deckFor("glc").equals(List.of("G"))) return "FAIL round trip of other formats";
        b.selectFormat("standard");
        if (!b.deck.equals(List.of("A")) || !b.deckFor("expanded").equals(List.of("B"))) return "FAIL switching back";
        // a pre-1.8 save: only "deck"
        CompoundTag old = new CompoundTag(), players = new CompoundTag(), pc = new CompoundTag();
        ListTag d = new ListTag();
        d.add(StringTag.valueOf("OLD"));
        pc.put("deck", d);
        players.put(id.toString(), pc);
        old.put("players", players);
        Entry o = fromNbt(old, null).players.get(id);
        if (o == null || !o.format.equals("standard") || !o.deck.equals(List.of("OLD"))) return "FAIL old save";
        // 1.8.0: the old deck is also kept in Unlimited, and the strict Standard check is pending
        if (!o.deckFor("unlimited").equals(List.of("OLD")) || !o.legacyCheck) return "FAIL old save not migrated to unlimited";
        // 1.8.0: an unknown "decks" key never replaces the standard deck
        CompoundTag nw = lg.save(new CompoundTag(), null);
        nw.getCompound("players").getCompound(id.toString()).getCompound("decks").put("Standard", new ListTag());
        Entry n = fromNbt(nw, null).players.get(id);
        if (n == null || !n.deckFor("standard").equals(List.of("A"))) return "FAIL unknown deck key replaced the standard deck";
        if (!format("nope").equals("standard") || !format("retro").equals("retro")) return "FAIL format keys";
        // 2.1.0: the Pocket deck and its Energy Zone survive a round trip
        if (!format("pocket").equals("pocket") || !FORMATS[0].equals("standard")) return "FAIL pocket format key";
        e.setDeck("pocket", List.of("P1", "P2"));
        e.pocketZone.add("fire");
        Entry pk = fromNbt(lg.save(new CompoundTag(), null), null).players.get(id);
        if (pk == null || !pk.deckFor("pocket").equals(List.of("P1", "P2")) || !pk.pocketZone.equals(List.of("fire"))) return "FAIL pocket deck / zone round trip";
        // 2.8.0: several decks per format
        if (o.library("standard").size() != 1 || !o.library("standard").get(0).cards.equals(List.of("OLD"))) return "FAIL old deck is not the first saved deck";
        League lib = new League();
        Entry m = lib.entry(id, "t");
        m.deck.add("A");
        int first = m.deckId("standard");
        if (!m.addDeck("standard", false) || !m.deck.isEmpty()) return "FAIL a new deck is not empty";
        int second = m.deckId("standard");
        m.setDeck("standard", List.of("B"));
        m.renameDeck("standard", second, "  Fire\u00a7c \n deck that has a name far too long ");
        if (!m.useDeck("standard", first) || !m.deck.equals(List.of("A"))) return "FAIL switching decks";
        if (!m.writeDeck("standard", second, List.of("B", "C"), List.of()) || !m.deck.equals(List.of("A"))) return "FAIL late save touched the deck in use";
        m.addDeck("pocket", true);
        m.writeDeck("pocket", m.deckId("pocket"), List.of("P"), List.of("fire"));
        m.addDeck("pocket", false);
        if (!m.pocketZone.isEmpty()) return "FAIL a new Pocket deck kept the zone";
        Entry w = fromNbt(lib.save(new CompoundTag(), null), null).players.get(id);
        if (w == null || w.library("standard").size() != 2 || w.deckId("standard") != first || !w.deck.equals(List.of("A"))) return "FAIL library round trip";
        SavedDeck s2 = Entry.find(w.library("standard"), second);
        if (s2 == null || !s2.cards.equals(List.of("B", "C")) || !s2.name.startsWith("Firec") || s2.name.length() > DECK_NAME_MAX) return "FAIL second deck round trip";
        if (w.library("pocket").size() != 3 || !w.pocketZone.isEmpty()) return "FAIL pocket library round trip";
        w.useDeck("pocket", 2);
        if (!w.pocketZone.equals(List.of("fire")) || !w.deckFor("pocket").equals(List.of("P"))) return "FAIL pocket zone of each deck";
        if (!w.removeDeck("standard", first) || !w.deck.equals(List.of("B", "C")) || w.removeDeck("standard", second)) return "FAIL removing decks";
        while (w.addDeck("standard", true)) { /* up to the limit */ }
        if (w.library("standard").size() != MAX_DECKS) return "FAIL deck limit";
        return "ok several decks per format, decks per format, old saves, unknown keys, Challenger AI entry, pocket deck + zone";
    }

    private static League fromNbt(CompoundTag nbt, HolderLookup.Provider lookup) {
        League lg = new League();
        CompoundTag p = nbt.getCompound("players");
        for (String k : p.getAllKeys()) {
            UUID id;
            try { id = UUID.fromString(k); } catch (IllegalArgumentException ex) { continue; }
            CompoundTag c = p.getCompound(k);
            Entry e = new Entry();
            e.name = c.getString("name");
            e.rating = c.contains("rating") ? c.getInt("rating") : 1000;
            e.wins = c.getInt("wins");
            e.losses = c.getInt("losses");
            e.aiWins = c.getInt("ai_wins");
            ListTag d = c.getList("deck", Tag.TAG_STRING);
            // 1.8.0: decks per format; saves without "decks" only have the standard one ("deck")
            Map<String, List<String>> byFormat = new HashMap<>();
            if (c.contains("decks")) {
                CompoundTag ds = c.getCompound("decks");
                for (String f : ds.getAllKeys()) {
                    if (!format(f).equals(f)) continue; // 1.8.0: an unknown key (newer version, typo) must not replace the standard deck
                    ListTag l = ds.getList(f, Tag.TAG_STRING);
                    List<String> cards = new ArrayList<>();
                    for (int i = 0; i < l.size(); i++) cards.add(l.getString(i));
                    byFormat.put(f, cards);
                }
            } else {
                List<String> cards = new ArrayList<>();
                for (int i = 0; i < d.size(); i++) cards.add(d.getString(i));
                byFormat.put(FORMATS[0], cards);
                // 1.8.0: a pre-1.8 deck only had to pass the base rules; keep a copy in Unlimited (legal there) and check
                // it against strict Standard at the first League sync / match (needs the engine)
                if (!cards.isEmpty()) {
                    byFormat.put("unlimited", new ArrayList<>(cards));
                    e.legacyCheck = true;
                }
            }
            e.decks.clear();
            e.format = format(c.getString("format"));
            for (String f : FORMATS) if (byFormat.containsKey(f)) e.decks.put(f, byFormat.get(f));
            e.deck.addAll(byFormat.getOrDefault(e.format, List.of()));
            e.decks.put(e.format, e.deck);
            e.peak = Math.max(e.rating, c.contains("peak") ? c.getInt("peak") : 1000);
            e.streak = c.getInt("streak");
            e.bestStreak = c.getInt("best_streak");
            e.played = c.contains("played") ? c.getInt("played") : e.wins + e.losses;
            ListTag u = c.getList("unlocked", Tag.TAG_STRING);
            for (int i = 0; i < u.size(); i++) e.unlocked.add(u.getString(i));
            if (c.contains("coin")) e.coin = c.getString("coin");
            if (c.contains("board")) e.board = c.getString("board");
            // 1.3 daily counters (absent before; "bonus_day" of early 1.3 builds counted Minecraft days and is ignored)
            if (c.contains("bonus_rday")) {
                e.bonusDay = c.getLong("bonus_rday");
                e.bonusWins = c.getInt("bonus_wins");
                ListTag bo = c.getList("bonus_opps", Tag.TAG_STRING);
                for (int i = 0; i < bo.size(); i++) try { e.bonusOpponents.add(UUID.fromString(bo.getString(i))); } catch (IllegalArgumentException ignored) {}
            }
            if (c.contains("prize_rday")) { e.prizeDay = c.getLong("prize_rday"); e.prizePaid = c.getInt("prize_paid"); }
            e.challengePoints = c.getInt("challenge_points"); // 1.8.0
            if (c.getBoolean("legacy_check")) e.legacyCheck = true;
            e.legacyDeck = c.getBoolean("legacy_deck");
            ListTag pz = c.getList("pocket_zone", Tag.TAG_STRING); // 2.1.0
            for (int i = 0; i < pz.size(); i++) e.pocketZone.add(pz.getString(i));
            CompoundTag lib = c.getCompound("library"); // 2.8.0: absent before; the saved deck becomes the first one
            for (String f : lib.getAllKeys()) {
                if (!format(f).equals(f)) continue;
                CompoundTag ft = lib.getCompound(f);
                List<SavedDeck> l = new ArrayList<>();
                ListTag dl = ft.getList("list", Tag.TAG_COMPOUND);
                for (int i = 0; i < dl.size(); i++) {
                    CompoundTag dt = dl.getCompound(i);
                    if (Entry.find(l, dt.getInt("id")) != null) continue;
                    SavedDeck sd = new SavedDeck(dt.getInt("id"), cleanDeckName(dt.getString("name")));
                    sd.cards.addAll(strings(dt.getList("cards", Tag.TAG_STRING)));
                    sd.zone.addAll(strings(dt.getList("zone", Tag.TAG_STRING)));
                    l.add(sd);
                }
                if (l.isEmpty()) continue;
                e.library.put(f, l);
                e.inUse.put(f, ft.getInt("use"));
            }
            lg.players.put(id, e);
        }
        return lg;
    }

    @Override
    public CompoundTag save(CompoundTag nbt, HolderLookup.Provider lookup) {
        CompoundTag p = new CompoundTag();
        players.forEach((k, e) -> {
            CompoundTag c = new CompoundTag();
            c.putString("name", e.name);
            c.putInt("rating", e.rating);
            c.putInt("wins", e.wins);
            c.putInt("losses", e.losses);
            c.putInt("ai_wins", e.aiWins);
            ListTag d = new ListTag();
            for (String s : e.deckFor(FORMATS[0])) d.add(StringTag.valueOf(s)); // 1.8.0: "deck" stays the standard deck (older versions read it)
            c.put("deck", d);
            CompoundTag ds = new CompoundTag();
            for (var fd : e.decks.entrySet()) {
                if (fd.getValue().isEmpty() && !fd.getKey().equals(e.format)) continue;
                ListTag l = new ListTag();
                for (String s : fd.getValue()) l.add(StringTag.valueOf(s));
                ds.put(fd.getKey(), l);
            }
            c.put("decks", ds);
            c.putString("format", e.format);
            c.putInt("peak", e.peak);
            c.putInt("streak", e.streak);
            c.putInt("best_streak", e.bestStreak);
            c.putInt("played", e.played);
            ListTag u = new ListTag();
            for (String s : e.unlocked) u.add(StringTag.valueOf(s));
            c.put("unlocked", u);
            c.putString("coin", e.coin);
            c.putString("board", e.board);
            c.putLong("bonus_rday", e.bonusDay);
            c.putInt("bonus_wins", e.bonusWins);
            ListTag bo = new ListTag();
            for (UUID o : e.bonusOpponents) bo.add(StringTag.valueOf(o.toString()));
            c.put("bonus_opps", bo);
            c.putLong("prize_rday", e.prizeDay);
            c.putInt("prize_paid", e.prizePaid);
            c.putInt("challenge_points", e.challengePoints); // 1.8.0
            if (e.legacyCheck) c.putBoolean("legacy_check", true);
            if (e.legacyDeck) c.putBoolean("legacy_deck", true);
            if (!e.pocketZone.isEmpty()) { // 2.1.0
                ListTag pz = new ListTag();
                for (String s : e.pocketZone) pz.add(StringTag.valueOf(s));
                c.put("pocket_zone", pz);
            }
            CompoundTag lib = new CompoundTag(); // 2.8.0
            for (String f : List.copyOf(e.library.keySet())) {
                CompoundTag ft = new CompoundTag();
                ListTag dl = new ListTag();
                for (SavedDeck sd : e.library(f)) {
                    CompoundTag dt = new CompoundTag();
                    dt.putInt("id", sd.id);
                    dt.putString("name", sd.name);
                    dt.put("cards", tags(sd.cards));
                    if (!sd.zone.isEmpty()) dt.put("zone", tags(sd.zone));
                    dl.add(dt);
                }
                ft.put("list", dl);
                ft.putInt("use", e.inUse.get(f));
                lib.put(f, ft);
            }
            c.put("library", lib);
            p.put(k.toString(), c);
        });
        nbt.put("players", p);
        return nbt;
    }
}
