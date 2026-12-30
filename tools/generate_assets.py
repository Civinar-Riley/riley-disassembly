"""Build artwork, recipes and advancements from the local mockup or bundled source sprites.
Run from anywhere with Python 3.10+ and Pillow. The built mod needs neither.
"""
from __future__ import annotations

import base64
import io
import json
import re
from pathlib import Path

from PIL import Image, ImageColor, ImageEnhance, ImageOps

ROOT = Path(__file__).resolve().parents[1]
RES = ROOT / 'src/main/resources'
NS = 'riley_disassembly'
ASSETS = RES / 'assets' / NS
DATA = RES / 'data' / NS
WHEELS = ['stone', 'iron', 'diamond', 'netherite']
WOOD = '#minecraft:planks'
TABLE = 'disassembly_table'


def write_json(path, value):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_bytes((json.dumps(value, indent=2, ensure_ascii=False) + '\n').encode('utf-8'))


def texture(name, im):
    path = ASSETS / 'textures' / (name + '.png')
    path.parent.mkdir(exist_ok=True, parents=True)
    im.save(path, optimize=True)


def read_art():
    mockup = next((ROOT / '设计稿').glob('*.html'), None)
    if mockup is None:
        return {p.stem: Image.open(p).convert('RGBA') for p in (ROOT / 'tools/art').glob('*.png')}
    html = mockup.read_text(encoding='utf-8')
    values = json.loads(re.search(r'const art=(.*?);\s*$', html, re.M).group(1))
    return {name: Image.open(io.BytesIO(base64.b64decode(uri.split(',')[1]))).convert('RGBA')
            for name, uri in values.items()}


# The handout uses 32-pixel faces projected at three screen pixels per texel.
# Sample texel centres in the original diagram, avoiding edges between planes.
def plane(src, project):
    face = Image.new('RGBA', (32, 32))
    for v in range(32):
        for u in range(32):
            x, y = project(u + 0.5, v + 0.5)
            face.putpixel((u, v), src.getpixel((round(x), round(y))))
    assert face.getchannel('A').getextrema() == (255, 255)
    return face


def top(src):
    return plane(src, lambda u, v: (102 + (v - u) * 3, 102 - (u + v) * 1.5))


def front(src):
    return plane(src, lambda u, v: (6 + 3 * u, 54 + 1.5 * u + 3 * v))


def side(src):
    return plane(src, lambda u, v: (102 + 3 * u, 102 - 1.5 * u + 3 * v))


def empty_hub(iron):
    # A dark machined recess and a brass axle remain when no wheel is installed.
    im = iron.copy()
    for y in range(32):
        for x in range(32):
            d = ((x - 15.5) ** 2 + (y - 15.5) ** 2) ** 0.5
            upper = x + y < 31
            if d < 10:
                color = '#25202d' if upper else '#57515e'
                if d < 9: color = '#302936' if upper else '#423c4b'
                if d < 7: color = '#25212b'
                if d < 4: color = '#665057' if upper else '#43363d'
                if max(abs(x - 15.5), abs(y - 15.5)) < 2: color = '#e9ae62' if upper else '#8f4f30'
                im.putpixel((x, y), tuple(bytes.fromhex(color[1:])) + (255,))
    return im


def underside(iron):
    im = iron.copy()
    for y in range(32):
        for x in range(32):
            if 5 <= x < 27 or 5 <= y < 27:
                color = ['#89502e', '#96532a', '#a0592d', '#8d4725'][(y // 8 + x // 11) % 4]
                if y % 8 == 0: color = '#512d23'
                if y % 8 == 1: color = '#bd773e'
                if x in (0, 31) or y in (0, 31): color = '#392126'
                im.putpixel((x, y), tuple(bytes.fromhex(color[1:])) + (255,))
    return im


def sprites(art):
    atlas = Image.new('RGBA', (64, 16))
    for i, key in enumerate(['ironDisk', 'book', 'coal']):
        icon = art[key].resize((16, 16), Image.Resampling.NEAREST)
        ghost = ImageOps.colorize(ImageOps.grayscale(icon), '#36353c', '#b4b4b7')
        ghost.putalpha(icon.getchannel('A').point(lambda a: a * .40))
        atlas.paste(ghost, (i * 16, 0))
    flame = art['flame'].resize((8, 10), Image.Resampling.NEAREST)
    atlas.paste(flame, (48, 0))
    cold = ImageOps.colorize(ImageOps.grayscale(flame), '#37373b', '#bababa')
    cold.putalpha(flame.getchannel('A'))
    atlas.paste(cold, (56, 0))
    texture('gui/symbols', atlas)
    iron = top(art['benchiron'])
    texture('block/top_empty', empty_hub(iron))
    texture('block/underside', underside(iron))
    # Undo some of the shading already present on the side in the mockup.
    texture('block/side', ImageEnhance.Brightness(side(art['benchiron'])).enhance(1.24))
    for suffix, key in [('', 'benchiron'), ('_lit', 'benchironLit')]:
        texture('block/front' + suffix, front(art[key]))
    for wheel in WHEELS:
        texture('block/top_' + wheel, top(art['bench' + wheel]))
        # Pad to 32 so the four items share Minecraft's mipmapped texture atlas cleanly.
        icon = art[wheel + 'Disk'].resize((32, 32), Image.Resampling.NEAREST)
        texture('item/' + wheel + '_wheel', icon)


def table_model():
    # Split the front into the wooden frame and a recessed firebox. Retain exact UVs.
    faces = {f: {'uv': [0, 0, 16, 16], 'texture': '#' + material, 'cullface': f}
             for f, material in [('up', 'top'), ('down', 'bottom'), ('south', 'side'),
                                 ('east', 'side'), ('west', 'side')]}
    elements = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]

    def panel(left, top_y, right, bottom, depth=0, wall=None):
        north = {'uv': [left, top_y, right, bottom], 'texture': '#front', 'cullface': 'north'}
        panel_faces = {'north': north}
        if wall:
            panel_faces[wall] = {'uv': [4, 9, 5, 11], 'texture': '#front'}
        elements.append({'from': [16 - right, 16 - bottom, depth],
                         'to': [16 - left, 16 - top_y, 1.25], 'faces': panel_faces})

    panel(0, 0, 16, 7.5, wall='down')
    panel(0, 12.5, 16, 16, wall='up')
    panel(0, 7.5, 4.5, 12.5, wall='west')
    panel(11.5, 7.5, 16, 12.5, wall='east')
    panel(4.5, 7.5, 11.5, 12.5, depth=1.25)
    return {'parent': 'minecraft:block/block', 'textures': {
        'particle': '#side', 'side': f'{NS}:block/side', 'bottom': f'{NS}:block/underside'},
        'elements': elements}


def models():
    def block(name): return ASSETS / 'models/block' / (name + '.json')
    def item(name): return ASSETS / 'models/item' / (name + '.json')
    write_json(block('table_base'), table_model())
    variants = {}
    for wheel in ['empty'] + WHEELS:
        for lit in [False, True]:
            suffix = '_lit' if lit else ''
            model = 'table_' + wheel + suffix
            write_json(block(model), {'parent': f'{NS}:block/table_base', 'textures': {
                'top': f'{NS}:block/top_{wheel}', 'front': f'{NS}:block/front{suffix}'}})
            for i, facing in enumerate(['north', 'east', 'south', 'west']):
                key = f'facing={facing},lit={str(lit).lower()},wheel={wheel}'
                variants[key] = {'model': f'{NS}:block/{model}', 'y': i * 90}
    write_json(ASSETS / 'blockstates' / (TABLE + '.json'), {'variants': variants})
    write_json(item(TABLE), {'parent': f'{NS}:block/table_iron'})
    for wheel in WHEELS:
        name = wheel + '_wheel'
        write_json(item(name), {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'{NS}:item/{name}'}})


def recipes():
    def ingredient(identifier):
        return {'tag': identifier[1:]} if identifier.startswith('#') else {'item': identifier}

    def recipe(name, value, unlock):
        write_json(DATA / 'recipe' / (name + '.json'), value)
        write_json(DATA / 'advancement/recipes' / (name + '.json'), {
            'parent': 'minecraft:recipes/root',
            'criteria': {
                'has_material': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': unlock}]}},
                'has_recipe': {'trigger': 'minecraft:recipe_unlocked', 'conditions': {'recipe': f'{NS}:{name}'}}},
            'requirements': [['has_material', 'has_recipe']],
            'rewards': {'recipes': [f'{NS}:{name}']}})

    def shaped(name, pattern, keys, unlock):
        recipe(name, {'type': 'minecraft:crafting_shaped', 'category': 'misc', 'pattern': pattern,
                      'key': {key: ingredient(value) for key, value in keys.items()},
                      'result': {'id': f'{NS}:{name}', 'count': 1}}, unlock)

    shaped(TABLE, ['PIP', 'ICI', 'PIP'], {'P': WOOD, 'I': 'minecraft:iron_ingot', 'C': 'minecraft:crafting_table'}, 'minecraft:crafting_table')
    for wheel, mat in zip(WHEELS, ['cobblestone', 'iron_ingot', 'diamond']):
        shaped(wheel + '_wheel', [' M ', 'MSM', ' M '], {'M': 'minecraft:' + mat, 'S': 'minecraft:stick'}, 'minecraft:' + mat)
    recipe('netherite_wheel', {
        'type': 'minecraft:smithing_transform', 'template': ingredient('minecraft:netherite_upgrade_smithing_template'),
        'base': ingredient(f'{NS}:diamond_wheel'), 'addition': ingredient('minecraft:netherite_ingot'),
        'result': {'id': f'{NS}:netherite_wheel', 'count': 1}}, f'{NS}:diamond_wheel')
    write_json(DATA / 'loot_table/blocks' / (TABLE + '.json'), {
        'type': 'minecraft:block', 'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{NS}:{TABLE}'}],
                                             'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    for tool in ['axe', 'pickaxe']:
        write_json(RES / 'data/minecraft/tags/block/mineable' / (tool + '.json'), {
            'replace': False, 'values': [f'{NS}:{TABLE}']})
    write_json(DATA / 'tags/item/blacklist.json', {'replace': False, 'values': []})


def advancements():
    # Tile two staggered rows of dark workshop planks behind the advancement tree.
    palette = [ImageColor.getrgb(c) for c in ('#271c1a', '#362520', '#402e25', '#48332a', '#503a2e', '#594232')]
    grain = [
        '5555545555554450', '3333332233333330', '3244443333244430', '3332222233332230',
        '3443333334433330', '3333322333344430', '2222222122222220', '0000000000000000',
    ]
    tile = Image.new('RGB', (16, 16))
    for y in range(16):
        for x in range(16):
            color = grain[y % 8][(x + 8 * (y // 8)) % 16]
            tile.putpixel((x, y), palette[int(color)])
    texture('gui/workshop', tile)

    def completed(**conditions):
        return {'trigger': f'{NS}:disassemble', 'conditions': conditions}

    def node(name, icon, parent, criteria, frame='task'):
        key = f'advancements.{NS}.{name}'
        display = {'icon': {'id': icon}, 'title': {'translate': key + '.title'},
                   'description': {'translate': key + '.description'}, 'frame': frame,
                   'announce_to_chat': frame == 'challenge'}
        entry = {'display': display, 'criteria': criteria}
        if parent:
            entry['parent'] = f'{NS}:workshop/{parent}'
        else:
            display.update(background=f'{NS}:textures/gui/workshop.png', show_toast=False)
            entry['requirements'] = [list(criteria)]  # Acquire a table OR open a shared one.
        if frame == 'challenge':
            entry['rewards'] = {'experience': 50}
        write_json(DATA / 'advancement/workshop' / (name + '.json'), entry)

    node('root', f'{NS}:{TABLE}', None, {
        'obtain': {'trigger': 'minecraft:inventory_changed', 'conditions': {'items': [{'items': f'{NS}:{TABLE}'}]}},
        'open': {'trigger': f'{NS}:open_table'}})
    node('first', 'minecraft:iron_ingot', 'root', {'disassemble': completed()})
    node('batch', 'minecraft:oak_slab', 'first', {'two_batches': completed(automatic=False, batches={'min': 2})})
    node('automatic', 'minecraft:hopper', 'batch', {'automatic': completed(automatic=True)}, 'goal')
    node('extract', 'minecraft:enchanted_book', 'first', {'extract': completed(
        input={'predicates': {'minecraft:enchantments': [{}]}}, output={'items': 'minecraft:enchanted_book'})})
    node('split', 'minecraft:bookshelf', 'extract', {'split': completed(input={'items': 'minecraft:enchanted_book'})}, 'goal')
    node('bamboo', 'minecraft:bamboo', 'first', {'bamboo': completed(
        input={'items': 'minecraft:stick'}, output={'items': 'minecraft:bamboo'})})
    node('last_turn', f'{NS}:stone_wheel', 'first', {'break_wheel': completed(
        wheel={'predicates': {'minecraft:damage': {'durability': 1}}})})
    node('all_wheels', f'{NS}:netherite_wheel', 'last_turn', {
        wheel: completed(wheel={'items': f'{NS}:{wheel}_wheel'}) for wheel in WHEELS}, 'challenge')


if __name__ == '__main__':
    sprites(read_art())
    models()
    recipes()
    advancements()
