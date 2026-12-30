# Dev setup

Everything runs locally with one Minecraft account. Dev runs are offline-mode, so the two game windows below can use any names.

## Requirements

- JDK 25 or newer.
- Nothing else: `gradlew` downloads Gradle, Minecraft, Fabric and the test mods.

## Commands (Windows: use `.\gradlew.bat`)

| Command | What it does |
|---|---|
| `./gradlew :26.3:test` | Unit tests for the core logic. |
| `./gradlew :26.3:build` | Builds the mod jar into `versions/26.3/build/libs/`. |
| `./gradlew build` | Builds a jar for every version of Minecraft. |
| `./gradlew :26.3:runGameTest` | Server game tests, without a window. |
| `./gradlew :26.3:runClientGameTest` | Client game tests. Opens a real game window for several minutes; don't click in it. Its clock goes three times as fast; `-PtestSpeed=1` is the normal speed. One test class films every block, mob, effect and so on of the game, but only one in eight of them; before a release add `-PsweepAll` for all, which takes a quarter of an hour more. |
| `./gradlew :26.3:runPackagedGameTest` and `:26.3:runPackagedClientGameTest` | The same tests with the finished jar in a normal game, as GitHub runs them. `-PmodJar=<file>` takes another jar. |
| `./gradlew :26.3:runJoinTest` | A server on its own, a player without the mod and a camera on a bad connection, all three at once. Takes a minute. `-PserverJar=<file>` gives the server another jar than the camera, such as an older release. |
| `./gradlew :26.3:runServer` | Local test server in `run/`. |
| `./gradlew :26.3:runClient` | Game window logged in as **Viewer**. |
| `./gradlew :26.3:runClientRunner` | Second game window as **Runner1** (own folder `run/runner`). |
| `./gradlew :26.3:runClient -Pwith_sodium` | Same, with Sodium added (for the Sodium checks). |

Always name a version for the commands that start a game. Without one, Gradle starts it for all of them.

For most changes the tests on 26.3 are enough. All versions are tested before a release. A client game test that fails on a busy computer may only have had too few pictures: see whether it also does with `-PtestSpeed=1`.

## Versions of Minecraft

One set of sources makes all jars, with [Stonecutter](https://stonecutter.kikugie.dev). The versions are the folders in `versions`, each with its own dependencies.

- The code in `src` is for 26.3, the version named in `stonecutter.gradle`.
- A class or method that only has another name elsewhere is listed at the top of `build.gradle`.
- All other differences are in the code, behind comments such as `//? if >=26.4 {`. The part for other versions is commented out.
- Mixins with `Before263` or `Before261` in their name are only in the jars for versions before that.

To add a version, add it to `settings.gradle`, make its folder and run its `build`, `runPackagedGameTest`, `runPackagedClientGameTest` and `runJoinTest`.

The versions share the worlds in `run`. A world opened in a newer version can't go back, so use a copy to try an older one.

## Mods on the local server

The dev runtime loads mods that are common on servers (versions pinned in `versions/<minecraft>/gradle.properties`):

- **Carpet**: `/player <name> spawn` makes fake players to act as runners (see below).
- **Lithium**: performance mod that touches chunk and entity code; Ghost Camera must work alongside it.
- **Simple Voice Chat** and **Audio Player**: voice chat, and custom audio on discs, note-block heads and goat horns.

Two are missing: Carpet on 26.4.1, where it stops the tests from taking items out of menus, and Audio Player on 1.21.11, which does not find Simple Voice Chat in a dev game.

Don't add Freecam: it hooks the same camera code, so the game refuses to start with both.

## First-time server setup

1. Run `./gradlew :26.3:runServer` once. It stops and asks you to accept the Minecraft EULA.
2. If you agree, set `eula=true` in `run/eula.txt`.
3. In `run/server.properties` set `online-mode=false`, so the dev clients can join. Leave `view-distance` at its default (10).
4. New servers let in only listed players. Put the two dev names in `run/whitelist.json`, with the IDs an offline server gives them:
   ```json
   [
     {"uuid": "1e286f74-5685-31d9-b011-f92f05bdb1aa", "name": "Viewer"},
     {"uuid": "aa5e41a8-65b1-39ed-8f3a-c07ffeb03083", "name": "Runner1"}
   ]
   ```
   Don't use `whitelist add` for them: it stores the ID of the real account with that name.
5. Start the server again, then both clients. They don't join by themselves. In each client: Multiplayer → Direct Connection → `localhost`.
6. Once Viewer has joined, type `op Viewer` in the server console. Before that, it would also store the wrong ID.

## Fake runners (Carpet)

```
/player Bot1 spawn
/player Bot1 move forward
/player Bot1 look at <x> <y> <z>
/player Bot1 stop
/player Bot1 kill
```

Fake players make footstep sounds, press plates and wake spawners like real players, which is what the gameplay-safety checks need.

## `/ghostcam` commands

Players don't need op, except where noted. The server config (`config/ghostcam-server.json`) decides who may create zones and who may view.

| Command | What it does |
|---|---|
| `/ghostcam zone create <id> <from> <to>` | Makes a zone from two corner blocks, in your dimension. You own it. |
| `/ghostcam zone addbox <id> <from> <to>` | Adds a box to your zone. Players viewing it get the new part at once. A zone holds up to 64 boxes. |
| `/ghostcam zone remove <id>` | Removes your zone and ends its views. Op and the console can remove any zone. |
| `/ghostcam zone list` | Lists every zone with its size. |
| `/ghostcam view <x y z>` | Puts the server's camera there, if it is in a zone. Only needed without the mod's own camera: that asks by itself. |
| `/ghostcam view off` | Back to your body. |
| `/ghostcam reload` | Op only: reads the config file again and applies it to active views too. A file with a mistake turns ghost viewing off. |

## Trying ghost view in game

The keys and settings are in the [README](../README.md). The camera asks the server for the zone it is in, so no command is needed to view one.

### Set up

1. Join as Viewer, with op (Carpet's `/player` and `/tp` need it). Pick a flat spot and note its position `X Y Z`.
2. Put a zone around it, about 100 blocks wide. Its corners are `X-50 Y-20 Z-50` and `X+50 Y+40 Z+50`: `/ghostcam zone create test <corner> <corner>`.
3. Keep the spot loaded with a fake runner about 40 blocks from it: `/player Bot1 spawn at <x y z>`. **This matters:** ghost view never loads chunks, so without anyone there you see nothing.
4. Go 500 or more blocks away and stand on solid ground, somewhere safe.
5. Press J, open the Zones tab and choose `test`. Expect the zone within a second or two, and `Zone: test` at the top left.

F6 turns the camera off and ends the view. Your body must still be where you left it.

### Checks without and with Sodium

Do all of these once, then restart the client with `-Pwith_sodium` and do them all again.

| Check | Do | Expect | A wrong result means |
|---|---|---|---|
| E1: far zone visible | Look around the zone, then try to fly past its edge | The whole zone is drawn, with one chunk of ground around it, and the camera stops at the edge | Nothing there: Bot1 isn't keeping it loaded, or the chunks aren't sent. Holes that stay: chunks lost on the way. Holes only with Sodium: it limits what is drawn |
| E3: entities | `/player Bot1 move forward`, then `stop`. Put a mob near the camera and leave it still | Bot1 moves smoothly. The still mob shows within about a second of its chunk | Missing: entities are still chosen from the body. Jerky: updates arrive late |
| E4: sounds and particles | Walk Bot1 past the camera. Then `/particle minecraft:flame <X Y Z> 1 1 1 0 50` | You see the flames if your camera is within 32 blocks. You hear the steps within 16 | No flames: particles are still measured from the body. The command may say nobody saw them; that is on purpose, its answer follows the body |
| E5: spawner stays asleep | Before viewing, place a spawner with a mob in it, 5 blocks from the camera and over 16 from Bot1. View for two minutes | None of its mobs appear | The camera counts as a player: a gameplay bug, stop and report it |
| E5: camera loads nothing | While viewing, run `/player Bot1 kill`, wait a minute, then `/execute if loaded <X Y Z>`. Also `/forceload query` | `Test failed`, and no forced chunks | `Test passed`: something keeps the chunks loaded. Check that no one is near, and that it isn't the world spawn |
| E6: Lithium | Nothing extra: the dev server always loads it | All the checks above pass with it | If one fails, repeat it without Lithium to see which mod is at fault |
| Players far apart | In the zone of E7, press J, choose Bot2 and look at the Players tab again. Then press ] a few times | Every bot in the zone is listed, and ] goes through them all in order of name | Some are missing: players are only sent near the camera |
| E7: memory | Note the memory on the F3 screen before viewing and after two minutes in a zone of 640 by 640 blocks, with four fake runners spread out so most of it is loaded | A clear rise at first, then steady | Still climbing: chunks are not released. Note the numbers; they decide `wholeZoneMaxChunks` |
| Shots | Follow Bot1 with ], go through the modes with B, save two cameras with K and go between them with 1 and 2, with gliding off and on | Smooth pictures, no flash of another place at a cut. In first person Bot1's hands show, and not its head | Note which step, and whether Sodium was on |
| Settings | Change every setting, restart the game, open the settings again | The changes are still there | The file is not written, or not read at the start |

### Checks with other setups

| Check | Do | Expect | A wrong result means |
|---|---|---|---|
| Boat and horse | Sit in a boat on water and turn the camera on. Fly around, hold W and turn it off. Repeat on a tamed, saddled horse | Boat and horse stay where they are, with you on them | They move: the camera's keys reach the vehicle |
| Second client | `./gradlew :26.3:runClientRunner`, and let Runner1 watch Viewer's body while Viewer flies, follows and changes zone. Then Viewer follows Runner1, who sneaks, eats and fights | The body stands still and looks the same way. Runner1's hands do what Runner1 does | The body turns or slides: input or the camera's place leaks to the server |
| Server without the add-on | Run a plain 26.3 server without this mod (own folder, port 25566, `online-mode=false`) and join `localhost:25566` | The camera flies, follows and saves shots near the body. No zones in the list, no errors, no kick | A kick or a network error in the log: something is sent that the server does not know |
| View Distance Fix | Put its jar in `run/mods` and repeat E1 and E3 | Same as without | It changes the same chunk code: note which of the two loses chunks |
| Flashback recording | Put its jar in `run/mods`. Record while you view the far zone, cut between saved cameras and follow a player. Open the replay | The zone's chunks and entities are all there, no jumps or errors at the cuts, the body in its place | Note the result only; whether to fix it is a separate decision |
| Camera inside a replay | Press F6 while the replay plays, and fly | Unknown: both mods change the camera | Note the result, as above |

Take jars out of `run/mods` afterwards: the dev server and Viewer's client share that folder.

## Known limits

- Ghost view never loads chunks. A zone nobody is near is empty.
- Without a view, only what is loaded around your body can be seen. There a server with an idle limit can still kick you while you fly the camera.
- A zone too large to be sent whole (`wholeZoneMaxChunks`) is only sent around the camera, and so are the players in it.
- If you jump from zone to zone quickly on a slow connection, a late refusal of the first can count for the second. Choose the zone again.
- While viewing, an alert tells you that your body was hurt. A second hit replaces the first. With the camera on but no view, a hit that golden hearts take completely gives no alert.
- With `/ghostcam view` and the camera off, your body can sink a little (0.08 blocks) and is put back, as in plain Minecraft.
- In first person, hands stay visible while the target rows a boat.

## After a Minecraft update

`TargetHands` is a copy of Minecraft's `FirstPersonHandsAndItems` that works for any player. Compare the two after every update.

## Audio without a microphone

Use Audio Player: upload a sound file and apply it to a music disc or note-block head, then play it near a runner. That produces Simple Voice Chat audio without anyone talking.

## Test map

Any map works. To use one you have, copy its world folder to `run/world` (back up first). The server upgrades an older world to 26.3 on first start.
