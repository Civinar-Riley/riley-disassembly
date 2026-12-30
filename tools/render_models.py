"""Orthographic contact sheet from the actual blockstate, model faces, UVs and PNGs.
Requires Pillow and NumPy. Set RILEY_FONT to a Chinese font if Microsoft YaHei isn't installed.
"""
from __future__ import annotations

import json
import os
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFont

from generate_assets import ASSETS, NS, ROOT, TABLE, WHEELS


def read(path):
    return json.loads((ASSETS / path).read_text(encoding='utf-8'))


def model(name):
    path = name.removeprefix(NS + ':')
    data = read('models/' + path + '.json')
    if not data.get('parent', '').startswith(NS + ':'):
        return data['elements'], data['textures']
    elements, textures = model(data['parent'])
    return data.get('elements', elements), {**textures, **data['textures']}


def sprite(wheel, lit, scale=8):
    state = f'facing=north,lit={str(lit).lower()},wheel={wheel}'
    ref = read(f'blockstates/{TABLE}.json')['variants'][state]
    elements, textures = model(ref['model'])
    size = scale * 32
    # Trace parallel rays toward +X, -Y and +Z. Clipping uses model coordinates.
    v, u = (np.indices((size, size)) + 0.5) / scale
    u -= 16
    t = 32 - v - u * 0.5
    depth = np.full_like(t, 100.0)
    pixels = np.zeros((size, size, 4), dtype=np.uint8)
    for box in elements:
        (x0, y0, z0), (x1, y1, z1) = box['from'], box['to']
        for side, face in box['faces'].items():
            if side == 'north':
                x = z0 - u
                y = t - x
                s, q = (x1 - x) / (x1 - x0), (y1 - y) / (y1 - y0)
            elif side == 'west':
                x = np.full_like(t, x0)
                s, q = (u + x0 - z0) / (z1 - z0), (y1 - t + x0) / (y1 - y0)
            elif side == 'up':
                x = t - y1
                s, q = (x - x0) / (x1 - x0), (u + x - z0) / (z1 - z0)
            else:
                continue
            mask = (s >= 0) & (q >= 0) & (s < 1) & (q < 1) & (x < depth)
            path = textures[face['texture'][1:]].removeprefix(NS + ':')
            src = np.asarray(Image.open(ASSETS / f'textures/{path}.png').convert('RGBA'))
            a, b, c, d = face['uv']
            i = ((a + (c-a)*s[mask]) * src.shape[1] / 16).astype(int)
            j = ((b + (d-b)*q[mask]) * src.shape[0] / 16).astype(int)
            pixels[mask] = src[j, i]
            factor = {'north': 1.0, 'west': 0.8, 'up': 1.0}[side]
            pixels[mask, :3] = pixels[mask, :3] * factor
            depth[mask] = x[mask]
    return Image.fromarray(pixels)


def sheet():
    font_path = os.getenv('RILEY_FONT', 'C:/Windows/Fonts/msyhbd.ttc')
    if not Path(font_path).is_file():
        font_path = '/usr/share/fonts/opentype/noto/NotoSansCJK-Bold.ttc'
    def font(size): return ImageFont.truetype(font_path, size)
    canvas = Image.new('RGBA', (1440, 548), '#13232c')
    draw = ImageDraw.Draw(canvas)
    draw.rectangle((0, 0, 1439, 6), '#dfa963')
    draw.text((52, 49), '莱利的拆解台', font=font(38), fill='#fff0d3', anchor='lm')
    draw.text((1388, 51), 'Minecraft 1.21.1   /   NeoForge', font=font(20), fill='#bcd5d9', anchor='rm')
    draw.line((52, 94, 1388, 94), fill='#334854', width=2)
    for n, (wheel, name, life, duration) in enumerate(zip(WHEELS, ['石', '铁', '钻石', '下界合金'],
                                                           [64, 128, 768, 1024], [4, 2, 1, 0.5])):
        cx = 210 + n * 340
        if n:
            draw.line((cx - 170, 126, cx - 170, 500), fill='#253b47', width=2)
        art = sprite(wheel, n % 2 == 1)
        shadow = Image.new('RGBA', art.size, (5, 11, 18, 160))
        shadow.putalpha(art.getchannel('A').point(lambda a: a / 2))
        canvas.alpha_composite(shadow, (cx - 128, 141))
        canvas.alpha_composite(art, (cx - 128, 129))
        icon = Image.open(ASSETS / f'textures/item/{wheel}_wheel.png').convert('RGBA')
        title = name + '磨盘'
        start = int(cx - (draw.textlength(title, font=font(26)) + 55) / 2)
        canvas.alpha_composite(icon.resize((44, 44), Image.Resampling.NEAREST), (start, 410))
        draw.text((start + 55, 431), title, font=font(26), fill='#fff1d9', anchor='lm')
        draw.text((cx, 485), f'耐久 {life}    ·    {duration} 秒 / 份', font=font(20), fill='#9bdcc9', anchor='mm')
    out = ROOT / 'docs/images/wheels.png'
    out.parent.mkdir(exist_ok=True, parents=True)
    canvas.convert('RGB').save(out, optimize=True)


if __name__ == '__main__':
    sheet()
