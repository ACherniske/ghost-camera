package ghostcam.client.zone;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.view.GhostView;
import ghostcam.core.geom.Box3i;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ZoneEditPayload;
import ghostcam.net.ZoneEditResultPayload;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.jspecify.annotations.Nullable;

/** Marks a box by two corners, and asks the server for changes to them. */
public final class ZoneEditor {
	private static final ZoneEditor INSTANCE = new ZoneEditor();
	private static final String OVERLAPS = "overlaps ";

	private @Nullable BlockPos first;
	private @Nullable BlockPos second;
	/** Where the corners are. */
	private String dimension = "";
	/** The zone whose outlines are on, or empty. */
	private String outlined = "";
	/** What the server has not answered yet, the first one first. */
	private final Deque<Asked> asked = new ArrayDeque<>();

	/** @param usesBox whether it uses up the marked box */
	private record Asked(ZoneEdit edit, boolean usesBox) {
	}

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
		asked.clear();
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

	static String here() {
		return Minecraft.getInstance().level.dimension().identifier().toString();
	}

	/** The zones of this dimension that the player may edit. */
	public static List<ZoneInfo> editable() {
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
		boolean usesBox = edit instanceof ZoneEdit.Create || edit instanceof ZoneEdit.AddBox || edit instanceof ZoneEdit.PutArea(String z, var area)
				&& box().filter(area.boxes()::contains).isPresent();
		asked.add(new Asked(edit, usesBox));
		ClientPlayNetworking.send(new ZoneEditPayload(edit));
	}

	/** An area as it will be once the server has done all it was asked for. */
	public Area expected(String zone, Area known) {
		Area area = known;
		for (Asked one : asked) {
			if (one.edit() instanceof ZoneEdit.PutArea(String z, Area put) && z.equals(zone) && put.id().equals(known.id())) {
				area = put;
			}
		}
		return area;
	}

	private void answered(Optional<String> refused) {
		Asked done = asked.poll();
		if (refused.isPresent()) {
			CameraFile.tell(why(refused.get()));
			return;
		}
		CameraFile.tell(Component.translatable("ghostcam.edit.done"));
		if (done != null && done.usesBox()) {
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

	/** Once per game tick. */
	public void tick() {
		Markers.tick(this);
	}

	/** The box so far, up to where the second corner would be. */
	Optional<Box3i> marking() {
		if (first == null || !dimension.equals(here())) {
			return Optional.empty();
		}
		BlockPos to = second != null ? second : corner();
		return Optional.of(Box3i.of(first.getX(), first.getY(), first.getZ(), to.getX(), to.getY(), to.getZ()));
	}
}
