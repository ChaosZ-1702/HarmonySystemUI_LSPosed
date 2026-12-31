"""Compile local, layered status and control glyph paths, without embedding any font or OS package.

Requires verified ohos files and fonttools. Output stays in work/ and is never
part of a normal build. The table uses identifiers, coordinates in the original
em square, and layers of contours in the order from the source configuration.
"""
import csv
import hashlib
import io
import json
import struct
from pathlib import Path

from fontTools.pens.basePen import BasePen
from fontTools.ttLib import TTFont

ROOT = Path(__file__).resolve().parents[1]
FONTS = ROOT / 'firmware/ohos/system/fonts'
OUTPUT = ROOT / 'work/generated/assets/status.bin'


class PathPen(BasePen):
    def __init__(self, glyphs):
        super().__init__(glyphs)
        self.parts = []

    def emit(self, op, *points):
        coords = [coord for p in points for coord in p]
        self.parts[-1].extend(struct.pack('>B' + 'f' * len(coords), op, *coords))

    def _moveTo(self, p):
        self.parts.append(bytearray())
        self.emit(1, p)

    def _lineTo(self, p):
        self.emit(2, p)

    def _qCurveToOne(self, p1, p2):
        self.emit(3, p1, p2)

    def _curveToOne(self, p1, p2, p3):
        self.emit(4, p1, p2, p3)

    def _closePath(self):
        self.emit(5)


def verified(file):
    with (ROOT / 'snapshot/inventory.tsv').open(encoding='utf-8', newline='') as f:
        expected = next(r['sha256'] for r in csv.DictReader(f, delimiter='\t')
                        if r['workspace_path'] == file.relative_to(ROOT).as_posix())
    if hashlib.sha256(file.read_bytes()).hexdigest() != expected:
        raise ValueError('Wrong version: ' + str(file))
    return file


def pack():
    font = TTFont(verified(FONTS / 'HMSymbolVF.ttf'))
    config = json.loads(verified(FONTS / 'hm_symbol_config_next.json').read_bytes())
    mapping = {x['native_glyph_id']: x for x in config['symbol_layers_grouping']}
    glyphs = font.getGlyphSet()
    with (ROOT / 'reports/symbols.tsv').open(encoding='utf-8', newline='') as f:
        rows = list(csv.DictReader(f, delimiter='\t'))
    with (ROOT / 'reports/control-symbols.tsv').open(encoding='utf-8', newline='') as f:
        control = list(csv.DictReader(f, delimiter='\t'))
    for row in control:
        glyph = font.getBestCmap()[int(row['unicode'][2:], 16)]
        gid = font.getGlyphID(glyph)
        if (gid != int(row['cmap_gid']) or glyph != row['glyph']
                or font['hmtx'][glyph][0] != int(row['advance'])
                or len(mapping[gid]['layers']) != int(row['layers'])):
            raise ValueError('Incorrect control symbol ' + row['name'])
    rows.extend(control)
    out = io.BytesIO()
    out.write(struct.pack('>4sHHh', b'HSL2', len(rows), font['head'].unitsPerEm, font['hhea'].ascent))
    seen = set()
    for row in rows:
        gid = int(row['cmap_gid'])
        group = mapping.get(gid, {})
        draw = group.get('symbol_glyph_id', gid)
        name = ('rtl/' if row['config'] != '4' else '') + row['name'].removeprefix('statusbar_')
        if name in seen or int(row['draw_gid']) != draw:
            raise ValueError(name)
        seen.add(name)
        pen = PathPen(glyphs)
        glyphs[font.getGlyphName(draw)].draw(pen)
        layers = group.get('layers') or ([{'components': range(len(pen.parts))}] if pen.parts else [])
        encoded = name.encode('ascii')
        out.write(struct.pack('>H', len(encoded)) + encoded)
        out.write(struct.pack('>HB', int(row['advance']), len(layers)))
        for layer in layers:
            for k in layer['components']:
                out.write(pen.parts[k])
            out.write(b'\0')
    font.close()
    OUTPUT.parent.mkdir(parents=True, exist_ok=True)
    OUTPUT.write_bytes(out.getvalue())
    print(len(rows), 'glyphs', OUTPUT.stat().st_size, 'bytes', hashlib.sha256(out.getvalue()).hexdigest())


if __name__ == '__main__':
    pack()
