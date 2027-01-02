# Changelog

## 1.1.0

- New places load again. The climate data Earth Platform needs moved to a new server, and Earth Warp Bridge 1.3.0 points it there.
- Towns: claim land together with `/town`. Uses Open Parties and Claims.
- Ship claims: put a Claim Block aboard to protect an airship. Uses Create Aeronautics: Claims.
- Voice chat: talk to players near you. Uses Simple Voice Chat. Press **V** for its settings.
- Earth Warp Bridge 1.3.0: `/town`, `/warpcourse town`, an optional limit on scouting, and no scouting or settling on other people's land. Physics Assemblers, Swivel Bearings, borehead drills and ramming ships can no longer damage claimed land.
- A step-by-step guide takes new players from looking around to a home and a town. `/guide` shows it again. It replaces a page of map credits; `/homestead credits` shows the credits.
- `/homestead set` protects the land around the home at once.
- Servers running Earth Warp Bridge 1.6.0: `/homestead move` changes where `/home` takes you, and `/homestead reset` lets you choose a new home without an operator.
- Players with Earth Warp Bridge 1.7.0: press **J** for a satellite map of where you are. Search, drop a pin, then scout there or set your ship's course. On servers running it, `/whereami` shows your real coordinates.
- Players with Earth Warp Bridge 1.8.0: the map shows names, marks landmarks when you zoom in, and can search everywhere, not only the places Earth Platform knows.
- On the public server, new players fly around unharmed until they set a home. Then they play in survival.
- Land and claimed ships lose their protection after 14 days without anyone from the home or town playing.
- On servers, the spot where everyone arrives can't be claimed or damaged.
- Removed Ore Distribution, which did nothing on Earth. Earth Warp Bridge adds the extra ores. It did change Nether ores, which now generate as in the normal game.
- Removed LittleTiles, CreativeCore and Create: LittleTiles Compat. **Their blocks disappear from existing worlds, so back up first.**
- Iron, zinc, gold, redstone and clay now also generate close to the surface, on flat land and inside mountains. Only land nobody has visited yet changes.
- Lava is back to about its normal depth everywhere, measured from the local ground instead of sea level, and small lava pockets can turn up higher. Most high land had no lava at all.
- Starter recipes for places without trees, sugar cane or sea: bone meal and short grass with wheat seeds make an oak sapling, with dirt a sugar cane, with a water bucket a kelp.
- Settings and a build script for a public server.

## 1.0.0

- First public release.
- Earth Warp Bridge 1.2.0: `/homestead find`, built-in warp recipes, and `/earth random` blocked for non-operators.
