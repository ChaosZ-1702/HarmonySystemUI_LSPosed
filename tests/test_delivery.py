"""Offline tests for the author's handoff and evidence checks. Never accesses a device."""
import json
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / 'tools'))
import acceptance
import build
from lab import Emulator
import device_check as dc
from matrix import CASES, asdict, expected


def fixture():
    return {
        'model': 'PTP-AN10', 'sdk': '37', 'display': 'PTP-AN10 11.0.0.125(C00E125R102P1)',
        'incremental': '11DLDLD125C00E125', 'fingerprint': 'fake/test/build',
        'version': 'versionName=17.0.0.1', 'code': 'package:com.android.systemui versionCode:1700000001',
        'path': 'package:' + dc.APK, 'sha': dc.spec()['APK_SHA256'] + '  ' + dc.APK,
        'size': 'Physical size: 1280x2800\nOverride size: 1024x2240',
        'density': 'Physical density: 560', 'rates': 'renderFrameRate 90.001\nfps=120.0001\nfps=60\nfps=60',
    }


class HandoffTest(unittest.TestCase):
    def test_sdk_checkout_path(self):
        root = build.ROOT / '模拟交接 with spaces'
        tool = build.ROOT / 'sdk' / 'aapt2'
        outside = build.ROOT / 'outside.apk'
        with patch.object(build, 'ROOT', root), patch.object(build, 'run') as submit:
            build.sdk_run(tool, 'compile', '--dir', root / 'app/src/main/res', '-o',
                          root / 'work/out.zip', outside, stdout=-1)
            submit.assert_called_once_with(tool, 'compile', '--dir', Path('app/src/main/res'), '-o',
                                           Path('work/out.zip'), outside, cwd=root, stdout=-1)

    def test_supported(self):
        doc = dc.inspect(fixture().__getitem__)
        self.assertTrue(doc['matches'])
        self.assertNotIn('fake/test', json.dumps(doc))
        self.assertEqual(doc['display'], dict(renderHz=90.001, modeHz=[60, 120],
                         physicalSize='1280x2800', overrideSize='1024x2240',
                         physicalDensity='560', overrideDensity=None))

    def test_conflicts_and_missing_values(self):
        for key in ['model', 'sdk', 'fingerprint', 'path', 'version', 'code', 'sha']:
            with self.subTest(key=key):
                values = fixture()
                values[key] = ''
                self.assertFalse(dc.inspect(values.__getitem__)['matches'])
        for key, wrong in [('display', '11.0.0.125(C00E125R102P2)'),
                           ('incremental', '11DLDLD126C00E125'),
                           ('sha', 'f' * 64 + ' ' + dc.APK),
                           ('code', 'package:com.android.systemui versionCode:1700000002'),
                           ('path', 'package:/data/app/updated.apk')]:
            values = fixture()
            values[key] = wrong
            self.assertFalse(dc.inspect(values.__getitem__)['matches'])

    def test_no_fallback_commands(self):
        queries = []
        self.assertFalse(dc.inspect(lambda key: queries.append(key) or '')['matches'])
        self.assertEqual(queries, ['model', 'sdk'])
        with self.assertRaises(ValueError):
            dc.query('device;touch')
        with patch('device_check.subprocess.run') as run:
            run.return_value.returncode = 1
            self.assertEqual(dc.query('emulator-5582')('sha'), '')
            self.assertEqual(run.call_args.args[0], ['adb', '-s', 'emulator-5582', 'shell',
                                                    'sha256sum /system/priv-app/SystemUI/SystemUI.apk'])

    def test_timing(self):
        rows = dc.frames('Flags,IntendedVsync,FrameDeadline,FrameCompleted,FrameInterval,\n'
                         '0,1,5,6,16666666,\n'
                         '1,9,12,13,16666666,\n'
                         '0,10,25,0,16666666,\n'
                         '0,11,9223372036854775807,16,16666666,\n'
                         'Flags,FrameDeadline,FrameInterval,FrameCompleted,IntendedVsync,\n'
                         '0,23,16666666,24,15,\n'
                         '0,26,8333333,22,16,\n'
                         '0,29,0,33,20,\n')
        self.assertEqual(len(rows), 4)
        by_rate = dc.summarize(rows[:1], rows)
        self.assertEqual([r['hz'] for r in by_rate], [60, 120])
        self.assertEqual(by_rate[0]['durationAndBudgetNs'], [[5, None], [9, 8]])
        self.assertEqual(by_rate[0]['deadlineSamples'], 1)
        self.assertEqual(by_rate[0]['late'], 1)
        self.assertEqual(by_rate[1]['late'], 0)
        with self.assertRaises(ValueError):
            dc.summarize(rows, rows)
        with self.assertRaises(ValueError):
            dc.frames('Flags,IntendedVsync,\n0,1,\n')


class EvidenceTest(unittest.TestCase):
    def test_matrix(self):
        doc = dict(restored=True, cases={}, transitions={
            'contrast': {'changes': '2', 'restored': 'true'},
            'rotation': {'rotations': '3', 'pending': 'cancelled', 'editor': 'cleared', 'undo': '2'},
            'split': {'split': 'true', 'width': '1280', 'height': '1382'}})
        for k, c in CASES.items():
            doc['cases'][k] = {'input': asdict(c), 'observed': dict(**expected(c), stream='HARMONY_PASS',
                               checks='1', labels='1', headings='1', actions='1'), 'adapterChecks': 3,
                               'roll': 'native-0.0-rtl' if k == 'rtl' else 'adapted'}
        acceptance.check_matrix(doc)
        doc['cases']['rtl']['roll'] = 'adapted'
        with self.assertRaises(ValueError):
            acceptance.check_matrix(doc)
        doc['cases']['rtl']['roll'] = 'native-0.0-rtl'
        doc['cases']['short']['observed']['height'] = '123'
        with self.assertRaises(ValueError):
            acceptance.check_matrix(doc)

    def test_installed_identity(self):
        path = '/data/app/~~test/foo/base.apk'
        guest = object.__new__(Emulator)
        fixture = Path(__file__)
        guest.pair = {'test': fixture}
        guest.hashes = guest.files()
        sha = guest.hashes[fixture.name]
        with patch.object(guest, 'shell', side_effect=['package:' + path, sha + '  ' + path]):
            self.assertEqual(guest.confirm(), guest.hashes)
        for output in (['package:' + path, '0'*64 + '  ' + path],
                       ['package:/data/app/../../etc/base.apk'], ['package:' + path + ';id'],
                       ['package:' + path + '\npackage:' + path]):
            with patch.object(guest, 'shell', side_effect=output), self.assertRaises(RuntimeError):
                guest.confirm()
        guest.hashes = {fixture.name: '0'*64}
        with self.assertRaises(RuntimeError):
            guest.confirm()

    def test_wrong_build_and_failed_run(self):
        bad = dict(avd='HarmonyLab', sdk='37', mode='clock', installedPairVerified=True, sha256={'test': '0'*64, 'app': '1'*64})
        with self.assertRaises(ValueError):
            acceptance.check_lab(bad, 'clock', {'file': 'app', 'sha256': '2'*64}, 'test')
        with self.assertRaises(ValueError):
            acceptance.stream('INSTRUMENTATION_RESULT: stream=HARMONY_PASS checks=999\nINSTRUMENTATION_CODE: 0')


if __name__ == '__main__':
    unittest.main()
