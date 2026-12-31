"""Compare the gesture model with the identified phone instruction slices.

Inputs are artificial. UI, clock and platform calls outside the slices use explicit
test doubles. No code from the guest is executed by a platform runtime.
"""
from collections import defaultdict
import csv
import json
import math
import subprocess

from build import WORK, compile_java, exe, java_home
from check_host import JAVA
from reference_replay import ROOT, SCENE, COMMON, check, load, method, run

MANAGER, BAR, PANEL, SWITCH = 0x2aaba, 0x3b6931, 0x32ad17, 0x32a202
PAGES = {'NOTIFICATION_PANEL':'NOTICES', 'CONTROL_CENTER_PANEL':'CONTROLS'}
STATE = dict(NONE='TRACKING', HORIZONTAL='HORIZONTAL', VERTICAL='VERTICAL',
             HORIZONTAL_REVERSES='REV', HORIZONTAL_UP_BACK='BACK', PRE_VERTICAL='PRE',
             VERTICAL_FLING='RETURN', VERTICAL_FLING_SWITCH='SWITCH')
MATH = {'min':lambda _,a,b:min(a,b), 'max':lambda _,a,b:max(a,b),
        'abs':lambda _,a:abs(a), 'exp':lambda _,a:math.exp(a)}
LOG = {'showInfo':lambda *_:None}


def probe():
    folder = WORK / 'panel-probe'
    classes = folder / 'classes'
    compile_java(folder,[JAVA.parent/'core/PanelRules.java',ROOT/'tests/PanelProbe.java'],[],classes)
    data = subprocess.check_output([exe(java_home(),'java'),'-cp',classes,'PanelProbe'])
    result = defaultdict(list)
    for tag,*row in csv.reader(data.decode('ascii').splitlines(),delimiter='\t'):
        result[tag].append(row)
    return result


def near(actual, expected):
    if not math.isclose(float(actual),float(expected),rel_tol=1e-6,abs_tol=1e-5):
        raise ValueError((actual,expected))


def compare():
    rows = probe()
    common = load(COMMON)
    lex = {}
    run(method(MANAGER,0x2ac67),{},lex=lex,start=0x11caaf,stop=0x11caf7)
    slop = run(method(MANAGER,0x2adea),{},lex=lex)
    extent = run(method(MANAGER,0x2b375),{},lex=lex)
    reversal = run(method(MANAGER,0x2b417),{},lex=lex)
    constants = {}
    run(method(MANAGER,0x2b151),{'v2':constants},start=0x118d53,stop=0x118d9d)
    stiffness,damping,k,settle,fast = rows['spring'][0]
    near(k,constants['FINGER_BEHAVIOR_K'])
    near(settle,constants['PANEL_OPACITY_DURATION'])
    near(fast,constants['PANEL_OPACITY_DURATION_WITH_FAST_SPEED'])

    code = method(MANAGER,0x2b577)
    for w,hole,portrait,pocket,density,x,boundary,side in rows['split']:
        reg = {'v10':float(x)}
        parts = {37:{'instance':{}}, 5:{}, 14:{'instance':{'orientation':int(portrait=='true')}},
                 54:{'Orientation':{'PORTRAIT':1}},11:{'instance':dict(position=1,width=int(hole))},
                 10:{'MIDDLE':1},13:{},40:PAGES,'vp2px':'vp2px'}
        hooks = {'getStatusBarArea':lambda _:{'width':int(w)},'vp2px':lambda _,v:v*float(density),
                 'isFoldExpandedOrHalf':lambda _:False}
        run(code,reg,modules=parts,lex={**lex,(0,13):pocket=='true'},calls=hooks,stop=0x11a31f)
        near(reg['v2'],boundary)
        check(reg['v0'],side)

    code = method(MANAGER,0x2afd7)
    for x,y,direction in rows['direction']:
        obj = {'dropDirection':STATE['NONE']}
        def go(a,b):
            return run(code,{'v6':a,'v7':b},modules={'Math':{},39:STATE},calls=MATH,lex={(0,1):obj})
        check(go(float(x),float(y)),direction)
        if direction!='TRACKING':
            check(go(float(y),float(x)),direction)

    speed_values = set()
    code = method(MANAGER,0x2af13)
    for x,ms,accepted,initial in rows['switch']:
        event = {}
        args = {'v0':0,'v1':int(x),'v12':{'startTime':0}}
        run(code,args,lex={**lex,(0,0):{},(0,1):{'dropDownEvent':event}},
            modules={'Math':{},'Date':{},24:{'SUCCESS':1,'FAIL':0},39:STATE,40:PAGES},
            calls={**MATH,**LOG,'now':lambda _:int(ms)},start=0x11b46a,stop=0x11b613)
        check('target' in event,accepted=='true')
        if accepted=='true':
            check(event['target'],'CONTROLS' if int(x)<0 else 'NOTICES')
        else:
            check(event['targetChanged'],'BACK')
        speed_values.add((event['speedX'],initial))

    code = method(MANAGER,0x2b0e5)
    for origin,x,travel,*_ in rows['drag']:
        event = {'target':origin}
        run(code,{'v0':0,'v1':int(x)},lex={**lex,(0,1):{'dropDownEvent':event}},
            modules={40:PAGES},start=0x11b998,stop=0x11b9f2)
        near(event['targetChangedMove'],travel)

    scene = load(SCENE)
    update = method(0x3b9725,0x3b99dd)
    release = method(0x3b9725,0x3b9986)
    for first,high,final,granted,accepted in rows['desktop']:
        state={'maxOffsetY':0,'lastOffsetY':0}
        for y in (first,high,final):
            run(update,{'v5':float(y),'v11':state},start=0x172e89e,stop=0x172e8d8)
        registers={'v7':state,'v8':{'succeed':granted=='true'}}
        run(release,registers,modules={22:{}},calls={'getTouchSlop':lambda _:slop},
            start=0x172e323,stop=0x172e34f)
        canceled=[]
        run(release,registers,calls={'handleDropdownGestureCancel':lambda _:canceled.append(1)},
            start=0x172e3aa,stop=0x172e3c7)
        check(not canceled,accepted=='true')
    code = method(BAR,0x3b7b85)
    for y,progress,extra,target in rows['down']:
        item = {'dropDownEvent':{},'isShowTargetPanel':False,'targetPanelByTouchX':'NOTICES'}
        targets = []
        run(code,{'v0':0,'v4':float(y),'v18':item},lex={(1,1):{}},
            modules={141:{},'Math':{}},calls={**MATH,**LOG,'getTouchSlop':lambda _:slop,
                'getPanelShowDistance':lambda _:extent,'setTargetPanel':lambda _,panel:targets.append(panel)},
            start=0x17270ff,stop=0x1727229)
        near(item['dropDownEvent']['progress'],progress)
        near(item['dropDownEvent']['moveY'],extra)
        check(targets,['NOTICES'] if target=='true' else [])

    motion = method(SWITCH,0x32aa5f)
    for value,initial in speed_values:
        args = {'v2':{}}
        run(motion,args,lex={(0,2):{'dropDownEvent':{'speedX':value}}},modules={26:{}},
            calls={'springCurve':lambda _,*params:params},start=0x1433232,stop=0x1433285)
        values = args['v2']['curve']
        for val,ref in zip(values,(initial,1,stiffness,damping),strict=True):
            near(val,ref)

    forward = method(SWITCH,0x32abf5)
    reverse = method(SWITCH,0x32aa7c)
    for origin,_,travel,fade,retreat in rows['drag']:
        sign = 1 if origin=='CONTROLS' else -1
        item = {'dropDownEvent':{'targetChangedMove':float(travel),'target':origin},'currentPanel':origin}
        if float(travel)*sign>0:
            run(forward,{'v7':item,'v8':sign},modules={'Math':{}},calls=MATH)
            near(item['contentOpacity'],1-float(fade))
            near(item['contentScale'],1-float(fade)/10)
            near(item['contentTransX'],0)
        else:
            run(reverse,{'v10':item,'v11':sign},modules={'Math':{}},calls=MATH)
            near(item['contentTransX'],-sign*float(retreat))

    incoming = method(SWITCH,0x32ac12)
    for origin,travel,span,x,opacity,scale,other,alpha,direction in rows['frame']:
        sign = 1 if origin=='CONTROLS' else -1
        event = {'targetChangedMove':float(travel),'target':origin}
        source = {'dropDownEvent':event,'currentPanel':origin}
        advance = float(travel)*sign > 0
        check(advance,direction=='true')
        if advance:
            run(forward,{'v7':source,'v8':sign},modules={'Math':{}},calls=MATH)
            target = {'dropDownEvent':event,'horizontalDropPanelPosition':float(span),'isHorizontalStart':False}
            run(incoming,{'v3':target,'v4':-sign})
            near(target['contentOpacity'],alpha)
            near(target['contentScale'],1)
            near(target['contentZIndex'],3)
            # Host adaptation stops the incoming layer when it reaches the edge of a narrow window.
            near(-sign*max(0,-sign*target['contentTransX']),other)
        else:
            run(reverse,{'v10':source,'v11':sign},modules={'Math':{}},calls=MATH)
            near(-sign*float(span),other)
            near(0,alpha)
        for key,val in [('contentOpacity',opacity),('contentScale',scale),('contentTransX',x)]:
            near(source[key],val)

    step = method(PANEL,0x32c145)
    finish = method(PANEL,0x32b72b)
    for y,vy,accepted in rows['open']:
        event = {}
        item = {'dropDownEvent':event,'lastTarget':'NOTICES','target':'CONTROLS',
                'startY':0,'endY':float(y),'speedY':float(vy)}
        passed = run(step,{'v0':0,'v2':float(y)},lex={(0,0):item},start=0x143dcb1,stop=0x143dce6)
        event['targetChanged'] = 'VERTICAL' if passed else 'PRE'
        current = 'CONTROLS' if passed else 'NOTICES'
        result = []
        run(finish,{'v7':item},lex={(0,0):{}},modules={101:{},84:STATE,'Math':{}},
            calls={**LOG,**MATH,'getVerticalFlingSpeed':lambda _:reversal,
                   'setVerticalBackStatus':lambda _,v:result.append('back'),
                   'getCurrentTargetPanel':lambda _:current, 'switchPanel4VerticalFling':lambda _:None,
                   'setTargetPanel':lambda _,v:result.append(v),'touchEndCheckAnim':lambda _:None},
            start=0x143c47f)
        check('back' not in result and ('CONTROLS' in result or current=='CONTROLS'),accepted=='true')

    report = dict(sources={SCENE:scene,COMMON:common}, slop=slop, distance=extent,
                  reverse_speed=reversal, springs=len(speed_values), counts={k:len(v) for k,v in rows.items()})
    out = WORK / 'reports'
    out.mkdir(parents=True,exist_ok=True)
    (out/'panel-replay.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf8')
    with (out/'panel-traces.tsv').open('w',encoding='utf8',newline='') as file:
        table = csv.writer(file,delimiter='\t',lineterminator='\n')
        for kind,group in rows.items():
            for row in group: table.writerow([kind,*row])
    print(f'P3 source branches matched {sum(report["counts"].values())} combinations. {report["counts"]}')


if __name__ == '__main__':
    compare()
