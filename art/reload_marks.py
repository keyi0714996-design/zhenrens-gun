"""Index pickup and seat times in each installed SBW clip, including drum variants.
Only numeric landmarks and clip names are packaged. Animation stays with its owner."""
import json
from pathlib import Path
from zipfile import ZipFile


def landmarks(clip):
    length = clip['animation_length']
    bones = clip['bones']
    track = next((bones[b]['position'] for b in ('magazine_pos', 'mag', 'magazine')
                  if isinstance(bones.get(b, {}).get('position'), dict)), None)
    if not track:
        return None
    points = []
    for key, value in track.items():
        if isinstance(value, dict):
            value = value.get('post', value.get('pre'))
        points.append((float(key), value))
    points.sort()
    # Last frame at pocket depth before the fresh mag moves in. Prefer depth to
    # sideways swing: a tipped drum can swing further sideways on the way out.
    candidates = [(t, v) for t, v in points if 0 < t < length * .82]
    if not candidates:
        return None
    depth = max(-v[1] for _, v in candidates)
    def travel(v): return sum(x*x for x in v)
    if depth > 4:
        pickup = max(t for t, v in candidates if -v[1] >= depth - .15)
    else:
        furthest = max(travel(v) for _, v in candidates)
        if furthest < 4: return None
        pickup = max(t for t, v in candidates if travel(v) >= furthest * .99)
    seat = next((t for t, v in points if t > pickup and travel(v) < .12), None)
    if not seat: return None
    return pickup / length, seat / length


def generate(inputs, out):
    ids = {line.split('\t')[1] for line in (out/'magazine-index.tsv').read_text().splitlines()}
    rows = []
    foley = []
    for jar in inputs:
        with ZipFile(jar) as z:
            for key in sorted(ids):
                ns, gun = key.split(':')
                name = f'assets/{ns}/sbw/guns/{gun}.json'
                if name not in z.NameToInfo: continue
                resource = json.loads(z.read(name))
                path = resource['Model']['Animation'].replace(':','/',1)
                clips = json.loads(z.read('assets/'+path))['animations']
                for variant, clip in resource['Animation'].items():
                    if not variant.startswith(('ReloadNormal', 'ReloadEmpty')) or clip not in clips: continue
                    if variant == 'ReloadNormal':
                        sounds = [x.get('effect','') for _,x in sorted(clips[clip].get('sound_effects',{}).items(),key=lambda pair:float(pair[0])) if isinstance(x,dict)]
                        get = lambda part: next((x for x in sounds if part in x),'-')
                        foley.append('\t'.join((key,get('mag_out'),get('mag_in'))))
                    mark = landmarks(clips[clip])
                    if mark: rows.append(f'{key}\t{variant}\t{clip}\t{mark[0]:.8f}\t{mark[1]:.8f}')
    (out/'magazine-sounds.tsv').write_text('\n'.join(foley)+'\n',encoding='utf8')
    (out/'magazine-motion.tsv').write_text('\n'.join(rows)+'\n',encoding='utf8')
