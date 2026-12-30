package ghostcam.client.target;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.view.GhostView;
import ghostcam.core.geom.Pos;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;

/** What the camera can follow: the living players and mobs the client knows, inside the zone while one is viewed. */
public final class Targets {
	private Targets() {
	}

	/** The other players, by name. */
	public static List<Entity> players() {
		Minecraft minecraft = Minecraft.getInstance();
		var players = new ArrayList<Entity>(minecraft.level.players());
		players.removeIf(p -> p == minecraft.player || !canFollow(p));
		players.sort(Comparator.comparing(p -> p.getName().getString(), String.CASE_INSENSITIVE_ORDER));
		return players;
	}

	/** Mobs with {@code search} in their name tag or type, nearest to the camera first. */
	public static List<Entity> mobs(String search) {
		Minecraft minecraft = Minecraft.getInstance();
		String wanted = search.toLowerCase(Locale.ROOT);
		var mobs = new ArrayList<Entity>();
		for (Entity entity : minecraft.level.entitiesForRendering()) {
			if (entity instanceof Mob && canFollow(entity) && label(entity).toLowerCase(Locale.ROOT).contains(wanted)) {
				mobs.add(entity);
			}
		}
		CameraRig rig = CameraRig.get();
		Pos camera = rig.pose().pos();
		Vec3 from = rig.active() ? new Vec3(camera.x(), camera.y(), camera.z()) : minecraft.player.getEyePosition();
		mobs.sort(Comparator.comparingDouble(m -> m.distanceToSqr(from)));
		return mobs;
	}

	public static boolean hostile(Entity mob) {
		return mob instanceof Enemy;
	}

	/** The name, with the type of a mob that has a name tag. */
	public static String label(Entity entity) {
		String name = entity.getName().getString();
		return entity instanceof Mob && entity.hasCustomName() ? name + " (" + entity.getType().getDescription().getString() + ")" : name;
	}

	/** Alive, no spectator, and where the camera may go. */
	public static boolean canFollow(Entity entity) {
		var eyes = entity.getEyePosition();
		return entity.isAlive() && !entity.isSpectator() && GhostView.get().covers(new Pos(eyes.x, eyes.y, eyes.z));
	}

	/** Follows the next player by name, or the first if none is followed. */
	public static void next() {
		step(1);
	}

	/** Follows the previous player by name, or the last if none is followed. */
	public static void previous() {
		step(-1);
	}

	private static void step(int by) {
		var players = players();
		if (players.isEmpty()) {
			return;
		}
		CameraRig rig = CameraRig.get();
		// In a hunter's shot the camera follows the hunter.
		int now = AutoDirector.get().subject().or(rig::target).map(players::indexOf).orElse(-1);
		int to = now < 0 ? (by > 0 ? 0 : players.size() - 1) : Math.floorMod(now + by, players.size());
		rig.follow(players.get(to));
	}
}
