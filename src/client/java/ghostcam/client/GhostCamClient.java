package ghostcam.client;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.director.Finish;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.ui.OwnScreen;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.ui.PlayerInfo;
import ghostcam.client.view.GhostView;
import ghostcam.client.zone.Markers;
import ghostcam.client.zone.ZoneEditor;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;

public class GhostCamClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		Keys.register();
		GhostView.register();
		SettingsFile.register();
		CameraFile.register();
		CameraHud.register();
		PlayerInfo.register();
		OwnScreen.register();
		PickerScreen.register();
		ZoneEditor.register();
		Markers.register();
		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			Keys.tick();
			AutoDirector.get().tick();
			CameraRig.get().tick();
			GhostView.get().tick();
			CameraHud.get().tick();
			PlayerInfo.get().tick();
			OwnScreen.tick();
			Finish.get().tick();
			ZoneEditor.get().tick();
		});
	}
}
