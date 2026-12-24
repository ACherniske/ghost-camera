package ghostcam.test;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public class HarnessGameTests {
	@GameTest
	public void capturesPacketsSentToMockPlayer(GameTestHelper helper) {
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		player.connection.send(new ClientboundSetTimePacket(1L, Map.of()));
		helper.assertValueEqual(capture.ofType(ClientboundSetTimePacket.class).size(), 1, "captured set-time packets");
		helper.succeed();
	}

	/** Mock players must not outlive their test: they would hold chunk tickets and count as ghost viewers. */
	@GameTest
	public void mockPlayerIsRemovedWhenTestEnds(GameTestHelper helper) {
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atBottomCenterOf(helper.absolutePos(new BlockPos(1, 1, 1))));
		UUID id = player.getUUID();
		EmbeddedChannel channel = TestPlayers.channelOf(player);
		helper.assertTrue(TestPlayers.cleansUpAfter(helper), "TestPlayers registered its end-of-test cleanup");

		TestPlayers.release(player);

		helper.assertTrue(helper.getLevel().getServer().getPlayerList().getPlayer(id) == null, "player list no longer has the mock player");
		helper.assertFalse(helper.getLevel().players().contains(player), "level no longer has the mock player");
		helper.assertTrue(player.isRemoved(), "mock player entity is removed");
		helper.assertFalse(channel.isOpen(), "embedded channel is closed");
		helper.succeed();
	}
}
