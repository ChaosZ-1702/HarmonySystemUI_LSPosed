"""Prove each accepted tile resource is present in its actual PTP mapper.

This is structural evidence, not device feedback. We check the DEX references,
activation enum set, and all still/animation endpoints against the Java table.
Transient and disabled artwork must never be accepted. We don't execute OEM code.
"""
import argparse
import csv
import re
import subprocess
from pathlib import Path
from build import ROOT, WORK, compile_java, exe, java_home, sdk_tools, sdk_run
from check_host import APK, JAVA, read
from host_dex import dexes
from host_trace import lines

MAPPERS = {
    'WIFI': ('HnWifiTileMapper', 0x284fa8),
    'BLUETOOTH': ('HnBtTileMapper', 0x284098),
    'DATA': ('DataSwitchTileMapper', 0x27a704),
    'HOTSPOT': ('HnHotspotMapper', 0x2859b0),
    'FLASH': ('FlashlightMapper', 0x280d14),
    'AIRPLANE': ('HnAirplaneModeMapper', 0x283840),
    'LOCATION': ('HnLocationTileMapper', 0x284874),
    'ROTATE': ('RotationLockTileMapper', 0x28fd6c),
    'NFC': ('HnNfcMapper', 0x28b05c),
    'READING': ('EbookModeMapper', 0x27db74),
    'EYE': ('EyeComfortModeMapper', 0x27f100),
    'SHARE': ('HnInstantShareMapper', 0x28613c),
    'CAST': ('AirSharingMapper', 0x271bc8),
    'DARK': ('HnUiModeNightTileMapper', 0x2936b8),
    'SCREENSHOT': ('HnScreenShotMapper', 0x291578),
    'SCAN': ('QRCodeScannerTileMapper', 0x28efdc),
}


def check(ok, detail):
    if not ok:
        raise ValueError(detail)


def probe():
    folder = WORK / 'tile-probe'
    classes = folder / 'classes'
    compile_java(folder, [*(JAVA.parent / 'core').glob('*.java'),
                          ROOT / 'tests/TileResourcesTest.java'], [], classes)
    data = subprocess.check_output([exe(java_home(), 'java'), '-cp', classes, 'TileResourcesTest', '--probe'])
    table = {}
    for key, state, still, motion in csv.reader(data.decode('ascii').splitlines(), delimiter='\t'):
        table.setdefault(key, {})[state] = (still, motion)
    check(table.keys() == MAPPERS.keys(), 'mappers')
    return table


def references(apk):
    _, bt, _ = sdk_tools()
    raw = sdk_run(exe(bt, 'aapt2'), 'dump', 'resources', apk, stdout=subprocess.PIPE).stdout.decode('utf-8', 'replace')
    check(re.search(r'^\s*resource 0x7f0a0c5b id/qs_icon_tag\b', raw, re.M), 'tag ID')
    entries = dict(re.findall(r'^\s*resource (0x[0-9a-f]+) drawable/(\w+)\s*$', raw, re.M))
    dx = next(dx for name, dx in dexes(apk) if name == 'classes2.dex')
    wanted = {k: (name + '$$ExternalSyntheticLambda' + ('1' if k == 'CAST' else '0'), off, 'invoke')
              for k, (name, off) in MAPPERS.items()}
    wanted['NFC_INIT'] = 'HnNfcMapper', 0x28b2d4, '<clinit>'
    by_name = {owner: key for key, (owner, _, _) in wanted.items()}
    refs = {}
    for _, cls, _, _, data in dx.definitions():
        owner = cls.rsplit('/', 1)[-1][:-1]
        key = by_name.get(owner)
        if not key:
            continue
        _, code, method = wanted[key]
        for kind, sig, _, off in dx.members(data):
            if kind != 'method' or off != code or ';->' + method + '(' not in sig:
                continue
            read_map = False
            states, images = {}, {}
            for pc, line in lines(dx, off):
                name = re.search(r' (0x7f08[0-9a-f]{4}) ', line)
                state = re.match(r'sget .*QSTileState\$ActivationState;->(\w+):', line)
                if name:
                    resource = name[1]
                    images[entries[resource]] = (resource, owner+'.'+method, hex(off), hex(pc))
                if state:
                    states.setdefault(state[1], hex(pc))
                if '->NFC_ICON_MAP:' in line:
                    read_map = True
            if key.startswith('NFC'):
                check(read_map, 'NFC_ICON_MAP')
            refs[key] = states, images
    check(refs.keys() == wanted.keys(), f'Missing methods {wanted.keys()-refs.keys()}')
    refs['NFC'][1].update(refs.pop('NFC_INIT')[1])
    return refs


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, default=APK)
    apk = parser.parse_args().apk
    digest = read(apk)
    table, refs = probe(), references(apk)
    rows = []
    for key, endpoints in table.items():
        states, images = refs[key]
        check(set(endpoints) == states.keys() - {'UNAVAILABLE'}, f'{key} states {states}')
        for state, pair in endpoints.items():
            for role, asset in zip(('still', 'animation'), pair):
                if asset == '-':
                    continue
                check(asset in images, f'{key} asset {asset}')
                rows.append((key, state, states[state], role, asset, *images.pop(asset)))
        for name, image in images.items():
            check(name.endswith(('_process', '_disable')), f'{key} unknown image {name}')
            rows.append((key, '-', '-', 'native', name, *image))
    out = WORK / 'reports/tile-resources.tsv'
    out.parent.mkdir(parents=True, exist_ok=True)
    with out.open('w', encoding='utf8', newline='') as f:
        writer = csv.writer(f, delimiter='\t', lineterminator='\n')
        writer.writerow(('control', 'activation', 'activation_pc', 'role', 'drawable', 'id', 'method',
                         'code_item', 'asset_pc', 'dex', 'sha256'))
        writer.writerows((*row, 'classes2.dex', digest) for row in rows)
    print(f'Tiles: {len(table)} controls, {len(rows)} resource checks, '
          f'{sum(r[3]=="native" for r in rows)} disabled or pending images excluded.')


if __name__ == '__main__':
    main()
