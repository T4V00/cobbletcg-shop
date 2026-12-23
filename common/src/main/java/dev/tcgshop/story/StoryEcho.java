package dev.tcgshop.story;

import dev.tcgshop.advancement.CardAdvancements;
import dev.tcgshop.partners.PartnerReactions;
import dev.tcgshop.phone.PhoneMessages;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 2.6.0: the people on the phone notice what the player does: in the world (vanilla advancements), in the shop (the mod's
 * advancements) and in the story. Every moment is told once, by the partner ("react_&lt;id&gt;", generic lines or their own)
 * and for some also by Oak, Emma, Jenny, Looker or Don Cobbledome (a text, "tcgshop.story.echo.&lt;id&gt;").
 */
public final class StoryEcho {
    private StoryEcho() {}

    /** when = an advancement id, "scene:&lt;id&gt;" (a story call was heard) or "beat:&lt;id&gt;"; voice = who also writes ("" = nobody). */
    public record Echo(String id, String when, String voice) {}

    public static final List<Echo> ALL;
    static final String BASE = "ec:base";
    private static final int PER_SCAN = 1;

    static {
        List<Echo> l = new ArrayList<>();
        String m = "minecraft:";
        String[][] v = {
                {"diamonds", "story/mine_diamond", ""}, {"enchant", "story/enchant_item", "oak"}, {"cure", "story/cure_zombie_villager", "emma"},
                {"stronghold", "story/follow_ender_eye", "oak"}, {"debris", "nether/obtain_ancient_debris", ""}, {"netherite", "nether/netherite_armor", "jenny"},
                {"bastion", "nether/find_bastion", "looker"}, {"fortress", "nether/find_fortress", ""}, {"strider", "nether/ride_strider", "emma"},
                {"beacon", "nether/create_beacon", "oak"}, {"ghast", "nether/return_to_sender", ""}, {"elytra", "end/elytra", "oak"},
                {"end_city", "end/find_end_city", ""}, {"dragon_again", "end/respawn_dragon", "oak"}, {"levitate", "end/levitate", ""},
                {"totem", "adventure/totem_of_undying", "emma"}, {"village_hero", "adventure/hero_of_the_village", "jenny"}, {"bed", "adventure/sleep_in_bed", ""},
                {"pillagers", "adventure/voluntary_exile", "jenny"}, {"villager_trade", "adventure/trade", ""}, {"all_biomes", "adventure/adventuring_time", "looker"},
                {"all_mobs", "adventure/kill_all_mobs", ""}, {"thunder", "adventure/very_very_frightening", "oak"}, {"dig", "adventure/salvage_sherd", "oak"},
                {"trial", "adventure/minecraft_trials_edition", "looker"}, {"vault", "adventure/under_lock_and_key", ""}, {"tame", "husbandry/tame_an_animal", "emma"},
                {"feast", "husbandry/balanced_diet", ""}, {"breeder", "husbandry/bred_all_animals", ""}, {"fishing", "husbandry/fishy_business", "looker"},
                {"goat_boat", "husbandry/ride_a_boat_with_a_goat", "emma"}, {"hoe", "husbandry/obtain_netherite_hoe", "don"}, {"music", "adventure/play_jukebox_in_meadows", ""}};
        for (String[] a : v) l.add(new Echo(a[0], m + a[1], a[2]));
        String[][] t = {
                {"first_shop", "open_shop", "emma"}, {"first_sale", "first_sale", "oak"}, {"cashier", "hire_cashier", ""}, {"guard", "hire_guard", "jenny"},
                {"binder", "first_binder", ""}, {"god_pack", "god_pack", "don"}, {"grade_bad", "grade_bad", ""}, {"robbery", "stop_robbery", "jenny"},
                {"heist", "stop_heist", "jenny"}, {"thief", "catch_thief", ""}, {"scalper", "scalper_defeat", "emma"}, {"scalpers", "scalper_defeat_10", "don"},
                {"robbed", "scalper_robbed", ""}, {"whale", "whale_customer", ""}, {"sales_100", "sales_100", "oak"}, {"sales_1000", "sales_1000", "don"},
                {"million", "revenue_1m", "don"}, {"netherite_shop", "shop_netherite", "looker"}, {"set", "set_complete", "oak"}, {"thousand_cards", "unique_1000", ""},
                {"jackpot", "casino_jackpot", "jenny"}, {"casino", "casino_first_win", ""}, {"tower", "tower_conqueror", "looker"}, {"trade", "trade_first", ""},
                {"reputation", "reputation_100", "emma"}, {"rocket_raid", "challenge_rocket_raid", ""}, {"all_leaders", "tcg_gym_all", "jenny"}, {"duels", "duel_master", ""},
                {"shoplifting", "lcs_wanted", "jenny"}, {"collector", "collector_slain", "jenny"}, {"ruined", "ruined_pack", "looker"}, {"poster", "poster_first", ""}};
        for (String[] a : t) l.add(new Echo(a[0], "tcgshop:" + a[1], a[2]));
        l.add(new Echo("raffle", "scene:ch_4", ""));
        l.add(new Echo("proton", "scene:proton", ""));
        l.add(new Echo("giovanni", "scene:giovanni", ""));
        l.add(new Echo("plan", "scene:ch_5", ""));
        l.add(new Echo("sponsor", "scene:ch_6", ""));
        l.add(new Echo("warrant", "scene:credentials", ""));
        l.add(new Echo("title_cards", "beat:" + StoryFoes.TITLE_CARDS, ""));
        l.add(new Echo("second_house", "scene:second_house", ""));
        ALL = List.copyOf(l);
    }

    /** Topics that carry something in their line: a legendary caught (%1$s its name), one of their places (%1$s the names). */
    public static final Map<String, Integer> TOPICS;

    static {
        Map<String, Integer> t = new LinkedHashMap<>();
        for (Echo e : ALL) t.put("react_" + e.id(), 0);
        t.put("react_sanctuary", 0);
        t.put("react_legend", 1);
        t.put("react_place", 1);
        TOPICS = java.util.Collections.unmodifiableMap(t);
    }

    /** Contact key of a voice. */
    static String sender(String voice) {
        return voice.equals("oak") ? Story.OAK_SENDER : "tcgshop.contact." + voice;
    }

    static void say(ServerPlayer p, String voice, String key, Object... args) {
        if (voice.equals("don")) {
            Story.donKey(p.server, p.getUUID(), key, args);
            return;
        }
        PhoneMessages.send(p.server, p.getUUID(), sender(voice), Component.translatable(key, args), false);
    }

    private static boolean due(ServerPlayer p, StoryState.Entry e, Echo x) {
        if (x.when().startsWith("scene:")) return Story.heard(p, x.when().substring(6));
        if (x.when().startsWith("beat:")) return e.beats.contains(x.when().substring(5));
        try {
            return CardAdvancements.isDone(p, x.when());
        } catch (Throwable t) {
            return false;
        }
    }

    /** What is already done when the story (or this update) starts is not commented on. */
    static void baseline(ServerPlayer p, StoryState.Entry e) {
        for (Echo x : ALL) if (!x.when().startsWith("scene:") && !x.when().startsWith("beat:") && due(p, e, x)) e.beats.add("ec:" + x.id());
        e.beats.add(BASE);
    }

    /** Story.scan. */
    static void scan(ServerPlayer p, StoryState.Entry e) {
        StoryState st = StoryState.get(p.server);
        if (!e.beats.contains(BASE)) {
            baseline(p, e);
            st.setDirty();
            return;
        }
        int n = 0;
        for (Echo x : ALL) {
            if (e.beats.contains("ec:" + x.id()) || !due(p, e, x)) continue;
            e.beats.add("ec:" + x.id());
            st.setDirty();
            boolean call = x.id().equals("giovanni");
            PartnerReactions.react(p, List.of("react_" + x.id()), call ? PartnerReactions.CALL_WAIT : PartnerReactions.TEXT, true, Set.of());
            if (!x.voice().isEmpty()) say(p, x.voice(), "tcgshop.story.echo." + x.id());
            if (++n >= PER_SCAN) return;
        }
        for (String g : Legends.placesAt(p)) {
            if (!e.beats.add("lp:" + g)) continue;
            st.setDirty();
            say(p, "looker", "tcgshop.story.place." + g);
            if (Legends.GROUPS.containsKey(g)) PartnerReactions.react(p, List.of("react_place"), PartnerReactions.TEXT, true, Set.of(), Legends.names(g));
            return;
        }
    }

    /** A Pokemon was caught: the first of each legendary group. */
    static void caught(ServerPlayer p, String species) {
        String g = Legends.group(species);
        if (g == null || !Story.enabled() || !Story.active(p)) return;
        StoryState st = StoryState.get(p.server);
        StoryState.Entry e = st.entry(p.getUUID());
        if (!e.beats.add("lg:" + g)) return;
        st.setDirty();
        say(p, "oak", "tcgshop.story.legend." + g);
        String id = species.toLowerCase(java.util.Locale.ROOT);
        PartnerReactions.react(p, List.of("react_legend"), PartnerReactions.TEXT, true, Set.of(), Legends.name(id.substring(id.indexOf(':') + 1).replaceAll("[^a-z0-9]", "")));
    }

    /** The lever: Prof. Oak rings first (Sanctuary), then the partner. */
    public static void freed(ServerPlayer p) {
        if (!Story.active(p)) return;
        PartnerReactions.react(p, List.of("react_sanctuary"), PartnerReactions.CALL_WAIT, true, Set.of());
    }

    /** GymMatch.giveBadge: the leader hands over what they know about Don Cobbledome's people. */
    static void gym(ServerPlayer p, StoryState.Entry e, String type, int have) {
        var l = dev.tcgshop.world.gym.GymLeaders.byType(type);
        if (l == null) return;
        PhoneMessages.send(p.server, p.getUUID(), l.name(), Component.translatable("tcgshop.story.gym." + type), false);
        p.displayClientMessage(Component.translatable("tcgshop.story.gym.count", have, StoryLogic.CREDENTIAL_BADGES).withStyle(net.minecraft.ChatFormatting.GOLD), false);
    }
}
