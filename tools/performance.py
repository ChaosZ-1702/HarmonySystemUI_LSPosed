"""Measure the production view adapters in the disposable HarmonyLab AOSP guest.

The reference and treatment use the same Activity and synthetic view hierarchy. This is
a regression harness, not a benchmark of real SystemUI, power use or a phone. Offline:
python tools/performance.py --summarize work/reports/performance-standard.json
"""
import argparse
import base64
import csv
import gzip
import io
import json
import math
import re
from pathlib import Path
from statistics import median
from lab import Emulator, ROOT, TEST_APK
from matrix import digest

MOTION = ('open', 'slide', 'update')
METRICS = ['total_ns', 'draw_ns', 'layout_ns', 'gpu_ns', 'deadline_ns', 'unknown_delay_ns', 'intended_vsync_ns']


def ms(value):
    return round(value / 1e6, 3)


def rank(values, q):
    """Nearest-rank percentile; negative unsupported metrics are never treated as zero."""
    values = sorted(x for x in values if x >= 0)
    return ms(values[math.ceil(q / 100 * len(values)) - 1]) if values else 'n/a'


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def validate(sample):
    runs = sample['runs']
    require([r['active'] for r in runs] == [False, True, True, False], 'Expected ABBA')
    require(sample['maxLive'] == 11 and sample['refresh'] > 0, 'Invalid listener count or display')
    require(sample.get('templates') == 8, 'Expected eight measured notification templates')
    require(any(abs(hz - sample['refresh']) < .01 for hz in sample['supportedRates']), 'Unknown rate')
    for r in runs:
        expected = 55 if r['active'] else 0
        require(r['attached'] == r['closed'] == expected, 'Unbalanced listeners')
        require(r['glyphs'] == sample['glyphs'], 'Glyph cache growth')
        require(len(r['mount']) == 5 and r['idleMs'] >= 990, 'Incomplete trial')
        for b in [*r['mount'], *(r[k] for k in MOTION)]:
            require(b['frames'] and b['missedReports'] >= 0, 'Missing frame data')
            for frame in b['frames']:
                require(len(frame) == len(METRICS) and frame[0] >= 0, 'Invalid FrameMetrics')
        for k in MOTION:
            b = r[k]
            require(b['requested'] == 60 and len(b['frames']) >= b['requested'] * .8, 'Incomplete motion')
            require((b['updates'] >= 11 * 60 if r['active'] else b['updates'] == 0), 'Lost callbacks')
            costs = b['adapterNs']
            require(len(costs) == b['requested'] and min(costs) >= 0 and
                    (max(costs) > 0) == r['active'], 'Invalid adapter measurements')


def stats(runs, enabled, name, rate):
    trials = [r for r in runs if r['active'] == enabled]
    motion = name != 'mount'
    batches = [r[name] for r in trials] if motion else [b for r in trials for b in r['mount']]
    frames = [f for b in batches for f in (b['frames'] if motion else b['frames'][:1])]
    period = 1e9 / rate
    # Intervals include scheduler stalls and missing metric reports. Not compositor drop counts.
    gaps = [max(0, round((n[6] - p[6]) / period) - 1) for b in batches
            for p, n in zip(b['frames'], b['frames'][1:]) if n[6] > p[6] > 0] if motion else []
    totals = [f[0] for f in frames]
    eligible = [f for f in frames if f[4] > 0]
    samples = len(frames)
    result = dict(arm='B' if enabled else 'A', phase=name, samples=samples,
                  **{f'p{q}_ms': rank(totals, q) for q in (50, 90, 95, 99)},
                  deadline_samples=len(eligible), late=sum(f[0] > f[4] for f in eligible),
                  over_period=sum(x > period for x in totals),
                  missing_reports=sum(b['missedReports'] for b in batches),
                  skipped_intervals_est=sum(gaps) if gaps else 'n/a')
    for i in (1, 2, 3, 5):
        values = [f[i] for f in frames]
        for q in (50, 95):
            result[f'{METRICS[i][:-3]}_p{q}_ms'] = rank(values, q)
    alloc = [b['allocated'] for b in batches] if motion else []
    costs = [v for b in batches for v in b.get('adapterNs', [])]
    result.update(
        steps=sum(b['requested'] for b in batches) if motion else samples,
        adapter_updates=sum(b['updates'] for b in batches) if motion else 'n/a',
        adapter_p50_ms=rank(costs, 50), adapter_p95_ms=rank(costs, 95),
        allocated_bytes_per_step=round(sum(alloc) / sum(b['requested'] for b in batches))
        if alloc and min(alloc) >= 0 else 'n/a')
    return result


def aggregate(doc):
    samples = doc['samples']
    require(len(samples) > 0 and doc['metrics'] == METRICS, 'Unsupported measurement schema')
    first = samples[0]
    for sample in samples:
        validate(sample)
        for field in ('refresh', 'width', 'height', 'density', 'glyphs', 'maxLive'):
            require(first[field] == sample[field], 'Environment changed: ' + field)
    runs = [r for s in samples for r in s['runs']]
    rows, resources = [], []
    for enabled in (False, True):
        subset = [r for r in runs if r['active'] == enabled]
        for phase in ('mount', *MOTION):
            rows.append(stats(runs, enabled, phase, first['refresh']))
        resources.append({
            'arm': 'B' if enabled else 'A',
            'pssVisibleMedianKb': median(r['pssVisibleKb'] for r in subset),
            'pssVisiblePeakKb': max(r['pssVisibleKb'] for r in subset),
            'pssAfterMedianKb': median(r['pssAfterKb'] for r in subset),
            'pssAfterMinusBeforeMedianKb': median(r['pssAfterKb'] - r['pssBeforeKb'] for r in subset),
            'thermal': sorted({r[t] for t in ('thermalBefore', 'thermalAfter') for r in subset}),
            **{k: sum(r[k] for r in subset) for k in ('idleMs', 'idleFrames', 'idleProcessCpuMs',
                                                     'idleUpdates', 'attached', 'closed')},
        })
    return {'frames': rows, 'resources': resources}


def table(rows):
    stream = io.StringIO()
    writer = csv.DictWriter(stream, fieldnames=list(rows[0]), delimiter='\t', lineterminator='\n')
    writer.writeheader()
    writer.writerows(rows)
    return stream.getvalue()


def brief(summary):
    keys = ['arm', 'phase', 'samples', 'p50_ms', 'p95_ms', 'late', 'adapter_p95_ms', 'allocated_bytes_per_step']
    print(table([{k: row[k] for k in keys} for row in summary['frames']]), end='')
    print(table(summary['resources']), end='')


def main():
    p = argparse.ArgumentParser(description=__doc__)
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument('--serial', help='Dedicated emulator-NNNN serial only')
    mode.add_argument('--summarize', type=Path, help='Recompute a saved report, offline')
    p.add_argument('--local-symbols', action='store_true')
    p.add_argument('--runs', type=int, default=2, choices=range(1, 11), help='Number of ABBA cycles')
    args = p.parse_args()
    if args.summarize:
        doc = json.loads(args.summarize.read_text(encoding='utf-8'))
        summary = aggregate(doc)
        require(doc.get('summary', summary) == summary, 'Stored summary differs from raw samples')
        brief(summary)
        return

    device = Emulator(args.serial, 'HarmonyLab')
    apk = device.install(args.local_symbols)
    report_dir = ROOT/'work/reports'
    report_dir.mkdir(parents=True, exist_ok=True)
    name = 'performance-' + ('local' if args.local_symbols else 'standard')
    doc = {'app': digest(apk), 'test': digest(TEST_APK), 'emulator': device.name,
           'sdk': device.shell('getprop', 'ro.build.version.sdk'), 'metrics': METRICS, 'samples': []}
    require(doc['sdk'] == '37', 'Expected HarmonyLab API 37')
    for i in range(args.runs):
        response = device.instrument('perf', timeout=240)
        data = re.search(r'\bdata=(\S+)', response)
        require(data, 'Missing instrumentation payload')
        sample = json.loads(gzip.decompress(base64.b64decode(data[1], validate=True)))
        validate(sample)
        require((sample['glyphs'] > 0) == args.local_symbols, 'Unexpected symbol variant')
        doc['samples'].append(sample)
        print(f"ABBA {i + 1}/{args.runs} {sample['refresh']:.2f} Hz", flush=True)
    device.confirm()
    doc['installedPairVerified'] = True
    summary = doc['summary'] = aggregate(doc)
    (report_dir/(name+'.json')).write_text(json.dumps(doc, separators=(',', ':'))+'\n', encoding='utf-8')
    (report_dir/(name+'.tsv')).write_text(table(summary['frames']), encoding='utf-8', newline='\n')
    brief(summary)


if __name__ == '__main__':
    main()
