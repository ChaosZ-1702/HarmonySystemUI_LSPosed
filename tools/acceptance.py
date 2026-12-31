"""Cross-check the published evidence offline using just Python.

This checks consistency and recomputes statistics. It is not remote attestation, a
substitute for signing checks on actual binaries, or proof of any physical phone test.
"""
import argparse
from dataclasses import asdict
import hashlib
import json
from pathlib import Path
import re
from types import SimpleNamespace

from build import PACKAGE, SAMPLE_PACKAGE, ROOT
from lab import TEST_APK, SAMPLE_TEST
from matrix import CASES, expected
from performance import require, aggregate
from verify import fingerprint, steps

PHONE_HOST = 'com.android.systemui'
KINDS = ('standard', 'local', 'samples')
MODES = ('standard', 'templates', 'clock')
PUBLISHED = ROOT / 'reports' / 'verification'


def digest(value):
    return re.fullmatch(r'[a-f0-9]{64}', value) is not None


def check_audit(kind, item, gradle):
    samples = kind == 'samples'
    require(item['package'] == (SAMPLE_PACKAGE if samples else PACKAGE), 'Wrong package')
    require(item['aligned'] and item['debuggable'] is gradle and not item['backup'], 'Build flags')
    require(item['minSdk'] == 33 and item['targetSdk'] == 37, 'SDK')
    require(item['permissions'] == (['android.permission.POST_NOTIFICATIONS'] if samples else []),
            'Unexpected permissions')
    require(item['scope'] == ([] if samples else [PHONE_HOST]), 'Unexpected scope')
    require(item['moduleApi'] == (None if samples else [101, 102]), 'Unexpected module API')
    require(item['bytes'] > 0 and item['classes'] > 0 and item['dex'], 'Empty build')
    require(set(item['assets']) == ({'assets/status.bin', 'assets/toggles.bin'} if kind == 'local' else set()),
            'Asset selection')
    require(all(digest(h) for h in [item['sha256'], item['signerSha256'], *item['dex'].values(),
                                    *item['assets'].values()]), 'Malformed digest')


def check_lab(item, mode, apk, runner):
    require(item['avd'] == 'HarmonyLab' and item['sdk'] == '37' and item['mode'] == mode,
            'Wrong emulator or mode')
    require(item['installedPairVerified'] is True, 'Installed APK check missing')
    require(item['sha256'] == {apk['file']: apk['sha256'], runner: item['sha256'][runner]}
            and digest(item['sha256'][runner]), 'Instrumentation pair mismatch')
    return item['result']


def stream(result, outcome='HARMONY_PASS'):
    require(result.startswith('INSTRUMENTATION_RESULT: stream=' + outcome + ' ')
            and result.rstrip().endswith('INSTRUMENTATION_CODE: -1'), 'Missing success record')
    fields = dict(re.findall(r'(\w+)=([\w.-]+)', result))
    require(int(fields['checks']) > 0, 'No checks recorded')
    return fields


def check_matrix(doc):
    require(doc['restored'] is True and set(doc['cases']) == set(CASES), 'Display matrix incomplete')
    for name, c in CASES.items():
        case = doc['cases'][name]
        values = case['observed']
        require('failure' not in case and case['input'] == asdict(c), name + ' input mismatch')
        require(all(values[k] == v for k, v in expected(c).items()), name + ' display mismatch')
        require(values['stream'] == 'HARMONY_PASS' and all(int(values[k]) > 0
                for k in ('checks', 'labels', 'headings', 'actions')), name + ' incomplete')
        if name in ('base', 'rtl'):
            require(case['adapterChecks'] > 0 and (case['roll'] == 'adapted' if name == 'base'
                    else case['roll'].startswith('native-0.0-')), name + ' control motion')
    t = doc['transitions']
    require(t['contrast']['changes'] == '2' and t['contrast']['restored'] == 'true', 'Contrast')
    require(t['rotation']['rotations'] == '3' and t['rotation']['pending'] == 'cancelled'
            and t['rotation']['editor'] == 'cleared' and t['rotation']['undo'] == '2', 'Rotation')
    require(t['split']['split'] == 'true' and int(t['split']['width']) > 0
            and 0 < int(t['split']['height']) < CASES['base'].height, 'Split window')


def check(root, apks=None):
    def read(name):
        return json.loads((root / (name + '.json')).read_text(encoding='utf-8'))

    data = read('verified-snapshot')
    spec = SimpleNamespace(snapshot=True, build=False, emulator=None)
    commands = [' '.join(stmt) for stmt in steps(spec)]
    require(data['profile'] == 'snapshot' and data['passed'] is True
            and [v['check'] for v in data['completed']] == commands, 'Snapshot run incomplete')
    require(data['inputs'] == fingerprint(), 'Source inputs differ from recorded verification')
    print('Source', data['inputs']['sha256'], len(commands), 'snapshot steps')
    builds = read('audit')
    require(set(builds) == set(KINDS), 'Missing APK report')
    gradle = {k: read('audit-' + k + '-gradle')[k] for k in KINDS}
    for name, series in (('direct', builds), ('Gradle', gradle)):
        require(len({a['signerSha256'] for a in series.values()}) == 1, name + ' signer mismatch')
        for kind, apk in series.items():
            check_audit(kind, apk, name == 'Gradle')
            if name == 'direct' and apks is not None:
                require(apk['file'] == 'HarmonySystemUI-' + ('debug' if kind == 'standard' else kind) + '.apk',
                        'Unexpected APK file')
                blob = (apks / apk['file']).read_bytes()
                require(len(blob) == apk['bytes'] and hashlib.sha256(blob).hexdigest() == apk['sha256'],
                        'Local APK differs: ' + kind)
        print(name, len(series), 'packages verified against the recorded manifest and signature checks')
    require(builds['standard']['dex'] == builds['local']['dex'], 'Different variant code')
    require(builds['local']['assets'] == gradle['local']['assets'], 'Different private assets')
    samples = check_lab(read('lab-samples'), 'samples', builds['samples'], SAMPLE_TEST.name)
    require(samples['permission_restored'] is True, 'Sample permission not restored')
    for mode in ('denied', 'allowed'):
        values = stream(samples[mode], 'SAMPLES_PASS ' + mode)
        require(values['remaining'] == '0', 'Notifications not cleared')
        print('Samples', mode, values['checks'], 'checks')
    for kind in ('standard', 'local'):
        apk = builds[kind]
        runners, results = set(), {}
        for mode in MODES:
            doc = read('lab-' + mode + '-' + kind)
            results[mode] = stream(check_lab(doc, mode, apk, TEST_APK.name))
            runners.add(doc['sha256'][TEST_APK.name])
        require(len(runners) == 1, 'Changed runner')
        require(results['standard']['roll'] == 'adapted', 'Missing normal rollout')
        timer = results['clock']
        require(timer['minutes'] == '15' and int(timer['elapsed_ms']) >= 900000
                and timer['idle_updates'] == '0' and int(timer['updates']) > 0, 'Clock timeout')
        matrix = read('ui-matrix-' + kind)
        perf = read('performance-' + kind)
        for doc in (matrix, perf):
            require(doc['installedPairVerified'] is True, 'Installed APK check missing')
            require(doc['emulator'] == 'HarmonyLab' and doc['app'] == apk['sha256']
                    and doc['test'] in runners, 'Matrix or measurement from another build')
        check_matrix(matrix)
        require(perf['sdk'] == '37' and len(perf['samples']) >= 2, 'Insufficient performance trials')
        require(perf['samples'][0]['glyphs'] == (223 if kind == 'local' else 0), 'Glyph count')
        summary = aggregate(perf)
        require(summary == perf['summary'], 'Frame or resource statistics do not match')
        print(kind, {k: v['checks'] for k, v in results.items()}, len(CASES), 'display cases,',
              len(matrix['transitions']), 'transitions,', sum(row['samples'] for row in summary['frames']),
              'frame samples')
    print('PASS offline evidence consistency. Physical device status: unverified.')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--reports', type=Path, default=PUBLISHED, help='Evidence directory')
    p.add_argument('--apks', type=Path, help='Additionally compare the three locally delivered APKs')
    args = p.parse_args()
    try:
        check(args.reports, args.apks)
    except (ValueError, KeyError, TypeError, OSError, IndexError) as error:
        raise SystemExit('FAIL: ' + str(error))
