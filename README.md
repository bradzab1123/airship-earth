# Airship Earth

![Pack icon](modpack/listing/icon.png)

A Create modpack: build airships, then warp them to real places on a 1:1 scale Earth. Minecraft 1.21.1, NeoForge.

- [Play](#play)
- [Host a server with Docker](#host-a-server-with-docker)
- [Run a public server](public-server/README.md)
- [Commands](#commands)
- [Your first Rift Drive](#your-first-rift-drive)
- [Build it yourself](#build-it-yourself)

## Play

1. Install the [CurseForge app](https://www.curseforge.com/download/app). Other launchers have trouble, because Create Aeronautics doesn't allow third-party downloads.
2. Download the pack zip from this repository's **Releases** page.
3. In the app, open Minecraft > **Create Custom Profile** > **import**, and pick the zip.
4. Give the game 8 GB of memory, then play.

For single player, create a world with the **Earth** world type. To join a server, add its address under Multiplayer.

Shaders are included but off. Press **K** to turn them on.

## Host a server with Docker

### What you need

- [Docker](https://docs.docker.com/get-docker/) with Compose
- 8 GB of memory or more on the machine (the server uses up to 5 GB plus Java's overhead)
- An internet connection while people explore, because terrain is downloaded as they travel
- A free CurseForge API key, which the server uses to download the mods

### Set it up

1. Download this repository with `git clone`, or **Code > Download ZIP**, and open a terminal in its folder.
2. Copy `.env.example` to a new file named `.env`.
3. Get an API key at [console.curseforge.com](https://console.curseforge.com) under **API Keys**. Paste it into `.env` between the single quotes. Keep the key private.
4. Read the [Minecraft EULA](https://aka.ms/MinecraftEULA). If you accept it, set `EULA=TRUE` in `.env`.
5. Put your Minecraft username in `OPS` to be an operator.
6. Start the server:

   ```
   docker compose up -d
   ```

7. Watch the first start. It downloads every mod and takes several minutes. It is ready when a line says `Done`.

   ```
   docker compose logs -f
   ```

Join from the same computer at `localhost`, or from your network at that computer's local IP address.

### Let friends join over the internet

Forward port 25565, TCP and UDP, and port 24454, UDP, for voice chat, on your router to the computer running Docker, then give friends your public IP address. Anyone with the address can try to join, so set `ENABLE_WHITELIST=true` and list usernames in `WHITELIST`.

Friends need the same pack version as the server.

### Everyday jobs

| Job | Command |
|---|---|
| Stop | `docker compose down` |
| Start | `docker compose up -d` |
| Restart after editing `.env` | `docker compose up -d` |
| Run a server command | `docker compose exec minecraft rcon-cli` |
| See the log | `docker compose logs -f` |

**Back up:** stop the server and copy the `data` folder. The world is in `data/earth`.

**Update:** back up, get the new version of this repository, then run `docker compose up -d`. Players must update their pack too.

**Change settings:** edit files in `data/config`, then run `docker compose restart`. A setting you edit there is kept unless an update to this repository brings a newer copy of the same file.

**Start a new world:** stop the server and move `data/earth` somewhere else. The Earth world type only applies to a new world.

### If something goes wrong

- **It stops right away asking for a variable:** `EULA` or `CF_API_KEY` is missing from `.env`.
- **Mod downloads are refused:** check the API key, and that it is inside single quotes.
- **It runs out of memory:** raise `MEMORY` in `.env`, if the machine has room.
- **Players are told their mods don't match:** their pack version differs from the server's.
- **Permission errors in `data` on Linux:** the server runs as user 1000. Run `sudo chown -R 1000:1000 data`.
- **Terrain is slow the first time:** that is normal. Explored places load from disk afterwards.

## Commands

| Command | What it does |
|---|---|
| `/homestead find <name>` | Search towns, mountains and landmarks |
| `/homestead scout <place or lat lon>` | Visit a place before choosing a home |
| `/homestead set [name]` | Lock in your home and spawn point. Scouting then turns off |
| `/homestead move [name]` | Make `/home` bring you to where you stand now. Land you already have stays yours |
| `/homestead reset` | Give up your home and choose again. It tells you what you lose and asks you to confirm |
| `/homestead status` | Show your home and cooldown |
| `/guide`, `/guide off` | Show the step-by-step guide for new players again, or turn it off |
| `/homestead credits` | Show who made the map data |
| `/home` | Return home (5 second wait, 15 minute cooldown) |
| **J** | Open the satellite map: see names and landmarks, search, drop a pin, then scout there or set your ship's course |
| `/whereami` | Show your real coordinates, the nearest town and a Google satellite link |
| `/warpcourse <place or lat lon>` | Set your airship's Rift Drive course |
| `/warpcourse find <name>` | Search for a destination |
| `/homestead reset <player>` | Operators: reset someone else's home |

You can also write a place on a sign aboard your airship and sneak + right-click it.

### Towns

A town is land you own together. Only full members can build or open things on it.

| Command | What it does |
|---|---|
| `/town create <name>` | Found a town where you stand and claim 3x3 chunks |
| `/town claim [radius]`, `/town unclaim [radius]` | Protect more land, or release it |
| `/oparties member invite <player>` | Invite a friend, who can build as soon as they accept |
| `/town open`, `/town close` | Let strangers join as newcomers, or stop |
| `/town trust <player>`, `/town remove <player>` | Let a newcomer build, or send them away |
| `/town show`, `/town hide` | Put the town on the public list, or take it off |
| `/town list`, `/town info [town]` | See listed towns |
| `/town join <town>`, `/town leave` | Join an open town as a newcomer, or leave |
| `/town move`, `/town rename <name>` | Change where visitors arrive, or the name |
| `/warpcourse town <town>`, `/homestead scout town <town>` | Travel to a listed town |

A home protects the 3x3 chunks around it as soon as you set it, with or without a town. **If nobody from a home or town plays for 14 days, its land and ships lose their protection**, and anyone can take them.

New towns are hidden and closed. **Ships need their own protection:** put a Claim Block aboard an assembled ship, use it, and activate the claim.

## Your first Rift Drive

The Rift Drive is what warps your airship. You need the Nether for it, but not the End. Every recipe is in JEI in game: hover over an item and press **R** to see how it's made, or **U** to see what it's used in.

1. **Warp dust:** heated mixing, 2 amethyst shards + 1 ender pearl. Makes 2.
2. **Warp crystal:** blow air through soul fire onto warp dust (Create's haunting) to get a warp shard, then press the shard.
3. **Stabiliser ring:** 4 brass sheets, 3 warp crystals and 1 cogwheel.
4. **Rift lens:** heated compacting, 2 amethyst shards + 1 glass + 1 ender pearl.
5. **Rift core:** heated mixing, 1 precision mechanism + 2 electron tubes + 2 brass ingots + 2 warp crystals.
6. **Mk I Rift Drive:** 4 brass casings, 2 stabiliser rings, 1 rift lens, 1 rift core and 1 shaft.

In total that takes 10 amethyst shards and 5 ender pearls, plus the Create parts.

The Mk I can already reach anywhere on Earth. Higher tiers charge and cool down faster.

### Changed from normal AeroWarptics

- **Rift lens** uses an ender pearl instead of end stone powder, so you don't need the End first.
- **Warp anchor** uses a compass instead of a lodestone.
- **Rift plotter** no longer needs a relic armillary, folded warp crystals, opened rift lenses or rift casing.
- 16 other items, including all the Rift Drives, use AeroWarptics' own optional "classic" recipes.

## Build it yourself

- `python modpack/build.py` makes the pack zip in `modpack/dist/`.
- `python earth-warp-bridge/build.py` rebuilds the mod. It needs JDK 21 (set `JAVA_HOME_21` to its folder) and an installed copy of the pack in the CurseForge app. Set the `INSTANCE` environment variable to the profile's folder if it isn't named "Airship Earth". The new jar goes in `server-mods/`.
- `python wiki/build.py` rebuilds the wiki on the website, in `site/wiki`. It also needs the installed pack.
- [RELEASING.md](RELEASING.md) covers publishing and updating.

## Licence and credits

The code here is [MIT](LICENSE). The warp recipes are adapted from [Create: AeroWarptics](https://www.curseforge.com/minecraft/mc-mods/create-aerowarptics) by IceConchy under CC BY-NC-SA 4.0. The code that lets voice chat share the game's port comes from [voicechat-aeronautics-fix](https://github.com/AlphaSuckss/voicechat-aeronautics-fix) by AlphaSucks (MIT). Other mods are downloaded from CurseForge and Modrinth and belong to their authors. The item icons in `site/wiki/icons` are pictures of Minecraft's and the mods' own art. They belong to Mojang and the mods' authors and aren't covered by the MIT licence. The server runs on [itzg/minecraft-server](https://github.com/itzg/docker-minecraft-server).

Not affiliated with Mojang, Microsoft, or the authors of the mods.
