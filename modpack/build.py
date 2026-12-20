"""Build the importable CurseForge modpack zip into modpack/dist/.

    python modpack/build.py

While pack.json's "bridge" IDs are null, Earth Warp Bridge is bundled in
overrides/mods and the zip is named "-friends": fine to share directly, but
CurseForge rejects it. Once the mod has its own CurseForge project, fill in the
IDs and the zip references it like every other mod.
"""
import json, re, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
BRIDGE = HERE.parent / "earth-warp-bridge"


def main():
    pack = json.loads((HERE / "pack.json").read_text(encoding="utf-8"))
    files = [{"projectID": f["project"], "fileID": f["file"], "required": True} for f in pack["files"]]
    extra, suffix = {}, ""
    b = pack["bridge"]
    if b["project"] and b["file"]:
        files.append({"projectID": b["project"], "fileID": b["file"], "required": True})
    else:
        toml = (BRIDGE / "resources/META-INF/neoforge.mods.toml").read_text(encoding="utf-8")
        jar = BRIDGE / f"earth-warp-bridge-{re.search(r'^version = .(.+?).$', toml, re.M).group(1)}.jar"
        if not jar.exists():
            jar = HERE.parent / "server-mods" / jar.name  # where the public repo keeps it
        extra[f"overrides/mods/{jar.name}"] = jar.read_bytes()
        suffix = "-friends"
    manifest = {
        "minecraft": {
            "version": pack["minecraft"],
            "modLoaders": [{"id": f"neoforge-{pack['neoforge']}", "primary": True}],
            "recommendedRam": pack["recommendedRamMb"],
        },
        "manifestType": "minecraftModpack", "manifestVersion": 1,
        "name": pack["name"], "version": pack["version"], "author": pack["author"],
        "files": files, "overrides": "overrides",
    }
    (HERE / "dist").mkdir(exist_ok=True)
    out = HERE / "dist" / f"{pack['name'].replace(' ', '-')}-{pack['version']}{suffix}.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        z.writestr("manifest.json", json.dumps(manifest, indent=2))
        for f in sorted((HERE / "overrides").rglob("*")):
            if f.is_file():
                z.write(f, f.relative_to(HERE).as_posix())
        for name, body in extra.items():
            z.writestr(name, body)
    print(out)


if __name__ == "__main__":
    main()
