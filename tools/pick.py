"""Chooses which species get bundled photos and flowering records.

usage: pick.py WORKDIR ASSETS
"""
import json, re, struct, sys, collections

W, A = sys.argv[1].rstrip('/') + '/', sys.argv[2].rstrip('/') + '/'
labels = [l.rstrip('\n').split('\t') for l in open(A + 'labels.tsv', encoding='utf-8')]
order = json.load(open(W + 'ids.json'))['order']          # commonest first
src = A.replace('assets/', 'java/com/plantlens/')
named = set()
for f in ('Facts.kt', 'LookAlikes.kt'):
    for chunk in re.findall(r'"([A-Z][a-z]+(?: [a-z-]+)?(?:, [A-Z][a-z]+(?: [a-z-]+)?)*),? ?"', open(src + f, encoding='utf-8').read().split('val TREES')[0]):
        named.update(x.strip() for x in chunk.split(','))
risky = [s for s in order if s in named or s.split()[0] in named]

d = open(A + 'geo.bin', 'rb').read()
p = 0


def rd(f):
    global p
    v = struct.unpack_from(f, d, p)
    p += struct.calcsize(f)
    return v


around = set()
for _ in range(rd('<i')[0]):
    s, w, n, e = rd('<4f')
    seasonal = rd('<b')[0] == 1
    tables = [rd('<%dH' % (2 * rd('<i')[0])) for _ in range(5 if seasonal else 1)]
    for _ in range(2):
        rd('<%dH' % rd('<i')[0])
    if seasonal:   # the detailed cells, where the app's users mostly are
        for t in tables:
            pairs = sorted(zip(t[1::2], t[0::2]), reverse=True)[:60]
            around.update(labels[i][1] for _, i in pairs)

# photos: three for anything dangerous or mistaken for something dangerous, two for the commonest
risky_top = risky[:700]
photos = {s: 2 for s in order[:2200]}
photos.update({s: 3 for s in risky_top})
bloom = [s for s in order if s in around or s in set(risky_top[:250])][:2000]
json.dump({'photos': photos, 'bloom': bloom}, open(W + 'pick.json', 'w'))
print('photos for', len(photos), 'species,', sum(photos.values()), 'pictures; dangerous-related', len(risky), '; bloom for', len(bloom), 'of', len(around))
