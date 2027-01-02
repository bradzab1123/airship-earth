# The public server

A server anyone can join, where towns protect their land, ships can be claimed, and damage can be rolled back. It uses the normal pack plus one server-only mod, so players need nothing extra.

- [What protects players](#what-protects-players)
- [Put it on a rented server](#put-it-on-a-rented-server)
- [Moderating](#moderating)
- [Settings worth knowing](#settings-worth-knowing)

## What protects players

| Threat | Protection |
|---|---|
| Breaking, placing or opening things in a town | Land claims. Only full members of the town can |
| Strangers who join an open town | They start as newcomers, who can't build or open anything until `/town trust` |
| Explosions, fire, water and Create machines from outside a town | Land claims |
| Lifting blocks out of a town, unpacking a ship onto a town, ship-mounted drills, ramming, and working its levers, ropes and glue | Earth Warp Bridge |
| Stealing or breaking a ship | A **Claim Block** aboard, activated by its owner |
| Wrecking or claiming the spot where everyone arrives | A server claim, made when the first new player lands |
| Dead houses holding a landmark | After 14 days without anyone from the home or town playing, its land and ships lose protection. The buildings stay until someone takes them |
| Damage on unclaimed land | Moderators roll it back |
| Fighting in a town | Earth Warp Bridge. Players can't hurt each other on a town's land, or shoot into or out of it |
| Fighting anywhere else | Nothing. PvP is on, also at a home that isn't part of a town |

**A ship without an active Claim Block isn't protected, even when it is parked in its owner's town.** Tell players this early.

## Put it on a rented server

You need a host that lets you install NeoForge and upload files. Plan for 16 GB of memory.

1. Build the upload zip on your own computer. It takes the mods from your CurseForge profile.

   ```
   python modpack/friends.py "path/to/earthplatform-combined-90.jar"
   python public-server/build.py
   ```

2. In the host's panel, install **NeoForge 21.1.267** for Minecraft **1.21.1** with **Java 21**. Don't start it yet. If it has already started once, delete the `world` folder.
3. Upload `public-server/dist/airship-earth-server.zip` to the server's main folder and unpack it there. Let it replace `server.properties`.
4. Check that the panel didn't change `level-type`, `level-name` or `allow-flight` in `server.properties`.
5. Start the server. It is ready when the log says `Done`.
6. In the console, run `op <your name>`, then `op` each moderator.
7. Ask the host to open **UDP** as well as TCP on the game port. Sable sends ship movement over UDP, and voice chat uses the same port.
8. Turn on the host's daily backups. Rollbacks don't replace them.

The zip holds other people's mods. Upload it to your server, but don't publish it.

### On GhostCap

The same steps, with the names its panel uses:

1. Choose the **New York** location.
2. Click the version chip at the top of the server's page. Pick **NeoForge**, **Delete and reinstall**, then 1.21.1. If it lets you choose the NeoForge build, take 21.1.267. This erases the server, so only do it on a new one.
3. **Stop** the server. In **Settings > Advanced**, check that **Java Version** is Automatic or 21.
4. In **Files**, delete the `world` folder if there is one.
5. Upload `airship-earth-server.zip` over **SFTP** to the server's home folder. In **Files**, open its menu and click **Extract**. Delete the zip afterwards.
6. Carry on from step 4 above.

Don't use the panel's **Modpacks** page for this server. It deletes every file, the world included, and the pack alone lacks the rollback mod and the public server's settings.

To try the same folder at home first, run `EULA=TRUE docker compose -f public-server/docker-compose.yml up -d`, if you accept the [Minecraft EULA](https://aka.ms/MinecraftEULA). Its world stays in `public-server/dist/test-data`. To run a server command, use `docker exec -u 1000 airship-earth-public-test mc-send-to-console list`, with your command in place of `list`. To watch the log, run `docker logs -f airship-earth-public-test`. `docker stop airship-earth-public-test` saves the world first.

## Moderating

Moderators are operators at level 3. They can kick, ban, roll back and enter any claim. Only the host's console can stop the server.

**Find out who did it.** Run `/cl inspect`, then click a block or the space where it was. Run it again to turn it off.

**Look before you roll back.** `/cl rollback preview` takes the same options and changes nothing.

| Job | Command |
|---|---|
| Undo everything one player did nearby in the last 2 hours | `/cl rollback u:<player> t:2h r:50` |
| Put back what they took from chests | `/cl rollback u:<player> t:2h r:50 a:container` |
| Undo explosions nearby | `/cl rollback t:30m r:50 a:explosion` |
| Undo a rollback | `/cl restore` with the same options |
| See what one player did | `/cl lookup u:<player> t:1d r:50` |
| Work inside someone's claim | `/oclaims admin-mode`, and again to turn it off |
| Remove an abusive town name | `/town delete <town>` (its party and claims stay) |
| Reset a player's home before their own wait is over | `/homestead reset <player>` |

- Stand close to the damage. Only loaded places can be rolled back.
- Restoring a chest doesn't remove the items the thief still has.
- A rollback can't rebuild a ship. That is why ships need a Claim Block.
- After `/oparties transfer`, the town's land moves to the new mayor within 5 seconds.
- Absence only counts while the server runs, and is checked every 6 hours for land.
- A member's own home outside the town's land follows that member's absence, not the town's.
- Chat and commands are logged. Tell players so in your rules.

## Settings worth knowing

`openpartiesandclaims-server.toml` and `aeroclaims-server.toml` are in `modpack/overrides/config`, because the pack uses them too. The rest are in `public-server`. Rebuild and upload again after changing one, or edit it on the server and restart.

| Setting | File | Value |
|---|---|---|
| Land per town | `openpartiesandclaims-server.toml` | 500 chunks, plus 100 per member |
| Land, towns and ships released after absence | `openpartiesandclaims-server.toml` | 14 days (336 hours, set twice: `partyExpirationTime` and `playerClaimsExpirationTime`) |
| Largest town | `openpartiesandclaims-server.toml` | 64 members (`maxPartyMembers`, the mod's default) |
| Free scouting trips before settling | `earthwarpbridge-common.toml` | 10 |
| Wait between resets of your own home | `earthwarpbridge-common.toml` | 24 hours (`resetCooldownHours`). Needs Earth Warp Bridge 1.6.0 or newer |
| Players without a home fly unharmed, and can't build, fight or take anything | `earthwarpbridge-common.toml` | `exploreFirst = true` |
| Players can't hurt each other on a town's land | `earthwarpbridge-common.toml` | `safeTowns = true`. Needs Earth Warp Bridge 1.5.0 or newer |
| Largest ship | `simulated-server.toml` | 16,000 blocks |
| Voice chat port | `voicechat/voicechat-server.properties` | `-1`, the game's own port. Needs Earth Warp Bridge 1.4.0 or newer |
| How far voices carry | `voicechat/voicechat-server.properties` | 48 blocks (`max_voice_distance`, the mod's default) |
| Players at once | `server.properties` | 10. Raise it to 30 once it runs well |

Leave `forceloadEnable` in `aeroclaims-server.toml` off. A ship with a Rift Drive that is kept loaded with nobody near moves to about double its real position on Earth.
