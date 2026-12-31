"""System UI adapter tests in a disposable Android emulator. Never targets a phone."""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from build import (PACKAGE, SAMPLE_PACKAGE, SAMPLE_APK, ROOT, OUT, exe, sdk_tools, java_home,
                   run, sdk_run, compile_java, add_file, sign)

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
    sdk_run(exe(bt, 'aapt2'), 'link', '-I', platform, '--manifest', xml,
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
    sdk_run(exe(bt, 'zipalign'), '4', pkg, aligned)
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
        result = sdk_run(*self.adb, *args, timeout=timeout, stdout=subprocess.PIPE)
        return result.stdout.decode('utf-8','replace').strip()

    def shell(self,*args):
        return self.output('shell',*args)

    def install_pair(self, package, app, runner):
        if self.name != 'HarmonyLab' or self.shell('getprop','ro.build.version.sdk') != '37':
            raise SystemExit('Use a disposable HarmonyLab API 37 AVD')
        if not all(path.is_file() for path in (app, runner)):
            raise SystemExit('Build the matching pair with tools/build.py --tests first')
        self.pair = {package: app, package + '.test': runner}
        self.hashes = self.files()
        for path in self.pair.values():
            result = self.output('install','-r','-t',path)
            if 'Success' not in result:
                raise RuntimeError(result)
        self.confirm()

    def files(self):
        return {f.name: hashlib.sha256(f.read_bytes()).hexdigest() for f in self.pair.values()}

    def confirm(self):
        """Tie evidence to the installed app and runner. Do not store shell output or install paths."""
        if self.files() != self.hashes:
            raise RuntimeError('Local artifacts changed during the run')
        for package, path in self.pair.items():
            location = self.shell('pm', 'path', package)
            match = re.fullmatch(r'package:(/data/app/[A-Za-z0-9_~+=./-]+/base[.]apk)', location)
            if not match or '..' in match[1].split('/'):
                raise RuntimeError('Expected a single installed base APK')
            result = self.shell('sha256sum', match[1]).split()
            if result != [self.hashes[path.name], match[1]]:
                raise RuntimeError('Installed APK differs from the build')
        return self.hashes

    def install(self,local=False):
        apk = OUT / ('HarmonySystemUI-local.apk' if local else 'HarmonySystemUI-debug.apk')
        self.install_pair(PACKAGE, apk, TEST_APK)
        return apk

    def samples(self):
        """Only the separate demo sender gets POST_NOTIFICATIONS in the disposable guest."""
        self.install_pair(SAMPLE_PACKAGE, SAMPLE_APK, SAMPLE_TEST)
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
    avd = Emulator(a.serial,'HarmonyLab')
    if a.samples:
        result = avd.samples()
        name = 'samples'
    else:
        avd.install(a.local_symbols)
        result = avd.instrument(a.mode, timeout=1050 if a.mode=='clock' else 120).replace('\r','')
        print(result)
        name = a.mode+('-local' if a.local_symbols else '-standard')
    report = ROOT/'work/reports'/('lab-'+name+'.json')
    report.parent.mkdir(parents=True,exist_ok=True)
    data = dict(avd=avd.name, sdk=avd.shell('getprop','ro.build.version.sdk'), mode='samples' if a.samples else a.mode,
                sha256=avd.confirm(), installedPairVerified=True,
                result=result)
    report.write_text(json.dumps(data,indent=2)+'\n',encoding='utf-8',newline='\n')


if __name__ == '__main__':
    main()
