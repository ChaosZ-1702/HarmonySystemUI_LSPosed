from packages import *
import yaml
isa=yaml.safe_load((ROOT/'tools/isa.yaml').read_text(encoding='utf-8'))
prefix={p['name']:p['opcode_idx'] for p in isa['prefixes']}
ops={}
for g in isa['groups']:
    for ins in g['instructions']:
        for op,fmt in zip(ins['opcode_idx'],ins['format']):
            sig=ins['sig'].replace(',','').split()
            ops[prefix.get(ins.get('prefix')),op]=(sig[0],list(zip(sig[1:],map(int,re.findall(r'_(\d+)',fmt)))))
def u(i):return struct.unpack_from('<I',b,i)[0]
def leb(i):
    v=0;k=0
    while b[i]>=128:v|=(b[i]&127)<<k;k+=7;i+=1
    return v|(b[i]<<k),i+1
def string(i):
    _,i=leb(i)
    return b[i:b.index(0,i)].decode('utf8','replace').replace('\n','\\n')[:220]
def literal(o):
    i=o+4;vals=[]
    for _ in range(min(96,u(o)//2)):
        tag=b[i];i+=1
        if tag in (0,1,10,255):x=b[i];i+=1
        elif tag==9:x=int.from_bytes(b[i:i+2],'little');i+=2
        elif tag==4:x=struct.unpack_from('<d',b,i)[0];i+=8
        elif tag in (2,5,6,7,8,11,22,23,24,25,26,27,28,29):
            x=u(i);i+=4
            if tag==5:x=string(x)
            elif tag!=2:x='@'+hex(x)
        else:vals.append('?tag'+str(tag));break
        vals.append(str(x))
    return '['+','.join(vals)+']'
def dis(code,method,*,targets=False):
    idx=next(t[5] for t in regions if t[0]<=method<t[1])
    _,i=leb(code);_,i=leb(i);size,i=leb(i);_,i=leb(i);end=i+size
    while i<end:
        at=i;pre=None
        if b[i] in prefix.values():pre=b[i];i+=1
        name,args=ops[pre,b[i]];i+=1;bit=0;vals=[]
        for arg,n in args:
            x=int.from_bytes(b[i:i+(n+7)//8],'little')>>bit&((1<<n)-1)
            bit+=n;i+=bit//8;bit%=8
            if arg=='string_id':x=string(u(idx+4*x))
            elif arg=='literalarray_id':x=literal(u(idx+4*x))
            elif arg=='method_id':
                offset=u(idx+4*x)
                x=string(u(offset+4))+(f'@{offset:#x}' if targets else '')
            elif n==64:x=struct.unpack_from('<d',b,i-8)[0]
            elif arg.startswith('v'):x='v'+str(x)
            elif ':i' in arg:
                if x&(1<<(n-1)):x-=1<<n
                if targets and name.startswith('j'):x=f'{x:+} -> {at+x:08x}'
            vals.append(str(x))
        yield f'{at:08x} {name} '+ ' '.join(vals)
    assert i==end
def methods(o):
    i=b.index(0,leb(o)[1])+5
    _,i=leb(i);nf,i=leb(i);nm,i=leb(i)
    while b[i]:
        assert b[i] in [2,3,4,5,6,7],(hex(i),b[i])
        i+=2 if b[i]==2 else 5
    i+=1
    for _ in range(nf):
        _,i=leb(i+8)
        while b[i]:
            if b[i]==1:_,i=leb(i+1)
            else:i+=5
        i+=1
    for _ in range(nm):
        m=i;_,i=leb(i+8);code=None
        while b[i]:
            if b[i]==1:code=u(i+1)
            i+=2 if b[i] in (2,3) else 5
        i+=1
        if code:yield m,code
if __name__=='__main__':
    status={int(x['id'],16) for x in csv.DictReader(open('reports/resources.tsv'),delimiter='\t') if x['type']=='23' and x['name'].startswith('statusbar_')}
    rx=re.compile(r'@ohos/(?:controlcenter|notification|signal|battery|wifi|bluetooth|statusbar|network|alarm|location|earphone|headset|cast|flight|volume|vpn|hotspot|nfc|airplane|ringer|silent|vibration|nearlink|sound|donotdisturb|privacy)\w*component/|DropDownPanelManager|ControlCenter|QuickToggle|NotificationConfig|StatusBarIcon|StatusBarSymbol|metaballs|ThemeResource|ThemeService|ThemeEngine|StatusBarExtension|ChargingAnimation|BannerVibrat|HapticPlayer',re.I)
    log=table('ark-records','package offset record')
    for p in sorted((ORIGINAL/'system/app').rglob('*.*')):
        if p.suffix not in ('.hap','.hsp'):continue
        z=zipfile.ZipFile(p)
        if 'ets/modules.abc' not in z.namelist():continue
        b=z.read('ets/modules.abc')
        if b[:5]!=b'PANDA':continue
        regions=[struct.unpack_from('<10I',b,u(56)+40*k) for k in range(u(52))]
        targets=set()
        for hit in re.finditer(rb'[ -~]{0,115}(?:Lock\.ogg|Unlock\.ogg|\.hwt|bannerVibrator\.json|normalCustomVibration\.json|system_default_alarm_tone|preset_ringtone|Morning_Light\.ogg|ring\.mp3|libfluidrender\.so|libmultilayer_render\.so|libaestheticengine\.so|libaigceffect\.so)\x00',b):
            start=hit.start()
            for pos in range(start-4,start+2):
                if string(pos).endswith(('Lock.ogg','Unlock.ogg','.hwt','Vibration.json','Vibrator.json','default_alarm_tone','preset_ringtone','Morning_Light.ogg','ring.mp3','.so')):
                    targets.add(pos)
        objects={x.start() for x in re.finditer(rb'\x14\0\0\0\x05....\x02....\x05....\x02\x40\x9c\0\0',b,re.S) if u(x.start()+10) in status}
        needles={}
        for lo,hi,_,_,n,idx,*_ in regions:
            ids=[re.escape(struct.pack('<H',j)) for j in range(min(n,65536)) if u(idx+4*j) in objects]
            patterns=[b'\x3e'+re.escape(struct.pack('<H',j)) for j in range(min(n,65536)) if u(idx+4*j) in targets]
            if ids:patterns.append(rb'(?:\x07.|\x82..)(?:'+b'|'.join(ids)+b')')
            needles[lo]=re.compile(b'|'.join(patterns) or b'(?!)',re.S)
        def extra(o):
            if not targets and not objects:return False
            for m,c in methods(o):
                _,i=leb(c);_,i=leb(i);size,i=leb(i);_,i=leb(i)
                if needles[next(t[0] for t in regions if t[0]<=m<t[1])].search(b,i,i+size):return True
            return False
        with open('decompiled/'+p.name+'.asm','w') as out:
            for k in range(u(28)):
                o=u(u(32)+4*k);rec=string(o)
                log.writerow([p.name,hex(o),rec])
                if not (rx.search(rec) or re.search('Vibrator|[Hh]wCast|focusmodecomponent|ClockAlarm|AlarmDefault|RingtoneUtil',rec) or 'MetaBalls' in p.name or extra(o)):continue
                print('##',rec,file=out)
                for m,c in methods(o):
                    print('###',string(u(m+4)),hex(m),file=out)
                    try:
                        for line in dis(c,m):print(line,file=out)
                    except Exception as e:print('!ERROR',hex(c),repr(e),file=out)
        if Path(out.name).stat().st_size==0:Path(out.name).unlink()
