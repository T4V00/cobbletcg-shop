package dev.tcgshop.packduel;

import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 2.4.0 · Pack Challenger: who they are and what they battle with. Teams are TrainerBattle specs. Everyday and evolved
 * teams are evolution lines (the form fits the level); the competitive sets are full ones.
 */
public final class PackTrainers {
    private PackTrainers() {}

    private static final String GARCHOMP = "garchomp nature=jolly ability=roughskin held_item=cobblemon:life_orb moves=swordsdance,earthquake,dragonclaw,stoneedge|atk,spe",
            METAGROSS = "metagross nature=adamant ability=clearbody held_item=cobblemon:assault_vest moves=meteormash,zenheadbutt,earthquake,bulletpunch|atk,hp",
            GYARADOS = "gyarados nature=adamant ability=intimidate held_item=cobblemon:leftovers moves=dragondance,waterfall,earthquake,icefang|atk,spe",
            VOLCARONA = "volcarona nature=timid ability=flamebody held_item=cobblemon:leftovers moves=quiverdance,flamethrower,bugbuzz,gigadrain|spa,spe",
            TOXAPEX = "toxapex nature=bold ability=regenerator held_item=cobblemon:black_sludge moves=scald,toxic,recover,haze|hp,def",
            CLEFABLE = "clefable nature=calm ability=magicguard held_item=cobblemon:leftovers moves=moonblast,flamethrower,softboiled,calmmind|hp,spd",
            TYRANITAR = "tyranitar nature=adamant ability=sandstream held_item=cobblemon:choice_band moves=stoneedge,crunch,earthquake,icepunch|atk,hp",
            EXCADRILL = "excadrill nature=jolly ability=sandrush held_item=cobblemon:focus_sash moves=earthquake,ironhead,rockslide,swordsdance|atk,spe",
            CORVIKNIGHT = "corviknight nature=impish ability=mirrorarmor held_item=cobblemon:leftovers moves=bravebird,bodypress,roost,bulkup|hp,def",
            DRAGONITE = "dragonite nature=adamant ability=multiscale held_item=cobblemon:choice_band moves=extremespeed,dragonclaw,earthquake,firepunch|atk,spe",
            GENGAR = "gengar nature=timid ability=cursedbody held_item=cobblemon:choice_specs moves=shadowball,sludgebomb,focusblast,thunderbolt|spa,spe",
            AZUMARILL = "azumarill nature=adamant ability=hugepower held_item=cobblemon:choice_band moves=aquajet,playrough,waterfall,superpower|atk,hp",
            SCIZOR = "scizor nature=adamant ability=technician held_item=cobblemon:choice_band moves=bulletpunch,uturn,knockoff,superpower|atk,hp",
            HYDREIGON = "hydreigon nature=timid ability=levitate held_item=cobblemon:choice_specs moves=dracometeor,darkpulse,flamethrower,earthpower|spa,spe",
            TOGEKISS = "togekiss nature=timid ability=serenegrace held_item=cobblemon:leftovers moves=airslash,dazzlinggleam,roost,nastyplot|spa,spe",
            SALAMENCE = "salamence nature=naive ability=intimidate held_item=cobblemon:life_orb moves=dragondance,outrage,earthquake,fireblast|atk,spe",
            GHOLDENGO = "gholdengo nature=timid ability=goodasgold held_item=cobblemon:choice_specs moves=makeitrain,shadowball,thunderbolt,focusblast|spa,spe",
            DRAGAPULT = "dragapult nature=jolly ability=infiltrator held_item=cobblemon:choice_band moves=dragondarts,uturn,phantomforce,suckerpunch|atk,spe";

    /**
     * skin: a skin set of NpcSkins (last part of the role key). min / max: packs of this difficulty bring this trainer.
     * ai / level: added to the plan. up: uses the Pokémon of one tier higher. items: what the team holds below the
     * competitive tier.
     */
    public enum Archetype {
        ROOKIE("tourist", 0, 0.35, 0, 0, false,
                List.of("oran_berry", "sitrus_berry"),
                List.of("rattata>raticate@20", "pidgey>pidgeotto@18>pidgeot@36", "bidoof>bibarel@15", "eevee", "growlithe>arcanine@36",
                        "mareep>flaaffy@15>ampharos@30", "starly>staravia@14>staraptor@34"),
                List.of("pidgeot", "bibarel", "raticate", "arcanine", "ampharos", "staraptor", "snorlax"), List.of()),
        BUG("tourist", 0, 0.85, 0, 0, false,
                List.of("silver_powder", "sitrus_berry", "bright_powder"),
                List.of("caterpie>metapod@7>butterfree@10", "weedle>kakuna@7>beedrill@10", "ledyba>ledian@18", "spinarak>ariados@22",
                        "wurmple>silcoon@7>beautifly@10", "yanma", "grubbin>charjabug@20>vikavolt@40"),
                List.of("heracross", "pinsir", "scyther", "joltik>galvantula@36", "ledyba>ledian@18", "dewpider>araquanid@22", "vikavolt"),
                List.of(VOLCARONA, SCIZOR,
                        "heracross nature=jolly ability=moxie held_item=cobblemon:choice_scarf moves=megahorn,closecombat,knockoff,stoneedge|atk,spe",
                        "galvantula nature=timid ability=compoundeyes held_item=cobblemon:life_orb moves=thunder,bugbuzz,gigadrain,energyball|spa,spe",
                        "golisopod nature=adamant ability=emergencyexit held_item=cobblemon:assault_vest moves=firstimpression,liquidation,leechlife,aquajet|atk,hp",
                        "araquanid nature=adamant ability=waterbubble held_item=cobblemon:assault_vest moves=liquidation,leechlife,crunch,mirrorcoat|atk,hp",
                        "forretress nature=relaxed ability=sturdy held_item=cobblemon:leftovers moves=stealthrock,gyroball,voltswitch,earthquake|hp,def")),
        ANGLER("park_operator", 0, 1, 0, 0, false,
                List.of("mystic_water", "sitrus_berry", "leftovers"),
                List.of("magikarp>gyarados@20", "poliwag>poliwhirl@25", "tentacool>tentacruel@30", "goldeen>seaking@33", "wingull>pelipper@25",
                        "krabby>kingler@28", "psyduck>golduck@33"),
                List.of("gyarados", "lapras", "tentacruel", "seaking", "pelipper", "kingler", "golduck"),
                List.of(GYARADOS, TOXAPEX, AZUMARILL,
                        "swampert nature=adamant ability=torrent held_item=cobblemon:leftovers moves=earthquake,waterfall,icepunch,stealthrock|atk,hp",
                        "kingdra nature=modest ability=swiftswim held_item=cobblemon:life_orb moves=hydropump,dracometeor,icebeam,raindance|spa,spe",
                        "pelipper nature=bold ability=drizzle held_item=cobblemon:leftovers moves=scald,hurricane,uturn,roost|hp,def",
                        "milotic nature=bold ability=marvelscale held_item=cobblemon:leftovers moves=scald,icebeam,recover,haze|hp,def")),
        GAMBLER("scalper", 0.1, 1, 0, 0, false,
                List.of("quick_claw", "focus_band", "scope_lens", "kings_rock"),
                List.of("meowth>persian@28", "murkrow", "voltorb>electrode@30", "togepi>togetic@25", "sneasel", "absol", "machop>machoke@28"),
                List.of("persian", "electrode", "absol", "togetic", "hariyama", "sneasel", "honchkrow"),
                List.of(GENGAR, TOGEKISS, GHOLDENGO,
                        "machamp nature=adamant ability=noguard held_item=cobblemon:lum_berry moves=dynamicpunch,stoneedge,knockoff,bulletpunch|atk,hp",
                        "absol nature=jolly ability=superluck held_item=cobblemon:scope_lens moves=nightslash,psychocut,stoneedge,suckerpunch|atk,spe",
                        "honchkrow nature=adamant ability=superluck held_item=cobblemon:scope_lens moves=bravebird,nightslash,suckerpunch,superpower|atk,spe",
                        "porygonz nature=modest ability=adaptability held_item=cobblemon:choice_specs moves=triattack,darkpulse,icebeam,thunderbolt|spa,spe")),
        MYSTIC("black_market", 0.15, 1, 0, 0, false,
                List.of("wise_glasses", "sitrus_berry", "leftovers"),
                List.of("gastly>haunter@25", "abra>kadabra@16", "ralts>kirlia@20>gardevoir@30", "duskull>dusclops@37", "drowzee>hypno@26",
                        "litwick>lampent@41", "slowpoke>slowbro@37"),
                List.of("haunter", "kadabra", "gardevoir", "dusclops", "hypno", "slowbro", "mimikyu"),
                List.of(GENGAR, CLEFABLE,
                        "alakazam nature=timid ability=magicguard held_item=cobblemon:life_orb moves=psychic,shadowball,focusblast,dazzlinggleam|spa,spe",
                        "chandelure nature=timid ability=flashfire held_item=cobblemon:choice_specs moves=shadowball,fireblast,energyball,psychic|spa,spe",
                        "aegislash nature=quiet ability=stancechange held_item=cobblemon:leftovers moves=shadowball,flashcannon,shadowsneak,kingsshield|spa,hp",
                        "gardevoir nature=timid ability=trace held_item=cobblemon:choice_specs moves=psychic,moonblast,shadowball,focusblast|spa,spe",
                        "mimikyu nature=jolly ability=disguise held_item=cobblemon:life_orb moves=swordsdance,playrough,shadowclaw,shadowsneak|atk,spe")),
        VETERAN("wholesaler", 0.3, 1, 1, 0, false,
                List.of("leftovers", "expert_belt", "rocky_helmet", "lum_berry"),
                List.of("machop>machoke@28", "geodude>graveler@25", "gible>gabite@24>garchomp@48", "shinx>luxio@15>luxray@30", "snorlax",
                        "aron>lairon@32>aggron@42"),
                List.of("luxray", "snorlax", "gliscor", "swampert", "arcanine", "rhyhorn>rhydon@42", "staraptor"),
                List.of(GARCHOMP, METAGROSS, TYRANITAR, EXCADRILL, CORVIKNIGHT, DRAGONITE, TOGEKISS)),
        /** Battles badly, pays well: stronger Pokémon than the price asks for, with nobody competent giving the orders. */
        INVESTOR("trader", 0.4, 1, -3, 2, true,
                List.of("leftovers", "life_orb", "expert_belt"),
                List.of("dratini>dragonair@30>dragonite@55", "gible>gabite@24>garchomp@48", "beldum>metang@20>metagross@45", "bagon>shelgon@30>salamence@50",
                        "larvitar>pupitar@30>tyranitar@55", "deino>zweilous@50>hydreigon@64"),
                List.of("dratini>dragonair@30>dragonite@55", "gible>gabite@24>garchomp@48", "beldum>metang@20>metagross@45", "bagon>shelgon@30>salamence@50",
                        "larvitar>pupitar@30>tyranitar@55", "deino>zweilous@50>hydreigon@64"),
                List.of(HYDREIGON, SALAMENCE, GARCHOMP, GHOLDENGO, METAGROSS, DRAGAPULT, TYRANITAR));

        public final String key = name().toLowerCase(Locale.ROOT), skin;
        public final double min, max;
        public final int ai, level;
        public final boolean up;
        final List<String> items;
        final List<List<String>> pools;

        Archetype(String skin, double min, double max, int ai, int level, boolean up, List<String> items,
                  List<String> everyday, List<String> evolved, List<String> sets) {
            this.skin = skin;
            this.min = min;
            this.max = max;
            this.ai = ai;
            this.level = level;
            this.up = up;
            this.items = items;
            this.pools = List.of(everyday, evolved, sets);
        }

        /** Role key: its last part picks the skin set. */
        public String roleKey() { return "tcgshop.role.packch." + key + "." + skin; }

        public static Archetype of(String key) {
            for (Archetype a : values()) if (a.key.equals(key)) return a;
            return null;
        }
    }

    /** Someone who would carry a pack of this difficulty. */
    public static Archetype pick(double d, RandomSource r) {
        List<Archetype> ok = new ArrayList<>();
        for (Archetype a : Archetype.values()) if (d >= a.min && d <= a.max) ok.add(a);
        return ok.get(r.nextInt(ok.size())); // ANGLER takes any difficulty: never empty
    }

    /** The plan with this trainer's own habits. */
    public static PackDuelRules.Plan adjust(PackDuelRules.Plan p, Archetype a, int maxAi) {
        int tier = Math.min(2, p.tier() + (a.up ? 1 : 0));
        if (a.pools.get(tier).isEmpty()) tier--;
        return new PackDuelRules.Plan(p.difficulty(), Math.max(1, Math.min(100, p.level() + a.level)), p.size(), p.ivs(),
                Math.max(0, Math.min(maxAi, p.ai() + a.ai)), p.items(), tier);
    }

    /** The team as TrainerBattle specs. */
    public static List<String> team(Archetype a, PackDuelRules.Plan p, RandomSource r) {
        List<String> left = new ArrayList<>(a.pools.get(p.tier()));
        List<String> out = new ArrayList<>();
        while (out.size() < p.size() && !left.isEmpty()) {
            String set = left.remove(r.nextInt(left.size()));
            int bar = set.indexOf('|');
            String props = bar < 0 ? set : set.substring(0, bar), evs = bar < 0 ? "" : set.substring(bar);
            int sp = props.indexOf(' ');
            String species = PackDuelRules.evolve(sp < 0 ? props : props.substring(0, sp), p.level()), rest = sp < 0 ? "" : props.substring(sp);
            boolean holds = out.size() < p.items();
            if (!holds) rest = rest.replaceAll(" held_item=\\S+", "");
            else if (!rest.contains("held_item=")) rest += " held_item=cobblemon:" + a.items.get(r.nextInt(a.items.size()));
            out.add(species + " level=" + p.level() + (p.ivs() > 0 ? " min_perfect_ivs=" + p.ivs() : "") + " uncatchable=yes" + rest + evs);
        }
        return out;
    }
}
