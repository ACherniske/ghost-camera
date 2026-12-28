# ghost-camera

A free camera for Minecraft 26.3 (Fabric), made for filming runs in minigame maps. Your body stays where it is and is never moved by the camera.

With the mod on the server too, players can make **zones**. The camera can go to a zone from any distance in the same dimension, without loading chunks, waking spawners or being heard. On a server without it, the camera still works around your body.

The mod is not finished. To build or test it, see [docs/dev-setup.md](docs/dev-setup.md).

## Keys

All but 1 to 9 can be changed under "Ghost Camera" in Controls. Those nine are Minecraft's hotbar keys and change with them.

| Key | What it does |
|---|---|
| F6 | Camera on or off |
| J | The list of players, cameras, zones and mobs to go to, with a tab for each; also opens the settings. Mobs can be filtered: Hostile, Passive, Named, and Stays for those that can't despawn (needs the mod on the server) |
| ] and [ | Follow the next or previous player |
| B | How a target is followed: chase, orbit, look at, first person |
| K | Save this shot as a camera. "Edit" next to it in the list changes its name, key, field of view and shot, or shares it in a zone |
| 1 to 9 | Go to that saved camera, while the camera is on |
| *not set* | Clean View: hides the mod's texts until you press it again, except short messages such as "Saved as camera 1" |
| *not set* | Camera Settings |
| G | Director on or off (see below) |
| , | Director: hold this shot, until you press it again, ask for the next shot or change the player |
| . | Director: next shot, of another kind |
| Y | Director: follow the action, on or off (see below) |
| I | Director: no first person, except where no other shot has room; the same as First Person under Shots in the settings |
| U | Mark a corner of a zone (see below) |

You fly with your normal movement keys: jump is up, sneak is down, sprint is three times as fast. The wheel changes the speed, or the distance to a target in chase and orbit. Moving ends following, except in look at.

**Director** (G): films whoever you follow by itself, or the first player in view. It cuts between chase, side and orbit shots, your saved cameras and first person, and faster when a hostile mob comes close or the player is hurt; then it sometimes shows the view of a mob that really comes, or runs ahead of the player and looks back at both. A mob that sneaks up on a player who looks away or into a chest gets a shot that shows both. `[` and `]` change whom it films. Flying, or the follow mode key, gives you the camera back; the mouse and the wheel do nothing until then.

The director also uses the lens: wide for a chase, tight for a fight, and slowly closer when all is calm. It leaves room ahead of a runner, follows round corners on the way the player came, has its own shot for stairs, and finds a camera place in a big room by itself. It shows what the player picks up, a mob the player has just seen, and draws back slowly when the player dies. As soon as nothing of the player is in the picture, it cuts.

**Follow the action** (Y): with several players, the director moves by itself to whoever is hunted, hurt, fighting or has found something, and leaves whoever only stands about. It stays with everybody for at least 8 seconds, or 5 if somebody else is in danger, and for 20 with a player you chose with `[` or `]`. It never leaves a shot that you hold. It only knows players that are near enough to the camera to be loaded.

**Zones without commands**: press U at two opposite corners (the block the camera is in, or without the camera the one you look at); the box is outlined. Then the list (J) under Zones offers "New zone from the marked box". "Edit" next to a zone you own is for everything else, in tabs: name, boxes, shared cameras, areas, who may view it, owners and the voice chat group viewers may hear. Shared cameras are in everybody's list and used by the director, those of the area the player is in first. Admins may edit every zone.

**Run timer**: in the zone's "Edit" under General, "Run timer" times runs through the whole zone. If a lobby or a hall is in the zone too, make every room an area instead and say "Part of the timed run: yes" in each. The clock starts when the filmed player goes into the first one, goes on from room to room, and stops when they are out of all of them for 3 seconds, or die. Whoever comes back within 10 seconds goes on with the same run. The time does not count those last seconds outside.

## Settings

Changes count at once. They are kept in `config/ghostcam-client.json`, and saved cameras in `config/ghostcam/cameras`, one file per server or world. A file with a mistake is copied before it is replaced. The box at the top searches all tabs, and every setting tells what it does when you point at it.

"Export" copies all settings to your clipboard as text. "Import" uses the ones on your clipboard and keeps your old ones in `config/ghostcam-client.before-import.json`. "Reset Tab" puts the open tab back to its defaults.

**Camera**

| Setting | In the file | Range | Default |
|---|---|---|---|
| Start Speed: how fast you fly until you use the wheel | `startSpeed` | 1 to 100 blocks a second | 10 |
| Follow Distance: how far from a target you are until you use the wheel | `followDistance` | 2 to 32 blocks | 5 |
| Glide to Cameras: move to a saved camera instead of cutting to it | `glide` | on or off | off |
| Glide Time | `glideSeconds` | 0.5 to 10 seconds | 1.5 |
| Smoothing: how softly the camera flies and follows, except in first person | `smoothing` | 0 (off) to 3 | 1 (100%) |
| Sound From: sounds and voice chat as the followed player gets them, or those around the camera. The player's need the mod on the server, and Simple Voice Chat for the voices | `hearTarget` | on (Player) or off (Camera) | on |
| Camera Texts: the lines at the upper left; the Clean View key changes this too | `cameraTexts` | on or off | on |
| Body Hurt Warning | `bodyHurt` | on or off | on |

**Director**

| Setting | In the file | Range | Default |
|---|---|---|---|
| Look: the colors of the director's picture; Natural only darkens the corners a little | `look` | `off`, `natural`, `warm`, `cold` or `noir` | `natural` |
| Cinema Bars: black bars above and below the director's picture | `cinemaBars` | on or off | off |
| Brighten Dark: how much the director lifts what is almost black where the player is in the dark | `brightenDark` | 0 (off) to 1 | 0.7 (70%) |
| Camera Motion: how much the director's camera sways, and shakes with hits and explosions | `cameraMotion` | 0 (off) to 2 | 1 (100%) |
| Pace: how long shots last | `pace` | `calm`, `normal` or `fast` | `normal` |
| Follow the Action: the director moves to whichever player has the most going on | `followAction` | on or off | off |

**Shots**: every kind of shot can be turned off, except the chase. The file lists those that are off in `shotsOff`.

**Player** and **Popups**: Player Info (`playerInfo`) turns all of both tabs on or off. All but hearts and pickups need the mod on the server.

| Setting | In the file | Range | Default |
|---|---|---|---|
| Hearts | `hearts` | on or off | on |
| Hearts Shown For: how long they stay after a change; 31 is always, and then hunger stays too | `heartsSeconds` | 1 to 31 seconds | 4 |
| Air and Hunger, when they matter | `airAndHunger` | on or off | on |
| Effects: always, or only when one starts and ends | `effects` | `always`, `brief` or `off` | `always` |
| Map Preview: the map the player holds, in a corner | `heldMap` | `off`, `upper_left`, `upper_right`, `lower_left` or `lower_right` | `off` |
| Opponent's Health | `opponent` | on or off | off |
| First Person Hotbar | `hotbar` | on or off | on |
| Menu Sounds | `clicks` | on or off | on |
| Low Health Edge | `lowHealthEdge` | on or off | on |
| Effect Edge | `effectEdge` | on or off | on |
| Rare Finds, Pickups, Big Kills, Broken Tools, Totem, Advancements, Death Card, Run Timer, Open Chests, Player Name | `rareFinds`, `pickups`, `bigKills`, `tools`, `totem`, `advancements`, `deathCard`, `runTimer`, `chests`, `playerName` | on or off | on |

**Style**: `parchment`, `inventory` or `simple`, for each of Chests (`panel`), Popups (`popupStyle`), Death Card (`deathCardStyle`) and Map Preview (`mapStyle`). The big button changes all of them. The Run Timer has its own (`timerStyle`): `sign`, `numbers`, `clock`, `boss_bar`, `counter` or `sculk`. The hanging sign has a wood (`timerWood`): `warped`, `oak`, `spruce`, `birch`, `jungle`, `acacia`, `dark_oak`, `mangrove`, `cherry`, `pale_oak` or `crimson`.

**World**: what stands in the world while you set things up. It is hidden while the director films, and with Camera Texts off.

| Setting | In the file | Range | Default |
|---|---|---|---|
| Show Zones: outlines of the zones. Editing is while you mark a box, or a zone whose outlines you turn on in its menu | `showZones` | `off`, `editing` or `always` | `editing` |
| Areas: also outline the areas in a zone | `showAreas` | on or off | on |
| Show Cameras: saved and shared cameras stand in the world, as your own head, looking where they film | `showCameras` | on or off | off |
| Camera Views: lines that show what each camera sees | `cameraViews` | on or off | on |
| Names | `markerNames` | on or off | on |
| Through Walls: lines and names can be seen through walls | `markersThroughWalls` | on or off | off |
| Shown Within | `markerDistance` | 16 to 256 blocks | 128 |

During a glide the mouse does nothing. A movement key takes over.

A glide becomes a cut when the way there goes into, out of or across a zone, or too far from your body.
