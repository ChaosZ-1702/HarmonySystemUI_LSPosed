"""Compare the Java status renderer inputs with actual phone ABC branch decisions.

The charger API constants are represented by distinct enum tokens, and only comparisons
between identical types are accepted. No radio, Bluetooth or battery service is queried.
"""
import argparse
import csv
import json
import re
import subprocess
from collections import Counter
from pathlib import Path

from build import WORK, compile_java, exe, java_home, sdk_tools, sdk_run
from check_host import read, APK, JAVA
from reference_replay import ROOT, SCENE, UNDEFINED, load, method, run, check
from trace_abc import imports

OUT = WORK / 'reports'


def probe(apk):
    sha = read(apk)
    folder = WORK / 'status-probe'
    classes = folder / 'classes'
    core = JAVA.parent / 'core'
    compile_java(folder, [core / 'StatusRules.java', core / 'HostIcons.java',
                          ROOT / 'tests/StatusProbe.java'], [], classes)
    _, bt, _ = sdk_tools()
    raw = sdk_run(exe(bt, 'aapt2'), 'dump', 'resources', apk, stdout=subprocess.PIPE).stdout
    entries = {n: i for i, n in re.findall(r'^\s*resource (0x[0-9a-f]+) drawable/(\w+)\s*$',
                                           raw.decode('utf-8', 'replace'), re.M)}
    data = subprocess.check_output([exe(java_home(), 'java'), '-cp', classes, 'StatusProbe'],
                                   input=('\n'.join(sorted(entries))+'\n').encode('ascii'))
    return sha, entries, list(csv.reader(data.decode('ascii').splitlines(), delimiter='\t'))


def constants(record, mid):
    code = method(record, mid)
    owner = next(row[-1] for row in code if row[1] == 'definepropertybyname')
    values = {}
    run(code, {owner: values})
    return values


def masks(values):
    return sum(value << i for i, value in enumerate(values))


def compare(rows):
    symbols = {}
    with (ROOT / 'reports/symbols.tsv').open(encoding='utf8', newline='') as f:
        for row in csv.DictReader(f, delimiter='\t'):
            if row['config'] == '4':
                symbols[int(row['id'], 16)] = row['name'].removeprefix('statusbar_')

    def name(result):
        if result is UNDEFINED:
            return ''
        check((result['type'], result['bundleName'], result['moduleName']),
              (40000, 'com.ohos.sceneboard', 'phone_sceneboard'))
        return symbols[result['id']]

    source = load(SCENE)
    battery = constants(0x16a0f0, 0x16a1cd)
    bluetooth = constants(0x16c389, 0x16c592)
    wifi = constants(0x45c542, 0x45c69c)
    for record, index, dep in [(0x16a61e, 34, '/batterycomponent/'), (0x16a61e, 43, '@ohos:batteryInfo'),
                               (0x16a61e, 33, '@ohos:charger'), (0x16dc21, 7, '/bluetoothcomponent/'),
                               (0x45d1b9, 7, '/wificomponent/')]:
        check(dep in list(imports(record))[index][-1], True)

    cell_image = method(0x16a61e, 0x16b23a)
    cell_color = method(0x16a61e, 0x16bf41)
    charge = method(0x16a61e, 0x16b645)
    badge = method(0x16a61e, 0x16bbc3)
    ear_image = method(0x16dc21, 0x16e26a)
    ear_color = method(0x16dc21, 0x16e0b9)
    category = method(0x45d1b9, 0x45d8ad)
    signal = method(0x45d1b9, 0x45d890)
    layers = method(0x45d1b9, 0x45d5bb)
    activity = method(0x45d1b9, 0x45d62f)
    kinds = ['WIRED_QUICK', 'WIRED_SUPER_QUICK', 'WIRELESS_QUICK', 'WIRELESS_SUPER_QUICK']
    modules = {33: {'ChargeType': {k: k for k in kinds}}, 34: battery,
               43: {'BatteryPluggedType': {'WIRELESS': 'WIRELESS'}}}
    results = Counter()
    for kind, *values in rows:
        if kind == 'power':
            pct, speed, air, save, level, ink, inner, side = values
            pct = int(pct)
            wire = 'WIRELESS' if air == 'true' else 'WIRED'
            model = {'batterySoc': pct, 'batteryCharging': speed != 'NONE', 'batteryPluggedType': wire,
                     'chargerType': wire + '_' + ('SUPER_QUICK' if speed == 'SUPER' else speed),
                     'powerSaveMode': battery['POWER_SAVE_MODE_' + ('ON' if save == 'true' else 'OFF')],
                     'solidContentColor': '#223344', 'mIconConfig': {'showBatterySoc': False}}
            source_level = name(run(cell_image, {'v3': model}))
            source_ink = run(cell_color, {'v3': model}, modules=modules)
            check((source_level, source_ink), (f'battery_{level}percent', '#' + ink[2:].upper()))
            result = run(badge, {'v4': model}, modules=modules, calls={
                'getChargingImage': lambda v: run(charge, {'v4': v}, modules=modules)})
            check(name(result), inner)
            if speed != 'NONE':
                model['mIconConfig']['showBatterySoc'] = True
                check(name(run(charge, {'v4': model}, modules=modules)), side)
            if speed == 'NONE' and save == 'false':
                device = {'mBluetoothData': {'batteryValue': pct}, 'solidContentColor': '#223344',
                          'batteryLevelLowColor': bluetooth['BATTERY_ORANGE'],
                          'batteryLevelVeryLowColor': bluetooth['BATTERY_RED']}
                check(name(run(ear_image, {'v3': device})), f'device_battery_vertical_{level}percent')
                check(run(ear_color, {'v4': device}, modules={7: bluetooth}), source_ink)
                results['accessory_levels'] += 1
            results['power'] += 1
        elif kind == 'wifi':
            level, gen, plus, metered, flow, level_mask, flow_mask, icon = values
            key = 'DEFAULT' if gen == '0' else 'WIFI' + gen + ('_PLUS' if plus == 'true' else '')
            model = {'mWifiData': {'signalLevel': int(level), 'isMetered': metered == 'true',
                                    'isScreenOff': False}, 'signalLevelSymbolFontColor': [],
                     'solidContentColor': 1, 'opacityContentColor': 0}
            check(name(run(category, {'v4': wifi['CATEGORY_' + key]}, modules={7: wifi})), icon)
            def get_colors(v, n, size, extra):
                return run(layers, {'v8': v, 'v9': n, 'v10': size, 'v11': extra}, modules={'Array': 'Array'},
                           calls={'fill': lambda a, x: [x]*len(a), 'concat': lambda a, b: a+b})
            run(signal, {'v7': model}, calls={'getFontColorByLevel': get_colors,
                                             'isArrayEqual': lambda v, a, b: a == b})
            check(masks(model['signalLevelSymbolFontColor']), int(level_mask))
            mapped = {'IDLE': 'NONE', 'IN': 'DOWN', 'OUT': 'UP', 'BOTH': 'UP_DOWN'}[flow]
            check(masks(run(activity, {'v4': model, 'v5': wifi['DATA_FLOW_TYPE_' + mapped]},
                            modules={7: wifi})), int(flow_mask))
            results['wifi'] += 1
    check(dict(results), {'power': 1414, 'accessory_levels': 101, 'wifi': 120})
    return {'scene': source, **results}


def host(rows, entries):
    matches = {name: (kind, value) for mark, name, kind, value, *_ in rows if mark == 'drawable'}
    check(len(matches), sum(row[0] == 'drawable' for row in rows))
    for device in ('earphone', 'bluetooth'):
        for pct in range(10, 101, 10):
            check(matches['ic_hnstatusbar_' + device + '_battery' + str(pct)], (device, str(pct)))
    for level in range(5):
        for radio in ('wifi', 'wifi6', 'wifi7', 'wifi7_plus', 'charged_wifi'):
            check(matches[f'stat_sys_{radio}_signal_{level}'][0], 'wifi')
        check(matches[f'stat_sys_signal_{level}'][0], 'cell')
    for level in range(6):
        check(matches[f'stat_sys_signal_five_{level}'], ('cell', str(level)))
    for key, tech in [('type_2g', 'G2'), ('roam_type_2g', 'G2'), ('roam_type_4g', 'G4'), ('roam_type_h', 'H')]:
        check(matches['stat_sys_signal_'+key], ('radio', tech))
    for key in ('stat_sys_signal_type_waiting', 'stat_sys_signal_type_roam','stat_sys_data_connected_roam'):
        check(key in entries and key not in matches, True)
    for name in ('ic_statusbar_hd_warning', 'ic_headset_mic', 'stat_sys_wifi_no_internet',
                 'stat_sys_signal_null', 'stat_sys_signal_five_null', 'stat_sys_wifi2_6plus_signal_2',
                 'stat_sys_data_connected_5g_cust_available', 'ic_hnstatusbar_earservices_battery10'):
        check(name in entries and name not in matches, True)
    with (OUT / 'status-resources.tsv').open('w', encoding='utf8', newline='') as f:
        writer = csv.writer(f, delimiter='\t', lineterminator='\n')
        writer.writerow(['resource_id', 'name', 'handler', 'state'])
        for name, (kind, value) in sorted(matches.items()):
            writer.writerow([entries[name], name, kind, value])
    return dict(Counter(kind for kind, _ in matches.values()))


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--apk', type=Path, default=APK)
    args = parser.parse_args()
    OUT.mkdir(exist_ok=True, parents=True)
    sha, entries, rows = probe(ROOT / args.apk)
    report = {**compare(rows), 'systemui': sha, 'mapped': host(rows, entries)}
    (OUT / 'status-replay.json').write_text(json.dumps(report, indent=2) + '\n', encoding='utf8')
    print('P2 replay', report)
