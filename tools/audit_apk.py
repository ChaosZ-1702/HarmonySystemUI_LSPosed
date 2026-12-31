"""Check the installable APKs, their packaged module metadata and their compiled manifests.

The project SDK and JDK suffice. No device, keystore or network connection is used.
"""
import argparse
import hashlib
import json
import re
import subprocess
import zipfile
from pathlib import Path
from xml.etree import ElementTree as ET

from build import ROOT, OUT, PACKAGE, SAMPLE_PACKAGE, exe, sdk_tools, java_home
from host_dex import Dex

ENTRY = PACKAGE + '.host.ModuleEntry'
PROVIDER = 'io.github.libxposed.service.XposedProvider'
HOST = 'com.android.systemui'
METADATA = {
    'java_init.list': [ENTRY],
    'module.prop': ['minApiVersion=101', 'targetApiVersion=102', 'staticScope=true'],
    'scope.list': [HOST],
}
PRIVATE = {'assets/status.bin', 'assets/toggles.bin'}
DEFAULTS = {'standard': 'HarmonySystemUI-debug.apk',
            'local': 'HarmonySystemUI-local.apk',
            'samples': 'HarmonySystemUI-samples.apk'}


def require(condition, reason):
    if not condition:
        raise ValueError(reason)


def digest(blob):
    return hashlib.sha256(blob).hexdigest()


def output(*args):
    p = subprocess.run([str(x) for x in args], check=True, stdout=subprocess.PIPE, timeout=60)
    return p.stdout.decode('utf-8', 'replace')


def manifest(xmltree):
    """Rebuild the element and attribute subset emitted by SDK 36 aapt2 dump xmltree."""
    stack = []
    document = ET.Element('document')
    for line in xmltree.replace('http://schemas.android.com/apk/res/android:', '').splitlines():
        node = re.match(r'^(\s*)E: ([\w.-]+)', line)
        if node:
            level = len(node[1])
            while stack and stack[-1][0] >= level:
                stack.pop()
            element = ET.SubElement(stack[-1][1] if stack else document, node[2])
            stack.append((level, element))
        elif line.lstrip().startswith('A: '):
            attr = re.match(r'^\s*A: ([\w.]+)(?:\(0x[\da-fA-F]+\))?=("[^"]*"|\S+)', line)
            require(attr and stack, 'Unexpected compiled manifest attribute')
            require(attr[1] not in stack[-1][1].attrib, 'Duplicate attribute')
            stack[-1][1].set(attr[1], attr[2].strip('"'))
    require(len(document) == 1 and document[0].tag == 'manifest', 'No unique manifest')
    return document[0]


def full(name, package):
    if name.startswith('.'):
        return package + name
    if '.' not in name:
        return package + '.' + name
    return name


def check_manifest(root, samples, gradle):
    package = SAMPLE_PACKAGE if samples else PACKAGE
    require(root.get('package') == package, 'Package ID')
    require(root.get('versionCode') == '1' and root.get('versionName') == '0.1.0', 'App version')
    require(root.get('sharedUserId') is None, 'No shared user allowed')
    require(len(root.findall('uses-sdk')) == len(root.findall('application')) == 1, 'SDK or application')
    sdk = root.find('uses-sdk')
    require(sdk.get('minSdkVersion') == '33' and sdk.get('targetSdkVersion') == '37', 'SDK levels')
    require(all(e.tag in ('uses-sdk','application','uses-permission','queries') for e in root),
            'Unexpected declaration in the APK')
    permissions = [e.get('name') for e in root.findall('uses-permission')]
    require(permissions == (['android.permission.POST_NOTIFICATIONS'] if samples else []), 'Permissions')
    queries = [e.get('name') for e in root.findall('queries/*')]
    require(queries == ([] if samples else [HOST]), 'Package visibility')
    app = root.find('application')
    require(app.get('allowBackup') == 'false' and app.get('dataExtractionRules'), 'Backup restrictions')
    require(app.get('testOnly', 'false') == 'false', 'Instrumentation leaked into the application')
    require(app.get('debuggable','false') == ('true' if gradle else 'false'), 'Debug flag')
    if not samples:
        require(full(app.get('name',''), package) == package+'.ModuleApp', 'Application class')
    expected = ({'SamplesActivity': ('activity','true'), 'Receipt': ('receiver','false')}
                if samples else {'SettingsActivity': ('activity','true'), 'OrderActivity': ('activity','false'),
                                 'PreviewActivity': ('activity','false')})
    expected = {package+'.'+k: v for k,v in expected.items()}
    if not samples:
        expected[PROVIDER] = ('provider','true')
    components = {}
    for e in app:
        name = full(e.get('name',''), package)
        require(name not in components and 'process' not in e.attrib, 'Duplicate or unexpected process')
        components[name] = (e.tag, e.get('exported'))
        if e.tag == 'provider':
            require(e.get('authorities') == package+'.XposedService', 'Provider authority')
        categories = [k.get('name') for k in e.findall('intent-filter/category')]
        if e.tag == 'activity' and e.get('exported') == 'true':
            required = ['android.intent.category.LAUNCHER']
            if not samples:
                required.append('de.robv.android.xposed.category.MODULE_SETTINGS')
            require(sorted(categories) == required, 'Launcher or Xposed manager entry')
            require([v.get('name') for v in e.findall('intent-filter/action')]
                    == ['android.intent.action.MAIN'] * len(required), 'Unexpected public intent')
        else:
            require(e.find('intent-filter') is None, 'Unexpected intent filter')
    require(components == expected, 'Unexpected or missing component')
    return dict(package=package, version=root.get('versionName'), minSdk=33, targetSdk=37,
                permissions=permissions, queries=queries, exported=sorted(k for k,v in components.items()
                if v[1] == 'true'), debuggable=gradle, backup=False)


def desc(name):
    return 'L'+name.replace('.', '/')+';'


def check_dex(z, names, samples, gradle, exported):
    found = set()
    methods = set()
    generated = 0
    prefix = desc(SAMPLE_PACKAGE if samples else PACKAGE)[:-1]+'/'
    entry = desc(ENTRY)
    dexes = {}
    for path in sorted(n for n in names if re.fullmatch(r'classes(?:[2-9]|[1-9]\d+)?\.dex',n)):
        data = z.read(path)
        dexes[path] = digest(data)
        d = Dex(data)
        for _, owner, parent, flags, content in d.definitions():
            require(owner not in found and not owner.startswith(('Lio/github/libxposed/api/',
                    'Lcom/android/systemui/','Lcom/hihonor/')), 'Unexpected DEX definition '+owner)
            found.add(owner)
            # AGP debug builds may contain D8's synthetic platform API stubs.
            tool = owner.startswith('Lcom/android/tools/r8/') or (gradle and
                    owner.startswith(('Landroid/','Ldalvik/','Ljava/lang/invoke/')))
            if tool and flags & 0x1000:
                generated += 1
            else:
                require(owner.startswith(prefix) or (not samples and owner.startswith('Lio/github/libxposed/service/')),
                        'Unexpected packaged class '+owner)
            require('LabRunner;' not in owner and 'SamplesRunner;' not in owner
                    and '/LocalSettingsHarness' not in owner, 'Test fixture in APK')
            if owner == entry:
                require(parent == 'Lio/github/libxposed/api/XposedModule;' and flags & 1,
                        'Modern module base class')
                for kind, sig, access, offset in d.members(content):
                    if kind=='method' and offset and access & 1:
                        methods.add(sig.split('->',1)[1].split('(',1)[0])
    require(dexes and all(desc(k) in found for k in exported), 'Missing entry class')
    if not samples:
        require({'<init>','onModuleLoaded','onPackageReady'} <= methods, 'Missing module callbacks')
    return dict(dex=dexes,classes=len(found),toolGenerated=generated)


def check_archive(z, kind, gradle, exported):
    samples = kind == 'samples'
    names = set(z.namelist())
    require(len(names)==len(z.infolist()) and z.testzip() is None, 'Duplicate or corrupt archive member')
    basic = {'AndroidManifest.xml','resources.arsc'}
    require(basic <= names, 'Missing resource table or manifest')
    meta = {n for n in names if n.startswith('META-INF/xposed/')}
    require(meta == (set() if samples else {'META-INF/xposed/'+k for k in METADATA}), 'Xposed descriptors')
    for filename in meta:
        require(z.read(filename).decode().splitlines() == METADATA[filename.split('/')[-1]], filename)
    assets = {n for n in names if n.startswith('assets/')}
    require(assets == (PRIVATE if kind == 'local' else set()), 'Unexpected symbol or asset payload')
    checksums = {}
    for n in sorted(assets):
        payload = z.read(n)
        require(0 < len(payload) <= 2*1024*1024, 'Symbol budget')
        original = ROOT/'work/generated'/n
        if original.is_file():
            require(original.read_bytes() == payload, 'Packaged symbol differs from generated input')
        checksums[n] = digest(payload)
    for n in sorted(names-basic-meta-assets):
        require('..' not in n and re.fullmatch(r'(?:classes(?:[2-9]|[1-9]\d+)?\.dex|res/[^\\]+\.xml|'
                r'META-INF/(?:MANIFEST\.MF|[\w-]+\.(?:SF|RSA|EC)|com/android/build/gradle/app-metadata\.properties))',n),
                'Unexpected resource or executable '+n)
    return dict(**check_dex(z,names,samples,gradle,exported),assets=checksums,
                scope=[] if samples else [HOST], moduleApi=None if samples else [101,102])


def audit(path, kind, gradle=False):
    _, bt, _ = sdk_tools()
    certs = output(exe(java_home(),'java'), '-jar', bt/'lib/apksigner.jar',
                   'verify','--verbose','--print-certs',path)
    signer = re.findall(r'certificate SHA-256 digest: ([a-f0-9]{64})',certs)
    require(len(signer) == 1 and 'Number of signers: 1' in certs, 'Expected one valid signer')
    output(exe(bt,'zipalign'),'-c','-P','16','4',path)
    tree = manifest(output(exe(bt,'aapt2'),'dump','xmltree',path,'--file','AndroidManifest.xml'))
    details = check_manifest(tree,kind == 'samples',gradle)
    with zipfile.ZipFile(path) as z:
        archive = check_archive(z,kind,gradle,details['exported'])
    return dict(file=path.name, sha256=digest(path.read_bytes()), bytes=path.stat().st_size,
                signerSha256=signer[0], aligned=True, **details, **archive)


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--kind',choices=DEFAULTS)
    parser.add_argument('--apk',type=Path,help='One custom path (requires --kind)')
    parser.add_argument('--gradle-debug',action='store_true',help='Expect an AGP debug APK')
    args=parser.parse_args()
    if (args.apk or args.gradle_debug) and not args.kind:
        parser.error('Specify --kind for a single Gradle or custom APK')
    result={}
    for key in [args.kind] if args.kind else DEFAULTS:
        module = 'samples' if key=='samples' else 'app'
        default = (ROOT/module/'build/outputs/apk/debug'/(module+'-debug.apk')
                   if args.gradle_debug else OUT/DEFAULTS[key])
        info = result[key] = audit(args.apk or default,key,args.gradle_debug)
        print(key, info['file'], 'PASS', info['classes'], 'classes', info['sha256'])
    if not args.kind:
        require(len({v['signerSha256'] for v in result.values()}) == 1, 'Inconsistent signing keys')
        require(result['standard']['dex']==result['local']['dex'], 'Different executable in local symbol build')
    suffix = '-gradle' if args.gradle_debug else ''
    dest=ROOT/'work/reports'/('audit'+('-'+args.kind if args.kind else '')+suffix+'.json')
    dest.parent.mkdir(exist_ok=True,parents=True)
    dest.write_text(json.dumps(result,indent=2)+'\n',encoding='utf-8',newline='\n')


if __name__=='__main__':
    main()
