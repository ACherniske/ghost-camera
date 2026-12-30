package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.camera.CameraRig;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.geom.Pos;
import ghostcam.test.client.mixin.LastInputAccess;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.InactivityFpsLimit;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.util.Util;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;

/** The camera on and off, seen from what the game really draws. */
public class CameraClientTests implements FabricClientGameTest {
	private static final int FRAMES = 3;
	private static final String CURSE = "entity.elder_guardian.curse";

	private ClientGameTestContext context;
	private TestSingleplayerContext world;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			kit.test("cameraStartsAtTheEyes", this::cameraStartsAtTheEyes, this::reset);
			kit.test("movingTheCameraLeavesTheBody", this::movingTheCameraLeavesTheBody, this::reset);
			kit.test("thirdPersonDoesNotShiftTheCamera", this::thirdPersonDoesNotShiftTheCamera, this::reset);
			kit.test("turningOffReturnsToTheBody", this::turningOffReturnsToTheBody, this::reset);
			kit.test("turningOnTwiceKeepsThePose", this::turningOnTwiceKeepsThePose, this::reset);
			kit.test("ownBodyIsDrawn", this::ownBodyIsDrawn, this::reset);
			kit.test("ownHeadOfASpectatorIsNotDrawn", this::ownHeadOfASpectatorIsNotDrawn, this::reset);
			kit.test("ownBodyIsNotDrawnFromItsEyes", this::ownBodyIsNotDrawnFromItsEyes, this::reset);
			kit.test("ownBodyIsDrawnOnceTheCameraIsOut", this::ownBodyIsDrawnOnceTheCameraIsOut, this::reset);
			kit.test("hotbarAndHandsAreHidden", this::hotbarAndHandsAreHidden, this::reset);
			kit.test("bodySwirlIsNotShown", this::bodySwirlIsNotShown, this::reset);
			kit.test("wardenAndElderGuardianDoNotSpoilTheFilm", this::wardenAndElderGuardianDoNotSpoilTheFilm, this::reset);
			kit.test("glowOutlinesStayOn", this::glowOutlinesStayOn, this::reset);
			kit.test("anotherCameraEntityTurnsItOff", this::anotherCameraEntityTurnsItOff, this::reset);
			kit.test("spectatingAnotherEntityKeepsItOff", this::spectatingAnotherEntityKeepsItOff, this::reset);
			kit.test("noInputDoesNotSlowThePicture", this::noInputDoesNotSlowThePicture, this::reset);
			kit.test("offIsVanilla", this::offIsVanilla, this::reset);
		});
		kit.test("leavingWorldResetsRig", this::leavingWorldResetsRig, () -> { });
		kit.finish();
	}

	private void reset() {
		context.runOnClient(mc -> {
			CameraRig.get().turnOff();
			mc.options.setCameraType(CameraType.FIRST_PERSON);
		});
		world.getServer().runCommand("effect clear @a");
		drawFrames();
	}

	private void drawFrames() {
		context.waitTicks(FRAMES);
		context.runOnClient(mc -> FrameProbe.resetCounts());
		context.waitTicks(FRAMES);
	}

	private void turnOn() {
		context.runOnClient(mc -> CameraRig.get().turnOn());
		drawFrames();
	}

	private void moveCamera(Vec3 to, float yaw, float pitch) {
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(to.x, to.y, to.z), yaw, pitch)));
		drawFrames();
	}

	private Vec3 eyes() {
		return context.computeOnClient(mc -> mc.player.getEyePosition());
	}

	private void checkPicture(Vec3 at, float yaw, float pitch) {
		context.runOnClient(mc -> {
			var camera = mc.gameRenderer.mainCamera();
			check(camera.position().distanceTo(at) < 1e-3, "picture taken at " + at + ", was " + camera.position());
			check(Math.abs(camera.yRot() - yaw) < 1e-3 && Math.abs(camera.xRot() - pitch) < 1e-3,
					"picture angles " + yaw + "/" + pitch + ", were " + camera.yRot() + "/" + camera.xRot());
		});
	}

	private static void checkVanillaCamera(Minecraft mc) {
		check(!CameraRig.get().active(), "camera off");
		check(mc.getCameraEntity() == mc.player, "the body is the camera again");
	}

	private void cameraStartsAtTheEyes() {
		context.runOnClient(mc -> mc.player.snapTo(mc.player.position(), 37, 12));
		Vec3 eyes = eyes();
		turnOn();
		context.runOnClient(mc -> {
			check(CameraRig.get().active(), "camera on");
			check(mc.getCameraEntity() != mc.player, "the body is not the camera");
		});
		checkPicture(eyes, 37, 12);
	}

	private void movingTheCameraLeavesTheBody() {
		Vec3 body = context.computeOnClient(mc -> mc.player.position());
		Vec3 onServer = world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().position());
		Vec3 far = eyes().add(20, 5, 0);
		turnOn();
		moveCamera(far, 90, 30);
		checkPicture(far, 90, 30);
		context.runOnClient(mc -> {
			check(mc.getCameraEntity().position().distanceTo(far) < 1e-3, "the camera entity is at the camera");
			check(mc.getCameraEntity().getId() < 0, "an id no server entity has");
			check(mc.level.getEntity(mc.getCameraEntity().getId()) == null, "the camera entity is not in the level");
			check(mc.player.position().equals(body), "body stays at " + body + ", was " + mc.player.position());
		});
		Vec3 now = world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().position());
		check(now.equals(onServer), "body on the server stays at " + onServer + ", was " + now);
	}

	private void thirdPersonDoesNotShiftTheCamera() {
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_FRONT));
		Vec3 at = eyes().add(8, 4, 0);
		turnOn();
		moveCamera(at, 90, 10);
		checkPicture(at, 90, 10);
		context.runOnClient(mc -> check(!mc.gameRenderer.mainCamera().isDetached(), "camera not detached"));
	}

	private void turningOffReturnsToTheBody() {
		turnOn();
		moveCamera(eyes().add(20, 5, 0), 90, 30);
		context.runOnClient(mc -> check(CameraRig.get().active(), "camera on first"));
		context.runOnClient(mc -> CameraRig.get().turnOff());
		// At once: the view must not rise from the feet.
		context.waitTick();
		context.runOnClient(CameraClientTests::checkVanillaCamera);
		float[] angles = context.computeOnClient(mc -> new float[] {mc.player.getYRot(), mc.player.getXRot()});
		checkPicture(eyes(), angles[0], angles[1]);
	}

	private void turningOnTwiceKeepsThePose() {
		Vec3 at = eyes().add(10, 5, 0);
		turnOn();
		moveCamera(at, 90, 30);
		turnOn();
		checkPicture(at, 90, 30);
	}

	/** It is all that Minecraft draws of one. */
	private void ownHeadOfASpectatorIsNotDrawn() {
		GameType before = world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().gameMode());
		world.getServer().runCommand("gamemode spectator @a");
		try {
			context.waitFor(mc -> mc.player.isSpectator());
			turnOn();
			moveCamera(eyes().add(0, 0, -5), 0, 0);
			context.runOnClient(mc -> check(!FrameProbe.ownBodyDrawn, "no head"));
		} finally {
			world.getServer().runCommand("gamemode " + before.getSerializedName() + " @a");
			context.waitFor(mc -> !mc.player.isSpectator());
		}
	}

	private void ownBodyIsDrawn() {
		context.runOnClient(mc -> check(!FrameProbe.ownBodyDrawn, "own body not drawn in first person"));
		turnOn();
		moveCamera(eyes().add(0, 0, -6), 0, 0);
		context.runOnClient(mc -> check(FrameProbe.ownBodyDrawn, "own body drawn from outside"));
	}

	/** Else the picture is the inside of the own face until the camera moves. */
	private void ownBodyIsNotDrawnFromItsEyes() {
		turnOn();
		context.runOnClient(mc -> {
			check(CameraRig.get().active(), "camera on");
			check(!FrameProbe.ownBodyDrawn, "own body not drawn around the camera");
		});
	}

	/** The head's corners reach out of the body's box. */
	private void ownBodyIsDrawnOnceTheCameraIsOut() {
		turnOn();
		moveCamera(eyes().add(0, 0, -0.38), 0, 0);
		context.runOnClient(mc -> check(!FrameProbe.ownBodyDrawn, "own body not drawn at the edge of its head"));
		moveCamera(eyes().add(0, 0, -0.6), 0, 0);
		context.runOnClient(mc -> check(FrameProbe.ownBodyDrawn, "own body drawn from just behind it"));
	}

	private void hotbarAndHandsAreHidden() {
		turnOn();
		context.runOnClient(mc -> {
			check(!FrameProbe.handsReady, "no hands");
			check(FrameProbe.hotbars == 0, "no hotbar");
			check(FrameProbe.vignettes == 0, "no body overlays");
		});
	}

	private void bodySwirlIsNotShown() {
		world.getServer().runCommand("effect give @a minecraft:nausea 60");
		context.waitTicks(40);
		context.runOnClient(mc -> mc.player.oPortalEffectIntensity = mc.player.portalEffectIntensity = 1);
		context.waitTick();
		context.runOnClient(mc -> check(FrameProbe.nausea > 0 && FrameProbe.portal > 0, "the body's own view swirls first"));
		turnOn();
		context.runOnClient(mc -> check(FrameProbe.nausea == 0, "no nausea swirl, was " + FrameProbe.nausea));
		context.runOnClient(mc -> check(FrameProbe.portal == 0, "no portal swirl, was " + FrameProbe.portal));
	}

	/** Both reach through walls, and whoever films may be near them. */
	private void wardenAndElderGuardianDoNotSpoilTheFilm() {
		world.getServer().runCommand("effect give @a minecraft:darkness 60 0 true");
		context.waitTicks(40);
		check(darkness() > 0, "the body's own view is dark first");
		haunt();
		check(ghosts() > 0 && context.computeOnClient(mc -> FrameProbe.sounds.contains(CURSE)), "the ghost comes to the body's own view first");
		context.runOnClient(mc -> mc.particleEngine.clearParticles());
		turnOn();
		check(darkness() == 0, "a film is not dark, was " + darkness());
		haunt();
		check(ghosts() == 0 && context.computeOnClient(mc -> !FrameProbe.sounds.contains(CURSE)), "no ghost in a film");
	}

	/** What an elder guardian does to all that are near. */
	private void haunt() {
		context.runOnClient(mc -> FrameProbe.sounds.clear());
		world.getServer().runOnServer(server -> server.getPlayerList().broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.GUARDIAN_ELDER_EFFECT, 1)));
		context.waitTicks(3);
	}

	private int ghosts() {
		return context.computeOnClient(mc -> Integer.parseInt(mc.particleEngine.countParticles().replaceAll(".*\\D(?=\\d+$)", "")));
	}

	private float darkness() {
		//? if >=26
		return context.computeOnClient(mc -> mc.gameRenderer.gameRenderState().lightmapRenderState.darknessEffectScale + mc.options.gamma().get().floatValue() - mc.gameRenderer.gameRenderState().lightmapRenderState.brightness);
		//? if <26
		//return context.computeOnClient(mc -> FrameProbe.light.get(4) + mc.options.gamma().get().floatValue() - FrameProbe.light.get(6));
	}

	private void glowOutlinesStayOn() {
		turnOn();
		context.runOnClient(mc -> {
			check(CameraRig.get().active(), "camera on");
			check(FrameProbe.outlinesOn, "glowing entities keep their outline");
		});
	}

	/** A server can do this to a spectator, and Minecraft does it on respawn. */
	private void anotherCameraEntityTurnsItOff() {
		turnOn();
		context.runOnClient(mc -> check(CameraRig.get().active(), "camera on first"));
		context.runOnClient(mc -> mc.setCameraEntity(mc.player));
		context.runOnClient(CameraClientTests::checkVanillaCamera);
		drawFrames();
		checkPicture(eyes(), context.computeOnClient(mc -> mc.player.getYRot()), context.computeOnClient(mc -> mc.player.getXRot()));
	}

	/** The server keeps the body at the watched entity, which our camera would hide. */
	private void spectatingAnotherEntityKeepsItOff() {
		world.getServer().runCommand("execute at @p run summon armor_stand ~ ~ ~3");
		context.waitFor(mc -> mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(8)).size() == 1);
		context.runOnClient(mc -> {
			Entity watched = mc.level.getEntitiesOfClass(ArmorStand.class, mc.player.getBoundingBox().inflate(8)).getFirst();
			mc.setCameraEntity(watched);
			CameraRig.get().turnOn();
			check(!CameraRig.get().active(), "camera stays off");
			check(mc.getCameraEntity() == watched, "still watching the entity");
			mc.setCameraEntity(mc.player);
		});
		world.getServer().runCommand("kill @e[type=armor_stand]");
	}

	/** Minecraft draws less and less for who does nothing, but the director films on its own. */
	private void noInputDoesNotSlowThePicture() {
		context.runOnClient(mc -> mc.options.inactivityFpsLimit().set(InactivityFpsLimit.AFK));
		turnOn();
		int limit = context.computeOnClient(mc -> mc.options.framerateLimit().get());
		for (int minutes : new int[] {2, 11}) {
			context.runOnClient(mc -> {
				((LastInputAccess) mc.getFramerateLimitTracker()).setLatestInputTime(Util.getMillis() - minutes * 60_000L);
				int now = mc.getFramerateLimitTracker().getFramerateLimit();
				check(now == limit, limit + " pictures a second after " + minutes + " minutes, was " + now);
			});
		}
		context.runOnClient(mc -> {
			CameraRig.get().turnOff();
			check(mc.getFramerateLimitTracker().getFramerateLimit() == 10, "as Minecraft does without the camera");
			mc.getFramerateLimitTracker().onInputReceived();
			mc.options.inactivityFpsLimit().set(InactivityFpsLimit.MINIMIZED);
		});
	}

	private void offIsVanilla() {
		turnOn();
		context.runOnClient(mc -> CameraRig.get().turnOff());
		drawFrames();
		context.runOnClient(mc -> {
			checkVanillaCamera(mc);
			check(FrameProbe.handsReady, "hands drawn");
			check(FrameProbe.hotbars > 0, "hotbar drawn");
			check(FrameProbe.vignettes > 0, "overlays drawn");
			check(!FrameProbe.ownBodyDrawn, "own body not drawn");
		});
	}

	private void leavingWorldResetsRig() {
		ClientTestKit.inWorld(context, first -> {
			turnOn();
			context.runOnClient(mc -> check(CameraRig.get().active(), "camera on before leaving"));
		});
		context.runOnClient(mc -> check(!CameraRig.get().active(), "camera off after leaving"));
		ClientTestKit.inWorld(context, second -> {
			drawFrames();
			context.runOnClient(CameraClientTests::checkVanillaCamera);
		});
	}
}
