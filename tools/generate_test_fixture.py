"""Create the small empty GameTest room and test-only data pack, without NBT dependencies."""
import gzip
import json
import struct
from pathlib import Path

root = Path(__file__).resolve().parents[1] / 'src/gametest/resources/data/riley_disassembly'
room = root / 'structure/empty.nbt'
room.parent.mkdir(parents=True, exist_ok=True)

def string(value):
    encoded = value.encode('utf-8')
    return struct.pack('>H', len(encoded)) + encoded

def named(kind, name, body):
    return bytes([kind]) + string(name) + body

def sequence(name, element_type, *values):
    return named(9, name, struct.pack('>Bi', element_type, len(values)) + b''.join(values))

def number(n):
    return struct.pack('>i', n)

nbt = named(10, '', named(3, 'DataVersion', number(3955))
            + sequence('size', 3, number(7), number(6), number(7))
            + sequence('palette', 10, named(8, 'Name', string('minecraft:air')) + b'\0')
            + sequence('blocks', 10) + sequence('entities', 10) + b'\0')
room.write_bytes(gzip.compress(nbt, mtime=0))

fixtures = {
    'forbid': {'input': 'minecraft:stone_button', 'disabled': True},
    'custom': {'input': 'minecraft:amethyst_shard', 'count': 2,
               'results': [{'id': 'minecraft:flint', 'count': 3}]},
    'pack_data': {'input': 'minecraft:echo_shard', 'allow_extra_data': True,
                  'results': [{'id': 'minecraft:clay_ball', 'count': 2}]},
    'oversize': {'input': 'minecraft:flint', 'results': [{'id': 'minecraft:iron_sword'}] * 10},
    'large': {'input': 'minecraft:ghast_tear', 'results': [{'id': 'minecraft:clay_ball', 'count': 64},
                                                           {'id': 'minecraft:clay_ball', 'count': 4}]},
}
folder = root / 'recipe'
folder.mkdir(exist_ok=True)
for name, data in fixtures.items():
    (folder / f'test_{name}.json').write_bytes((json.dumps({'type': 'riley_disassembly:disassembly', **data},
                                                         indent=2) + '\n').encode())
(folder / 'test_foreign_shapeless.json').write_bytes((json.dumps({
    'type': 'minecraft:crafting_shapeless', 'ingredients': [{'item': 'minecraft:brick'},
    {'item': 'minecraft:iron_nugget'}, {'item': 'minecraft:brick'}],
    'result': {'id': 'minecraft:prismarine_crystals', 'count': 2}}, indent=2) + '\n').encode())
