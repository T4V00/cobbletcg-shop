package dev.tcgshop.world.gym;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

/**
 * 1.9.0 (Phase 5b): the 15 TCG Gym leaders. Each one plays famous public tournament decklists
 * (data/tcgshop/ptcg_decks/&lt;format&gt;/gym_&lt;type&gt;_a|_b.json, weight 0 = forced only, written by tools/gen_gym_decks.py).
 * Names are original parody names; the mod never claims the leaders are real people. Pure data: no registry or config
 * access, safe from any thread.
 */
public final class GymLeaders {
    private GymLeaders() {}

    /** One pool deck of a leader: its id, format and the bot's archetype script (DeckPools.SCRIPTS). */
    public record Deck(String id, String format, String script) {}

    /**
     * type = gym id ("dark", "ice"...); name = the leader's name (same in every language); female = skin set;
     * color / trim = badge, sleeve and phone colours; decks = deck A (game 1 and 3) and optionally deck B (game 2);
     * signature = the Pokémon of the signature promo card (a catalog card name prefix, newest print wins).
     */
    public record Leader(String type, String name, boolean female, int color, int trim, List<Deck> decks, String signature) {
        public Deck deckForGame(int game) {
            return decks.size() > 1 && game % 2 == 1 ? decks.get(1) : decks.get(0);
        }

        /** The format the gym's trainers play (deck A's). */
        public String format() { return decks.get(0).format(); }

        public String badgeKey() { return "item.tcgshop.tcg_badge_" + type; }

        public String gymKey() { return "tcgshop.tcg_gym.gym." + type; }
    }

    private static Leader l(String type, String name, boolean female, int color, int trim, String signature, Deck... decks) {
        return new Leader(type, name, female, color, trim, List.of(decks), signature);
    }

    private static Deck d(String type, char ab, String format, String script) {
        return new Deck("gym_" + type + "_" + ab, format, script);
    }

    /** In badge order (the phone app and the badge case show them in this order). */
    public static final List<Leader> ALL = List.of(
            l("dark", "Jayson Klaczynsky", false, 0xFF2A1840, 0xFFB48CFF, "Darkrai",
                    d("dark", 'a', "unlimited", "generic"), d("dark", 'b', "unlimited", "generic")),
            l("ice", "Tord Reklov", false, 0xFF7FD3F0, 0xFFF4FBFF, "Charizard",
                    d("ice", 'a', "expanded", "generic"), d("ice", 'b', "expanded", "generic")),
            l("dragon", "Andru Hedrik", false, 0xFF4B3A9C, 0xFFF2C14E, "Dragapult",
                    d("dragon", 'a', "standard", "dragapult"), d("dragon", 'b', "expanded", "basic_box")),
            l("psychic", "Diego Cassiraja", false, 0xFFB04BC9, 0xFFFFE0FA, "Alakazam",
                    d("psychic", 'a', "unlimited", "generic"), d("psychic", 'b', "standard", "alakazam")),
            l("water", "Azul Garcia Griega", false, 0xFF2E86DE, 0xFFE6F6FF, "Comfey",
                    d("water", 'a', "expanded", "generic"), d("water", 'b', "unlimited", "basic_box")),
            l("ghost", "Brent Tonison", false, 0xFF3B2F5C, 0xFF9CF0C8, "Drakloak",
                    d("ghost", 'a', "standard", "dragapult"), d("ghost", 'b', "retro", "generic")),
            l("normal", "Shintaro Ido", false, 0xFFC9B79C, 0xFF5A4632, "Audino",
                    d("normal", 'a', "unlimited", "generic"), d("normal", 'b', "unlimited", "generic")),
            l("steel", "Fernando Cifuentez", false, 0xFF8E99A8, 0xFF1F2A36, "Iron Thorns",
                    d("steel", 'a', "expanded", "basic_box")),
            l("fairy", "Ryley McKai", false, 0xFFF29BC9, 0xFFFFF4FA, "Gardevoir",
                    d("fairy", 'a', "retro", "generic")),
            l("bug", "Vence Kelley", false, 0xFF6BAF3A, 0xFFF2E86B, "Genesect",
                    d("bug", 'a', "expanded", "basic_box")),
            l("flying", "Ondrej Skubel", false, 0xFF8FC8F0, 0xFFFFFFFF, "Arceus",
                    d("flying", 'a', "expanded", "generic")),
            l("fire", "Henri Brandt", false, 0xFFE0402A, 0xFFFFD34D, "Mewtwo",
                    d("fire", 'a', "expanded", "generic")),
            l("poison", "Robyn Schultz", false, 0xFF7B3FA0, 0xFFB6F04B, "Zoroark",
                    d("poison", 'a', "unlimited", "zoroark")),
            l("electric", "Gustavo Wadda", false, 0xFFF5C542, 0xFF2B2B33, "Zapdos",
                    d("electric", 'a', "unlimited", "generic"), d("electric", 'b', "unlimited", "generic")),
            l("fighting", "Igor Kosta", false, 0xFFB8622A, 0xFFFFE2C2, "Terrakion",
                    d("fighting", 'a', "unlimited", "generic")));

    public static final List<String> TYPES;
    private static final Map<String, Leader> BY_TYPE = new LinkedHashMap<>();

    static {
        List<String> t = new ArrayList<>();
        for (Leader l : ALL) {
            t.add(l.type());
            BY_TYPE.put(l.type(), l);
        }
        TYPES = List.copyOf(t);
    }

    @Nullable
    public static Leader byType(@Nullable String type) {
        return type == null ? null : BY_TYPE.get(type);
    }

    /** Every leader deck, in badge order (the Champion of Champions rotation). */
    public static List<Deck> allDecks() {
        List<Deck> out = new ArrayList<>();
        for (Leader l : ALL) out.addAll(l.decks());
        return out;
    }

    /**
     * 1.9.0: the gym cosmetics for Cosmetics.buildExtras (pure: called from Cosmetics' static init): one sleeve per leader
     * (sleeve:tcg_gym_&lt;type&gt;, his colours) and the Champion of Champions playmat and phone frame. Granted only.
     */
    public static List<dev.tcgshop.duel.Cosmetics.Extra> cosmetics() {
        List<dev.tcgshop.duel.Cosmetics.Extra> l = new ArrayList<>();
        for (Leader x : ALL)
            l.add(new dev.tcgshop.duel.Cosmetics.Extra("tcg_gym_" + x.type(), dev.tcgshop.duel.Cosmetics.Kind.SLEEVE,
                    dev.tcgshop.duel.Cosmetics.Rule.CHALLENGE, 0, x.color(), x.trim()));
        l.add(new dev.tcgshop.duel.Cosmetics.Extra("champion_of_champions", dev.tcgshop.duel.Cosmetics.Kind.PLAYMAT,
                dev.tcgshop.duel.Cosmetics.Rule.CHALLENGE, 0, 0xFF1B1030, 0xFFF2C14E));
        l.add(new dev.tcgshop.duel.Cosmetics.Extra("champion_of_champions", dev.tcgshop.duel.Cosmetics.Kind.PHONE_FRAME,
                dev.tcgshop.duel.Cosmetics.Rule.CHALLENGE, 0, 0xFFF2C14E, 0xFF1B1030));
        return l;
    }

    /** The leader who plays that deck id, or null. */
    @Nullable
    public static Leader ownerOf(String deckId) {
        for (Leader l : ALL) for (Deck d : l.decks()) if (d.id().equals(deckId)) return l;
        return null;
    }
}
