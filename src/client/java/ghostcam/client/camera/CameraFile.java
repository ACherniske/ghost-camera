package ghostcam.client.camera;

import ghostcam.GhostCam;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.SavedCameras;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.zone.CameraKind;
import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.storage.LevelResource;

/** The saved cameras of the server or world the player is in, with their file on this computer. */
public final class CameraFile {
	private static final CameraFile INSTANCE = new CameraFile();

	/** A shot that has no name or number yet. */
	public record Shot(String dimension, CameraPose pose, double fov, CameraKind kind) {
	}

	private SavedCameras cameras = new SavedCameras();
	private Path path = folder().resolve(SavedCameras.fileName("unknown"));

	private CameraFile() {
	}

	public static CameraFile get() {
		return INSTANCE;
	}

	public static void register() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> INSTANCE.load(client));
	}

	private static Path folder() {
		return FabricLoader.getInstance().getConfigDir().resolve("ghostcam").resolve("cameras");
	}

	public SavedCameras cameras() {
		return cameras;
	}

	public Path path() {
		return path;
	}

	/** Reads the cameras of the world just joined, and tells the player if some could not be read. */
	public void load(Minecraft minecraft) {
		path = folder().resolve(SavedCameras.fileName(server(minecraft)));
		var loaded = SavedCameras.load(path);
		cameras = loaded.cameras();
		loaded.problem().ifPresent(problem -> {
			GhostCam.LOGGER.warn("Saved cameras: {}", problem);
			minecraft.gui.hud.getChat().addClientSystemMessage(Component.translatable("ghostcam.cameras.problem", problem));
		});
	}

	private static String server(Minecraft minecraft) {
		var local = minecraft.getSingleplayerServer();
		if (local != null) {
			return local.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize().getFileName().toString();
		}
		var server = minecraft.getCurrentServer();
		if (server == null) {
			return "unknown";
		}
		return serverName(server);
	}

	/** What the file of a server is named after. */
	public static String serverName(ServerData server) {
		// These get a new address every time. No world folder or address holds a slash.
		return server.isLan() ? "lan/" + server.name : server.isRealm() ? "realm/" + server.name : server.ip;
	}

	/** What the camera shows now. */
	public static Shot shot(Minecraft minecraft) {
		CameraRig rig = CameraRig.get();
		boolean looksAtTarget = rig.target().isPresent() && rig.mode() == FollowMode.LOOK_AT;
		return new Shot(dimension(minecraft), rig.pose(), rig.fov(), looksAtTarget ? CameraKind.LOOK_AT_TARGET : CameraKind.FIXED);
	}

	static String dimension(Minecraft minecraft) {
		return minecraft.level.dimension().identifier().toString();
	}

	void add(String name, Shot shot) {
		cameras.add(name, shot.dimension(), shot.pose(), shot.fov(), shot.kind()).ifPresent(saved -> {
			if (save()) {
				tell(Component.translatable("ghostcam.cameras.saved", saved.number()));
			}
		});
	}

	/** The camera with this number becomes this one. */
	public void change(Saved to) {
		var c = to.camera();
		cameras.replace(to.number(), to.dimension(), new CameraPose(c.pos(), c.yaw(), c.pitch()), c.fov(), c.kind());
		cameras.rename(to.number(), c.name());
		save();
	}

	public void move(int from, int to) {
		cameras.move(from, to);
		save();
	}

	public void remove(int number) {
		cameras.remove(number);
		save();
	}

	private boolean save() {
		try {
			cameras.save(path);
			return true;
		} catch (IOException e) {
			GhostCam.LOGGER.error("Could not save the cameras", e);
			tell(Component.translatable("ghostcam.cameras.not_saved"));
			return false;
		}
	}

	/** Shows the camera with this number, or says why not. */
	void goTo(int number) {
		cameras.get(number).ifPresentOrElse(CameraRig.get()::goTo, () -> tell(Component.translatable("ghostcam.cameras.none", number)));
	}

	/** Where a server's short messages go, above the hotbar. */
	public static void tell(Component message) {
		Minecraft.getInstance().gui.hud.setOverlayMessage(message, false);
	}
}
