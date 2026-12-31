"""UI matrix on the disposable AOSP 37 HarmonyLab guest, never on a phone.

Requires a project debug APK and paired instrumentation APK built by tools/build.py --tests.
Only the guest's display/test settings and the companion locale are changed. Their original
values are recorded in memory, restored in finally, and checked on exit.
"""
import argparse
from dataclasses import asdict, dataclass
import hashlib
import json
import re
import subprocess
import threading
import time

from lab import Emulator, PACKAGE, TEST_APK, TEST_PKG, RUNNER, ROOT

CUTOUT = 'com.android.internal.display.cutout.emulation.hole'
CONFIG = {
    'font': ('system','font_scale'),
    'contrast': ('secure','high_text_contrast_enabled'),
    'motion': ('global','animator_duration_scale'),
}


@dataclass(frozen=True)
class Case:
    locale: str = 'zh-CN'
    rotation: int = 0
    night: str = 'no'
    font: str = '1.0'
    density: int = 560
    width: int = 1280
    height: int = 2800
    contrast: str = '0'
    motion: str = '1'
    hole: bool = False


CASES = {
    'base': Case(),
    'hole': Case(hole=True),
    'left': Case('en-US',1,hole=True),
    'right': Case('zh-CN',3,'yes',hole=True),
    'large': Case('en-US',1,'yes','1.8'),
    'rtl': Case('ar-EG',3,'yes',contrast='1',motion='0'),
    'rtlTall': Case('ar-EG',0,'no','1.4',hole=True),
    'narrow': Case('en-US',0,'yes','2.0',width=960,height=2120),
    'short': Case('zh-CN',0,'no','1.3',width=1280,height=1350),
    'zoom': Case('en-US',0,'no','1.0',density=640,contrast='1',motion='0'),
    'compact': Case('zh-CN',0,'yes','2.0',density=480,motion='0'),
}


class Display:
    def __init__(self, guest):
        self.avd = guest
        self.sh = guest.shell
        if self.sh('getprop','ro.build.version.sdk') != '37':
            raise RuntimeError('Expected Android API 37')
        self.old = self.read()
        self.old_scale = self.effective_scale()
        if self.old['night'] not in ('no','yes') or self.old['hole']:
            raise RuntimeError('Use a fresh HarmonyLab guest with manual day/night and no forced cutout')
        if not re.fullmatch(r'[a-zA-Z0-9,_-]*',self.old['locale']):
            raise RuntimeError('Unexpected locale')

    def effective_scale(self):
        report = self.avd.instrument('environment')
        scale = re.search(r'\bscale=([0-9]+(?:[.][0-9]+)?)\b', report)
        if scale is None:
            raise RuntimeError('Cannot read animator scale in HarmonyLab')
        return scale[1]

    def read(self):
        sh = self.sh
        result = {k:sh('settings','get',*v) for k,v in CONFIG.items()}
        for key in ('size','density'):
            response = sh('wm',key)
            match = re.search(r'Override '+key+r': ([0-9x]+)',response)
            result[key] = match[1] if match else 'reset'
        locale = sh('cmd','locale','get-app-locales',PACKAGE,'--user','0')
        result['locale'] = re.search(r'\[([^]]*)\]',locale)[1]
        result['night'] = sh('cmd','uimode','night').split(':')[-1].strip()
        overlays = sh('cmd','overlay','list','android')
        cutouts = re.findall(r'\[x\]\s+(com\.android\.internal\.display\.cutout\.emulation\.\S+)',overlays)
        if any(pkg!=CUTOUT for pkg in cutouts) or CUTOUT not in overlays:
            raise RuntimeError('The hole overlay must be available in the dedicated test guest')
        result['hole'] = CUTOUT in cutouts
        result['rotation'] = self.sh('wm','user-rotation')
        result['orientation'] = sh('settings','get','system','user_rotation')
        return result

    def set(self, target):
        old = self.read()
        for k,v in target.items():
            if k in ('rotation','orientation') or old[k] == v:
                continue
            if k in CONFIG:
                if v=='null':
                    if k == 'motion':
                        # Some WindowManager builds keep the last value after deleting a
                        # settings key. Restore the effective value before removing the override.
                        self.sh('settings','put',*CONFIG[k],self.old_scale)
                        time.sleep(.35)
                    self.sh('settings','delete',*CONFIG[k])
                else:
                    self.sh('settings','put',*CONFIG[k],v)
            elif k in ('size','density'):
                self.sh('wm',k,v)
            elif k=='locale':
                self.sh('cmd','locale','set-app-locales',PACKAGE,'--user','0','--locales',v or '""')
            elif k=='night':
                self.sh('cmd','uimode','night',v)
            elif k=='hole':
                self.sh('cmd','overlay','enable' if v else 'disable',CUTOUT)
        if 'rotation' in target:
            self.sh('wm','user-rotation','lock',target['orientation'])
            if target['rotation']=='free':
                self.sh('wm','user-rotation','free')
        time.sleep(.8)

    def configure(self,c):
        self.set({'size': f'{c.width}x{c.height}', 'density': str(c.density), 'locale': c.locale,
                  'night': c.night, 'font': c.font, 'motion': c.motion,
                  'contrast': c.contrast, 'hole': c.hole})

    def restore(self):
        self.set(self.old)
        now = self.read()
        if self.effective_scale() != self.old_scale:
            raise RuntimeError('HarmonyLab effective animation scale was not restored')
        if self.old != now:
            raise RuntimeError(f'Lab display restoration failed: {self.old} != {now}')


def expected(c):
    def flag(b):
        return 'true' if b else 'false'
    w,h = (c.height,c.width) if c.rotation % 2 else (c.width,c.height)
    return dict(width=str(w),height=str(h),language=c.locale.split('-')[0],
                    rotation=str(c.rotation),dpi=str(c.density),dark=flag(c.night=='yes'),
                    font=f'{float(c.font):.2f}',rtl=flag(c.locale.startswith('ar')),
                    motion=flag(c.motion=='1'),contrast=flag(c.contrast=='1'),
                    ime='true',cutout=flag(c.hole),stages='12')


def run_case(display,c):
    display.configure(c)
    response = display.avd.instrument('matrix',rotation=c.rotation)
    values = dict(re.findall(r'(\w+)=([.\w-]+)',response))
    bad = {k:(v,values.get(k)) for k,v in expected(c).items() if values.get(k)!=v}
    if bad:
        raise ValueError(f'Expected/observed: {bad}, {response}')
    return values


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def run_contrast(device):
    """Change display contrast only after the running test has mounted an ordinary row."""
    if device.name != 'HarmonyLab':
        raise RuntimeError('Expected the dedicated guest')
    command = [*device.adb, 'shell','am','instrument','-w','-r','-e','mode','contrast',TEST_PKG+'/'+RUNNER]
    changes = ['1','0']
    lines = []
    with subprocess.Popen(command,stdout=subprocess.PIPE,encoding='utf-8',errors='replace') as process:
        timeout = threading.Timer(45,process.kill)
        timeout.start()
        try:
            for line in process.stdout:
                lines.append(line)
                if line.startswith('INSTRUMENTATION_STATUS: harmony_contrast='):
                    if not changes or line.strip().split('=')[-1] != changes[0]:
                        raise RuntimeError('Unexpected contrast step')
                    device.shell('settings','put',*CONFIG['contrast'],changes.pop(0))
            process.wait()
        finally:
            timeout.cancel()
            if process.poll() is None:
                process.kill()
    status = ''.join(lines)
    if (process.returncode or changes or 'INSTRUMENTATION_CODE: -1' not in status
            or 'HARMONY_PASS' not in status or 'changes=2 restored=true' not in status):
        raise RuntimeError(status)
    return status[status.index('HARMONY_PASS'):]


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial',required=True)
    p.add_argument('--local-symbols',action='store_true')
    subset = p.add_mutually_exclusive_group()
    subset.add_argument('--case',action='append',choices=CASES)
    subset.add_argument('--transition',choices=('contrast','rotation','split'))
    args = p.parse_args()
    device = Emulator(args.serial,'HarmonyLab')
    apk = device.install(args.local_symbols)
    display = Display(device)
    output = ROOT/'work/reports'
    output.mkdir(exist_ok=True,parents=True)
    result = {'app':digest(apk),'test':digest(TEST_APK),'emulator':device.name,'cases':{}}
    try:
        if not args.case:
            display.configure(CASES['base'])
            result['transitions'] = {}
            for mode in ([args.transition] if args.transition else ('contrast','rotation','split')):
                response = run_contrast(device) if mode=='contrast' else device.instrument(mode)
                result['transitions'][mode] = dict(re.findall(r'(\w+)=([.\w-]+)',response))
                print(mode, response.splitlines()[0], flush=True)
        for key in (() if args.transition else args.case or CASES):
            c = CASES[key]
            case = result['cases'][key] = {'input':asdict(c)}
            try:
                case['observed'] = run_case(display,c)
                if key in ('base','rtl'):
                    response = device.instrument()
                    case['adapterChecks'] = int(re.search(r'checks=(\d+)', response)[1])
                    roll = re.search(r'roll=([\w.-]+)', response)
                    if roll is None or (key == 'base' and roll[1] != 'adapted') or (
                            key == 'rtl' and not roll[1].startswith('native-0.0-')):
                        raise ValueError('Unexpected control animation branch: ' + response)
                    case['roll'] = roll[1]
                print(key,'PASS',case['observed']['stages'],'stages',flush=True)
            except (RuntimeError,ValueError) as ex:
                case['failure'] = str(ex)
                print(key,'FAIL',str(ex)[:900],flush=True)
    finally:
        display.restore()
        result['restored'] = True
        device.confirm()
        result['installedPairVerified'] = True
        name = 'ui-matrix-' + ('local' if args.local_symbols else 'standard')
        if args.case or args.transition:
            name += '-subset'
        (output/(name+'.json')).write_text(json.dumps(result,ensure_ascii=False,indent=2)+'\n',encoding='utf-8')
    failed = [k for k,v in result['cases'].items() if 'observed' not in v or 'failure' in v]
    if failed:
        raise SystemExit('Matrix failed: '+', '.join(failed))
    print(f"Passed {len(result['cases'])} display configurations and "
          f"{len(result.get('transitions',{}))} transitions. Restored HarmonyLab.")


if __name__=='__main__':
    main()
