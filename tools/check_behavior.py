"""Check the behavior ledger against the snapshot, tests, ABC opcodes and indexed DEX.

--catalog-only checks tracked files without an SDK, firmware or Python packages.
Full verification also needs tools/host_dex.py --index and tools/control_replay.py.
This validates traceability, never a physical test result.
"""
import argparse
import csv
import re
from collections import Counter, defaultdict
from pathlib import Path

from host_dex import DEST, ROOT

LEDGER = ROOT / 'reports/behavior.tsv'
FIELDS = ('id scene source sha256 format record record_offset method method_offset pc opcode '
          'input condition state action fallback honor tests observed evidence remaining').split()
LEVELS = ('原件命中', '分支已追通', '离线回放通过')
DEX = re.compile(r'(\S+) (classes\d*\.dex)@(0x[0-9a-f]+)')


def require(condition, msg):
    if not condition:
        raise ValueError(msg)


def table(path):
    with path.open(encoding='utf-8-sig', newline='') as src:
        yield from csv.DictReader(src, delimiter='\t')


def inventory():
    out = defaultdict(set)
    for row in table(ROOT / 'snapshot/inventory.tsv'):
        out[Path(row['path']).name].add(row['sha256'])
    return out


def test_names():
    paths = [ROOT / 'tools', ROOT / 'tests', ROOT / 'app/src/androidTest', ROOT / 'samples/src/androidTest']
    return {f.stem for d in paths for f in d.rglob('*') if f.suffix in {'.py', '.java'}}


def dex_name(signature):
    return signature.split(';->')[0].rsplit('/', 1)[-1]+'.'+signature.split(';->')[1].split('(')[0]


def host_index(digest, targets):
    require((DEST / 'sha256').read_text(encoding='ascii').strip() == digest,
            'Regenerate the verified SystemUI index')
    result = defaultdict(list)
    with (DEST / 'members.tsv').open(encoding='utf-8') as src:
        for line in src:
            name, offset, kind, signature, *rest = line.rstrip().split('\t')
            if kind == 'class':
                class_at = offset
            elif kind == 'method' and offset in targets:
                result[(name,offset)].append((dex_name(signature), signature, class_at))
    return result


def check_abc(grouped):
    from trace_abc import load, method_info, ark
    for package, cases in grouped.items():
        sha = load(package)
        for item in cases:
            label = item['id']
            rec = int(item['record_offset'], 16)
            require(sha == item['sha256'] and ark.string(rec) == item['record'], label+' record')
            mid = int(item['method_offset'], 16)
            methods = [s for s in method_info(rec) if s[0] == mid and s[1] == item['method']]
            require(len(methods) == 1, label+' method')
            pc = int(item['pc'], 16)
            code = methods[0][2]
            hits = [s for s in ark.dis(code,mid,targets=True) if int(s.split()[0],16) == pc]
            require(len(hits) == 1 and hits[0].split()[1] == item['opcode'], label+' instruction')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--catalog-only', action='store_true')
    args = parser.parse_args()
    cases = list(table(LEDGER))
    require(cases and list(cases[0]) == FIELDS, 'Unexpected ledger schema')
    known = inventory()
    records = {(r['package'], r['offset'], r['record']) for r in table(ROOT/'reports/ark-records.tsv')}
    scripts = test_names()
    grouped = defaultdict(list)
    ports = {}
    addresses = {}
    ids = set()
    for item in cases:
        key = item['id']
        require(None not in item and all(v and v.strip() == v and '\n' not in v for v in item.values()),
                key+' incomplete record')
        require(key and key not in ids, key+' duplicate')
        ids.add(key)
        require(known[item['source']] == {item['sha256']} and item['evidence'] in LEVELS, key+' provenance')
        for name in item['tests'].split(','):
            require(name in scripts, key+' missing test '+name)
        addresses[key] = [DEX.fullmatch(s) for s in item['honor'].split(' / ')]
        require(all(addresses[key]), key+' host port')
        if item['format'] == 'ABC':
            require((item['source'],item['record_offset'],item['record']) in records, key+' ABC record')
            grouped[item['source']].append(item)
        else:
            require(item['source'] == 'SystemUI.apk' and item['format'] == addresses[key][0][2]
                    and item['pc'] == item['opcode'] == '-' and item['method_offset'] == addresses[key][0][3],
                    key+' DEX code_item')
        if key.startswith('QS-'):
            ports[key[3:]] = item
    require({'NT-01','GS-01','SB-01'} <= ids and len(ports) == 27, 'Required cases missing')
    if not args.catalog_only:
        targets = {p[3] for methods in addresses.values() for p in methods}
        index = host_index(next(iter(known['SystemUI.apk'])), targets)
        for item in cases:
            key = item['id']
            for port in addresses[key]:
                matches = [r for r in index[port[2],port[3]] if r[0] == port[1]]
                require(matches, key+' '+port[0])
            if item['format'] != 'ABC':
                first = addresses[key][0]
                require((first[1], item['record']+'->'+item['method'], item['record_offset'])
                        in index[first[2],first[3]], key+' DEX definition')
        check_abc(grouped)
        emitted = {r['key']:r for r in table(ROOT/'work/reports/control-ports.tsv')}
        require(ports.keys() == emitted.keys(), 'Changed set of actions')
        for name, item in ports.items():
            action = emitted[name]
            require(action['method_offset'] == item['method_offset']
                    and int(action['branch_pc'],16) == int(item['pc'],16)
                    and action['sha256'] == item['sha256'], name+' action')
            for k in ('availability','action_or_attach','receipt_or_detach'):
                require(action[k] in item['honor'].split(' / ') or not action[k], name+' '+k)
    print('Behavior ledger:', len(ids), 'cases,', len(ports), 'individual controls,',
          sum(map(len, addresses.values())), 'host references,', len(grouped), 'ABC sources,',
          dict(Counter(r['evidence'] for r in cases)), 'catalog' if args.catalog_only else 'verified')


if __name__ == '__main__':
    main()
