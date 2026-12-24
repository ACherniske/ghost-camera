package ghostcam.test;

import static ghostcam.test.GhostTestKit.submit;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Access;
import ghostcam.core.zone.Zone;
import ghostcam.server.GhostSessions;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.network.protocol.game.ClientboundBlockDestructionPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEventPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundLevelEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.phys.Vec3;

/**
 * Sounds, particles, explosions and block-breaking progress reach a ghost viewer by where the camera
 * is. The body is out of range on every axis, so a check that still reads one body coordinate fails.
 * Tests run concurrently and share the level: packets are matched by position, not just by type.
 */
public class BroadcastGameTests {
	private static final Vec3 BODY_OFFSET = new Vec3(300, 100, 300);

	private static Vec3 cameraOf(Zone zone) {
		return new Vec3(GhostTestKit.centerX(zone), GhostTestKit.centerY(zone), GhostTestKit.centerZ(zone));
	}

	/**
	 * A camera in a new zone 170 blocks above the test: the test's own chunk is in the view, but
	 * everything in the test is out of range. No other test's zone is at that height.
	 */
	private static Vec3 cameraHighAbove(GameTestHelper helper) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int y = o.getY() + 170;
		GhostTestKit.zone(helper, Box3i.of(o.getX(), y, o.getZ(), o.getX() + 7, y + 1, o.getZ() + 7), new Access.Everyone());
		return new Vec3(o.getX() + 4, y + 1, o.getZ() + 4);
	}

	/** Enters the ghost view at camera; the next step runs once granted, with earlier packets drained. */
	private static GameTestSequence ghosting(GameTestHelper helper, ServerPlayer player, Vec3 camera, PacketCapture capture) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		return helper.startSequence()
				.thenExecute(() -> submit(sessions, player, camera.x, camera.y, camera.z, true))
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.cameraOf(player).isPresent(), "granted");
					capture.drain();
				});
	}

	private static void playNote(GameTestHelper helper, Vec3 pos) {
		helper.getLevel().playSound(null, pos.x, pos.y, pos.z, SoundEvents.NOTE_BLOCK_HARP.value(), SoundSource.RECORDS, 1f, 1f);
	}

	/** Sound packets carry positions in eighths of a block. */
	private static long notesAt(PacketCapture capture, Vec3 pos) {
		return capture.ofType(ClientboundSoundPacket.class).stream()
				.filter(p -> p.getSound().value().location().equals(SoundEvents.NOTE_BLOCK_HARP.value().location()))
				.filter(p -> new Vec3(p.getX(), p.getY(), p.getZ()).distanceTo(pos) < 0.5)
				.count();
	}

	private static void flameAt(GameTestHelper helper, Vec3 pos) {
		helper.getLevel().sendParticles(ParticleTypes.FLAME, pos.x, pos.y, pos.z, 1, 0, 0, 0, 0);
	}

	private static long flamesAt(PacketCapture capture, Vec3 pos) {
		return capture.ofType(ClientboundLevelParticlesPacket.class).stream()
				.filter(p -> new Vec3(p.x(), p.y(), p.z()).distanceTo(pos) < 0.01)
				.count();
	}

	/** An id no entity has: vanilla skips the player who is breaking the block. */
	private static void crackAt(GameTestHelper helper, BlockPos pos, int progress) {
		helper.getLevel().destroyBlockProgress(-999, pos, progress);
	}

	private static List<Integer> cracksAt(PacketCapture capture, BlockPos pos) {
		return capture.ofType(ClientboundBlockDestructionPacket.class).stream()
				.filter(p -> p.getPos().equals(pos))
				.map(ClientboundBlockDestructionPacket::getProgress)
				.toList();
	}

	private static List<Integer> levelEventsAt(PacketCapture capture, BlockPos pos) {
		return capture.ofType(ClientboundLevelEventPacket.class).stream()
				.filter(p -> p.getPos().equals(pos))
				.map(ClientboundLevelEventPacket::getType)
				.toList();
	}

	/** Runs a command as the server; its result, or 0 when it fails (the reason is logged). */
	private static int run(GameTestHelper helper, String command) {
		var server = helper.getLevel().getServer();
		var source = server.createCommandSourceStack().withLevel(helper.getLevel()).withSuppressedOutput();
		try {
			return server.getCommands().getDispatcher().execute(command, source);
		} catch (CommandSyntaxException e) {
			ghostcam.GhostCam.LOGGER.info("[test] command failed: {}: {}", command, e.getMessage());
			return 0;
		}
	}

	/** Plain decimals: tests can sit beyond 10 million blocks, where Java prints 1.0E7, which commands reject. */
	private static String at(Vec3 pos) {
		return String.format(Locale.ROOT, "%.3f %.3f %.3f", pos.x, pos.y, pos.z);
	}

	private static void explodeAt(GameTestHelper helper, Vec3 pos) {
		helper.getLevel().explode(null, pos.x, pos.y, pos.z, 1f, Level.ExplosionInteraction.NONE);
	}

	private static List<ClientboundExplodePacket> explosionsAt(PacketCapture capture, Vec3 pos) {
		return capture.ofType(ClientboundExplodePacket.class).stream().filter(p -> p.center().equals(pos)).toList();
	}

	@GameTest
	public void soundAtCameraIsSent(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					playNote(helper, camera);
					helper.assertValueEqual(notesAt(capture, camera), 1L, "notes sent from the camera's position");
				})
				.thenSucceed();
	}

	@GameTest
	public void soundAtCameraNotSentWithoutGhost(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		playNote(helper, camera);
		helper.assertValueEqual(notesAt(capture, camera), 0L, "notes sent without a session");
		helper.succeed();
	}

	/** The camera replaces the body's ears: it does not add to them. */
	@GameTest
	public void soundAtBodyNotSentToGhost(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		Vec3 body = camera.add(BODY_OFFSET);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		playNote(helper, body);
		helper.assertValueEqual(notesAt(capture, body), 1L, "notes at the body before ghosting");
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					playNote(helper, body);
					helper.assertValueEqual(notesAt(capture, body), 0L, "notes at the body while ghosting");
				})
				.thenSucceed();
	}

	@GameTest
	public void particleAtCameraIsSent(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					flameAt(helper, camera);
					helper.assertValueEqual(flamesAt(capture, camera), 1L, "particle packets sent from the camera's position");
				})
				.thenSucceed();
	}

	@GameTest
	public void explosionAtCameraIsSentWithoutKnockback(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					explodeAt(helper, camera);
					List<ClientboundExplodePacket> explosions = explosionsAt(capture, camera);
					helper.assertValueEqual(explosions.size(), 1, "explosions sent from the camera's position");
					helper.assertTrue(explosions.getFirst().playerKnockback().isEmpty(), "no knockback for a body out of reach");
				})
				.thenSucceed();
	}

	/**
	 * The explosion packet also carries the body's knockback, so one that hits the body is still sent.
	 * The body stands in the test (its chunk is loaded); the camera is in a zone 170 blocks above.
	 */
	@GameTest
	public void explosionAtBodyIsSentWithKnockback(GameTestHelper helper) {
		Vec3 camera = cameraHighAbove(helper);
		ServerPlayer player = TestPlayers.survivalAt(helper, helper.getBounds().getCenter());
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					Vec3 blast = player.position().add(1, 0, 0);
					explodeAt(helper, blast);
					List<ClientboundExplodePacket> explosions = explosionsAt(capture, blast);
					helper.assertValueEqual(explosions.size(), 1, "explosions sent from the body's position");
					helper.assertTrue(explosions.getFirst().playerKnockback().isPresent(), "knockback for the body");
				})
				.thenSucceed();
	}

	/**
	 * By distance from the camera, for a block in a chunk the client does not keep (those it keeps are
	 * always sent): a one-chunk zone, the camera at its east edge, the block just past the ring.
	 */
	@GameTest
	public void blockBreakProgressAtCameraIsSent(GameTestHelper helper) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		int minX = Math.floorDiv(o.getX(), 16) * 16;
		int minZ = Math.floorDiv(o.getZ(), 16) * 16;
		int y = o.getY() + 180;
		GhostTestKit.zone(helper, Box3i.of(minX, y, minZ, minX + 15, y + 1, minZ + 15), new Access.Everyone());
		Vec3 camera = new Vec3(minX + 15.5, y + 0.5, minZ + 8);
		BlockPos block = new BlockPos(minX + 33, y, minZ + 8);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					crackAt(helper, block, 3);
					helper.assertValueEqual(cracksAt(capture, block), List.of(3), "break progress sent from the camera's position");
				})
				.thenSucceed();
	}

	@GameTest
	public void particleAndBreakProgressAtBodyNotSentToGhost(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		Vec3 body = camera.add(BODY_OFFSET);
		BlockPos block = BlockPos.containing(body);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		flameAt(helper, body);
		helper.assertValueEqual(flamesAt(capture, body), 1L, "particles at the body before ghosting");
		crackAt(helper, block, 3);
		helper.assertValueEqual(cracksAt(capture, block), List.of(3), "break progress at the body before ghosting");
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					flameAt(helper, body);
					helper.assertValueEqual(flamesAt(capture, body), 0L, "particles at the body while ghosting");
					crackAt(helper, block, 4);
					helper.assertValueEqual(cracksAt(capture, block), List.of(), "break progress at the body while ghosting");
				})
				.thenSucceed();
	}

	/**
	 * The client keeps the view's chunks when the camera cuts away, so it must also hear what changes
	 * how their blocks look: a chest closed out of range would otherwise still be open on the way back.
	 */
	@GameTest
	public void blockEventInViewIsSentBeyondRange(GameTestHelper helper) {
		Vec3 camera = cameraHighAbove(helper);
		BlockPos chest = new BlockPos(1, 1, 1);
		helper.setBlock(chest, Blocks.CHEST);
		BlockPos pos = helper.absolutePos(chest);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET.x, 0, BODY_OFFSET.z));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> helper.getLevel().blockEvent(pos, Blocks.CHEST, 1, 0))
				.thenIdle(2)
				.thenExecute(() -> {
					long events = capture.ofType(ClientboundBlockEventPacket.class).stream().filter(p -> p.getPos().equals(pos)).count();
					helper.assertValueEqual(events, 1L, "chest lid events sent");
				})
				.thenSucceed();
	}

	@GameTest
	public void breakProgressInViewIsSentBeyondRange(GameTestHelper helper) {
		Vec3 camera = cameraHighAbove(helper);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET.x, 0, BODY_OFFSET.z));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					crackAt(helper, pos, -1);
					helper.assertValueEqual(cracksAt(capture, pos), List.of(-1), "end of breaking sent");
				})
				.thenSucceed();
	}

	/** Only the jukebox's start and stop carry on: other level events are momentary and stay in range. */
	@GameTest
	public void onlyJukeboxLevelEventsInViewAreSentBeyondRange(GameTestHelper helper) {
		Vec3 camera = cameraHighAbove(helper);
		BlockPos pos = helper.absolutePos(new BlockPos(1, 1, 1));
		BlockPos outside = pos.offset(200, 0, 0);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET.x, 0, BODY_OFFSET.z));
		PacketCapture capture = PacketCapture.of(player);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					for (BlockPos at : List.of(pos, outside)) {
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_PLAY_JUKEBOX_SONG, at, 0);
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_STOP_JUKEBOX_SONG, at, 0);
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_DISPENSER_DISPENSE, at, 0);
						helper.assertValueEqual(levelEventsAt(capture, at),
								at == pos ? List.of(LevelEvent.SOUND_PLAY_JUKEBOX_SONG, LevelEvent.SOUND_STOP_JUKEBOX_SONG) : List.of(),
								at == pos ? "level events in the view" : "level events outside the view");
					}
				})
				.thenSucceed();
	}

	/** The client drops a song only when told: one stopped beside the body would play on after the exit. */
	@GameTest
	public void jukeboxStopNearBodyIsSentWhileGhosting(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		BlockPos near = player.blockPosition().offset(60, 0, 0);
		BlockPos far = player.blockPosition().offset(70, 0, 0);
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					for (BlockPos at : List.of(near, far)) {
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_PLAY_JUKEBOX_SONG, at, 0);
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_STOP_JUKEBOX_SONG, at, 0);
						helper.getLevel().levelEvent(null, LevelEvent.SOUND_DISPENSER_DISPENSE, at, 0);
						helper.assertValueEqual(levelEventsAt(capture, at),
								at == near ? List.of(LevelEvent.SOUND_STOP_JUKEBOX_SONG) : List.of(),
								at == near ? "level events in the body's range" : "level events beyond the body's range");
					}
				})
				.thenSucceed();
	}

	/** Command output is gameplay (command blocks read it): it counts bodies in range, as without the mod. */
	@GameTest
	public void particleCommandResultFollowsBody(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		Vec3 body = camera.add(BODY_OFFSET);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		PacketCapture capture = PacketCapture.of(player);
		String atCamera = "particle flame " + at(camera) + " 0 0 0 0 1 normal " + player.getScoreboardName();
		String atBody = "particle flame " + at(body) + " 0 0 0 0 1 normal " + player.getScoreboardName();
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					helper.assertValueEqual(run(helper, atCamera), 0, "result near the camera only");
					helper.assertValueEqual(flamesAt(capture, camera), 1L, "particles still sent near the camera");
					helper.assertValueEqual(run(helper, atBody), 1, "result near the body only");
					helper.assertValueEqual(run(helper, atCamera.replace(" normal ", " force ")), 1, "forced result within 512 of the body");
				})
				.thenSucceed();
	}

	@GameTest
	public void playSoundCommandResultFollowsBody(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		Vec3 body = camera.add(BODY_OFFSET);
		ServerPlayer player = TestPlayers.survivalAt(helper, body);
		ServerPlayer plain = TestPlayers.survivalAt(helper, body);
		PacketCapture capture = PacketCapture.of(player);
		String play = "playsound block.note_block.harp record ";
		String both = "@a[name=!nobody,x=%d,y=%d,z=%d,distance=..2] ".formatted(player.getBlockX(), player.getBlockY(), player.getBlockZ());
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					String one = play + player.getScoreboardName() + " ";
					helper.assertValueEqual(run(helper, one + at(camera)), 0, "result near the camera only");
					helper.assertValueEqual(notesAt(capture, camera), 1L, "sound still sent near the camera");
					helper.assertValueEqual(run(helper, one + at(body)), 1, "result near the body only");
					helper.assertValueEqual(notesAt(capture, body), 0L, "sound near the body not sent");
					helper.assertValueEqual(run(helper, one + at(camera.add(0, 0, 100)) + " 1 1 0.5"), 1, "minimum volume reaches everyone");
					helper.assertValueEqual(run(helper, play + both + at(body)), 2, "ghost and plain player beside each other");
					helper.assertValueEqual(run(helper, play + plain.getScoreboardName() + " " + at(camera)), 0, "plain player out of range");
				})
				.thenSucceed();
	}

	@GameTest
	public void playSoundCommandIsHeardFromCamera(GameTestHelper helper) {
		Vec3 camera = cameraOf(GhostTestKit.zoneOverTest(helper, new Access.Everyone()));
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET));
		PacketCapture capture = PacketCapture.of(player);
		String play = "playsound block.note_block.harp record " + player.getScoreboardName() + " ";
		ghosting(helper, player, camera, capture)
				.thenExecute(() -> {
					run(helper, play + at(camera));
					helper.assertValueEqual(notesAt(capture, camera), 1L, "notes from the camera's position");
					// Out of range with a minimum volume: vanilla plays it 2 blocks from the listener, towards the source.
					run(helper, play + at(camera.add(0, 0, 100)) + " 1 1 0.5");
					helper.assertValueEqual(notesAt(capture, camera.add(0, 0, 2)), 1L, "minimum-volume notes beside the camera");
				})
				.thenSucceed();
	}
}
