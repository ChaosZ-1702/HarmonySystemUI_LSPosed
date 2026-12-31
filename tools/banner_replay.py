"""P5. Exercise the two different phone gesture policies in the original ABC.

Compare the animation parameters and delay controls, without emulating ArkUI,
WallClock, coroutine resumption, live card extension code or system snoozing.
"""
from collections import Counter
import json
import math
import subprocess
from build import ROOT, WORK, java_home, compile_java, exe
from reference_replay import SCENE, COMMON, check, load, method, run

LIVE=0x2b83d0
VERTICAL=0x2cc0d1
EXTENSION='liveviewext.hsp'
METHODS={
    COMMON:{'curves':(0x15de8,0x15ecd)},
    EXTENSION:{'geometry':(0x33fe,0x36a9),'collapse':(0x33fe,0x3658)},
    SCENE:{'config':(0x2c1640,0x2c1734),'radius':(VERTICAL,0x2cc7dd),'release':(VERTICAL,0x2cc7a3),
           'live_init':(LIVE,0x2b8560),'live_start':(LIVE,0x2b84ec),'live_end':(LIVE,0x2b8526),
           'live_drag':(LIVE,0x2b86c1),'live_timer':(0x2b86fb,0x2b8a1c),'timeout':(0x2b86fb,0x2b8c60)}
}


def probe():
    base=WORK/'banner-probe'
    core=ROOT/'app/src/main/java/io/github/chaosz/harmonysystemui/core'
    compile_java(base,[core/'BannerRules.java',ROOT/'tests/BannerProbe.java'],[],base/'classes')
    raw=subprocess.check_output([exe(java_home(),'java'),'-cp',base/'classes','BannerProbe'])
    return [list(map(float,r.split())) for r in raw.decode('ascii').splitlines()]


def parameters(code,header):
    timeout,length,delay,replace,k,d,rk,rd=map(int,header)
    timer={}
    run(code['live_timer'],{},lex=timer,start=0x1267bf1,stop=0x1267bf8)
    check(timer[0,3],timeout)
    for instant in [True,False]:
        regs={}
        run(code['timeout'],regs,lex={(1,3):timer[0,3],(0,0):dict(duration=1234)},
            start=0x1265fc9,stop=0x1265fed,calls=dict(isInstantBanner=lambda _:instant))
        check(regs['v0'],1234 if instant else timeout)
    curves={}
    spring=lambda _,*args:list(args)
    run(code['curves'],{'v14':curves},modules={0:{}},calls={'springCurve':spring})
    check(curves['BANNER_SWIPE_CURVE'],[0,1,rk,rd])
    geo={}
    run(code['geometry'],{'v0':geo},start=0x1f8b3,stop=0x1f924,
        modules={10:{}},calls=dict(springCurve=spring))
    check(geo['EXPAND_SIZE_CURVE'],[0,1,k,d])
    check(geo['EXPAND_CURVE_COMPLETE_TIME'],length)
    timings=[row[-1] for row in code['collapse'] if row[1]=='createobjectwithbuffer' and 'delay' in row[-1]]
    check(timings,[f'[curve,0,duration,0,delay,{delay},event,0]',f'[delay,{replace},duration,1,event,0]'])
    config={}
    run(code['config'],{'v22':config},stop=0x1281313,modules={0:{},1:{}},
        calls=dict(interpolatingSpring=spring,isPC=lambda _:False))
    check(config['HEADS_UP_SHOW_ANIM_PARAM']['curve'],[0,1,rk,rd])
    check(config['HEADS_UP_EFFECT_TRAN_Y'],-420)
    constants={}
    run(code['live_init'],{},lex=constants,start=0x1261cf5,stop=0x1261d20)
    return config,constants


def compare(code,config,const,case,results):
    bits,speed,dy,radius,hide,fold,drag=case
    landscape,immersive=bool(int(bits)&1),bool(int(bits)&2)
    v=run(code['radius'],{},modules={11:{},27:dict(isDisplayLandscape=landscape)},
          calls=dict(isPhoneLayout=lambda _:True))
    check(v,radius)
    log=[]
    banner=dict(bannerTransY=dy,vmInjector={})
    calls=dict(showInfo=lambda *args:None,abs=lambda _,v:abs(v),getBannerVm=lambda _:{},
               onHideBanner=lambda _:log.append('hide'),startTranYAnim=lambda _,*args:log.append(args))
    run(code['release'],{'v7':banner,'v8':immersive,'v9':dy},modules={17:config,'Math':{}},
        lex={(0,0):{},(0,1):''},calls=calls)
    check(log,[(-40,True),'hide'] if hide else [(0,False,True)])
    results['hide' if hide else 'return']+=1
    # Stop at the branch, before a reminder could be removed or a service could be called.
    result=run(code['live_end'],{'v14':dict(offsetY=dy)},lex={(1,2):const[0,2]},
               start=0x1261282,stop=0x1261299)
    check(result,bool(fold))
    results['live_fold' if fold else 'live_stay']+=1
    vm={'headVm':{},'isBottomToTop':dy<0}
    run(code['live_start'],{'v6':dict(velocity=speed)},lex={(0,0):vm},
        start=0x1261011,stop=0x1261049)
    lex={(0,0):dy,(0,2):vm,(1,3):const[0,3]}
    run(code['live_drag'],{},lex=lex,start=0x1261986,stop=0x12619a7)
    # No side card on this test device. Apply that branch's multiplication.
    run(code['live_drag'],{},lex=lex,start=0x1261b70,stop=0x1261b8e)
    check(math.isclose(vm['headVm']['contentOffsetY'],drag,abs_tol=.00001),True)


def main():
    code,sources={},{}
    for pkg,entries in METHODS.items():
        sources[pkg]=dict(sha256=load(pkg),methods={key:[hex(r),hex(m)] for key,(r,m) in entries.items()})
        for key,(r,m) in entries.items():
            code[key]=method(r,m)
    header,*cases=probe()
    check(len(cases),320)
    config,const=parameters(code,header)
    results=Counter()
    for case in cases:
        compare(code,config,const,case,results)
    out=WORK/'reports'
    out.mkdir(parents=True,exist_ok=True)
    (out/'banner.json').write_text(json.dumps(dict(sources=sources,inputs=len(cases),results=results),
                                              indent=2)+'\n',encoding='utf-8',newline='\n')
    print('Banner timing, radius, hide, fold and resistance OK',len(cases),dict(results))


if __name__=='__main__':
    main()
