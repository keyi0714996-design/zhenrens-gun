"""Create item assets from named mag bones. Never guess a magazine from the silhouette."""
import json,re,zipfile,math
from pathlib import Path
import numpy as np

# SBM reflects X and uses Euler (-X,-Y,+Z); in the unreflected source frame this is (-X,+Y,-Z).
def pivot(p,r):
    m=np.eye(4);rx,ry,rz=np.radians(np.asarray(r)*[-1,1,-1]);cx,cy,cz=np.cos([rx,ry,rz]);sx,sy,sz=np.sin([rx,ry,rz]);m[:3,:3]=np.array([[cz,-sz,0],[sz,cz,0],[0,0,1]])@np.array([[cy,0,sy],[0,1,0],[-sy,0,cy]])@np.array([[1,0,0],[0,cx,-sx],[0,sx,cx]]);p=np.array(p);m[:3,3]=p-m[:3,:3]@p;return m
faces={'north':[1,0,3,2],'south':[4,5,6,7],'east':[5,1,2,6],'west':[0,4,7,3],'up':[7,6,2,3],'down':[0,1,5,4]}; corners=np.array([[0,0,0],[1,0,0],[1,1,0],[0,1,0],[0,0,1],[1,0,1],[1,1,1],[0,1,1]])
def model(nodes,root,desc):
    bones={x['name']:x for x in nodes}; entries=[]
    for bone in nodes:
        chain=[];b=bone
        while b and b not in chain:chain.append(b);b=bones.get(b.get('parent'))
        if not any(x['name']==root for x in chain):continue
        # Some guns parent the animated support hand to magazine_pos. The hand locator
        # and ammunition belt are scene actors, not carried parts of an empty magazine.
        if any(x['name'] in {'lefthand','righthand','lefthand_pos','righthand_pos','bullet_chain','bullet_in_mag'} for x in chain):continue
        mat=np.eye(4)
        for item in reversed(chain):mat=mat@pivot(item.get('pivot',[0,0,0]),item.get('rotation',[0,0,0]))
        for cube in bone.get('cubes',[]):
            size=np.array(cube['size']); o=np.array(cube['origin']);xf=mat@pivot(cube.get('pivot',o+size/2),cube.get('rotation',[0,0,0]));inf=cube.get('inflate',0);v=(corners*(size+2*inf)+o-inf)@xf[:3,:3].T+xf[:3,3];uv=cube.get('uv',{});
            if isinstance(uv,list):
                x,y=uv;a,h,d=size;uv={f:{'uv':[u,w],'uv_size':[du,dv]} for f,u,w,du,dv in [('west',x,y+d,d,h),('north',x+d,y+d,a,h),('east',x+d+a,y+d,d,h),('south',x+2*d+a,y+d,a,h),('up',x+d,y,a,d),('down',x+d+a,y+d,a,-d)]}
            for f,idx in faces.items():
                if f not in uv:continue
                ent=uv[f];u,y=ent['uv'];w,h=ent.get('uv_size',[1,1]);order=[(u,y+h),(u+w,y+h),(u+w,y),(u,y)];entries.append((v[idx],order))
    if not entries:return None
    allv=np.concatenate([v for v,_ in entries]);mid=(allv.min(0)+allv.max(0))/2;scale=1/max(.01,np.ptp(allv,axis=0).max());out=['mtllib shell.mtl','usemtl shell'];i=1
    for vert,uv in entries:
        for v in (vert-mid)*scale+.5:out.append('v %.6f %.6f %.6f'%tuple(v))
        for x,y in uv:out.append('vt %.7f %.7f'%(x/desc['texture_width'],1-y/desc['texture_height']))
        out.append('f '+' '.join(f'{k}/{k}' for k in range(i,i+4)));i+=4
    return '\n'.join(out)+'\n'

def generate(inputs,out):
    rows=[];textures=set();prefix='junran_gun_workshop'; models=out/f'assets/{prefix}/models/item';models.mkdir(parents=True,exist_ok=True)
    for jar in inputs:
      with zipfile.ZipFile(jar) as z:
        names=set(z.namelist());
        for n in sorted(names):
          m=re.fullmatch(r'assets/([^/]+)/sbw/guns/([\w-]+).json',n)
          if not m:continue
          ns,key=m.groups();server=f'data/{ns}/sbw/guns/{key}.json'
          if server not in names or key in ('trachelium','mgx42','s11','cremator'):continue
          try:
            data=json.loads(z.read(server));cli=json.loads(z.read(n));path=cli['Model']['Model'].replace(':','/',1);geo=json.loads(z.read('assets/'+path))['minecraft:geometry'][0];tex=cli['Model']['Texture'].replace(':textures/',':').removesuffix('.png');caps=data['Magazine'];caps=caps if isinstance(caps,list) else [caps];kind=str(data.get('ReloadTypes','MAGAZINE')).lower(); ammo=data.get('AmmoType');ammo=ammo[0] if isinstance(ammo,list) else ammo
            if 'iterative' in kind or 'clip' in kind or not isinstance(ammo,str):continue
            if ammo.startswith('@'):ammo='superbwarfare:'+re.sub(r'(?<!^)(?=[A-Z])','_',ammo[1:]).lower()
            if not re.fullmatch(r'[a-z0-9_.-]+:[a-z0-9_./-]+',ammo):continue
            nodes=geo['bones']; nameset={b['name'] for b in nodes}; slots=['magazine_standard','magazine_extend','magazine_extend_pro'];
            if not nameset.intersection(slots):slots=[next((x for x in ['magazine_pos','magazine'] if x in nameset),'')];
            for j,(anchor,count) in enumerate(zip(slots,caps)):
                if anchor not in nameset or not isinstance(count,int) or count<1:continue
                obj=model(nodes,anchor,geo['description']);
                if not obj:continue
                textures.add(tex);itemid=f'mag_{ns}_{key}_{j}';folder=models/itemid;folder.mkdir(exist_ok=True);(folder/'shell.obj').write_text(obj,encoding='utf8');(folder/'shell.mtl').write_text('newmtl shell\nKd 1 1 1\nmap_Kd '+tex+'\n');(models/(itemid+'.json')).write_text(json.dumps({'loader':'neoforge:obj','model':f'{prefix}:models/item/{itemid}/shell.obj','automatic_culling':False,'flip_v':True,'textures':{'particle':tex},'display':{'gui':{'rotation':[10,-38,-15],'scale':[.87,.87,.87]},'ground':{'scale':[.32,.32,.32]},'firstperson_righthand':{'scale':[.36,.36,.36]},'thirdperson_righthand':{'scale':[.38,.38,.38]}}}));rows.append((itemid,ns+':'+key,ammo,str(count),anchor));
          except (KeyError,ValueError,TypeError):continue
    atlas=out/'assets/minecraft/atlases/blocks.json';atlas.parent.mkdir(parents=True,exist_ok=True);atlas.write_text(json.dumps({'sources':[{'type':'minecraft:single','resource':tex} for tex in sorted(textures)]}),encoding='utf8')
    (out/'magazine-index.tsv').write_text('\n'.join('\t'.join(row) for row in rows)+'\n',encoding='utf8');return len(rows)
