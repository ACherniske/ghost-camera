package ghostcam.client.camera;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What somebody sees from one place towards another. Minecraft's own looks through powder snow, as one can walk into it. */
public final class SightLine extends ClipContext {
	/** Whoever is in the snow looks out of it. */
	private final BlockPos start;
	private final boolean glassToo;

	public SightLine(Vec3 from, Vec3 to, Entity target) {
		this(from, to, target, false);
	}

	private SightLine(Vec3 from, Vec3 to, Entity target, boolean glassToo) {
		super(from, to, Block.VISUAL, Fluid.NONE, target);
		start = BlockPos.containing(from);
		this.glassToo = glassToo;
	}

	/** As far as the room goes: glass ends it too. */
	public static SightLine inside(Vec3 from, Vec3 to, Entity target) {
		return new SightLine(from, to, target, true);
	}

	@Override
	public VoxelShape getBlockShape(BlockState state, BlockGetter level, BlockPos pos) {
		if (state.is(Blocks.POWDER_SNOW) && !pos.equals(start)) {
			return Shapes.block();
		}
		VoxelShape seen = super.getBlockShape(state, level, pos);
		return glassToo && seen.isEmpty() ? state.getCollisionShape(level, pos) : seen;
	}
}
