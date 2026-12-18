"""Compile the workshop runtime from source using an existing NeoForge development classpath."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED
import argparse, json, os, subprocess, tomllib
from round_clips import native_round_clips
from art.author_strips import native_round
from art.shield_plate import plate

root = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument('--classpath',type=Path,required=True, help='UTF-8 text file: one dependency JAR path per line, in classpath order')
parser.add_argument('--javac',default='javac',help='JDK 21 compiler')
args = parser.parse_args()
paths = [Path(s.strip()).expanduser().resolve() for s in args.classpath.read_text('utf-8-sig').splitlines() if s.strip()]
for path in paths:
    if not path.is_file(): parser.error(f'Missing JAR: {path}')
    if path.name.startswith(('junran-gun-workshop-', 'zhenrens-gun-')): parser.error('Remove the old workshop JAR from the classpath')
required = [p for p in paths if p.name.startswith('superbwarfare-0.8.10')]
if len(required)!=1: parser.error('Supply one Superb Warfare 0.8.10 snapshot JAR')
superb = required[0]
(root/'build').mkdir(exist_ok=True)
with TemporaryDirectory(dir=root/'build') as temp:
    classes=Path(temp)/'classes'
    with ZipFile(superb) as jar:
        for prefix in ['simplebedrockmodel','ApricityUI-','curios-neoforge-9']:
            nested=[n for n in jar.namelist() if n.startswith('META-INF/jarjar/'+prefix) and n.endswith('.jar')]
            if len(nested)!=1: parser.error(f'Expected the bundled {prefix} library in the pinned SBW snapshot')
            dest=Path(temp)/Path(nested[0]).name
            dest.write_bytes(jar.read(nested[0]))
            paths.insert(0,dest)
        native_hud=jar.read("assets/apricityui/apricity/superbwarfare/ammo_bar.html").decode("utf8")
        # Mirror layout anchors, not glyphs. Only the gun silhouette is reflected.
        overrides=""".name {left:auto;right:-23px;} #ammo-row,#backup-ammo {left:auto;right:96px;}
        #fire-mode-key {right:auto;left:120.5px;} #fire-mode-seat,#fire-mode-index {left:auto;right:58.5px;}
        #fire-mode-line {left:auto;right:62.5px;} #resource-seat {left:auto;right:96px;}"""
        left_hud=native_hud.replace("</style>",overrides+"#gun-icon{left:auto;right:25px;}</style>").replace('<texture id="gun-icon"','<texture data-workshop-mirror="true" id="gun-icon"')
        round_clips=native_round_clips(jar)
        chain_round=native_round(jar)
        # Keep the original Bocek arrow's dimensions, hierarchy, cube UVs and atlas.
        shaft_native = json.loads(jar.read("assets/superbwarfare/models/bedrock/gun/bocek.geo.json"))
        geo = shaft_native["minecraft:geometry"][0]
        roots = {"arrow"}
        for bone in geo["bones"]:
            if bone.get("parent") in roots:
                roots.add(bone["name"])
        geo["bones"] = [bone for bone in geo["bones"] if bone["name"] in roots]
        assert len(roots) > 1 and all(not any(bone.get("rotation", [0,0,0])[:2]) for bone in geo["bones"])
        next(bone for bone in geo["bones"] if bone["name"] == "arrow").pop("parent", None)
        nose = min(cube["origin"][2] for bone in geo["bones"] for cube in bone.get("cubes", []))
        assert abs(nose - (-13.7768)) < 1e-5, "update Bocek shaft contact for the new source model"
        geo["description"]["identifier"] = "geometry.workshop.bocek_arrow"
    classes.mkdir()
    sources=sorted((root/'src/main/java').rglob('*.java'))
    arguments=['--release','21','-proc:none','-encoding','UTF-8','-cp',os.pathsep.join(map(str,paths)),'-d',classes,*sources]
    argfile=Path(temp)/'javac.args'
    argfile.write_text('\n'.join('"'+str(arg).replace(chr(92),chr(92)*2)+'"' for arg in arguments),encoding='utf8')
    subprocess.run([args.javac,'-J-Dfile.encoding=UTF-8','@'+str(argfile)],check=True)
    version=tomllib.loads((root/'src/main/resources/META-INF/neoforge.mods.toml').read_text(encoding='utf8'))['mods'][0]['version']
    target = (root/"dist") / f"zhenrens-gun-1.21.1-{version}-neoforge.jar"
    target.parent.mkdir(parents=True, exist_ok=True)
    with ZipFile(target, "w", ZIP_DEFLATED) as jar:
        jar.writestr("dev/junran/gunworkshop/sh32-plate.bin",plate(root/"src/main/resources/assets/junran_hd2/models/item/sh32.obj"))
        jar.writestr("assets/apricityui/apricity/junran_gun_workshop/left_ammo_bar.html",left_hud)
        jar.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\nFMLModType: MOD\n\n")
        jar.writestr("assets/junran_gun_workshop/animations/bedrock/gun/trachelium_rounds.animation.json", round_clips)
        jar.writestr("assets/junran_gun_workshop/models/bedrock/projectile/chain_round.geo.json",chain_round)
        jar.writestr("assets/junran_projectiles/models/bedrock/projectile/bocek_arrow.geo.json",json.dumps(shaft_native,separators=(",",":")))
        from art.magazine_assets import generate
        generated=Path(temp)/"magazine-resources"
        experiment=Path(temp)/"experimental-resources.zip"
        resources=root/"src/main/resources"
        with ZipFile(experiment,"w",ZIP_DEFLATED) as bundle:
            for folder in ("assets/junran_hd2","data/junran_hd2"):
                for file in (resources/folder).rglob("*"):
                    if file.is_file():bundle.write(file,file.relative_to(resources).as_posix())
        providers=[superb,experiment]
        print("detachable magazine variants:",generate(providers,generated))
        from art.reload_marks import generate as index_reload_motion
        index_reload_motion(providers,generated)
        for directory in (classes, root / "src/main/resources",generated):
            for file in sorted(directory.rglob("*")):
                if file.is_file():
                    jar.write(file, file.relative_to(directory).as_posix())
    with ZipFile(target) as jar:
        assert jar.testzip() is None
    print(target)
