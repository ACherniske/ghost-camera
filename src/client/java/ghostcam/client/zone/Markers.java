package ghostcam.client.zone;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.ClientSettings.ZonesShown;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gizmos.GizmoProperties;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

/** Zones, areas and cameras in the world, for whoever sets them up. Never in the director's picture. */
public final class Markers {
	private static final int MARK = 0xFFFFD040;
	private static final int ZONE = 0xFF40C0FF;
	private static final int AREA = 0xFF60E060;
	private static final int OWN = 0xFFFFFFFF;
	private static final int SHARED = 0xFFFFA040;
	private static final float LINE = 2.5f;
	/** What a camera sees is drawn this far, this wide for the game's own field of view. */
	private static final double VIEW_LENGTH = 1.5;
	private static final double ASPECT = 16 / 9.0;
	private static final double NORMAL_FOV = 70;
	/** One nearer than this is the one looked through, or would fill the picture. */
	private static final double TOO_NEAR = 1;
	/** Names grow with the distance, so that they can be read. */
	private static final double NAME_SIZE = 0.07;
	private static final float SMALLEST_NAME = 0.32f;
	private static final float BIGGEST_NAME = 8;
	/** From the middle of a head to its lower end, which is where its model stands. */
	private static final float HALF_HEAD = 0.25f;

	/** @param own saved by the player, and not shared in a zone */
	private record Shown(Camera camera, String name, boolean own) {
	}

	private Markers() {
	}

	public static void register() {
		LevelRenderEvents.COLLECT_SUBMITS.register(Markers::heads);
	}

	private static ClientSettings settings() {
		return SettingsFile.get().settings();
	}

	private static boolean hidden() {
		return Minecraft.getInstance().level == null || CameraHud.get().cleanView() || AutoDirector.get().on();
	}

	private static Vec3 eye() {
		return Minecraft.getInstance().gameRenderer.mainCamera().position();
	}

	private static List<ZoneInfo> zonesHere() {
		return GhostView.get().state().zones().stream().filter(z -> z.dimension().equals(ZoneEditor.here())).toList();
	}

	private static List<Shown> cameras() {
		var all = new ArrayList<Shown>();
		if (hidden() || !settings().on(Toggle.SHOW_CAMERAS)) {
			return all;
		}
		CameraFile.get().cameras().all().stream().filter(c -> c.dimension().equals(ZoneEditor.here())).forEach(c -> all.add(new Shown(c.camera(), c.number() + ": " + c.camera().name(), true)));
		zonesHere().forEach(z -> z.cameras().forEach(c -> all.add(new Shown(c, c.name(), false))));
		double far = settings().markers().distance();
		all.removeIf(c -> {
			double distance = at(c.camera).distanceTo(eye());
			return distance < TOO_NEAR || distance > far;
		});
		return all;
	}

	private static Vec3 at(Camera camera) {
		return new Vec3(camera.pos().x(), camera.pos().y(), camera.pos().z());
	}

	/** Once per game tick, which is also how long a line lasts. */
	static void tick(ZoneEditor editor) {
		if (hidden()) {
			return;
		}
		var marked = editor.marking();
		ZonesShown wanted = settings().markers().zones();
		for (ZoneInfo zone : zonesHere()) {
			// Those of the player too while marking, as zones may not overlap.
			boolean editing = zone.rights().isPresent() && (editor.outlined(zone.id()) || marked.isPresent() && wanted != ZonesShown.OFF);
			if (editing || wanted == ZonesShown.ALWAYS && zone.boxes().stream().anyMatch(Markers::near)) {
				zone(zone);
			}
		}
		marked.ifPresent(box -> box(box, MARK));
		for (Shown camera : cameras()) {
			camera(camera);
		}
	}

	private static AABB space(Box3i box) {
		return new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1);
	}

	private static boolean near(Box3i box) {
		return Math.sqrt(space(box).distanceToSqr(eye())) <= settings().markers().distance();
	}

	private static void zone(ZoneInfo zone) {
		zone.boxes().forEach(b -> box(b, ZONE));
		name(zone.name(), above(zone.boxes().getFirst()), ZONE);
		if (settings().on(Toggle.AREAS)) {
			zone.areas().forEach(a -> {
				a.boxes().forEach(b -> box(b, AREA));
				name(a.name(), space(a.boxes().getFirst()).getCenter(), AREA);
			});
		}
	}

	private static Vec3 above(Box3i box) {
		var space = space(box);
		return new Vec3(space.getCenter().x, space.maxY + 0.5, space.getCenter().z);
	}

	private static void box(Box3i box, int color) {
		seen(Gizmos.cuboid(space(box), GizmoStyle.stroke(color)));
	}

	private static void name(String name, Vec3 at, int color) {
		if (settings().on(Toggle.MARKER_NAMES)) {
			float size = (float) Math.clamp(at.distanceTo(eye()) * NAME_SIZE, SMALLEST_NAME, BIGGEST_NAME);
			seen(Gizmos.billboardText(name, at, TextGizmo.Style.forColorAndCentered(color).withScale(size)));
		}
	}

	private static void seen(GizmoProperties line) {
		if (settings().on(Toggle.MARKERS_THROUGH_WALLS)) {
			line.setAlwaysOnTop();
		}
	}

	private static void camera(Shown shown) {
		var camera = shown.camera;
		int color = shown.own ? OWN : SHARED;
		Vec3 at = at(camera);
		name(shown.name, at.add(0, 0.7, 0), color);
		if (!settings().on(Toggle.CAMERA_VIEWS)) {
			return;
		}
		var ahead = Vec3.directionFromRotation(camera.pitch(), camera.yaw());
		var up = Vec3.directionFromRotation(camera.pitch() - 90, camera.yaw());
		double high = VIEW_LENGTH * Math.tan(Math.toRadians(camera.fov() == null ? NORMAL_FOV : camera.fov()) / 2);
		Vec3 right = ahead.cross(up).scale(high * ASPECT);
		Vec3 middle = at.add(ahead.scale(VIEW_LENGTH));
		up = up.scale(high);
		var corners = List.of(middle.add(up).add(right), middle.add(up).subtract(right), middle.subtract(up).subtract(right), middle.subtract(up).add(right));
		for (int i = 0; i < corners.size(); i++) {
			seen(Gizmos.line(at, corners.get(i), color, LINE));
			seen(Gizmos.line(corners.get(i), corners.get((i + 1) % corners.size()), color, LINE));
		}
	}

	private static void heads(LevelRenderContext context) {
		var minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null) {
			return;
		}
		var cameras = cameras();
		if (cameras.isEmpty()) {
			return;
		}
		var stack = new ItemStack(Items.PLAYER_HEAD);
		stack.set(DataComponents.PROFILE, ResolvableProfile.createResolved(minecraft.player.getGameProfile()));
		var model = new ItemStackRenderState();
		minecraft.getItemModelResolver().updateForTopItem(model, stack, ItemDisplayContext.NONE, minecraft.level, null, 0);
		var pose = context.poseStack();
		Vec3 eye = context.levelState().cameraRenderState.pos;
		for (Shown shown : cameras) {
			var at = at(shown.camera).subtract(eye);
			pose.pushPose();
			pose.translate(at.x, at.y, at.z);
			pose.mulPose(new Matrix4f().rotateY((float) Math.toRadians(-shown.camera.yaw())).rotateX((float) Math.toRadians(shown.camera.pitch())));
			pose.translate(0, HALF_HEAD, 0);
			model.submit(pose, context.submitNodeCollector(), LightCoordsUtil.FULL_BRIGHT, OverlayTexture.NO_OVERLAY, 0);
			pose.popPose();
		}
	}
}
