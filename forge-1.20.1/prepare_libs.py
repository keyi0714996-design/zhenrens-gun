"""Extract the compile classpath from the pinned Forge mods, never into the game's mods/."""
from hashlib import sha256
from pathlib import Path
from zipfile import ZipFile

libs = Path(__file__).resolve().parent / "libs"
sbw = libs / "superbwarfare-0.9.0-mc1.20.1-b66d4f6.jar"
extras = libs / "mixinextras-forge-0.5.0.jar"
kotlin = libs / "kotlinforforge-4.12.0-all.jar"
for jar in (sbw, kotlin, extras, libs / "ParCool-1.20.1-3.4.3.3.jar",
            libs / "yet_another_config_lib_v3-3.6.6+1.20.1-forge.jar",
            libs / "spark_core-1.20.1-1.4.8-substep-stamp-articulation.jar"):
    if not jar.is_file():
        raise SystemExit(f"Missing: {jar}")
if sha256(sbw.read_bytes()).hexdigest() != "7dc1b2ed61af30a49e0f05bcaf6f6387b6e209d99663364c6876bff830f1262b":
    raise SystemExit("Unexpected Superb Warfare build; see README.md")


def unpack(jar, folder="META-INF/jarjar/"):
    with ZipFile(jar) as archive:
        for name in archive.namelist():
            if not name.startswith(folder) or not name.endswith(".jar"):
                continue
            target = libs / Path(name).name
            data = archive.read(name)
            if target.exists():
                if target.read_bytes() != data:
                    raise SystemExit(f"Conflicting nested dependency: {target}")
            else:
                target.write_bytes(data)
                print(target.name)


for source in (sbw, kotlin, libs / "simplebedrockmodel-2.6.0-forge-mc1.20.1.jar",
               libs / "geckolib-forge-1.20.1-4.4.6.jar"):
    unpack(source)
unpack(extras, "META-INF/jars/")
