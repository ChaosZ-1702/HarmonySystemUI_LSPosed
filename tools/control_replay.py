"""Cross-check the companion's P4 order and card layout against original ABC, plus the MagicOS ports.

First run tools/host_dex.py --index and tools/test.py. All device data are synthetic.
The audit resolves *candidates*. A DEX method definition alone does not prove execution.
"""
import csv
from functools import lru_cache

from reference_replay import ark, method, run, check, SCENE, ROOT, DEST
from trace_abc import records, load, method_info

OUT = ROOT / 'work/reports'
EXT = 'extendedtoggles.hsp'
MEDIA = 'mediacontrolcomponent.hsp'
# key, source record, method offset, expected action branch, MagicOS interactor name stem
TILES = [
    ('WIFI', 'WifiController', 0x45cd6b, 'switchWifiStatus', 'HnWifi'),
    ('BLUETOOTH', 'BluetoothController', 0x16cc20, 'switchBluetoothStatus', 'HnBt'),
    ('FLASH', 'FlashlightController', 0x19bcdd, 'switchFlashlightStatus', 'Flashlight'),
    ('RING', 'RingModeController', 0x3d85c5, 'changeMode', 'HnSoundSilent'),
    ('ROTATE', 'AutoRotateController', 0x169982, 'setScreenOrientationLocked', 'RotationLock'),
    ('SCAN', 'ApplicationToggleController', 0x168874, 'startAbility', 'QRCodeScanner'),
    ('SHARE', 'HuaweiShareToggleController', 0x1bd513, 'handleClickWithScreenLock', 'HnInstantShare'),
    ('AIRPLANE', 'AirplaneController', 0x11a52f, 'switchAirplaneStatus', 'HnAirplaneMode'),
    ('DATA', 'MobileDataController', 0x2bda28, 'switchMobileDataStatus', 'DataSwitch'),
    ('HOTSPOT', 'HotSpotController', 0x1bb4d1, 'switchHotspotStatus', 'HnHotspot'),
    ('SCREENSHOT', 'ScreenshotController', 0x168df3, 'setPanelDismissCallback', 'HnScreenShot'),
    ('RECORD', 'ScreenToggleController', 0x432bb6, 'registerMonitor', 'HnScreenRecord'),
    ('CAST', 'HwCastToggleController', 0x1bc61a, 'handleOnControlCenterWithScreenLock', 'AirSharing'),
    ('LOCATION', 'LocationController', 0x2bc50f, 'isLocationPrivacyConfirmed', 'HnLocation'),
    ('NFC', 'NfcController', 0x2bf938, 'handleClickWithScreenLock', 'HnNfc'),
    ('DARK', 'DarkModeController', 0x19210d, 'switchColorModeStatus', 'HnUiModeNight'),
    ('SAVE', 'PowerSavingToggleController', 0x3d6953, 'updatePowerModeData', 'LowPowerMode'),
    ('DND', 'FocusModeToggleController', 0x19c619, 'lockClickScenarioMode', 'Modes'),
    ('TIMER', 'ApplicationToggleController', 0x168917, 'handleClickWithScreenLockAndEdit', 'Custom'),
    ('CALCULATOR', 'ApplicationToggleController', 0x1688fb, 'handleClickWithScreenLockAndEdit', 'Custom'),
    ('MEMO', 'SoundRecorderController', 0x16909c, 'checkStateToAbility', 'Custom'),
    ('READING', 'EBookToggleController', 0x16b5, 'EBOOK_MODE', 'EbookMode'),
    ('EYE', 'EyeComfortToggleController', 0x24d9, 'openSubpagePanel', 'EyeComfortMode'),
]
PANELS = [
    ('DEVICE', 'SuperDeviceController', 0x3d35b9, 'handleOnControlCenterWithScreenLockForUIE',
     'SuperDevicePluginManagerImpl.onPluginConnected','SuperDevicePluginManagerImpl.onPluginDisconnected'),
    ('BRIGHTNESS', 'BrightnessButtonViewModel', 0x189b1d, 'setBrightValue',
     'HnBrightnessController.onChanged','HnCentralSliderView.setValue'),
    ('VOLUME', 'VolumeButtonViewModel', 0x43944b, 'setVolume',
     'QsVolumeController.onProgressChanged','QsVolumeController.updateRowUi'),
    ('MEDIA', 'CardMediaController', 0x134c1, 'getCurrentController',
     'HnControlCenterMediaView.bindButtonCommon','HnMediaControlPanelEx.updateSeekBar'),
]


def phone():
    with (OUT/'control-grid.tsv').open(encoding='utf-8') as f:
        sizes = list(map(int, next(f).split()))
        quick, cards = next(f).strip().split('|')
        cases = list(csv.reader(f, delimiter='\t'))
    variables = {}
    run(method(0x173fe1, 0x1742d0), {'v7': variables}, modules={'Number': 'Number', 6: {}},
        calls={'getSystemParam': lambda _s, _k, fallback: fallback}, stop=0xd46eb5)
    check(sizes, [variables['QUICK_TOGGLE_MIN'], variables['QUICK_TOGGLE_MAX'], variables['TOP_TOGGLE_ROWS_MAX']])
    with (ROOT / 'reports/resources.tsv').open(encoding='utf-8') as f:
        strings = {int(r['id'],16):r['value'] for r in csv.DictReader(f,delimiter='\t')
                   if r['package']==SCENE and r['config']=='2' and r['type']=='9'}
    default = method(0x176d04, 0x177a2e)
    for product, expected in [('',quick[9:]), ('flashlight,nfc','flashlight,nfc')]:
        calls = {'getProductDefaultQuickToggleString':lambda _owner:product,
                 'isEmpty':lambda _owner, s:not s, 'getInnerString':lambda _owner, obj:strings[obj['id']],
                 'showInfo':lambda *_:None}
        check(run(default,{'v7':{}},modules={9:{},43:{}},lex={(1,1):{},(1,2):'CC'},calls=calls),expected)
    check(cards,strings[2382364932])
    row_logic = method(0x18da80,0x18dea3)
    placement = method(0x18da80,0x18e06f)
    for spec, expected_rows, expected_slots in cases:
        parts = spec.split(',')
        rows = run(row_logic, {'v14':parts},modules={15:['mediaCard','combined_slider']},
                   calls={'includes':lambda obj, val:val in obj})
        check(rows,int(expected_rows))
        mask=[[-1,-1] for _ in range(rows)]
        actual=[]
        for i, item in enumerate(parts):
            result=run(placement,{'v11':i,'v12':item=='mediaCard','v13':mask},lex={(0,2):-1})
            actual.append(':'.join(map(str,result)))
        check(','.join(actual),expected_slots)
    return len(cases)


@lru_cache(maxsize=1)
def interactor_table():
    result = {}
    with (DEST/'members.tsv').open(encoding='utf-8') as f:
        for line in f:
            dex,offset,kind,signature,*_ = line.split('\t')
            if kind!='method' or offset=='0x0':
                continue
            owner,method_name=signature.split(';->')
            name=method_name.split('(')[0]
            if name not in ('tileData','handleInput','availability') and not any(
                    x.endswith('.'+name) for rule in PANELS for x in rule[4:]):
                continue
            result.setdefault(owner.rsplit('/',1)[-1]+'.'+name,[]).append(dex+'@'+offset)
    return result


def resolve(port):
    hits = interactor_table().get(port,[])
    if len(hits)!=1:
        raise ValueError((port,hits))
    return port+' '+hits[0]


def actions():
    with (OUT/'controls.tsv').open(encoding='utf-8') as f:
        data={r['key']:r for r in csv.DictReader(f,delimiter='\t')}
    ports=list(PANELS)
    for key,record,offset,evidence,stem in TILES:
        head=stem if key=='RING' else stem+'Tile'
        action=head+('ActionInteractor' if key=='RING' else 'UserActionInteractor')
        ports.append((key,record,offset,evidence,action+'.handleInput',head+'DataInteractor.tileData'))
    rows = []
    for pkg in (SCENE,EXT,MEDIA):
        sha=load(pkg)
        candidates = {r['record'].rsplit('/',1)[-1].split('&')[0]:int(r['offset'],16)
                      for r in records() if r['package']==pkg}
        for key,record,offset,branch,click,receipt in ports:
            if record not in candidates:
                continue
            rec=candidates[record]
            found = next(r for r in method_info(rec) if r[0]==offset)
            name=found[1].split('#')[-1]
            # A debug string can mention the service earlier than the actual access.
            matches=[s for s in ark.dis(found[2],offset,targets=True)
                     if s.split()[1] != 'lda.str' and branch.lower() in s.lower()]
            matches.sort(key=lambda s: not s.split()[1].startswith('callthis'))
            if not matches:
                raise ValueError((record,name,branch))
            item=data.pop(key)
            available=resolve(receipt.replace('.tileData','.availability')) if receipt.endswith('.tileData') else ''
            rows.append([key,item['source'],item['spec'],pkg,sha,record,hex(rec),name,hex(offset),
                         matches[0].split()[0],branch,available,resolve(click),resolve(receipt)])
    check(list(data),[])
    with (OUT/'control-ports.tsv').open('w',encoding='utf-8',newline='') as f:
        t=csv.writer(f,delimiter='\t',lineterminator='\n')
        t.writerow('key source spec package sha256 record record_offset method method_offset branch_pc keyword availability action_or_attach receipt_or_detach'.split())
        t.writerows(sorted(rows))
    return len(rows)


if __name__=='__main__':
    load(SCENE)
    cases=phone()
    print('P4:',cases,'card layouts, parameter defaults, resource fallback and product override verified.')
    print('P4:',actions(),'source actions and DEX ports checked. Candidates only. See work/reports/control-ports.tsv.')
