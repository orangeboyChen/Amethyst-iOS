"""Compare successful warm launches without printing addresses or login arguments."""
import collections
from pathlib import Path
import re
import sys


def measure(path):
    log = Path(path).read_text(errors='replace')
    if any(marker in log for marker in ('verified state links=', 'verified wall states=', 'verify=true')):
        raise ValueError('Disable cache verification before measuring startup')
    cursor = re.search(r'\[HOMELAB\] first cursor grab after ([\d.]+) s', log)
    if not cursor:
        raise ValueError('World input was never acquired')
    log = log[:cursor.start()]
    stages = {}
    last_sample = connect_sample = None
    warnings = collections.Counter()
    for line in log.splitlines():
        sample = re.match(r'\[TIMING\] ([\d.]+) ', line)
        if sample:
            last_sample = float(sample[1])
        if 'ConnectScreen]: Connecting to ' in line:
            connect_sample = last_sample
        if 'Unable to load model:' in line or 'Missing textures in model' in line:
            warnings[line.split(']: ', 1)[-1]] += 1
        time = re.search(r'\[(\d\d):(\d\d):(\d\d)(?:\.\d+)?\]', line)
        if not time:
            continue
        hour, minute, second = map(int, time.groups())
        for label, tag in [('renderer', 'OpenGL Renderer:'), ('reload', 'Reloading ResourceManager:'),
                           ('connect', 'ConnectScreen]: Connecting to ')]:
            if tag in line:
                if label in stages:
                    raise ValueError('Multiple reloads or connection attempts')
                stages[label] = hour * 3600 + minute * 60 + second
    def elapsed(start, end):
        return (stages[end] - stages[start]) % 86400
    models = re.search(r'multipart reused=(\d+) models=(\d+) bakeMs=(\d+)', log)
    cache = re.search(r'quads loaded=(\d+) hits=(\d+) baked=(\d+) skipped=(\d+)', log)
    if not models or not cache or int(cache[1]) == 0 or int(cache[3]) != 0:
        raise ValueError('Expected a complete warm quad cache')
    ingredients = re.search(r'Adding (\d+) ingredients', log)
    def timer(label):
        match = re.search(re.escape(label) + r' took ([\d.]+) (milli|micro)?seconds?', log)
        if not match:
            raise ValueError(f'Missing JEI timing for {label}')
        return float(match[1]) / {None: 1, 'milli': 1000, 'micro': 1000000}[match[2]]
    jei = timer('Starting JEI')
    search = timer('Building ingredient filter')
    if not ingredients:
        raise ValueError('Expected JEI to finish before the first input grab')
    transition = ''
    if connect_sample is not None and last_sample is not None:
        transition = f'connect-to-input~{last_sample - connect_sample:.0f}s  '
    native_hits = re.search(r'nativeHits=(\d+)', log)
    if native_hits and int(native_hits[1]) > int(cache[2]):
        raise ValueError('More native matches than cache hits')
    native = '[HOMELAB] native ingredient search ready' in log
    # Count only fully consumed indices. Partial hits still use original FML
    # callbacks for any unrepresented entries and may not log completion.
    hits = re.findall(r'Mod scan hits: [^\r\n]+ (\d+)', log)
    scan = f'  indexedMods={len(hits)} indexedClasses={sum(map(int, hits))}' if hits else ''
    print(f'input={cursor[1]}s  renderer-to-reload={elapsed("renderer", "reload")}s  '
          f'reload-to-connect={elapsed("reload", "connect")}s  bake={models[3]}ms  '
          f'{transition}jei={jei:.3f}s  filter={search:.3f}s  ingredients={ingredients[1]}  native={native}  '
          f'models={models[2]}  hits={cache[2]}  nativeHits={native_hits[1] if native_hits else 0}  assetWarnings={sum(warnings.values())}{scan}')
    return models.group(1, 2), cache.groups(), ingredients[1], warnings


if __name__ == '__main__':
    if len(sys.argv) < 2:
        sys.exit('Pass game.log files in baseline-first order')
    baseline = measure(sys.argv[1])
    for filename in sys.argv[2:]:
        if measure(filename) != baseline:
            sys.exit('Model counts, ingredient counts, quad coverage or asset warnings differ from baseline')
