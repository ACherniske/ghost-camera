package ghostcam.server;

import ghostcam.core.geom.Pos;
import ghostcam.core.view.ChunkPlan;
import ghostcam.core.zone.AudioMode;
import java.util.Optional;
import java.util.OptionalInt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.Vec3;

/**
 * One viewer's active ghost view.
 *
 * @param followed whom the client follows, if anybody
 * @param audio whether to hear what a followed player hears
 * @param sentRadius the radius last sent in the chunk-cache radius packet
 */
public record GhostSession(ServerPlayer player, String zoneId, ResourceKey<Level> dimension, Vec3 camera, Followed followed, AudioMode audio, ChunkPlan plan,
		GhostChunkView view, int sentRadius) {
	/** How far vanilla sends level events. */
	private static final double LEVEL_EVENT_RANGE = 64;

	/**
	 * @param camera whom the camera is with
	 * @param subject whom the film is about: for a moment it may be seen through the eyes of what hunts them
	 */
	public record Followed(OptionalInt camera, OptionalInt subject) {
	}

	/** Whom the camera is with, as long as the viewer can see it anyway: alive and in the zone. */
	public Optional<Entity> target() {
		return seen(followed.camera()).filter(Entity::isAlive);
	}

	/** Whom the film is about, also in the moment of their death. */
	Optional<ServerPlayer> subject() {
		return seen(followed.subject()).filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast);
	}

	private Optional<Entity> seen(OptionalInt id) {
		if (id.isEmpty()) {
			return Optional.empty();
		}
		Entity target = player.level().getEntity(id.getAsInt());
		if (target == null || target == player || target.isSpectator()) {
			return Optional.empty();
		}
		Vec3 eyes = target.getEyePosition();
		return ZoneStore.get(player.level().getServer()).registry().get(zoneId).filter(z -> z.contains(new Pos(eyes.x, eyes.y, eyes.z))).map(z -> target);
	}

	/** The player whose ears the viewer uses, if not the camera's. */
	public Optional<ServerPlayer> runner() {
		return audio == AudioMode.RUNNER && target().orElse(null) instanceof ServerPlayer runner ? Optional.of(runner) : Optional.empty();
	}

	/** Where the viewer is, for something broadcast to those near it. */
	public Vec3 nearFor(Packet<?> packet, Vec3 at) {
		if (mustHear(packet)) {
			return at;
		}
		if (GhostAudio.isSound(packet)) {
			return runner().map(Entity::position).orElse(camera);
		}
		if (packet instanceof ClientboundLevelEventPacket) {
			// Both picture and sound.
			return runner().map(Entity::position).filter(p -> p.distanceToSqr(at) < camera.distanceToSqr(at)).orElse(camera);
		}
		return camera;
	}

	/** Whether the viewer's client keeps the block's chunk, wherever in the view the camera is. */
	public boolean holds(BlockPos pos) {
		return view.contains(SectionPos.blockToSectionCoord(pos.getX()), SectionPos.blockToSectionCoord(pos.getZ()), true);
	}

	/**
	 * Whether a broadcast changes something that lasts (a chest lid, a jukebox's song) in a chunk the
	 * client keeps. Such a packet is sent at any distance: the camera can cut away between the start and
	 * the stop, and the chunk is not sent again when it cuts back. A jukebox's stop is also sent in range
	 * of the body: the song may have started before the ghost view, and would play on after it.
	 */
	public boolean mustHear(Packet<?> packet) {
		return switch (packet) {
			case ClientboundBlockEventPacket event -> holds(event.getPos());
			case ClientboundLevelEventPacket event -> switch (event.getType()) {
				case LevelEvent.SOUND_PLAY_JUKEBOX_SONG -> holds(event.getPos());
				case LevelEvent.SOUND_STOP_JUKEBOX_SONG -> holds(event.getPos()) || inBodyRange(event.getPos());
				default -> false;
			};
			default -> false;
		};
	}

	private boolean inBodyRange(BlockPos pos) {
		return player.distanceToSqr(pos.getX(), pos.getY(), pos.getZ()) < LEVEL_EVENT_RANGE * LEVEL_EVENT_RANGE;
	}
}
