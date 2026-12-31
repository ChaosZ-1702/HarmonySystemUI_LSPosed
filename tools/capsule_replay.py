"""Replay the status-bar side of the live-activity handoff on synthetic rectangles.

The 28vp HBN style is selected by the original product-series branch. The right limit
starts after padding resolution. The host is free to reserve a larger area. All
positions refer to the physical screen before mirroring the preview.
"""
from collections import Counter
import json
import math
import subprocess
import struct

from build import ROOT, WORK, compile_java, java_home, exe
from reference_replay import SCENE, COMMON, check, load, method, run

BAR=0x445df0
METHODS={
    COMMON: {'style':(0x1fc71,0x1fd55)},
    SCENE: {'gap':(0x2b13fa,0x2b1c94), 'padding':(BAR,0x446660), 'overlap':(BAR,0x44669a),
            'size':(BAR,0x44634c), 'limit':(BAR,0x4464ad), 'publish':(0x2b13fa,0x2b1ceb)}
}


def probe():
    d=WORK/'capsule-probe'
    core=ROOT/'app/src/main/java/io/github/chaosz/harmonysystemui/core'
    compile_java(d,[core/'StatusRules.java',ROOT/'tests/CapsuleProbe.java'],[],d/'classes')
    raw=subprocess.check_output([exe(java_home(),'java'),'-cp',d/'classes','CapsuleProbe'])
    return [r.split() for r in raw.decode('ascii').splitlines()]


def style(code,product):
    values={}
    run(code['style'],{'v24':values},stop=0xfee1a,modules={4:dict(productSeries=product)},
        calls={'includes':lambda s,name:name in s})
    return values


def compare(code,values,row):
    kind,*data=row
    if kind=='style':
        keys=['CAPSULE_HEIGHT','CAPSULE_RADIUS','CAPSULE_FONT_SIZE','CAPSULE_FONT_MIN_SIZE']
        check([values[k] for k in keys], list(map(int,data)))
    elif kind=='gap':
        middle,before,n,expected=map(int,data)
        vm=dict(cutoutVm=dict(holes=[{}]*n))
        def gap(owner, first=False):
            return run(code['gap'],{'v3':owner,'v4':first},modules={26:values},
                       calls={'isMiddleCutout':lambda _:bool(middle)})
        check(gap(vm,bool(before)),expected)
        # Publish one synthetic item at offset -40..18 before the status layout merges bounds.
        out={}
        regs={'v27':vm,'v0':0,'v1':dict(left=180),'v2':True,'v3':out,'v4':-40,'v5':18}
        run(code['publish'],regs,start=0x123b25a,stop=0x123b28e,calls={'getCapsuleStatusbarGap':gap})
        run(code['publish'],regs,start=0x123b337,stop=0x123b38d,calls={'isMiddleCutout':lambda _:bool(middle)})
        check(out,dict(left=140-(expected if middle else 0),right=198+(expected if middle else 0)))
    elif kind=='circle':
        radius,expected=map(float,data)
        hole=dict(left=150,top=4,width=2*radius,height=2*radius,holes=[{}],position=1,holeRadius=radius)
        box={}
        vm=dict(cutoutVm=hole,capsulePosition=box)
        run(code['padding'],{'v6':vm},stop=0x195a099,modules={5:dict(MIDDLE=1),15:values},
            calls=dict(isInStatusBar=lambda _:True))
        check(vm['metaBallPadding'],expected)
        check(box,dict(left=150-expected,top=4-expected,width=28,height=28,holes=hole['holes']))
    elif kind=='overlap':
        bits=int(data[0])
        edge,icon,expected=map(float,data[1:])
        vm=dict(currentLayoutSnapShotObj=dict(snapShotCapsuleRight=edge,cacheLayoutIsVisibleIcons={}),
                isExistCapsule=bool(bits&1),cutoutVm={})
        calls=dict(isMiddleCutout=lambda _:bool(bits&2),has=lambda _,key:bool(bits&4),
                   isDropDownRule=lambda _:bool(bits&8),getMoveDownVM=lambda _:{},
                   checkNeedMoveDown=lambda _:bool(bits&16),showInfo=lambda *_:None)
        result=run(code['overlap'],{'v7':vm,'v8':icon,'v9':'test'},
                   lex={(0,0):{}},modules={18:dict(LIVE_VIEW_CAPSULE=1),30:{}},calls=calls)
        check(result,bool(expected))
    elif kind=='limit':
        bits=int(data[0])
        width,padding,battery,density,hole,expected=map(float,data[1:])
        vm=dict(cutoutVm=dict(left=hole-20,width=20),vmInjector={},deviceInfoVm=dict(width=width*density),
                capsulePosition={},isShowFullScreenTitleBar=bool(bits&2))
        calls=dict(isMiddleCutout=lambda _:bool(bits&1),getStatusBarIconVm=lambda _,slot:dict(width=battery),
                   floor=lambda _,x:math.floor(x),vp2px=lambda _,v:v*density,px2vp=lambda _,p:p/density,
                   max=lambda _,a,b:max(a,b))
        params=dict(calls=calls,modules={0:{},18:dict(SLOT_STATUS_BATTERY=1),'Math':{}})
        run(code['size'],{},lex={(0,0):vm},start=0x19563d7,stop=0x1956491,**params)
        run(code['limit'],{'v0':padding,'v14':vm},start=0x1957163,stop=0x19572cf,**params)
        actual=vm['capsulePosition']['capsuleRightMax']
        check(struct.pack('>f',actual),struct.pack('>f',expected))
    else:
        raise ValueError(kind)


def main():
    sources,code={},{}
    for package,items in METHODS.items():
        sources[package]=dict(sha256=load(package),methods={k:[hex(r),hex(m)] for k,(r,m) in items.items()})
        for k,(r,m) in items.items():
            code[k]=method(r,m)
    values=style(code,'HBN')
    check(style(code,'ALN')['CAPSULE_HEIGHT'],29)
    results=Counter()
    for row in probe():
        compare(code,values,row)
        results[row[0]]+=1
    check(dict(results),dict(style=1,gap=12,circle=8,overlap=1568,limit=900))
    out=WORK/'reports'
    out.mkdir(parents=True,exist_ok=True)
    (out/'capsules.json').write_text(json.dumps(dict(sources=sources,results=results),indent=2)+'\n',
                                     encoding='utf-8',newline='\n')
    print('Capsule handoff OK',dict(results))


if __name__=='__main__':
    main()
