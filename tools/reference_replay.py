"""Replay the P0 branches from the verified source packages, with synthetic inputs.

This is a deliberately small interpreter for the arithmetic/branch slices below.
ArkUI, services and animations are test doubles. Unsupported instructions, unknown
addresses and unexpected calls fail the run. No guest code or native library runs.
"""
import json
import math
import re

from trace_abc import ark, load, method_info
from host_dex import DEST, ROOT

COMMON = 'systemuicommon.hsp'
SCENE = 'SceneBoard.hap'
UNDEFINED = object()


def method(record, address):
    for mid, _, code, *_ in method_info(record):
        if mid == address:
            return [s.split() for s in ark.dis(code, mid, targets=True)]
    raise ValueError(hex(address))


def run(lines, registers, *, lex=None, modules=None, calls=None, start=None, stop=None):
    offsets = {int(line[0], 16): i for i, line in enumerate(lines)}
    pc = 0 if start is None else offsets[start]
    acc = UNDEFINED
    lex = {} if lex is None else lex
    modules = modules or {}
    calls = calls or {}
    for _ in range(4096):
        addr, op, *args = lines[pc]
        if int(addr, 16) == stop:
            return acc
        pc += 1
        if op == 'lda':
            acc = registers[args[0]]
        elif op == 'sta':
            registers[args[0]] = acc
        elif op == 'mov':
            registers[args[0]] = registers[args[1]]
        elif op in ('ldtrue', 'ldfalse', 'ldnull', 'ldundefined'):
            acc = {'ldtrue': True, 'ldfalse': False, 'ldnull': None, 'ldundefined': UNDEFINED}[op]
        elif op == 'lda.str':
            acc = ' '.join(args)
        elif op == 'ldai':
            acc = int(args[0])
        elif op == 'fldai':
            acc = float(args[0])
        elif op == 'definefunc' and 'function' in calls:
            # Opaque callback reference only. No bytecode is installed or invoked here.
            acc = calls['function'](int(args[1].rsplit('@', 1)[1], 16))
        elif op == 'poplexenv' and 'function' in calls:
            lex = {(level-1, slot): value for (level, slot), value in lex.items() if level > 0}
        elif op == 'newlexenv' and args[0] in ('1', '2', '4', '10') and 'function' in calls:
            lex = {(level+1, slot): value for (level, slot), value in lex.items()}
        elif op == 'ldlexvar':
            acc = lex[tuple(map(int, args))]
        elif op == 'stlexvar':
            lex[tuple(map(int, args))] = acc
        elif op == 'ldlocalmodulevar':
            acc = modules['local', int(args[0])]
        elif op in ('callruntime.ldlazymodulevar', 'callruntime.wideldlazymodulevar'):
            acc = modules[int(args[0])]
        elif op.startswith('throw.'):
            if acc is UNDEFINED:
                raise ValueError(addr)
        elif op == 'tryldglobalbyname':
            acc = modules[args[1]]
        elif op == 'ldobjbyname':
            key = args[1]
            if key == 'length' and isinstance(acc, (str, list)):
                acc = len(acc)
            else:
                acc = key if key in calls else acc[key]
        elif op == 'ldobjbyvalue':
            acc = registers[args[-1]][acc]
        elif op == 'stobjbyvalue':
            registers[args[-2]][registers[args[-1]]] = acc
        elif op == 'stownbyindex':
            owner, index = registers[args[-2]], int(args[-1])
            if index != len(owner):
                raise ValueError('Non-contiguous array')
            owner.append(acc)
        elif op == 'createemptyarray':
            acc = []
        elif op == 'newobjrange' and args[1] == '1' and 'construct' in calls:
            acc = calls['construct'](registers[args[2]])
        elif op == 'newobjrange' and args[1] == '2':
            target = registers[args[2]]
            size = registers['v' + str(int(args[2][1:]) + 1)]
            if target != 'Array' or type(size) is not int or not 0 <= size <= 64:
                raise ValueError('Unsupported array constructor')
            acc = [UNDEFINED] * size
        elif op == 'neg':
            acc = -acc
        elif op in ('add2', 'sub2', 'mul2', 'div2'):
            x = registers[args[-1]]
            if op == 'add2':
                if isinstance(x, str) and type(acc) in (int, float):
                    acc = x + str(acc)  # diagnostic messages, never used for branch inputs
                else:
                    acc = x + acc
            elif op == 'sub2':
                acc = x - acc
            elif op == 'div2':
                acc = x / acc
            else:
                acc = x * acc
        elif op == 'tonumeric' and isinstance(acc, (int, float)):
            pass
        elif op == 'inc':
            acc += 1
        elif op == 'callarg1' and acc == 'Number':
            acc = int(registers[args[-1]])
        elif op == 'callarg1' and acc == 'vp2px':
            acc = calls['vp2px'](None,registers[args[-1]])
        elif op in ('stobjbyname', 'definepropertybyname'):
            registers[args[2]][args[1]] = acc
        elif op == 'createarraywithbuffer':
            if not re.fullmatch(r'\[-?\d+(?:,-?\d+)*\]', args[1]):
                raise ValueError('Unsupported array ' + args[1])
            acc = [int(x) for x in args[1][1:-1].split(',')]
        elif op == 'createobjectwithbuffer':
            data = args[1][1:-1].split(',')
            def literal(v):
                if re.fullmatch(r'-?\d+(?:\.0)?', v):
                    return int(v.removesuffix('.0'))
                if re.fullmatch(r'[A-Za-z._]+', v):
                    return v
                raise ValueError('Unsupported literal ' + v)
            acc = {k: literal(v) for k, v in zip(data[::2], data[1::2])}
        elif op == 'callthisrangewithname':
            size, name, base = int(args[1]), args[2], int(args[3][1:])
            if acc != name or size > 16:
                raise ValueError((addr, acc, name))
            acc = calls[name](*(registers['v' + str(i)] for i in range(base, base + size + 1)))
        elif re.fullmatch(r'callthis[0-3]withname', op):
            name = args[1]
            if acc != name:
                raise ValueError((addr, acc, name))
            acc = calls[name](registers[args[2]], *(registers[x] for x in args[3:]))
        elif op == 'typeof':
            acc = 'number' if type(acc) in (int, float) else 'other'
        elif op in ('callruntime.istrue', 'callruntime.isfalse'):
            acc = bool(acc) == op.endswith('istrue')
        elif op in ('eq','noteq') and type(registers[args[-1]]) == type(acc) and type(acc) in (int, str):
            # No cross-type JS coercion in these enum comparisons.
            acc = (registers[args[-1]] == acc) == (op == 'eq')
        elif op in ('stricteq', 'strictnoteq', 'less', 'greater', 'lesseq', 'greatereq'):
            left = registers[args[-1]]
            if op == 'less':
                acc = left < acc
            elif op == 'greater':
                acc = left > acc
            elif op == 'greatereq':
                acc = left >= acc
            elif op == 'lesseq':
                acc = left <= acc
            else:
                acc = ((type(left) == type(acc) and left == acc) == (op == 'stricteq'))
        elif op in ('jmp', 'jeqz', 'jnez'):
            if op == 'jmp' or (bool(acc) == (op == 'jnez')):
                pc = offsets[int(args[-1], 16)]
        elif op == 'return':
            return acc
        elif op == 'returnundefined':
            return None
        else:
            raise ValueError(f'Unsupported instruction {addr} {op}')
    raise ValueError('step limit')


def check(got, expected):
    if got != expected:
        raise ValueError((got, expected))
    return got


def configuration(proof):
    config = json.loads((ark.ORIGINAL / 'system/variant/phone/base/etc/systemui/notification_config.json').read_bytes())
    check(config['maxGroupShowCount'], 24)
    lines = method(0x3fb7c, 0x3fd2e)
    for raw, expected in [(None, 8), ('24', 8), (0, 8), (11.9, 11), (24, 24), (99, 24)]:
        cfg = {'maxGroupShowCount': raw}
        run(lines, {'v19': {'ntfConfig': cfg}, 'v0': None}, modules={'Math': {}},
            calls={'max': lambda _, a, b: max(a, b), 'min': lambda _, a, b: min(a, b),
                   'floor': lambda _, a: math.floor(a)}, start=0x15ddc5, stop=0x15de94)
        proof['config'].append([raw, check(cfg['maxGroupShowCount'], expected)])
    init = method(0x2aaba, 0x2ac67)
    check([i[2] for i in init if i[0] in {'0011caaf','0011cab6','0011cac0','0011cac7','0011cace'}],
          ['2','3','95','5','200'])
    cancel = method(0x2aaba, 0x2b0ca)
    check([l[3] for l in cancel if l[1] == 'stobjbyname'], ['eventType'])
    check([l[3] for l in cancel if l[1].startswith('callthis')][-1], 'endPanAction')


def signals(proof):
    # The width predictors are independent injected measurements in vp. The
    # original callback, including both strict comparisons, runs unchanged.
    lines = method(0x43306e, 0x4331d0)
    for available, force, two, expected in [
        (30, False, True, 'hide'), (30.86, False, True, 'stack'),
        (55.72, False, True, 'stack'), (55.73, False, True, 'normal'),
        (30.86, True, True, 'force'), (80, True, True, 'forced-room'),
        (30.86, True, False, 'stack')]:
        view = {'hasTwoSimCard': two}
        actions = []
        hooks = {
            'predictStackSignalWidth': lambda _: 30.86,
            'predictSignalAndSkyToneWidth': lambda _, f: {
                'reservedFlowIconWidth': 30.86 if f else 55.72,
                'actualWidth': 30.86 if f else 47.72},
            'doSignalAni': lambda _, f: actions.append('forced-room' if f else 'normal'),
            'doSignalStack': lambda _, area: actions.append('stack'),
            'doSignalForceStack': lambda _: actions.append('force'),
        }
        result = run(lines, {'v7': available, 'v8': force}, lex={(0, 0): view}, calls=hooks)
        if isinstance(result, dict) and result.get('hideSignal'):
            actions.append('hide')
        check(actions, [expected])
        proof['signal'].append([available, force, two, actions[0]])


def panels(proof):
    cancel = method(0x3b9725, 0x3b99c0)
    # This method is linear. Verify all state resets, in order, and the final
    # release of exclusive input, even though platform effects are not run.
    if any(l[1].startswith('j') for l in cancel):
        raise ValueError('cancel now includes a branch')
    writes = [l[3] for l in cancel if l[1] == 'stobjbyname']
    check(writes, ['eventType', 'progress', 'moveY', 'translateY', 'lastOffsetY',
                   'maxOffsetY', 'isEndAnimRunning'])
    trace = [l[3] for l in cancel if l[1].startswith('callthis')]
    check(trace[-6:], ['setStatusBarMaskState', 'setDropdownOnly', 'unfreezeThemeEngine',
                       'animToDismiss', 'clearState', 'clearStatusBarEventExclusive'])
    check([l[2] for l in cancel if l[1] == 'ldai'], ['0'])
    check(sum(l[1] == 'ldfalse' for l in cancel), 3)
    proof['cancel'] = {'writes': writes, 'effects': trace}


def groups(proof):
    limit = method(0x2d98e0, 0x2da40d)
    render = method(0x2d98e0, 0x2d9db5)
    for low_memory in (False, True):
        obj = {'instance': {'isLowMemory': low_memory, 'ntfConfig': {'maxGroupShowCount': 24}}}
        cap = run(limit, {}, modules={16: obj})
        check(cap, 5 if low_memory else 24)
        for size in (0, 1, 4, 5, 6, 23, 24, 25, 60):
            children = list(range(size))
            model = {'normalGroupVm': {'children': children}, 'maxGroupExpandShowSize': cap}
            # Start inside the render callback; stop before ArkUI creates views.
            shown = run(render, {}, lex={(0, 0): model}, calls={'slice': lambda a, i, j: a[i:j]},
                        start=0x12ee4c8, stop=0x12ee507)
            check(shown, list(range(min(cap, size))))
            check(len(children), size)
            proof['groups'].append([size, low_memory, len(shown)])


def host(proof):
    sha = (DEST / 'sha256').read_text(encoding='ascii').strip()
    check(sha, '9f235925af40bd5024e40cf2cdd29db82334fb8002e76a3b9c603e4e9c4fdbf4')
    names = {
        'statusbar/HwSystemIcons;->notifySignalStackChange(Z)V': '0x33d6e4',
        'statusbar/phone/HnPanelViewControllerImpl;->setTouchArea(FFF)V': '0x4684b8',
        'statusbar/phone/HnPanelViewControllerImpl;->onStatusBarTouch(Landroid/view/MotionEvent;)V': '0x467138',
        'statusbar/notification/stack/NotificationChildrenContainer;->getMaxAllowedVisibleChildren(Z)I': '0x42bf54',
        'statusbar/notification/stack/NotificationChildrenContainer;->onMeasure(II)V': '0x42caa4',
    }
    found = {}
    with (DEST / 'members.tsv').open(encoding='utf-8') as members:
        for row in members:
            if not row.startswith('classes2.dex\t'):
                continue
            _, offset, kind, name, *_ = row.split('\t')
            key = name.removeprefix('Lcom/android/systemui/')
            if kind == 'method' and key in names:
                found[key] = offset
    proof['host'] = check(found, names)


if __name__ == '__main__':
    evidence = {'config': [], 'signal': [], 'groups': []}
    evidence[COMMON] = load(COMMON)
    configuration(evidence)
    evidence[SCENE] = load(SCENE)
    signals(evidence)
    panels(evidence)
    groups(evidence)
    host(evidence)
    path = ROOT / 'work/reports/p0.json'
    path.write_text(json.dumps(evidence, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')
    print('P0: 7 signal, 6 config, 18 child slices, cancel order, 5 DEX signatures verified.')
