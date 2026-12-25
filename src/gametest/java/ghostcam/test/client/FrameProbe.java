package ghostcam.test.client;

/** What the last drawn frame held. Minecraft empties its lists after drawing, so the probe mixins copy them here. */
public final class FrameProbe {
	public static boolean ownBodyDrawn;
	public static boolean handsReady;
	public static boolean outlinesOn;
	/** Whether terrain behind solid blocks is left out. */
	public static boolean smartCull;
	public static float nausea;
	public static float portal;
	/** Counted up on every frame that draws it. */
	public static int hotbars;
	public static int vignettes;
	/** The text last drawn above the hotbar. */
	public static String overlayText = "";
	/** Counted up for every jukebox song handed to the sound system. */
	public static int songs;

	private FrameProbe() {
	}

	static void resetCounts() {
		hotbars = 0;
		vignettes = 0;
		overlayText = "";
		songs = 0;
	}
}
