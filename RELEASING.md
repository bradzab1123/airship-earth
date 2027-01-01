# Releasing Airship Earth

Everything here is public. Keep server addresses, `servers.dat`, `options.txt`, worlds, `.env` and API keys out of this repository and out of the pack zip.

## Build

```
python earth-warp-bridge/build.py
python modpack/build.py
```

Only run the first one if the mod changed. The pack zip lands in `modpack/dist/`, which isn't tracked.

While `bridge` in `modpack/pack.json` is empty, the zip is named `-friends` and bundles Earth Warp Bridge. Attach that one to a GitHub release. CurseForge would reject it.

## First CurseForge release

CurseForge rejects packs holding jars it doesn't host, and wants the zip exported from its own app. So the mod goes first.

1. Create a **Mods** project for Earth Warp Bridge at [authors.curseforge.com](https://authors.curseforge.com), using `modpack/listing/mod-description.md` and `mod-icon.png`. Upload the jar from `server-mods/` for NeoForge 1.21.1, with Earth Platform and Create: AeroWarptics as required dependencies.
2. Once it is approved, put its project ID and file ID in `bridge` in `modpack/pack.json` and run `python modpack/build.py`. The zip loses its `-friends` suffix.
3. Import that zip in the CurseForge app and play it once.
4. Export the profile from the app. Include `config`. Leave out saves, logs, screenshots, `options.txt` and `servers.dat`.
5. Create a **Modpacks** project with `pack-description.md`, `icon.png` and a few in-game screenshots, then upload the exported zip.

## Before publishing 1.1.0

`bridge` in `modpack/pack.json` still points at Earth Warp Bridge 1.2.0, the version CurseForge has approved. Upload 1.3.0 from `server-mods/` with Open Parties and Claims as an optional dependency, then put its file ID there. Until then, the zip from `modpack/build.py` has no `/town` in single player. The one from `modpack/friends.py` bundles 1.3.0.

Wait for Earth Platform build 100 before uploading the pack. Builds 90 to 99 can't load new places, because the climate data moved. CurseForge doesn't allow the fixed jar that `modpack/friends.py` makes. When build 100 is out, put its file ID in `pack.json` and `docker-compose.yml`, test it, and drop the fixed jar from `public-server/build.py`.

CurseForge wants the pack zip exported from its own app, with the manifest left as the app wrote it. Don't upload the zip from `modpack/build.py` itself.

## Updates

1. Change the IDs in `modpack/pack.json` **and** the matching lines in `docker-compose.yml`. Players can't join if the two differ. `public-server/build.py` lists the server's jars by name, so update it too.
2. For a mod change, raise `version` in `earth-warp-bridge/resources/META-INF/neoforge.mods.toml` and rebuild.
3. Raise `version` in `pack.json` and add to `modpack/CHANGELOG.md`.
4. Build, test in single player and on a server, commit, and publish.

## Website

[airshipearth.com](https://airshipearth.com) is the `site` folder: plain files, no build step. Cloudflare Pages publishes it from this repository, with the build command empty and the output directory set to `site`.

When the pack is approved, replace the "isn't on CurseForge yet" paragraph in `site/index.html` with the link in the comment above it.
