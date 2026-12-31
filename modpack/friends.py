"""Build a private test zip whose Earth Platform can reach the climate data again.

    python modpack/friends.py path/to/earthplatform-combined-90.jar

CHELSA's old server refuses every file since about 2026-12-30, so Earth Platform
90 to 99 can't load new places. Build 100 changes one address:
https://github.com/pirut/earth-platform/pull/465
This makes the same change in the pinned jar and bundles it, so the zip is for
friends only: CurseForge rejects packs with jars in them. Delete this file once
build 100 is in pack.json.

Earth Platform is LGPL-3.0-only. The changed jar carries a notice saying so.
"""
import json, sys, zipfile
from pathlib import Path

import build

OLD = b"https://os.zhdk.cloud.switch.ch/chelsav2/GLOBAL/"
NEW = b"https://zhc-c.s3.cloud.switch.ch/chelsav2/GLOBAL/"
TARGET = "io/earthplatform/geography/globe/ClimateSource.class"
EARTH_PLATFORM = 1810265
NOTICE = """This is a modified copy of Earth Platform 0.1.0-beta.90 (LGPL-3.0-only).
Changed 2026-12-31: the CHELSA climate data address in ClimateSource, from
os.zhdk.cloud.switch.ch to zhc-c.s3.cloud.switch.ch. Nothing else.
Same change as https://github.com/pirut/earth-platform/pull/465
Original source: https://github.com/pirut/earth-platform/tree/combined-90
Script that made this change: modpack/friends.py in
https://github.com/bradzab1123/airship-earth
"""


def constant(text):
    """A string as the class file's constant pool stores it: tag, length, bytes."""
    return b"\x01" + len(text).to_bytes(2, "big") + text


def patch(source, target):
    done = 0
    with zipfile.ZipFile(source) as a, zipfile.ZipFile(target, "w", zipfile.ZIP_DEFLATED) as b:
        for info in a.infolist():
            data = a.read(info)
            if info.filename == TARGET:
                done = data.count(constant(OLD))
                data = data.replace(constant(OLD), constant(NEW))
            b.writestr(info, data)
        b.writestr("META-INF/MODIFIED.txt", NOTICE)
    if done != 1:
        raise SystemExit(f"Expected the old address once in {TARGET}, found it {done} times")


def main():
    source = Path(sys.argv[1])
    build.main()
    pack = json.loads((build.HERE / "pack.json").read_text(encoding="utf-8"))
    # The mod's version here can be newer than the one CurseForge has approved, so bundle this one.
    bridge = next((build.HERE.parent / "server-mods").glob("earth-warp-bridge-*.jar"))
    base = build.HERE / "dist" / f"{pack['name'].replace(' ', '-')}-{pack['version']}.zip"
    jar = build.HERE / "dist" / f"{source.stem}-climatefix.jar"
    patch(source, jar)
    out = base.with_name(base.stem + "-friends.zip")
    with zipfile.ZipFile(base) as a, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as b:
        for info in a.infolist():
            data = a.read(info)
            if info.filename == "manifest.json":
                m = json.loads(data)
                m["name"] += " (friends test)"
                m["files"] = [f for f in m["files"] if f["projectID"] not in (EARTH_PLATFORM, pack["bridge"]["project"])]
                data = json.dumps(m, indent=2)
            b.writestr(info, data)
        for j in (jar, bridge):
            b.write(j, f"overrides/mods/{j.name}")
    print(out)


if __name__ == "__main__":
    main()
