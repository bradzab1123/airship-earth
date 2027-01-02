**Summary:** Set a course for any real place on Earth and warp your airship there. Adds /warpcourse, /homestead and /home.

# Earth Warp Bridge

Set a course for any real place on Earth, then warp your airship there.

This mod connects **Earth Platform** (a 1:1 scale Earth) with **Create: AeroWarptics** (airship warping), and adds a fair way for survival players to choose a home.

## Warp to real places

- `/warpcourse <place or lat lon>` sets your Rift Drive's course. It looks up the ground height, so you arrive above it.
- `/warpcourse find <name>` searches towns, mountains and landmarks.
- **Satellite map** (1.7.0): press **J** to see where you are on real satellite pictures. Drag, zoom or search, drop a pin, then scout there or set your ship's course with one click. Players need the mod themselves for the map. The pictures are downloaded from EOX (the whole world, about 10 m per pixel) and the USGS (the United States, much sharper) as you look around.
- **Names and landmarks on the map** (1.8.0): countries, towns, mountains and rivers are named, and zooming in marks landmarks you can click. If the search box doesn't know a place, choose **Search everywhere**. The **Names** button turns names and landmarks off.
- While the map is open, your computer contacts these services directly: EOX and the USGS for the pictures, EOX for the names, Wikipedia for landmarks near the spot you're viewing, and Wikipedia and Photon for what you type when you choose **Search everywhere**.
- `/whereami` (1.7.0) shows your real coordinates, the nearest town and a link to that spot in Google's satellite view.
- **Signs work too.** Write a place on a sign aboard your ship, then sneak + right-click it.

## Choose a home

- `/homestead find <name>` searches for a place.
- `/homestead scout <place>` takes you there to look around.
- `/homestead set [name]` locks in your home and spawn point. Scouting then turns off.
- `/homestead move` (1.6.0) changes where `/home` takes you. `/homestead reset` (1.6.0) gives up your home so you can choose again.
- `/home` brings you back after standing still for 5 seconds, with a 15 minute cooldown.

## Towns

With **Open Parties and Claims** installed, players can found towns.

- `/town create <name>` claims the land around you. Friends you invite can build there.
- `/town open` lets strangers join as newcomers, who can't build until you run `/town trust <player>`.
- `/town show` puts your town on `/town list`, so others can set a course with `/warpcourse town <name>`.
- `/homestead set` protects the land around a new home. A step-by-step guide leads new players there.
- Ships lose their protection when their owner's party has been away as long as Open Parties and Claims lets land stand.
- Physics Assemblers, Swivel Bearings, borehead drills and ramming ships can't damage claimed land.

## For servers

- `scoutLimit` in `config/earthwarpbridge-common.toml` limits scouting trips. It is unlimited by default.
- `resetCooldownHours` (1.6.0) in the same file: how long players wait between resets of their own home. There is no wait by default.
- `exploreFirst` in the same file, for dedicated servers: players without a home fly around unharmed, and can't build, fight or take anything, until `/homestead set`. It is off by default.
- `safeTowns` (1.5.0) in the same file: players can't hurt each other on a town's land. It is on by default. Homes that aren't part of a town don't count.

- `/earth goto`, `home`, `sethome`, `delhome`, `tp` and `random` are blocked for non-operators, so players can't teleport out of danger.
- `/homestead reset <player>` lets an operator clear someone else's home.
- **Simple Voice Chat on one port** (1.4.0): with `port=-1` in `config/voicechat/voicechat-server.properties`, voice chat shares the game's UDP port with Sable, for hosts that only open one.
- Players can join a server without this mod. They only need it for the satellite map.

For single player, install it in your own game.

## Changed recipes

This mod changes some AeroWarptics recipes so a Rift Drive can be built before reaching the End:

- **Rift lens** uses an ender pearl instead of end stone powder, so you don't need the End first.
- **Warp anchor** uses a compass instead of a lodestone.
- **Rift plotter** no longer needs a relic armillary, folded warp crystals, opened rift lenses or rift casing.
- 16 other items, including all the Rift Drives, use AeroWarptics' own optional "classic" recipes.

## Requirements

- Minecraft 1.21.1 with NeoForge
- Earth Platform
- Create: AeroWarptics 1.4 or newer, and the mods it needs

## Licence and credits

The code is MIT. The recipes are adapted from Create: AeroWarptics by IceConchy and are shared under CC BY-NC-SA 4.0. The code that shares the UDP port comes from [voicechat-aeronautics-fix](https://github.com/AlphaSuckss/voicechat-aeronautics-fix) by AlphaSucks (MIT). Satellite pictures: [EOxCloudless](https://cloudless.eox.at) by EOX IT Services GmbH (contains modified Copernicus Sentinel data 2016 & 2017), CC BY 4.0, and USDA, USGS The National Map: Orthoimagery. Names on the map: data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, rendering © [EOX](https://maps.eox.at/#data) and [MapServer](https://github.com/mapserver/basemaps). Landmarks: [Wikipedia](https://en.wikipedia.org), CC BY-SA 4.0. Wider search: Wikipedia and [Photon](https://photon.komoot.io). This is an unofficial add-on, not affiliated with the authors of those mods.
