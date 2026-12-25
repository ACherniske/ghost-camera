package ghostcam.core.view;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.ChunkXZ;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.Zone;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class ChunkPlanner {
	/** Streaming mode keeps chunks within this many chunks of each saved camera. */
	public static final int PREFETCH_RADIUS = 3;

	private ChunkPlanner() {
	}

	/** For boxes that nobody has checked yet: too large ones are too many chunks to list. */
	public static long chunkCount(Box3i b) {
		return (chunk(b.maxX()) - chunk(b.minX()) + 1L) * (chunk(b.maxZ()) - chunk(b.minZ()) + 1L);
	}

	public static Set<ChunkXZ> chunksOf(List<Box3i> boxes) {
		Set<ChunkXZ> out = new HashSet<>();
		for (Box3i b : boxes) {
			for (int cx = chunk(b.minX()); cx <= chunk(b.maxX()); cx++) {
				for (int cz = chunk(b.minZ()); cz <= chunk(b.maxZ()); cz++) {
					out.add(new ChunkXZ(cx, cz));
				}
			}
		}
		return out;
	}

	/**
	 * Chunk slots in the smallest square (around a centre chunk) that covers every box. The client
	 * allocates storage for this whole square, so it, not the zone's chunk count, is the memory cost.
	 */
	public static long coveringSquareChunks(List<Box3i> boxes) {
		long minX = Long.MAX_VALUE, maxX = Long.MIN_VALUE, minZ = Long.MAX_VALUE, maxZ = Long.MIN_VALUE;
		for (Box3i b : boxes) {
			minX = Math.min(minX, chunk(b.minX()));
			maxX = Math.max(maxX, chunk(b.maxX()));
			minZ = Math.min(minZ, chunk(b.minZ()));
			maxZ = Math.max(maxZ, chunk(b.maxZ()));
		}
		long centerX = Math.floorDiv(minX + maxX, 2L);
		long centerZ = Math.floorDiv(minZ + maxZ, 2L);
		long radius = Math.max(Math.max(maxX - centerX, centerX - minX), Math.max(maxZ - centerZ, centerZ - minZ));
		long side = 2 * radius + 1;
		return side * side;
	}

	public static ChunkPlan plan(Zone zone, ServerConfig cfg) {
		Set<ChunkXZ> zoneChunks = chunksOf(zone.boxes());
		if (coveringSquareChunks(zone.boxes()) <= cfg.wholeZoneMaxChunks()) {
			return covering(ViewMode.WHOLE_ZONE, zoneChunks, zoneChunks);
		}
		Set<ChunkXZ> resident = new HashSet<>();
		for (Camera c : zone.cameras()) {
			int ccx = chunk((int) Math.floor(c.pos().x()));
			int ccz = chunk((int) Math.floor(c.pos().z()));
			for (int dx = -PREFETCH_RADIUS; dx <= PREFETCH_RADIUS; dx++) {
				for (int dz = -PREFETCH_RADIUS; dz <= PREFETCH_RADIUS; dz++) {
					ChunkXZ chunk = new ChunkXZ(ccx + dx, ccz + dz);
					if (zoneChunks.contains(chunk)) {
						resident.add(chunk);
					}
				}
			}
		}
		return covering(ViewMode.STREAMING, resident, zoneChunks);
	}

	/** Plan whose centre/radius cover {@code resident}; an empty set is centred on the zone with radius 0. */
	private static ChunkPlan covering(ViewMode mode, Set<ChunkXZ> resident, Set<ChunkXZ> zoneChunks) {
		Set<ChunkXZ> basis = resident.isEmpty() ? zoneChunks : resident;
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
		for (ChunkXZ c : basis) {
			minX = Math.min(minX, c.x());
			maxX = Math.max(maxX, c.x());
			minZ = Math.min(minZ, c.z());
			maxZ = Math.max(maxZ, c.z());
		}
		ChunkXZ center = new ChunkXZ(Math.floorDiv(minX + maxX, 2), Math.floorDiv(minZ + maxZ, 2));
		int radius = resident.isEmpty() ? 0
				: Math.max(Math.max(maxX - center.x(), center.x() - minX), Math.max(maxZ - center.z(), center.z() - minZ));
		return new ChunkPlan(mode, resident, center, radius);
	}

	private static int chunk(int block) {
		return Math.floorDiv(block, 16);
	}
}
