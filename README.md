# ghost-camera

A free camera for Minecraft 26.3 (Fabric), made for filming runs in minigame maps. Your body stays where it is and is never moved by the camera.

With the mod on the server too, players can make **zones**. The camera can go to a zone from any distance in the same dimension, without loading chunks, waking spawners or being heard. On a server without it, the camera still works around your body.

The mod is not finished. To build or test it, see [docs/dev-setup.md](docs/dev-setup.md).

## Keys

All but 1 to 9 can be changed under "Ghost Camera" in Controls. Those nine are Minecraft's hotbar keys and change with them.

| Key | What it does |
|---|---|
| F6 | Camera on or off |
| J | The list of players, cameras, zones and mobs to go to, with a tab for each; also opens the settings |
| ] and [ | Follow the next or previous player |
| B | How a target is followed: chase, orbit, look at, first person |
| K | Save this shot as a camera |
| 1 to 9 | Go to that saved camera, while the camera is on |
| *not set* | Clean View: hides the mod's texts, except short messages such as "Saved as camera 1" |
| *not set* | Camera Settings |
| G | Director on or off (see below) |
| , | Director: hold this shot, until you press it again, ask for the next shot or change the player |
| . | Director: next shot, of another kind |
| Y | Director: follow the action, on or off (see below) |
| I | Director: no first person, except where no other shot has room |
| U | Mark a corner of a zone (see below) |

You fly with your normal movement keys: jump is up, sneak is down, sprint is three times as fast. The wheel changes the speed, or the distance to a target in chase and orbit. Moving ends following, except in look at.

**Director** (G): films whoever you follow by itself, or the first player in view. It cuts between chase, side and orbit shots, your saved cameras and first person, and faster when a hostile mob comes close or the player is hurt; then it sometimes shows the view of a mob that really comes, or runs ahead of the player and looks back at both. A mob that sneaks up on a player who looks away or into a chest gets a shot that shows both. `[` and `]` change whom it films. Flying, or the follow mode key, gives you the camera back; the mouse and the wheel do nothing until then.

The director also uses the lens: wide for a chase, tight for a fight, and slowly closer when all is calm. It leaves room ahead of a runner, follows round corners on the way the player came, has its own shot for stairs, and finds a camera place in a big room by itself. It shows what the player picks up, a mob the player has just seen, and draws back slowly when the player dies. As soon as nothing of the player is in the picture, it cuts.

**Follow the action** (Y): with several players, the director moves by itself to whoever is hunted, hurt, fighting or has found something, and leaves whoever only stands about. It stays with everybody for at least 8 seconds, or 5 if somebody else is in danger, and for 20 with a player you chose with `[` or `]`. It never leaves a shot that you hold. It only knows players that are near enough to the camera to be loaded.

**Zones without commands**: press U at two opposite corners (the block the camera is in, or without the camera the one you look at); the box is outlined. Then the list (J) under Zones offers "New zone from the marked box". "Edit" next to a zone you own is for everything else: name, boxes, who may view it, owners, the voice chat group viewers may hear, shared cameras and areas. Shared cameras are in everybody's list and used by the director, those of the area the player is in first. Admins may edit every zone.

**Run timer**: in the zone's "Edit", "Run timer" times runs through the whole zone. If a lobby or a hall is in the zone too, make every room an area instead and say "Part of the timed run: yes" in each. The clock starts when the filmed player goes into the first one, goes on from room to room, and stops when they are out of all of them for 3 seconds, or die. Whoever comes back within 10 seconds goes on with the same run. The time does not count those last seconds outside.

## Settings

Changes count at once. They are kept in `config/ghostcam-client.json`, and saved cameras in `config/ghostcam/cameras`, one file per server or world. A file with a mistake is copied before it is replaced.

| Setting | In the file | Range | Default |
|---|---|---|---|
| Start Speed: how fast you fly until you use the wheel | `startSpeed` | 1 to 100 blocks a second | 10 |
| Glide to Cameras: move to a saved camera instead of cutting to it | `glide` | on or off | off |
| Glide Time | `glideSeconds` | 0.5 to 10 seconds | 1.5 |
| Follow Distance: how far from a target you are until you use the wheel | `followDistance` | 2 to 32 blocks | 5 |
| Smoothing: how softly the camera flies and follows, except in first person | `smoothing` | 0 (off) to 3 | 1 (100%) |
| Hear What the Player Hears: sounds and voice chat as the followed player gets them, instead of those around the camera. Needs the mod on the server, and Simple Voice Chat for the voices | `hearTarget` | on or off | on |
| Camera Motion: how much the director's camera sways, and shakes with hits and explosions | `cameraMotion` | 0 (off) to 2 | 1 (100%) |
| Player Info: hearts when the player is hurt, their effects, the chest they have open, a notice for a rare find, a breaking tool, a big kill or an advancement, the time of a timed run, and in first person their hotbar. All but the hearts need the mod on the server, and the player's own inventory cannot be shown | `playerInfo` | on or off | on |
| Cinema Bars: black bars above and below the director's picture | `cinemaBars` | on or off | off |
| Look: the colors of the director's picture; Natural only darkens the corners a little | `look` | `off`, `natural`, `warm`, `cold` or `noir` | `natural` |
| Brighten Dark Places: how much the director lifts what is almost black where the player is in the dark | `brightenDark` | 0 (off) to 1 | 0.7 (70%) |
| Follow the Action: the director moves to whichever player has the most going on | `followAction` | on or off | off |

During a glide the mouse does nothing. A movement key takes over.

A glide becomes a cut when the way there goes into, out of or across a zone, or too far from your body.
