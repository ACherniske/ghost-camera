package ghostcam.client.body;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.view.Replay;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
//? if >=26.3
import net.minecraft.core.PositionAndRotation;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/**
 * Keeps the body where it is while the client does not have its ground. Minecraft sinks a player whose
 * chunk is missing, and a view of a far zone takes that chunk away.
 */
public final class BodyGuard {
	/** The body being held, which stays held after the camera is off until its ground is back. */
	private static @Nullable LocalPlayer holding;

	/** Asked with chunk coordinates. */
	@FunctionalInterface
	public interface ChunkTest {
		boolean test(int x, int z);
	}

	private BodyGuard() {
	}

	/** Whether the body, and what it steers, must neither move nor tell the server where it is. */
	public static boolean held() {
		LocalPlayer body = Minecraft.getInstance().player;
		boolean held = body != null && !Replay.playing() && (CameraRig.get().active() || holding == body)
				// The server moves any other vehicle, and the body with it.
				&& body.getRootVehicle().isLocalInstanceAuthoritative()
				&& !hasGround(body.getRootVehicle());
		holding = held ? body : null;
		return held;
	}

	private static boolean hasGround(Entity entity) {
		// False for a chunk outside the client's current centre and radius, even if it is still in memory.
		return touchesOnly(entity, entity.level().getChunkSource()::hasChunk);
	}

	/** Every chunk it touches: it may stand on the edge of a block in the next one. */
	public static boolean touchesOnly(Entity entity, ChunkTest test) {
		var box = entity.getBoundingBox();
		for (int x = SectionPos.blockToSectionCoord(box.minX); x <= SectionPos.blockToSectionCoord(box.maxX); x++) {
			for (int z = SectionPos.blockToSectionCoord(box.minZ); z <= SectionPos.blockToSectionCoord(box.maxZ); z++) {
				if (!test.test(x, z)) {
					return false;
				}
			}
		}
		return true;
	}

	/** Instead of a tick: forgets all motion, so the body does not shake while held or jump when let go. */
	public static void keepStill(LocalPlayer body) {
		Entity root = body.getRootVehicle();
		finishTeleport(root);
		root.getSelfAndPassengers().forEach(entity -> {
			entity.setDeltaMovement(Vec3.ZERO);
			entity.setOldPosAndRot();
		});
		// The view tilts by it, again and again if it stands still.
		if (body.hurtTime > 0) {
			body.hurtTime--;
		}
	}

	/** Minecraft glides a vehicle to where the server put it, but in the ticks a held one does not get. */
	private static void finishTeleport(Entity root) {
		//? if >=26.3 {
		PositionAndRotation target = root.isInterpolating() ? root.getInterpolation().target() : null;
		if (target != null) {
			target = target.immutable();
			root.getInterpolation().cancel();
			root.snapTo(target.position(), target.yRot(), target.xRot());
		//?} else {
		/*var target = root.getInterpolation();
		if (target != null && target.hasActiveInterpolation()) {
			Vec3 at = target.position();
			float yRot = target.yRot();
			float xRot = target.xRot();
			target.cancel();
			root.snapTo(at, yRot, xRot);
		*///?}
			root.getSelfAndPassengers().forEach(entity -> entity.getPassengers().forEach(entity::positionRider));
		}
	}

	/** The body has left the world. */
	public static void forget() {
		holding = null;
	}

	/** Held in mid-air, the server may take the body for flying and kick the player. */
	public static boolean safeToHold(LocalPlayer body) {
		Entity root = body.getRootVehicle();
		// The server lets them fly, but not what they steer.
		if (root == body && body.getAbilities().mayfly) {
			return true;
		}
		return !root.isLocalInstanceAuthoritative() || root.onGround() || root.isInWater();
	}
}
