package ghostcam.jointest;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

/**
 * One of two games on the same dedicated server, all three on their own: the camera, which has the mod and a bad
 * connection, or the actor, who has neither.
 */
public class JoinTest implements FabricClientGameTest {
	/** What the server runs at. */
	private static final int PORT = Integer.getInteger("ghostcam.join.port");
	private static final int SERVER_STARTS = 180;

	@Override
	public void runTest(ClientGameTestContext context) {
		try {
			waitForServer();
			if (Boolean.getBoolean("ghostcam.join.camera")) {
				new CameraPart(context).play(new BadLine(PORT).port());
			} else {
				new ActorPart(context).play(PORT);
			}
		} catch (IOException | InterruptedException e) {
			throw new AssertionError(e);
		} catch (AssertionError | RuntimeException e) {
			System.out.println("JOIN FAILED " + e);
			context.takeScreenshot("join-failed");
			throw e;
		}
		context.waitFor(mc -> mc.level == null);
		context.setScreen(TitleScreen::new);
	}

	private static void waitForServer() throws InterruptedException {
		for (int i = 0; i < SERVER_STARTS; i++) {
			try (var socket = new Socket()) {
				socket.connect(new InetSocketAddress("127.0.0.1", PORT), 1000);
				return;
			} catch (IOException e) {
				Thread.sleep(1000);
			}
		}
		throw new AssertionError("no server");
	}

	static void connect(ClientGameTestContext context, int port) {
		String address = "127.0.0.1:" + port;
		context.runOnClient(mc -> ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address), new ServerData("join", address, ServerData.Type.OTHER), false, null));
	}
}
