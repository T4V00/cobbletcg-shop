package dev.tcgshop.story;

import com.google.gson.JsonObject;
import dev.tcgshop.calls.CallDialog;
import dev.tcgshop.calls.CallScripts;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.List;

/**
 * 2.3.0 selftest "story": the pure story rules. Mode transitions (prologue / What's New / Settings), the screen a phone
 * open shows (new player, older save, story on without prologue, off, config off), the gates, old-save detection,
 * chapter -> act mapping, chapter-complete script ids, the beats' conditions (leagues, buyout pieces, heat, finale,
 * epilogue timer), the Fair Market price rule, the StoryState NBT round trip, the League table (E4 / champion flags),
 * every story script in CallScripts + scripts.json, the lang keys of the story (en_us + es_es) and the call-line fit.
 */
public final class StorySelfTest {
    private StorySelfTest() {}

    private static int checks;

    private static void check(boolean ok, String what, List<String> fails) {
        checks++;
        if (!ok) fails.add(what);
    }

    private static Story.Ctx last() {
        return new Story.Ctx(7, 15, 0, 0, 0, false, false, false, 0, 0, false, false, List.of());
    }

    private static net.minecraft.resources.ResourceLocation rl(String s) {
        return net.minecraft.resources.ResourceLocation.parse(s);
    }

    public static String run(ServerLevel world, BlockPos base) {
        List<String> fails = new ArrayList<>();
        checks = 0;

        // ---------------------------------------------------------------- phone open
        check(StoryLogic.onPhoneOpen(true, StoryLogic.UNDECIDED, false, false) == StoryLogic.Screen.PROLOGUE, "new player -> prologue", fails);
        check(StoryLogic.onPhoneOpen(true, StoryLogic.UNDECIDED, true, false) == StoryLogic.Screen.WHATS_NEW, "older save -> What's New", fails);
        check(StoryLogic.onPhoneOpen(true, StoryLogic.ON, true, false) == StoryLogic.Screen.PROLOGUE_LEGACY, "start chosen -> adapted prologue", fails);
        check(StoryLogic.onPhoneOpen(true, StoryLogic.ON, false, false) == StoryLogic.Screen.PROLOGUE, "on, unseen -> prologue", fails);
        check(StoryLogic.onPhoneOpen(true, StoryLogic.ON, false, true) == StoryLogic.Screen.NONE, "on, seen -> nothing", fails);
        check(StoryLogic.onPhoneOpen(true, StoryLogic.OFF, true, false) == StoryLogic.Screen.NONE, "off -> nothing", fails);
        check(StoryLogic.onPhoneOpen(false, StoryLogic.UNDECIDED, false, false) == StoryLogic.Screen.NONE, "config off -> nothing", fails);

        // ---------------------------------------------------------------- transitions + gates
        check(StoryLogic.apply(StoryLogic.UNDECIDED, "prologue_done") == StoryLogic.ON, "prologue_done -> on", fails);
        check(StoryLogic.apply(StoryLogic.UNDECIDED, "start") == StoryLogic.ON, "start -> on", fails);
        check(StoryLogic.apply(StoryLogic.UNDECIDED, "keep") == StoryLogic.OFF, "keep -> off", fails);
        check(StoryLogic.apply(StoryLogic.OFF, "on") == StoryLogic.ON, "settings on", fails);
        check(StoryLogic.apply(StoryLogic.ON, "off") == StoryLogic.OFF, "settings off", fails);
        check(StoryLogic.apply(StoryLogic.ON, "title") == StoryLogic.ON, "title keeps the mode", fails);
        check(StoryLogic.apply(StoryLogic.OFF, null) == StoryLogic.OFF, "null op keeps the mode", fails);
        check(!StoryLogic.active(true, StoryLogic.UNDECIDED, false), "undecided: not active (getting a phone does nothing)", fails);
        check(!StoryLogic.active(true, StoryLogic.ON, false), "on without prologue: not active", fails);
        check(StoryLogic.active(true, StoryLogic.ON, true), "on + prologue: active", fails);
        check(!StoryLogic.active(true, StoryLogic.OFF, true), "off: not active", fails);
        check(StoryLogic.active(false, StoryLogic.OFF, false), "config off: everything like before", fails);

        // ---------------------------------------------------------------- old saves
        StoryLogic.Signals none = new StoryLogic.Signals(0, 0, 0, 0, false, false, false, 0, false, 0);
        check(!StoryLogic.legacy(none), "fresh player is new", fails);
        check(StoryLogic.legacy(new StoryLogic.Signals(0, 0, 1, 0, false, false, false, 0, false, 0)), "a shop = older save", fails);
        check(StoryLogic.legacy(new StoryLogic.Signals(0, 0, 0, 0, false, true, false, 0, false, 0)), "old intro call = older save", fails);
        check(StoryLogic.legacy(new StoryLogic.Signals(0, 0, 0, 0, false, false, false, 0, true, 0)), "carries a phone = older save", fails);
        check(StoryLogic.legacy(new StoryLogic.Signals(2, 0, 0, 0, false, false, false, 0, false, 0)), "objectives done = older save", fails);
        check(!StoryLogic.legacy(null), "null signals", fails);

        // ---------------------------------------------------------------- acts + chapter scripts
        check(StoryLogic.actOfChapter(1) == 1 && StoryLogic.actOfChapter(2) == 1, "ch1-2 act I", fails);
        check(StoryLogic.actOfChapter(3) == 2 && StoryLogic.actOfChapter(4) == 2, "ch3-4 act II", fails);
        check(StoryLogic.actOfChapter(5) == 3 && StoryLogic.actOfChapter(6) == 4 && StoryLogic.actOfChapter(7) == 4, "ch5 III, ch6+ IV", fails);
        check(StoryLogic.act(6, true, false) == StoryLogic.ACT_FINALE, "finale act", fails);
        check(StoryLogic.act(2, true, true) == StoryLogic.ACT_EPILOGUE, "champion = epilogue", fails);
        check(StoryLogic.finaleOpen(true, 15) && !StoryLogic.finaleOpen(true, 14) && !StoryLogic.finaleOpen(false, 15), "finale needs every chapter + 15", fails);
        check(!StoryLogic.willPlay(6) && StoryLogic.willPlay(7), "2.6.0: he can be challenged after chapter 6", fails);
        check(StoryLogic.chapterScript(3, false).equals("story_ch_3") && StoryLogic.chapterScript(6, true).equals("story_end_goal"), "chapter scripts", fails);
        check(StoryLogic.storyScript("story_finale") && !StoryLogic.storyScript("chapter_1_done") && !StoryLogic.storyScript(null), "story script test", fails);
        check(StoryLogic.replayOnStart("story_finale") && !StoryLogic.replayOnStart("story_dragon"), "replay on start", fails);
        for (int c = 1; c <= 6; c++) check(StoryLogic.SCRIPTS.contains(StoryLogic.chapterScript(c, false)), "script for chapter " + c, fails);
        for (String s : Story.OAK_CALLS) check(StoryLogic.SCRIPTS.contains(s), "oak call is a script: " + s, fails);
        for (String s : StoryLogic.SCRIPTS) check(CallScripts.valid(s), "CallScripts knows " + s, fails);

        // ---------------------------------------------------------------- beats
        StoryState.Entry e = new StoryState.Entry();
        long now = 1_000_000L;
        Story.Ctx early = new Story.Ctx(1, 3, 0, 0, 10, false, false, false, 0, 0, false, false, List.of());
        for (String b : Story.allBeats()) check(!Story.due(b, early, e, now), "nothing due early: " + b, fails);
        Story.Ctx mid = new Story.Ctx(4, 15, 2, 2, 70, true, false, false, 1, 0, true, false, List.of("kanto", "johto"));
        check(Story.due("story_league_kanto", mid, e, now) && Story.due("story_league_johto", mid, e, now), "league calls due", fails);
        check(!Story.due("story_league_hoenn", mid, e, now), "hoenn not due", fails);
        check(Story.due("don_piece_0", mid, e, now) && Story.due("don_piece_1", mid, e, now) && !Story.due("don_piece_2", mid, e, now), "piece beats", fails);
        check(Story.due("don_heat_2", mid, e, now) && !Story.due("don_heat_3", mid, e, now), "heat beats", fails);
        check(!Story.due("story_credentials", mid, e, now), "no warrant in the middle", fails);
        // 2.6.0: the case, step by step; the TCG gyms move it
        StoryState.Entry kase = new StoryState.Entry();
        Story.Ctx few = new Story.Ctx(5, 4, 0, 0, 0, false, false, false, 0, 0, false, false, List.of()), ten = new Story.Ctx(5, 10, 0, 0, 0, false, false, false, 0, 0, false, false, List.of());
        check(Story.due("story_oak_first", mid, kase, now) && !Story.due("story_don_auction", mid, kase, now), "Oak rings before Don", fails);
        kase.beats.add("story_oak_first");
        check(Story.due("story_don_auction", mid, kase, now) && Story.due("story_case_5", mid, kase, now) && !Story.due("story_case_5", few, kase, now), "five badges bring Looker", fails);
        check(!Story.due("story_giovanni", ten, kase, now), "Giovanni waits for Proton", fails);
        kase.beats.add(StoryFoes.PROTON_BEATEN);
        check(Story.due("story_giovanni", ten, kase, now), "Giovanni rings after Proton", fails);
        kase.beats.add("story_case_5");
        check(Story.due("story_case_10", ten, kase, now) && !Story.due("story_case_10", few, kase, now), "ten badges make the chain", fails);
        check(!Story.due("story_credentials", last(), kase, now), "no warrant without the chain", fails);
        kase.beats.add("story_case_10");
        check(Story.due("story_credentials", last(), kase, now), "fifteen badges make the warrant", fails);
        check(!Story.due("story_second_house", new Story.Ctx(7, 15, 0, 0, 0, true, false, true, 0, 0, false, false, List.of()), kase, now), "no second house before the dragon", fails);
        kase.beats.add("story_epilogue");
        check(Story.due("story_second_house", new Story.Ctx(7, 15, 0, 0, 0, true, false, true, 1, 0, false, false, List.of()), kase, now + 8 * 60_000L), "second house", fails);
        for (String w : List.of(StoryFoes.DON, StoryFoes.PROTON, StoryFoes.GUARD)) {
            List<String> tm = StoryFoes.team(w, 99, dev.tcgshop.compat.CobblemonActors.available() ? dev.tcgshop.compat.CobblemonActors::speciesOk : null);
            check(tm.size() == (w.equals("don") ? 6 : w.equals("proton") ? 4 : 5), "team of " + w + ": " + tm.size(), fails);
            for (String sp : tm) {
                var ps = dev.tcgshop.compat.TrainerBattle.parseSpec(sp);
                check(ps.level() <= 100 && ps.level() >= 98 && Legends.group(ps.species()) == null, "spec " + sp, fails);
            }
        }
        check("creation".equals(Legends.place(rl("legendarymonuments:turnback_cave"))) && "lakes".equals(Legends.place(rl("legendarymonuments:lake_verity")))
                && "ruin".equals(Legends.place(rl("legendarymonuments:icerend_shrine"))) && "birds".equals(Legends.place(rl("cobbleverse:legendary/zapdos")))
                && "mew".equals(Legends.place(rl("cobbleverse:mythical/mew"))) && "rocket".equals(Legends.place(rl("cobbleverse:team_rocket_tower")))
                && "crown".equals(Legends.place(rl("cobbleverse:crown_cemetery"))) && "tower".equals(Legends.place(rl("legendarymonuments:lugia_temple")))
                && "heatran".equals(Legends.place(rl("legendarymonuments:stark_mountain"))) && "heroes".equals(Legends.place(rl("legendarymonuments:eternatus_cocoon")))
                && "swords".equals(Legends.place(rl("legendarymonuments:outskirt_stand"))) && "unknown".equals(Legends.place(rl("legendarymonuments:something_new")))
                && Legends.place(rl("minecraft:village_plains")) == null && Legends.place(rl("cobbleverse:pokecenter")) == null, "places of the legends", fails);
        for (StoryEcho.Echo ec : StoryEcho.ALL) if (ec.when().contains(":") && !ec.when().startsWith("scene:") && !ec.when().startsWith("beat:"))
            check(world.getServer().getAdvancements().get(rl(ec.when())) != null, "advancement " + ec.when(), fails);
        check(Story.due("story_dragon", mid, e, now) && !Story.due("story_wither", mid, e, now), "credentials / dragon", fails);
        check(Story.due("oak_nether", mid, e, now) && !Story.due("oak_end", mid, e, now), "oak texts", fails);
        check(Story.due("don_noticed", mid, e, now) && Story.due("don_late", mid, e, now), "don noticed / late", fails);
        check(!Story.due("story_finale", mid, e, now), "finale closed", fails);
        Story.Ctx open = new Story.Ctx(6, 15, 4, 4, 90, true, true, false, 1, 1, true, true, List.of("kanto", "johto", "hoenn", "sinnoh"));
        check(!Story.due("story_finale", open, e, now), "the finale waits for his call", fails);
        e.beats.add("story_don_call");
        check(Story.due("story_finale", open, e, now) && Story.due("don_finale", open, e, now), "finale open", fails);
        Story.Ctx won = new Story.Ctx(6, 15, 4, 4, 90, true, false, true, 1, 1, true, true, List.of("kanto"));
        check(Story.due("story_champion", won, e, now) && !Story.due("story_finale", won, e, now), "champion call, finale closed", fails);
        e.epilogueAt = now + 1000;
        check(!Story.due("story_epilogue", won, e, now), "epilogue waits for the champion call", fails);
        e.beats.add("story_champion");
        check(!Story.due("story_epilogue", won, e, now), "epilogue waits for its timer", fails);
        check(Story.due("story_epilogue", won, e, now + 1000), "epilogue due", fails);

        StoryState.Entry rv = new StoryState.Entry();
        check(!StoryState.roundTrip(rv).rocket, "an older entry has not heard the new story", fails);
        rv.rocket = rv.reserve = true;
        check(StoryState.roundTrip(rv).rocket && StoryState.roundTrip(rv).reserve, "story mark round trip", fails);

        // ---------------------------------------------------------------- Fair Market rule
        check(FairMarket.scaled(1000, 0.8) == 800, "fair -20%", fails);
        check(FairMarket.scaled(1, 0.8) == 1, "fair keeps 1", fails);
        check(FairMarket.scaled(0, 0.8) == 0 && FairMarket.scaled(-5, 0.8) == -5, "fair leaves 0 / negatives", fails);
        check(FairMarket.buyPrice(500) == (FairMarket.active() && StoryConfig.INSTANCE.fairMarketEnabled ? FairMarket.scaled(500, StoryConfig.INSTANCE.fairMarketBuyMult) : 500),
                "buyPrice follows the world flag", fails);

        // ---------------------------------------------------------------- state round trip
        StoryState.Entry x = new StoryState.Entry();
        x.mode = StoryLogic.ON;
        x.detected = x.legacy = x.prologue = true;
        x.whatsNew = StoryLogic.VERSION;
        x.act = 4;
        x.beats.add("don_piece_0");
        x.beats.add("story_league_kanto");
        x.champion = 123L;
        x.epilogueAt = 456L;
        x.lastTry = 789L;
        x.titleTries = 3;
        x.titleLosses = 2;
        StoryState.Entry y = StoryState.roundTrip(x);
        check(y.mode == x.mode && y.detected && y.legacy && y.prologue && y.whatsNew.equals(StoryLogic.VERSION) && y.act == 4, "round trip flags", fails);
        check(y.beats.equals(x.beats) && y.champion == 123L && y.epilogueAt == 456L && y.lastTry == 789L && y.titleTries == 3 && y.titleLosses == 2,
                "round trip beats + times", fails);
        StoryState.Entry blank = StoryState.roundTrip(new StoryState.Entry());
        check(blank.mode == StoryLogic.UNDECIDED && !blank.prologue && blank.beats.isEmpty() && blank.act == -1, "round trip blank", fails);

        // ---------------------------------------------------------------- League table
        check(StoryLeague.REGIONS.size() == 4, "4 regions", fails);
        for (String r : StoryLeague.REGIONS) {
            String champ = StoryLeague.champion(r);
            check(!champ.isEmpty() && StoryLeague.flags(champ).equals(List.of(StoryLeague.CHAMP_FLAG + r)), "champion of " + r, fails);
            int e4 = 0;
            for (StoryLeague.Member m : StoryLeague.all()) if (m.region().equals(r) && !m.champion()) e4++;
            check(e4 == 4, "4 Elite Four in " + r, fails);
        }
        check(StoryLeague.flags("kanto_league_lorelei").equals(List.of(StoryLeague.E4_FLAG + "kanto:kanto_league_lorelei")), "E4 flag", fails);
        check(StoryLeague.flags("unknown_trainer").isEmpty() && StoryLeague.flags(null).isEmpty(), "unknown trainer", fails);

        // ---------------------------------------------------------------- scripts.json + lang + fit
        try {
            JsonObject scripts = CallDialog.readJar("/assets/tcgshop/calls/scripts.json");
            JsonObject en = CallDialog.readJar("/assets/tcgshop/lang/en_us.json"), es = CallDialog.readJar("/assets/tcgshop/lang/es_es.json");
            for (String s : StoryLogic.SCRIPTS) {
                check(scripts.has(s), "scripts.json has " + s, fails);
                if (!scripts.has(s)) continue;
                JsonObject o = scripts.getAsJsonObject(s);
                check("oak".equals(o.get("prof").getAsString()), s + " has a fallback caller", fails);
                for (var l : o.getAsJsonArray("lines")) {
                    String k = l.getAsString();
                    check(en.has(k) && es.has(k), "lang " + k, fails);
                    if (en.has(k)) check(CallDialog.fits(en.get(k).getAsString()), "fits en " + k, fails);
                    if (es.has(k)) check(CallDialog.fits(es.get(k).getAsString()), "fits es " + k, fails);
                }
            }
            List<String> keys = new ArrayList<>(List.of("tcgshop.story.don.sender", "tcgshop.story.don.name", "tcgshop.story.don.line",
                    "tcgshop.title.story.champion", "tcgshop.story.new.title", "tcgshop.story.new.start", "tcgshop.story.new.keep",
                    "tcgshop.story.settings.label", "tcgshop.story.title.start", "tcgshop.story.title.lost", "tcgshop.story.champion.broadcast",
                    "tcgshop.story.fair.broadcast", "tcgshop.story.arena.play", "tcgshop.story.app.title_match"));
            for (var pt : dev.tcgshop.partners.Partners.selectableList(true)) keys.add("tcgshop.story.list." + pt.id()); // 2.5.0
            for (String f : List.of("don", "stranger", "emma", "jenny", "looker")) { keys.add("tcgshop.contact." + f); keys.add("tcgshop.contact." + f + ".place"); }
            keys.add("tcgshop.story.don.hung_up");
            keys.add("tcgshop.partner.picker.title_first");
            keys.add("tcgshop.partner.picker.sub_first");
            // who is on the line, and a conversation behind every story call
            for (String sc : StoryLogic.SCRIPTS) {
                var scene = dev.tcgshop.scene.Scenes.find(dev.tcgshop.scene.Scenes.STORY, sc.substring("story_".length()));
                check(scene != null, "scene for " + sc, fails);
                if (scene != null) keys.add(dev.tcgshop.scene.SceneRunner.nameKey(dev.tcgshop.scene.SceneRunner.faceOf(scene)));
            }
            var first = dev.tcgshop.scene.Scenes.find(dev.tcgshop.scene.Scenes.STORY, "prologue");
            check(first != null && dev.tcgshop.scene.SceneRunner.faceOf(first).equals("stranger"), "the first call has no name", fails);
            for (String b : Story.DON_BEATS) keys.add("tcgshop.story.don." + b);
            for (String b : Story.RAFFLE_TEXTS) keys.add("tcgshop.story.raffle." + b);
            for (StoryEcho.Echo eko : StoryEcho.ALL) if (!eko.voice().isEmpty()) keys.add("tcgshop.story.echo." + eko.id());
            for (String t : StoryEcho.TOPICS.keySet()) keys.add("tcgshop.preact.generic." + t);
            for (var pt : dev.tcgshop.partners.Partners.selectableList(true)) for (String t : List.of("react_sanctuary", "react_giovanni")) keys.add("tcgshop.pline." + pt.id() + "." + t + ".1");
            for (String g : Legends.GROUPS.keySet()) { keys.add("tcgshop.story.legend." + g); keys.add("tcgshop.story.place." + g); }
            for (var l : dev.tcgshop.world.gym.GymLeaders.ALL) keys.add("tcgshop.story.gym." + l.type());
            for (String f : List.of("don", "proton", "guard")) for (String s : List.of(".beaten", ".lost")) keys.add("tcgshop.story.foe." + f + s);
            for (String s : List.of("no_pokemon", "busy", "failed")) keys.add("tcgshop.story.foe.err." + s);
            keys.addAll(List.of("tcgshop.story.place.rocket", "tcgshop.story.place.unknown", "tcgshop.contact.raffle", "tcgshop.story.gym.count", "tcgshop.story.title.half",
                    "tcgshop.story.foe.don.arrive", "tcgshop.story.foe.proton.arrive", "tcgshop.story.foe.not_you", "tcgshop.story.foe.no_room", "tcgshop.story.foe.guard.name",
                    "tcgshop.role.foe.don.manager", "tcgshop.role.foe.proton.black_market", "tcgshop.role.foe.guard.guard", "item.tcgshop.delivery_sheet", "entity.tcgshop.story_foe",
                    "tcgshop.sanctuary.sheet.tip", "tcgshop.sanctuary.sheet.blank", "tcgshop.sanctuary.sheet.here", "tcgshop.sanctuary.sheet.far", "tcgshop.sanctuary.plate.empty",
                    "tcgshop.sanctuary.wrong", "tcgshop.sanctuary.lock", "tcgshop.sanctuary.all_locks", "tcgshop.sanctuary.released", "tcgshop.sanctuary.tune.start", "tcgshop.sanctuary.tune.next"));
            for (int i = 0; i < 5; i++) keys.add("tcgshop.sanctuary.hint." + i);
            for (String d : List.of("north", "south", "east", "west")) keys.add("tcgshop.sanctuary.dir." + d);
            for (String b : List.of("don_lost", "don_lost_again", "don_lost_battle", "don_after")) keys.add("tcgshop.story.don." + b);
            for (String b : Story.OAK_TEXTS) keys.add("tcgshop.story.oak_text." + b);
            for (int a = 0; a <= StoryLogic.ACT_EPILOGUE; a++) keys.add(StoryLogic.actKey(a));
            for (int c = 1; c <= 6; c++) {
                keys.add(StoryLogic.chapterKey(c));
                keys.add(StoryLogic.chapterDescKey(c));
            }
            for (String why : List.of("disabled", "story_off", "champion", "dome", "badges", "playing", "wait")) keys.add("tcgshop.story.title.err." + why);
            for (String k : keys) check(en.has(k) && es.has(k), "lang " + k, fails);
            for (int c = 1; c <= 6; c++) {
                if (en.has(StoryLogic.chapterKey(c))) check(en.get(StoryLogic.chapterKey(c)).getAsString().length() <= 26, "chapter name fits " + c, fails);
                if (es.has(StoryLogic.chapterKey(c))) check(es.get(StoryLogic.chapterKey(c)).getAsString().length() <= 26, "chapter name fits es " + c, fails);
            }
        } catch (Exception ex) {
            fails.add("resources: " + ex);
        }

        return fails.isEmpty() ? "OK (" + checks + " checks)" : "FAIL " + fails.size() + ": " + String.join("; ", fails.subList(0, Math.min(12, fails.size())));
    }
}
