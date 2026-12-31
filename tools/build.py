"""Build a debug APK with only Python, JDK 17 and the Android SDK.

No Gradle service, device or proprietary firmware is needed. Dependencies from Maven
Central are pinned by SHA-256 and cached under work/. The module API is compile-only.
"""
import argparse
import hashlib
import os
import re
import shutil
import subprocess
import sys
import uuid
import zipfile
from pathlib import Path
from urllib.request import urlopen

ROOT = Path(__file__).resolve().parents[1]
APP = ROOT / 'app/src/main'
WORK = ROOT / 'work'
CACHE = WORK / 'libraries'
OUT = ROOT / 'app/build/outputs/apk/direct'
VERSION = '102.0.0'
DEPS = {
    'api': '423484a6e1807e7a423c4b88fcd8176d104318259d91791877fed88fe91479d0',
    'service': 'a665e4af4638924047f5d5cb610553e15bc2c0ea2ce64a27afb6dee257ff014c',
    'interface': '4e0b76d6050be1d3dc0d35525180ad7d9b60a47fd8d8fe1d18c2bdc840be9ddb',
}
PACKAGE = 'io.github.chaosz.harmonysystemui'
SAMPLE_APP = ROOT / 'samples/src/main'
SAMPLE_PACKAGE = PACKAGE + '.samples'
SAMPLE_APK = OUT / 'HarmonySystemUI-samples.apk'


def exe(directory, name):
    local = directory / (name + ('.exe' if os.name == 'nt' else ''))
    if local.is_file():
        return local
    path = shutil.which(name)
    if not path:
        raise SystemExit(f'Cannot find {local}. Verify JAVA_HOME and ANDROID_HOME.')
    return Path(path)


def run(*args, **kwargs):
    return subprocess.run([str(s) for s in args], check=True, **kwargs)


def sdk_run(program, *args, **kwargs):
    """Pass checkout paths relative to the fixed repository root.

    Some Windows Android tools open files through the local code page and reject a
    non-ASCII absolute checkout path. Tools run from ROOT even when Ark changed cwd.
    Preserve paths on other drives and use the Unicode subprocess API for the binary.
    """
    def argument(value):
        if not isinstance(value, Path):
            return value
        path = value.absolute()
        if path.is_relative_to(ROOT):
            return path.relative_to(ROOT)
        return path
    return run(program, *(argument(a) for a in args), cwd=ROOT, **kwargs)


def cached_jar(name, offline):
    CACHE.mkdir(exist_ok=True, parents=True)
    jar = CACHE / f'{name}-{VERSION}.jar'
    aar = jar.with_suffix('.aar')
    if not aar.is_file():
        if offline:
            raise SystemExit(f'Missing {aar}, rerun without --offline.')
        url = f'https://repo.maven.apache.org/maven2/io/github/libxposed/{name}/{VERSION}/{aar.name}'
        with urlopen(url, timeout=60) as f:
            data = f.read()
        if hashlib.sha256(data).hexdigest() != DEPS[name]:
            raise SystemExit(f'Checksum mismatch from {url}')
        aar.write_bytes(data)
    if hashlib.sha256(aar.read_bytes()).hexdigest() != DEPS[name]:
        raise SystemExit(f'Unexpected data in {aar}')
    with zipfile.ZipFile(aar) as z:
        jar.write_bytes(z.read('classes.jar'))
    return jar


def java_home():
    return Path(os.environ.get('JAVA_HOME', WORK / 'toolchain/jdk')) / 'bin'


def sdk_tools():
    sdk = Path(os.environ.get('ANDROID_HOME') or os.environ.get('ANDROID_SDK_ROOT') or WORK / 'sdk')
    bt = sdk / 'build-tools/36.0.0'
    platform = sdk / 'platforms/android-37.0/android.jar'
    if not platform.is_file():
        platform = sdk / 'platforms/android-37/android.jar'
    if not platform.is_file() or not bt.is_dir():
        raise SystemExit('Install platforms;android-37.0 and build-tools;36.0.0 in ANDROID_HOME.')
    return sdk, bt, platform


def compile_java(folder, sources, cp, output):
    output.mkdir(parents=True, exist_ok=True)
    files = folder / 'sources.txt'
    files.write_text(''.join(f'"{p.as_posix()}"\n' for p in sorted(sources)), encoding='utf-8')
    run(exe(java_home(), 'javac'), '-J-Dfile.encoding=UTF-8', '-encoding', 'UTF-8',
        '--release', '17', '-proc:none', '-d', output, '-classpath',
        os.pathsep.join(map(str, cp)), '@' + str(files))


def add_file(archive, source, name):
    """Avoid filesystem timestamp/order changes in APKs and the intermediate jar."""
    entry = zipfile.ZipInfo(name, (1980, 1, 1, 0, 0, 0))
    entry.create_system = 3
    entry.external_attr = 0o100644 << 16
    archive.writestr(entry, source.read_bytes(), compress_type=archive.compression)


def sign(archive, apk, sdk_tools):
    # Local, non-production debug key. Never include this file in a handoff.
    store = WORK / 'keys/debug.jks'
    store.parent.mkdir(parents=True, exist_ok=True)
    if not store.exists():
        run(exe(java_home(), 'keytool'), '-genkeypair', '-noprompt', '-alias', 'androiddebugkey',
            '-keystore', store, '-storepass', 'android', '-keypass', 'android', '-keyalg', 'RSA',
            '-keysize', '2048', '-validity', '10000', '-dname', 'CN=Android Debug,O=Android,C=US')
    signer = [exe(java_home(), 'java'), '-jar', sdk_tools / 'lib/apksigner.jar']
    ready = archive.with_name(apk.name)
    run(*signer, 'sign', '--ks', store, '--ks-key-alias', 'androiddebugkey',
        '--ks-pass', 'pass:android', '--v4-signing-enabled', 'false', '--out', ready, archive)
    run(*signer, 'verify', ready)
    sdk_run(exe(sdk_tools, 'zipalign'), '-c', '-P', '16', '4', ready)
    ready.replace(apk)


def assemble(staging, args):
    _, bt, platform = sdk_tools()
    app, package = (SAMPLE_APP, SAMPLE_PACKAGE) if args.samples else (APP, PACKAGE)
    deps = {} if args.samples else {n: cached_jar(n, args.offline) for n in DEPS}
    aapt = exe(bt, 'aapt2')
    flat = staging / 'compiled.zip'
    sdk_run(aapt, 'compile', '--dir', app / 'res', '-o', flat)
    manifest = (app / 'AndroidManifest.xml').read_text(encoding='utf-8')
    manifest = manifest.replace('$' + '{applicationId}', package)
    manifest = manifest.replace('<manifest ', f'<manifest package="{package}" ', 1)
    if 'service' in deps:
        # Standalone AAPT2 has no manifest merger. Include the service AAR's provider.
        with zipfile.ZipFile(deps['service'].with_suffix('.aar')) as z:
            service = z.read('AndroidManifest.xml').decode('utf-8')
        provider = re.search(r'<provider\b[^>]*/>', service, re.S).group()
        provider = re.sub(r'\s+tools:ignore="[^"]+"', '', provider).replace('$' + '{applicationId}', package)
        manifest = manifest.replace('</application>', provider + '\n    </application>')
    xml = staging / 'AndroidManifest.xml'
    xml.write_text(manifest, encoding='utf-8')
    gen = staging / 'gen'
    gen.mkdir()
    archive = staging / 'linked.apk'
    link = [aapt, 'link', '-I', platform, '--manifest', xml, '--java', gen, '--auto-add-overlay',
            '--min-sdk-version', '33', '--target-sdk-version', '37', '-o', archive]
    if (app / 'assets').is_dir():
        link.extend(['-A', app / 'assets'])
    if args.local_symbols:
        assets = WORK / 'generated/assets'
        if not all((assets / f).is_file() for f in ('status.bin','toggles.bin')):
            raise SystemExit('Run tools/symbols.py and tools/toggle_symbols.py before --local-symbols.')
        private = staging / 'assets'
        private.mkdir()
        for name in ('status.bin','toggles.bin'):
            shutil.copyfile(assets / name, private / name)
        link.extend(['-A', private])
    sdk_run(*link, flat)
    classes = staging / 'classes'
    sources = list((app / 'java').rglob('*.java')) + list(gen.rglob('*.java'))
    compile_java(staging, sources, [platform, *deps.values()], classes)
    impl = staging / 'app.jar'
    with zipfile.ZipFile(impl, 'w') as z:
        for f in sorted(classes.rglob('*.class')):
            add_file(z, f, f.relative_to(classes).as_posix())
    dex = staging / 'dex'
    dex.mkdir()
    libs = ['--classpath', deps['api']] if 'api' in deps else []
    impl_libs = [jar for name,jar in deps.items() if name!='api']
    run(exe(java_home(), 'java'), '-Xmx1536m', '-cp', bt / 'lib/d8.jar', 'com.android.tools.r8.D8',
        '--min-api', '33', '--lib', platform, *libs, '--output', dex, impl, *impl_libs)
    resources = app / 'resources'
    with zipfile.ZipFile(archive, 'a', compression=zipfile.ZIP_DEFLATED) as z:
        for f in sorted(dex.glob('*.dex')):
            add_file(z, f, f.name)
        for f in sorted(resources.rglob('*')):
            if f.is_file():
                add_file(z, f, f.relative_to(resources).as_posix())
    aligned = staging / 'aligned.apk'
    sdk_run(exe(bt, 'zipalign'), '-P', '16', '4', archive, aligned)
    OUT.mkdir(parents=True, exist_ok=True)
    apk = OUT / ('HarmonySystemUI-local.apk' if args.local_symbols else 'HarmonySystemUI-debug.apk')
    if args.samples:
        apk = SAMPLE_APK
    sign(aligned, apk, bt)
    digest = hashlib.sha256(apk.read_bytes()).hexdigest()
    apk.with_suffix('.apk.sha256').write_text(f'{digest}  {apk.name}\n', encoding='ascii')
    print(f'APK {apk}\nSHA-256 {digest}')
    if args.tests:
        from lab import assemble_tests
        assemble_tests(staging, bt, platform, impl, deps, args.samples)


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--offline', action='store_true', help='Use only the verified local cache')
    parser.add_argument('--tests', action='store_true', help='Also build isolated instrumentation APK')
    targets = parser.add_mutually_exclusive_group()
    targets.add_argument('--local-symbols', action='store_true', help='Include private local glyphs')
    targets.add_argument('--samples', action='store_true', help='Build only the optional notification sample sender')
    args = parser.parse_args()
    staging = WORK / 'build' / uuid.uuid4().hex
    staging.mkdir(parents=True)
    try:
        assemble(staging, args)
    finally:
        if staging.resolve().parent == (ROOT / 'work/build').resolve() and not staging.is_symlink():
            shutil.rmtree(staging)
