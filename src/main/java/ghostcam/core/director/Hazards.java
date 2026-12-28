package ghostcam.core.director;

import ghostcam.core.geom.Pos;
import org.jspecify.annotations.Nullable;

/** Finds what may hurt somebody on the way ahead. */
public final class Hazards {
	/** What there is in a block. Water is as good as {@link #SOLID}: nobody is hurt who falls into it. */
	public enum Block {
		FREE, SOLID, LAVA, FIRE, MAGMA, SPIKES
	}

	public enum Kind {
		LAVA, FIRE, MAGMA, SPIKES, DROP
	}

	public interface Ground {
		Block at(int x, int y, int z);
	}

	/**
	 * @param at where on the way it begins
	 * @param distance how far it is to there
	 */
	public record Hazard(Kind kind, Pos at, double distance) {
	}

	private static final double STEP = 0.5;
	/** A fall over so many blocks hurts. */
	private static final int DEEP = 4;
	/** How far down lava is looked for under somebody in the air. */
	private static final int UNDER = 8;

	private Hazards() {
	}

	/** The first on the way from {@code feet} in Minecraft's direction {@code yaw}, or right beside it; null if there is none within {@code far} blocks or before a wall. */
	public static @Nullable Hazard ahead(Pos feet, double yaw, double far, Ground ground) {
		double x = -Math.sin(Math.toRadians(yaw));
		double z = Math.cos(Math.toRadians(yaw));
		int y = block(feet.y() + 0.01);
		for (double gone = 0; gone <= far; gone += STEP) {
			double px = feet.x() + x * gone;
			double pz = feet.z() + z * gone;
			int bx = block(px);
			int bz = block(pz);
			if (ground.at(bx, y, bz) == Block.SOLID) {
				y++;
				if (ground.at(bx, y, bz) == Block.SOLID) {
					return null;
				}
			}
			int fall = 0;
			while (fall < DEEP && ground.at(bx, y, bz) == Block.FREE && ground.at(bx, y - 1, bz) == Block.FREE) {
				y--;
				fall++;
			}
			Pos at = new Pos(px, y, pz);
			if (fall == DEEP) {
				// Who is in the air already is not warned any more.
				return gone == 0 ? null : new Hazard(Kind.DROP, new Pos(px, y + DEEP, pz), gone);
			}
			for (int beside = 0; beside <= 2; beside++) {
				double off = beside == 0 ? 0 : beside == 1 ? 1 : -1;
				Kind kind = kind(block(px - z * off), y, block(pz + x * off), ground);
				if (kind != null && gone > 0) {
					return new Hazard(kind, new Pos(at.x() - z * off, y, at.z() + x * off), gone);
				}
			}
		}
		return null;
	}

	/** Whether there is lava or a deep hole under somebody in the air. */
	public static boolean over(Pos feet, Ground ground) {
		int x = block(feet.x());
		int z = block(feet.z());
		int y = block(feet.y());
		for (int down = 0; down < UNDER; down++) {
			Block block = ground.at(x, y - down, z);
			if (block != Block.FREE) {
				return block == Block.LAVA;
			}
		}
		return true;
	}

	/** What hurts somebody who goes there, on the floor or in it. */
	private static @Nullable Kind kind(int x, int y, int z, Ground ground) {
		Block here = ground.at(x, y, z);
		return switch (here == Block.FREE ? ground.at(x, y - 1, z) : here) {
			case LAVA -> Kind.LAVA;
			case FIRE -> Kind.FIRE;
			case MAGMA -> Kind.MAGMA;
			case SPIKES -> Kind.SPIKES;
			case FREE, SOLID -> null;
		};
	}

	private static int block(double at) {
		return (int) Math.floor(at);
	}
}
