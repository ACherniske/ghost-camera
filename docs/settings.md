# Settings

Open them with the button in the list (J), or set a key for "Camera Settings".

Changes count at once. They are kept in `config/ghostcam-client.json`, and saved cameras in `config/ghostcam/cameras`, one file per server or world. A file with a mistake is copied before it is replaced. The box at the top searches all tabs, and every setting tells what it does when you point at it.

"Export" copies all settings to your clipboard as text. "Import" uses the ones on your clipboard and keeps your old ones in `config/ghostcam-client.before-import.json`. "Reset Tab" puts the open tab back to its defaults.

## Camera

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

## Director

| Setting | In the file | Range | Default |
|---|---|---|---|
| Look: the colors of the director's picture; Natural only darkens the corners a little | `look` | `off`, `natural`, `warm`, `cold` or `noir` | `natural` |
| Cinema Bars: black bars above and below the director's picture | `cinemaBars` | on or off | off |
| Brighten Dark: how much the director lifts what is almost black where the player is in the dark | `brightenDark` | 0 (off) to 1 | 0.7 (70%) |
| Camera Motion: how much the director's camera sways, and shakes with hits and explosions | `cameraMotion` | 0 (off) to 2 | 1 (100%) |
| Pace: how long shots last | `pace` | `calm`, `normal` or `fast` | `normal` |
| Follow the Action: the director moves to whichever player has the most going on | `followAction` | on or off | off |

## Shots

Every kind of shot can be turned off, except the chase. The file lists those that are off in `shotsOff`.

## Player and Popups

Player Info (`playerInfo`) turns all of both tabs on or off. All but hearts and pickups need the mod on the server.

| Setting | In the file | Range | Default |
|---|---|---|---|
| Hearts | `hearts` | on or off | on |
| Hearts Shown For: how long they stay after a change; 31 is always, and then hunger stays too | `heartsSeconds` | 1 to 31 seconds | 3 |
| Air and Hunger, when they matter | `airAndHunger` | on or off | on |
| Effects: always, or only when one starts and ends | `effects` | `always`, `brief` or `off` | `brief` |
| Map Preview: the map the player holds, in a corner | `heldMap` | `off`, `upper_left`, `upper_right`, `lower_left` or `lower_right` | `upper_left` |
| Opponent's Health | `opponent` | on or off | off |
| First Person Hotbar | `hotbar` | on or off | on |
| Menu Sounds | `clicks` | on or off | on |
| Low Health Edge | `lowHealthEdge` | on or off | on |
| Effect Edge | `effectEdge` | on or off | on |
| Pickups, Totem, Death Card, Run Timer, Open Chests, Player Name | `pickups`, `totem`, `deathCard`, `runTimer`, `chests`, `playerName` | on or off | on |
| Rare Finds, Big Kills, Broken Tools, Advancements | `rareFinds`, `bigKills`, `tools`, `advancements` | on or off | off |

## Style

`parchment`, `inventory` or `simple`, for each of Chests (`panel`), Popups (`popupStyle`), Death Card (`deathCardStyle`) and Map Preview (`mapStyle`). The big button changes all of them. At first the map is on parchment and the rest looks like the inventory. The Run Timer has its own (`timerStyle`): `sign`, `numbers`, `clock`, `boss_bar`, `counter` or `sculk`. The hanging sign has a wood (`timerWood`): `warped`, `oak`, `spruce`, `birch`, `jungle`, `acacia`, `dark_oak`, `mangrove`, `cherry`, `pale_oak` or `crimson`; at first it is mangrove.

## World

What stands in the world while you set things up. It is hidden while the director films, and with Camera Texts off.

| Setting | In the file | Range | Default |
|---|---|---|---|
| Show Zones: outlines of the zones. Editing is while you mark a box, or a zone whose outlines you turn on in its menu | `showZones` | `off`, `editing` or `always` | `editing` |
| Areas: also outline the areas in a zone | `showAreas` | on or off | on |
| Show Cameras: saved and shared cameras stand in the world, as your own head, looking where they film | `showCameras` | on or off | on |
| Camera Views: lines that show what each camera sees | `cameraViews` | on or off | on |
| Names | `markerNames` | on or off | on |
| Through Walls: lines and names can be seen through walls | `markersThroughWalls` | on or off | on |
| Shown Within | `markerDistance` | 16 to 256 blocks | 128 |
