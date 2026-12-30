"""Check assets and an optional release JAR with the Python 3.11+ standard library."""
import json
import re
import struct
import sys
import tomllib
from hashlib import sha256
from itertools import product
from pathlib import Path
from zipfile import ZipFile

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
NS = 'riley_disassembly'
ART = RES / 'assets' / NS
DATA = RES / 'data' / NS
JAVA = ROOT / 'src/main/java/dev/riley/disassembly'
VER = dict(line.split('=', 1) for line in (ROOT / 'gradle.properties').read_text().splitlines() if '=' in line)


def check(ok, reason):
    if not ok:
        raise ValueError(reason)


def unique(pairs):
    obj = {}
    for key, value in pairs:
        check(key not in obj, f'Duplicate JSON key {key}')
        obj[key] = value
    return obj


def read(path):
    return json.loads(path.read_text(encoding='utf8'), object_pairs_hook=unique)


def model(name):
    data = read(ART / 'models' / (name.removeprefix(NS + ':') + '.json'))
    elements, textures = [], {}
    if data['parent'].startswith(NS + ':'):
        elements, textures = model(data['parent'])
    return data.get('elements', elements), {**textures, **data.get('textures', {})}


def check_model(name):
    elements, textures = model(name)
    for value in textures.values():
        if value.startswith('#'):
            check(value[1:] in textures, f'Unresolved particle for {name}')
        else:
            path = ART / 'textures' / (value.removeprefix(NS + ':') + '.png')
            check(path.is_file(), f'{name} missing {path}')
    for box in elements:
        check(all(0 <= a <= b <= 16 for a, b in zip(box['from'], box['to'])), box)
        for face in box['faces'].values():
            check(face['texture'][1:] in textures, f'{name} unknown face {face}')
            check(all(0 <= n <= 16 for n in face['uv']), f'{name} UV outside atlas')


def check_advancements(lang):
    tree = {p.stem: read(p) for p in (DATA / 'advancement/workshop').glob('*.json')}
    check(len(tree) == 9 and 'root' in tree, 'Expected nine workshop advancements')
    background = tree['root']['display']['background']
    check(background.startswith(NS + ':') and (ART / background.split(':')[1]).is_file(), background)
    for name, node in tree.items():
        display = node['display']
        for field in ('title', 'description'):
            key = display[field]['translate']
            check(key == f'advancements.{NS}.{name}.{field}' and key in lang, key)
        icon = display['icon']['id']
        if icon.startswith(NS + ':'):
            check_model(f'{NS}:item/{icon.split(":")[1]}')
        seen = set()
        while 'parent' in node:
            parent = node['parent']
            check(parent.startswith(f'{NS}:workshop/') and parent not in seen, parent)
            seen.add(parent)
            node = tree[parent.split('/')[1]]
        check(node is tree['root'], f'Detached advancement {name}')
    return len(tree)


def check_resources():
    for path in RES.rglob('*.json'):
        read(path)
    read(RES / 'pack.mcmeta')
    for image in ART.rglob('*.png'):
        raw = image.read_bytes()
        check(raw[:8] == b'\x89PNG\r\n\x1a\n', image)
        size = struct.unpack('>II', raw[16:24])
        expected = {'symbols': (64, 16), 'workshop': (16, 16)}
        check(size == expected.get(image.stem, (32, 32)), image)
    zh, en = [read(ART / f'lang/{lang}.json') for lang in ('zh_cn', 'en_us')]
    check(zh.keys() == en.keys(), zh.keys() ^ en.keys())
    for key in zh:
        check(zh[key] and en[key] and zh[key].count('%s') == en[key].count('%s'), key)
    states = (JAVA / 'Status.java').read_text(encoding='utf8').split('enum Status {')[1].split(';')[0]
    screen = (JAVA / 'TableScreen.java').read_text(encoding='utf8')
    for key in re.findall(r'[A-Z_]+', states) + re.findall(r'label\("([a-z_]+)"', screen):
        check('screen.' + NS + '.' + key.lower() in zh, f'Missing label {key}')
    variants = read(ART / 'blockstates/disassembly_table.json')['variants']
    for facing, lit, wheel in product(['north', 'east', 'south', 'west'], ['true', 'false'],
                                      ['empty', 'stone', 'iron', 'diamond', 'netherite']):
        entry = variants[f'facing={facing},lit={lit},wheel={wheel}']
        check(entry['y'] in (0, 90, 180, 270), entry)
        check_model(entry['model'])
    check(len(variants) == 40, 'Expected 40 states')
    recipes = list((DATA / 'recipe').glob('*.json'))
    check(len(recipes) == 5, 'Expected five production recipes')
    for recipe in recipes:
        check_model(f'{NS}:item/{recipe.stem}')
        check(read(recipe)['result'] == {'id': f'{NS}:{recipe.stem}', 'count': 1}, recipe)
        check(read(DATA / 'advancement/recipes' / recipe.name)['rewards']['recipes'] == [f'{NS}:{recipe.stem}'], recipe)
    count = check_advancements(zh)
    print(f'Resources OK | {len(variants)} states | {len(recipes)} recipes | {count} advancements | {len(en)} zh/en pairs')


def check_jar(path):
    version = VER['mod_version']
    check(path.name == f'riley-disassembly-{VER["minecraft_version"]}-neoforge-{version}.jar', path.name)
    with ZipFile(path) as jar:
        names = set(jar.namelist())
        check(len(names) == len(jar.namelist()) and jar.testzip() is None, 'Invalid archive or duplicate entry')
        metadata = tomllib.loads(jar.read('META-INF/neoforge.mods.toml').decode('utf8'))
        check(metadata['license'] == 'MIT' and jar.read('META-INF/LICENSE') == (ROOT / 'LICENSE').read_bytes(),
              'Missing or inconsistent MIT license')
        mod = metadata['mods'][0]
        check(mod['modId'] == NS and mod['version'] == version, mod)
        for name in names:
            check(not any(s in name.lower() for s in ('test', 'smoke', 'empty.nbt', 'corail', '.java', '.jar', '.html', '.pdf')), name)
        for source in RES.rglob('*'):
            if source.is_file():
                rel = source.relative_to(RES).as_posix()
                data = source.read_bytes()
                if rel.endswith('.toml'):
                    data = data.replace(b'$' + b'{mod_version}', version.encode())
                check(jar.read(rel) == data, f'Different resource {rel}')
        for source in JAVA.rglob('*.java'):
            check(source.relative_to(ROOT / 'src/main/java').with_suffix('.class').as_posix() in names, source)
    print(f'JAR OK | {path.stat().st_size} bytes | SHA-256 {sha256(path.read_bytes()).hexdigest()}')


if __name__ == '__main__':
    check_resources()
    if len(sys.argv) > 1:
        check_jar(Path(sys.argv[1]))
