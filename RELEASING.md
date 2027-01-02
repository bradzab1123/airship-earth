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

`bridge` in `modpack/pack.json` points at Earth Warp Bridge 1.3.0, file 10805858, approved 2027-01-01. The public server runs a newer one: 1.4.0 lets voice chat share the game's port, 1.5.0 makes towns safe from PvP, 1.6.0 lets players move or reset their own home, 1.7.0 adds the satellite map and `/whereami`, and 1.8.0 adds names, landmarks and a wider search to the map. Players can join without them, but the map (**J**) runs on the player's side, so they only get it from the pack once 1.7.0 or newer is approved and `bridge` points at it.

The pack's own CurseForge project is 1928003. It uses the same custom licence as the mod: MIT for the code, CC BY-NC-SA 4.0 for the AeroWarptics recipes.

Earth Platform 90 to 99 can't load new places by themselves, because the climate data moved. Earth Warp Bridge 1.3.0 corrects the address while the game runs, so the pack works with the normal jar. `modpack/friends.py` and the fixed jar it makes are no longer needed for that.

CurseForge wants the pack zip exported from its own app, with the manifest left as the app wrote it. Don't upload the zip from `modpack/build.py` itself.

## Updates

1. Change the IDs in `modpack/pack.json` **and** the matching lines in `docker-compose.yml`. Players can't join if the two differ. `public-server/build.py` lists the server's jars by name, so update it too.
2. For a mod change, raise `version` in `earth-warp-bridge/resources/META-INF/neoforge.mods.toml` and rebuild.
3. Raise `version` in `pack.json` and add to `modpack/CHANGELOG.md`.
4. Build, test in single player and on a server, commit, and publish.

## Website

[airshipearth.com](https://airshipearth.com) is the `site` folder: plain files, no build step. The Cloudflare Worker `airship-earth` publishes it on every push to its production branch, `main`. The build command is empty, the root directory is `/`, and the deploy command is:

```
npx wrangler deploy --name airship-earth --assets ./site --compatibility-date 2026-12-31
```

The wiki in `site/wiki` is generated, so don't edit it there. The guides are in `wiki/guides` and the short item notes in `wiki/notes.json`.

- `python wiki/build.py` reads the recipes from the pack installed in the CurseForge app. Run it after changing mods or recipes. It also draws the item icons, which takes about half a minute and needs `pip install pillow numpy`.
- `python wiki/build.py --pages` rebuilds only the guides, and doesn't need the pack.

It stops if a guide names an item or recipe that doesn't exist. Commit `site/wiki` with the change.

The icons are the mod authors' art. If one of them asks for it to be taken down, add the mod to `DRAWN` in `wiki/build.py` and run it again. Its items then get our own simple drawings.

The site says the server is open and links to the pack's CurseForge page, so publish it once the pack is approved and the server is open.
