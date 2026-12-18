"""Author the six independent links of the folding game prop. The round uses SBW's live atlas."""
import json
import base64
import uuid
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
ASSETS=ROOT/"src/main/resources/assets/junran_gun_workshop"
# Open-backed clasp, cheek plates, and contrasting hinge pin share the pack's leatherwork swatches.
PARTS=[
    ("Back",[-.33,-.30,-.12],[.66,.12,.25],"binding"),
    ("Left cheek",[-.35,-.20,-.12],[.12,.40,.25],"iron"),
    ("Right cheek",[.23,-.20,-.12],[.12,.40,.25],"iron"),
    ("Left lip",[-.32,.19,-.12],[.16,.09,.25],"brass"),
    ("Right lip",[.16,.19,-.12],[.16,.09,.25],"brass"),
    ("Hinge tongue",[.32,-.13,-.07],[.18,.26,.14],"iron"),
    ("Hinge pin",[.38,-.09,-.12],[.10,.18,.24],"brass"),
    ("Binding",[-.22,-.31,.08],[.44,.10,.11],"hide")]
UV={"binding":(4,0),"hide":(0,0),"iron":(8,6),"brass":(4,6)}
FACES=("up","down","north","south","east","west")
def dump(p,data):
    p.parent.mkdir(exist_ok=True,parents=True)
    p.write_text(json.dumps(data,ensure_ascii=False,separators=(",",":")),"utf8")

def build():
    cubes=[]; elements=[]; groups=[]
    texture=ASSETS/"textures/item/cowboy_leatherwork.png"
    for i in range(6):
        ids=[]
        for name,pos,size,mat in PARTS:
            u,v=UV[mat];uv=[u*4+1,v*4+1]
            faces={f:{"uv":uv,"uv_size":[10,14]} for f in FACES}
            if i==0: cubes.append({"origin":pos,"size":size,"uv":faces})
            x=(i-2.5)*.84
            origin=[pos[0]+x,pos[1],pos[2]]
            uid=str(uuid.uuid5(uuid.NAMESPACE_URL,f"junran-chain/{i}/{name}"));ids.append(uid)
            elements.append({"type":"cube","name":name,"uuid":uid,"from":origin,
                "to":[a+b for a,b in zip(origin,size)],"faces":{f:{"uv":[*uv,uv[0]+10,uv[1]+14],"texture":0} for f in FACES}})
        groups.append({"name":f"link_{i+1}","origin":[(i-2.5)*.84,0,0],"uuid":str(uuid.uuid5(uuid.NAMESPACE_URL,f"junran-chain/{i}")),"children":ids})
    desc={"identifier":"geometry.chain_link","texture_width":64,"texture_height":64}
    dump(ASSETS/"models/bedrock/projectile/chain_link.geo.json",{"format_version":"1.12.0","minecraft:geometry":[{"description":desc,"bones":[{"name":"link","pivot":[0,0,0],"cubes":cubes}]}]})
    dump(ROOT/"art/models/revolver_chain.bbmodel",{"meta":{"format_version":"4.10","model_format":"free","box_uv":False},"name":"revolver_chain","resolution":{"width":64,"height":64},"elements":elements,"outliner":groups,"textures":[{"id":"0","name":texture.name,"width":64,"height":64,"uuid":str(uuid.uuid5(uuid.NAMESPACE_URL,"junran-chain/atlas")),"source":"data:image/png;base64,"+base64.b64encode(texture.read_bytes()).decode()}]})
    display={"gui":{"rotation":[18,-15,-10]},"ground":{"scale":[.65]*3},"firstperson_righthand":{"rotation":[0,-12,-8]},"firstperson_lefthand":{"rotation":[0,12,8]}}
    model={"parent":"builtin/entity","display":display,"textures":{"particle":"junran_gun_workshop:item/cowboy_leatherwork"}}
    for name in ("revolver_chain","revolver_strip_2","revolver_strip_4","revolver_strip_6"):
        dump(ASSETS/f"models/item/{name}.json",model)

def native_round(supplied):
    # Extract a single actual cartridge at build time. All views use the same mesh and source UV.
    gun=json.loads(supplied.read("assets/superbwarfare/models/bedrock/gun/trachelium.geo.json"))["minecraft:geometry"][0]
    nodes=gun["bones"]; root=next(n for n in nodes if n["name"]=="ammo1")
    descendants={"ammo1"}
    while True:
        children={n["name"] for n in nodes if n.get("parent") in descendants}
        if children<=descendants: break
        descendants.update(children)
    axis=root["pivot"]; bones=[]
    for n in nodes:
        if n["name"] not in descendants: continue
        if n is root: n.pop("parent",None)
        for elem in [n,*n.get("cubes",[])]:
            for key in ("pivot","origin"):
                if key in elem: elem[key]=[round(c-o,6) for c,o in zip(elem[key],axis)]
        bones.append(n)
    return json.dumps({"format_version":"1.12.0","minecraft:geometry":[{"description":dict(gun["description"],identifier="geometry.chain_round"),"bones":bones}]})
if __name__=="__main__":
    build()
