"""Writes pages.pak and photos.pak (format read by Pages.kt).

usage: pack.py WORKDIR ASSETS
"""
import json, os, struct, sys, zlib

W, A = sys.argv[1].rstrip('/') + '/', sys.argv[2].rstrip('/') + '/'
labels = [l.rstrip('\n').split('\t') for l in open(A + 'labels.tsv', encoding='utf-8')]
ids = json.load(open(W + 'ids.json'))['ids']
pick = json.load(open(W + 'pick.json'))['photos']
text = json.load(open(W + 'text.json', encoding='utf-8'))
bloom = {b['s']: b['m'] for b in map(json.loads, open(W + 'bloom.jsonl'))}
taxa = {t['id']: t for t in map(json.loads, open(W + 'taxa.jsonl'))}


def write(path, records):
    head = 4 + 12 * len(records)
    table, blobs = [], []
    at = head
    for label, blob in records:
        table.append(struct.pack('<iii', label, at, len(blob)))
        blobs.append(blob)
        at += len(blob)
    with open(path, 'wb') as f:
        f.write(struct.pack('<i', len(records)) + b''.join(table) + b''.join(blobs))
    print(path, len(records), 'records', os.path.getsize(path) // 1_000_000, 'MB')


pages, photos = [], []
for i, f in enumerate(labels):
    if f[0] != '1':
        continue
    sci = f[1]
    page = dict(text.get(sci, {}))
    if sci in bloom and sum(bloom[sci]):
        page['m'] = bloom[sci]
    if page:
        pages.append((i, zlib.compress(json.dumps(page, ensure_ascii=False, separators=(',', ':')).encode(), 9)))
    if sci in pick:
        got = []
        for k, (_, _, credit) in enumerate(taxa.get(ids[sci], {}).get('photos', [])[:pick[sci]]):
            path = f'{W}photos/{ids[sci]}_{k}.jpg'
            if os.path.exists(path):
                c = credit.encode()[:200]
                jpg = open(path, 'rb').read()
                got.append(struct.pack('<H', len(c)) + c + struct.pack('<i', len(jpg)) + jpg)
        if got:
            photos.append((i, bytes([len(got)]) + b''.join(got)))
write(A + 'pages.pak', pages)
write(A + 'photos.pak', photos)
