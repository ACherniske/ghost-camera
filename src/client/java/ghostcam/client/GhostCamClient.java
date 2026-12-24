package ghostcam.client;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class GhostCamClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Keys.register();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Keys.tick();
			CameraRig.get().tick();
		});
	}
}
