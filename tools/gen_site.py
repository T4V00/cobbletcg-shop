"""Builds the documentation website from docs/*.md into ../docs-site (branch gh-pages). Run: python -X utf8 tools/gen_site.py"""
import html, json, pathlib, re, shutil, struct
R = pathlib.Path(__file__).resolve().parent.parent
D, OUT = R / 'docs', R.parent / 'docs-site'
TEX = R / 'common/src/main/resources/assets/tcgshop/textures/item'
L = json.load(open(R / 'common/src/main/resources/assets/tcgshop/lang/en_us.json', encoding='utf-8'))
GH = 'https://github.com/T4V00/'
JAR = {'api_fabric': GH + 'masterball-api/releases/download/v1.2.2/masterball-traders-api-1.2.2.jar',
       'api_neo': GH + 'masterball-api/releases/download/v1.2.2/masterball-traders-api-neoforge-1.2.2.jar',
       'mod_fabric': GH + 'cobbletcg-shop/releases/download/v2.7.3/masterball-traders-2.7.3.jar',
       'mod_neo': GH + 'cobbletcg-shop/releases/download/v2.7.3/masterball-traders-neoforge-2.7.3.jar'}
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
BTN = f'''<div class="get"><h2 id="download">CurseForge can't download the API?</h2><p>The mod does not start without <strong>MasterBall Traders API</strong>. Click your loader, the file downloads at once. Then put it in your <code>mods</code> folder.</p>
<div class="btns"><a class="btn" href="{JAR['api_fabric']}"><b>Download</b><span>API for Fabric</span></a><a class="btn" href="{JAR['api_neo']}"><b>Download</b><span>API for NeoForge</span></a></div>
<p class="also">And the mod itself: <a href="{JAR['mod_fabric']}">Fabric</a> · <a href="{JAR['mod_neo']}">NeoForge</a></p></div>'''
groups = []
for p in PAGES:
    if p[3] not in groups: groups.append(p[3])
def nav(cur):
    s = f'<a class="home{" on" if cur == "index" else ""}" href="index.html">Home</a>'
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
<a class="top" href="install.html">Download</a><a class="top gh" href="{GH}cobbletcg-shop">GitHub</a><button id="theme" aria-label="Change theme">◐</button></header>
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
home = f'''<section class="hero"><img src="images/shop_classic.jpg" alt="A decorated card shop with card walls, glass cases and stands"><div><p class="kick">Version 2.7.3 · Minecraft 1.21.1 · Fabric and NeoForge</p><h1>Open your own Pokémon card shop</h1><p>The complete guide to MasterBall Traders Co.: items, prices, progression, story and answers.</p><p><a class="btn s" href="getting-started.html"><b>Getting started</b></a> <a class="btn s alt" href="install.html"><b>Install</b></a></p></div></section>
{BTN}''' + VID + gal + ''.join(f'<h2 id="{slug(g)}">{g}</h2>{cards(g)}' for g in groups) + f'<p class="foot">Fan-made project, not affiliated with Nintendo or The Pokémon Company. Made with the help of Claude (Anthropic). Found a mistake? <a href="{GH}cobbletcg-shop/issues">Tell us on GitHub</a>.</p>'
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
