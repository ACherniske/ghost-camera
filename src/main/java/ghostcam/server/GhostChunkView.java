package ghostcam.server;

import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.view.ChunkPlan;
import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.world.level.ChunkPos;

/**
 * The chunks a ghost viewer is sent, as packed {@link ChunkPos} longs: the zone's chunks plus one ring
 * around them. The client only draws a chunk once all 8 chunks around it are loaded, so without the
 * ring the zone's outermost chunks would never render (vanilla's square view has the same ring).
 * Ring chunks are tracked but not "in view distance", like vanilla's. Record equality lets ChunkMap's
 * "view changed?" check compare views.
 *
 * @param chunks the zone chunks in view
 * @param ring   chunks touching {@code chunks} (diagonals included) that are not in it
 */
public record GhostChunkView(Set<Long> chunks, Set<Long> ring) implements ChunkTrackingView {
	public GhostChunkView {
		chunks = Set.copyOf(chunks);
		ring = Set.copyOf(ring);
	}

	/** Every chunk the plan keeps resident, plus the ring. */
	public static GhostChunkView wholeZone(ChunkPlan plan) {
		Set<Long> core = new HashSet<>();
		for (ChunkXZ c : plan.resident()) {
			core.add(ChunkPos.pack(c.x(), c.z()));
		}
		return withRing(core);
	}

	/** Zone chunks within the square of viewDistance chunks around the camera's chunk, plus the ring. */
	public static GhostChunkView streaming(Set<ChunkXZ> zoneChunks, ChunkXZ camera, int viewDistance) {
		Set<Long> core = new HashSet<>();
		for (int x = camera.x() - viewDistance; x <= camera.x() + viewDistance; x++) {
			for (int z = camera.z() - viewDistance; z <= camera.z() + viewDistance; z++) {
				if (zoneChunks.contains(new ChunkXZ(x, z))) {
					core.add(ChunkPos.pack(x, z));
				}
			}
		}
		return withRing(core);
	}

	private static GhostChunkView withRing(Set<Long> core) {
		Set<Long> ring = new HashSet<>();
		for (long packed : core) {
			int x = ChunkPos.getX(packed);
			int z = ChunkPos.getZ(packed);
			for (int dx = -1; dx <= 1; dx++) {
				for (int dz = -1; dz <= 1; dz++) {
					long n = ChunkPos.pack(x + dx, z + dz);
					if (!core.contains(n)) {
						ring.add(n);
					}
				}
			}
		}
		return new GhostChunkView(core, ring);
	}

	/**
	 * Like {@link ChunkTrackingView#difference}, but when either view is a ghost view it reports only
	 * the chunks one view tracks and the other does not. Vanilla's own version handles only two square
	 * views and otherwise forgets every chunk and sends them all again, which blanks the client's view.
	 */
	public static void difference(ChunkTrackingView from, ChunkTrackingView to, Consumer<ChunkPos> onEnter,
			Consumer<ChunkPos> onLeave) {
		if (!(from instanceof GhostChunkView) && !(to instanceof GhostChunkView)) {
			ChunkTrackingView.difference(from, to, onEnter, onLeave);
			return;
		}
		if (from.equals(to)) {
			return;
		}
		from.forEach(pos -> {
			if (!to.contains(pos)) {
				onLeave.accept(pos);
			}
		});
		to.forEach(pos -> {
			if (!from.contains(pos)) {
				onEnter.accept(pos);
			}
		});
	}

	@Override
	public boolean contains(int chunkX, int chunkZ, boolean includeNeighbors) {
		long packed = ChunkPos.pack(chunkX, chunkZ);
		return chunks.contains(packed) || (includeNeighbors && ring.contains(packed));
	}

	@Override
	public void forEach(Consumer<ChunkPos> consumer) {
		for (long packed : chunks) {
			consumer.accept(ChunkPos.unpack(packed));
		}
		for (long packed : ring) {
			consumer.accept(ChunkPos.unpack(packed));
		}
	}
}
