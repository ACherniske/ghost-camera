package ghostcam.test;

import static ghostcam.test.GhostTestKit.submit;

import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Access;
import ghostcam.server.GhostSessions;
import ghostcam.test.mixin.FlyingTicksAccess;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.TicketStorage;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PressurePlateBlock;
import net.minecraft.world.level.block.SculkSensorBlock;
import net.minecraft.world.level.block.state.properties.SculkSensorPhase;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * The camera only changes what a viewer is sent. Gameplay stays on the body: a camera wakes no
 * spawner, presses no plate, triggers no sculk sensor and loads no chunk. Each "nothing happens" test
 * ends by triggering the same block for real, so it cannot pass on a block that never works.
 */
public class SafetyGameTests {
	private static final double BODY_OFFSET = 300;
	/** Far enough from every test structure that no other test's tickets reach these chunks. */
	private static final int LONELY_OFFSET = -3000;

	/** Heights above the test no other test uses: neighbours' players and noises must stay out of range. */
	private static final int SCULK_HEIGHT = 200;
	private static final int IDLE_SPAWNER_HEIGHT = 220;
	private static final int WOKEN_SPAWNER_HEIGHT = 260;
	private static final int FLYING_HEIGHT = 290;

	private static BlockPos above(GameTestHelper helper, int height) {
		return helper.absolutePos(new BlockPos(4, height, 4));
	}

	/** A zone reaching 4 blocks up and down and reach blocks to each side of pos, removed when the test ends. */
	private static void zoneAround(GameTestHelper helper, BlockPos pos, int reach) {
		GhostTestKit.zone(helper, Box3i.of(pos.getX() - reach, pos.getY() - 4, pos.getZ() - reach, pos.getX() + reach,
				pos.getY() + 4, pos.getZ() + reach), new Access.Everyone());
	}

	private static void submitAt(GhostSessions sessions, ServerPlayer player, Vec3 camera) {
		submit(sessions, player, camera.x, camera.y, camera.z, true);
	}

	private static GameTestSequence ghosting(GameTestHelper helper, GhostSessions sessions, ServerPlayer player, Vec3 camera) {
		return helper.startSequence()
				.thenExecute(() -> submitAt(sessions, player, camera))
				.thenIdle(1)
				.thenExecute(() -> assertGhosting(helper, sessions, player));
	}

	private static void assertGhosting(GameTestHelper helper, GhostSessions sessions, ServerPlayer player) {
		helper.assertTrue(sessions.cameraOf(player).isPresent(), "ghost view active");
	}

	/**
	 * A zombie spawner ready to spawn at once, in any light. Its zombies are persistent: with the body
	 * far away an ordinary one would despawn at once, and the test would never see it.
	 */
	private static void placeSpawner(GameTestHelper helper, BlockPos pos) {
		var server = helper.getLevel().getServer();
		server.getCommands().performPrefixedCommand(
				server.createCommandSourceStack().withLevel(helper.getLevel()).withSuppressedOutput(),
				"setblock %d %d %d minecraft:spawner{Delay:1s,MinSpawnDelay:20,MaxSpawnDelay:20,SpawnData:{entity:{id:\"minecraft:zombie\",NoAI:1b,NoGravity:1b,PersistenceRequired:1b},custom_spawn_rules:{}}}"
						.formatted(pos.getX(), pos.getY(), pos.getZ()));
		helper.assertTrue(helper.getLevel().getBlockState(pos).is(Blocks.SPAWNER), "spawner placed");
		TestPlayers.atEnd(helper, () -> {
			helper.getLevel().removeBlock(pos, false);
			zombiesNear(helper, pos).forEach(Zombie::discard);
		});
	}

	/** A still camera sends nothing, and a long shot must not end in the idle kick. */
	@GameTest
	public void viewerWithAStillCameraIsNotIdle(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos zone = above(helper, FLYING_HEIGHT);
		zoneAround(helper, zone, 4);
		Vec3 body = Vec3.atCenterOf(zone).add(BODY_OFFSET, 0, 0);
		ServerPlayer viewer = TestPlayers.survivalAt(helper, body);
		ServerPlayer other = TestPlayers.survivalAt(helper, body);
		long[] before = new long[2];
		ghosting(helper, sessions, viewer, Vec3.atCenterOf(zone))
				.thenExecute(() -> {
					before[0] = viewer.getLastActionTime();
					before[1] = other.getLastActionTime();
				})
				.thenWaitUntil(() -> helper.assertTrue(viewer.getLastActionTime() > before[0], "viewer counts as active"))
				.thenExecute(() -> helper.assertValueEqual(other.getLastActionTime(), before[1], "others still go idle"))
				.thenSucceed();
	}

	private static List<Zombie> zombiesNear(GameTestHelper helper, BlockPos pos) {
		return helper.getLevel().getEntitiesOfClass(Zombie.class, new AABB(pos).inflate(8));
	}

	/** A client that has lost its ground holds the body still, also in mid-air, and cannot say that it falls. */
	@GameTest
	public void viewerIsNotCountedAsFlying(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos zone = above(helper, FLYING_HEIGHT);
		zoneAround(helper, zone, 4);
		Vec3 body = Vec3.atCenterOf(zone).add(BODY_OFFSET, 0, 0);
		ServerPlayer viewer = TestPlayers.survivalAt(helper, body);
		ServerPlayer other = TestPlayers.survivalAt(helper, body);
		ghosting(helper, sessions, viewer, Vec3.atCenterOf(zone))
				.thenExecute(() -> {
					for (ServerPlayer player : List.of(viewer, other)) {
						((FlyingTicksAccess) player.connection).ghostcamtest$setBody(50);
						((FlyingTicksAccess) player.connection).ghostcamtest$setVehicle(50);
					}
				})
				.thenIdle(2)
				.thenExecute(() -> {
					var viewing = (FlyingTicksAccess) viewer.connection;
					var notViewing = (FlyingTicksAccess) other.connection;
					helper.assertTrue(viewing.ghostcamtest$body() == 0 && viewing.ghostcamtest$vehicle() == 0, "viewer not counted as flying");
					helper.assertTrue(notViewing.ghostcamtest$body() == 50 && notViewing.ghostcamtest$vehicle() == 50, "others still are");
				})
				.thenSucceed();
	}

	@GameTest(maxTicks = 220)
	public void spawnerNearBodyActivates(GameTestHelper helper) {
		BlockPos spawner = above(helper, WOKEN_SPAWNER_HEIGHT);
		placeSpawner(helper, spawner);
		TestPlayers.survivalAt(helper, Vec3.atCenterOf(spawner).add(3, 0, 0));
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertFalse(zombiesNear(helper, spawner).isEmpty(), "zombie spawned near the body"))
				.thenSucceed();
	}

	@GameTest(maxTicks = 300)
	public void spawnerNearCameraStaysIdle(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		BlockPos spawner = above(helper, IDLE_SPAWNER_HEIGHT);
		Vec3 camera = Vec3.atCenterOf(spawner).add(3, 0, 0);
		zoneAround(helper, spawner, 4);
		placeSpawner(helper, spawner);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET, 0, 0));
		ghosting(helper, sessions, player, camera)
				.thenExecuteFor(200, () -> {
					submitAt(sessions, player, camera);
					assertGhosting(helper, sessions, player);
					helper.assertTrue(zombiesNear(helper, spawner).isEmpty(), "no zombie while only the camera is near");
				})
				.thenExecute(() -> player.setPos(camera))
				.thenWaitUntil(() -> helper.assertFalse(zombiesNear(helper, spawner).isEmpty(), "same spawner wakes for the body"))
				.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void pressurePlateUnderCameraStaysOff(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		GhostTestKit.zoneOverTest(helper, new Access.Everyone());
		BlockPos plate = new BlockPos(4, 2, 4);
		helper.setBlock(plate.below(), Blocks.STONE);
		helper.setBlock(plate, Blocks.STONE_PRESSURE_PLATE);
		Vec3 camera = Vec3.atBottomCenterOf(helper.absolutePos(plate)).add(0, 0.05, 0);
		ServerPlayer player = TestPlayers.survivalAt(helper, camera.add(BODY_OFFSET, 0, 0));
		ghosting(helper, sessions, player, camera)
				.thenExecuteFor(40, () -> {
					submitAt(sessions, player, camera);
					assertGhosting(helper, sessions, player);
					helper.assertBlockProperty(plate, PressurePlateBlock.POWERED, false);
				})
				.thenExecute(() -> {
					ArmorStand stand = new ArmorStand(helper.getLevel(), camera.x, camera.y + 0.5, camera.z);
					helper.getLevel().addFreshEntity(stand);
					TestPlayers.atEnd(helper, stand::discard);
				})
				.thenWaitUntil(() -> helper.assertBlockProperty(plate, PressurePlateBlock.POWERED, true))
				.thenSucceed();
	}

	@GameTest(maxTicks = 100)
	public void sculkSensorNearCameraStaysIdle(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerLevel level = helper.getLevel();
		BlockPos sensor = above(helper, SCULK_HEIGHT);
		zoneAround(helper, sensor, 4);
		level.setBlockAndUpdate(sensor, Blocks.SCULK_SENSOR.defaultBlockState());
		TestPlayers.atEnd(helper, () -> level.removeBlock(sensor, false));
		Vec3 left = Vec3.atCenterOf(sensor).add(2, 0, -1);
		Vec3 right = Vec3.atCenterOf(sensor).add(2, 0, 1);
		ServerPlayer player = TestPlayers.survivalAt(helper, left.add(BODY_OFFSET, 0, 0));
		int[] tick = {0};
		ghosting(helper, sessions, player, left)
				.thenExecuteFor(40, () -> {
					submitAt(sessions, player, tick[0]++ % 2 == 0 ? right : left);
					assertGhosting(helper, sessions, player);
					helper.assertValueEqual(phase(level, sensor), SculkSensorPhase.INACTIVE, "sensor phase while the camera moves");
				})
				.thenExecute(() -> level.gameEvent(null, GameEvent.STEP, left))
				.thenWaitUntil(() -> helper.assertValueEqual(phase(level, sensor), SculkSensorPhase.ACTIVE, "sensor phase after a real step"))
				.thenSucceed();
	}

	private static SculkSensorPhase phase(ServerLevel level, BlockPos sensor) {
		return level.getBlockState(sensor).getValue(SculkSensorBlock.PHASE);
	}

	/**
	 * Every ticket within 3 chunks of centre, which covers the test zone's view and its ring. Left out:
	 * the one-tick tickets vanilla's own ticking (weather, for one) puts on a ticking chunk and its neighbours.
	 */
	private static Map<Long, List<String>> ticketsAround(ServerLevel level, ChunkPos centre) {
		TicketStorage storage = level.getDataStorage().computeIfAbsent(TicketStorage.TYPE);
		Map<Long, List<String>> tickets = new TreeMap<>();
		ChunkPos.rangeClosed(centre, 3).forEach(pos -> tickets.put(pos.pack(), storage.getTickets(pos.pack()).stream()
				.filter(t -> t.getType() != TicketType.UNKNOWN || pos.getChessboardDistance(centre) > 1)
				.map(t -> t.getType() + "@" + t.getTicketLevel()).sorted().toList()));
		return tickets;
	}

	@GameTest(maxTicks = GhostTestKit.LOAD_TICKS)
	public void ghostViewAddsNoChunkTickets(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerLevel level = helper.getLevel();
		BlockPos centre = helper.absolutePos(new BlockPos(LONELY_OFFSET, 4, 4));
		Vec3 camera = Vec3.atCenterOf(centre);
		ChunkPos cameraChunk = ChunkPos.containing(centre);
		zoneAround(helper, centre, 16);
		GhostTestKit.forceChunk(helper, cameraChunk);
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atCenterOf(helper.absolutePos(new BlockPos(4, 4, 4))));
		Map<Long, List<String>> before = new TreeMap<>();
		helper.startSequence()
				.thenWaitUntil(() -> helper.assertTrue(level.isPositionEntityTicking(centre), "camera chunk loaded"))
				.thenExecute(() -> {
					before.putAll(ticketsAround(level, cameraChunk));
					helper.assertValueEqual(before.get(cameraChunk.pack()).size(), 1, "tickets on the forced camera chunk");
					submitAt(sessions, player, camera);
				})
				.thenIdle(1)
				.thenExecuteFor(20, () -> {
					submitAt(sessions, player, camera);
					assertGhosting(helper, sessions, player);
					helper.assertValueEqual(ticketsAround(level, cameraChunk), before, "chunk tickets under the ghost view");
				})
				.thenSucceed();
	}
}
