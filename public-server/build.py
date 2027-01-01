"""Build the public server's upload folder and zip into public-server/dist/.

    python public-server/build.py ["path/to/a CurseForge profile"]

The profile supplies the pack's own jars, so nothing is downloaded that its author
doesn't allow. The claims, voice and rollback mods come from Modrinth, checked by hash.
The result holds other people's mods: upload it to your own server, never publish it.
"""
import hashlib, shutil, sys, urllib.request, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parent
OUT = HERE / "dist" / "server"
CF = [Path.home() / "curseforge/minecraft/Instances", Path.home() / "Documents/curseforge/minecraft/Instances"]

# Everything in pack.json that runs on a server: no Sodium, Iris or shaders.
FROM_PROFILE = [
    "aerowarptics-1.4.0.jar",
    "create-1.21.1-6.0.10.jar",
    "create-aeronautics-bundled-1.21.1-1.3.3.jar",
    "geckolib-neoforge-1.21.1-4.9.6.jar",
    "invtweaks-1.21.1-1.3.2.jar",
    "jei-1.21.1-neoforge-19.64.0.455.jar",
    "mezz_config-1.21.1-neoforge-0.7.1-standalone.jar",
    "sable-neoforge-1.21.1-2.0.6.jar",
]
# Made by modpack/friends.py. Go back to the normal jar once build 100 is in the pack.
EARTH_PLATFORM = ROOT / "modpack/dist/earthplatform-combined-90-climatefix.jar"
DOWNLOADS = {
    "https://cdn.modrinth.com/data/gF3BGWvG/versions/ZekDWLzZ/open-parties-and-claims-neoforge-1.21.1-0.34.1.jar":
        "cb43838600b6dd2532ae6ca989aa78e698ba838103e39f38dd9a26b805b52a30c15b13c60206861c3b335bdc35edd37ea7d2d7fe98dc829e277534883abe126f",
    "https://cdn.modrinth.com/data/CwZ8q37q/versions/GBQG9g6R/aeroclaims-0.9.5.jar":
        "f4bffa672b51df643156a85b93442e046defb3f6d1b8ae3b38d652e7265b567ce4e312f58d3d421bfff39ef952c3073a86e903dc0c60eb806a3b544853faa358",
    "https://cdn.modrinth.com/data/9eGKb6K1/versions/1xbK8gcD/voicechat-neoforge-1.21.1-2.6.28.jar":
        "65d9f51d263928a670d8dda07b0240d4463a57bb40acc9758921f7adbaa3b32c2963d9dd6fabbee13307a887bdba691f0b52761395f31d664fc5680fedc3ef2f",
    # Rollbacks. Only the server needs this one.
    "https://cdn.modrinth.com/data/k80uf82n/versions/5DG9vsGQ/cervlogger-1.21.1-1.1.0.jar":
        "36fe7e48c9ad84f4f3cf7eccfb660cf9ac712720f5cfef1b9ab8db28914dc43f2ebb4950a61a9889e49a720d3a0d61eb410bffba83896d3253729414cb690584",
}


def profile():
    if len(sys.argv) > 1:
        return Path(sys.argv[1])
    found = [d / n for d in CF for n in ("Airship Earth (friends test)", "Airship Earth") if (d / n).exists()]
    if not found:
        raise SystemExit("No Airship Earth profile found. Pass the profile's folder.")
    return found[0]


def main():
    source = profile() / "mods"
    missing = [n for n in FROM_PROFILE if not (source / n).exists()]
    if missing:
        raise SystemExit(f"{source} is missing: {', '.join(missing)}")
    if not EARTH_PLATFORM.exists():
        raise SystemExit("Run modpack/friends.py first: it makes the fixed Earth Platform jar.")
    shutil.rmtree(OUT, ignore_errors=True)
    (OUT / "mods").mkdir(parents=True)
    for n in FROM_PROFILE:
        shutil.copy2(source / n, OUT / "mods")
    shutil.copy2(EARTH_PLATFORM, OUT / "mods")
    for jar in (ROOT / "server-mods").glob("*.jar"):
        shutil.copy2(jar, OUT / "mods")

    cache = HERE / "dist" / "downloads"
    cache.mkdir(exist_ok=True)
    for url, sha in DOWNLOADS.items():
        jar = cache / url.rsplit("/", 1)[1]
        if not jar.exists():
            request = urllib.request.Request(url, headers={"User-Agent": "airship-earth-build"})
            jar.write_bytes(urllib.request.urlopen(request, timeout=60).read())
        if hashlib.sha512(jar.read_bytes()).hexdigest() != sha:
            jar.unlink()
            raise SystemExit(f"{jar.name} doesn't match its hash. Deleted it; run this again.")
        shutil.copy2(jar, OUT / "mods")

    # The pack's settings, then the public server's on top.
    shutil.copytree(ROOT / "modpack/overrides/config", OUT / "config", ignore=shutil.ignore_patterns("iris.properties"))
    for f in sorted((HERE / "config").rglob("*")):
        if f.is_file():
            to = OUT / "config" / f.relative_to(HERE / "config")
            to.parent.mkdir(parents=True, exist_ok=True)
            text = f.read_text(encoding="utf-8")
            if f.name == "aerowarptics-server.toml":  # adds sections; the others replace the whole file
                text = to.read_text(encoding="utf-8") + "\n" + text
            to.write_text(text, encoding="utf-8")
    shutil.copy2(HERE / "server.properties", OUT)

    out = HERE / "dist" / "airship-earth-server.zip"
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for f in sorted(OUT.rglob("*")):
            if f.is_file():
                z.write(f, f.relative_to(OUT).as_posix())
    print(f"{out} ({len(list((OUT / 'mods').iterdir()))} mods, {out.stat().st_size // 1_000_000} MB)")


if __name__ == "__main__":
    main()
