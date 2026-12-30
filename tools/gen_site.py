"""Builds the documentation website from docs/*.md into ../docs-site (branch gh-pages). Run: python -X utf8 tools/gen_site.py"""
import datetime, html, json, pathlib, re, shutil, struct
R = pathlib.Path(__file__).resolve().parent.parent
D, OUT = R / 'docs', R.parent / 'docs-site'
TEX = R / 'common/src/main/resources/assets/tcgshop/textures/item'
L = json.load(open(R / 'common/src/main/resources/assets/tcgshop/lang/en_us.json', encoding='utf-8'))
GH = 'https://github.com/T4V00/'
JAR = {'api_fabric': GH + 'masterball-api/releases/download/v1.2.2/masterball-traders-api-1.2.2.jar',
       'api_neo': GH + 'masterball-api/releases/download/v1.2.2/masterball-traders-api-neoforge-1.2.2.jar',
       'mod_fabric': GH + 'cobbletcg-shop/releases/download/v2.8.0/masterball-traders-2.8.0.jar',
       'mod_neo': GH + 'cobbletcg-shop/releases/download/v2.8.0/masterball-traders-neoforge-2.8.0.jar'}
OUT.mkdir(exist_ok=True); (OUT / 'icons').mkdir(exist_ok=True); (OUT / 'images').mkdir(exist_ok=True)
slug = lambda t: re.sub(r'[^\w\- ]', '', re.sub(r'<[^>]+>|\*', '', html.unescape(t)).lower()).strip().replace(' ', '-')
IC3 = R / 'tools/site/icons3d'   # blocks with only a 3D model, drawn by gen_block_icons.py
icon = {}
for k, v in L.items():
    m = re.fullmatch(r'(item|block)\.tcgshop\.([a-z0-9_]+)', k)
    if m and (IC3 / f'{m[2]}.png').exists(): icon[html.escape(v, quote=False)] = m[2]
    elif m and (TEX / f'{m[2]}.png').exists():
        b = (TEX / f'{m[2]}.png').read_bytes(); w, h = struct.unpack('>II', b[16:24])
        if w == h: icon[html.escape(v, quote=False)] = m[2]
def ic(i, c='ico'):
    d3 = c == 'ico' and (IC3 / f'{i}.png').exists() or not (TEX / f'{i}.png').exists()
    if d3: shutil.copy(IC3 / f'{i}.png', OUT / 'icons' / f'3d_{i}.png'); return f'<img class="{c} d3" src="icons/3d_{i}.png" alt="" loading="lazy">'
    shutil.copy(TEX / f'{i}.png', OUT / 'icons'); return f'<img class="{c}" src="icons/{i}.png" alt="">'

# (file, title, icon, group, one line, markdown source, wide)
G = (D / 'GUIDES.md').read_text(encoding='utf-8')
sec = {m[0]: m[1] for m in re.findall(r'^## (.+?)\n(.*?)(?=^## |\Z)', G, re.S | re.M)}
GUIDE = {'Your shop': ('shop', 'cash_register', 'Tiers, upgrades and ready-made shops'), 'Customers, staff and thieves': ('customers', 'closing_bell', 'Haggling, hiring and catching thieves'),
 'The phone': ('phone', 'tcg_phone', 'Tiers, orders and calls'), 'Cards, packs and binders': ('cards', 'personal_binder', 'Opening, collecting and trading'), 'Grading': ('grading', 'grade_pliers', 'How a card gets its grade'),
 'TCG duels': ('duels', 'tcg_badge_case', 'Decks, formats and the League'), 'The 15 TCG Gyms': ('gyms', 'tcg_badge_fire', 'Badges, leaders and rewards'), 'The TCG Tower': ('tower', 'tower_map', 'Five floors and a vault'),
 'Village card shops': ('village-shops', 'loyalty_card', 'Events, loyalty and stealing'), 'Partners': ('partners', 'basic_phone', 'Calls, gifts and rewards'), 'Attackers and raids': ('raids', 'tcg_badge_dark', 'Who attacks and how to stop them'),
 'Neighbors': ('neighbors', 'membership_card', 'The people around you'), 'Buildings you can buy': ('buildings', 'plan_cafe', 'Raise your own town'), 'Create': ('create', 'plan_windmill', 'Doors, gates and windmills'),
 'Cobblemon': ('cobblemon', 'ball_bandolier', 'Cards from catches, helpers and Hard Mode'), 'Late game: the Empire': ('late-game', 'mansion_key', 'What opens at 100 million'), 'Controller': ('controller', 'manager_goggles', 'Play with a gamepad')}
assert set(GUIDE) == set(sec), set(GUIDE) ^ set(sec)
rd = lambda f: (D / f).read_text(encoding='utf-8')
PAGES = [('install', 'Install', 'repair_kit', 'Start here', 'Downloads, requirements and servers', rd('INSTALL.md')),
 ('getting-started', 'Getting started', 'general_binder', 'Start here', 'Your first hour, step by step', rd('GETTING_STARTED.md')),
 ('faq', 'Questions and answers', 'mystery_box', 'Start here', 'Problems, fixes and common questions', rd('FAQ.md')),
 ('story', 'Story, no spoilers', 'delivery_sheet', 'Story and progress', 'What it is about and how it works', rd('STORY.md')),
 ('progression', 'Progression', 'tcg_gym_map', 'Story and progress', 'Six chapters, every objective and reward', rd('PROGRESSION.md')),
 ('achievements', 'Achievements', 'ultimate_crown', 'Story and progress', 'Every achievement that is not a secret', rd('ACHIEVEMENTS.md')),
 ('story-spoilers', 'Story with spoilers', 'tcg_badge_psychic', 'Story and progress', 'The whole plot and the ending', rd('STORY_SPOILERS.md'))]
PAGES += [(f, n, i, 'Guides', d, f'# {n}\n{sec[n]}') for n, (f, i, d) in GUIDE.items()]
PAGES += [('items', 'Items', 'collectors_vault', 'Reference', 'Every item, price and recipe', rd('ITEMS.md')), ('people', 'People', 'leader', 'Reference', 'Partners, neighbors and visitors', rd('PEOPLE.md')),
 ('events', 'Shop events', 'closing_bell', 'Reference', 'What can happen in your shop', rd('EVENTS.md')), ('empire', 'The Empire', 'mansion_key', 'Reference', 'Every late-game system, explained', rd('EMPIRE.md')),
 ('config', 'Config and commands', 'ground_leveler', 'Reference', 'Files, keys and commands', rd('CONFIG_AND_COMMANDS.md'))]
PAGES = [(f, n, i if (TEX / f'{i}.png').exists() else 'membership_card', g, d, s) for f, n, i, g, d, s in PAGES]
FILE = {'INSTALL.md': 'install', 'GETTING_STARTED.md': 'getting-started', 'ITEMS.md': 'items', 'PROGRESSION.md': 'progression', 'STORY.md': 'story', 'STORY_SPOILERS.md': 'story-spoilers', 'FAQ.md': 'faq',
 'CONFIG_AND_COMMANDS.md': 'config', 'EMPIRE.md': 'empire', 'EVENTS.md': 'events', 'ACHIEVEMENTS.md': 'achievements', 'PEOPLE.md': 'people', 'README.md': 'index'}
GS = {slug(n): f for n, (f, i, d) in GUIDE.items()}
def href(u):
    m = re.match(r'([A-Z_]+\.md)?(#.*)?$', u)
    if not m or not m[1]: return u
    if m[1] == 'GUIDES.md': return GS[m[2][1:]] + '.html' if m[2] else 'index.html#guides'
    return FILE[m[1]] + '.html' + (m[2] or '')
def inline(t):
    code = []
    t = re.sub(r'`([^`]+)`', lambda m: code.append(html.escape(m[1])) or f'\0{len(code) - 1}\0', t)
    t = html.escape(t, quote=False)
    def a(m):
        u = href(m[2]); dl = ' class="dl"' if u.endswith('.jar') else ''
        return f'<a{dl} href="{u}">{m[1].replace("⬇ ", "")}</a>'
    t = re.sub(r'\[([^\]]+)\]\(([^)]+)\)', a, t)
    t = re.sub(r'\*\*(.+?)\*\*', r'<strong>\1</strong>', t); t = re.sub(r'(?<!\*)\*([^*]+)\*(?!\*)', r'<em>\1</em>', t)
    return re.sub('\0(\\d+)\0', lambda m: f'<code>{code[int(m[1])]}</code>', t)
def md(src, page):
    out, toc, ls, i, seen = [], [], src.split('\n'), 0, set()
    while i < len(ls):
        l = ls[i]
        if not l.strip(): i += 1; continue
        m = re.match(r'(#{1,4}) (.+)', l)
        if m:
            n, t = len(m[1]), inline(m[2]); s = slug(t)
            while s in seen: s += '-2'
            seen.add(s)
            if n in (2, 3): toc.append((n, s, re.sub('<[^>]+>', '', t)))
            out.append(f'<h1>{t}</h1>' if n == 1 else f'<h{n} id="{s}"><a class="anchor" href="#{s}">{t}</a></h{n}>'); i += 1; continue
        if l.startswith('```'):
            j = i + 1
            while not ls[j].startswith('```'): j += 1
            out.append('<pre><code>' + html.escape('\n'.join(ls[i + 1:j])) + '</code></pre>'); i = j + 1; continue
        if l.startswith('<'):
            m = re.match(r'<details><summary><b>(.+?)</b></summary>', l)
            out.append(f'<details class="spoiler"><summary>{inline(m[1])}</summary><div>' if m else l.replace('</details>', '</div></details>')); i += 1; continue
        if re.match(r'\s*\|', l):
            rows = []
            while i < len(ls) and re.match(r'\s*\|', ls[i]): rows.append([c.strip() for c in ls[i].strip().strip('|').split('|')] if ls[i].count('|') > 1 else []); i += 1
            head, body = rows[0], rows[2:]; h = [inline(c) for c in head]
            nums = [sum(bool(re.match(r'[\d,]+( \(|$)|-$', r[k])) for r in body if k < len(r)) > len(body) / 2 for k in range(len(head))]
            def cell(k, c, row):
                t = inline(c); lab = f' data-l="{html.escape(re.sub("<[^>]+>", "", h[k]))}"' if k < len(h) and h[k] else ''
                if k == 0 and page in ('items', 'shop', 'gyms'):
                    nm = re.sub('<[^>]+>', '', t); p = ic(icon[nm]) if nm in icon else '<span class="ico none"></span>'
                    if page == 'items': t = f'<span class="it">{p}{t}</span>'
                num = ' class="num"' if k < len(nums) and nums[k] else ''
                return f'<td{lab}{num}>{t}</td>'
            w = len(head); th = '' if not any(head) else '<thead><tr>' + ''.join(f'<th class=num>{c}</th>' if nums[k] else f'<th>{c}</th>' for k, c in enumerate(h)) + '</tr></thead>'
            out.append(f'<div class="tw"><table>{th}<tbody>' + ''.join('<tr>' + ''.join(cell(k, c, r) for k, c in enumerate((r + [''] * w)[:w])) + '</tr>' for r in body) + '</tbody></table></div>'); continue
        m = re.match(r'(\d+\.|-) ', l)
        if m:
            tag = 'ul' if m[1] == '-' else 'ol'; items = []
            while i < len(ls) and (re.match(r'(\d+\.|-) ', ls[i]) or (ls[i].startswith('   ')) or (not ls[i].strip() and i + 1 < len(ls) and ls[i + 1].startswith('   '))):
                m = re.match(r'(\d+\.|-) (.*)', ls[i])
                if m: items.append([m[2]])
                else: items[-1].append(ls[i].strip())
                i += 1
            def li(it):
                rest = '\n'.join(it[1:]).strip()
                return f'<li>{inline(it[0])}' + (md(rest, page)[0] if rest else '') + '</li>'
            out.append(f'<{tag}>' + ''.join(map(li, items)) + f'</{tag}>'); continue
        if l.startswith('>'):
            q = []
            while i < len(ls) and ls[i].startswith('>'): q.append(ls[i][1:].strip()); i += 1
            out.append('<div class="note">' + md('\n'.join(re.sub(r'^# ', '### ', x) for x in q), 'note')[0] + '</div>'); continue
        p = []
        while i < len(ls) and ls[i].strip() and not re.match(r'#|\||>|<|```|(\d+\.|-) ', ls[i]): p.append(ls[i]); i += 1
        if not p: p = [l]; i += 1
        out.append('<p>' + inline(' ').strip() + '<br>'.join(inline(x) for x in p) + '</p>' if re.match(r'\*\*[^*]+\*\*$', p[0]) else f'<p>{inline(" ".join(p))}</p>')
    return '\n'.join(out), toc
KOFI = 'https://ko-fi.com/t4v0_'
CUP = '<svg class="cup" viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="M3 8h13v7a5 5 0 0 1-5 5H8a5 5 0 0 1-5-5z" fill="currentColor"/><path d="M16 9.5h1.8a2.7 2.7 0 0 1 0 5.4H16" fill="none" stroke="currentColor" stroke-width="2"/><path d="M9.5 17.2c-2-1.4-3.3-2.5-3.3-4a1.8 1.8 0 0 1 3.3-1 1.8 1.8 0 0 1 3.3 1c0 1.5-1.3 2.6-3.3 4z" fill="#e2364a"/><path d="M7 5.5c-1-1.2 1-1.8 0-3M11.5 5.5c-1-1.2 1-1.8 0-3" fill="none" stroke="currentColor" stroke-width="1.6" stroke-linecap="round"/></svg>'
# Every version on GitHub: version, tag, release date, API it needs, one line. Older than 1.1.0: Fabric only, API attached to the same release.
VERS = [('2.8.0', 'v2.8.0', '2026-12-30', '1.2.2', 'Several saved decks and drafts, and a clear on/off switch for the story.'),
 ('2.7.3', 'v2.7.3', '2026-12-24', '1.2.2', 'Pokémon battles against people fixed, and real call status.'),
 ('2.7.0', 'v2.7.0', '2026-12-23', '1.2.2', 'The big one: towns, raids, the story, partners, gyms and the new tower.'),
 ('1.4.1', 'v1.4.1', '2026-12-08', '0.4.1', 'The version most people have from CurseForge.'),
 ('1.4.0', 'v1.4.0', '2026-11-30', '0.4.0', 'Much better performance, and up to four Customer\'s Halls per shop.'),
 ('1.1.0', 'v1.1.0', '2026-11-27', '0.3.0', 'First version for NeoForge.'),
 ('1.0.1', 'v1.0.1-hotfix', '2026-11-24', '0.2.1', 'Fixes for 1.0.0.'), ('1.0.0', 'v1.0.0', '2026-11-24', '0.2.0', 'First full version.'), ('0.9.0', 'v0.9.0', '2026-11-22', '0.1.0', 'First public test version.')]
def vfiles(v, tag, api, neo):
    x = '-neoforge' if neo else ''
    base = GH + (f'masterball-api/releases/download/v{api}/' if tuple(map(int, api.split('.'))) >= (0, 3, 0) else f'cobbletcg-shop/releases/download/{tag}/')
    return [GH + f'cobbletcg-shop/releases/download/{tag}/masterball-traders{x}-{v}.jar', base + f'masterball-traders-api{x}-{api}.jar']
day = lambda d: (lambda x: f'{x:%B} {x.day}, {x.year}')(datetime.date.fromisoformat(d))
VJS = [{'v': v, 'd': day(d), 'api': a, 'n': n, 'url': GH + f'cobbletcg-shop/releases/tag/{t}', 'fabric': vfiles(v, t, a, 0), 'neoforge': vfiles(v, t, a, 1) if tuple(map(int, v.split('.'))) >= (1, 1, 0) else None} for v, t, d, a, n in VERS]
NEW = VJS[0]
def picker():
    f = NEW['fabric']; o = ''.join(f'<option value="{i}">{x["v"]} · {x["d"]}{" · newest" if not i else ""}</option>' for i, x in enumerate(VJS))
    return f'''<section class="get" id="download"><h2>Download</h2><p>The mod needs two files: the mod and its API. One click downloads both, and the API is always the one that fits the version you pick.</p>
<div class="pick"><label for="ver">Version and release date</label><select id="ver">{o}</select>
<fieldset><legend>Your loader</legend><label><input type="radio" name="ld" value="fabric" checked><span>Fabric</span></label><label><input type="radio" name="ld" value="neoforge"><span>NeoForge</span></label></fieldset></div>
<p id="vn" aria-live="polite">{NEW['n']}</p>
<button class="btn" id="dl"><b>Download 2 files</b><span id="dls">Mod {NEW['v']} + API {NEW['api']}, for Fabric</span></button>
<p id="after" aria-live="polite" hidden></p>
<p class="also">Or one at a time: <a id="f0" href="{f[0]}">the mod</a> · <a id="f1" href="{f[1]}">the API</a> · <a id="rel" href="{NEW['url']}">what changed</a></p>
<p class="also">Put both in your <code>mods</code> folder and delete the old ones. You also need Cobblemon, CobbleDollars and, on Fabric, Fabric API: see <a href="install.html">Install</a>. Back up your world before changing version.</p>
<script type="application/json" id="vers">{json.dumps(VJS, ensure_ascii=False)}</script></section>'''
BTN = picker()
groups = []
for p in PAGES:
    if p[3] not in groups: groups.append(p[3])
def nav(cur):
    s = f'<a class="home{" on" if cur == "index" else ""}" href="index.html">Home</a><a href="index.html#new">{ic("mystery_box")}What\'s new</a><a href="index.html#note">{ic("guest_book") if (TEX / "guest_book.png").exists() else ic("delivery_sheet")}A note from me</a>'
    for g in groups:
        s += f'<h4>{g}</h4>' + ''.join(f'<a href="{f}.html"{" class=on aria-current=page" if f == cur else ""}>{ic(i)}{n}</a>' for f, n, i, gg, d, x in PAGES if gg == g)
    return s
def shell(cur, title, desc, body, toc=(), wide=False):
    t = ''.join(f'<a class="l{n}" href="#{s}">{x}</a>' for n, s, x in toc) if len(toc) > 2 else ''
    return f'''<!doctype html>
<html lang="en"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>{html.escape(title)}</title><meta name="description" content="{html.escape(desc)}">
<meta property="og:title" content="{html.escape(title)}"><meta property="og:description" content="{html.escape(desc)}"><meta property="og:image" content="https://t4v00.github.io/cobbletcg-shop/images/shop_classic.jpg">
<link rel="icon" href="icons/general_binder.png"><link rel="stylesheet" href="style.css">
<script>try{{var t=localStorage.getItem('theme');if(t)document.documentElement.dataset.theme=t}}catch(e){{}}</script></head>
<body class="p-{cur}"><a class="skip" href="#main">Skip to content</a>
<header><button id="menu" aria-label="Menu" aria-expanded="false">☰</button><a class="brand" href="index.html">{ic('general_binder')}<span>MasterBall Traders Co.</span></a>
<div class="search"><input id="q" type="search" placeholder="Search the docs" aria-label="Search the docs" autocomplete="off"><div id="res" hidden></div></div>
<a class="top" href="index.html#download">Download</a><a class="kofi" href="{KOFI}" target="_blank" rel="noopener" title="Buy me a coffee on Ko-fi">{CUP}<span>Buy me a coffee</span></a><a class="top gh" href="{GH}cobbletcg-shop">GitHub</a><button id="theme" aria-label="Change theme">◐</button></header>
<div class="wrap"><nav id="nav" aria-label="Pages">{nav(cur)}</nav><main id="main"{' class="wide"' if wide else ''}>{body}</main>{f'<aside aria-label="On this page"><h4>On this page</h4>{t}</aside>' if t else ''}</div>
<script src="search.js" defer></script><script src="app.js" defer></script></body></html>'''
idx = []
for k, (f, n, i, g, d, src) in enumerate(PAGES):
    if f == 'install': src = re.sub(r"## ⚠️ CurseForge.*?(?=> Use the API)", '', src, flags=re.S)
    body, toc = md(src, f)
    if f == 'items': body = re.sub(r'<p><a href="#recipes">.*?</p>', '<input id="filter" type="search" placeholder="Filter items" aria-label="Filter items">', body, count=1)
    h1 = f'<div class="head">{ic(i, "big")}<div><p class="kick">{g}</p>' + re.search(r'<h1>.*?</h1>', body)[0] + '</div></div>'
    body = re.sub(r'<h1>.*?</h1>', lambda m: h1 + (BTN if f == 'install' else ''), body, count=1)
    pn = ''
    if k: pn += f'<a href="{PAGES[k - 1][0]}.html"><small>Previous</small>{PAGES[k - 1][1]}</a>'
    if k + 1 < len(PAGES) : pn += f'<a class="next" href="{PAGES[k + 1][0]}.html"><small>Next</small>{PAGES[k + 1][1]}</a>'
    IMG = {'shop': 'shop_classic', 'items': 'shop_neon', 'cards': 'card_wall', 'getting-started': 'card_stand', 'progression': 'shop_lounge', 'empire': 'black_gold', 'achievements': 'pyramid', 'events': 'village_shop', 'story': 'partners_field', 'tower': 'tower', 'raids': 'raid', 'buildings': 'town', 'create': 'castle_gate', 'gyms': 'gym', 'cobblemon': 'dragon'}
    IMG = {**IMG, 'grading': 'pyramid', 'late-game': 'shop_lounge', 'packs': 'glass_case', 'market': 'glass_case', 'binders': 'neon_wall'}
    if f in IMG:
        body = body.replace('</div></div>', f'</div></div><img class="shot" src="images/{IMG[f]}.jpg" alt="{html.escape(n)} in the game" loading="lazy">', 1)
    (OUT / f'{f}.html').write_text(shell(f, f'{n} · MasterBall Traders Co.', d, body + f'<div class="pn">{pn}</div>', toc, f in ('items',)), encoding='utf-8', newline='\n')
    parts = re.split(r'<h[23] id="([^"]+)">(.*?)</h[23]>', body); tx = lambda s: re.sub(r'\s+', ' ', html.unescape(re.sub('<[^>]+>', ' ', s))).strip()
    if f == 'story-spoilers': idx.append([f, '', n, '', 'Spoilers: open the page to read it']); continue
    idx.append([f, '', n, '', tx(parts[0])[:900]])
    for a in range(1, len(parts), 3): idx.append([f, parts[a], n, tx(parts[a + 1]), tx(parts[a + 2])[:6000]])
cards = lambda g: '<div class="cards">' + ''.join(f'<a href="{f}.html">{ic(i, "big")}<b>{n}</b><span>{d}</span></a>' for f, n, i, gg, d, s in PAGES if gg == g) + '</div>'
GAL = [('card_wall', 'Card walls with prices'), ('glass_case', 'Glass case, stands and pedestal'), ('shop_neon_wide', 'RGB shop'), ('neon_wall', 'RGB card wall'), ('shop_lounge', 'Black and gold lounge'), ('pyramid', 'Card pyramid'), ('black_gold', 'Gallery and slab cabinet'), ('card_stand2', 'Card stands')]
VID = '''<h2 id="trailer">Trailer</h2><video class="vid" controls preload="none" playsinline poster="images/trailer.jpg" src="trailer.mp4"></video>'''
gal = '<h2 id="gallery">Shops made with the mod</h2><div class="gal">' + ''.join(f'<a href="images/{a}.jpg"><img src="images/{a}.jpg" alt="{b}" loading="lazy"><span>{b}</span></a>' for a, b in GAL) + '</div><p class="foot">Photos taken in the game with shaders. The card pictures are the optional official art, which the mod only downloads if you accept it.</p>'
def shot(f, t): return f'<img src="images/{f}.jpg" alt="{t}" loading="lazy">' if f else ''
NEWS = [('Your own town', 'town', ['Buy buildings and watch them being built: houses, shops, a clinic, a stadium, statues and more', 'Neighbors who live nearby and help you', 'Attackers and raids by Team Rocket and scalpers. You can turn them down or off', 'Create: automatic doors, a castle gate, a windmill and a clock tower']),
 ('A story, if you want it', 'partners_field', ['It starts with a call from the wrong number', 'Told in phone calls where you choose what to say', 'Pick a partner from the Pokémon world: calls, gifts and rewards', "Don't want it? Turn it off in <b>Settings &gt; Story</b> on the phone"]),
 ('Card duels', 'gym', ['A much stronger AI, best of 3 and more formats', '15 TCG Gyms with badges, and a new TCG Tower', 'Daily quests, weekly challenges and seasons', 'Thousands more cards you can play with']),
 ('Many more cards', 'card_wall', ['More than 26,000 cards from 221 sets', 'Elite Trainer Boxes, tins, bundles and collections', 'Shiny cards, coins, posters, trading, gifts and Wonder Pick', 'Official art is optional: the game asks you first']),
 ('Shops in the world', 'village_shop', ['Card shops near villages, with 30 designs, tournaments and exclusive packs', 'Three ready-made shops you can buy', 'Catch a Pokémon and get a card of it', 'Pack Challengers battle you for sealed packs']),
 ('Easier to play', 'shop_lounge', ['Six chapters of objectives that tell you what to do next', 'A phone with a home screen, folders, calls and night mode', 'Controller support, in the game and in every menu', 'Better performance and a lot of fixes'])]
news = '<section id="new"><h2>Everything new since 1.4.1</h2><p class="lead">CurseForge takes longer to approve new versions, so they come out here first. If you have 1.4.1 from CurseForge, all of this is new for you.</p><div class="news">' + ''.join(f'<article>{shot(i, "")}<div><h3>{t}</h3><ul>' + ''.join(f'<li>{x}</li>' for x in l) + '</ul></div></article>' for t, i, l in NEWS) + f'</div><p><a href="{GH}cobbletcg-shop/releases">Read every change, version by version</a></p></section>'
decks = f'''<section class="hot" id="decks"><div><p class="tag">New in 2.8.0</p><h2>Save several decks</h2><p>Build as many as <mark>20 decks for each format</mark>, give them a name and <mark>switch with one click</mark>. Every player has their own, saved with the world, and the deck you already had stays.</p><p>Not finished? Save it as a draft and go on later.</p><p><a href="duels.html">How duels work</a></p></div><a href="images/decks.jpg">{shot('decks', 'The deck editor on the phone, with three saved decks: Fire rush, Metal wall and Gym team')}</a></section>'''
coffee = f'<a class="btn s coffee" href="{KOFI}" target="_blank" rel="noopener"><b>{CUP}Buy me a coffee</b></a>'
note = f'''<section class="me" id="note"><h2>A note from me</h2>
<p>If you have played the mod, thank you. If you haven't, thank you anyway for being curious enough to open this page.</p>
<p>I want to be honest about something. <strong>Most of this mod, not to say all of it, is made with AI.</strong> I know that is very controversial, and that for many of you it is a deal breaker. I understand, and I'm sorry. I do what I can to find the time to learn to code. But I really wanted a mod like this to exist so I could play it with my friends, and that is why I used the help of AI.</p>
<p>I never meant to steal anyone's art, or to stop supporting artists. This is just a way to bring cards that exist in real life into Minecraft, because I want to play with my friends, and we have had a great time. We are on our second playthrough now, trying to finish the mod 100% with all its missions. That is also how we test it ourselves.</p>
<p>The story mode was an idea that came up between friends. I liked it, so we added it. If you don't like it, or it feels unnecessary to you, you can turn it off in the settings.</p>
<p>I'm not here to debate, or to defend the indefensible. People are right to be angry about the amount of AI slop mods out there. But please believe me when I say that I have been checking the code the AI writes. I do my best to verify absolutely everything that is added and removed, and every error, and to know everything the AI does and creates. I want you to play without problems, and I don't want an AI to be what fully controls something that many people are going to use.</p>
<p>Thank you for your patience with that, for the support, and for continuing to play. If you have constructive criticism, <a href="{GH}cobbletcg-shop/issues">let me know</a>, so I can keep updating the mod. The idea is just to have fun and have a good time, alone or with friends.</p>
<p class="sign">T4V0</p>
<p class="give">{coffee}<span>The mod is free. If you liked it and want to help, you can leave me a tip on Ko-fi.</span></p></section>'''
home = f'''<section class="hero"><img src="images/shop_classic.jpg" alt="A decorated card shop with card walls, glass cases and stands"><div><p class="kick">Version {NEW['v']} · {NEW['d']} · Minecraft 1.21.1 · Fabric and NeoForge</p><h1>Open your own Pokémon card shop</h1><p>Sell packs, hunt rare cards, build decks and grow a town, in Minecraft with Cobblemon.</p><p class="acts"><a class="btn s" href="#download"><b>Download {NEW['v']}</b></a><a class="btn s alt" href="#new"><b>What's new</b></a>{coffee}</p></div></section>
{decks}{BTN}{news}''' + VID + gal + note + ''.join(f'<h2 id="{slug(g)}">{g}</h2>{cards(g)}' for g in groups) + f'<p class="foot">Fan-made project, not affiliated with Nintendo or The Pokémon Company. Made with the help of Claude (Anthropic). Found a mistake? <a href="{GH}cobbletcg-shop/issues">Tell us on GitHub</a>.</p>'
(OUT / 'index.html').write_text(shell('index', 'MasterBall Traders Co. documentation', 'Items, guides, progression, story and answers for the MasterBall Traders Co. Minecraft mod', home, (), True), encoding='utf-8', newline='\n')
(OUT / 'search.js').write_text('window.IDX=' + json.dumps(idx, ensure_ascii=False, separators=(',', ':')), encoding='utf-8', newline='\n')
for f in ('style.css', 'app.js'): shutil.copy(R / 'tools/site' / f, OUT)
for f in (D / 'images').glob('*.jpg'): shutil.copy(f, OUT / 'images')
shutil.copy(R.parent / 'release-2.7.0/trailer-web.mp4', OUT / 'trailer.mp4')
(OUT / '.nojekyll').write_text('')
ids = {p.name: set(re.findall(r'id="([^"]+)"', p.read_text(encoding='utf-8'))) for p in OUT.glob('*.html')}; bad = []
for p in OUT.glob('*.html'):
    for u in re.findall(r'(?:href|src)="([^"]+)"', p.read_text(encoding='utf-8')):
        if u.startswith('http'): continue
        f, _, a = u.partition('#'); f = f or p.name
        if not (OUT / f).exists() or (a and a not in ids.get(f, ())): bad.append((p.name, u))
print(len(PAGES) + 1, 'pages, broken links:', bad)
