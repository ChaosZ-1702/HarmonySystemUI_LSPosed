"""Replay ClockStatusView and StatusBarClockIconVm from the pinned phone ABC.

UI events, services, vibrations and tips are probes only. ArkUI measures length and
resolves gestures internally. This replay checks its arguments, not a simulated OS.
"""
import csv
import itertools
import json
import subprocess
from build import ROOT, WORK, compile_java, exe, java_home
from reference_replay import SCENE, check, load, method, run

VM = 0x4439fe
CARRIER = 0x434fcc
METHODS = {
    'gesture': (0x440e31, 0x440f3a), 'font': (0x440e31, 0x441266),
    'render': (0x440e31, 0x440fcb), 'init': (VM, 0x443cda),
    'press': (VM, 0x443b0a), 'supports': (VM, 0x443cfc), 'available': (VM, 0x443c2c),
    'start': (VM, 0x443d19), 'stop': (VM, 0x443c83), 'timeout': (VM, 0x443b44),
    'names': (CARRIER, 0x4355cd), 'marquee': (CARRIER, 0x435258), 'text': (CARRIER, 0x435275),
}


def probe():
    folder = WORK / 'clock-probe'
    core = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/core'
    compile_java(folder, [core / 'ClockRules.java', ROOT / 'tests/ClockTest.java'], [], folder / 'classes')
    cmd = [exe(java_home(), 'java'), '-cp', folder/'classes', 'ClockTest', 'probe']
    return list(map(int, subprocess.check_output(cmd).decode('ascii').split()))


def parameters(code):
    hold, movement, expiry, weight, size, carrier = probe()
    gesture = code['gesture']
    check([op[-1] for op in gesture if op[1]=='createobjectwithbuffer' and 'duration,' in op[-1]],
          [f'[duration,{hold},allowableMovement,{movement}]'])
    check(any(op[1]=='tryldglobalbyname' and op[-1]=='LongPressGesture' for op in gesture), True)
    clock = {}
    run(code['init'], {'v0': clock}, start=0x194da87, stop=0x194daa5)
    check(clock['hmsDuration'], expiry)
    run(code['font'], {'v0': clock}, start=0x1941c3e, stop=0x1941c48)
    check(clock['fontWeight'], weight)
    labels = {}
    run(code['names'], {}, lex=labels, start=0x191d5b2, stop=0x191d5b9)
    check(labels[0, 13], weight)
    check('vp' in [op[-1] for op in code['render'] if op[1]=='lda.str'], True)
    with (ROOT/'reports/resources.tsv').open(encoding='utf-8') as f:
        table = {int(row['id'], 16): row['value'] for row in csv.DictReader(f, delimiter='\t')
                 if row['package']==SCENE and row['config']=='2' and row['type']=='18'}
    for entry, ident, value in [('font', 0x8e000513, f'{size}fp'),
                                ('marquee', 0x8e0003f5, f'{carrier}vp'), ('text', 0x8e0003f5, f'{carrier}vp'),
                                ('marquee', 0x8e0003f6, '8vp'), ('text', 0x8e0003f6, '8vp')]:
        check(any(op[1]=='createobjectwithbuffer' and f'[id,{ident}.0,' in op[-1] for op in code[entry]), True)
        check(table[ident], value)
    return dict(hold=hold, movement=movement, expiry=expiry, weight=weight, clock=size, carrier=carrier)


def case(code, refs, current, oobe, outer, mouse, tablet):
    log = []
    layout = dict(isTimeSecondStyle=current)
    vm = dict(envVm=dict(isOobe=oobe), statusBarLayoutVm=layout, hmsDuration=refs['expiry'], onHMSTimeout='end')
    modules = {'SourceType': dict(Mouse=2), 1: dict(LONG_PRESS=1), 5: {},
               6: dict(instance=dict(isOuterHome=outer)), 15: {}, 18: {}}
    scope = {(1, 0): {}, (1, 1): 'clock', (0, 0): vm}
    local = {(0, 0): {}, (0, 1): 'clock'}

    def start_timer(_, value):
        check(value, {'key':'clock', 'triggerTime':refs['expiry'], 'onTimer':'end', 'ignoreTriggerTimeCheck':1})
        log.append('timer')

    def feedback(_, effect, reason):
        check([effect,reason], ['haptic.long_press_medium','touch'])
        log.append('feedback')

    def change(name, owner, mode):
        run(code[name], {'v6':owner,'v7':mode}, lex=local, modules=modules, calls=calls)

    calls = dict(showWarn=lambda *_:None, showInfo=lambda *_:None, is2In1DevicePadType=lambda _:tablet,
                 isSupportSecondClock=lambda _:run(code['supports'], {}, modules=modules),
                 changeTime2SecondStyle=lambda obj,mode:change('start',obj,mode),
                 closeSecondStyle=lambda obj,mode:change('stop',obj,mode),
                 recalculateBaseLayout=lambda _:log.append('layout'), startTimer=start_timer,
                 destroyTimer=lambda _,key:log.append('cancel-'+key), reportChangeEvent=lambda *_:None,
                 startVibration=feedback, openDialog=lambda _:log.append('tips-request'))
    vm['getAvailable'] = run(code['available'], {'v5':vm}, lex=local, calls=calls)
    run(code['press'], {'v6':dict(source=2 if mouse else 1)}, modules=modules, lex=scope, calls=calls)
    change_allowed = not (mouse and tablet or outer or not current and oobe)
    check(layout['isTimeSecondStyle'], current != change_allowed)
    expected = (['layout','feedback','cancel-clock'] if current else
                ['layout','cancel-clock','timer','feedback','tips-request']) if change_allowed else []
    check(log, expected)
    if 'timer' in log:
        run(code['timeout'], {}, modules=modules, lex=scope, calls=calls)
        check(log[len(expected):], ['layout','cancel-clock'])
        check(layout['isTimeSecondStyle'], False)
    return dict(seconds=current, setup=oobe, outer=outer, mouse=mouse, tablet=tablet, events=log)


def main():
    sha = load(SCENE)
    code = {key:method(r,m) for key,(r,m) in METHODS.items()}
    refs = parameters(code)
    cases = [case(code, refs, *args) for args in itertools.product([False,True], repeat=5)]
    result = dict(source=SCENE, sha256=sha, methods={k:[hex(r),hex(m)] for k,(r,m) in METHODS.items()},
                  parameters=refs, cases=cases)
    output = WORK/'reports/clock.json'
    output.parent.mkdir(parents=True,exist_ok=True)
    output.write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('Clock gesture, timer, feedback and type OK', len(cases), refs)


if __name__ == '__main__':
    main()
