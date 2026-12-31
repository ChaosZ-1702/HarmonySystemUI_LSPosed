"""System UI adapter tests in a disposable Android emulator. Never targets a phone."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from build import (PACKAGE, SAMPLE_PACKAGE, SAMPLE_APK, ROOT, OUT, exe, sdk_tools, java_home,
                   run, compile_java, add_file, sign)

TEST_PKG = PACKAGE + '.test'
RUNNER = PACKAGE + '.host.LabRunner'
TEST_APK = OUT / 'HarmonySystemUI-instrumentation.apk'
SAMPLE_TEST = OUT / 'HarmonySystemUI-samples-instrumentation.apk'
SAMPLE_RUNNER = SAMPLE_PACKAGE + '.SamplesRunner'


def assemble_tests(staging, bt, platform, impl, deps, samples=False):
    package, runner = (SAMPLE_PACKAGE,SAMPLE_RUNNER) if samples else (PACKAGE,RUNNER)
    xml = staging / 'test-manifest.xml'
    xml.write_text(f"""<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="{package}.test">
    <application android:testOnly="true" android:debuggable="true" />
    <instrumentation android:targetPackage="{package}" android:name="{runner}" />
</manifest>""", encoding='utf-8')
    pkg = staging / 'lab-unsigned.apk'
    run(exe(bt, 'aapt2'), 'link', '-I', platform, '--manifest', xml,
        '--min-sdk-version', '33', '--target-sdk-version', '37', '-o', pkg)
    out = staging / 'lab-classes'
    sources = list((ROOT / ('samples' if samples else 'app') / 'src/androidTest/java').rglob('*.java'))
    compile_java(staging, sources, [platform, impl, *deps.values()], out)
    jar = staging / 'lab.jar'
    with zipfile.ZipFile(jar, 'w') as z:
        for f in sorted(out.rglob('*.class')):
            add_file(z, f, f.relative_to(out).as_posix())
    dex = staging / 'lab-dex'
    dex.mkdir()
    run(exe(java_home(), 'java'), '-cp', bt / 'lib/d8.jar', 'com.android.tools.r8.D8',
        '--min-api', '33', '--lib', platform, '--classpath', impl, '--output', dex, jar,
        *([deps['api']] if 'api' in deps else []))
    with zipfile.ZipFile(pkg, 'a', compression=zipfile.ZIP_DEFLATED) as z:
        for f in sorted(dex.glob('*.dex')):
            add_file(z, f, f.name)
    aligned = staging / 'lab-aligned.apk'
    run(exe(bt, 'zipalign'), '4', pkg, aligned)
    sign(aligned, SAMPLE_TEST if samples else TEST_APK, bt)


class Emulator:
    """Strictly address one emulator and only install this project's pair of debug builds."""

    def __init__(self, serial, name=None):
        if not re.fullmatch('emulator-[0-9]+', serial):
            raise SystemExit('Only an explicit emulator is supported')
        sdk, _, _ = sdk_tools()
        self.adb = [exe(sdk / 'platform-tools', 'adb'), '-s', serial]
        self.name = self.shell('getprop','ro.boot.qemu.avd_name')
        if self.shell('getprop','ro.kernel.qemu') != '1' or not self.name:
            raise SystemExit('Expected QEMU guest')
        if name and self.name != name:
            raise SystemExit(f'Expected dedicated AVD {name}, got {self.name}')
        print('Emulator:', self.name,flush=True)

    def output(self,*args,timeout=120):
        return subprocess.check_output([*self.adb, *map(str,args)], timeout=timeout).decode('utf-8','replace').strip()

    def shell(self,*args):
        return self.output('shell',*args)

    def install(self,local=False):
        apk = OUT / ('HarmonySystemUI-local.apk' if local else 'HarmonySystemUI-debug.apk')
        if not all(f.is_file() for f in (apk,TEST_APK)):
            raise SystemExit('Build both APKs with tools/build.py --tests first')
        for pkg in (apk, TEST_APK):
            result = self.output('install','-r','-t',pkg)
            if 'Success' not in result:
                raise RuntimeError(result)
            print(result,flush=True)
        return apk

    def samples(self):
        """Only the separate demo sender gets POST_NOTIFICATIONS in the disposable guest."""
        if self.name != 'HarmonyLab' or not all(a.is_file() for a in (SAMPLE_APK,SAMPLE_TEST)):
            raise SystemExit('Use the HarmonyLab AVD and build --samples --tests first')
        for apk in (SAMPLE_APK,SAMPLE_TEST):
            result=self.output('install','-r','-t',apk)
            if 'Success' not in result:
                raise RuntimeError(result)
        permission='android.permission.POST_NOTIFICATIONS'
        was_granted=permission+': granted=true' in self.shell('dumpsys','package',SAMPLE_PACKAGE)
        results = {}
        try:
            self.shell('pm','revoke',SAMPLE_PACKAGE,permission)
            for mode in ('denied','allowed'):
                if mode=='allowed':
                    self.shell('pm','grant',SAMPLE_PACKAGE,permission)
                result=self.output('shell','am','instrument','-w','-r','-e','mode',mode,
                                   SAMPLE_PACKAGE+'.test/'+SAMPLE_RUNNER)
                if ('INSTRUMENTATION_CODE: -1' not in result or 'SAMPLES_PASS '+mode not in result
                        or 'remaining=0' not in result):
                    raise RuntimeError(result)
                results[mode] = result.replace('\r','')
                print(result,flush=True)
        finally:
            self.shell('pm','grant' if was_granted else 'revoke',SAMPLE_PACKAGE,permission)
            actual=permission+': granted=true' in self.shell('dumpsys','package',SAMPLE_PACKAGE)
            if was_granted!=actual:
                raise RuntimeError('Sample permission state not restored in HarmonyLab')
        return dict(permission_restored=True, **results)

    def instrument(self,mode='standard',timeout=120,rotation=None):
        args = [] if rotation is None else ['-e','rotation',str(rotation)]
        result = self.output('shell','am','instrument','-w','-r','-e','mode',mode,*args,TEST_PKG+'/'+RUNNER,
                             timeout=timeout)
        if 'INSTRUMENTATION_CODE: -1' not in result or 'HARMONY_PASS' not in result:
            raise RuntimeError(result)
        return result


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--serial', required=True, help='Dedicated emulator-NNNN serial only')
    targets=p.add_mutually_exclusive_group()
    targets.add_argument('--local-symbols', action='store_true')
    targets.add_argument('--samples', action='store_true')
    p.add_argument('--mode',choices=('standard','matrix','rotation','split','clock','templates'),default='standard')
    a = p.parse_args()
    if a.samples and a.mode!='standard':
        p.error('The sample runner tests both permission states. Omit --mode.')
    avd = Emulator(a.serial)
    if a.samples:
        result = avd.samples()
        artifacts = (SAMPLE_APK,SAMPLE_TEST)
        name = 'samples'
    else:
        apk = avd.install(a.local_symbols)
        artifacts = (apk,TEST_APK)
        result = avd.instrument(a.mode, timeout=1050 if a.mode=='clock' else 120).replace('\r','')
        print(result)
        name = a.mode+('-local' if a.local_symbols else '-standard')
    report = ROOT/'work/reports'/('lab-'+name+'.json')
    report.parent.mkdir(parents=True,exist_ok=True)
    data = dict(avd=avd.name, sdk=avd.shell('getprop','ro.build.version.sdk'), mode='samples' if a.samples else a.mode,
                sha256={f.name:hashlib.sha256(f.read_bytes()).hexdigest() for f in artifacts},
                result=result)
    report.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8',newline='\n')


if __name__ == '__main__':
    main()
