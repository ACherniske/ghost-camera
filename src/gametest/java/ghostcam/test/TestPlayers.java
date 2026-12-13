package ghostcam.test;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** Mock survival players for game tests; their packets go to an embedded channel. */
public final class TestPlayers {
	private static final java.util.Map<ServerPlayer, EmbeddedChannel> CHANNELS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

	private TestPlayers() {
	}

	/** The embedded channel behind a player made here. */
	static EmbeddedChannel channelOf(ServerPlayer player) {
		EmbeddedChannel channel = CHANNELS.get(player);
		if (channel == null) {
			throw new IllegalArgumentException("not a TestPlayers mock player: " + player.getScoreboardName());
		}
		return channel;
	}

	public static ServerPlayer survivalAt(GameTestHelper helper, Vec3 bodyPos) {
		ServerLevel level = helper.getLevel();
		String name = "test-" + UUID.randomUUID().toString().substring(0, 8);
		CommonListenerCookie cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
		ServerPlayer player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
		Connection connection = new Connection(PacketFlow.SERVERBOUND);
		EmbeddedChannel channel = new EmbeddedChannel(connection);
		CHANNELS.put(player, channel);
		level.getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
		player.setGameMode(GameType.SURVIVAL);
		player.teleportTo(level, bodyPos.x, bodyPos.y, bodyPos.z, java.util.Set.of(), 0f, 0f, true);
		return player;
	}
}
