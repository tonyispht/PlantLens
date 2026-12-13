"""Downloads the openly licensed reference photos chosen by pick.py and shrinks them.

usage: photos.py WORKDIR
"""
import io, json, os, sys, urllib.request
from concurrent.futures import ThreadPoolExecutor
from PIL import Image, ImageOps

W = sys.argv[1].rstrip('/') + '/'
ids = json.load(open(W + 'ids.json'))['ids']
pick = json.load(open(W + 'pick.json'))['photos']
taxa = {t['id']: t for t in map(json.loads, open(W + 'taxa.jsonl'))}
os.makedirs(W + 'photos', exist_ok=True)


def one(job):
    path, url = job
    if os.path.exists(path):
        return True
    for _ in range(3):
        try:
            raw = urllib.request.urlopen(urllib.request.Request(url, headers={'User-Agent': 'PlantLensBuild/0.6'}), timeout=60).read()
            im = ImageOps.exif_transpose(Image.open(io.BytesIO(raw))).convert('RGB')
            side = min(im.size)
            im = im.crop(((im.width - side) // 2, (im.height - side) // 2, (im.width + side) // 2, (im.height + side) // 2))
            im.resize((320, 320), Image.LANCZOS).save(path, 'JPEG', quality=45, optimize=True, progressive=True)
            return True
        except Exception as e:
            last = e
    print('failed', url, last)
    return False


jobs = []
for sci, n in pick.items():
    for k, (url, _, _) in enumerate(taxa.get(ids[sci], {}).get('photos', [])[:n]):
        jobs.append((f'{W}photos/{ids[sci]}_{k}.jpg', url))
print(len(jobs), 'photos', flush=True)
with ThreadPoolExecutor(8) as pool:
    for i, _ in enumerate(pool.map(one, jobs)):
        if i % 1000 == 0:
            print(i, flush=True)
print('done')
