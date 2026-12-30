package ghostcam.client.camera;

import ghostcam.GhostCam;
import ghostcam.core.camera.ClientSettings;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** The player's camera settings, with their file on this computer. */
public final class SettingsFile {
	private static final SettingsFile INSTANCE = new SettingsFile();

	private ClientSettings settings = ClientSettings.DEFAULTS;
	private boolean mayReplace = true;
	/** Not told yet, as there is no chat before a world is joined. */
	private @Nullable String problem;

	private SettingsFile() {
	}

	public static SettingsFile get() {
		return INSTANCE;
	}

	public static void register() {
		INSTANCE.load();
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			if (INSTANCE.problem != null) {
				client.gui.hud.getChat().addClientSystemMessage(Component.translatable("ghostcam.settings.problem", INSTANCE.problem));
				INSTANCE.problem = null;
			}
		});
	}

	public ClientSettings settings() {
		return settings;
	}

	public Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("ghostcam-client.json");
	}

	/** Uses these settings from now on. {@link #save} keeps them. */
	public void set(ClientSettings settings) {
		this.settings = settings;
		CameraRig.get().apply(settings);
	}

	public void load() {
		var loaded = ClientSettings.load(path());
		mayReplace = loaded.mayReplace();
		problem = loaded.problem().orElse(null);
		if (problem != null) {
			GhostCam.LOGGER.warn("Camera settings: {}", problem);
		}
		set(loaded.settings());
	}

	public void save() {
		try {
			if (!mayReplace) {
				throw new IOException(path() + " could not be read or copied, and is left alone");
			}
			settings.save(path());
		} catch (IOException e) {
			GhostCam.LOGGER.error("Could not save the camera settings", e);
			CameraFile.tell(Component.translatable("ghostcam.settings.not_saved"));
		}
	}
}
