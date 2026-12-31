"""Opt-in, read-only handoff helper for an authorized owner of the target phone.

No install, settings change, restart, simulated input, raw dumps, logs or notifications.
Supply --authorized-read and an explicit device. Only matching hosts may be measured.
The owner performs one gesture during the specified window. The label is user-provided.
"""
import argparse
from collections import defaultdict
import json
import re
import subprocess
import sys
import time

from build import ROOT
from performance import rank

COMPAT = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/core/Compatibility.java'
APK = '/system/priv-app/SystemUI/SystemUI.apk'
# Commands are constant. Filter the device side before any data reaches the workstation.
COMMANDS = {
    'model': 'getprop ro.product.model',
    'sdk': 'getprop ro.build.version.sdk',
    'display': 'getprop ro.build.display.id',
    'incremental': 'getprop ro.build.version.incremental',
    'fingerprint': 'getprop ro.build.fingerprint',
    'path': 'pm path com.android.systemui',
    'version': "dumpsys package com.android.systemui | grep '^[[:space:]]*versionName='",
    'code': "cmd package list packages -s --show-versioncode com.android.systemui | grep '^package:com.android.systemui '",
    'sha': 'sha256sum ' + APK,
    'size': 'wm size',
    'density': 'wm density',
    'rates': "cmd display get-displays | grep '^Display id 0:' | grep -Eo 'renderFrameRate [0-9.]+|fps=[0-9.]+'",
    'pss': "dumpsys meminfo -s com.android.systemui | grep 'TOTAL PSS:'",
    'thermal': "dumpsys thermalservice | grep 'Thermal Status:'",
    'frames': "dumpsys gfxinfo com.android.systemui framestats | grep -E '^(Flags,[a-zA-Z,]+|[0-9,-]+)$'",
}


def query(serial):
    if not re.fullmatch(r'[A-Za-z0-9][A-Za-z0-9.:_-]{0,127}', serial):
        raise ValueError('Invalid serial format')

    def read(key):
        try:
            p = subprocess.run(['adb', '-s', serial, 'shell', COMMANDS[key]], capture_output=True, timeout=25)
        except (OSError, subprocess.TimeoutExpired):
            raise ValueError('ADB unavailable or timed out during ' + key) from None
        if p.returncode != 0:
            return ''
        return p.stdout.decode('utf-8', 'replace').strip()
    return read


def spec():
    values = COMPAT.read_text(encoding='utf-8')
    return dict(re.findall(r'public static final (?:String|int|long) (\w+) = "?([^";\n]+)"?;', values))


def rate_info(read):
    raw = read('rates')
    def rates(pattern):
        return sorted({round(float(s), 3) for s in re.findall(pattern, raw) if 1 <= float(s) <= 1000})
    current = rates(r'renderFrameRate ([0-9]+(?:[.][0-9]+)?)')
    return dict(renderHz=current[0] if len(current) == 1 else None,
                modeHz=rates(r'fps=([0-9]+(?:[.][0-9]+)?)'))


def inspect(read):
    target = spec()
    checks = {'model': read('model') == target['MODEL'], 'sdk': read('sdk') == target['SDK']}
    result = dict(matches=False, checks=checks)
    if not all(checks.values()):
        return result
    fingerprint = read('fingerprint')
    values = '\n'.join((read('display'), read('incremental'), fingerprint))
    builds = re.findall(r'(?<![0-9.])\d+[.]\d+[.]\d+[.]\d+[(]C[0-9A-Z]+[)]|'
                        r'(?<![A-Za-z0-9])\d+DLDLD\d+C\d+E\d+(?![A-Za-z0-9])', values)
    checks['release'] = bool(builds) and set(builds) <= {target['RELEASE'], target['BUILD_CODE']}
    checks['fingerprintPresent'] = bool(fingerprint) and fingerprint.lower() != 'unknown'
    checks['singleBase'] = read('path') == 'package:' + APK
    checks['version'] = read('version') == 'versionName=' + target['VERSION_NAME']
    checks['versionCode'] = (read('code') == 'package:com.android.systemui versionCode:'
                             + target['VERSION_CODE'].removesuffix('L'))
    if not all(checks.values()):
        return result
    checksum = read('sha').split()
    checks['apkHash'] = len(checksum) == 2 and checksum == [target['APK_SHA256'], APK]
    if not checks['apkHash']:
        return result
    result.update(matches=True, display=rate_info(read))
    for k, rx in [('size', r'(\d+x\d+)'), ('density', r'(\d+)')]:
        value = read(k)
        for title in ('Physical', 'Override'):
            matches = re.search(title + ' ' + k + ': ' + rx + r'\b', value)
            result['display'][title.lower() + k.title()] = matches[1] if matches else None
    return result


def resources(read):
    def number(key, pattern):
        match = re.search(pattern, read(key))
        return int(match[1]) if match else None
    return {**rate_info(read), 'pssKb': number('pss', r'TOTAL PSS:\s*(\d+)'),
            'thermal': number('thermal', r'Thermal Status:\s*(\d+)')}


def frames(raw):
    """Return the timing columns only. Drop flagged and incomplete rows. Keep distinct windows."""
    columns = None
    rows = []
    wanted = ('Flags', 'IntendedVsync', 'FrameCompleted', 'FrameDeadline', 'FrameInterval')
    for line in raw.splitlines():
        fields = line.strip().rstrip(',').split(',')
        if fields[0] == 'Flags':
            columns = [fields.index(k) for k in wanted] if set(wanted) <= set(fields) else None
        elif columns and len(fields) > max(columns):
            try:
                flags, start, end, deadline, period = (int(fields[i]) for i in columns)
            except ValueError:
                continue
            if flags == 0 and 0 < start < end < 2**63 - 1 and 0 < period < 1_000_000_000:
                rows.append((start, end, deadline, period))
    if not rows:
        raise ValueError('No usable frame history available, no conclusion')
    return rows


def summarize(before, after):
    # A global time boundary excludes stale windows without recording any window names.
    cutoff = max(f[0] for f in before)
    buckets = defaultdict(list)
    for start, end, deadline, period in after:
        if start > cutoff:
            budget = deadline - start if start < deadline < 2**63 - 1 else None
            buckets[round(1e9 / period, 2)].append([end - start, budget])
    if not buckets:
        raise ValueError('No newer completed frames. Cannot infer zero wakeups or smooth rendering.')
    report = []
    for hz, values in sorted(buckets.items()):
        durations = [r[0] for r in values]
        valid = [r for r in values if r[1] is not None]
        report.append(dict(hz=hz, count=len(values), deadlineSamples=len(valid),
                           late=sum(duration > budget for duration, budget in valid),
                           **{f'p{q}Ms': rank(durations, q) for q in (50, 95, 99)},
                           durationAndBudgetNs=values))
    return report


def measure(read, label, seconds):
    initial = resources(read)
    prior = frames(read('frames'))
    print(f'Begin {label} for {seconds}s. Perform one manual action now.', file=sys.stderr, flush=True)
    time.sleep(seconds)
    after = frames(read('frames'))
    print('Sampling stopped.', file=sys.stderr)
    return dict(manualLabel=label, requestedSeconds=seconds, before=initial, after=resources(read),
                recentFrames=summarize(prior, after))


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True)
    p.add_argument('--authorized-read', action='store_true', required=True,
                   help='The device owner authorized read-only compatibility and optional timing queries')
    p.add_argument('--measure', choices=('baseline', 'module'))
    p.add_argument('--seconds', type=int, choices=range(1, 11), default=3)
    p.add_argument('--save', action='store_true', help='Store the anonymous JSON under work/reports')
    args = p.parse_args()
    read = query(args.serial)
    result = inspect(read)
    if result['matches'] and args.measure:
        result['capture'] = measure(read, args.measure, args.seconds)
    doc = json.dumps(result, indent=2)
    print(doc)
    if args.save:
        directory = ROOT / 'work' / 'reports'
        directory.mkdir(parents=True, exist_ok=True)
        target = directory / ('device-' + (args.measure or 'compatibility') + '-' + str(time.time_ns()) + '.json')
        target.write_text(doc + '\n', encoding='utf-8', newline='\n')
        print(target.relative_to(ROOT), file=sys.stderr)
    if not result['matches']:
        raise SystemExit('Target unconfirmed or unsupported. Keep the module off.')


if __name__ == '__main__':
    try:
        main()
    except (ValueError, OSError) as error:
        raise SystemExit('Read-only check failed: ' + str(error))
