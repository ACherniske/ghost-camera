package ghostcam.client.view;

import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ViewState;
import ghostcam.core.camera.ZoneBounds;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.TargetViewPayload;
import ghostcam.net.ViewGrantedPayload;
import ghostcam.net.ViewRevokedPayload;
import ghostcam.net.ZoneListPayload;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Util;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

/** Asks the server for the zone the camera is in, and keeps the camera where there is something to see. */
public final class GhostView {
	private static final GhostView INSTANCE = new GhostView();
	private static final double MILLIS = 1000;
	private static final double ROUNDING = 1e-6;

	private ViewState state = new ViewState();
	/** The zone the server has a view open in, or null. A view changes the render distance it tells us. */
	private @Nullable String open;
	/** How many chunks around the body the server sends without a view. */
	private int bodyDistance;

	/** What the last update said besides the camera. */
	private OptionalInt sentFollowed = OptionalInt.empty();
	private OptionalInt sentSubject = OptionalInt.empty();
	private AudioMode sentAudio = AudioMode.CAMERA;

	private GhostView() {
	}

	public static GhostView get() {
		return INSTANCE;
	}

	public static void register() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> {
			INSTANCE.state = new ViewState();
			INSTANCE.open = null;
		});
		ClientPlayNetworking.registerGlobalReceiver(ZoneListPayload.TYPE, (payload, context) -> INSTANCE.state.zones(payload.zones()));
		ClientPlayNetworking.registerGlobalReceiver(ViewGrantedPayload.TYPE, (payload, context) -> {
			INSTANCE.open = payload.zoneId();
			INSTANCE.state.granted(payload.zoneId());
		});
		ClientPlayNetworking.registerGlobalReceiver(ViewRevokedPayload.TYPE, (payload, context) -> {
			INSTANCE.open = null;
			INSTANCE.state.revoked(payload.zoneId(), payload.reason());
		});
		ClientPlayNetworking.registerGlobalReceiver(TargetViewPayload.TYPE, (payload, context) -> CameraRig.get().targetView(payload));
	}

	/** Whether the server has a view open for the player, and so reports hits on the body. */
	public boolean isOpen() {
		return open != null;
	}

	public ViewState state() {
		return state;
	}

	/** Once per game tick, after the camera's own. */
	public void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		LocalPlayer body = minecraft.player;
		if (body == null) {
			return;
		}
		if (Replay.playing()) {
			// Only what is around the viewer is played.
			if (CameraRig.get().active()) {
				Pos camera = CameraRig.get().pose().pos();
				body.setPos(camera.x(), camera.y() - body.getEyeHeight(), camera.z());
			}
			return;
		}
		if (open == null && state.idle()) {
			bodyDistance = minecraft.options.getEffectiveRenderDistance();
		}
		if (!ClientPlayNetworking.canSend(CameraUpdatePayload.TYPE)) {
			return;
		}
		CameraRig rig = CameraRig.get();
		var dimension = body.level().dimension().identifier();
		OptionalInt followed = followed(rig);
		AudioMode audio = rig.hearsTarget() ? AudioMode.RUNNER : AudioMode.CAMERA;
		OptionalInt subject = AutoDirector.get().on() ? AutoDirector.get().subject().map(e -> OptionalInt.of(e.getId())).orElse(followed) : followed;
		if (!followed.equals(sentFollowed) || !subject.equals(sentSubject) || audio != sentAudio) {
			state.resend();
		}
		var update = rig.active()
				? state.tick(rig.pose(), dimension.toString(), rig::mayEnter, zone -> safeFor(body, zone, rig.pose().pos()), Util.getMillis() / MILLIS)
				: state.cameraOff();
		update.ifPresent(u -> {
			CameraPose pose = u instanceof ViewState.Update.Active(CameraPose p) ? p : rig.pose();
			ClientPlayNetworking.send(new CameraUpdatePayload(u instanceof ViewState.Update.Active, pose.pos().x(), pose.pos().y(), pose.pos().z(),
					pose.yaw(), pose.pitch(), dimension, followed, subject, audio));
			sentFollowed = followed;
			sentSubject = subject;
			sentAudio = audio;
		});
	}

	private static OptionalInt followed(CameraRig rig) {
		return rig.targetLost() ? OptionalInt.empty() : rig.target().map(t -> OptionalInt.of(t.getId())).orElse(OptionalInt.empty());
	}

	/** Where a camera move ends: a view shows nothing outside its zone, except what the body's own surroundings cover. */
	public Pos limit(Pos from, Pos to) {
		return edge(from, to).map(zone -> ZoneBounds.slide(zone.boxes(), from, to)).orElse(to);
	}

	/** How far from a target towards the camera one gets in the viewed zone. The body's surroundings do not count: a camera there would end the view. */
	public double reach(Pos from, Pos to) {
		return state.viewing().filter(zone -> zone.contains(from)).map(zone -> ZoneBounds.reach(zone.boxes(), from, to)).orElse(Double.POSITIVE_INFINITY);
	}

	/** Whether there is something to see at a place: everywhere the client knows, unless a zone is viewed. */
	public boolean covers(Pos pos) {
		return state.viewing().map(zone -> zone.contains(pos) || nearBody(pos)).orElse(true);
	}

	/** Whether a camera at this place would be sent what is at {@code thing}: its zone, or without one what is around the body. */
	public boolean shows(Pos camera, Pos thing) {
		return Replay.playing() || zoneAt(camera).map(zone -> zone.contains(thing)).orElseGet(() -> nearBody(thing));
	}

	/** Whether a camera can go straight from one place to another in the same zone, or around the body without touching a zone. */
	public boolean sameSurroundings(Pos from, Pos to) {
		if (Replay.playing()) {
			return true;
		}
		var zone = zoneAt(from);
		return zone.equals(zoneAt(to)) && zone.map(z -> ZoneBounds.reach(z.boxes(), from, to) >= distance(from, to) - ROUNDING)
				.orElseGet(() -> nearBody(from) && nearBody(to) && zonesHere().noneMatch(z -> ZoneBounds.crosses(z.boxes(), from, to)));
	}

	private static double distance(Pos a, Pos b) {
		return new Vec3(a.x(), a.y(), a.z()).distanceTo(new Vec3(b.x(), b.y(), b.z()));
	}

	private Optional<ZoneInfo> zoneAt(Pos pos) {
		return zonesHere().filter(z -> z.contains(pos)).findFirst();
	}

	private Stream<ZoneInfo> zonesHere() {
		String dimension = Minecraft.getInstance().level.dimension().identifier().toString();
		return state.zones().stream().filter(z -> z.dimension().equals(dimension));
	}

	/** The zone that a camera move must stay in, if any. */
	private Optional<ZoneInfo> edge(Pos from, Pos to) {
		// From outside, it has just jumped elsewhere and the server does not know yet.
		return state.viewing().filter(zone -> zone.contains(from) && !nearBody(to));
	}

	private boolean nearBody(Pos pos) {
		LocalPlayer body = Minecraft.getInstance().player;
		return body == null || near(body.getX(), body.getZ(), pos.x(), pos.z());
	}

	private boolean safeFor(LocalPlayer body, ZoneInfo zone, Pos camera) {
		// A view that is open has already taken what it takes.
		return zone.id().equals(open) || BodyGuard.safeToHold(body) || BodyGuard.touchesOnly(body.getRootVehicle(), (x, z) -> {
			int blockX = SectionPos.sectionToBlockCoord(x);
			int blockZ = SectionPos.sectionToBlockCoord(z);
			// A large zone is only sent around the camera.
			return near(blockX, blockZ, camera.x(), camera.z()) && zone.boxes().stream().anyMatch(b ->
					b.minX() < blockX + 16 && b.maxX() >= blockX && b.minZ() < blockZ + 16 && b.maxZ() >= blockZ);
		});
	}

	private boolean near(double x1, double z1, double x2, double z2) {
		return Math.abs(SectionPos.blockToSectionCoord(x1) - SectionPos.blockToSectionCoord(x2)) <= bodyDistance
				&& Math.abs(SectionPos.blockToSectionCoord(z1) - SectionPos.blockToSectionCoord(z2)) <= bodyDistance;
	}
}
