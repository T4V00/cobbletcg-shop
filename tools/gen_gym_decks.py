#!/usr/bin/env python3
"""
1.9.0 (Phase 5b): the 25 TCG Gym leader decks -> data/tcgshop/ptcg_decks/<format>/gym_<type>_a|_b.json (+ index.json).

The lists are public tournament results (research_2_0/pro_gyms.md); only the decklists are used here, never the players'
names (the mod shows the parody leader names from world/gym/GymLeaders.java). Every file is a forced-only pool deck:
weight 0 (never picked at random by pickDeck, reachable by id through poolDeck), tier 1 (the strongest tier).

Resolution (same rules as engine/meta_decks.js, done by the bundled engine through node):
  1. the exact set + number (names compared without accents / punctuation)
  2. the same name in the same set (Limitless letter codes for basic Energy: "BRS L" -> that set's Lightning Energy)
  3. a printing of the same name that is legal in the deck's format (reprint)
Anything else is MISSING and the script exits with code 1 without writing. Each deck must then load through the
engine's loadDeckPool, read back the same cards (round trip) and pass validateDeck(deck, format).

Note: engine/meta_decks.js rewrites ptcg_decks/index.json from its own lists; run this script again after it (it only
appends the gym ids, adding the "unlimited" array when missing).

Usage:  python -I -X utf8 tools/gen_gym_decks.py [--check]     (needs node on the PATH; --check = verify only)
"""
import json
import os
import subprocess
import sys
import tempfile
from pathlib import Path

PROJECT = Path(__file__).resolve().parent.parent
DECKS = PROJECT / "common" / "src" / "main" / "resources" / "data" / "tcgshop" / "ptcg_decks"

# (id, format, script, display name, source, list text "count name SET num" per line)
GYM_DECKS = [
    ("gym_dark_a", "unlimited", "generic", "Darkrai-EX / Sableye (Worlds 2013)", "limitlesstcg.com/decks/list/3946", """
4 Darkrai-EX DEX 63
3 Sableye DEX 62
2 Keldeo-EX BCR 49
1 Mr. Mime PLF 47
4 Professor Juniper DEX 98
4 N DEX 96
4 Dark Patch DEX 93
4 Pokemon Catcher EPO 95
4 Hypnotoxic Laser PLS 123
3 Random Receiver DEX 99
3 Ultra Ball DEX 102
3 Energy Switch BLW 94
2 Bicycle PLS 117
2 Enhanced Hammer DEX 94
1 Energy Search BCR 128
1 Tool Scrapper DRX 116
1 Computer Search BCR 137
2 Dark Claw DEX 92
2 Virbank City Gym PLS 126
10 Darkness Energy BLW 111
"""),
    # 2008 list: the source has names only; prints mapped by hand (pro_gyms.md "Hand mapping for 1B")
    ("gym_dark_b", "unlimited", "generic", "Gardevoir / Gallade (Worlds 2008)", "ptcgarchive.com (2008 World Championships)", """
4 Ralts SW 102
2 Kirlia SW 53
3 Gardevoir SW 7
1 Gardevoir LV.X SW 131
2 Gallade SW 6
2 Baltoy GE 60
2 Claydol GE 15
1 Duskull SW 86
1 Dusknoir DP 2
1 Chatot MD 55
1 Jolteon Star PK 101
1 Jirachi ex CG 94
4 Celio's Network RG 88
4 Roseanne's Research SW 125
2 Steven's Advice PK 83
2 Team Galactic's Wager MT 115
2 Bebe's Search MT 109
4 Rare Candy GE 102
2 Warp Point DP 116
2 Windstorm CG 85
2 Lake Boundary MT 112
4 Call Energy MD 92
4 Double Rainbow Energy EM 87
3 Scramble Energy DX 95
3 Psychic Energy DP 127
1 Cyclone Energy PK 90
"""),
    ("gym_ice_a", "expanded", "generic", "Charizard ex / Pidgeot ex (EUIC 2024)", "limitlesstcg.com/decks/list/10609", """
4 Charmander OBF 26
1 Charmeleon PAF 8
3 Charizard ex OBF 125
2 Pidgey MEW 16
2 Pidgeot ex OBF 164
1 Radiant Charizard CRZ 20
1 Bidoof CRZ 111
1 Bibarel BRS 121
1 Rotom V LOR 58
1 Lumineon V BRS 40
1 Cleffa OBF 80
1 Manaphy BRS 41
1 Jirachi PAR 126
3 Arven OBF 186
3 Iono PAL 185
2 Boss's Orders PAL 172
2 Professor Turo's Scenario PAR 171
1 Roxanne ASR 150
1 Team Yell's Cheer BRS 149
4 Rare Candy SVI 191
4 Ultra Ball SVI 196
4 Buddy-Buddy Poffin TEF 144
2 Super Rod PAL 188
1 Nest Ball SVI 181
1 Counter Catcher PAR 160
1 Prime Catcher TEF 157
1 Lost Vacuum LOR 162
1 Forest Seal Stone SIT 156
1 Choice Belt PAL 176
1 Defiance Band SVI 169
1 Collapsed Stadium BRS 137
6 Fire Energy SVE 2
"""),
    ("gym_ice_b", "expanded", "generic", "Gardevoir ex (Worlds 2023, 2nd)", "limitlesstcg.com/decks/list/8176", """
3 Ralts ASR 60
1 Ralts SIT 67
3 Kirlia SIT 68
1 Kirlia CRE 60
2 Gardevoir ex SVI 86
2 Gardevoir CRE 61
1 Zacian V CEL 16
1 Cresselia LOR 74
1 Mew CEL 11
1 Radiant Greninja ASR 46
1 Manaphy BRS 41
1 Lumineon V BRS 40
3 Iono PAL 185
2 Professor's Research SVI 189
2 Boss's Orders PAL 172
4 Battle VIP Pass FST 225
4 Level Ball BST 129
3 Ultra Ball SVI 196
3 Rare Candy SVI 191
2 Fog Crystal CRE 140
2 Super Rod PAL 188
1 Lost Vacuum LOR 162
1 Pal Pad SVI 182
1 Forest Seal Stone SIT 156
1 Artazon PAL 171
1 Collapsed Stadium BRS 137
10 Psychic Energy SVE 5
2 Reversal Energy PAL 192
"""),
    ("gym_dragon_a", "standard", "dragapult", "Dragapult ex (Worlds 2026)", "limitlesstcg.com/decks/list/28752", """
4 Dreepy TWM 128
4 Drakloak TWM 129
3 Dragapult ex TWM 130
2 Munkidori TWM 95
2 Budew ASC 16
1 Dunsparce JTG 120
1 Dudunsparce TEF 129
1 Meowth ex POR 62
1 Fezandipiti ex ASC 142
4 Lillie's Determination MEG 119
3 Boss's Orders MEG 114
2 Crispin SCR 133
1 Rosa's Encouragement POR 84
4 Poke Pad POR 81
4 Crushing Hammer POR 71
4 Buddy-Buddy Poffin TEF 144
3 Night Stretcher ASC 196
3 Ultra Ball MEG 131
1 Unfair Stamp TWM 165
1 Special Red Card CRI 82
2 Risky Ruins MEG 127
3 Fire Energy MEE 10
3 Darkness Energy MEE 15
3 Psychic Energy MEE 13
"""),
    ("gym_dragon_b", "expanded", "basic_box", "Lost Zone Box (NAIC 2024)", "limitlesstcg.com/decks/list/11920", """
4 Comfey LOR 79
1 Sableye LOR 70
1 Cramorant LOR 50
1 Radiant Greninja ASR 46
1 Bloodmoon Ursaluna ex TWM 141
1 Iron Hands ex PAR 70
1 Iron Thorns ex TWM 77
1 Iron Bundle PAR 56
4 Colress's Experiment LOR 155
1 Roxanne ASR 150
1 Boss's Orders PAL 172
4 Mirage Gate LOR 163
4 Nest Ball SVI 181
4 Switch Cart ASR 154
4 Switch SVI 194
4 Super Rod PAL 188
3 Buddy-Buddy Poffin TEF 144
3 Lost Vacuum LOR 162
1 Prime Catcher TEF 157
1 Pokegear 3.0 SVI 186
1 Pal Pad SVI 182
1 Hisuian Heavy Ball ASR 146
1 Rescue Board TEF 159
4 PokeStop PGO 68
3 Water Energy SVE 3
3 Lightning Energy SVE 4
2 Psychic Energy SVE 5
"""),
    ("gym_psychic_a", "unlimited", "generic", "Gardevoir-GX (Worlds 2017)", "limitlesstcg.com/decks/list/128", """
4 Ralts BUS 91
3 Kirlia BUS 92
3 Gardevoir-GX BUS 93
1 Gallade BKT 84
2 Remoraid BKT 31
1 Octillery BKT 33
3 Tapu Lele-GX GRI 60
1 Diancie BUS 94
1 Alolan Vulpix GRI 21
4 Professor Sycamore BKP 107
3 N FCO 105
2 Guzma BUS 115
1 Brigette BKT 134
1 Hex Maniac AOR 75
1 Acerola BUS 112
4 VS Seeker PHF 109
4 Ultra Ball SUM 135
3 Rare Candy SUM 129
2 Field Blower GRI 125
1 Rescue Stretcher GRI 130
1 Super Rod BKT 149
2 Choice Band GRI 121
7 Fairy Energy SUM Y
4 Double Colorless Energy SUM 136
1 Wonder Energy PRC 144
"""),
    ("gym_psychic_b", "standard", "alakazam", "Alakazam / Dudunsparce (Worlds 2026, 2nd)", "limitlesstcg.com/decks/list/28753", """
4 Abra MEG 54
4 Kadabra MEG 55
3 Alakazam MEG 56
3 Dunsparce JTG 120
3 Dudunsparce TEF 129
2 Genesect SFA 40
1 Dedenne SSP 87
1 Fezandipiti ex ASC 142
1 Shaymin DRI 10
4 Dawn PFL 87
3 Hilda WHT 84
2 Boss's Orders MEG 114
1 Lana's Aid TWM 155
1 Eri TEF 146
4 Buddy-Buddy Poffin TEF 144
4 Poke Pad POR 81
3 Rare Candy MEG 125
2 Enhanced Hammer TWM 148
1 Sacred Ash DRI 168
2 Air Balloon ASC 181
1 Lucky Helmet TWM 158
4 Battle Cage PFL 85
4 Telepathic Psychic Energy POR 88
1 Psychic Energy MEE 13
1 Enriching Energy SSP 191
"""),
    ("gym_water_a", "expanded", "generic", "Arceus VSTAR / Flying Pikachu VMAX (NAIC 2022)", "limitlesstcg.com/decks/list/5326", """
4 Arceus V BRS 122
3 Arceus VSTAR BRS 123
3 Flying Pikachu V CEL 6
2 Flying Pikachu VMAX CEL 7
2 Bidoof BRS 120
2 Bibarel BRS 121
1 Crobat V DAA 104
1 Crobat VMAX SHF 45
1 Pumpkaboo EVS 76
4 Marnie SSH 169
2 Professor's Research JTG 155
2 Boss's Orders BRS 132
2 Cheren's Care BRS 134
1 Roxanne ASR 150
1 Raihan EVS 152
1 Phoebe BST 130
4 Quick Ball FST 237
4 Ultra Ball BRS 150
2 Evolution Incense SSH 163
1 Switch SSH 183
1 Pal Pad SSH 172
4 Path to the Peak CRE 148
4 Double Turbo Energy BRS 151
4 Lightning Energy BRS L
3 Darkness Energy BRS D
1 Capture Energy RCL 171
"""),
    ("gym_water_b", "unlimited", "basic_box", "Lost Zone Box (OCIC 2023)", "limitlesstcg.com/decks/list/6601", """
4 Comfey LOR 79
2 Sableye LOR 70
2 Cramorant LOR 50
1 Radiant Greninja ASR 46
1 Snorlax LOR 143
1 Zeraora VIV 61
1 Dragonite V SP 154
1 Drapion V LOR 118
1 Manaphy BRS 41
1 Oranguru SSH 148
4 Colress's Experiment LOR 155
1 Bird Keeper DAA 159
1 Boss's Orders BRS 132
4 Mirage Gate LOR 163
4 Battle VIP Pass FST 225
4 Scoop Up Net RCL 165
2 Escape Rope BST 125
2 Switch Cart ASR 154
2 Quick Ball FST 237
2 Ordinary Rod SSH 171
1 Energy Recycler BST 124
1 Hisuian Heavy Ball ASR 146
2 Choice Belt BRS 135
1 Air Balloon SSH 156
1 Sky Seal Stone CRZ 143
1 Training Court RCL 169
4 Water Energy BRS W
3 Psychic Energy BRS P
3 Capture Energy RCL 171
2 Lightning Energy BRS L
"""),
    ("gym_ghost_a", "standard", "dragapult", "Dragapult ex (Worlds 2026, 3rd)", "limitlesstcg.com/decks/list/28754", """
4 Dreepy TWM 128
4 Drakloak TWM 129
3 Dragapult ex TWM 130
2 Budew ASC 16
2 Munkidori TWM 95
1 Fezandipiti ex ASC 142
1 Meowth ex POR 62
1 Moltres PFL 14
4 Lillie's Determination MEG 119
3 Boss's Orders MEG 114
2 Crispin SCR 133
1 Judge POR 76
1 Rosa's Encouragement POR 84
4 Buddy-Buddy Poffin TEF 144
4 Poke Pad POR 81
4 Ultra Ball MEG 131
4 Crushing Hammer POR 71
3 Night Stretcher ASC 196
1 Unfair Stamp TWM 165
1 Special Red Card CRI 82
2 Risky Ruins MEG 127
3 Psychic Energy MEE 13
3 Fire Energy MEE 10
2 Darkness Energy MEE 15
"""),
    ("gym_ghost_b", "retro", "generic", "Gardevoir ex (Regional 2025)", "limitlesstcg.com/decks/list/17097", """
3 Ralts SVI 84
2 Kirlia SVI 85
2 Gardevoir ex SVI 86
3 Munkidori TWM 95
1 Lillie's Clefairy ex JTG 56
1 Fezandipiti ex SFA 38
1 Scream Tail PAR 86
1 Drifloon SVI 89
1 Budew PRE 4
1 Cleffa OBF 80
4 Professor's Research JTG 155
4 Iono PAL 185
1 Professor Turo's Scenario PAR 171
4 Nest Ball SVI 181
4 Ultra Ball SVI 196
4 Night Stretcher SFA 61
3 Earthen Vessel PAR 163
2 Counter Catcher PAR 160
2 Rare Candy SVI 191
1 Secret Box TWM 163
3 Bravery Charm PAL 173
2 Artazon PAL 171
7 Psychic Energy SVE 5
3 Darkness Energy SVE 7
"""),
    ("gym_normal_a", "unlimited", "generic", "M Audino-EX (Worlds 2016)", "limitlesstcg.com/decks/list/1290", """
4 Audino-EX FCO 84
3 M Audino-EX FCO 85
2 Shaymin-EX ROS 77
1 Hoopa-EX AOR 36
1 Magearna-EX STS 75
1 Cobalion STS 74
1 Absol ROS 40
4 Professor Sycamore BKP 107
2 N FCO 105
2 Lysandre AOR 78
2 AZ PHF 91
1 Hex Maniac AOR 75
1 Xerosic PHF 110
1 Pokemon Center Lady FLF 93
4 VS Seeker PHF 109
4 Ultra Ball FCO 113
4 Trainers' Mail ROS 92
1 Mega Turbo ROS 86
1 Escape Rope PRC 127
1 Super Rod BKT 149
1 Startling Megaphone FLF 97
4 Audino Spirit Link FCO 92
2 Float Stone BKT 137
2 Parallel City BKT 145
6 Metal Energy GEN 82
4 Double Colorless Energy FCO 114
"""),
    ("gym_normal_b", "unlimited", "generic", "Blacephalon-GX / Naganadel (Worlds 2019, 2nd)", "limitlesstcg.com/decks/list/2771", """
3 Blacephalon-GX LOT 52
3 Poipole FLI 55
1 Poipole LOT 107
3 Naganadel LOT 108
2 Naganadel-GX UNM 160
2 Heatran-GX UNM 25
1 Dedenne-GX UNB 57
1 Mew UNB 76
4 Welder UNB 189
4 Cynthia UPR 119
1 Lillie UPR 125
1 Hapu UNM 200
4 Custom Catcher LOT 171
4 Mysterious Treasure FLI 113
3 Beast Ring FLI 102
3 Cherish Ball UNM 191
1 Reset Stamp UNM 206
2 Ultra Space FLI 115
1 Heat Factory Prism Star LOT 178
14 Fire Energy TEU R
1 Psychic Energy TEU P
1 Beast Energy Prism Star FLI 117
"""),
    ("gym_steel_a", "expanded", "basic_box", "Iron Thorns ex (Worlds 2024)", "limitlesstcg.com/decks/list/12238", """
4 Iron Thorns ex TWM 77
4 Arven OBF 186
3 Professor's Research SVI 189
3 Judge SVI 176
3 Boss's Orders PAL 172
2 Colress's Tenacity SFA 57
1 Iono PAL 185
1 Penny SVI 183
1 Giovanni's Charisma MEW 161
4 Pokegear 3.0 SVI 186
4 Crushing Hammer SVI 168
4 Pokemon Catcher SVI 187
2 Techno Radar PAR 180
2 Canceling Cologne ASR 136
1 Prime Catcher TEF 157
1 Earthen Vessel PAR 163
1 Energy Loto ASR 140
1 Lost Vacuum LOR 162
3 Future Booster Energy Capsule TEF 149
1 Technical Machine: Turbo Energize PAR 179
3 Lost City LOR 161
7 Lightning Energy SVE 4
4 Double Turbo Energy BRS 151
"""),
    ("gym_fairy_a", "retro", "generic", "Gardevoir ex (Worlds 2025)", "limitlesstcg.com/decks/list/18916", """
4 Munkidori TWM 95
3 Ralts SVI 84
2 Kirlia SVI 85
2 Gardevoir ex SVI 86
1 Scream Tail PAR 86
1 Fezandipiti ex SFA 38
1 Flutter Mane TEF 78
1 Lillie's Clefairy ex JTG 56
1 Mew ex MEW 151
4 Professor's Research JTG 155
4 Iono PAL 185
2 Arven OBF 186
4 Ultra Ball SVI 196
3 Earthen Vessel PAR 163
2 Rare Candy SVI 191
2 Counter Catcher PAR 160
2 Night Stretcher SFA 61
2 Nest Ball SVI 181
1 Super Rod PAL 188
1 Secret Box TWM 163
2 Technical Machine: Evolution PAR 178
1 Technical Machine: Devolution PAR 177
1 Bravery Charm PAL 173
2 Artazon PAL 171
7 Psychic Energy SVE 5
4 Darkness Energy SVE 7
"""),
    ("gym_bug_a", "expanded", "basic_box", "Mew VMAX / Genesect V (Worlds 2023)", "limitlesstcg.com/decks/list/8175", """
4 Mew V FST 113
3 Mew VMAX FST 114
4 Genesect V FST 185
1 Meloetta FST 124
1 Oricorio FST 42
2 Elesa's Sparkle FST 233
2 Boss's Orders PAL 172
1 Iono PAL 185
1 Judge SVI 176
4 Power Tablet FST 236
4 Battle VIP Pass FST 225
4 Ultra Ball SVI 196
4 Cram-o-matic FST 229
2 Nest Ball SVI 181
2 Lost Vacuum LOR 162
2 Switch Cart ASR 154
1 Escape Rope BST 125
1 Pal Pad SVI 182
3 Forest Seal Stone SIT 156
2 Choice Belt PAL 176
1 Box of Disaster LOR 154
2 Lost City LOR 161
1 Path to the Peak CRE 148
1 Crystal Cave EVS 144
4 Fusion Strike Energy FST 244
3 Double Turbo Energy BRS 151
"""),
    ("gym_flying_a", "expanded", "generic", "Arceus VSTAR / Flying Pikachu VMAX (Worlds 2022)", "limitlesstcg.com/decks/list/5392", """
4 Arceus V BRS 122
3 Arceus VSTAR BRS 123
3 Flying Pikachu V CEL 6
2 Flying Pikachu VMAX CEL 7
2 Hisuian Decidueye V ASR 83
2 Hisuian Decidueye VSTAR ASR 84
2 Bidoof BRS 120
2 Bibarel BRS 121
1 Crobat V DAA 104
1 Lumineon V BRS 40
1 Pumpkaboo EVS 76
4 Marnie SSH 169
4 Boss's Orders BRS 132
2 Professor's Research JTG 155
1 Raihan EVS 152
4 Quick Ball FST 237
4 Ultra Ball BRS 150
1 Evolution Incense SSH 163
1 Switch SSH 183
4 Path to the Peak CRE 148
4 Double Turbo Energy BRS 151
4 Lightning Energy BRS L
3 Fighting Energy BRS F
1 Capture Energy RCL 171
"""),
    ("gym_fire_a", "expanded", "generic", "Mewtwo & Mew-GX (Worlds 2019)", "limitlesstcg.com/decks/list/2765", """
4 Mewtwo & Mew-GX UNM 71
3 Dedenne-GX UNB 57
1 Solgaleo-GX SMP 104
1 Reshiram & Charizard-GX UNB 20
1 Magcargo-GX LOT 44
1 Latios-GX UNM 78
1 Espeon & Deoxys-GX UNM 72
1 Naganadel-GX UNM 160
1 Jirachi-GX UNM 79
1 Cobalion-GX TEU 106
1 Marshadow UNB 81
4 Welder UNB 189
2 Bill's Analysis TEU 133
4 Pokegear 3.0 UNB 182
4 Acro Bike CES 123
4 Cherish Ball UNM 191
4 Custom Catcher LOT 171
3 Mysterious Treasure FLI 113
2 Switch CES 147
1 Electromagnetic Radar UNB 169
1 Fire Crystal UNB 173
3 Giant Hearth UNM 197
1 Viridian Forest TEU 156
8 Fire Energy TEU R
3 Psychic Energy TEU P
"""),
    ("gym_poison_a", "unlimited", "zoroark", "Zoroark-GX / Garbodor (Worlds 2018)", "limitlesstcg.com/decks/list/1222", """
4 Zorua SLG 52
4 Zoroark-GX SLG 53
3 Trubbish BKP 56
2 Garbodor GRI 51
1 Garbodor BKP 57
3 Tapu Lele-GX GRI 60
1 Kartana-GX CIN 70
4 N FCO 105
3 Brigette BKT 134
2 Guzma BUS 115
1 Professor Sycamore BKP 107
1 Cynthia UPR 119
4 Puzzle of Time BKP 109
4 Mysterious Treasure FLI 113
3 Evosoda XY 116
3 Field Blower GRI 125
1 Rescue Stretcher GRI 130
1 Enhanced Hammer GRI 124
1 Town Map BKT 150
3 Float Stone BKT 137
2 Choice Band GRI 121
2 Parallel City BKT 145
4 Double Colorless Energy SUM 136
3 Unit Energy LPM UPR 138
"""),
    ("gym_electric_a", "unlimited", "generic", "Pikachu & Zekrom-GX / Zapdos (EUIC 2019)", "limitlesstcg.com/decks/list/2411", """
3 Jirachi TEU 99
3 Zapdos TEU 40
2 Pikachu & Zekrom-GX TEU 33
1 Zeraora-GX LOT 86
1 Tapu Koko-GX GRI 47
1 Tapu Koko Prism Star TEU 51
1 Tapu Lele-GX GRI 60
1 Marshadow SLG 45
1 Wobbuffet LOT 93
4 Lillie UPR 125
4 Guzma BUS 115
2 Cynthia UPR 119
1 Volkner UPR 135
1 Acerola BUS 112
4 Electropower LOT 172
4 Ultra Ball SUM 135
3 Nest Ball SUM 123
3 Energy Switch CES 129
2 Switch CES 147
2 Escape Rope BUS 114
2 Choice Band GRI 121
1 Escape Board UPR 122
1 Viridian Forest TEU 156
1 Thunder Mountain Prism Star LOT 191
11 Lightning Energy TEU L
"""),
    ("gym_electric_b", "unlimited", "generic", "Rapid Strike Urshifu VMAX / Inteleon (EUIC 2022)", "limitlesstcg.com/decks/list/4808", """
4 Sobble CRE 41
3 Drizzile SSH 56
2 Inteleon SSH 58
2 Rapid Strike Urshifu V BST 87
2 Rapid Strike Urshifu VMAX BST 88
2 Galarian Moltres EVS 93
1 Galarian Moltres V CRE 97
1 Crobat V DAA 104
1 Snorlax VIV 131
2 Avery CRE 130
1 Professor's Research JTG 155
1 Boss's Orders BRS 132
1 Cheryl BST 123
1 Raihan EVS 152
1 Sonia RCL 167
1 Piers DAA 165
1 Klara CRE 145
4 Quick Ball FST 237
4 Level Ball BST 129
3 Evolution Incense SSH 163
3 Scoop Up Net RCL 165
2 Escape Rope BST 125
2 Energy Search SSH 161
1 Energy Switch SSH 162
1 Energy Retrieval SSH 160
1 Pal Pad SSH 172
1 Choice Belt BRS 135
1 Tower of Waters BST 138
5 Darkness Energy BRS D
3 Rapid Strike Energy BST 140
2 Fighting Energy BRS F
"""),
    ("gym_fighting_a", "unlimited", "generic", "Darkrai-EX / Mewtwo-EX / Terrakion (Worlds 2012)", "limitlesstcg.com/decks/list/4646", """
3 Darkrai-EX DEX 63
3 Mewtwo-EX NXD 54
2 Terrakion NVI 73
2 Shaymin UL 8
2 Smeargle CL 21
4 Professor Oak's New Theory CL 83
3 Professor Juniper DEX 98
2 N DEX 96
4 Junk Arm TM 87
4 Dark Patch DEX 93
3 Pokemon Catcher EPO 95
2 Random Receiver DEX 99
2 PlusPower BLW 96
2 Switch BLW 104
2 Super Scoop Up BLW 103
2 Ultra Ball DEX 102
1 Dual Ball CL 78
3 Eviolite NVI 91
7 Darkness Energy BLW 111
3 Double Colorless Energy NXD 92
2 Prism Energy NXD 93
2 Fighting Energy BLW 110
"""),
]

NODE = r"""
const fs = require('fs'), path = require('path'), vm = require('vm');
const root = process.argv[2], input = JSON.parse(fs.readFileSync(process.argv[3], 'utf8'));
const ctx = { console }; ctx.globalThis = ctx; vm.createContext(ctx);
vm.runInContext(fs.readFileSync(path.join(root, 'common/src/main/resources/assets/tcgshop/ptcg/engine.js'), 'utf8'), ctx, { filename: 'engine.js' });
const P = ctx.PTCG; P.init();
const DATA = path.join(root, 'common/src/main/resources/data/tcgshop');
const fdir = path.join(DATA, 'ptcg_formats');
for (const f of fs.readdirSync(fdir).filter(x => x.endsWith('.json'))) P.loadFormats(fs.readFileSync(path.join(fdir, f), 'utf8'));
const cards = JSON.parse(P.cardsJson());
const norm = s => s.normalize('NFD').replace(/[̀-ͯ]/g, '').toLowerCase().replace(/prismstar/g, '').replace(/[^a-z0-9]/g, '');
const bySetNum = {}, byName = {};
for (const c of cards) {
  const k = c.s + ' ' + c.num;
  if (!bySetNum[k]) bySetNum[k] = c;
  (byName[norm(c.n)] = byName[norm(c.n)] || []).push(c);
  if (c.f !== c.n) (byName[norm(c.f.replace(/ [A-Z0-9-]+$/, ''))] = byName[norm(c.f.replace(/ [A-Z0-9-]+$/, ''))] || []).push(c);
}
const legalCache = {};
function legalIn(f, format) {
  const k = f + '|' + format;
  if (legalCache[k] === undefined) legalCache[k] = JSON.parse(P.cardFormatsJson(JSON.stringify([f])))[f].includes(format);
  return legalCache[k];
}
const out = { decks: [], missing: [], notes: [], bad: 0 };
for (const d of input) {
  const counts = {}, full = [];
  for (const [n, name, set, num] of d.list) {
    const want = norm(name);
    let c = bySetNum[set + ' ' + num] || null;
    // exact print: the engine name may drop a suffix the list prints ("Gardevoir LV.X" is "Gardevoir" with the Lv.X tag)
    if (c && norm(c.n) !== want && norm(c.f.replace(/ [A-Z0-9-]+$/, '')) !== want && !want.startsWith(norm(c.n))) c = null;
    if (c && norm(c.n) !== want && norm(c.f.replace(/ [A-Z0-9-]+$/, '')) !== want) out.notes.push(`${d.id}: ${name} ${set} ${num} -> ${c.f} (exact print, engine name)`);
    if (!c) {
      c = (byName[want] || []).find(x => x.s === set) || null;
      if (c) out.notes.push(`${d.id}: ${name} ${set} ${num} -> ${c.s} ${c.num} (same set)`);
    }
    if (!c) {
      const prints = (byName[want] || []).slice().sort((a, b) => (/\d$/.test(a.f) ? 1 : 0) - (/\d$/.test(b.f) ? 1 : 0));
      c = prints.find(x => legalIn(x.f, d.format)) || null;
      if (c) out.notes.push(`${d.id}: ${name} ${set} ${num} -> ${c.s} ${c.num} (reprint)`);
    }
    if (!c) { out.missing.push(`${d.id}: ${n}x ${name} ${set} ${num}`); continue; }
    counts[c.s + ' ' + c.num] = (counts[c.s + ' ' + c.num] || 0) + n;
    for (let i = 0; i < n; i++) full.push(c.f);
  }
  out.decks.push({ id: d.id, name: d.name, format: d.format, tier: 1, weight: 0, script: d.script, source: d.source,
    cards: Object.entries(counts).map(([k, n]) => k + ' x' + n), full });
}
if (!out.missing.length) {
  // the gym decks load together with every pool deck already in the jar (same path as DeckPools.read)
  const pool = [];
  const index = JSON.parse(fs.readFileSync(path.join(DATA, 'ptcg_decks', 'index.json'), 'utf8'));
  const gymIds = new Set(out.decks.map(d => d.id));
  for (const [f, ids] of Object.entries(index)) for (const id of ids) if (!gymIds.has(id)) {
    const file = path.join(DATA, 'ptcg_decks', f, id + '.json');
    if (fs.existsSync(file)) pool.push(JSON.parse(fs.readFileSync(file, 'utf8')));
  }
  const files = out.decks.map(({ full, ...rest }) => rest);
  const load = JSON.parse(P.loadDeckPool(JSON.stringify(pool.concat(files))));
  for (const e of load.errors) { out.notes.push('LOAD ERROR ' + e); out.bad++; }
  for (const d of out.decks) {
    d.valid = P.validateDeck(JSON.stringify(d.full), d.format);
    d.legal = JSON.parse(P.deckFormats(JSON.stringify(d.full)));
    if (d.valid !== '' || d.full.length !== 60) out.bad++;
    const back = P.poolDeck(d.id);
    d.roundTrip = !!back && JSON.stringify(JSON.parse(back).deck.slice().sort()) === JSON.stringify(d.full.slice().sort());
    if (!d.roundTrip) out.bad++;
    // weight 0: never returned by a random pick of its format
    for (let s = 1; s <= 200; s++) { const p = P.pickDeck(d.format, 3, s * 7919, null); if (p && JSON.parse(p).id === d.id) { out.notes.push('PICKED AT RANDOM ' + d.id); out.bad++; break; } }
  }
}
process.stdout.write(JSON.stringify(out));
"""


def parse(text):
    out = []
    for line in text.strip().splitlines():
        parts = line.split()
        n = int(parts[0])
        set_code, num = parts[-2], parts[-1]
        name = " ".join(parts[1:-2])
        out.append([n, name, set_code, num])
    return out


def main():
    check = "--check" in sys.argv
    decks = [{"id": i, "format": f, "script": s, "name": nm, "source": src, "list": parse(t)} for i, f, s, nm, src, t in GYM_DECKS]
    for d in decks:
        total = sum(x[0] for x in d["list"])
        if total != 60:
            print("SOURCE LIST NOT 60:", d["id"], total)
            return 1
    with tempfile.TemporaryDirectory() as tmp:
        js, data = Path(tmp) / "gym_decks.js", Path(tmp) / "in.json"
        js.write_text(NODE, encoding="utf-8")
        data.write_text(json.dumps(decks), encoding="utf-8")
        r = subprocess.run(["node", str(js), str(PROJECT), str(data)], capture_output=True, text=True, encoding="utf-8")
    if r.returncode != 0:
        print(r.stderr)
        return 1
    res = json.loads(r.stdout)
    if res["missing"]:
        print("MISSING CARDS (%d):" % len(res["missing"]))
        for m in res["missing"]:
            print("  " + m)
        return 1
    for d in res["decks"]:
        print("%-10s %-16s %2d %-8s rt=%s legal in: %s" % (d["format"], d["id"], len(d["full"]), "OK" if d["valid"] == "" else "INVALID " + d["valid"],
                                                       d["roundTrip"], ",".join(d["legal"])))
    for n in res["notes"]:
        print("note", n)
    if res["bad"]:
        print("FAILED:", res["bad"])
        return 1
    if check:
        print("check only: nothing written")
        return 0
    index_file = DECKS / "index.json"
    index = json.loads(index_file.read_text(encoding="utf-8"))
    for d in res["decks"]:
        f = {k: d[k] for k in ("id", "name", "format", "tier", "weight", "script", "source", "cards")}
        (DECKS / d["format"]).mkdir(parents=True, exist_ok=True)
        (DECKS / d["format"] / (d["id"] + ".json")).write_text(json.dumps(f, indent=1, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
        ids = index.setdefault(d["format"], [])
        if d["id"] not in ids:
            ids.append(d["id"])
    index_file.write_text(json.dumps(index, indent=1, ensure_ascii=False) + "\n", encoding="utf-8", newline="\n")
    print("gym decks written:", len(res["decks"]))
    return 0


if __name__ == "__main__":
    sys.exit(main())
