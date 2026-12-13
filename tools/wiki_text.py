"""Pulls the sections PlantLens shows from an English Wikipedia multistream dump.

usage: wiki_text.py WORKDIR
WORKDIR holds enwiki.xml.bz2, index.txt.bz2, taxa.jsonl and ids.json. Writes text.json.
"""
import bz2, html, json, re, sys, urllib.parse
from multiprocessing import Pool
import mwparserfromhell

W = sys.argv[1].rstrip('/') + '/'

KINDS = [  # first match wins; subsections without a match stay with their parent
    ('x', r'toxic|poison|allerg|safety|adverse|health risk|phytotox'),
    ('u', r'\buses?\b|culinary|edib|food|cuisine|medic|pharmac|ethnobot|nutrition|economic|timber|wood|as a drug'),
    ('c', r'culture|cultural|symbol|folklore|myth|religio|in art|literature|popular media|heraldry|tradition'),
    ('y', r'histor|etymolog|discover|domestic|nomenclature|\bnames?\b'),
    ('h', r'distribution|habitat|ecology|range|occurrence'),
    ('d', r'description|morpholog|characteris|identification|appearance|growth'),
]
DROP = re.compile(r'references|external links|further reading|see also|notes|bibliography|sources|gallery|'
                  r'taxonom|phylogen|classification|citations|footnotes|genom|chemi|synonym|subspecies|cultivars|'
                  r'list of|species$|conservation', re.I)
LIMIT = {'s': 1400, 'd': 2200, 'h': 1400, 'u': 3000, 'x': 1400, 'c': 2000, 'y': 1800}

UNITS = {'km2': 'km²', 'm2': 'm²', 'C': '°C', 'F': '°F'}


def params(t):
    return [str(p.value).strip() for p in t.params if not p.showkey]


def template(t):
    name = str(t.name).strip().lower().replace('_', ' ')
    a = params(t)
    if name in ('convert', 'cvt') and len(a) >= 2:
        if len(a) >= 4 and a[1] in ('-', '–', 'to', 'and', 'or', 'by', 'x', '×'):
            join = {'-': '–', 'by': ' by ', 'x': ' × ', '×': ' × '}.get(a[1], a[1] if a[1] == '–' else f' {a[1]} ')
            return f'{a[0]}{join}{a[2]} {UNITS.get(a[3], a[3])}'
        return f'{a[0]} {UNITS.get(a[1], a[1])}'
    if name in ('lang', 'transliteration', 'translit') and len(a) >= 2:
        return a[1]
    if (name.startswith('lang-') or name in ('nowrap', 'small', 'em', 'linktext', 'keypress', 'visible anchor')) and a:
        return a[0]
    if name in ('native name', 'script') and len(a) >= 2:
        return a[1]
    if name == 'snd' or name == 'spaced ndash' or name == 'spnd':
        return ' – '
    if name in ('frac', 'fraction'):
        return '/'.join(a[-2:]) if len(a) > 1 else (f'1/{a[0]}' if a else '')
    if name in ('circa', 'c.'):
        return 'c. ' + (a[0] if a else '')
    return ''


def plain(wikitext):
    s = re.sub(r'<!--.*?-->', '', wikitext, flags=re.S)
    s = re.sub(r'<ref[^>/]*/>', '', s)
    s = re.sub(r'<ref[^>]*>.*?</ref>', '', s, flags=re.S | re.I)
    s = re.sub(r'<(gallery|timeline|math|score|imagemap)[^>]*>.*?</\1>', '', s, flags=re.S | re.I)
    s = re.sub(r'\{\|.*?\n\|\}', '', s, flags=re.S)
    code = mwparserfromhell.parse(s)
    for t in reversed(code.filter_templates(recursive=True)):
        try:
            code.replace(t, template(t))
        except ValueError:
            pass
    for link in reversed(code.filter_wikilinks(recursive=True)):
        if re.match(r'\s*(file|image|category|media)\s*:', str(link.title), re.I):
            try:
                code.remove(link)
            except ValueError:
                pass
    s = html.unescape(code.strip_code(normalize=True, collapse=True))
    s = s.replace('\xa0', ' ')
    s = re.sub(r'\(\s*[;,:]\s*', '(', s)
    s = re.sub(r'\(\s*\)', '', s)
    s = re.sub(r'[ \t]+', ' ', s)
    s = re.sub(r' ([,.;:)])', r'\1', s)
    lines = [l.strip(' *#:;') for l in s.split('\n')]
    return '\n'.join(l for l in lines if len(l) > 1 and not l.startswith(('|', '!', '{', '}', '__')))


def cut(text, limit):
    if len(text) <= limit:
        return text
    head = text[:limit]
    end = max(head.rfind('. '), head.rfind('.\n'))
    return head[:end + 1] if end > limit // 3 else head.rsplit(' ', 1)[0] + '…'


def kind_of(heading):
    h = heading.lower()
    for k, pattern in KINDS:
        if re.search(pattern, h):
            return k
    return None


def sections(wikitext):
    parts = re.split(r'^(={2,5})\s*(.*?)\s*\1\s*$', wikitext, flags=re.M)
    out = {'s': [plain(parts[0])]}
    stack = []   # (level, kind, dropped)
    for i in range(1, len(parts), 3):
        level, heading, body = len(parts[i]), plain(parts[i + 1]) or parts[i + 1], parts[i + 2]
        while stack and stack[-1][0] >= level:
            stack.pop()
        parent = stack[-1] if stack else (0, None, False)
        dropped = parent[2] or bool(DROP.search(heading))
        kind = kind_of(heading) or parent[1]
        stack.append((level, kind, dropped))
        if dropped or not kind:
            continue
        text = plain(body)
        if len(text) < 30:
            continue
        # Keep subheadings, so "uses in China" or "Native American" stays visible.
        if level > 2:
            text = f'{heading}: {text}'
        out.setdefault(kind, []).append(text)
    done = {k: cut('\n'.join(v).strip(), LIMIT[k]) for k, v in out.items()}
    bloom = re.compile(r'\b(flowers?|flowering|blooms?|blooming)\b[^.]*\b(January|February|March|April|May|June|July|'
                       r'August|September|October|November|December|spring|summer|autumn|fall|winter)\b')
    for sentence in re.split(r'(?<=\.)\s+', plain(wikitext)[:12000].replace('\n', ' ')):
        if len(sentence) < 220 and bloom.search(sentence):
            done['b'] = sentence
            break
    return {k: v for k, v in done.items() if v}


def is_plant(text):
    head = text[:6000].lower()
    if re.search(r'\{\{\s*(disambiguation|disambig|dab|hndis|species abbreviation|plant common name)', text.lower()):
        return False
    return bool(re.search(r'speciesbox|taxobox|\{\{\s*infraspeciesbox|hybridbox|plantae|\bplant\b|\btree\b|\bshrub\b|'
                          r'\bspecies\b|\bgenus\b|\bfern\b|\bmoss\b|\bgrass\b|\bherb\b', head))


def read_block(args):
    offset, end, titles = args
    with open(W + 'enwiki.xml.bz2', 'rb') as f:
        f.seek(offset)
        raw = f.read(end - offset) if end else f.read()
    xml = bz2.BZ2Decompressor().decompress(raw).decode('utf-8', 'replace')
    found = {}
    for page in xml.split('<page>')[1:]:
        title = html.unescape(page[page.find('<title>') + 7:page.find('</title>')])
        if title not in titles:
            continue
        red = re.search(r'<redirect title="(.*?)"', page)
        if red:
            found[title] = ('redirect', html.unescape(red.group(1)))
            continue
        m = re.search(r'<text[^>]*>(.*?)</text>', page, re.S)
        if m:
            text = html.unescape(m.group(1))
            found[title] = ('page', sections(text) if is_plant(text) else None)
    return found


def fetch(titles, offsets, ends, pool):
    blocks = {}
    for t in titles:
        if t in offsets:
            blocks.setdefault(offsets[t], set()).add(t)
    jobs = [(o, ends.get(o), ts) for o, ts in sorted(blocks.items())]
    out = {}
    for i, found in enumerate(pool.imap_unordered(read_block, jobs, chunksize=4)):
        out.update(found)
        if i % 1000 == 0:
            print(f'block {i}/{len(jobs)}', flush=True)
    return out


def main():
    ids = json.load(open(W + 'ids.json'))['ids']
    wiki = {}
    for line in open(W + 'taxa.jsonl'):
        t = json.loads(line)
        if t['wiki']:
            url = t['wiki'].split('/wiki/', 1)[-1]
            wiki[t['id']] = urllib.parse.unquote(url).replace('_', ' ').split('#')[0]

    def tidy(t):
        return t[:1].upper() + t[1:]

    species = {s: [tidy(t) for t in (wiki.get(i), s) if t] for s, i in ids.items()}
    genera = {g: [f'{g} (plant)', f'{g} (genus)', g] for g in {s.split()[0] for s in ids}}
    wanted = {t for c in list(species.values()) + list(genera.values()) for t in c}
    print(len(wanted), 'titles wanted', flush=True)

    offsets, order, everything = {}, set(), wanted
    redirect_index = {}
    with bz2.open(W + 'index.txt.bz2', 'rt', encoding='utf-8') as f:
        for line in f:
            off, _, title = line.rstrip('\n').split(':', 2)
            off = int(off)
            order.add(off)
            title = html.unescape(title)
            redirect_index[title] = off
    order = sorted(order)
    ends = {a: b for a, b in zip(order, order[1:])}
    offsets = redirect_index
    print(len(offsets), 'pages in the index', flush=True)

    with Pool(2) as pool:
        pages = fetch(wanted, offsets, ends, pool)
        for _ in range(2):   # follow redirects, twice at most
            targets = {tidy(v[1].split('#')[0]) for v in pages.values() if v[0] == 'redirect'} - set(pages)
            print(len(targets), 'redirect targets', flush=True)
            pages.update(fetch(targets, offsets, ends, pool))

    def resolve(title):
        for _ in range(3):
            v = pages.get(title)
            if not v:
                return None
            if v[0] == 'page':
                return (title, v[1]) if v[1] else None
            title = tidy(v[1].split('#')[0])
        return None

    result = {}
    for sci, candidates in species.items():
        genus = sci.split()[0]
        hit = next((r for r in map(resolve, candidates) if r), None)
        of_genus = False
        # A species whose title only redirects to its genus is a genus article.
        if hit and hit[0].split(' (')[0] == genus:
            of_genus = True
        if not hit:
            hit = next((r for r in map(resolve, genera[genus]) if r), None)
            of_genus = True
        if hit:
            result[sci] = dict(hit[1], w=hit[0], **({'g': True} if of_genus else {}))
    json.dump(result, open(W + 'text.json', 'w'), ensure_ascii=False)
    print(len(result), 'with text,', sum(1 for v in result.values() if not v.get('g')), 'about the species itself')


if __name__ == '__main__':
    main()
