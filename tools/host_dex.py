"""Read-only SystemUI class, method and direct call-site index (Python stdlib).

Offsets refer to the named DEX member, in bytes. This tracks definitions, allocations
and direct method references, not virtual dispatch, reflection or running instances.
References: https://source.android.com/docs/core/runtime/{dex-format,dalvik-bytecode}
"""
import argparse
import csv
import hashlib
import re
import struct
import sys
import zipfile
from functools import lru_cache
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
APK = ROOT / "firmware/honor/system/priv-app/SystemUI/SystemUI.apk"
DEST = ROOT / "work/host"


def uleb(buf, i):
    value = 0
    for shift in range(0, 35, 7):
        b = buf[i]
        value |= (b & 127) << shift
        i += 1
        if b < 128:
            return value, i
    raise ValueError("invalid ULEB128")


# Widths of standard (not ODEX) instructions in 16-bit code units.
WIDTH = [1] * 256
for width, ranges in [(2, [(2, 2), (5, 5), (8, 8), (0x13, 0x13), (0x15, 0x16),
                           (0x19, 0x1a), (0x1c, 0x1c), (0x1f, 0x20), (0x22, 0x23),
                           (0x29, 0x29), (0x2d, 0x3d), (0x44, 0x6d), (0x90, 0xaf),
                           (0xd0, 0xe2), (0xfe, 0xff)]),
                      (3, [(3, 3), (6, 6), (9, 9), (0x14, 0x14), (0x17, 0x17),
                           (0x1b, 0x1b), (0x24, 0x26), (0x2a, 0x2c), (0x6e, 0x72),
                           (0x74, 0x78), (0xfc, 0xfd)]),
                      (4, [(0xfa, 0xfb)]), (5, [(0x18, 0x18)])]:
    for lo, hi in ranges:
        WIDTH[lo:hi+1] = [width] * (hi-lo+1)


class Dex:
    def __init__(self, buf, header=0):
        self.buf = buf
        self.header = header
        if buf[header:header+4] != b'dex\n':
            raise ValueError("not a DEX file")
        (self.string_count, self.strings, self.type_count, self.types, self.proto_count,
         self.protos, self.field_count, self.fields, self.method_count, self.methods,
         self.count, self.classes) = struct.unpack_from('<12I', buf, header + 56)
        self.string = lru_cache(None)(self._string)
        self.type = lru_cache(None)(self._type)
        self.proto = lru_cache(None)(self._proto)
        self.method = lru_cache(None)(self._method)

    def u32(self, off):
        return struct.unpack_from('<I', self.buf, off)[0]

    def u16(self, off):
        return struct.unpack_from('<H', self.buf, off)[0]

    def _string(self, index):
        _, at = uleb(self.buf, self.u32(self.strings + 4 * index))
        s = self.buf[at:self.buf.index(b'\0', at)]
        return s.decode('utf-8', 'replace').replace('\n', '\\n').replace('\t', '\\t')

    def _type(self, index):
        return self.string(self.u32(self.types + 4 * index)) if index != 0xffffffff else '-'

    def _proto(self, index):
        at = self.protos + index * 12
        params = self.u32(at + 8)
        args = ''.join(self.type(self.u16(params + 4 + i * 2))
                       for i in range(self.u32(params))) if params else ''
        return f'({args}){self.type(self.u32(at+4))}'

    def _method(self, index):
        cls, proto, name = struct.unpack_from('<HHI', self.buf, self.methods + 8 * index)
        return f'{self.type(cls)}->{self.string(name)}{self.proto(proto)}'

    def definitions(self):
        for row in range(self.count):
            at = self.classes + 32 * row
            owner, flags, parent, _, _, _, data, _ = struct.unpack_from('<8I', self.buf, at)
            yield at, self.type(owner), self.type(parent), flags, data

    def members(self, at):
        if not at:
            return
        counts = []
        for _ in range(4):
            n, at = uleb(self.buf, at)
            counts.append(n)
        for kind, count in enumerate(counts):
            index = 0
            for _ in range(count):
                diff, at = uleb(self.buf, at)
                index += diff
                flags, at = uleb(self.buf, at)
                if kind < 2:
                    c, t, n = struct.unpack_from('<HHI', self.buf, self.fields + 8 * index)
                    yield 'field', f'{self.type(c)}->{self.string(n)}:{self.type(t)}', flags, 0
                else:
                    code, at = uleb(self.buf, at)
                    yield 'method', self.method(index), flags, code

    def calls(self, code):
        if not code:
            return
        i = code + 16
        end = i + 2 * self.u32(code + 12)
        buf = self.buf
        while i < end:
            op = buf[i]
            if op == 0 and buf[i+1]:
                kind = buf[i+1]
                n = self.u16(i + 2)
                if kind == 1:
                    i += 8 + 4 * n
                elif kind == 2:
                    i += 4 + 8 * n
                elif kind == 3:
                    i += 8 + ((n * self.u32(i + 4) + 1) & ~1)
                else:
                    raise ValueError(f'Unknown payload at {i:x}')
                continue
            if 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78 or op in (0xfa, 0xfb):
                yield i, self.method(self.u16(i+2))
            elif op == 0x22:
                yield i, self.type(self.u16(i+2)) + '->new'
            i += 2 * WIDTH[op]
        if i != end:
            raise ValueError(f'Bad code size at {code:#x}')


def dexes(path):
    with zipfile.ZipFile(path) as z:
        for member in sorted(z.namelist()):
            if not re.fullmatch(r'classes\d*\.dex', member):
                continue
            buf = z.read(member)
            at = 0
            while at < len(buf):
                dex = Dex(buf, at)
                yield member, dex
                if buf[at+4:at+7] != b'041':
                    break
                nxt = dex.u32(at+32)
                if nxt < 0x78:
                    raise ValueError('Invalid DEX container')
                at += nxt


def index():
    # Never index an unverified host as the reference build.
    sha = hashlib.sha256(APK.read_bytes()).hexdigest()
    with (ROOT / 'snapshot/inventory.tsv').open(encoding='utf-8', newline='') as f:
        row = next(r for r in csv.DictReader(f, delimiter='\t')
                   if r['workspace_path'] == APK.relative_to(ROOT).as_posix())
    if sha != row['sha256']:
        raise ValueError('SystemUI does not match snapshot')
    DEST.mkdir(parents=True, exist_ok=True)
    with (DEST / 'members.tsv').open('w', encoding='utf-8', newline='') as members, \
         (DEST / 'calls.tsv').open('w', encoding='utf-8', newline='') as calls:
        for name, dex in dexes(APK):
            print(name, dex.count, 'classes')
            for at, cls, parent, flags, data in dex.definitions():
                print(name, hex(at), 'class', cls, parent, hex(flags), sep='\t', file=members)
                for kind, signature, access, code in dex.members(data):
                    print(name, hex(code), kind, signature, hex(access), sep='\t', file=members)
                    for pc, callee in dex.calls(code):
                        print(name, hex(pc), signature, callee, sep='\t', file=calls)
    (DEST / 'sha256').write_text(sha + '\n', encoding='ascii')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--index', action='store_true')
    parser.add_argument('--calls', action='store_true', help='Search direct references')
    parser.add_argument('pattern', nargs='?', help='Regex on the TSV row')
    args = parser.parse_args()
    if args.index:
        index()
    if args.pattern:
        rx = re.compile(args.pattern, re.I)
        with (DEST / ('calls.tsv' if args.calls else 'members.tsv')).open(encoding='utf-8') as f:
            for line in f:
                if rx.search(line):
                    print(line, end='')
