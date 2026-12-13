"""Tops up reference photos for dangerous plants and their look-alikes.

The few curated taxon photos are sometimes not openly licensed, so this adds openly licensed
photos from research-grade observations. Run after pick.py and before photos.py.

usage: extra.py WORKDIR APP_JAVA_DIR
"""
import json, re, sys, time, urllib.request

W, J = sys.argv[1].rstrip('/') + '/', sys.argv[2].rstrip('/') + '/'
WANT = 3
ids = json.load(open(W + 'ids.json'))['ids']
pick = json.load(open(W + 'pick.json'))
taxa = {t['id']: t for t in map(json.loads, open(W + 'taxa.jsonl'))}

names = set()
for f in ('LookAlikes.kt', 'Facts.kt'):
    names |= set(re.findall(r'"([A-Z][a-z]+(?: [a-z-]+)?)"', open(J + f, encoding='utf-8').read()))
wanted = [s for s in pick['photos'] if s in names or s.split()[0] in names]
wanted += [n for n in names if n in ids and n not in pick['photos']]

added = 0
for sci in wanted:
    taxon = taxa.get(ids[sci])
    if not taxon or len(taxon['photos']) >= WANT:
        pick['photos'][sci] = max(pick['photos'].get(sci, 0), min(WANT, len(taxon['photos']) if taxon else 0))
        continue
    url = (f'https://api.inaturalist.org/v1/observations?taxon_id={ids[sci]}&photo_license=cc0,cc-by,cc-by-sa'
           '&quality_grade=research&order_by=votes&per_page=6')
    time.sleep(1.1)
    got = json.load(urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'PlantLensBuild/0.6'}), timeout=60))
    have = {p[0] for p in taxon['photos']}
    for obs in got['results']:
        if len(taxon['photos']) >= WANT:
            break
        photo = next((p for p in obs['photos'] if p.get('license_code') in ('cc0', 'cc-by', 'cc-by-sa')), None)
        if not photo:
            continue
        link = photo['url'].replace('/square.', '/medium.')
        if link not in have:
            taxon['photos'].append([link, photo['license_code'], photo['attribution']])
            added += 1
    pick['photos'][sci] = len(taxon['photos'][:WANT])

with open(W + 'taxa.jsonl', 'w') as f:
    f.writelines(json.dumps(t, ensure_ascii=False) + '\n' for t in taxa.values())
json.dump(pick, open(W + 'pick.json', 'w'))
print(len(wanted), 'plants checked,', added, 'photos added')
