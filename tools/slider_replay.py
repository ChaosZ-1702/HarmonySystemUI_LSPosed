"""P4 compare phone slider math with the original Ark instructions.

No system setting or audio route is accessed. Physical ranges, drag samples, call
and alarm limits are explicit test inputs. Gesture recognizers are not emulated.
"""
import csv
import json
import math
import subprocess
from collections import Counter

from build import ROOT, WORK, java_home, compile_java, exe
from reference_replay import SCENE, check, load, method, run

COMMON = 'controlcentercommon.hsp'
BASE = 0xe375
LIGHT = 0x18972d
VOLUME = 0x43914d
METHODS = {
    COMMON: {
        'pan': (BASE,0xeac8), 'fill': (BASE,0xe858), 'tap': (BASE,0xec0c),
        'clamp': (BASE,0xebf1), 'level': (BASE,0xea0b), 'size': (0xee2d,0x10022),
        'rounding': (0xee2d,0xf2a2),
    },
    SCENE: {
        'brightness': (LIGHT,0x189bbf), 'brightness_position': (LIGHT,0x189a60),
        'volume_pan': (VOLUME,0x439620), 'volume_tap': (VOLUME,0x43963d),
        'brightness_button': (0x178787,0x178c9e), 'volume_button': (0x439e93,0x43a28d),
    },
}


def probe():
    d = WORK / 'slider-probe'
    core = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/core'
    compile_java(d,[core/'SliderRules.java',ROOT/'tests/SliderProbe.java'],[],d/'classes')
    output = subprocess.check_output([exe(java_home(), 'java'),'-cp',d/'classes','SliderProbe'])
    return [list(map(float,line.split())) for line in output.decode('ascii').splitlines()]


def verify_resources(code):
    check(next(row[-1] for row in code['rounding'] if row[0]=='0007b1e1'),'32')
    for key, model in [('brightness_button','BrightnessButtonViewModel'),('volume_button','VolumeButtonViewModel')]:
        check(any(row[-1]==model for row in code[key] if row[1].startswith('throw.')),True)
    expected = {'button_width':144,'button_height':64,'width':128,'height':48,
                'height_vertical':128,'icon_size':24}
    with (ROOT/'reports/resources.tsv').open(encoding='utf-8') as f:
        actual = {r['name'].removeprefix('Control_center_slider_'):int(r['value'])
                  for r in csv.DictReader(f,delimiter='\t') if r['package']==COMMON and r['config']=='2'
                  and r['name'].startswith('Control_center_slider_')
                  and r['name'].removeprefix('Control_center_slider_') in expected}
    return check(actual,expected)


def sample(code, row, count):
    (bits,extent,low,high,physical,ui,x,y,dx,dy,fill,level,end,pan,tap) = row
    light, horizontal, rtl, floor = (bool(int(bits)&(1<<i)) for i in range(4))
    kind = ('VOICE_CALL' if rtl else 'ALARM') if floor else 'MEDIA'
    view = dict(isHorizontal=horizontal, sliderWidth=extent if horizontal else 48,
                sliderHeight=48 if horizontal else extent)
    data = dict(viewData=view, animData=dict(uiValue=ui), physicsValue=physical,
                physicsValueRange=high-low, minBrightnessValue=low, isPanelDismissing=False,
                currentVolumeType=kind, canAdjustMinValue=extent/15,
                lastOffsetX=4.75, lastOffsetY=-1.25, currentEndPosition=ui, log={})
    calls = dict(getViewData=lambda owner:view, getAnimData=lambda owner:owner['animData'],
                 getMinValue=lambda owner:low, getMaxValue=lambda owner:high,
                 showInfo=lambda *args:None, showWarn=lambda *args:None,
                 ceil=lambda m,v:math.ceil(v), pow=lambda m,a,b:math.pow(a,b),
                 round=lambda m,v:math.floor(v+.5), abs=lambda m,v:abs(v),
                 max=lambda m,a,b:max(a,b), min=lambda m,a,b:min(a,b), isRTL=lambda owner:rtl,
                 onCurrentEndPositionChange=lambda owner:None,
                 updateDraggingHarmoniumAction=lambda *args:None, updateDraggingPointLightAction=lambda *args:None)
    params = dict(lex={(1,0):'slider',(0,0):{},(0,1):'brightness'},calls=calls,
                  modules={21:{},6:{},14:dict(AudioVolumeType={'ALARM':'ALARM','VOICE_CALL':'VOICE_CALL'}),
                           'Math':{},'Number':dict(EPSILON=2**-52)})
    size = run(code['size'],{'v3':dict(viewData=view,animViewData=data['animData'])},**params)
    check(size,dict(width=ui if horizontal else 48,height=48 if horizontal else ui))
    if light:
        value = run(code['brightness'],{'v6':data},**params)
        position = run(code['brightness_position'],{'v8':data},**params)
    else:
        value = run(code['level'],{'v7':data},**params)
        position = run(code['fill'],{'v7':data},**params)
    check(value,level)
    check(math.isclose(fill,position,rel_tol=1e-12,abs_tol=1e-12),True)
    touch = dict(fingerList=[dict(localX=x,localY=y)])
    if light:
        target = run(code['tap'],{'v5':data,'v6':touch},**params)
    else:
        target = run(code['volume_tap'],{'v6':data,'v7':touch},**params)
    check(target,tap)
    move = dict(offsetX=dx+data['lastOffsetX'],offsetY=dy+data['lastOffsetY'])
    run(code['pan'],{'v6':data,'v7':move},**params)
    check(data['currentEndPosition'],end)
    check(run(code['clamp' if light else 'volume_pan'],{'v9':data},**params),pan)
    if ui==extent:
        data['isPanelDismissing']=True
        run(code['pan'],{'v6':data,'v7':dict(offsetX=200,offsetY=-200)},**params)
        check(data['currentEndPosition'],end)
        count['dismissing'] += 1
    count['brightness' if light else kind] += 1


def main():
    code, sources = {}, {}
    for pkg, items in METHODS.items():
        sources[pkg] = dict(sha256=load(pkg), methods={label:[hex(rec),hex(mid)] for label,(rec,mid) in items.items()})
        for label, (rec,mid) in items.items():
            code[label]=method(rec,mid)
    sizes = verify_resources(code)
    rows = probe()
    check(len(rows),6192)
    count = Counter()
    for row in rows:
        sample(code,row,count)
    out=WORK/'reports'
    out.mkdir(parents=True,exist_ok=True)
    (out/'sliders.json').write_text(json.dumps(dict(sources=sources, dimensions=sizes, inputs=len(rows),
        results=count),indent=2)+'\n',encoding='utf-8',newline='\n')
    print('Sliders',len(rows),'input sets. Geometry, physical values, tap, pan, clamp and dismissal OK.',dict(count))


if __name__=='__main__':
    main()
