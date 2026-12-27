package ghostcam.core.director;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Whom the film is about when there are several: whoever has clearly the most going on, but nobody is left at once. */
public final class Spotlight {
	/**
	 * What is seen of somebody.
	 *
	 * @param hunted whether a hostile mob is after them, or they fight one
	 * @param hurt whether they are being hurt
	 * @param weak whether they have little health left
	 * @param moves whether they walk
	 */
	public record Signs(boolean hunted, boolean hurt, boolean weak, boolean moves) {
	}

	/** What each of it is worth. */
	private static final double HUNTED = 3;
	private static final double HURT = 2;
	private static final double WEAK_IN_DANGER = 2;
	private static final double FOUND = 2;
	private static final double MOVES = 0.5;
	private static final double IDLE = -1;
	/** Another one must have so much more going on. */
	private static final double CLEARLY = 1.5;
	/** So much is danger. */
	private static final double DANGER = 2.5;
	/** Seconds for which a sign counts after it was last there. */
	private static final double DANGER_LASTS = 4;
	private static final double FOUND_LASTS = 3;
	/** Whoever picks things up all the time has found nothing: so many seconds without any must have passed. */
	private static final double FOUND_AGAIN = 20;
	/** Whoever has not moved for so many seconds stands about. */
	private static final double STANDS_ABOUT = 15;
	/** Seconds for which somebody is shown at least; if another one is in danger; and if the user chose them. */
	private static final double STAYS = 8;
	private static final double STAYS_LESS = 5;
	private static final double STAYS_CHOSEN = 20;

	private static final class Seen {
		private double hunted = Double.NEGATIVE_INFINITY;
		private double hurt = Double.NEGATIVE_INFINITY;
		private double found = Double.NEGATIVE_INFINITY;
		private double pickedUp = Double.NEGATIVE_INFINITY;
		private double moved;
		private boolean weak;

		private Seen(double now) {
			moved = now;
		}

		private double worth(double now) {
			boolean danger = now - hunted < DANGER_LASTS || now - hurt < DANGER_LASTS;
			return (now - hunted < DANGER_LASTS ? HUNTED : now - hurt < DANGER_LASTS ? HURT : 0)
					+ (danger && weak ? WEAK_IN_DANGER : 0)
					+ (now - found < FOUND_LASTS ? FOUND : 0)
					+ (now - moved < 1 ? MOVES : now - moved >= STANDS_ABOUT ? IDLE : 0);
		}
	}

	private final Map<UUID, Seen> all = new HashMap<>();
	private double since = Double.NEGATIVE_INFINITY;
	private boolean byHand;

	/** Somebody is shown from now on; {@code byHand} if the user wanted them. */
	public void chosen(double now, boolean byHand) {
		since = now;
		this.byHand = byHand;
	}

	/** Somebody has picked something up. */
	public void found(UUID who, double now) {
		Seen seen = seen(who, now);
		seen.found = now - seen.pickedUp >= FOUND_AGAIN ? now : seen.found;
		seen.pickedUp = now;
	}

	/** Who is to be shown now, if {@code on} is shown and these can be. */
	public UUID step(UUID on, Map<UUID, Signs> signs, double now) {
		UUID best = best(signs, now).orElse(on);
		if (best.equals(on) || !all.containsKey(on)) {
			return on;
		}
		double worth = all.get(best).worth(now);
		if (worth - all.get(on).worth(now) < CLEARLY || now - since < (byHand ? STAYS_CHOSEN : worth >= DANGER ? STAYS_LESS : STAYS)) {
			return on;
		}
		chosen(now, false);
		return best;
	}

	/** Who of these has the most going on. */
	public Optional<UUID> best(Map<UUID, Signs> signs, double now) {
		all.keySet().retainAll(signs.keySet());
		signs.forEach((who, sign) -> {
			Seen seen = seen(who, now);
			seen.hunted = sign.hunted() ? now : seen.hunted;
			seen.hurt = sign.hurt() ? now : seen.hurt;
			seen.moved = sign.moves() ? now : seen.moved;
			seen.weak = sign.weak();
		});
		return signs.keySet().stream().max((a, b) -> Double.compare(all.get(a).worth(now), all.get(b).worth(now)));
	}

	public void reset() {
		all.clear();
		since = Double.NEGATIVE_INFINITY;
		byHand = false;
	}

	private Seen seen(UUID who, double now) {
		return all.computeIfAbsent(who, w -> new Seen(now));
	}
}
