#!/usr/bin/env python3
"""
2.2.0: Hard Mode teams for the 32 Cobbleverse gym leaders (RCT trainers of COBBLEVERSE-RCT-DP-v21).

Writes common/src/main/resources/data/tcgshop/rct_hard/<trainerId>.json in rctmod's TrainerTeam schema (the same JSON the
datapack uses in data/rctmod/trainers/), read at runtime by dev.tcgshop.compat.rct.HardTeams and swapped into RCT when
config/tcgshop-hardgyms.json has "enabled": true.

Rules every team follows (the selftest rct_hard_gyms re-checks them in game):
  * GEN_9_DOUBLES, exactly 6 Pokemon, every one at the leader's ORIGINAL max level (so RCT's level cap never moves);
  * IVs 31 (Spe 0 on Trick Room setters/abusers, Atk 0 on special attackers that never hit physically);
  * EVs fully invested (508) with purposeful spreads; natures that match them;
  * at most 4 moves; one item per Pokemon and no duplicate items (VGC item clause);
  * gimmick budget by level cap: <=25 none; 26-45 exactly one (mega OR tera OR Z); 46-60 one mega + one tera;
    >=61 one mega + one tera + one Z-crystal (on a Pokemon that is not the mega);
  * no legendaries except Giovanni's Mewtwo (already in the original team);
  * AI sharpened (moveBias 1.2, switchBias 0.35, statMoveBias 0.9, itemBias 1.0, maxSelectMargin 0.05); one more
    Full Restore than the original, maxItemUses to match.

Set line format:  "species[/aspect] @item | ability | nature | hp/atk/def/spa/spd/spe | move,move,move,move [| key:value]"
  extra keys: tera:<type>   iv:spe0 | iv:atk0 | iv:atk0spe0   g:M|F   (gender; otherwise derived from the species data)
Items without a namespace are Cobblemon items; mega stones and Z-crystals get "mega_showdown:".

Optional validation against the real game data (species exist, ability legal for the species/form, moves in the
learnset -> warnings), pass the Cobblemon jar:  python -I -X utf8 tools/gen_hard_teams_22.py [path/to/Cobblemon.jar]
Standard library only; deterministic; idempotent.
"""
import json
import sys
import zipfile
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
OUT = PROJECT / "common" / "src" / "main" / "resources" / "data" / "tcgshop" / "rct_hard"

MEGA_STONES = set("""abomasite absolite aerodactylite aggronite alakazite altarianite ampharosite audinite banettite
barbaracite baxcalibrite beedrillite blastoisinite blazikenite cameruptite chandelurite charizardite_x charizardite_y
chesnaughtite chimechite clefablite crabominite delphoxite diancite dragalgite dragoninite drampanite eelektrossite
emboarite excadrite falinksite feraligite floettite froslassite galladite garchompite gardevoirite gengarite glalitite
glimmoranite golisopite golurkite greninjite gyaradosite hawluchanite heracronite houndoominite kangaskhanite latiasite
latiosite lopunnite lucarionite malamarite manectite mawilite medichamite meganiumite meowsticite metagrossite
mewtwonite_x mewtwonite_y pidgeotite pinsirite pyroarite raichunite_x raichunite_y sablenite salamencite sceptilite
scizorite scolipite scovillainite scraftinite sharpedonite skarmorite slowbronite staraptite starminite steelixite
swampertite tyranitarite venusaurite victreebelite""".split())
Z_CRYSTALS = set(t + "_z" for t in """buginium darkinium dragonium electrium fairium fightinium firium flyinium ghostium
grassium groundium icium normalium poisonium psychium rockium steelium waterium aloraichium decidium eevium incinium
kommonium lunalium lycanium marshadium mewnium mimikium pikanium pikashunium primarium snorlium solganium tapunium
ultranecrozium""".split()) | {"absolite_z", "garchompite_z", "lucarionite_z"}
TERA = set("""normal fire water grass electric ice fighting poison ground flying psychic bug rock ghost dragon dark steel
fairy stellar""".split())
NATURES = set("""hardy lonely brave adamant naughty bold docile relaxed impish lax timid hasty serious jolly naive modest
mild quiet bashful rash calm gentle sassy careful quirky""".split())

# trainerId -> (region, order, display name, type, level cap = original max level, original maxItemUses, badge item)
LEADERS = {
    "kanto_brock": ("kanto", 1, "Brock", "rock", 20, 2, "kanto_boulder_badge"),
    "kanto_misty": ("kanto", 2, "Misty", "water", 25, 2, "kanto_cascade_badge"),
    "kanto_ltsurge": ("kanto", 3, "Lt. Surge", "electric", 35, 2, "kanto_thunder_badge"),
    "kanto_erika": ("kanto", 4, "Erika", "grass", 40, 3, "kanto_rainbow_badge"),
    "kanto_koga": ("kanto", 5, "Koga", "poison", 50, 3, "kanto_soul_badge"),
    "kanto_sabrina": ("kanto", 6, "Sabrina", "psychic", 55, 3, "kanto_marsh_badge"),
    "kanto_blaine": ("kanto", 7, "Blaine", "fire", 60, 4, "kanto_volcano_badge"),
    "kanto_giovanni": ("kanto", 8, "Giovanni", "ground", 70, 4, "kanto_earth_badge"),
    "johto_valerio": ("johto", 1, "Valerio", "flying", 20, 1, "johto_zephyr_badge"),
    "johto_raffaello": ("johto", 2, "Raffaello", "bug", 30, 1, "johto_hive_badge"),
    "johto_chiara": ("johto", 3, "Chiara", "normal", 35, 2, "johto_plain_badge"),
    "johto_angelo": ("johto", 4, "Angelo", "ghost", 45, 3, "johto_fog_badge"),
    "johto_furio": ("johto", 5, "Furio", "fighting", 50, 3, "johto_storm_badge"),
    "johto_jasmine": ("johto", 6, "Jasmine", "steel", 60, 3, "johto_mineral_badge"),
    "johto_alfredo": ("johto", 7, "Alfredo", "ice", 65, 4, "johto_glacier_badge"),
    "johto_sandra": ("johto", 8, "Sandra", "dragon", 70, 5, "johto_rising_badge"),
    "hoenn_petra": ("hoenn", 1, "Petra", "rock", 21, 1, "hoenn_stone_badge"),
    "hoenn_rudi": ("hoenn", 2, "Rudi", "fighting", 30, 1, "hoenn_knuckle_badge"),
    "hoenn_walter": ("hoenn", 3, "Walter", "electric", 36, 2, "hoenn_dynamo_badge"),
    "hoenn_fiammetta": ("hoenn", 4, "Fiammetta", "fire", 42, 3, "hoenn_heat_badge"),
    "hoenn_norman": ("hoenn", 5, "Norman", "normal", 50, 3, "hoenn_balance_badge"),
    "hoenn_alice": ("hoenn", 6, "Alice", "flying", 56, 4, "hoenn_feather_badge"),
    "hoenn_tell": ("hoenn", 7, "Tell", "psychic", 62, 5, "hoenn_mind_badge"),
    "hoenn_adriano": ("hoenn", 8, "Adriano", "water", 70, 5, "hoenn_rain_badge"),
    "sinnoh_pedro": ("sinnoh", 1, "Pedro", "rock", 30, 2, "sinnoh_coal_badge"),
    "sinnoh_gardenia": ("sinnoh", 2, "Gardenia", "grass", 36, 2, "sinnoh_forest_badge"),
    "sinnoh_marzia": ("sinnoh", 3, "Marzia", "fighting", 43, 3, "sinnoh_cobble_badge"),
    "sinnoh_omar": ("sinnoh", 4, "Omar", "water", 49, 3, "sinnoh_fen_badge"),
    "sinnoh_fannie": ("sinnoh", 5, "Fannie", "ghost", 55, 4, "sinnoh_relic_badge"),
    "sinnoh_ferruccio": ("sinnoh", 6, "Ferruccio", "steel", 60, 5, "sinnoh_mine_badge"),
    "sinnoh_bianca": ("sinnoh", 7, "Bianca", "ice", 67, 5, "sinnoh_icicle_badge"),
    "sinnoh_corrado": ("sinnoh", 8, "Corrado", "electric", 75, 6, "sinnoh_beacon_badge"),
}

# ===================================================================================================== the 32 teams
# Speed notes assume 31 IVs and the cap level of that leader. "TR" = Trick Room; "TW" = Tailwind.
TEAMS = {
    # ---------------------------------------------------------------- KANTO
    # Brock 20: Sand Stream + Rock Slide flinch spam. Sturdy/Sash walls, Wide Guard against the player's spread moves.
    "kanto_brock": [
        "hippopotas @sitrus_berry | sandstream | impish | 252/0/252/0/4/0 | yawn,rocktomb,bite,protect",
        "onix @eviolite | sturdy | jolly | 4/252/0/0/0/252 | rockslide,stealthrock,dragonbreath,protect",  # fastest rock: flinches first
        "nosepass @rocky_helmet | sandforce | relaxed | 252/0/252/0/4/0 | wideguard,thunderwave,rockslide,protect",
        "tyrunt @life_orb | strongjaw | adamant | 4/252/0/0/0/252 | bite,rocktomb,stomp,protect",
        "rockruff @focus_sash | vitalspirit | jolly | 4/252/0/0/0/252 | rockslide,bite,sandattack,protect",
        "rhyhorn @hard_stone | lightningrod | adamant | 252/252/0/0/4/0 | rockblast,bulldoze,stomp,protect",  # Lightning Rod covers the Water/Electric answers
    ],
    # Misty 25: Drizzle + Swift Swim; Hurricane never misses in rain; Volt Absorb Chinchou eats the player's Electric moves.
    "kanto_misty": [
        "pelipper @damp_rock | drizzle | modest | 4/0/0/252/0/252 | hurricane,scald,tailwind,protect",
        "starmie @life_orb | analytic | timid | 4/0/0/252/0/252 | scald,psybeam,icebeam,protect",
        "golduck @wise_glasses | swiftswim | modest | 4/0/0/252/0/252 | muddywater,icebeam,encore,protect",  # Muddy Water: spread + accuracy drops
        "buizel @mystic_water | swiftswim | jolly | 4/252/0/0/0/252 | aquajet,waterfall,icefang,protect",
        "chinchou @eviolite | voltabsorb | modest | 252/0/4/252/0/0 | electroweb,bubblebeam,thunderwave,protect",
        "frogadier @focus_sash | protean | timid | 4/0/0/252/0/252 | waterpulse,quickattack,smokescreen,protect",
    ],
    # Lt. Surge 35: Electric Surge + Rising Voltage, Tailwind (Wind Power charges Kilowattrel), Electroweb speed control.
    # Gimmick: Tera Flying Raichu (Ground immunity + Tera Blast after Fake Out).
    "kanto_ltsurge": [
        "raichu @focus_sash | lightningrod | timid | 4/0/0/252/0/252 | fakeout,thunderbolt,terablast,protect | tera:flying",
        "pincurchin @sitrus_berry | electricsurge | modest | 252/0/4/252/0/0 | risingvoltage,electroweb,suckerpunch,protect",
        "magneton @eviolite | sturdy | modest | 252/0/0/252/4/0 | electroweb,flashcannon,thunderbolt,protect",
        "rotom/wash-appliance @leftovers | levitate | modest | 252/0/0/252/4/0 | hydropump,voltswitch,willowisp,protect",
        "kilowattrel @life_orb | windpower | timid | 4/0/0/252/0/252 | tailwind,airslash,thunderbolt,protect",
        "toxtricity @throat_spray | punkrock | modest | 4/0/0/252/0/252 | overdrive,sludgebomb,voltswitch,protect",
    ],
    # Erika 40: Drought + Chlorophyll sweepers, Rage Powder/Spore support. Gimmick: Mega Venusaur (Thick Fat).
    "kanto_erika": [
        "venusaur @venusaurite | chlorophyll | modest | 252/0/0/252/0/4 | sleeppowder,gigadrain,sludgebomb,protect",
        "ninetales @heat_rock | drought | timid | 4/0/0/252/0/252 | heatwave,encore,willowisp,protect",
        "amoonguss @rocky_helmet | regenerator | relaxed | 252/0/172/0/84/0 | ragepowder,spore,pollenpuff,protect",
        "bellossom @sitrus_berry | chlorophyll | modest | 4/0/0/252/0/252 | quiverdance,energyball,moonblast,protect",
        "jumpluff @mental_herb | chlorophyll | jolly | 252/0/4/0/0/252 | sleeppowder,encore,tailwind,acrobatics",
        "victreebel @life_orb | chlorophyll | modest | 4/0/0/252/0/252 | weatherball,sludgebomb,gigadrain,protect",
    ],
    # Koga 50: Tailwind + spread poison, Fake Out, Neutralizing pressure. Mega Gengar, Tera Ghost Crobat.
    "kanto_koga": [
        "crobat @mental_herb | infiltrator | jolly | 252/0/4/0/0/252 | tailwind,superfang,taunt,bravebird | tera:ghost",
        "gengar @gengarite | cursedbody | timid | 4/0/0/252/0/252 | sludgebomb,shadowball,icywind,protect",
        "weezing/galarian @black_sludge | levitate | bold | 252/0/252/4/0/0 | strangesteam,willowisp,clearsmog,protect",
        "toxicroak @focus_sash | dryskin | adamant | 4/252/0/0/0/252 | fakeout,poisonjab,drainpunch,suckerpunch",
        "nidoking @life_orb | sheerforce | timid | 4/0/0/252/0/252 | sludgewave,earthpower,icebeam,protect",
        "drapion @scope_lens | sniper | jolly | 4/252/0/0/0/252 | nightslash,crosspoison,knockoff,protect",
    ],
    # Sabrina 55: Psychic Surge + double Trick Room (Hatterene, Mega Slowbro), Follow Me Indeedee. Tera Fire Hatterene.
    "kanto_sabrina": [
        "indeedee/female @psychic_seed | psychicsurge | sassy | 252/0/4/0/252/0 | followme,helpinghand,expandingforce,protect | iv:atk0spe0 | g:F",
        "hatterene @life_orb | magicbounce | quiet | 252/0/0/252/4/0 | trickroom,expandingforce,dazzlinggleam,protect | iv:atk0spe0 | tera:fire",
        "slowbro @slowbronite | regenerator | relaxed | 252/0/252/4/0/0 | trickroom,scald,psyshock,protect | iv:atk0spe0",
        "reuniclus @leftovers | magicguard | quiet | 252/0/4/252/0/0 | expandingforce,focusblast,shadowball,protect | iv:atk0spe0",
        "medicham @sitrus_berry | purepower | brave | 252/252/4/0/0/0 | zenheadbutt,drainpunch,bulletpunch,protect | iv:spe0",
        "gallade @lum_berry | sharpness | brave | 252/252/4/0/0/0 | sacredsword,psychocut,leafblade,protect | iv:spe0",
    ],
    # Blaine 60: Drought + Heat Wave/Eruption, double Intimidate, Rage Powder Volcarona. Mega Charizard Y, Tera Grass Torkoal.
    "kanto_blaine": [
        "torkoal @heat_rock | drought | quiet | 252/0/4/252/0/0 | eruption,solarbeam,bodypress,protect | iv:spe0 | tera:grass",
        "charizard @charizardite_y | solarpower | timid | 4/0/0/252/0/252 | heatwave,solarbeam,airslash,protect",
        "arcanine @sitrus_berry | intimidate | careful | 252/4/0/0/252/0 | flareblitz,extremespeed,snarl,protect",
        "incineroar @shuca_berry | intimidate | careful | 252/4/0/0/252/0 | fakeout,flareblitz,partingshot,knockoff",
        "volcarona @focus_sash | flamebody | timid | 4/0/0/252/0/252 | ragepowder,quiverdance,heatwave,gigadrain",
        "typhlosion/hisuian @choice_scarf | frisk | modest | 4/0/0/252/0/252 | eruption,shadowball,heatwave,focusblast",
    ],
    # Giovanni 70: Sand Stream boss team, Fake Out Persian, Sand Rush Excadrill, Mega Mewtwo Y. Tera Water Rhyperior,
    # Groundium Z (Tectonic Rage) on Excadrill.
    "kanto_giovanni": [
        "tyranitar @chople_berry | sandstream | adamant | 252/252/0/0/4/0 | rockslide,knockoff,lowkick,protect",
        "excadrill @groundium_z | sandrush | adamant | 4/252/0/0/0/252 | highhorsepower,ironhead,rockslide,protect",
        "rhyperior @weakness_policy | solidrock | adamant | 252/252/0/0/4/0 | rockslide,highhorsepower,megahorn,protect | tera:water",
        "persian @focus_sash | technician | jolly | 252/4/0/0/0/252 | fakeout,icywind,taunt,uturn",
        "nidoqueen @life_orb | sheerforce | modest | 4/0/0/252/0/252 | earthpower,sludgebomb,icebeam,protect | g:F",
        "mewtwo @mewtwonite_y | pressure | timid | 4/0/0/252/0/252 | psystrike,aurasphere,icebeam,protect",
    ],
    # ---------------------------------------------------------------- JOHTO
    # Valerio (Falkner) 20: Tailwind birds, Bulldoze from an all-Flying/Levitate-free side, Intimidate Staravia,
    # Wide Lens Hypnosis.
    "johto_valerio": [
        "pidgeotto @eviolite | bigpecks | jolly | 252/0/4/0/0/252 | tailwind,wingattack,quickattack,protect",
        "staravia @sitrus_berry | intimidate | jolly | 4/252/0/0/0/252 | bravebird,quickattack,doubleteam,protect",
        "noctowl @wide_lens | tintedlens | modest | 252/0/0/252/4/0 | hypnosis,airslash,psybeam,protect",
        "gligar @focus_sash | hypercutter | jolly | 4/252/0/0/0/252 | bulldoze,acrobatics,knockoff,protect",
        "corvisquire @rocky_helmet | unnerve | impish | 252/0/252/0/4/0 | pluck,taunt,scaryface,protect",
        "rufflet @sharp_beak | hustle | jolly | 4/252/0/0/0/252 | aerialace,crushclaw,rockslide,protect",
    ],
    # Raffaello (Bugsy) 30: Prankster Tailwind Volbeat, Rage Powder + Compound Eyes Sleep Powder. Mega Beedrill.
    "johto_raffaello": [
        "beedrill @beedrillite | swarm | jolly | 4/252/0/0/0/252 | poisonjab,xscissor,drillrun,protect",
        "volbeat @mental_herb | prankster | bold | 252/0/252/0/4/0 | tailwind,encore,thunderwave,uturn",
        "butterfree @focus_sash | compoundeyes | timid | 252/0/4/0/0/252 | ragepowder,sleeppowder,bugbuzz,protect",
        "scyther @eviolite | technician | jolly | 4/252/0/0/0/252 | bugbite,aerialace,feint,protect",
        "heracross @flame_orb | guts | adamant | 4/252/0/0/0/252 | megahorn,closecombat,rockslide,protect",
        "galvantula @life_orb | compoundeyes | timid | 4/0/0/252/0/252 | electroweb,bugbuzz,thunder,protect",
    ],
    # Chiara (Whitney) 35: double Fake Out, Friend Guard + Follow Me Clefairy, Intimidate Tauros. Mega Lopunny (Scrappy).
    "johto_chiara": [
        "lopunny @lopunnite | limber | jolly | 4/252/0/0/0/252 | fakeout,facade,highjumpkick,protect",
        "miltank @leftovers | thickfat | impish | 252/4/252/0/0/0 | bodyslam,helpinghand,milkdrink,protect | g:F",
        "clefairy @eviolite | friendguard | bold | 252/0/252/0/4/0 | followme,helpinghand,moonblast,protect",
        "ambipom @silk_scarf | technician | jolly | 4/252/0/0/0/252 | fakeout,doublehit,uturn,protect",
        "ursaring @flame_orb | guts | adamant | 252/252/0/0/4/0 | facade,closecombat,crunch,protect",
        "tauros @sitrus_berry | intimidate | jolly | 4/252/0/0/0/252 | doubleedge,rockslide,closecombat,protect | g:M",
    ],
    # Angelo (Morty) 45: Trick Room ghosts, Prankster Will-O-Wisp, No Guard Dynamic Punch. Ghostium Z Gengar.
    "johto_angelo": [
        "dusknoir @sitrus_berry | frisk | relaxed | 252/4/252/0/0/0 | trickroom,poltergeist,icepunch,protect | iv:spe0",
        "sableye @mental_herb | prankster | careful | 252/0/4/0/252/0 | fakeout,willowisp,foulplay,protect",
        "gengar @ghostium_z | cursedbody | timid | 4/0/0/252/0/252 | shadowball,sludgebomb,perishsong,protect",
        "golurk @life_orb | noguard | brave | 252/252/0/0/4/0 | dynamicpunch,poltergeist,highhorsepower,protect | iv:spe0",
        "mismagius @focus_sash | levitate | timid | 4/0/0/252/0/252 | shadowball,mysticalfire,thunderbolt,protect",
        "chandelure @wise_glasses | flashfire | quiet | 252/0/0/252/4/0 | heatwave,shadowball,trickroom,protect | iv:atk0spe0",
    ],
    # Furio (Chuck) 50: Coaching + Wide Guard Hitmontop, Spore Breloom, Iron Fist Conkeldurr. Mega Hawlucha,
    # Tera Ghost Hariyama (Fake Out and Fighting moves fail on it).
    "johto_furio": [
        "hitmontop @rocky_helmet | intimidate | careful | 252/4/0/0/252/0 | fakeout,closecombat,wideguard,coaching",
        "hawlucha @hawluchanite | unburden | jolly | 4/252/0/0/0/252 | closecombat,bravebird,swordsdance,protect",
        "hariyama @flame_orb | guts | adamant | 252/252/0/0/4/0 | closecombat,knockoff,headlongrush,protect | tera:ghost",
        "conkeldurr @assault_vest | ironfist | adamant | 252/252/0/0/4/0 | drainpunch,machpunch,icepunch,knockoff",
        "poliwrath @sitrus_berry | waterabsorb | adamant | 252/252/4/0/0/0 | closecombat,liquidation,icywind,protect",
        "breloom @focus_sash | technician | jolly | 4/252/0/0/0/252 | spore,machpunch,bulletseed,rocktomb",
    ],
    # Jasmine 60: Trick Room steel wall; Earthquake from Mega Steelix with a Levitate partner. Tera Water Metagross.
    "johto_jasmine": [
        "bronzong @mental_herb | levitate | relaxed | 252/4/252/0/0/0 | trickroom,gyroball,hypnosis,protect | iv:spe0",
        "steelix @steelixite | sturdy | brave | 252/252/4/0/0/0 | ironhead,earthquake,rockslide,protect | iv:spe0",
        "metagross @weakness_policy | clearbody | brave | 252/252/0/0/4/0 | meteormash,zenheadbutt,bulletpunch,protect | iv:spe0 | tera:water",
        "magnezone @shuca_berry | analytic | quiet | 252/0/0/252/4/0 | electroweb,flashcannon,thunderbolt,protect | iv:atk0spe0",
        "corviknight @rocky_helmet | mirrorarmor | impish | 252/4/252/0/0/0 | tailwind,bravebird,ironhead,protect",
        "copperajah @life_orb | sheerforce | brave | 252/252/0/0/4/0 | ironhead,highhorsepower,rockslide,protect | iv:spe0",
    ],
    # Alfredo (Pryce) 65: Snow Warning + Aurora Veil, 100% Blizzard, Fake Out Weavile. Mega Glalie (Refrigerate),
    # Icium Z Mamoswine (Subzero Slammer), Tera Water Lapras.
    "johto_alfredo": [
        "ninetales/alolan @light_clay | snowwarning | timid | 4/0/0/252/0/252 | auroraveil,blizzard,freezedry,protect",
        "glalie @glalitite | innerfocus | jolly | 4/252/0/0/0/252 | doubleedge,iceshard,crunch,protect",
        "mamoswine @icium_z | thickfat | adamant | 4/252/0/0/0/252 | iciclecrash,highhorsepower,iceshard,protect",
        "weavile @focus_sash | pressure | jolly | 4/252/0/0/0/252 | fakeout,tripleaxel,knockoff,iceshard",
        "cetitan @sitrus_berry | slushrush | adamant | 4/252/0/0/0/252 | iciclecrash,liquidation,bellydrum,protect",
        "lapras @leftovers | waterabsorb | modest | 252/0/0/252/4/0 | freezedry,icywind,helpinghand,protect | tera:water",
    ],
    # Sandra (Clair) 70: Tailwind dragons. Mega Salamence (Aerilate), Tera Normal Dragonite (Extreme Speed),
    # Dragonium Z Garchomp (Devastating Drake); Earthquake with three Flying/Levitate partners.
    "johto_sandra": [
        "noivern @focus_sash | infiltrator | timid | 4/0/0/252/0/252 | tailwind,dracometeor,hurricane,protect",
        "salamence @salamencite | intimidate | naive | 4/252/0/0/0/252 | doubleedge,dragonclaw,earthquake,protect",
        "dragonite @lum_berry | multiscale | adamant | 252/252/0/0/4/0 | extremespeed,dragonclaw,firepunch,protect | tera:normal",
        "garchomp @dragonium_z | roughskin | jolly | 4/252/0/0/0/252 | dragonclaw,earthquake,rockslide,protect",
        "kingdra @wise_glasses | sniper | modest | 4/0/0/252/0/252 | muddywater,dracometeor,icywind,protect",
        "hydreigon @life_orb | levitate | timid | 4/0/0/252/0/252 | darkpulse,dragonpulse,heatwave,protect",
    ],
    # ---------------------------------------------------------------- HOENN
    # Petra (Roxanne) 21: Hoenn fossils and Sturdy rocks; Storm Drain Lileep pulls Water moves, Carbink screens.
    "hoenn_petra": [
        "nosepass @eviolite | sturdy | relaxed | 252/0/252/0/4/0 | wideguard,thunderwave,rockslide,protect",
        "lileep @sitrus_berry | stormdrain | calm | 252/0/4/0/252/0 | ancientpower,gigadrain,confuseray,protect",
        "anorith @focus_sash | battlearmor | jolly | 4/252/0/0/0/252 | rockblast,bugbite,rocktomb,protect",
        "dwebble @white_herb | sturdy | jolly | 4/252/0/0/0/252 | shellsmash,rockslide,bugbite,protect",
        "roggenrola @hard_stone | sturdy | adamant | 252/252/0/0/4/0 | rockslide,headbutt,sandattack,protect",
        "carbink @light_clay | clearbody | bold | 252/0/252/0/4/0 | reflect,lightscreen,powergem,protect",
    ],
    # Rudi (Brawly) 30: Fake Out pressure, No Guard Dynamic Punch, Guts. Mega Heracross (Skill Link).
    "hoenn_rudi": [
        "heracross @heracronite | guts | jolly | 4/252/0/0/0/252 | pinmissile,rockblast,closecombat,protect",
        "hitmontop @rocky_helmet | intimidate | careful | 252/4/0/0/252/0 | fakeout,wideguard,closecombat,helpinghand",
        "hariyama @sitrus_berry | thickfat | adamant | 252/252/0/0/4/0 | closecombat,knockoff,bulletpunch,protect",
        "gurdurr @eviolite | guts | adamant | 252/252/0/0/4/0 | machpunch,drainpunch,knockoff,protect",
        "machoke @muscle_band | noguard | adamant | 252/252/0/0/4/0 | dynamicpunch,rockslide,bulletpunch,protect",
        "croagunk @focus_sash | dryskin | jolly | 4/252/0/0/0/252 | fakeout,poisonjab,drainpunch,suckerpunch",
    ],
    # Walter (Wattson) 36: Intimidate Mega Manectric, Electric Surge, Air Balloon, Electrode speed control.
    "hoenn_walter": [
        "manectric @manectite | lightningrod | timid | 4/0/0/252/0/252 | thunderbolt,snarl,overheat,protect",
        "ampharos @sitrus_berry | static | modest | 252/0/0/252/4/0 | electroweb,dazzlinggleam,thunderwave,protect",
        "pincurchin @electric_seed | electricsurge | modest | 252/0/4/252/0/0 | risingvoltage,suckerpunch,electroweb,protect",
        "rotom/heat-appliance @life_orb | levitate | modest | 4/0/0/252/0/252 | overheat,voltswitch,willowisp,protect",
        "electrode @focus_sash | aftermath | timid | 4/0/0/252/0/252 | electroweb,taunt,foulplay,explosion",
        "zebstrika @air_balloon | motordrive | jolly | 4/252/0/0/0/252 | wildcharge,flamecharge,voltswitch,protect",
    ],
    # Fiammetta (Flannery) 42: Drought + Trick Room Eruption, Fake Out Salazzle, Chlorophyll Scovillain. Mega Camerupt.
    "hoenn_fiammetta": [
        "torkoal @heat_rock | drought | quiet | 252/0/4/252/0/0 | eruption,bodypress,willowisp,protect | iv:spe0",
        "camerupt @cameruptite | solidrock | quiet | 252/0/4/252/0/0 | eruption,earthpower,heatwave,protect | iv:atk0spe0",
        "houndoom @focus_sash | flashfire | timid | 4/0/0/252/0/252 | darkpulse,heatwave,nastyplot,snarl",
        "talonflame @sharp_beak | galewings | jolly | 4/252/0/0/0/252 | bravebird,flareblitz,tailwind,protect",
        "salazzle @black_sludge | corrosion | timid | 4/0/0/252/0/252 | fakeout,fireblast,sludgebomb,protect | g:F",
        "scovillain @life_orb | chlorophyll | modest | 4/0/0/252/0/252 | energyball,flamethrower,leechseed,protect",
    ],
    # Norman 50: Mega Kangaskhan (Parental Bond) + Fake Out; Spinda Skill Swap fixes Slaking's Truant;
    # Porygon2 Trick Room for Guts Ursaluna. Tera Ghost Slaking.
    "hoenn_norman": [
        "kangaskhan @kangaskhanite | scrappy | jolly | 4/252/0/0/0/252 | fakeout,doubleedge,lowkick,suckerpunch | g:F",
        "slaking @choice_band | truant | adamant | 4/252/0/0/0/252 | doubleedge,highhorsepower,knockoff,gigaimpact | tera:ghost",
        "spinda @sitrus_berry | owntempo | jolly | 252/0/4/0/0/252 | skillswap,fakeout,helpinghand,protect",
        "blissey @leftovers | naturalcure | bold | 4/0/252/0/252/0 | helpinghand,softboiled,seismictoss,protect | g:F",
        "porygon2 @eviolite | download | relaxed | 252/0/252/4/0/0 | trickroom,triattack,icebeam,recover | iv:spe0",
        "ursaluna @flame_orb | guts | brave | 252/252/0/0/4/0 | facade,headlongrush,crunch,protect | iv:spe0",
    ],
    # Alice (Winona) 56: Drizzle Hurricane, double Tailwind, Follow Me Togekiss, Mega Altaria (Pixilate Hyper Voice).
    # Tera Steel Togekiss.
    "hoenn_alice": [
        "pelipper @damp_rock | drizzle | modest | 252/0/0/252/4/0 | hurricane,weatherball,tailwind,protect",
        "altaria @altarianite | naturalcure | modest | 252/0/0/252/4/0 | hypervoice,dragonpulse,roost,protect",
        "talonflame @sharp_beak | galewings | jolly | 4/252/0/0/0/252 | bravebird,flareblitz,tailwind,protect",
        "corviknight @leftovers | mirrorarmor | impish | 252/4/252/0/0/0 | bravebird,ironhead,bulkup,protect",
        "togekiss @sitrus_berry | serenegrace | bold | 252/0/252/0/4/0 | followme,airslash,dazzlinggleam,protect | tera:steel",
        "swanna @wise_glasses | hydration | modest | 4/0/0/252/0/252 | hurricane,scald,icebeam,protect",
    ],
    # Tell (Tate & Liza) 62: twin Trick Room (Solrock/Lunatone), Ally Switch Claydol, Mega Gardevoir (Pixilate Hyper Voice),
    # Psychium Z Gallade (Shattered Psyche), Tera Fairy Gothitelle.
    "hoenn_tell": [
        "solrock @mental_herb | levitate | relaxed | 252/4/252/0/0/0 | trickroom,willowisp,rockslide,helpinghand | iv:spe0",
        "lunatone @sitrus_berry | levitate | quiet | 252/0/4/252/0/0 | trickroom,moonblast,psyshock,protect | iv:atk0spe0",
        "gardevoir @gardevoirite | trace | quiet | 252/0/0/252/4/0 | hypervoice,psyshock,mysticalfire,protect | iv:atk0spe0",
        "gallade @psychium_z | sharpness | brave | 252/252/0/0/4/0 | sacredsword,psychocut,leafblade,protect | iv:spe0 | g:M",
        "claydol @leftovers | levitate | relaxed | 252/0/252/4/0/0 | allyswitch,earthpower,icebeam,protect | iv:spe0",
        "gothitelle @life_orb | competitive | quiet | 252/0/4/252/0/0 | psychic,thunderbolt,trickroom,protect | iv:atk0spe0 | tera:fairy",
    ],
    # Adriano (Wallace) 70: Drizzle + Swift Swim finale. Mega Swampert (Swift Swim), Waterium Z Kingdra (Hydro Vortex),
    # Tera Dragon Milotic (Competitive vs Intimidate).
    "hoenn_adriano": [
        "politoed @damp_rock | drizzle | calm | 252/0/4/0/252/0 | scald,icywind,helpinghand,protect",
        "swampert @swampertite | torrent | adamant | 4/252/0/0/0/252 | liquidation,highhorsepower,icepunch,protect",
        "ludicolo @life_orb | swiftswim | modest | 4/0/0/252/0/252 | fakeout,hydropump,gigadrain,icebeam",
        "kingdra @waterium_z | swiftswim | modest | 4/0/0/252/0/252 | hydropump,dracometeor,icebeam,protect",
        "milotic @leftovers | competitive | bold | 252/0/252/0/4/0 | scald,icebeam,recover,protect | tera:dragon",
        "gyarados @sitrus_berry | intimidate | jolly | 252/4/0/0/0/252 | waterfall,thunderwave,taunt,protect",
    ],
    # ---------------------------------------------------------------- SINNOH
    # Pedro (Roark) 30: Sand Stream + Sand Force Rock Slide, Wide Guard Bastiodon. Tera Rock Rampardos (Sheer Force).
    "sinnoh_pedro": [
        "hippowdon @sitrus_berry | sandstream | impish | 252/4/252/0/0/0 | rockslide,slackoff,yawn,protect",
        "rampardos @life_orb | sheerforce | adamant | 4/252/0/0/0/252 | rockslide,zenheadbutt,firepunch,protect | tera:rock",
        "bastiodon @rocky_helmet | sturdy | relaxed | 252/0/252/0/4/0 | wideguard,ironhead,metalburst,protect",
        "probopass @leftovers | sandforce | modest | 252/0/0/252/4/0 | powergem,earthpower,thunderwave,protect",
        "relicanth @focus_sash | rockhead | adamant | 252/252/0/0/4/0 | headsmash,waterfall,yawn,protect",
        "rhydon @eviolite | lightningrod | adamant | 252/252/0/0/4/0 | rockslide,highhorsepower,megahorn,protect",
    ],
    # Gardenia 36: Grassy Surge (halves Earthquake on the ally), Fake Out Rillaboom, Prankster Tailwind Whimsicott,
    # Rage Powder + Spore. Tera Fire Torterra (no more 4x Ice weakness).
    "sinnoh_gardenia": [
        "rillaboom @miracle_seed | grassysurge | adamant | 252/252/0/0/4/0 | fakeout,grassyglide,woodhammer,uturn",
        "whimsicott @mental_herb | prankster | timid | 252/0/4/0/0/252 | tailwind,encore,moonblast,protect",
        "amoonguss @rocky_helmet | regenerator | relaxed | 252/0/172/0/84/0 | ragepowder,spore,pollenpuff,protect",
        "breloom @focus_sash | technician | jolly | 4/252/0/0/0/252 | spore,machpunch,bulletseed,rocktomb",
        "torterra @sitrus_berry | shellarmor | adamant | 252/252/0/0/4/0 | woodhammer,earthquake,rockslide,protect | tera:fire",
        "roserade @life_orb | technician | timid | 4/0/0/252/0/252 | energyball,sludgebomb,sleeppowder,protect",
    ],
    # Marzia (Maylene) 43: Fake Out + Justified/Defiant fighters, Vacuum Wave priority. Mega Lucario (Adaptability).
    "sinnoh_marzia": [
        "lucario @lucarionite | innerfocus | timid | 4/0/0/252/0/252 | aurasphere,flashcannon,vacuumwave,protect",
        "hitmontop @rocky_helmet | intimidate | careful | 252/4/0/0/252/0 | fakeout,closecombat,wideguard,helpinghand",
        "medicham @focus_sash | purepower | jolly | 4/252/0/0/0/252 | highjumpkick,zenheadbutt,bulletpunch,protect",
        "infernape @life_orb | ironfist | jolly | 4/252/0/0/0/252 | fakeout,closecombat,machpunch,uturn",
        "annihilape @sitrus_berry | defiant | adamant | 252/252/0/0/4/0 | ragefist,drainpunch,bulkup,protect",
        "pangoro @black_glasses | ironfist | adamant | 252/252/0/0/4/0 | drainpunch,knockoff,partingshot,protect",
    ],
    # Omar (Crasher Wake) 49: Drizzle + Swift Swim, Water Absorb Quagsire under Muddy Water. Mega Gyarados (Mold Breaker),
    # Tera Grass Politoed.
    "sinnoh_omar": [
        "politoed @damp_rock | drizzle | bold | 252/0/252/0/4/0 | helpinghand,icywind,scald,protect | tera:grass",
        "gyarados @gyaradosite | intimidate | adamant | 4/252/0/0/0/252 | waterfall,crunch,dragondance,protect",
        "kingdra @scope_lens | swiftswim | modest | 4/0/0/252/0/252 | muddywater,dracometeor,icebeam,protect",
        "floatzel @life_orb | swiftswim | adamant | 4/252/0/0/0/252 | wavecrash,aquajet,icespinner,protect",
        "barraskewda @mystic_water | swiftswim | adamant | 4/252/0/0/0/252 | liquidation,closecombat,aquajet,protect",
        "quagsire @leftovers | waterabsorb | impish | 252/4/252/0/0/0 | highhorsepower,yawn,recover,protect",
    ],
    # Fannie (Fantina) 55: double Trick Room, Prankster Mega Banette Will-O-Wisp, Unburden Drifblim (Air Balloon),
    # Icy Wind Froslass. Tera Fairy Mismagius.
    "sinnoh_fannie": [
        "dusknoir @sitrus_berry | frisk | relaxed | 252/4/252/0/0/0 | trickroom,poltergeist,willowisp,protect | iv:spe0",
        "banette @banettite | frisk | brave | 252/252/0/0/4/0 | poltergeist,knockoff,willowisp,protect | iv:spe0",
        "trevenant @leftovers | harvest | brave | 252/252/0/0/4/0 | trickroom,woodhammer,poltergeist,protect | iv:spe0",
        "mismagius @spell_tag | levitate | modest | 4/0/0/252/0/252 | shadowball,dazzlinggleam,mysticalfire,protect | tera:fairy",
        "froslass @focus_sash | cursedbody | timid | 4/0/0/252/0/252 | icywind,shadowball,willowisp,protect | g:F",
        "drifblim @air_balloon | unburden | timid | 252/0/4/0/0/252 | tailwind,willowisp,shadowball,strengthsap",
    ],
    # Ferruccio (Byron) 60: Trick Room iron wall, Wide Guard Bastiodon, Mega Aggron (Filter). Tera Ghost Bastiodon.
    "sinnoh_ferruccio": [
        "bronzong @mental_herb | heatproof | sassy | 252/4/0/0/252/0 | trickroom,gyroball,allyswitch,protect | iv:spe0",
        "aggron @aggronite | sturdy | brave | 252/252/4/0/0/0 | heavyslam,rockslide,bodypress,protect | iv:spe0",
        "bastiodon @rocky_helmet | sturdy | relaxed | 252/0/252/0/4/0 | wideguard,ironhead,metalburst,protect | iv:spe0 | tera:ghost",
        "steelix @sitrus_berry | sturdy | brave | 252/252/4/0/0/0 | heavyslam,highhorsepower,rockslide,protect | iv:spe0",
        "empoleon @shuca_berry | competitive | quiet | 252/0/0/252/4/0 | hydropump,flashcannon,icywind,protect | iv:atk0spe0",
        "magnezone @wise_glasses | analytic | quiet | 252/0/0/252/4/0 | electroweb,flashcannon,thunderbolt,protect | iv:atk0spe0",
    ],
    # Bianca (Candice) 67: Mega Abomasnow (Snow Warning), Aurora Veil Froslass, Fake Out Weavile. Icium Z Baxcalibur,
    # Tera Fairy Glaceon.
    "sinnoh_bianca": [
        "abomasnow @abomasite | snowwarning | quiet | 252/0/4/252/0/0 | blizzard,gigadrain,iceshard,protect",
        "froslass @light_clay | cursedbody | timid | 252/0/4/0/0/252 | auroraveil,icywind,willowisp,protect | g:F",
        "weavile @focus_sash | pressure | jolly | 4/252/0/0/0/252 | fakeout,tripleaxel,knockoff,iceshard",
        "mamoswine @life_orb | thickfat | adamant | 4/252/0/0/0/252 | highhorsepower,iciclecrash,iceshard,protect",
        "glaceon @wise_glasses | icebody | modest | 252/0/0/252/4/0 | blizzard,freezedry,shadowball,protect | tera:fairy",
        "baxcalibur @icium_z | thermalexchange | adamant | 4/252/0/0/0/252 | glaiverush,iciclecrash,iceshard,protect",
    ],
    # Corrado (Volkner) 75: Drizzle Thunder (never misses in rain) + Tailwind, Fake Out Mega Raichu Y, Motor Drive /
    # Volt Absorb partners for Discharge-free spread. Electrium Z Jolteon (Gigavolt Havoc), Tera Flying Electivire.
    "sinnoh_corrado": [
        "pelipper @damp_rock | drizzle | modest | 252/0/0/252/4/0 | hurricane,weatherball,tailwind,protect",
        "raichu @raichunite_y | lightningrod | timid | 4/0/0/252/0/252 | fakeout,thunder,grassknot,protect",
        "jolteon @electrium_z | voltabsorb | timid | 4/0/0/252/0/252 | thunder,shadowball,voltswitch,protect",
        "electivire @expert_belt | motordrive | adamant | 4/252/0/0/0/252 | wildcharge,icepunch,crosschop,protect | tera:flying",
        "luxray @sitrus_berry | intimidate | adamant | 252/252/0/0/4/0 | wildcharge,crunch,icefang,protect",
        "lanturn @leftovers | voltabsorb | modest | 252/0/0/252/4/0 | thunder,scald,icebeam,protect",
    ],
}

AI = {"type": "rct", "data": {"moveBias": 1.2, "switchBias": 0.35, "statMoveBias": 0.9, "itemBias": 1.0,
                              "maxSelectMargin": 0.05}}
STATS = ("hp", "atk", "def", "spa", "spd", "spe")


def parse(line):
    parts = [p.strip() for p in line.split("|")]
    head, ability, nature, evs, moves = parts[:5]
    extra = {}
    for p in parts[5:]:
        k, v = p.split(":", 1)
        extra[k.strip()] = v.strip()
    sp_item = head.split("@")
    sp = sp_item[0].strip()
    item = sp_item[1].strip() if len(sp_item) > 1 else ""
    aspect = None
    if "/" in sp:
        sp, aspect = sp.split("/", 1)
    ev = [int(x) for x in evs.split("/")]
    iv = {s: 31 for s in STATS}
    ivk = extra.get("iv", "")
    if "atk0" in ivk:
        iv["atk"] = 0
    if "spe0" in ivk:
        iv["spe"] = 0
    return {"species": sp, "aspect": aspect, "item": item, "ability": ability, "nature": nature,
            "evs": dict(zip(STATS, ev)), "ivs": iv, "moves": [m.strip() for m in moves.split(",") if m.strip()],
            "tera": extra.get("tera"), "gender": extra.get("g")}


def item_id(item):
    if not item:
        return None
    if ":" in item:
        return item
    if item in MEGA_STONES or item in Z_CRYSTALS:
        return "mega_showdown:" + item
    return item  # bare = cobblemon (rctapi's default namespace)


def load_species(jar):
    """name -> species json (from data/cobblemon/species/**.json in the Cobblemon jar)."""
    out = {}
    with zipfile.ZipFile(jar) as z:
        for n in z.namelist():
            if n.startswith("data/cobblemon/species/") and n.endswith(".json"):
                d = json.loads(z.read(n).decode("utf-8"))
                out[n.rsplit("/", 1)[1][:-5]] = d
    return out


def legal(species, s, warnings, tid):
    d = species.get(s["species"])
    if d is None:
        raise SystemExit("%s: unknown species %s" % (tid, s["species"]))
    abil, moves = d.get("abilities", []), d.get("moves", [])
    if s["aspect"]:
        forms = [f for f in d.get("forms", []) if s["aspect"] in (f.get("aspects") or [])]
        if not forms:
            raise SystemExit("%s: %s has no form with aspect %s" % (tid, s["species"], s["aspect"]))
        abil = forms[0].get("abilities") or abil
        moves = forms[0].get("moves") or moves
    names = {a.split(":", 1)[-1] for a in abil}
    if s["ability"] not in names:
        raise SystemExit("%s: %s cannot have %s (%s)" % (tid, s["species"], s["ability"], sorted(names)))
    learn = {m.split(":", 1)[-1] for m in moves}
    for m in s["moves"]:
        if m not in learn and m != "terablast":
            warnings.append("%s: %s does not learn %s" % (tid, s["species"], m))
    return d


def gender(d, s, i):
    if s["gender"]:
        return {"M": "MALE", "F": "FEMALE"}[s["gender"]]
    ratio = d.get("maleRatio", 0.5) if d else 0.5
    if ratio < 0:
        return "GENDERLESS"
    if ratio == 0:
        return "FEMALE"
    if ratio == 1:
        return "MALE"
    return "MALE" if i % 2 == 0 else "FEMALE"


def check_team(tid, sets):
    region, order, name, typ, cap, uses, badge = LEADERS[tid]
    assert len(sets) == 6, tid
    megas = [s for s in sets if s["item"] in MEGA_STONES]
    zs = [s for s in sets if s["item"] in Z_CRYSTALS]
    teras = [s for s in sets if s["tera"]]
    items = [s["item"] for s in sets if s["item"]]
    assert len(items) == len(set(items)), "%s: duplicate items %s" % (tid, items)
    for s in sets:
        assert 1 <= len(s["moves"]) <= 4, (tid, s["species"])
        assert len(set(s["moves"])) == len(s["moves"]), (tid, s["species"], "duplicate move")
        assert s["nature"] in NATURES, (tid, s["nature"])
        ev = s["evs"]
        assert all(0 <= v <= 252 for v in ev.values()) and 500 <= sum(ev.values()) <= 510, (tid, s["species"], ev)
        if s["tera"]:
            assert s["tera"] in TERA, (tid, s["tera"])
        if "terablast" in s["moves"]:
            assert s["tera"], (tid, s["species"], "Tera Blast without a tera type")
    nm, nz, nt = len(megas), len(zs), len(teras)
    if cap <= 25:
        assert nm == nz == nt == 0, (tid, "no gimmicks at cap <= 25")
    elif cap <= 45:
        assert nm + nz + nt == 1, (tid, "exactly one gimmick at cap 26-45", nm, nz, nt)
    elif cap <= 60:
        assert nm == 1 and nt == 1 and nz == 0, (tid, "mega + tera at cap 46-60", nm, nz, nt)
    else:
        assert nm == 1 and nt == 1 and nz == 1, (tid, "mega + tera + Z at cap >= 61", nm, nz, nt)
        assert megas[0] is not zs[0]


# 2.2.0: "identity" of the original COBBLEVERSE-RCT-DP teams (only the 8 Sinnoh gym leaders set one)
IDENTITY = {"sinnoh_" + n.lower(): "Gym Leader " + n for n in
            ("Bianca", "Corrado", "Fannie", "Ferruccio", "Gardenia", "Marzia", "Omar", "Pedro")}


def main():
    species = None
    if len(sys.argv) > 1:
        species = load_species(sys.argv[1])
        print("validating against", len(species), "species")
    assert sorted(TEAMS) == sorted(LEADERS), set(TEAMS) ^ set(LEADERS)
    OUT.mkdir(parents=True, exist_ok=True)
    warnings = []
    for tid in LEADERS:
        region, order, name, typ, cap, uses, badge = LEADERS[tid]
        sets = [parse(l) for l in TEAMS[tid]]
        check_team(tid, sets)
        team = []
        for i, s in enumerate(sets):
            d = legal(species, s, warnings, tid) if species else None
            mon = {"species": s["species"], "gender": gender(d, s, i), "level": cap, "nature": s["nature"],
                   "ability": s["ability"], "moveset": s["moves"], "ivs": s["ivs"], "evs": s["evs"], "shiny": False}
            it = item_id(s["item"])
            if it:
                mon["heldItem"] = [it]
            if s["aspect"]:
                mon["aspects"] = [s["aspect"]]
            if s["tera"]:
                mon["gimmicks"] = {"tera": s["tera"]}
            team.append(mon)
        obj = {"name": {"literal": name}}
        # 2.2.0: keep the original RCT identity (only the Sinnoh leaders set one), so the hard team stays a drop-in
        # replacement for RCT's identity-based spawn bookkeeping
        if tid in IDENTITY:
            obj["identity"] = IDENTITY[tid]
        obj.update({"ai": AI, "battleRules": {"maxItemUses": uses + 1},
               "bag": [{"item": "cobblemon:full_restore", "quantity": uses + 1}], "team": team,
               "battleFormat": "GEN_9_DOUBLES"})
        (OUT / (tid + ".json")).write_text(json.dumps(obj, indent=2) + "\n", encoding="utf-8", newline="\n")
    for w in warnings:
        print("WARN", w)
    print("wrote", len(LEADERS), "teams to", OUT, "(%d learnset warnings)" % len(warnings))


if __name__ == "__main__":
    main()
