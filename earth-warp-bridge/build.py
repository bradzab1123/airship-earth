"""Build server-mods/earth-warp-bridge-<version>.jar.

Compiles against the mods in the CurseForge instance, so it needs no Gradle and
no downloads: just JDK 21 and an "Airship Earth" instance that has Open Parties
and Claims and Simple Voice Chat in it. Set JAVA_HOME_21 if JDK 21 isn't in the usual place, and
INSTANCE to use another profile.

    python earth-warp-bridge/build.py
"""
import io, json, os, re, subprocess, tempfile, zipfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
HOMES = [Path.home() / "curseforge/minecraft", Path.home() / "Documents/curseforge/minecraft"]  # Windows, Mac
CF = Path(os.environ.get("CURSEFORGE_MC") or next((p for p in HOMES if p.exists()), HOMES[0]))
PROFILES = [CF / "Instances" / n for n in ("Airship Earth", "Earth Create Aeronautics")]
INSTANCE = Path(os.environ.get("INSTANCE") or next((p for p in PROFILES if p.exists()), PROFILES[0]))
JAVAC = Path(os.environ.get("JAVA_HOME_21", "C:/Program Files/Java/jdk-21")) / "bin/javac"
NEOFORGE, MC = "21.1.267", "1.21.1"


def classpath(tmp):
    lib = CF / "Install/libraries"
    cp = sorted((lib / f"net/neoforged/neoforge/{NEOFORGE}").glob("*.jar"))
    neo = len(cp)
    cp += sorted((lib / "net/minecraft/client").glob(f"{MC}-*/*.jar"))
    for v in (MC, f"neoforge-{NEOFORGE}"):
        data = json.loads((CF / f"Install/versions/{v}/{v}.json").read_text(encoding="utf-8"))
        for l in data["libraries"]:
            p = l.get("downloads", {}).get("artifact", {}).get("path")
            if p and (lib / p).exists():
                cp.append(lib / p)

    def nested(z):
        for n in z.namelist():
            if n.startswith("META-INF/") and n.endswith(".jar"):
                body = z.read(n)
                out = tmp / Path(n).name
                out.write_bytes(body)
                cp.append(out)
                nested(zipfile.ZipFile(io.BytesIO(body)))

    for j in list(cp[:neo]):  # NeoForge carries MixinExtras inside its jar
        nested(zipfile.ZipFile(j))
    for j in sorted((INSTANCE / "mods").glob("*.jar")):
        if not j.name.startswith("earth-warp-bridge"):
            cp.append(j)
            nested(zipfile.ZipFile(j))
    return cp


def main():
    toml = (HERE / "resources/META-INF/neoforge.mods.toml").read_text(encoding="utf-8")
    version = re.search(r'^version = "(.+?)"', toml, re.M).group(1)
    with tempfile.TemporaryDirectory() as t:
        t = Path(t)
        (t / "nested").mkdir(); (t / "out").mkdir()
        cp = os.pathsep.join(p.as_posix() for p in classpath(t / "nested"))
        (t / "args").write_text(f'-cp "{cp}"', encoding="utf-8")
        subprocess.run([str(JAVAC), "--release", "21", "-proc:none", "-nowarn", "-encoding", "UTF-8",
                        f"@{t / 'args'}", "-d", str(t / "out"),
                        *map(str, (HERE / "src").rglob("*.java"))], check=True)
        files = {"META-INF/MANIFEST.MF": b"Manifest-Version: 1.0\r\n\r\n"}
        for root in (HERE / "resources", t / "out"):
            for f in sorted(root.rglob("*")):
                if f.is_file():
                    files[f.relative_to(root).as_posix()] = f.read_bytes()
        # Server and pack both read from server-mods/, so keep exactly one version there
        out = HERE.parent / "server-mods" / f"earth-warp-bridge-{version}.jar"
        for old in out.parent.glob("earth-warp-bridge-*.jar"):
            old.unlink()
        with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
            for name, body in files.items():
                z.writestr(zipfile.ZipInfo(name, (2026, 1, 1, 0, 0, 0)), body, zipfile.ZIP_DEFLATED)
    print(out)


if __name__ == "__main__":
    main()
