package ghostcam.test.client;

/** Minecraft's clock goes this many times as fast in a test: twenty ticks are still a second for the game, but not for who waits. */
public final class TestClock {
	public static final int SPEED = Math.max(1, Integer.getInteger("ghostcam.testSpeed", 1));

	private TestClock() {}

	/** Without any start of its own: Minecraft changes to another clock as it starts. */
	public static long fast(long nanos) {
		return nanos * SPEED;
	}
}
