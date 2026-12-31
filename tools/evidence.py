from packages import *
import io
from elftools.elf.elffile import ELFFile
tbl=table('native','package member arch abc_module_offset needed napi')
st=table('native-strings','path offset string')
for p in sorted((ORIGINAL/'system').rglob('*')):
    if not p.is_file():continue
    if p.suffix in ['.hap','.hsp']:
        z=zipfile.ZipFile(p)
        if 'ets/modules.abc' not in z.namelist():continue
        b=z.read('ets/modules.abc')
        for n in z.namelist():
            if not n.endswith('.so'):continue
            ef=ELFFile(io.BytesIO(z.read(n)))
            deps=[t.needed for t in ef.get_section_by_name('.dynamic').iter_tags('DT_NEEDED')]
            pos=b.find(('@normalized:Y&&&'+Path(n).name+'&').encode())
            syms=ef.get_section_by_name('.dynsym')
            tbl.writerow([p.name,n,ef['e_machine'],hex(pos) if pos>=0 else '',','.join(deps),','.join(s.name for s in syms.iter_symbols() if s.name.startswith(('napi_module_register','NAPI_')))])
    if p.suffix=='.so' or p.name=='bootanimation':
        for m in re.finditer(rb'[ -~]{5,}',p.read_bytes()):
            if re.search(rb'boot|ready|screen|play|\.ogg|haptic|sound|vibrat|tone|volume|loop|charg|\.json|video|\.hwt|penglai|\.mp4|scale|gravity|\.shader',m[0],re.I):
                st.writerow([p.relative_to(ORIGINAL),hex(m.start()),m[0].decode()[:350]])
