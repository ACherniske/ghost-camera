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

	private FrameProbe() {
	}

	static void resetCounts() {
		hotbars = 0;
		vignettes = 0;
	}
}
