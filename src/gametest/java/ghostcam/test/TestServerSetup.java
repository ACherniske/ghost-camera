package ghostcam.test;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;

/**
 * Makes the game-test server look like a dedicated one: vanilla's test server never sets the
 * player list's view distance (it stays 0), while a dedicated server sets it from server.properties.
 */
public class TestServerSetup implements ModInitializer {
	/** Vanilla's server.properties default. */
	public static final int VIEW_DISTANCE = 10;

	@Override
	public void onInitialize() {
		ServerLifecycleEvents.SERVER_STARTED.register(server -> server.getPlayerList().setViewDistance(VIEW_DISTANCE));
	}
}
