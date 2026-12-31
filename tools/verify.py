"""Run deterministic checks first. Options add verified sources, APKs or an isolated AVD.

Default: JDK 17 and Python standard library. No device and no downloads.
--snapshot needs restored firmware, requirements.txt and Android SDK tools.
--build may fill the integrity-checked Maven cache unless --offline is given.
--emulator requires an explicit HarmonyLab emulator and implies --build.
"""
import argparse
import hashlib
import json
import os
from pathlib import Path
import subprocess
import sys
import time

from build import ROOT, WORK

REPLAYS = ('reference', 'phone', 'status', 'clock', 'capsule', 'banner', 'panel', 'control',
           'tile', 'media', 'slider', 'notice', 'effects')


def fingerprint():
    """Hash the build and test inputs, independent of checkout location and text EOL."""
    paths = ['settings.gradle', 'build.gradle', 'gradle.properties', 'gradle/wrapper/*',
             'gradlew', 'gradlew.bat', 'app/build.gradle', 'app/src/**/*', 'samples/build.gradle',
             'samples/src/**/*', 'tests/*.java', 'tests/*.py', 'tools/*.py', 'tools/isa.yaml', 'requirements*.txt',
             'reports/behavior.tsv', 'reports/host-contract.tsv', 'reports/control-symbols.tsv',
             'reports/symbols.tsv', 'reports/ark-records.tsv', 'reports/resources.tsv',
             'snapshot/inventory.tsv', 'snapshot/ARCHIVES.sha256']
    digest = hashlib.sha256()
    files = sorted({p.relative_to(ROOT).as_posix() for pattern in paths for p in ROOT.glob(pattern)
                    if p.is_file() and p.name not in ('.DS_Store', 'Thumbs.db')})
    for rel in files:
        blob = (ROOT / rel).read_bytes()
        if b'\0' not in blob:
            blob = blob.replace(b'\r\n', b'\n')
        digest.update(rel.encode('utf-8') + b'\0' + hashlib.sha256(blob).digest())
    return dict(sha256=digest.hexdigest(), files=len(files))


def steps(args):
    yield ['check_behavior', '--catalog-only']
    yield ['test']
    if args.snapshot:
        yield ['restore', '--verify', '--crc']
        yield ['host_dex', '--index']
        yield ['check_host']
        yield ['check_companions']
        for replay in REPLAYS:
            yield [replay + '_replay']
        yield ['check_behavior']
    if not (args.build or args.emulator):
        return
    build = ['build']
    if args.offline:
        build.append('--offline')
    if args.emulator:
        build.append('--tests')
    yield build
    yield [*build, '--samples']
    if args.local_symbols:
        yield ['symbols']
        yield ['toggle_symbols']
        yield [*build, '--local-symbols']
        yield ['audit_apk']
    else:
        for kind in ('standard', 'samples'):
            yield ['audit_apk', '--kind', kind]
    if args.emulator:
        serial = ['--serial', args.emulator]
        yield ['lab', *serial, '--samples']
        for flags in ([[], ['--local-symbols']] if args.local_symbols else [[]]):
            for mode in ['standard', 'templates']:
                yield ['lab', *serial, *flags, '--mode', mode]
            yield ['matrix', *serial, *flags]
            yield ['performance', *serial, *flags]
            if args.clock:
                yield ['lab', *serial, *flags, '--mode', 'clock']


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--snapshot', action='store_true', help='Verify both already-restored source trees and run all replays')
    p.add_argument('--build', action='store_true', help='Build and audit the standard module and sample app')
    p.add_argument('--offline', action='store_true', help='Forbid Maven downloads')
    p.add_argument('--local-symbols', action='store_true', help='Also generate and test private, local-only assets')
    p.add_argument('--emulator', metavar='emulator-NNNN', help='Install and test only in the disposable HarmonyLab guest')
    p.add_argument('--clock', action='store_true', help='Include a real 15-minute timeout per emulator variant')
    args = p.parse_args()
    if args.local_symbols and not (args.build or args.emulator):
        p.error('--local-symbols requires --build or --emulator')
    if args.clock and not args.emulator:
        p.error('--clock requires --emulator')
    if args.emulator:
        from lab import Emulator
        guest = Emulator(args.emulator, 'HarmonyLab')
        if guest.shell('getprop', 'ro.build.version.sdk') != '37':
            p.error('Expected Android API 37 in HarmonyLab')
    profile = 'emulator' if args.emulator else 'build' if args.build else 'snapshot' if args.snapshot else 'quick'
    dest = WORK / 'reports' / ('verified-' + profile + '.json')
    dest.parent.mkdir(exist_ok=True, parents=True)
    report = dict(profile=profile, inputs=fingerprint(), completed=[], passed=False)
    env = dict(os.environ, PYTHONUTF8='1')
    try:
        for command in steps(args):
            name, *flags = command
            # Do not collect machine paths or serial numbers in the report.
            description = ' '.join(s if s != args.emulator else 'HarmonyLab' for s in command)
            report['current'] = description
            print('>>>', description, flush=True)
            start = time.monotonic()
            result = subprocess.run([sys.executable, '-X', 'utf8', ROOT / 'tools' / (name + '.py'), *flags],
                                    cwd=ROOT, env=env)
            if result.returncode:
                raise SystemExit(f'FAIL {description}, exit {result.returncode}')
            report['completed'].append(dict(check=description, elapsedMs=round((time.monotonic()-start)*1000)))
        if fingerprint() != report['inputs']:
            raise SystemExit('Inputs changed during verification. Rerun with a stable source tree.')
        del report['current']
        report['passed'] = True
    finally:
        dest.write_text(json.dumps(report, indent=2) + '\n', encoding='utf-8', newline='\n')
    print('PASS', len(report['completed']), 'checks.', dest.relative_to(ROOT))


if __name__ == '__main__':
    main()
