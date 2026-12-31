"""Print complete selected Ark records with signed jumps and method references.

Use -X utf8 on Windows. All offsets are absolute within the member ets/modules.abc.
A short class name selects all matching records. Use --package to disambiguate.
No decompiler output is required; the source must be the verified snapshot.
"""
import argparse
from contextlib import redirect_stdout
import csv
import hashlib
import re
import struct
import zipfile

import ark  # workspace.py selects work/ as CWD


def records():
    with (ark.ROOT / 'reports/ark-records.tsv').open(encoding='utf-8', newline='') as f:
        yield from csv.DictReader(f, delimiter='\t')


def load(package):
    paths = list((ark.ORIGINAL / 'system/app').rglob(package))
    if len(paths) != 1:
        raise ValueError(f'Ambiguous or missing package {package}: {paths}')
    path = paths[0]
    fingerprint = hashlib.sha256(path.read_bytes()).hexdigest()
    with (ark.ROOT / 'snapshot/inventory.tsv').open(encoding='utf-8', newline='') as f:
        row = next(r for r in csv.DictReader(f, delimiter='\t')
                   if r['workspace_path'] == path.relative_to(ark.ROOT).as_posix())
    if row['sha256'] != fingerprint:
        raise ValueError(f'Wrong build: {path}')
    with zipfile.ZipFile(path) as src:
        ark.b = src.read('ets/modules.abc')
    ark.regions = [struct.unpack_from('<10I', ark.b, ark.u(56) + 40*k)
                   for k in range(ark.u(52))]
    return fingerprint


def record_fields(offset):
    """Yield static ABC field names with raw values. Ignore unrelated annotations."""
    b = ark.b
    i = b.index(0, ark.leb(offset)[1]) + 5
    _, i = ark.leb(i)
    fields, i = ark.leb(i)
    _, i = ark.leb(i)
    while b[i]:
        if b[i] not in (2, 3, 4, 5, 6, 7):
            raise ValueError(f'Unknown ABC record tag at {i:#x}')
        i += 2 if b[i] == 2 else 5
    i += 1
    for _ in range(fields):
        name = ark.string(ark.u(i + 4))
        _, i = ark.leb(i + 8)
        value = None
        while b[i]:
            if b[i] == 1:
                value, i = ark.leb(i + 1)
            else:
                if b[i] == 2:
                    value = ark.u(i + 1)
                i += 5
        i += 1
        yield name, value


def imports(offset):
    """Resolve normal imports for ldexternalmodulevar and callruntime.ldlazymodulevar.

    Module request indices and regular import indices are distinct. Never infer the
    declaring package merely by matching an identifier like StyleConstants.
    """
    at = dict(record_fields(offset)).get('moduleRecordIdx')
    if not at:
        return
    requests = ark.u(at + 4)
    if requests > 65535 or at + 8 + requests * 4 > len(ark.b):
        raise ValueError(f'Invalid module table at {at:#x}')
    names = [ark.string(ark.u(at + 8 + n * 4)) for n in range(requests)]
    at += 8 + requests * 4
    count = ark.u(at)
    if count > 65535 or at + 4 + count * 10 > len(ark.b):
        raise ValueError(f'Invalid regular imports at {at:#x}')
    for n in range(count):
        entry = at + 4 + n * 10
        local, original, index = struct.unpack_from('<IIH', ark.b, entry)
        yield n, entry, ark.string(local), ark.string(original), names[index]


def method_info(offset):
    for method, code in ark.methods(offset):
        name = ark.string(ark.u(method + 4))
        regs, i = ark.leb(code)
        args, i = ark.leb(i)
        size, i = ark.leb(i)
        _, start = ark.leb(i)
        yield method, name, code, regs, args, start, start + size


def extract(pattern, package=None, method_pattern='.', search=None, list_only=False, show_imports=False):
    rx_record = re.compile(pattern, re.I)
    rx_method = re.compile(method_pattern, re.I)
    rx_text = re.compile(search, re.I) if search else None
    last = None
    for entry in records():
        pkg = entry['package']
        if package and package != pkg:
            continue
        label = entry['record']
        if not rx_record.search(label):
            continue
        if pkg != last:
            print(f'# {pkg} SHA256 {load(pkg)}')
            last = pkg
        offset = int(entry['offset'], 16)
        if ark.string(offset) != label:
            raise ValueError(f'Index mismatch {label} at {offset:#x}')
        printed = False
        for m, name, code, regs, argc, start, end in method_info(offset):
            if not rx_method.search(f'{name} {m:#x}'):
                continue
            lines = [] if list_only and not rx_text else list(ark.dis(code, m, targets=True))
            if rx_text and not any(map(rx_text.search, lines)):
                continue
            if not printed:
                print(f'## {label} {offset:#x}')
                if show_imports:
                    for index, at, local, original, module in imports(offset):
                        print(f'# import {index} {at:#x} {local} <- {original} in {module}')
                printed = True
            print(f'### {name} {m:#x} args=v{regs}..v{regs+argc-1} [{start:#x},{end:#x})')
            if not list_only:
                print(*lines, sep='\n')


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('pattern', help='Regular expression on record name')
    p.add_argument('-p', '--package')
    p.add_argument('-m', '--method', default='.', help='Method name or hex offset')
    p.add_argument('-s', '--search', help='Require a matching instruction in the method')
    p.add_argument('-l', '--list', action='store_true', help='Only show method headers')
    p.add_argument('--imports', action='store_true', help='Resolve regular imports of matched records')
    p.add_argument('-o', '--output', help='Save as work/<filename> (UTF-8)')
    opt = p.parse_args()
    if opt.output:
        if not re.fullmatch(r'[\w.-]+\.(?:asm|txt)', opt.output):
            p.error('Use a plain .asm or .txt filename')
        with open(opt.output, 'w', encoding='utf-8') as out, redirect_stdout(out):
            extract(opt.pattern, opt.package, opt.method, opt.search, opt.list, opt.imports)
    else:
        extract(opt.pattern, opt.package, opt.method, opt.search, opt.list, opt.imports)
