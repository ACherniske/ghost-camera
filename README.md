<p align="center">
  <img src="docs/images/banner.png" alt="Ghost Camera" width="100%">
</p>

<p align="center">
  <b>A camera crew for Minecraft.</b><br>
  Fly free, follow players, or let the director film the run by itself.
</p>

<p align="center">
  <img src="https://img.shields.io/badge/Minecraft-1.21.11_|_26.1_to_26.4-62b47a" alt="Minecraft 1.21.11 and 26.1 to 26.4">
  <img src="https://img.shields.io/badge/loader-Fabric-dbd0b4" alt="Fabric">
  <img src="https://img.shields.io/badge/Java-21_|_25-e76f00" alt="Java 21 or 25">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-23b3b6" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/status-in_development-e0a33c" alt="In development">
</p>

<p align="center">
  <img src="docs/images/director.webp" alt="The director films a player on the way home from a mine" width="600">
</p>

Ghost Camera is made for filming runs in minigame maps. Your body stays where it is and is never moved by the camera.

> [!NOTE]
> The mod is not finished and has no release yet. You can [build it yourself](#install).

## The director

Press **G** and it films whoever you follow. It cuts between chases, side shots, fly-bys, close-ups, your own saved cameras and first person. It leads a runner, follows them round corners, and cuts in when they open a chest.

When a mob comes close, it shows you the mob. Want to keep a shot, or get another? One key each.

## See what the player sees

<img src="docs/images/panels.webp" alt="A panel shows the chest the player has open" width="600">

Open a chest and its contents show up next to the player. It works for the inventory, crafting, anvils, enchanting, brewing, villagers, beacons, books and more. Three looks: like Minecraft's own inventory, parchment and simple. The map a player holds can be shown too.

<img src="docs/images/totem.webp" alt="A ravager attacks: the hearts drop, the totem goes off, then the death card" width="600">

Hearts, effects, rare finds, broken tools, totems and deaths each have their own popup, and each can be turned on or off.

## Time the run

<img src="docs/images/timer.webp" alt="A hanging sign counts the time of a run through a mine" width="600">

Mark a map as a **zone** and the clock starts when the player goes in. It has six looks; the hanging sign comes in eleven woods.

With the mod on the server, the camera can go to a zone from any distance in the same dimension. It doesn't load chunks, wake spawners or make a sound.

## Install

You need Minecraft 1.21.11, 26.1, 26.2, 26.3 or 26.4, [Fabric Loader](https://fabricmc.net/use/) 0.20.1 or newer, [Fabric API](https://modrinth.com/mod/fabric-api) and the Java your Minecraft uses (21 for 1.21.11, 25 for the others). It can't run together with Freecam.

1. Get the code and run `./gradlew :26.3:build` (on Windows `.\gradlew.bat :26.3:build`). For another Minecraft, use the name of its folder in `versions`.
2. Put `ghostcam-<version>+<minecraft>.jar` from `versions/26.3/build/libs` in your `mods` folder.
3. Put it on the server too, if you can:

| | Only on your side | On the server too |
|---|---|---|
| Free camera, following, director | Yes, near your body | Yes, and in zones from far away |
| Hearts and pickups | Yes | Yes |
| Panels, other popups, run timer | No | Yes |
| Hear what the player hears | No | Yes, and voices with Simple Voice Chat |

## Main keys

| Key | What it does |
|---|---|
| **F6** | Camera on or off |
| **G** | Director on or off |
| **J** | Go to a player, camera, zone or mob; also opens the settings |
| **[** and **]** | Previous or next player |
| **B** | Chase, orbit, look at or first person |
| **K** | Save this shot as a camera; **1** to **9** go to it |

## More

- [All controls](docs/controls.md): every key, how the director works, zones and the run timer
- [All settings](docs/settings.md)
- [Development](docs/dev-setup.md): build it, run the tests, set up a test server

## License

[MIT](LICENSE). Ghost Camera is not an official Minecraft product and is not approved by or associated with Mojang or Microsoft.
