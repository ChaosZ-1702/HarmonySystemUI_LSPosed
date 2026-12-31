"""P4 playback affordance, common commands and icon branch on the verified phone build.

No audio, Android session, app or host code is run here. The probe maps the original
Ark model's inputs. Real host affordances and denial always have priority over the model.
"""
import csv
import json
import subprocess
from collections import Counter

from build import WORK, ROOT, java_home, compile_java, exe
from reference_replay import method, load, run, check

MEDIA = 'mediacontrolcomponent.hsp'
CARD = 0x20bb4
PRESS = 0x2278c
SHOW = 0x24491
SYMBOL = 0x22676


def probe():
    d = WORK / 'media-probe'
    core = ROOT / 'app/src/main/java/io/github/chaosz/harmonysystemui/core'
    compile_java(d, [core / 'MediaRules.java', ROOT / 'tests/MediaProbe.java'], [], d / 'classes')
    output = subprocess.check_output([exe(java_home(), 'java'), '-cp', d/'classes', 'MediaProbe'])
    return [line.split() for line in output.decode('ascii').splitlines()]


def resources():
    constants = {}
    run(method(0x1c0a2, 0x1c460), {'v3': constants}, stop=0x108283)
    icons = {key: constants[key]['id'] for key in ('PLAY_SYMBOL', 'PAUSE_SYMBOL')}
    with (ROOT/'reports/control-symbols.tsv').open(encoding='utf-8') as f:
        symbols = {int(x['id'], 16): x for x in csv.DictReader(f, delimiter='\t')}
    with (ROOT/'reports/resources.tsv').open(encoding='utf-8') as f:
        matches, size = [], None
        for row in csv.DictReader(f, delimiter='\t'):
            if row['package']=='SystemResources.hap' and row['config']=='4' and int(row['id'],16) in icons.values():
                symbol = symbols[int(row['id'],16)]
                check(row['name'], symbol['name'])
                check(int(row['value'],16), int(symbol['unicode'][2:],16))
                matches.append(symbol['name'])
            if row['package']=='controlcentercommon.hsp' and row['name']=='media_control_card_btn_size' and row['config']=='2':
                size = int(row['value'])
    check(sorted(matches), ['pause_fill','play_fill'])
    check(size, 24)
    card = method(0x1f646,0x1f920)
    check(next(x for x in card if x[0]=='001148b4')[-1], '[[controlcentercommon].float.media_control_card_btn_size]')
    check(next(x for x in card if x[0]=='001148c5')[-2], 'cardMediaButtonSize')
    controls, triangles = {}, {}
    run(method(CARD,0x214d8), {}, lex=controls, start=0x12f678, stop=0x12f68d)
    check(controls[0,24],1.2)
    run(method(0x254e3,0x25863), {}, lex=triangles, start=0x1353ad, stop=0x135435)
    values = [triangles[0,i] for i in (0,7,14,15,4,2,3,1)]
    check(values,[20.5,24,2,12,16,4.8,3,15])
    return icons, size, values


def main():
    sha = load(MEDIA)
    icons, size, triangles = resources()
    show, press, symbol = method(CARD,SHOW), method(CARD,PRESS), method(CARD,SYMBOL)
    names = 'PREVIOUS NEXT FAST_FORWARD REWIND PLAY_AND_PAUSE LOOP_MODE FAVOR SPEED'.split()
    action = {name:name for name in names}
    rows = probe()
    check(len(rows),256)
    summary = Counter()
    for n, (index, enabled, pause_icon, *commands) in enumerate(rows):
        check(int(index), n)
        calling, media, cold, playing, play, pause, prev, nxt = (bool(n & (1<<i)) for i in range(8))
        valid = (['play'] if play else []) + (['pause'] if pause else [])
        data = dict(validCommands=valid, hasMedia=media, canColdStart=cold, isPlaying=playing,
                    isCanPlayPrevious=prev, isCanPlayNext=nxt, controller={}, style={'cardMediaButtonSize':size})
        run(show, {'v5':data}, calls={'includes': lambda values, item: item in values})
        check(data['isShowPlayButton'],enabled=='true')
        drawn, sent = [], []
        def play_command(controller, a, b):
            check((a,b),(False,False))
            sent.append('PLAY')

        calls = {
            'checkCall':lambda owner: calling,
            'showInfo':lambda owner, text: None,
            'showLoading':lambda owner: sent.append('LOADING'),
            'create':lambda owner, resource: drawn.append(resource),
            'fontSize':lambda owner, value: drawn.append(value),
            'callShowingPrevious':lambda controller: sent.append('PREVIOUS'),
            'callShowingNext':lambda controller: sent.append('NEXT'),
            'callShowingPlay':play_command,
            'callShowingPause':lambda controller: sent.append('PAUSE'),
            'startShowingDefaultApp':lambda controller: sent.append('START_DEFAULT'),
        }
        run(symbol, {}, lex={(0,0):data}, modules={'SymbolGlyph':{},5:icons}, calls=calls, stop=0x125da8)
        check(drawn,[icons['PAUSE_SYMBOL' if pause_icon=='true' else 'PLAY_SYMBOL'],'24vp'])
        for key, expected in zip(['PREVIOUS','PLAY_AND_PAUSE','NEXT'], commands, strict=True):
            sent.clear()
            run(press, {'v9':data,'v10':key}, lex={(1,1):{}}, modules={2:action}, calls=calls)
            actual = [] if expected=='IGNORE' else ['LOADING',expected] if expected=='START_DEFAULT' else [expected]
            check(sent,actual)
            summary[expected] += 1
    report = dict(archive=MEDIA, sha256=sha, record=hex(CARD),
                  methods=list(map(hex,(SHOW,PRESS,SYMBOL))), inputs=len(rows),
                  commands=summary, symbol_ids=icons, button_vp=size, triangle_constants=triangles)
    (WORK/'reports').mkdir(parents=True,exist_ok=True)
    (WORK/'reports/media.json').write_text(json.dumps(report,indent=2)+'\n',encoding='utf-8',newline='\n')
    print('Media',len(rows),'input combinations,',sum(summary.values()),'commands,',dict(summary))


if __name__ == '__main__':
    main()
