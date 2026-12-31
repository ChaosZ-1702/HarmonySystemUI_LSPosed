from workspace import *
import struct,json,zipfile,re,csv,collections
def indexes(b):
    u=lambda i:struct.unpack_from('<I',b,i)[0]
    def val(i):
        n=struct.unpack_from('<H',b,i)[0]
        return b[i+2:i+2+n].rstrip(b'\0').decode('utf8','replace')
    v2=b.startswith(b'RestoolV2')
    i=140 if v2 else 136
    for _ in range(u(132)):
        assert b[i:i+4]==b'KEYS'
        j=u(i+4);i+=12+8*u(i+8)
        if not v2:
            for k in range(j+8,j+8+8*u(j+4),8):
                o=u(k+4);t=u(o+4);size=struct.unpack_from('<H',b,o+12)[0]
                yield u(k),t,val(o+14+size),j,val(o+12)
    if not v2:return
    assert b[i:i+4]==b'IDSS'
    count=u(i+8);i+=16
    for _ in range(count):
        t,l,n=struct.unpack_from('<III',b,i);end=i+l;i+=12
        for _ in range(n):
            r,o,s=struct.unpack_from('<III',b,i);i+=12
            name=b[i:i+s].decode();i+=s
            assert u(o)==r
            for j in range(o+12,o+12+8*u(o+8),8):
                yield r,t,name,u(j),val(u(j+4))
        assert i==end
def table(name,header):
    w=csv.writer(open('reports/'+name+'.tsv','w'),delimiter='\t',lineterminator='\n')
    w.writerow(header.split());return w
if __name__=='__main__':
    pk=table('packages','path bundle version module type main dependencies abc native count index')
    rs=table('resources','package id type name config value')
    files=table('members','package path bytes crc32')
    for p in sorted(ORIGINAL.rglob('*.*')):
        if not p.is_file() or p.suffix not in ['.hap','.hsp']:continue
        z=zipfile.ZipFile(p);assert z.testzip() is None
        d=json.loads(z.read('module.json'));m=d['module'];a=d['app'];b=z.read('resources.index')
        dest=Path('extracted')/p.name;dest.mkdir(exist_ok=True)
        (dest/'module.json').write_text(json.dumps(d,ensure_ascii=False,indent=2))
        names=z.namelist()
        pk.writerow([p.relative_to(ORIGINAL),a['bundleName'],a.get('versionName'),m['name'],m['type'],m.get('mainElement'),','.join(x.get('moduleName',str(x)) for x in m.get('dependencies',[])),','.join(x for x in names if x.endswith('.abc')),','.join(Path(x).name for x in names if x.endswith('.so')),len(names),b[:26].split(b'\0')[0].decode()])
        for x in z.infolist():
            files.writerow([p.name,x.filename,x.file_size,'%08x'%x.CRC])
            if x.filename.endswith('.json') and ('/profile/' in x.filename or 'Vibrat' in x.filename) and x.file_size<200000:z.extract(x,dest)
        seen=set()
        for r,t,n,c,v in indexes(b):
            if (r in seen and t not in [19,23,20,14,18]) or (t==9 and c>12 and r in seen):continue
            seen.add(r)
            rs.writerow([p.name,hex(r),t,n,c,v.replace('\n','\\n').replace('\0','\\0')[:240] if t not in (10,16,17,22) else '[complex]'])
