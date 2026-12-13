"""Monthly counts of 'flowering' observations in North America from iNaturalist, about one request a second.

usage: bloom.py WORKDIR
"""
import json, os, sys, time, urllib.request

W = sys.argv[1].rstrip('/') + '/'
ids = json.load(open(W + 'ids.json'))['ids']
todo = json.load(open(W + 'pick.json'))['bloom']
out = W + 'bloom.jsonl'
have = {json.loads(l)['s'] for l in open(out)} if os.path.exists(out) else set()
with open(out, 'a') as f:
    for n, sci in enumerate(s for s in todo if s not in have):
        url = ('https://api.inaturalist.org/v1/observations/histogram?taxon_id=%d&term_id=12&term_value_id=13'
               '&date_field=observed&interval=month_of_year&verifiable=true&place_id=97394' % ids[sci])
        for attempt in range(6):
            try:
                req = urllib.request.Request(url, headers={'User-Agent': 'PlantLensBuild/0.6 (github.com/tonyispht/PlantLens)'})
                r = json.load(urllib.request.urlopen(req, timeout=60))['results']['month_of_year']
                break
            except Exception as e:
                print('retry', sci, e, flush=True)
                time.sleep(30 * (attempt + 1))
        else:
            continue
        f.write(json.dumps({'s': sci, 'm': [r.get(str(m), 0) for m in range(1, 13)]}) + '\n')
        f.flush()
        if n % 200 == 0:
            print(n, flush=True)
        time.sleep(1.0)
print('done')
