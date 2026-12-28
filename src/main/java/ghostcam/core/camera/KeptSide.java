package ghostcam.core.camera;

/** At which side of the player something is shown: at the left if there is room when a shot begins, and the same for as long as it lasts. Only if the room is gone it fades out, and in again at the other. */
public final class KeptSide {
	private static final int FADE = 6;
	/** The other side must have more than just enough room, or it would go to and fro. */
	private static final double MORE = 10;

	private boolean right;
	private int in = FADE;
	private boolean unseen = true;
	private double left;
	private double rightRoom;

	/** Once per frame: what is free at each side beyond what is needed; less than 0 is too little. */
	public void room(double left, double right) {
		this.left = left;
		this.rightRoom = right;
		if (unseen) {
			if (this.right ? left >= MORE : mustChange()) {
				this.right = !this.right;
			}
			in = FADE;
			unseen = false;
		}
	}

	/** The next frame is another picture, so nobody sees a change. */
	public void cut() {
		unseen = true;
	}

	public void tick() {
		boolean change = mustChange();
		if (change && in == 0) {
			right = !right;
			change = false;
		}
		in = Math.clamp(in + (change ? -1 : 1), 0, FADE);
	}

	private boolean mustChange() {
		return (right ? rightRoom : left) < 0 && (right ? left : rightRoom) >= MORE;
	}

	public boolean right() {
		return right;
	}

	/** From 0 to 1. */
	public double shown() {
		return in / (double) FADE;
	}
}
