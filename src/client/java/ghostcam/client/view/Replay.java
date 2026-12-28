package ghostcam.client.view;

import net.minecraft.client.Minecraft;

/** Flashback plays a recording on a server of its own inside the game. There is nobody to ask for a view, and nobody to be in the way of. */
public final class Replay {
	private static final String SERVER = "com.moulberry.flashback.playback.ReplayServer";
	private static boolean forTest;

	private Replay() {
	}

	public static boolean playing() {
		var server = Minecraft.getInstance().getSingleplayerServer();
		return forTest || server != null && server.getClass().getName().equals(SERVER);
	}

	public static void setPlayingForTest(boolean playing) {
		forTest = playing;
	}
}
