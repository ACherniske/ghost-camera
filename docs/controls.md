# Controls

All but 1 to 9 can be changed under "Ghost Camera" in Controls. Those nine are Minecraft's hotbar keys and change with them.

| Key | What it does |
|---|---|
| F6 | Camera on or off |
| J | The list of players, cameras, zones and mobs to go to, with a tab for each; also opens the settings. Mobs can be filtered: Hostile, Passive, Named, and Stays for those that can't despawn (needs the mod on the server) |
| ] and [ | Follow the next or previous player |
| B | How a target is followed: chase, orbit, look at, first person |
| K | Save this shot as a camera. "Edit" next to it in the list changes its name, key, field of view and shot, or shares it in a zone |
| 1 to 9 | Go to that saved camera, while the camera is on |
| *not set* | Clean View: hides the camera's texts, the hurt warning, zone outlines and camera heads until you press it again or close the game, but not short messages such as "Saved as camera 1" |
| *not set* | Camera Settings |
| G | Director on or off (see below) |
| , | Director: hold this shot, until you press it again, ask for the next shot or change the player |
| . | Director: next shot, of another kind |
| Y | Director: follow the action, on or off (see below) |
| I | Director: no first person, except where no other shot has room; the same as First Person under Shots in the settings |
| U | Mark a corner of a zone (see below) |

You fly with your normal movement keys: jump is up, sneak is down, sprint is three times as fast. The wheel changes the speed, or the distance to a target in chase and orbit. Moving ends following, except in look at.

During a glide the mouse does nothing. A movement key takes over.

A glide becomes a cut when the way there goes into, out of or across a zone, or too far from your body.

## Director

Films whoever you follow by itself, or the first player in view. It cuts between chase, side and orbit shots, your saved cameras and first person, and faster when a hostile mob comes close or the player is hurt; then it sometimes shows the view of a mob that really comes, or runs ahead of the player and looks back at both. A mob that sneaks up on a player who looks away or into a chest gets a shot that shows both. In danger it leaves the player only for a shot that has the mob in it. `[` and `]` change whom it films. Flying, or the follow mode key, gives you the camera back; the mouse and the wheel do nothing until then.

The director also uses the lens: wide for a chase, tight for a fight, and slowly closer when all is calm. It leaves room ahead of a runner, follows round corners on the way the player came, has its own shot for stairs, and finds a camera place in a big room by itself. It shows what the player picks up, a mob the player has just seen, and draws back slowly when the player dies. As soon as nothing of the player is in the picture, it cuts.

## Follow the action

With several players, the director moves by itself to whoever is hunted, hurt, fighting or has found something, and leaves whoever only stands about. It stays with everybody for at least 8 seconds, or 5 if somebody else is in danger, and for 20 with a player you chose with `[` or `]`. It never leaves a shot that you hold. It only knows players that are near enough to the camera to be loaded.

## Zones

A zone is an area the camera may go to from any distance in the same dimension. It needs the mod on the server.

Press U at two opposite corners (the block the camera is in, or without the camera the one you look at); the box is outlined. Then the list (J) under Zones offers "New zone from the marked box". "Edit" next to a zone you own is for everything else, in tabs: name, boxes, shared cameras, areas, who may view it, owners and the voice chat group viewers may hear. Shared cameras are in everybody's list and used by the director, those of the area the player is in first. Admins may edit every zone.

There are commands too: `/ghostcam zone create`, `addbox`, `remove` and `list`, and `/ghostcam view`. `/ghostcam reload` is for admins.

## Run timer

In the zone's "Edit" under General, "Run timer" times runs through the whole zone. If a lobby or a hall is in the zone too, make every room an area instead and say "Part of the timed run: yes" in each. The clock starts when the filmed player goes into the first one, goes on from room to room, and stops when they are out of all of them for 3 seconds, or die. Whoever comes back within 10 seconds goes on with the same run. The time does not count those last seconds outside.
