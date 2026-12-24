# Dev setup

Everything runs locally with one Minecraft account. Dev runs are offline-mode, so the two game windows below can use any names.

## Requirements

- JDK 25 or newer (Gradle compiles for Java 25).
- Nothing else: `gradlew` downloads Gradle, Minecraft 26.3, Fabric and the test mods.

## Commands (Windows: use `.\gradlew.bat`)

| Command | What it does |
|---|---|
| `./gradlew test` | Unit tests for the core logic. |
| `./gradlew build` | Builds the mod jar into `build/libs/`. |
| `./gradlew runGameTest` | Server game tests, without a window. |
| `./gradlew runClientGameTest` | Client game tests. Opens a real game window for under a minute; don't click in it. |
| `./gradlew runServer` | Local test server in `run/`. |
| `./gradlew runClient` | Game window logged in as **Tango**. |
| `./gradlew runClientRunner` | Second game window as **Runner1** (own folder `run/runner`). |
| `./gradlew runClient -Pwith_sodium` | Same, with Sodium added (for the Sodium checks). |

## The local server mirrors Hermitcraft

The dev runtime loads the server-relevant mods from Hermitcraft Season 11 (versions pinned in `gradle.properties`):

- **Carpet**: `/player <name> spawn` makes fake players to act as runners (see below).
- **Lithium**: performance mod that touches chunk and entity code; Ghost Camera must work alongside it.
- **Simple Voice Chat** and **Audio Player**: voice chat, and custom audio on discs, note-block heads and goat horns.

Don't add Freecam: it hooks the same camera code, so the game refuses to start with both.

## First-time server setup

1. Run `./gradlew runServer` once. It stops and asks you to accept the Minecraft EULA.
2. If you agree, set `eula=true` in `run/eula.txt`.
3. In `run/server.properties` set `online-mode=false`, so the dev clients can join. Leave `view-distance` at its default (10); Hermitcraft's real value isn't known.
4. Start the server again, then both clients. In each client: Multiplayer → Direct Connection → `localhost`.
5. In the server console, `op Tango`.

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
| `/ghostcam view <x y z>` | Puts the server's camera there, if it is in a zone. |
| `/ghostcam view off` | Back to your body. |
| `/ghostcam reload` | Op only: reads the config file again and applies it to active views too. A file with a mistake turns ghost viewing off. |

## Trying ghost view in game

These checks need the mod's own camera, which has no keys yet, so they wait until it does. The camera only moves the picture on your screen: for now the server's camera stays where `/ghostcam view` put it, and entities, sounds and particles are chosen from that point. Run the command again after flying somewhere else.

### Set up

1. Join as Tango, with op (Carpet's `/player` and `/tp` need it). Pick a flat spot and note its position `X Y Z`.
2. Put a zone around it, about 100 blocks wide. Its corners are `X-50 Y-20 Z-50` and `X+50 Y+40 Z+50`: `/ghostcam zone create test <corner> <corner>`.
3. Keep the spot loaded with a fake runner about 40 blocks from it: `/player Bot1 spawn at <x y z>`. **This matters:** ghost view never loads chunks, so without anyone there you see nothing.
4. Go 500 or more blocks away and stand on solid ground, somewhere safe.
5. `/ghostcam view <X Y Z>`. Expect `Ghost view on in zone test`.
6. Turn on the camera and fly to the spot.

Turn the camera off and run `/ghostcam view off` before you walk again. While viewing, your client may no longer have the ground under your body, so your body may seem to fall or jump back. That is known, and is handled with the client (Plan 3). Your body on the server must not move or take damage from it.

### Checks

| Check | Do | Expect | A wrong result means |
|---|---|---|---|
| E1: far zone visible | Look around the zone, then go past its edge | The whole zone is drawn, with one chunk of ground around it. Farther out the ground vanishes (only entities stay) and comes back when you return: Minecraft draws nothing from a chunk it does not have. Sodium still draws it | Nothing there: Bot1 isn't keeping it loaded, or the chunks aren't sent. Holes that stay: chunks lost on the way |
| E3: entities | `/player Bot1 move forward`, then `stop`. Put a mob near the camera point and leave it still | Bot1 moves smoothly. The still mob shows within about a second of its chunk | Missing: entities are still chosen from the body. Jerky: updates arrive late |
| E4: sounds and particles | Walk Bot1 past the camera point. Then `/particle minecraft:flame <X Y Z> 1 1 1 0 50` | You see the flames if your camera is within 32 blocks. You hear the steps within 16 | No flames: particles are still measured from the body. The command may say nobody saw them; that is on purpose, its answer follows the body |
| E5: spawner stays asleep | Before viewing, place a spawner with a mob in it, 5 blocks from the camera point and over 16 from Bot1. View for two minutes | None of its mobs appear | The camera counts as a player: a gameplay bug, stop and report it |
| E5: camera loads nothing | While viewing, run `/player Bot1 kill`, wait a minute, then `/execute if loaded <X Y Z>`. Also `/forceload query` | `Test failed`, and no forced chunks | `Test passed`: something keeps the chunks loaded. Check that no one is near, and that it isn't the world spawn |
| E6: Lithium | Nothing extra: the dev server always loads it | All the checks above pass with it | If one fails, repeat it without Lithium to see which mod is at fault |
| E7: memory | Note the memory on the F3 screen before viewing and after two minutes in a zone of 640 by 640 blocks, with four fake runners spread out so most of it is loaded | A clear rise at first, then steady | Still climbing: chunks are not released. Note the numbers; they decide `wholeZoneMaxChunks` |
| E9: Sodium | Restart the client with `-Pwith_sodium` and repeat E1 and E3 | Same as without | Holes or missing far chunks: Sodium limits what is drawn |

Known: a jukebox started anywhere in the zone shows "Now playing" on your screen, however far it is from the camera.

## Audio without a microphone

Use Audio Player: upload a sound file and apply it to a music disc or note-block head, then play it near a runner. That produces Simple Voice Chat audio without anyone talking.

## Test map

Target map: the public **Decked Out 2** world from Hermitcraft's Season 9 world download. Download it yourself from the official Hermitcraft site, then copy the world folder to `run/world` (back up first). The server upgrades it to 26.3 on first start.
