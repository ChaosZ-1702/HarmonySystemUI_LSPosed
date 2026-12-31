"""Optional private build. Render selected, verified phone clips to bounded alpha masks.

Uses rlottie-python on the development machine only. Never loads any library from the
snapshot. No JSON, package, image, font, sound or native runtime goes into the APK.
"""
import csv
import hashlib
import io
import json
import struct
import zipfile
import zlib

from rlottie_python import LottieAnimation
from effects_replay import MOTION, OUT, ark
from symbols import OUTPUT, verified

MASKS = OUTPUT.with_name("toggles.bin")
SIDE = 128
PREFIX = 'resources/rawfile/'
KEYS = {'WIFI', 'BLUETOOTH', 'FLASH', 'ROTATE', 'AIRPLANE', 'NFC', 'HOTSPOT', 'DATA', 'LOCATION', 'READING'}


def pack_clip(raw):
    text = raw.decode('utf-8-sig')
    meta = json.loads(text)
    n = int(meta['op'] - meta['ip'])
    if (meta['ip'] < 0 or meta['fr'] != 60 or meta['op'] - meta['ip'] != n or not 1 <= n <= 60
            or meta['w'] != meta['h'] or any(a.get('p') for a in meta.get('assets', []))):
        raise ValueError('Unexpected timeline, layout or external image')
    player = LottieAnimation.from_data(text)
    if player.lottie_animation_get_totalframe() != n + 1:
        raise ValueError('Unexpected rlottie frame convention')
    # rlottie indexes from ip. op is the first excluded frame. A single gain preserves opacity changes inside a clip.
    masks = [player.lottie_animation_render(i, width=SIDE, height=SIDE)[3::4] for i in range(n)]
    peak = max(masks[-1])
    if peak < 64:
        raise ValueError('No stable final glyph')
    scale = bytes(min(255, round(x * 255 / peak)) for x in range(256))
    packed = bytearray(struct.pack('>H', n))
    pixels = hashlib.sha256()
    for mask in masks:
        if len(mask) != SIDE * SIDE or not any(mask):
            raise ValueError('Bad alpha frame')
        frame = mask.translate(scale)
        pixels.update(frame)
        stream = zlib.compress(frame, 9)
        if len(stream) > SIDE * SIDE:
            raise ValueError('Unexpectedly large mask')
        packed.extend(struct.pack('>H', len(stream)))
        packed.extend(stream)
    return packed, n, peak, pixels.hexdigest()


def pack():
    data = io.BytesIO()
    data.write(struct.pack('>4sHH', b'HQT1', SIDE, 24))
    rows = []
    for pkg, keys in MOTION.items():
        entries = [(k, files) for k, files in keys.items() if k in KEYS]
        if not entries:
            continue
        path, = (ark.ORIGINAL / 'system/app').rglob(pkg)
        with zipfile.ZipFile(verified(path)) as z:
            for key, names in entries:
                for on, name in zip((True, False), names):
                    for night in (False, True):
                        clip = PREFIX + name + ('_dark' if night else '') + '.json'
                        if night and clip not in z.namelist():
                            continue
                        raw = z.read(clip)
                        frames, n, peak, digest = pack_clip(raw)
                        data.write(struct.pack('>H', len(key)) + key.encode('ascii'))
                        data.write(bytes([int(on) | (2 if night else 0)]))
                        data.write(frames)
                        rows.append((key, int(on), int(night), pkg, clip, hashlib.sha256(raw).hexdigest(),
                                     n, peak, len(frames), digest))
    if len(rows) != 24 or set(r[0] for r in rows) != KEYS:
        raise ValueError('Unexpected clip selection')
    blob = data.getvalue()
    if len(blob) > 2 * 1024 * 1024:
        raise ValueError('Too large')
    MASKS.parent.mkdir(parents=True, exist_ok=True)
    MASKS.write_bytes(blob)
    OUT.mkdir(exist_ok=True, parents=True)
    with (OUT / 'toggle-symbols.tsv').open('w', encoding='utf-8', newline='') as f:
        table = csv.writer(f, delimiter='\t', lineterminator='\n')
        table.writerow(('key','on','night','pkg','path','source_sha256','frames','final_peak','bytes','alpha_sha256'))
        table.writerows(rows)
    print(f'{len(rows)} clips, {sum(r[6] for r in rows)} frames, {len(blob)} bytes, {hashlib.sha256(blob).hexdigest()}')


if __name__ == '__main__':
    pack()
