"""Bake the SH-32's protective skin (including the glass) in the renderer's local pixels."""
import struct
def plate(path):
    vertices=[];mesh=[];ids={};triangles=[]
    use=False
    for line in path.read_text(encoding='utf8').splitlines():
        a=line.split()
        if not a:continue
        if a[0]=='g':use=a[1] in ('crown','middle_shell','lower_shell','front_runners','visor')
        if a[0]=='v':vertices.append(tuple((float(v)-.5)*16*1.08 for v in a[1:4]))
        if use and a[0]=='f':
            indices=[]
            for ref in a[1:]:
                pos=vertices[int(ref.split('/')[0])-1]
                if pos not in ids:ids[pos]=len(mesh);mesh.append(pos)
                indices.append(ids[pos])
            for i in range(1,len(indices)-1):
                if len({indices[0],indices[i],indices[i+1]})==3:triangles.append((indices[0],indices[i],indices[i+1]))
    assert 30<len(mesh)<65536 and len(triangles)>100
    return (struct.pack('>ii',len(mesh),len(triangles))+b''.join(struct.pack('>fff',*v) for v in mesh)
            +b''.join(struct.pack('>HHH',*t) for t in triangles))
