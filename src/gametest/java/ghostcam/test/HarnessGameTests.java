package ghostcam.test;

import java.util.Map;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

public class HarnessGameTests {
	@GameTest
	public void capturesPacketsSentToMockPlayer(GameTestHelper helper) {
		ServerPlayer player = TestPlayers.survivalAt(helper, Vec3.atBottomCenterOf(helper.absolutePos(new net.minecraft.core.BlockPos(1, 1, 1))));
		PacketCapture capture = PacketCapture.of(player);
		capture.drain();
		player.connection.send(new ClientboundSetTimePacket(1L, Map.of()));
		helper.assertValueEqual(capture.ofType(ClientboundSetTimePacket.class).size(), 1, "captured set-time packets");
		helper.succeed();
	}
}
