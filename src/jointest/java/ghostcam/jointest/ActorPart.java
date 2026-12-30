package ghostcam.jointest;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.world.effect.MobEffects;

/** Opens what is in front, and runs in a circle for as long as it is made fast. */
final class ActorPart {
	private static final int LONGEST = 6000;
	private static final float TURN = 3;

	private final ClientGameTestContext context;

	ActorPart(ClientGameTestContext context) {
		this.context = context;
	}

	void play(int port) {
		JoinTest.connect(context, port);
		boolean was = false;
		boolean ran = false;
		for (int i = 0; i < LONGEST; i++) {
			context.waitTick();
			boolean in = context.computeOnClient(mc -> mc.player != null && mc.level != null);
			if (!in && was) {
				return;
			}
			if (!in) {
				continue;
			}
			was = true;
			boolean runs = context.computeOnClient(mc -> mc.player.isAlive() && mc.player.hasEffect(MobEffects.SPEED));
			if (runs != ran) {
				if (runs) {
					context.getInput().holdKey(o -> o.keyUp);
				} else {
					context.getInput().releaseKey(o -> o.keyUp);
				}
				ran = runs;
			}
			if (runs) {
				context.runOnClient(mc -> mc.player.setYRot(mc.player.getYRot() + TURN));
			} else if (i % 20 == 0 && context.computeOnClient(mc -> mc.player.isAlive() && mc.player.containerMenu == mc.player.inventoryMenu && mc.player.getX() > CameraPart.NEAR_THE_CHEST)) {
				context.getInput().pressKey(o -> o.keyUse);
			}
		}
		throw new AssertionError("still on the server, or never there: " + was);
	}
}
