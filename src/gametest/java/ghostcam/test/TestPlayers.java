package ghostcam.test;

import com.mojang.authlib.GameProfile;
import ghostcam.test.mixin.CommonListenerAccess;
import ghostcam.test.mixin.ConnectionAccess;
import ghostcam.test.mixin.GameTestHelperAccess;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/**
 * Mock survival players for game tests; their packets go to an embedded channel. Each one is removed
 * from the server when its test passes or fails, so it cannot hold chunk tickets or ghost sessions
 * into later tests. Nothing here keeps a player alive past its test.
 */
public final class TestPlayers {
	private TestPlayers() {
	}

	/** The embedded channel behind a player made here, read from the player's own connection. */
	static EmbeddedChannel channelOf(ServerPlayer player) {
		Connection connection = ((CommonListenerAccess) player.connection).ghostcamtest$connection();
		if (((ConnectionAccess) connection).ghostcamtest$channel() instanceof EmbeddedChannel channel) {
			return channel;
		}
		throw new IllegalArgumentException("not a TestPlayers mock player: " + player.getScoreboardName());
	}

	/** True once a player has been made for this test: its end-of-test cleanup is registered. */
	static boolean cleansUpAfter(GameTestHelper helper) {
		return testInfo(helper).getListeners().anyMatch(Cleanup.class::isInstance);
	}

	/** Takes a mock player off the server and closes its channel; a second call does nothing. */
	static void release(ServerPlayer player) {
		var playerList = player.level().getServer().getPlayerList();
		if (playerList.getPlayer(player.getUUID()) == player) {
			playerList.remove(player);
		}
		EmbeddedChannel channel = channelOf(player);
		if (channel.isOpen()) {
			channel.finishAndReleaseAll();
		}
	}

	public static ServerPlayer survivalAt(GameTestHelper helper, Vec3 bodyPos) {
		ServerLevel level = helper.getLevel();
		String name = "test-" + UUID.randomUUID().toString().substring(0, 8);
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		new EmbeddedChannel(connection);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		cleanupFor(helper).players.add(player);
		player.setGameMode(GameType.SURVIVAL);
		player.teleportTo(level, bodyPos.x, bodyPos.y, bodyPos.z, Set.of(), 0f, 0f, true);
		return player;
	}

	/** After a respawn: the new player object is the one to release when this test ends. */
	static void replaced(GameTestHelper helper, ServerPlayer old, ServerPlayer respawned) {
		cleanupFor(helper).players.replaceAll(p -> p == old ? respawned : p);
	}

	/** Runs action when this test passes or fails, after its mock players are released. */
	static void atEnd(GameTestHelper helper, Runnable action) {
		cleanupFor(helper).actions.add(action);
	}

	private static GameTestInfo testInfo(GameTestHelper helper) {
		return ((GameTestHelperAccess) helper).ghostcamtest$testInfo();
	}

	private static Cleanup cleanupFor(GameTestHelper helper) {
		GameTestInfo info = testInfo(helper);
		return info.getListeners().filter(Cleanup.class::isInstance).map(Cleanup.class::cast).findFirst().orElseGet(() -> {
			Cleanup cleanup = new Cleanup();
			info.addListener(cleanup);
			return cleanup;
		});
	}

	/** Releases a test's mock players when it ends, runs its end actions, then forgets both. */
	private static final class Cleanup implements GameTestListener {
		private final List<ServerPlayer> players = new ArrayList<>();
		private final List<Runnable> actions = new ArrayList<>();

		private void releaseAll() {
			players.forEach(TestPlayers::release);
			ghostcam.GhostCam.LOGGER.info("[test] released {} mock player(s); {} player(s) still on the server (all tests)", players.size(),
					players.isEmpty() ? -1 : players.getFirst().level().getServer().getPlayerList().getPlayerCount());
			players.clear();
			actions.forEach(Runnable::run);
			actions.clear();
		}

		@Override
		public void testStructureLoaded(GameTestInfo testInfo) {
		}

		@Override
		public void testPassed(GameTestInfo testInfo, GameTestRunner runner) {
			releaseAll();
		}

		@Override
		public void testFailed(GameTestInfo testInfo, GameTestRunner runner) {
			releaseAll();
		}

		@Override
		public void testAddedForRerun(GameTestInfo original, GameTestInfo copy, GameTestRunner runner) {
		}
	}
}
