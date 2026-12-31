"""Small read-only DEX branch listing for checking decompiler ambiguities in UI methods.

Requires the verified index from host_dex.py. Reports original byte offsets, branch
destinations, fields and direct call signatures. Unsupported instruction semantics
are left as opcodes and raw operands. Never writes to or loads any host class.
"""
import argparse
import hashlib
import re
import struct
import zipfile
from host_dex import APK, DEST, ROOT, Dex, WIDTH


def signed(v):
    return v - 65536 if v & 32768 else v


def lines(d, code):
    pc = code + 16
    stop = pc + 2 * d.u32(code + 12)
    while pc < stop:
        op, high = d.buf[pc:pc + 2]
        w = WIDTH[op]
        i = d.u16(pc + 2) if w > 1 else 0
        j = d.u16(pc + 4) if w > 2 else 0
        a, b = high & 15, high >> 4
        item = f'op-{op:02x} ' + d.buf[pc+1:pc+2*w].hex()
        if op == 0 and high:
            n = d.u16(pc + 2)
            w = {1: 4 + 2*n, 2: 2 + 4*n, 3: 4 + (n*d.u32(pc+4) + 1)//2}[high]
            item = 'payload'
        elif 0x52 <= op <= 0x6d:
            c, t, name = struct.unpack_from('<HHI', d.buf, d.fields + i*8)
            target = f'{d.type(c)}->{d.string(name)}:{d.type(t)}'
            m = (op-0x52)//7
            refs = f'v{a},v{b}' if m < 2 else f'v{high}'
            item = f'{("iget","iput","sget","sput")[m]} {refs} {target}'
        elif 0x6e <= op <= 0x72 or 0x74 <= op <= 0x78:
            regs = ([(j >> (k*4)) & 15 for k in range(4)] + [a])[:b] if op < 0x74 else range(j,j+high)
            item = 'invoke ' + ','.join('v' + str(v) for v in regs) + ' ' + d.method(i)
        elif op in (0x1a, 0x1b):
            item = f'v{high} = {d.string(i + j*65536)!r}'
        elif op == 0x12:
            item = f'v{a} = {b if b < 8 else b - 16}'
        elif op == 0x13:
            item = f'v{high} = {signed(i)}'
        elif op in (0x14,0x15):
            bits = (j*65536 + i) if op == 0x14 else i * 65536
            fl = struct.unpack('<f',struct.pack('<I',bits))[0]
            item = f'v{high} = {bits:#x} ({fl:.6g})'
        elif op == 0x16:  # const-wide/16
            item = f'v{high} = {signed(i)}L'
        elif op == 0x18:
            item = f'v{high} = {struct.unpack_from("<Q",d.buf,pc+2)[0]:#018x}'
        elif op == 0xc0:
            item = f'v{a} &= v{b}'
        elif op in (1,4,7):
            item = f'v{a} = v{b}'
        elif op in (2,5,8):
            item = f'v{high} = v{i}'
        elif op in (0xa,0xb,0xc):
            item = f'v{high} = result'
        elif op == 0xe:
            item = 'return'
        elif op in (0xf,0x10,0x11):
            item = f'return v{high}'
        elif 0x2d <= op <= 0x31:
            item = f'cmp v{high} = v{i&255} vs v{i>>8}'
        elif 0x32 <= op <= 0x3d:
            cond = ['==','!=','<','>=','>','<='][(op-0x32)%6]
            test = f'v{a} {cond} v{b}' if op < 0x38 else f'v{high} {cond} 0'
            item = f'if {test} goto {pc + 2*signed(i):08x}'
        elif op in (0x28,0x29):
            off = signed(i) if op == 0x29 else high if high < 128 else high-256
            item = f'goto {pc + 2*off:08x}'
        elif op in (0x90,0x91,0x92,0x93,0x9b,0x9c,0x9d,0x9e,0xa6,0xa7,0xa8,0xa9):
            item = f'v{high} = v{i&255} {"+-*/"[(op-0x90)%11]} v{i>>8}'
        elif op in (0xb0,0xb1,0xb2,0xb3,0xbb,0xbc,0xbd,0xbe,0xc6,0xc7,0xc8,0xc9):
            item = f'v{a} {"+-*/"[(op-0xb0)%11]}= v{b}'
        yield pc, item
        pc += w*2
    if pc != stop:
        raise ValueError(f'instruction alignment at {code:x}')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('pattern', help='Regex on fully qualified method names')
    parser.add_argument('--apk', type=type(ROOT), default=APK)
    parser.add_argument('--match', default='.')
    parser.add_argument('--short', action='store_true')
    args = parser.parse_args()
    if hashlib.sha256(args.apk.read_bytes()).hexdigest() != (DEST/'sha256').read_text().strip():
        raise ValueError('mismatched host')
    target, keep = re.compile(args.pattern), re.compile(args.match)
    dexes = {}
    with zipfile.ZipFile(args.apk) as z, (DEST/'members.tsv').open(encoding='utf8') as f:
        for row in f:
            entry, code, kind, signature, *_ = row.split('\t')
            if kind != 'method' or not target.search(signature) or code == '0x0':
                continue
            if entry not in dexes:
                dexes[entry] = Dex(z.read(entry))
            matched = False
            for pc, item in lines(dexes[entry], int(code, 16)):
                if args.short:
                    item = re.sub(r'L(?:[^;:(\s/>]+/)+([^;/()]+);->', r'\1.', item)
                    item = re.sub(r'(\w)[(:].*', r'\1', item)
                s = f'{pc:08x} {item}'
                if keep.search(s):
                    if not matched:
                        print('##', entry, code, signature)
                        matched = True
                    print(s)


if __name__ == '__main__':
    main()
