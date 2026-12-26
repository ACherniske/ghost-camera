package ghostcam.server;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** Sends viewers the pictures of the maps in the hands of the player they follow. Minecraft sends them only to who holds them. */
final class TargetMaps {
	/** Ticks between two looks: a map that is being explored changes all the time. */
	private static final int EVERY = 5;
	private static final int SIZE = 128;

	private record Sent(MapId id, byte[] colors, List<MapDecoration> marks) {
	}

	private final Map<UUID, Map<InteractionHand, Sent>> last = new HashMap<>();

	void tick(ServerPlayer viewer, ServerPlayer target, int tick) {
		if (tick % EVERY != 0) {
			return;
		}
		var before = last.computeIfAbsent(viewer.getUUID(), v -> new HashMap<>());
		for (InteractionHand hand : InteractionHand.values()) {
			MapId id = target.getItemInHand(hand).get(DataComponents.MAP_ID);
			MapItemSavedData map = id == null ? null : MapItem.getSavedData(id, target.level());
			if (map == null) {
				before.remove(hand);
				continue;
			}
			Sent sent = before.get(hand);
			boolean known = sent != null && sent.id.equals(id);
			var marks = new ArrayList<MapDecoration>();
			map.getDecorations().forEach(marks::add);
			boolean painted = !known || !Arrays.equals(sent.colors, map.colors);
			if (!painted && sent.marks.equals(marks)) {
				continue;
			}
			byte[] colors = painted ? map.colors.clone() : sent.colors;
			before.put(hand, new Sent(id, colors, marks));
			viewer.connection.send(new ClientboundMapItemDataPacket(id, map.scale, map.locked, marks, painted ? new MapItemSavedData.MapPatch(0, 0, SIZE, SIZE, colors) : null));
		}
	}

	void forget(ServerPlayer viewer) {
		last.remove(viewer.getUUID());
	}
}
