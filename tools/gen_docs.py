"""Writes docs/ITEMS.md and docs/PROGRESSION.md from the mod's own data. Run: python -X utf8 tools/gen_docs.py"""
import json, re, pathlib
R = pathlib.Path(__file__).resolve().parent.parent
RES = R / 'common/src/main/resources'
J = lambda p: json.load(open(p, encoding='utf-8'))
L = J(RES / 'assets/tcgshop/lang/en_us.json')
price = {k.split(':')[1]: v for k, v in J(R / 'run/config/tcgshop-economy.json')['itemPrices'].items()}
price.update({'plan_' + k: v for k, v in J(R / 'run/config/tcgshop-plans.json')['prices'].items()})
clean = J(R / 'run/config/tcgshop-clean.json')
price['cleaning_robot'], price['pokemon_repeller'] = clean['robotPrice'], clean['repellerPrice']
name = lambda i: L.get(f'item.tcgshop.{i}') or L[f'block.tcgshop.{i}']
def tip(i):
    for a in ('item', 'block'):
        for s in ('.tip', '.tip1'):
            t = L.get(f'{a}.tcgshop.{i}{s}')
            if t and '%' not in t: return t
    return ''
money = lambda i: f'{price[i]:,}' if price.get(i) else ''
NAMES = [k.split('.')[2] for k in L if re.fullmatch(r'(item|block)\.tcgshop\.[a-z0-9_]+', k)]
NAMES = sorted(set(NAMES), key=lambda i: (price.get(i, 0), name(i)))
used = set()
HIDE = re.compile(r'_piece$|_part$|^(incident|graffiti|poop|npc_shop_anchor|sealed_product|tower_gate|tower_lift|tower_prize)$|spawn_egg$|^sealed_(blister|bundle|collection|deck_box|etb|mini_tin|tin|upc)$')
def pick(rx):
    o = [i for i in NAMES if re.search(rx, i) and i not in used and not HIDE.search(i)]
    used.update(o); return o
def table(ids, extra=None, head='What it does'):
    out = [f'| Item | Price | {head} |', '|---|---|---|']
    for i in ids: out.append(f'| **{name(i)}** | {money(i) or "-"} | {(extra or {}).get(i) or tip(i).rstrip('.')} |')
    return '\n'.join(out)
def sect(title, text, rx, extra=None):
    return f'## {title}\n\n{text}\n\n{table(pick(rx), extra)}\n'
W = {
 'tcg_phone': 'The whole phone with all its apps. Buy it or upgrade a Basic Phone', 'personal_binder': 'A binder with your own pages',
 'box_gloves': 'Open a whole booster box at once', 'mystery_box': 'One random card, graded half of the time', 'tower_map': 'Points to the nearest TCG Tower',
 'tcg_gym_map': 'Points to the nearest TCG Gym you have not beaten', 'grade_pliers': 'Break a graded slab to take the card out', 'basic_phone': 'Market and Furniture Seller calls. Upgrade it into a TCG Phone',
 'ball_bandolier': 'Holds up to 300 of every kind of ball. Key: U', 'basic_card_stand': 'The simplest display: two cards', 'cash_register': 'Customers pay here. Cashiers need it',
 'trash_can': 'Decoration. The ones on village streets can be searched', 'membership_card': 'Perks in shops and markets', 'loyalty_card': 'Ten stamps give a free Local Exclusive Pack',
 'play_table': 'Play TCG matches. Needs chairs', 'theft_detector': 'Put it near the exit: it sets off the alarm', 'roulette': 'Customers pay to spin it', 'poster': 'Shows a pack, a Pokémon or your own picture, up to 3×3',
 'vending_machine': 'Sells your packs in villages while you are away (late game)', 'mansion_key': 'Builds the MasterBall Mansion', 'motion_sensor': 'Redstone signal when somebody comes close',
 'delivery_sheet': 'A story item', 'gym_leader_card': 'Trophy for beating a Hard Mode gym leader', 'tcg_badge_case': 'Holds your 15 TCG badges', 'tcg_coin': 'Collect the designs and flip yours in duels',
 'local_exclusive_pack': 'Only in village card shops', 'premium_pack': 'Late game: may hold rare error cards', 'booster_box': 'A box of sealed packs', 'league_medal': 'League trophy',
 'prefab_shop_stone': 'Builds a finished one-floor shop', 'prefab_shop_iron': 'Builds a finished two-floor shop with a play room', 'prefab_shop_gold': 'Builds a finished two-floor shop with a front yard',
 'deodorant_spray': 'Removes bad smell from your shop and from customers', 'gold_plating': 'Late game', 'bounty_board': 'Late game: ask for cards and wait for offers', 'cleaning_robot': 'Cleans your whole shop every few minutes. One per shop',
}
for i, k in (('slot_machine', 'slots'), ('vip_slot_machine', 'vip_slots'), ('roulette_table', 'roulette'), ('blackjack_table', 'blackjack'), ('fortune_wheel', 'wheel'), ('dice_table', 'dice'), ('coin_toss', 'coin')):
    W[i] = L[f'tcgshop.casino.tip.{k}'].replace('%%', '%')
lux = J(R / 'run/config/tcgshop-luxury.json'); late = J(R / 'run/config/tcgshop-lategame.json'); peak = J(R / 'run/config/tcgshop-peak.json')
for k, v in lux['prices'].items(): price['statue_' + k] = v; W['statue_' + k] = 'Brings customers and helps you sell. Only the best statue counts'
price.update(mansion_key=lux['mansionPrice'], customers_hall=late['hallPrice'], customers_hall_wide=late['hallPrice'], vending_machine=25_000_000, bounty_board=J(R / 'run/config/tcgshop-collecting.json')['bountyBoardPrice'], vip_sofa=peak['vipSofaPrice'], hall_of_fame_statue=peak['hofStatuePrice'])
for i in ('customers_hall', 'customers_hall_wide'): W[i] = 'Customers arrive here. Up to four per shop'
for i in NAMES:
    if i.startswith('lux_'): W[i] = 'Late game: luxury decoration for your shop'
    if i.startswith('park_'): W[i] = 'Part of your theme park'
    if i.startswith('park_') and i in ('park_path', 'park_lamp', 'park_garden', 'park_fountain', 'park_statue', 'park_gate'): W[i] = 'Decoration for your theme park'
    if i.startswith('scratch_card'): W[i] = 'Scratch it and see if you won'
    if i.startswith('shop_core_'): W.setdefault(i, 'Claims this area for your shop')
    if i.startswith('wide_door_'): W[i] = 'A bigger shutter. Only redstone opens it'
    if i.startswith('rgb_'): W[i] = 'Animated lights around what you sell'
    if i.startswith('home_'): W[i] = 'Show cards at home'
    if i.startswith('tcg_badge_') and i != 'tcg_badge_case': W[i] = 'Won from the ' + i[10:].capitalize() + ' gym leader'
    if i.startswith('trillion_'): W[i] = 'For reaching that capital'
    if i.startswith('sealed_case'): W[i] = 'Late game: sealed boxes opened as a show'
W.update(high_roller_table='Late game: Baccarat and Sic Bo', giant_card_statue='Late game: shows a graded card several blocks tall', hall_of_fame_statue='Late game: a statue of you', wall_of_fame='Late game: only for Grade 10 slabs', shuttle_stop='Late game: fast travel between your places', vip_sofa='Late game: for the VIP lounge',
 card_stand='Two cards at eye level', display_case='Glass counter for cards', pack_shelf='Shelf for packs', gondola='Double-sided shelf', box_pallet='Booster boxes on the floor', box_shelf='Shelf for booster boxes', pedestal='One card, spinning in the light', card_wall='Wall for graded cards', counter_display='Small display for the counter', showcase='Glass tower for your best cards', card_ledge='Wall ledge for cards', card_frame='One card on the wall',
 ultimate_crown="Late game: for the top card of every set at Grade 10", world_champion_trophy='Late game: win the world championship', collectors_vault='A giant sealed product for the late game', pack_vault='A giant sealed product full of packs', booster_box='A box of sealed packs')
kits = J(R / 'run/config/tcgshop-economy.json')
for k, v in {'prefab_shop_stone': 145000, 'prefab_shop_iron': 380000, 'prefab_shop_gold': 690000}.items(): price.setdefault(k, v)
NAMES.sort(key=lambda i: (price.get(i, 0), name(i)))
CRAFT = [('Basic Phone', 'glass pane', 'copper, redstone, copper', 'copper, iron, copper'), ('Basic Card Stand', 'paper, stick, paper', '3 wooden slabs', ''),
 ('Paper Stall (5×5)', '3 paper', 'stick, diamond, stick', '3 wooden slabs'), ('Cash Register', 'button, paper, button', 'iron, redstone, iron', 'iron, chest, iron'),
 ('General Binder', 'leather, gold ingot, leather', 'paper, book, paper', 'leather, red dye, leather'), ('Personal Binder', 'leather, iron nugget, leather', 'paper, book, paper', 'leather, blue dye, leather'),
 ('Nerd Gloves', 'wool, empty, wool', 'leather, empty, leather', 'string, empty, string'), ('Mop', 'stick (middle)', 'stick (middle)', 'wool (middle)'), ('Repair Kit', 'iron ingot (middle)', 'copper, redstone, copper', ''),
 ('Closing Bell', 'stick (middle)', '3 gold ingots', 'iron nugget (middle)'), ('Ball Bandolier', 'leather, string, leather', 'leather, Poké Ball, leather', 'leather, iron ingot, leather'),
 ('Ground Leveler', 'diamond block, netherite ingot, diamond block', 'gold block, diamond shovel, gold block', 'blaze rod (middle)'), ('Trash Can', 'iron nugget (middle)', 'iron, empty, iron', '3 iron ingots')]
o = ['''# Items

Every item of the mod in version 2.7.0, with its default price in CobbleDollars. The difficulty mode and events can change prices. "-" means it has no fixed price or it is not sold.

[Recipes](#recipes) · [Shop blocks](#shop-blocks) · [Tools and phones](#tools-phones-and-binders) · [Building plans](#building-plans) · [Displays](#displays) · [Black and gold displays](#noir-displays) · [RGB displays](#rgb-displays) · [Home displays](#home-displays) · [Lights](#lights) · [Decoration](#decoration-and-shop-equipment) · [Casino](#casino) · [Luxury](#luxury-and-late-game) · [Theme park](#theme-park) · [Badges and trophies](#badges-and-trophies) · [Sealed products](#cards-packs-and-sealed-products)
''']
o.append('## Recipes\n\nEverything else is bought or won.\n\n| Item | Top row | Middle row | Bottom row |\n|---|---|---|---|\n' + '\n'.join(f'| **{a}** | {b} | {c} | {d} |' for a, b, c, d in CRAFT) + '\n')
o.append(sect('Shop blocks', 'Sold in the phone Market and by the Wholesaler. Place one to claim your area, or use a better one on your shop to upgrade it.', r'^shop_core_|^prefab_', {**W, **{'shop_core_wood': 'Your first real shop', 'shop_core_paper': 'Craftable. One display only', 'shop_core_netherite': 'The largest shop'}}))
o.append(sect('Tools, phones and binders', 'Most are in the phone Market and at the Wholesaler. The Closing Bell, the Ground Leveler and the Anti-theft Detector come from the Furniture Seller.', r'^(tcg_phone|basic_phone|general_binder|personal_binder|nerd_gloves|box_gloves|manager_goggles|mop|deodorant_spray|repair_kit|grade_pliers|closing_bell|ground_leveler|ball_bandolier|tower_map|tcg_gym_map|loyalty_card|cleaning_robot|pokemon_repeller|theft_detector|delivery_sheet|motion_sensor)$', W))
P = pick(r'^plan_'); C = [i for i in P if re.search('auto_|lifting|power_house|windmill|clock_tower|workshop', i)]
o.append('## Building plans\n\nUse a plan to see the outline, then sneak and use it again to build.\n\n### From the Furniture Seller\n\n' + table([i for i in P if i not in C]) + '\n\n### From the CREATive Engineer (needs Create)\n\n' + table(C) + '\n')
o.append(sect('RGB displays', 'Animated displays, from the Furniture Seller.', r'^rgb_', W))
o.append(sect('Noir displays', 'Black and gold displays, from the Furniture Seller.', r'^noir_', W))
o.append(sect('Home displays', 'For your house: customers never buy from them. From the Furniture Seller.', r'^home_', W))
o.append(sect('Displays', 'What you put on them is for sale. From the Furniture Seller.', r'^(basic_card_stand|card_(stand|wall|ledge|frame)|display_case|pack_shelf|gondola|box_(pallet|shelf)|pedestal|counter_display|showcase)$', W))
o.append(sect('Lights', 'From the Furniture Seller.', r'^(lamp|light)_|^floor_lamp$', W))
o.append(sect('Casino', 'From the Furniture Seller. They use game money only, with real-world odds.', r'slot_machine|roulette|blackjack|fortune_wheel|dice_table|coin_toss|scratch_card|high_roller', W))
o.append(sect('Theme park', 'Late game: place them with the Park app.', r'^park_', W))
o.append(sect('Badges and trophies', 'You win these. They are not sold.', r'badge|trophy|crown|gym_leader_card|league_medal|tcg_coin', W))
o.append(sect('Cards, packs and sealed products', 'The Market, the Wholesaler, village shops, events and gifts. Prices follow the real market. Sealed products also come as Elite Trainer Boxes, tins, blisters, bundles, collections, decks and Ultra-Premium Collections.', r'^(booster_box|mystery_box|local_exclusive_pack|premium_pack|sealed_case_|collectors_vault|pack_vault)', W))
o.append(sect('Luxury and late game', 'Statues come from the Furniture Seller. Most of the others belong to the Empire app.', r'^(statue_|lux_|customers_hall|giant_card|hall_of_fame|wall_of_fame|vip_|vending|mansion|membership|gold_plating|bounty|shuttle)', W))
o.append(sect('Decoration and shop equipment', 'From the Furniture Seller.', r'.', W))
order = ['Recipes', 'Shop blocks', 'Tools', 'Building', 'Displays', 'Noir', 'RGB', 'Home', 'Lights', 'Decoration', 'Casino', 'Luxury', 'Theme', 'Badges', 'Cards']
body = sorted(o[1:], key=lambda s: next(n for n, k in enumerate(order) if s.startswith('## ' + k)))
(R / 'docs/ITEMS.md').write_text('\n'.join([o[0]] + body), encoding='utf-8', newline='\n')
D = J(RES / 'data/tcgshop/progress/objectives.json')
CH = ['First Steps', 'Shopkeeper', 'Trainer & Duelist', 'Rising Business', 'Champion Path', 'Legend']
p = ['''# Progression

The objectives in the corner of the screen lead you through six chapters. **There are no story spoilers on this page.**

- Every objective pays CobbleDollars. Optional ones never block a chapter.
- Finishing all six chapters pays **1,000,000** and the title Cobbleverse TCG Legend.
- Without the Cobbleverse gyms, their objectives are skipped.
- `/tcgshop progress` shows your list. Pin the objective you want on screen.
- Move or resize the panel in the options (**Y**).
''']
for c in D['chapters']:
    p.append(f'## Chapter {c["id"]}: {CH[c["id"] - 1]}\n\n| Objective | What to do | Reward |\n|---|---|---|')
    for x in D['objectives']:
        if x['chapter'] != c['id']: continue
        t = L[f'tcgshop.progress.obj.{x["id"]}.title']; d = L[f'tcgshop.progress.obj.{x["id"]}.desc'].replace('%%', '%')
        p[-1] += f'\n| **{t}**{" (optional)" if x["optional"] else ""} | {d} | {x["reward"]:,} |'
    p[-1] += '\n'
p.append('''## A good order

1. **Early:** open packs, get the phone, start a Wooden Shop, sell cheap cards.
2. **First money:** upgrade to Stone, hire a cashier, add a detector.
3. **Middle:** build a deck and take the first TCG badges while the shop earns.
4. **Late:** Diamond and Netherite shops, all 15 badges, 100 million capital for the Empire app.
5. **The end:** the final act of the [story](STORY.md), and what comes after.
''')
(R / 'docs/PROGRESSION.md').write_text('\n'.join(p), encoding='utf-8', newline='\n')
print('items', len(used), 'left', [i for i in NAMES if i not in used and not HIDE.search(i)])

# ---- reference pages: Empire, shop events, achievements, people
W_ = lambda f, t: (R / 'docs' / f).write_text(t, encoding='utf-8', newline='\n')
fee = J(R / 'run/config/tcgshop-lategame.json')['empireUnlockPrices']
def big(n): return 'Free' if n == 0 else f'{n / 1e9:g} billion' if n >= 1e9 else f'{n / 1e6:g} million'
o = ['''# The Empire

The **Empire** app is the late game. It opens for good when your ranking capital (wallet, registers, shops, stock and cards) reaches **100 million**.

- You unlock each system once, with the fee shown here. Some systems have their own costs after that.
- You choose the order. Nothing here is needed to finish the story.
- Prices are the default ones and can be changed in `config/tcgshop-lategame.json`.
''']
for i, v in sorted(fee.items(), key=lambda x: x[1]):
    n, d, t = (L.get(f'tcgshop.empire.sys.{i}.{s}', '') for s in ('name', 'desc', 'info'))
    if not n: continue
    o.append(f'## {n}\n\n**{d}**' + ('' if d.endswith('.') else '.') + f'\n\n**Unlock:** {big(v)}\n\n' + ('' if '%' in t.replace('%%', '') else t.replace('%%', '%')) + '\n')
park = [k[:-4] for k in L if k.startswith('tcgshop.park.kind.') and k.endswith('.tip')]
o.append('## Everything for your theme park\n\n| Building | What it is |\n|---|---|\n' + '\n'.join(f'| **{L[k]}** | {L[k + ".tip"]} |' for k in park if '%' not in L[k + '.tip']) + '\n')
W_('EMPIRE.md', '\n'.join(o))
ev = {}
for f in sorted((RES / 'data/tcgshop/tcgshop_events').glob('*.json')):
    i = pathlib.Path(f).stem; d = J(f); n = L.get(f'tcgshop.event.{i}.name'); t = L.get(f'tcgshop.event.{i}.desc', '')
    if n: ev.setdefault(d.get('category', 'other'), []).append(f'| **{n}** | {t.replace("%%", "%")} | {d.get("tier", "").capitalize()} |')
T = {'positive': 'Good news', 'negative': 'Trouble', 'neutral': 'Something different', 'pokemon': 'Pokémon visits'}
W_('EVENTS.md', '# Shop events\n\nThings that can happen while your shop is open. Some need you to act: look for the message on screen. You can change how often they appear in `config/tcgshop-events.json`.\n\n' + '\n'.join(f'## {T.get(c, c.replace("_", " ").capitalize())}\n\n| Event | What happens | How often |\n|---|---|---|\n' + '\n'.join(v) + '\n' for c, v in ev.items()))
adv = {}; kids = {}
for f in (RES / 'data/tcgshop/advancement').rglob('*.json'):
    i = pathlib.Path(f).relative_to(RES / 'data/tcgshop/advancement').with_suffix('').as_posix(); d = J(f)
    if 'display' in d: adv[i] = d; kids.setdefault(d.get('parent', '').replace('tcgshop:', ''), []).append(i)
rows = []
def walk(i, top):
    x = adv[i]['display']; t = L.get(x['title'].get('translate', ''), ''); e = L.get(x['description'].get('translate', ''), '').replace('%%', '%')
    if t and not x.get('hidden'): rows.append((x.get('frame', 'task'), t, e))
    for k in sorted(kids.get(i, [])): walk(k, top)
for r in [i for i in adv if not adv[i].get('parent')]: walk(r, r)
F = {'task': 'Achievements', 'goal': 'Goals', 'challenge': 'Challenges'}
W_('ACHIEVEMENTS.md', '# Achievements\n\nPress **L** in the game to see your progress. A few secret ones are not on this page.\n\n' + '\n'.join(f'## {F[f]}\n\n| Name | How to get it |\n|---|---|\n' + '\n'.join(f'| **{t}** | {e} |' for g, t, e in rows if g == f and '%' not in e) + '\n' for f in F))
P = J(RES / 'data/tcgshop/partners/partners.json')['partners']
o = '# People\n\nWho you can meet. There are no story spoilers on this page.\n\n## Partners\n\nYou choose one early in the story and can change later. They come from the Pokémon world. [How partners work](GUIDES.md#partners).\n'
for g in ('professor', 'gym_leader', 'champion', 'friend'):
    o += f'\n### {L[f"tcgshop.partner.groups.{g}"]}\n\n' + ' · '.join(L[f'tcgshop.partner.{p["id"]}'] for p in P if p['group'] == g) + '\n'
folk = [k for k in L if re.fullmatch(r'tcgshop\.folk\.[a-z]+', k) and k.split('.')[2] in ('farmer fisher miner lumberjack hunter watchman mercenary knight sailor cook medic elder kid traveller bard herbalist postman blacksmith monk photographer beekeeper archaeologist explorer florist storekeeper rancher').split()]
o += '\n## Neighbors\n\nThey live in villages, walk the roads and move into some of your buildings.\n\n' + ' · '.join(L[k] for k in folk) + '''

## Sellers and visitors

| Who | What they do |
|---|---|
| **Mysterious Wholesaler** | Sells stock and buys cards and vanilla items |
| **Furniture Seller** | Displays, decoration, casino games, statues and building plans |
| **CREATive Engineer** | Create parts and moving buildings. Needs Create |
| **Unique Collector** | Offers rare cards |
| **Mayor** | Collects taxes from Iron shops and up |
| **Black marketeer** | Sells cards that may be fake |
| **Wandering Duelist, Challenger, Retired Pro** | Want a card match |
| **Pack Challenger** | A Pokémon battle for a sealed pack |
| **Pokémon Trader** | Trades cards and Pokémon |
| **Card Artist, Kid with a Binder, Card beggar** | Small encounters on the road |
| **Courier** | Brings your phone orders |

## People who don't like you

See [attackers and raids](GUIDES.md#attackers-and-raids).
'''
W_('PEOPLE.md', o)
print('empire', len(fee), 'events', {k: len(v) for k, v in ev.items()}, 'achievements', len(rows))
