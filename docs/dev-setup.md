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
| `./gradlew runServer` | Local test server in `run/`. |
| `./gradlew runClient` | Game window logged in as **Tango**. |
| `./gradlew runClientRunner` | Second game window as **Runner1** (own folder `run/runner`). |
| `./gradlew runClient -Pwith_sodium` | Same, with Sodium added (for the Sodium checks). |

## The local server mirrors Hermitcraft

The dev runtime loads the server-relevant mods from Hermitcraft Season 11 (versions pinned in `gradle.properties`):

- **Carpet**: `/player <name> spawn` makes fake players to act as runners (see below).
- **Lithium**: performance mod that touches chunk and entity code; Ghost Camera must work alongside it.
- **Simple Voice Chat** and **Audio Player**: voice chat, and custom audio on discs, note-block heads and goat horns.
- **Freecam** (client only): used during the M0 spike to fly the camera before our own camera exists.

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

## Audio without a microphone

Use Audio Player: upload a sound file and apply it to a music disc or note-block head, then play it near a runner. That produces Simple Voice Chat audio without anyone talking.

## Test map

Target map: the public **Decked Out 2** world from Hermitcraft's Season 9 world download. Download it yourself from the official Hermitcraft site, then copy the world folder to `run/world` (back up first). The server upgrades it to 26.3 on first start.
