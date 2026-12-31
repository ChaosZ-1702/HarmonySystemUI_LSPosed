from packages import *
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from PIL import Image,ImageDraw,ImageFont
import resvg_py,io,math,hashlib
base=Path('assets/statusbar');base.mkdir(exist_ok=True)
fonts=(ORIGINAL/'system/fonts')
font=TTFont(fonts/'HMSymbolVF.ttf')
cmap=font.getBestCmap();gs=font.getGlyphSet()
layers={x['native_glyph_id']:x for x in json.loads((fonts/'hm_symbol_config_next.json').read_bytes())['symbol_layers_grouping']}
rows=list(csv.DictReader(open('reports/resources.tsv'),delimiter='\t'))
res={int(x['id'],16):x for x in rows if x['package'] in ['SceneBoard.hap','SystemResources.hap'] and x['config'] in ('4','2')}
refs=collections.defaultdict(list)
ref=table('references','package abc_offset record method id type resource')
for p in sorted(Path('decompiled').glob('*.asm')):
    for line in p.open():
        if line.startswith('## '):rec=line.split()[1]
        if line.startswith('### '):method=line.split()[1]
        if m:=re.search(r'\[id,(\d+)(?:\.0)?,type,(\d+),params,',line):
            r=int(m[1]);x=res.get(r)
            if not x:continue
            ref.writerow([p.stem,line[:8],rec,method,hex(r),m[2],x['name']])
            if m[2]=='40000':refs[r].append(p.stem+':'+rec.split('/')[-1].split('&')[0]+':'+line[:8])
def category(n):
    if 'hotspot_badge' in n or n.endswith('_hotspot'):return 'hotspot'
    if 'local_badge' in n or 'phone_badge' in n:return 'system'
    for k,v in [('signal_stack','stack'),('signal','cell'),('wifi|badge','wifi'),('bluetooth|device_battery|nearlink','devices'),('battery','battery')]:
        if re.search(k,n):return v
    return 'system'
gallery=collections.defaultdict(list)
tab=table('symbols','name id config unicode cmap_gid glyph draw_gid advance bbox layers references svg')
for x in rows:
    n=x['name'];r=int(x['id'],16)
    if x['package']!='SystemResources.hap' or x['type']!='23' or not n.startswith('statusbar_') or x['config'] not in ('4','2'):continue
    cp=int(x['value'],16);glyph=cmap[cp];gid=font.getGlyphID(glyph)
    group=layers.get(gid,{});sid=group.get('symbol_glyph_id',gid);name=font.getGlyphName(sid)
    g=font['glyf'][name];w=font['hmtx'][glyph][0]
    pen=SVGPathPen(gs);g.draw(pen,font['glyf']);path=pen.getCommands()
    parts=re.findall('M[^M]+',path)
    bbox=[getattr(g,k,0) for k in ('xMin','yMin','xMax','yMax')]
    cat=category(n) if x['config']=='4' else 'mirrored'
    dest=base/'symbol'/cat/(glyph+'.svg');dest.parent.mkdir(parents=True,exist_ok=True)
    meta=dict(resource=n,unicode=hex(cp),cmapGlyph=glyph,drawGlyph=name,advance=w,bbox=bbox,config=group,contours=parts)
    if gid!=sid:
        raw=SVGPathPen(gs);font['glyf'][glyph].draw(raw,font['glyf']);meta['nativePath']=raw.getCommands()
    dest.with_suffix('.json').write_text(json.dumps(meta,ensure_ascii=False,indent=1))
    dest.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -880 {w} 1000" width="{w}" height="1000"><path transform="scale(1,-1)" fill="#182836" d="{path}"/></svg>')
    tab.writerow([n,hex(r),x['config'],f'U+{cp:X}',gid,glyph,sid,w,bbox,len(group.get('layers',[])),';'.join(refs[r]),dest])
    gallery[cat].append((n[10:],dest,bool(refs[r])))
def example(label,components):
    paths=[];width=0
    for n,level in components:
        d=json.loads((base/'symbol'/category('statusbar_'+n)/('statusbar_'+n+'.json')).read_bytes())
        width=max(width,d['advance'])
        for j,layer in enumerate(d['config']['layers']):
            path=''.join(d['contours'][k] for k in layer['components'])
            color='#182836' if j<level else '#bdc9d1'
            paths.append(f'<path fill="{color}" d="{path}"/>')
    dest=base/'examples'/(label+'.svg');dest.parent.mkdir(exist_ok=True)
    dest.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 -880 {width} 1000" width="{width}" height="1000"><g transform="scale(1,-1)">{"".join(paths)}</g></svg>')
    gallery['levels'].append((label,dest,False))
for i in range(1,6):
    example('A - cellular '+str(i),[('signal_short',i)])
    example('B - stacked '+str(i)+' - '+str(6-i),[('signal_stack_top',i),('signal_stack_bottom',6-i)])
for i in range(5):example('C - Wi-Fi '+str(i),[('wifi_part',i)])
for i in [5,10,20,30,40,50,60,70,80,90,95,100]:
    example('D - battery %03d'%i,[('battery_'+str(i)+'percent',1)])
    example('E - device %03d'%i,[('device_battery_vertical_'+str(i)+'percent',1)])
rawtab=table('media-icons','package id config resource source file sha256')
for x in rows:
    if x['type']!='19' or x['package'] not in ('SceneBoard.hap','SceneBoard_NotificationManagement.hap','SceneBoard_MetaBallsTurbo.hap'):continue
    if not re.search('statusbar|status_bar|^wired_|^wireless_',x['name']):continue
    src=x['value'].split('/',1)[-1];z=zipfile.ZipFile(ORIGINAL/'system/app/SceneBoard'/x['package'])
    data=z.read(src);dest=base/'media'/x['package']/src
    dest.parent.mkdir(exist_ok=True,parents=True);dest.write_bytes(data)
    rawtab.writerow([x['package'],x['id'],x['config'],x['name'],src,dest,hashlib.sha256(data).hexdigest()])
    cat='charging' if 'MetaBalls' in x['package'] else 'settings' if 'Notification' in x['package'] else 'media-'+src.split('/')[1]
    gallery[cat].append((x['name'].replace('ic_statusbar_',''),dest,False))
for cat,items in gallery.items():
    cols=5;cw=242;ch=104
    im=Image.new('RGB',(cols*cw,math.ceil(len(items)/cols)*ch),'#e5eaf0');draw=ImageDraw.Draw(im)
    for i,(n,d,used) in enumerate(sorted(items)):
        x=i%cols*cw;y=i//cols*ch
        draw.rectangle((x+1,y+1,x+cw-1,y+ch-1),'#f8fafc' if 'media' not in d.parts else '#b4c2cd')
        if used:draw.ellipse((x+9,y+9,x+16,y+16),fill='#008468')
        if d.suffix=='.svg':pic=Image.open(io.BytesIO(resvg_py.svg_to_bytes(svg_string=d.read_text(),height=100)))
        else:pic=Image.open(d)
        pic=pic.convert('RGBA');pic.thumbnail((180,66),Image.Resampling.LANCZOS)
        im.paste(pic,(x+(cw-pic.width)//2,y+5+(66-pic.height)//2),pic)
        draw.text((x+cw//2,y+84),n,font=ImageFont.load_default(size=11),anchor='mm',fill='#142134')
    im.save(base/(cat+'.png'))
print({k:len(v) for k,v in gallery.items()},'referenced',sum(bool(refs[int(x['id'],16)]) for x in rows if x['name'].startswith('statusbar_') and x['config']=='4' and x['type']=='23'))
