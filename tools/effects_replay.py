"""Check phone effect curves, timing, masks and color references against Java probe output.

Reads signed snapshot packages only. Synthetic arguments stand in for the window session.
No original Lottie drawing, artwork, user theme, audio or vibration payload is copied.
"""
import csv
import json
from pathlib import Path
import re
import zipfile

from reference_replay import ROOT, SCENE, COMMON, ark, method, run, load, check
from trace_abc import imports

OUT = ROOT / 'work/reports'
PACKAGES = {}
MOTION = {
    SCENE: {
        'WIFI': ('03WiFi_on', '04WiFi_off'),
        'BLUETOOTH': ('01bluetooth_on', '02bluetooth_off'),
        'FLASH': ('flashlight_on', 'flashlight_off'),
        'ROTATE': ('auto_rotate_open', 'auto_rotate_close'),
        'AIRPLANE': ('01airplane_open', '02airplane_close'),
        'NFC': ('01NFC_on', '02NFC_off'),
        'HOTSPOT': ('01hotspot_open', '02hotspot_off'),
        'DATA': ('01mobiledata_black_on', '02mobiledata_black_off'),
        'LOCATION': ('01location_black_on', '02location_black_off'),
    },
    'mediacontrolcomponent.hsp': {'MEDIA': ('play', 'pause')},
    'extendedtoggles.hsp': {'READING': ('ebook_on', 'ebook_off'), 'EYE': ('eyecomfort_schedule_open', 'eyecomfort_schedule_close')},
}


def source(package):
    PACKAGES[package] = load(package)


def scene_radius():
    source('launcherbasic.hsp')
    code = method(0x2e67, 0x2f3b)
    assignment = next(i for i, row in enumerate(code) if 'STYLE_BG_LARGE_LIGHT' in row)
    register = code[assignment-1][-1]
    index, = [i for i in range(assignment-2, -1, -1) if code[i][1:] == ['sta',register]][:1]
    check(code[index-1][1], 'ldai')
    check(code[assignment-1][1], 'lda')
    return check(int(code[index-1][2]), 45)


def scene(java):
    radius = scene_radius()
    source(SCENE)
    index, at, name, ref, pkg = list(imports(0x45d9c6))[3]
    check((index, name, ref), (3, 'StyleConstants', 'StyleConstants'))
    if '&launcherbasic&' not in pkg:
        raise ValueError(pkg)
    code = method(0x45d9c6, 0x45dab2)
    samples = []
    for i in range(101):
        for disable in (False, True):
            params = {'session': {'bgBlurScale': i/100, 'bgBlurColor': '#aa000000'},
                      'blurRadius': radius, 'isBgGrayScaleDisable': disable}
            args = {}
            run(code, args, start=0x19b6777, stop=0x19b6836, lex={(0,0):params})
            observed = args['v2']
            for prop in ('radius','saturation'):
                if abs(observed[prop]-float(java['scene',prop,str(i)])) > .00001:
                    raise ValueError((i,prop,observed))
            check(observed['color'], '#aa000000')
            check(observed['blurOptions']['grayscale'], [0,0] if disable else [38*(i/100),64*(i/100)])
            if i in (0,25,50,75,100):
                samples.append([i,disable,observed])
    group = {}
    run(method(0x2c0869,0x2c09aa), {'v14':group}, modules={3:{}},
        calls={'cubicBezierCurve':lambda _, *args: args})
    check(group['curve'],(.2,0,.2,1))
    check(group['duration'],int(java['int','GROUP_MS','all']))
    entry = run(method(0x1742eb,0x1743a3),{'v3':{}},start=0xd475a4)
    for name,j in (('APPEAR_DURATION','APPEAR_MS'), ('DISAPPEAR_DURATION','DISAPPEAR_MS'),
                   ('APPEAR_DELAY_INTERVAL','STAGGER_IN'), ('DISAPPEAR_DELAY_INTERVAL','STAGGER_OUT')):
        check(entry[name],int(java['int',j,'all']))
    return {'importTableOffset':hex(at),'samples':samples,'notificationGroup':group,'controlEntry':entry,
            'controlMotion':control_motion(entry, java)}


def control_motion(entry, java):
    """Play the two schedules. Fields are animated by the system, never by this interpreter."""
    for record, slot in ((0x17933e, 101), (0x18a979, 7)):
        link, = [path for i, _, _, _, path in imports(record) if i == slot]
        check(link.split('&')[-2].split('/')[-1], 'ControlCenterAnimParm')
    check(entry['TRANSITION_Y'], int(java['int','ROW_OFFSET_PX','all']))
    check(entry['SCALE_VAL'], float(java['scale','row','all']))
    show = method(0x17933e, 0x17c196)
    hide = method(0x17933e, 0x17c10f)
    reset = method(0x18a979, 0x18aaa1)
    write = {i:method(0x17933e, i) for i in (0x17981a, 0x179ea8, 0x179ee0)}
    modules = {65: {}, 90: {}, 101: entry, 'Curve': {'Friction': 'friction'}, 'PlayMode': {'Normal': 'normal'}}
    schedules = []
    for capacity in (0, 1, 5, 8, 12):
        for requested in (0, 1, 3, 12, 25):
            rows = [{} for _ in range(capacity)]
            model = {'viewDataArray': rows}
            owner = {'animationDataArray': rows, 'animationCount': 0, 'animationViewModel': model}
            entries, colors = [], []
            count = min(requested, capacity)
            calls = {'changeLabelColor': lambda _, row: colors.append(row),
                     'function': lambda x: x, 'interpolatingSpring': lambda _, *args: args,
                     'animateToImmediately': lambda _, options, cb: entries.append((options, cb)),
                     'animateTo': lambda _, options, cb: entries.append((options, cb))}
            run(show, {'v0': 0, 'v1': requested}, modules=modules, calls=calls,
                lex={(1, 0): owner}, start=0xd628b5, stop=0xd62a2c)
            check(len(entries), count * 2)
            check(colors, list(range(count)))
            for i, (params, callback) in enumerate(entries):
                index = i // 2
                is_move = i % 2 == 1
                delay = int(java['row', 'show', str(index)])
                check(params['duration'], 250)
                check(params['playMode'], 'normal')
                check(params['curve'], (0, 1, 228, 30) if is_move else 'friction')
                check(params['delay'], 0 if is_move else delay)
                check(callback, 0x179ea8 if is_move else 0x17981a)
                run(write[callback], {}, lex={(1, 0): owner, (0, 0): index})
            check(owner['animationCount'], 2 * count)
            check(rows, [{'opacity': 1, 'scale': 1, 'itemTranslate': 0}] * count + [{}] * (capacity - count))
            entries.clear()
            run(hide, {}, modules=modules, calls=calls, start=0xd5e2c6)
            (params, callback), = entries
            check((callback, params['duration'], params['delay'], params['curve']), (0x179ee0, 250, 0, 'friction'))
            for i in range(capacity):
                check(params['delay'], int(java['row', 'hide', str(i)]))
            for density in (1, 2, 3.5, 4):
                def apply(target, expanded):
                    check(expanded, False)
                    run(reset, {'v9': target, 'v10': expanded}, modules={5: {}, 7: entry},
                        calls={'px2vp': lambda _, pixels: pixels / density})
                run(write[callback], {}, lex={(0, 0): owner}, calls={'resetData': apply})
                check(rows, [{'opacity': 0, 'scale': .9, 'itemTranslate': -150 / density}] * capacity)
            schedules.append(dict(requested=requested, capacity=capacity, shown=count, hidden=capacity))
    return dict(show='row delay on opacity and scale, immediate spring Y',
                hide='one simultaneous reset', cases=schedules)


def head(java):
    source('controlcentercommon.hsp')
    code = method(0xdd99,0xdea5)
    radius = run(code,{},start=0x733af,stop=0x733b4)
    check(radius,int(java['int','HEAD_RADIUS','all']))
    code = method(0xdd99,0xe0fd)
    duration = run(code,{},start=0x72b33,stop=0x72b37)['duration']
    check(duration,int(java['int','HEAD_MS','all']))
    stops = []
    for flag in (True,False):
        for fraction in (0,.15,.5,1):
            actual = run(method(0xdd99,0xe0ac),{'v11':flag,'v12':fraction},start=0x72c33,
                         lex={(0,2):radius}, modules={8:{},'GradientDirection':{'Bottom':'Bottom'}},
                         calls={'createFilter': lambda _: {},'radiusGradientBlur':lambda _,r,data:(r,data)})
            wanted = [[1,0],[0,1]] if flag or not fraction else [[1,0],[1,fraction],[0,1]]
            check(actual,(radius,{'fractionStops':wanted,'direction':'Bottom'}))
            stops.append([flag,fraction,actual])
    changes = []
    for shared in (False, True):
        for initial in (0, 36):
            for offset in (-37, -36, -35, 0, .1, 150):
                model = {'mainScroller': {}, 'landscapeScroller': {} if shared else None, 'listStartOffset': initial}
                trace = []
                run(method(0xdd99,0xe118), {'v4':model}, calls={
                    'currentOffset': lambda _: {'yOffset':offset},
                    'activeScrollerBlurAnimate': lambda _: trace.append('activate'),
                    'inactiveScrollerBlur': lambda _: trace.append('clear')})
                check(trace, ['activate'] if offset > (0 if shared else -initial) else [] if shared else ['clear'])
                changes.append([shared, initial, offset, trace])
    return {'duration':duration,'stops':stops,'scroll':changes}


def status(java):
    source(COMMON)
    data = {}
    run(method(0x49d58,0x49e15),{'v2':data})
    check(data['SCALE'],.7)
    check(data['INSERT_OPACITY_DURATION'],int(java['int','INSERT_MS','all']))
    check(data['DEL_OPACITY_DURATION'],int(java['int','DELETE_MS','all']))
    check(data['SCALE'], float(java['float','iconScale','all']))
    source(SCENE)
    params = method(0x445df0,0x4460ac)
    defaults = {}
    run(params, {}, start=0x195ad62, stop=0x195ad70, lex=defaults)
    choice = method(0x445df0,0x4460e6)
    status_vm = 0x444523
    curves = [float(args[0]) for pc, op, *args in method(status_vm,0x4448e6)
              if op == 'fldai' and 0x195060b <= int(pc,16) <= 0x1950616]
    check(curves, [float(java['float','response','all']), float(java['float','damping','all'])])
    visible = method(status_vm,0x44495f)
    system = method(status_vm,0x4449d3)
    notice = method(status_vm,0x444999)
    modules = {'Curve': {'Linear':'linear','Friction':'friction'}}
    vm = {'vmInjector':{}, 'springMotionCurve': 'spring'}
    schedules = []
    for delay in (0,1,33,80,200):
        for direct in (False,True):
            regs = {'v29':delay, 'v31':direct}
            run(choice, regs, lex=defaults, start=0x19580ee, stop=0x1958117)
            duration = check(regs['v3'], int(java['layout',str(delay),str(direct).lower()]))
            for wait in (False, True):
                rows, padding = [], []
                calls = {'function':lambda i:i, 'getStatusBarLayoutVm':lambda _: {},
                         'getStatusBarPaddingVm':lambda _: {},
                         'reportStatusBarPaddingChange':lambda _, a, b: padding.append((a,b)),
                         'push':lambda items, value: items.append(value)}
                run(visible, {'v7':vm,'v8':rows,'v9':duration,'v10':delay,'v11':{},'v12':0,'v13':0,
                              'v14':{'size':int(wait)},'v15':{},'v16':23,'v17':12},
                    modules=modules,calls=calls)
                check(padding, [(23,12)])
                main = [('friction', duration, delay, 0x4446bf)]
                expected = ([('linear', 1, delay, 0x4445f4)] + main
                            + [('linear', duration, delay+duration, 0x4446dc)] if wait else main)
                check([(r['curve'],r['duration'],r['delay'],r['event']) for r in rows],expected)
                values = {'v3':vm,'v4':{},'v5':{},'v6':delay}
                ntf = run(notice, values.copy(), modules=modules, calls=calls)
                check(ntf, dict(curve='spring', delay=delay, event=0x44462e))
                sys = run(system, {**values,'v7':0,'v8':delay,'v9':duration}, modules=modules, calls=calls)
                check(sys, dict(curve='spring', delay=delay+int(java['int','SYSTEM_ICON_OFFSET_MS','all']),
                                event=0x444611) if duration else dict(curve='linear', duration=0, event=0x4446f9))
                schedules.append([delay,direct,wait,duration,len(rows)])
    return dict(common=data, phoneSpring=curves, visibility=schedules)


def timings(java):
    evidence = []
    for pkg, keys in MOTION.items():
        source(pkg)
        package, = (ark.ORIGINAL/'system/app').rglob(pkg)
        with zipfile.ZipFile(package) as z:
            for key, names in keys.items():
                for on, name in zip(('On','Off'),names):
                    for theme in ('day','night'):
                        path = 'resources/rawfile/' + name
                        if theme=='night' and (path + '_dark.json') in z.namelist():
                            path += '_dark'
                        path += '.json'
                        data = json.loads(z.read(path))
                        fr, start, end = [data[k] for k in ('fr','ip','op')]
                        ms = round(1000 * (end - start) / fr)
                        check(ms,int(java['timing',key,theme+on]))
                        evidence.append([pkg,path,theme,key,on,fr,start,end,ms])
    return evidence


def colors(java):
    names = {'TOGGLE_ON':('Control_center_icon_on_bg_color',2),
             'TOGGLE_ON_NIGHT':('Control_center_icon_on_bg_color_dark',2),
             'TILE_DAY':('control_center_component_background',2),
             'TILE_NIGHT':('control_center_component_background',9),
             'NOTICE_DAY':('ntf_item_bg_color',2),'NOTICE_NIGHT':('ntf_item_bg_color',9),
             'NOTICE_EDGE':('ntf_close_inner_border_color',2),'NOTICE_EDGE_NIGHT':('ntf_close_inner_border_color',9)}
    with (ROOT/'reports/resources.tsv').open(encoding='utf-8') as f:
        entries = {(r['name'],int(r['config'])):r for r in csv.DictReader(f,delimiter='\t')
                   if r['package']==SCENE and r['type']=='14'}
    evidence = {}
    for j,key in names.items():
        row = entries[key]
        check(int(row['value'][1:],16),int(java['int',j,'all']))
        evidence[j] = row
    return evidence


def main():
    with (OUT/'effects.tsv').open(encoding='utf-8') as f:
        java = {(r['kind'],r['name'],r['variant']):r['value'] for r in csv.DictReader(f,delimiter='\t')}
    data = {'packages': PACKAGES,'scene':scene(java),'header':head(java),'status':status(java),
            'clips':timings(java),'colors':colors(java)}
    (OUT/'effects-source.json').write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8')
    print('P6: 202 ABC scene samples, 8 head masks, 24 scroll thresholds, 8 colors, 25 row schedules, 20 status schedules and',
          len(data['clips']),'Lottie timing references passed.')


if __name__ == '__main__':
    main()
