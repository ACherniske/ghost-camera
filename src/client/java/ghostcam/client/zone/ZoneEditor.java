package ghostcam.client.zone;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.ui.CameraHud;
import ghostcam.client.view.GhostView;
import ghostcam.core.geom.Box3i;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ZoneEditPayload;
import ghostcam.net.ZoneEditResultPayload;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Marks a box by two corners, outlines zones, and asks the server for changes to them. */
public final class ZoneEditor {
	private static final ZoneEditor INSTANCE = new ZoneEditor();
	private static final int MARK = 0xFFFFD040;
	private static final int ZONE = 0xFF40C0FF;
	private static final int AREA = 0xFF60E060;
	private static final String OVERLAPS = "overlaps ";

	private @Nullable BlockPos first;
	private @Nullable BlockPos second;
	/** Where the corners are. */
	private String dimension = "";
	/** The zone whose outlines are on, or empty. */
	private String outlined = "";
	/** Whether the edit that waits for an answer uses up the marked box. */
	private boolean usesBox;

	private ZoneEditor() {
	}

	public static ZoneEditor get() {
		return INSTANCE;
	}

	public static void register() {
		ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> INSTANCE.forget());
		ClientPlayNetworking.registerGlobalReceiver(ZoneEditResultPayload.TYPE, (payload, context) -> INSTANCE.answered(payload.refused()));
	}

	/** As when joining a world. */
	public void forget() {
		first = null;
		second = null;
		outlined = "";
		usesBox = false;
	}

	/** The marked box, once it has both corners. */
	public Optional<Box3i> box() {
		return first == null || second == null || !dimension.equals(here()) ? Optional.empty()
				: Optional.of(Box3i.of(first.getX(), first.getY(), first.getZ(), second.getX(), second.getY(), second.getZ()));
	}

	/** Marks the next corner; after two it starts over. */
	public void markCorner() {
		BlockPos at = corner();
		if (first == null || second != null || !dimension.equals(here())) {
			first = at;
			second = null;
			dimension = here();
			CameraFile.tell(Component.translatable("ghostcam.edit.corner", at.getX(), at.getY(), at.getZ()));
			return;
		}
		second = at;
		CameraFile.tell(Component.translatable("ghostcam.edit.box", describe(box().orElseThrow())));
	}

	/** The block the camera is in, or without the camera the one looked at, or else the feet. */
	private static BlockPos corner() {
		Minecraft minecraft = Minecraft.getInstance();
		CameraRig rig = CameraRig.get();
		if (rig.active()) {
			var pos = rig.pose().pos();
			return BlockPos.containing(pos.x(), pos.y(), pos.z());
		}
		return minecraft.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK ? hit.getBlockPos() : minecraft.player.blockPosition();
	}

	public static Component describe(Box3i box) {
		return Component.translatable("ghostcam.edit.size", box.maxX() - box.minX() + 1, box.maxY() - box.minY() + 1, box.maxZ() - box.minZ() + 1,
				ChunkPlanner.chunkCount(box));
	}

	private static String here() {
		return Minecraft.getInstance().level.dimension().identifier().toString();
	}

	/** The zones of this dimension that the player may edit. */
	private static List<ZoneInfo> own() {
		return GhostView.get().state().zones().stream().filter(z -> z.rights().isPresent() && z.dimension().equals(here())).toList();
	}

	public static Optional<ZoneInfo> zone(String id) {
		return GhostView.get().state().zones().stream().filter(z -> z.id().equals(id)).findFirst();
	}

	public boolean outlined(String zone) {
		return outlined.equals(zone);
	}

	public void outline(String zone, boolean on) {
		outlined = on ? zone : "";
	}

	/** Asks the server for a change. The zones come back changed, and the answer is shown above the hotbar. */
	public void ask(ZoneEdit edit) {
		if (!ClientPlayNetworking.canSend(ZoneEditPayload.TYPE)) {
			CameraFile.tell(Component.translatable("ghostcam.edit.no_server"));
			return;
		}
		usesBox = edit instanceof ZoneEdit.Create || edit instanceof ZoneEdit.AddBox || edit instanceof ZoneEdit.PutArea(String z, var area)
				&& box().filter(area.boxes()::contains).isPresent();
		ClientPlayNetworking.send(new ZoneEditPayload(edit));
	}

	private void answered(Optional<String> refused) {
		if (refused.isPresent()) {
			CameraFile.tell(why(refused.get()));
			return;
		}
		CameraFile.tell(Component.translatable("ghostcam.edit.done"));
		if (usesBox) {
			first = null;
			second = null;
		}
	}

	private static Component why(String reason) {
		if (reason.startsWith(OVERLAPS)) {
			String other = reason.substring(OVERLAPS.length());
			return Component.translatable("ghostcam.edit.refused.overlaps", zone(other).map(ZoneInfo::name).orElse(other));
		}
		return Component.translatableWithFallback("ghostcam.edit.refused." + reason.replace(' ', '_'), reason);
	}

	/** Once per game tick, which is also how long an outline lasts. */
	public void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || CameraHud.get().cleanView()) {
			return;
		}
		boolean marking = first != null && dimension.equals(here());
		for (ZoneInfo zone : own()) {
			// The others too while marking, as zones may not overlap.
			if (marking || outlined(zone.id())) {
				zone.boxes().forEach(b -> draw(b, ZONE));
				zone.areas().forEach(a -> a.boxes().forEach(b -> draw(b, AREA)));
			}
		}
		if (marking) {
			BlockPos to = second != null ? second : corner();
			draw(Box3i.of(first.getX(), first.getY(), first.getZ(), to.getX(), to.getY(), to.getZ()), MARK);
		}
	}

	private static void draw(Box3i box, int colour) {
		Gizmos.cuboid(new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1, box.maxY() + 1, box.maxZ() + 1), GizmoStyle.stroke(colour));
	}
}
