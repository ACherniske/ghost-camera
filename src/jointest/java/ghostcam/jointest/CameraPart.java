package ghostcam.jointest;

import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.view.GhostView;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.director.Shot;
import ghostcam.test.client.FrameProbe;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Films the actor 3000 blocks away, while the body stays where it is. */
final class CameraPart {
	static final int NEAR_THE_CHEST = 2900;
	private static final BlockPos CHEST = new BlockPos(3000, -60, 3002);

	private final ClientGameTestContext context;

	CameraPart(ClientGameTestContext context) {
		this.context = context;
	}

	void play(int port) {
		JoinTest.connect(context, port);
		until("joined the dedicated server", 600, mc -> mc.level != null && mc.player != null && mc.player.onGround() && !mc.hasSingleplayerServer());
		try {
			film();
			System.out.println("JOIN all passed");
		} finally {
			// So that the server ends too.
			command("stop");
			context.waitTicks(60);
		}
	}

	private void film() {
		until("the other player is on the server", 2400, mc -> mc.player.connection.getOnlinePlayers().size() == 2);
		// Up to 26.2 Minecraft loads nothing around who is teleported before their game has loaded.
		context.waitTicks(100);
		command("setblock 3000 -60 3002 chest");
		command("tp Actor 3000.5 -60 3000.5 0 40");
		context.waitTicks(40);
		command("setblock 3000 -60 3002 chest");
		command("item replace block 3000 -60 3002 container.4 with diamond 12");
		command("ghostcam zone create far 2976 -64 2976 3023 100 3023");
		until("the server made a zone and told the client", 200, mc -> ZoneEditor.zone("far").isPresent());
		Vec3 body = context.computeOnClient(mc -> mc.player.position());
		check(context.computeOnClient(mc -> actor(mc) == null), "the player is far away");
		context.getInput().pressKey(InputConstants.KEY_F6);
		context.waitTicks(3);
		context.runOnClient(mc -> CameraRig.get().enterZone(ZoneEditor.zone("far").orElseThrow()));
		until("the server shows a place 3000 blocks away", 400, mc -> GhostView.get().isOpen() && mc.level.getBlockState(CHEST).is(Blocks.CHEST));
		until("the player there is seen", 200, mc -> actor(mc) != null);
		context.runOnClient(mc -> CameraRig.get().follow(actor(mc)));
		context.getInput().pressKey(InputConstants.KEY_G);
		until("the director films the player", 100, mc -> AutoDirector.get().on() && AutoDirector.get().shot().isPresent());
		until("the player's open chest is shown", 400, mc -> FrameProbe.allTexts.contains("Chest") && FrameProbe.allTexts.contains("12"));
		context.takeScreenshot("join-chest");
		command("tp Actor 3000.5 -60 2990.5 0 0");
		context.waitTicks(20);
		runs();
		command("damage Actor 6");
		until("the player's hearts are shown", 200, mc -> FrameProbe.sprites.stream().anyMatch(s -> s.contains("heart")));
		Vec3 now = context.computeOnClient(mc -> mc.player.position());
		check(now.distanceTo(body) < 0.1, "the body stays at " + body + ", was at " + now);
		command("effect give Actor minecraft:instant_damage 1 20");
		until("the player's death is shown", 200, mc -> FrameProbe.allTexts.stream().anyMatch(t -> t.contains("Actor") && !t.equals("Actor")));
		context.waitTicks(100);
		context.getInput().pressKey(InputConstants.KEY_F6);
		until("the camera is back with the body, and so is its world", 400, mc -> !CameraRig.get().active() && !GhostView.get().isOpen() && !mc.level.getBlockState(mc.player.blockPosition().below()).isAir());
		context.waitTicks(20);
		command("ghostcam zone remove far");
		until("the zone is gone", 200, mc -> ZoneEditor.zone("far").isEmpty());
	}

	/** The connection stops and goes on meanwhile. */
	private void runs() {
		command("effect give Actor speed 12 1 true");
		Vec3 from = context.computeOnClient(mc -> actor(mc).position());
		until("the player runs", 100, mc -> actor(mc).position().distanceTo(from) > 1);
		int out = 0;
		int longest = 0;
		int eyes = 0;
		int cuts = 0;
		int stood = 0;
		int stoodLongest = 0;
		Vec3 last = from;
		Shot before = null;
		for (int i = 0; i < 200; i++) {
			context.waitTick();
			Shot shot = context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow());
			boolean inEyes = shot.kind() == Shot.Kind.FIRST_PERSON;
			out = !inEyes && context.computeOnClient(CameraPart::offCentre) > 40 ? out + 1 : 0;
			longest = Math.max(longest, out);
			eyes += inEyes ? 1 : 0;
			cuts += shot.equals(before) ? 0 : 1;
			before = shot;
			Vec3 at = context.computeOnClient(mc -> actor(mc).position());
			stood = at.distanceTo(last) < 0.01 ? stood + 1 : 0;
			stoodLongest = Math.max(stoodLongest, stood);
			last = at;
		}
		context.takeScreenshot("join-runs");
		String was = "out of the picture for %d ticks, %d of 200 through their eyes, %d shots, nothing came for %d ticks".formatted(longest, eyes, cuts, stoodLongest);
		check(stoodLongest >= 10, "a connection that stops, was " + was);
		check(longest < 10 && eyes < 100 && cuts < 8, "the runner stays in the picture, was " + was);
		System.out.println("JOIN PASSED the runner stays in the picture: " + was);
	}

	/** Degrees between where the camera looks and the actor. */
	private static double offCentre(Minecraft mc) {
		CameraPose pose = CameraRig.get().pose();
		Vec3 to = actor(mc).getEyePosition().subtract(pose.pos().x(), pose.pos().y(), pose.pos().z()).normalize();
		return Math.toDegrees(Math.acos(Math.clamp(Vec3.directionFromRotation(pose.pitch(), pose.yaw()).dot(to), -1, 1)));
	}

	private static Entity actor(Minecraft mc) {
		return mc.level.players().stream().filter(p -> p.getName().getString().equals("Actor")).findFirst().orElse(null);
	}

	private void command(String command) {
		context.runOnClient(mc -> mc.player.connection.sendCommand(command));
		context.waitTicks(2);
	}

	private static void check(boolean ok, String expected) {
		if (!ok) {
			throw new AssertionError("expected: " + expected);
		}
	}

	private void until(String what, int ticks, Predicate<Minecraft> is) {
		for (int i = 0; i < ticks; i++) {
			if (context.computeOnClient(is::test)) {
				System.out.println("JOIN PASSED " + what);
				return;
			}
			context.waitTick();
		}
		throw new AssertionError("expected: " + what);
	}
}
