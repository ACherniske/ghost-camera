package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.CameraRig;
import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneStore;
import java.util.List;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.SectionPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The body while the camera is away: normal near its loaded ground, held still without it. */
public class BodyClientTests implements FabricClientGameTest {
	private static final int FAR = 600;
	private static final double SAME = 1e-3;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where every test starts: on the ground, in the middle of a chunk. */
	private Vec3 start;
	/** The middle of the far zone, which is 3x3 chunks. */
	private Vec3 zone;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			zone = start.add(SectionPos.blockToSectionCoord(FAR) * 16, 0, 0);
			makeZone();
			world.getServer().runCommand("gamemode survival @a");
			reset();
			kit.test("farBodyDoesNotFall", this::farBodyDoesNotFall, this::reset);
			kit.test("farBodySendsNoMovement", this::farBodySendsNoMovement, this::reset);
			kit.test("nearBodyTakesKnockback", this::nearBodyTakesKnockback, this::reset);
			kit.test("nearBodyFallsWhenItsFloorGoes", this::nearBodyFallsWhenItsFloorGoes, this::reset);
			kit.test("teleportWhileHeldIsObeyed", this::teleportWhileHeldIsObeyed, this::reset);
			kit.test("knockbackWhileHeldIsForgotten", this::knockbackWhileHeldIsForgotten, this::reset);
			kit.test("bodyCaughtMovingDoesNotShake", this::bodyCaughtMovingDoesNotShake, this::reset);
			kit.test("boatIsHeldWithItsRider", this::boatIsHeldWithItsRider, this::reset);
			kit.test("heldBoatObeysATeleport", this::heldBoatObeysATeleport, this::reset);
			kit.test("hurtHeldBodyDoesNotShake", this::hurtHeldBodyDoesNotShake, this::reset);
			kit.test("flyersAreSafeToHold", this::flyersAreSafeToHold, this::reset);
			kit.test("minecartCarriesTheBodyOn", this::minecartCarriesTheBodyOn, this::reset);
			kit.test("bodyIsHeldUntilItsGroundReturns", this::bodyIsHeldUntilItsGroundReturns, this::reset);
			kit.test("bodyOnAChunkBorderIsHeld", this::bodyOnAChunkBorderIsHeld, this::reset);
			kit.test("heldBodyLetsGoOfSneakAndSprint", this::heldBodyLetsGoOfSneakAndSprint, this::reset);
			kit.test("lateSprintReportDoesNotRestartIt", this::lateSprintReportDoesNotRestartIt, this::reset);
			kit.test("midAirIsNotSafeToHold", this::midAirIsNotSafeToHold, this::reset);
			kit.test("deathTurnsCameraOff", this::deathTurnsCameraOff, this::respawnAndReset);
			kit.test("dimensionChangeTurnsCameraOff", this::dimensionChangeTurnsCameraOff, this::reset);
			kit.test("cameraOffIsVanilla", this::cameraOffIsVanilla, this::reset);
			kit.test("worldIsLeftWhileHeld", () -> {
				viewWithCamera();
				context.waitTicks(3);
				check(held() && heldBody() != null, "held when leaving");
			}, () -> { });
		});
		kit.test("leavingWorldForgetsTheBody", () -> check(heldBody() == null, "the old world is not kept in memory"), () -> { });
		kit.finish();
	}

	private static Object heldBody() {
		try {
			var field = BodyGuard.class.getDeclaredField("holding");
			field.setAccessible(true);
			return field.get(null);
		} catch (ReflectiveOperationException e) {
			throw new AssertionError(e);
		}
	}

	private void makeZone() {
		int x = SectionPos.blockToSectionCoord(zone.x) * 16;
		int z = SectionPos.blockToSectionCoord(zone.z) * 16;
		command("forceload add %d %d %d %d".formatted(x - 32, z - 32, x + 47, z + 47));
		world.getServer().runOnServer(s -> {
			GhostSessions.get(s).setConfigForTest(ServerConfig::defaults);
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "far",
					Level.OVERWORLD.identifier().toString(), Box3i.of(x - 16, -64, z - 16, x + 31, 100, z + 31));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
		});
	}

	private void reset() {
		endView();
		context.runOnClient(mc -> CameraRig.get().turnOff());
		command("ride @p dismount");
		command("gamemode survival @a");
		command("kill @e[type=!player]");
		command("fill ~-3 ~ ~-3 ~3 ~3 ~3 air");
		command("fill ~-3 ~-1 ~-3 ~3 ~-1 ~3 grass_block");
		command("effect clear @a");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		context.waitFor(mc -> mc.level.dimension() == Level.OVERWORLD && mc.player.position().distanceTo(start) < 0.1 && hasChunkAt(mc, start) && mc.player.onGround());
		context.waitTicks(5);
	}

	private void respawnAndReset() {
		context.runOnClient(mc -> {
			if (mc.player.isDeadOrDying()) {
				mc.player.respawn();
				mc.gui.setScreen(null);
			}
		});
		context.waitFor(mc -> mc.player.isAlive() && mc.gui.screen() == null);
		reset();
	}

	/** Runs at the start position, whatever happened to the body. */
	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private void tp(Vec3 to) {
		command("tp @a %.3f %.3f %.3f 0 0".formatted(to.x, to.y, to.z));
	}

	private static boolean hasChunkAt(Minecraft mc, Vec3 pos) {
		return mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.x), SectionPos.blockToSectionCoord(pos.z));
	}

	private void turnOn() {
		context.runOnClient(mc -> CameraRig.get().turnOn());
	}

	private <T> T onServer(Function<ServerPlayer, T> question) {
		return world.getServer().computeOnServer(s -> question.apply(s.getPlayerList().getPlayers().getFirst()));
	}

	private Vec3 body() {
		return context.computeOnClient(mc -> mc.player.position());
	}

	private Vec3 bodyOnServer() {
		return onServer(ServerPlayer::position);
	}

	private boolean held() {
		return context.computeOnClient(mc -> BodyGuard.held());
	}

	/** Until the client has the zone, and no longer the ground at {@code gone}. */
	private void view(Vec3 gone) {
		world.getServer().runOnServer(s -> {
			var player = s.getPlayerList().getPlayers().getFirst();
			GhostSessions.get(s).submit(player, new CameraUpdatePayload(true, zone.x, zone.y + 5, zone.z, 0f, 0f,
					Level.OVERWORLD.identifier(), OptionalInt.empty(), AudioMode.RUNNER));
		});
		context.waitFor(mc -> hasChunkAt(mc, zone) && !hasChunkAt(mc, gone));
	}

	private void viewWithCamera() {
		turnOn();
		context.waitTicks(3);
		view(start);
	}

	private void endView() {
		world.getServer().runOnServer(s -> GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), "test over"));
	}

	/** On both sides, looked at every tick on the client. */
	private void checkStays(int ticks) {
		Vec3 here = body();
		Vec3 there = bodyOnServer();
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			Vec3 now = body();
			check(now.distanceTo(here) < SAME, "body stays at " + here + ", was " + now + " after " + i + " ticks");
		}
		Vec3 now = bodyOnServer();
		check(now.distanceTo(there) < SAME, "body on the server stays at " + there + ", was " + now);
	}

	private void checkSame(Vec3 actual, Vec3 expected, String who) {
		check(actual.distanceTo(expected) < SAME, who + " at " + expected + ", was " + actual);
	}

	private void push(double x, double y, double z) {
		world.getServer().runOnServer(s -> {
			var player = s.getPlayerList().getPlayers().getFirst();
			player.connection.send(new ClientboundSetEntityMotionPacket(player.getId(), new Vec3(x, y, z)));
		});
	}

	/** Tells the server what the body does now. */
	private static void send(Minecraft mc) {
		//? if >=26.3 {
		mc.player.sendChanges();
		//?} else
		//((ghostcam.test.client.mixin.BodyBefore263Access) mc.player).ghostcam$send();
	}

	private void farBodyDoesNotFall() {
		viewWithCamera();
		checkSame(body(), start, "body");
		// Two minutes for the body, without waiting for them: Minecraft never ticks a client faster than normal.
		context.runOnClient(mc -> {
			for (int i = 0; i < 2300; i++) {
				mc.level.tickEntities();
				//? if >=26.3
				mc.player.sendChanges();
			}
		});
		checkSame(body(), start, "body after two minutes");
		checkStays(100);
		check(held(), "body is held");
	}

	private void farBodySendsNoMovement() {
		viewWithCamera();
		context.waitTicks(3);
		context.runOnClient(mc -> PacketProbe.clear());
		context.waitTicks(60);
		List<String> sent = context.computeOnClient(mc -> PacketProbe.movement());
		check(sent.isEmpty(), "no movement packets, were " + sent);
	}

	private void nearBodyTakesKnockback() {
		turnOn();
		context.waitTicks(3);
		push(0.6, 0.4, 0);
		context.waitTicks(30);
		check(body().x > start.x + 1, "body flew along +x from " + start + ", was " + body());
		checkSame(bodyOnServer(), body(), "body on the server");
	}

	private void nearBodyFallsWhenItsFloorGoes() {
		turnOn();
		context.waitTicks(3);
		command("fill ~-1 ~-1 ~-1 ~1 ~-1 ~1 air");
		context.waitTicks(20);
		checkSame(body(), start.add(0, -1, 0), "body");
		checkSame(bodyOnServer(), start.add(0, -1, 0), "body on the server");
	}

	private void teleportWhileHeldIsObeyed() {
		viewWithCamera();
		Vec3 to = start.add(40, 0, 40);
		tp(to);
		context.waitTicks(5);
		checkSame(body(), to, "body");
		checkSame(bodyOnServer(), to, "body on the server");
		checkStays(40);
	}

	private void knockbackWhileHeldIsForgotten() {
		viewWithCamera();
		context.waitTicks(3);
		push(0.6, 0.4, 0);
		context.waitTicks(5);
		context.runOnClient(mc -> check(mc.player.getDeltaMovement().equals(Vec3.ZERO), "no motion kept, was " + mc.player.getDeltaMovement()));
		endView();
		context.waitFor(mc -> hasChunkAt(mc, start));
		checkStays(40);
	}

	/** What is drawn lies between the last position and this one, so a difference would shake the view. */
	private void bodyCaughtMovingDoesNotShake() {
		turnOn();
		context.waitTicks(3);
		push(0.3, 1.2, 0);
		context.waitTicks(3);
		view(start);
		context.waitTicks(3);
		check(held() && body().y > start.y + 0.5, "caught in the air, was at " + body());
		context.runOnClient(mc -> check(mc.player.oldPosition().equals(mc.player.position()),
				"last position " + mc.player.position() + ", was " + mc.player.oldPosition()));
	}

	private void ride(String vehicle, Vec3 at) {
		command("summon %s %.3f %.3f %.3f {Tags:[mount]}".formatted(vehicle, at.x, at.y, at.z));
		command("ride @p mount @e[tag=mount,limit=1]");
		context.waitFor(mc -> mc.player.isPassenger());
		context.waitTicks(10);
	}

	private Vec3 vehicle() {
		return context.computeOnClient(mc -> mc.player.getRootVehicle().position());
	}

	private void boatIsHeldWithItsRider() {
		ride("oak_boat", start);
		viewWithCamera();
		context.waitTicks(3);
		Vec3 boat = vehicle();
		Vec3 onServer = onServer(p -> p.getRootVehicle().position());
		context.runOnClient(mc -> PacketProbe.clear());
		checkStays(200);
		checkSame(vehicle(), boat, "boat");
		checkSame(onServer(p -> p.getRootVehicle().position()), onServer, "boat on the server");
		check(context.computeOnClient(mc -> mc.player.isPassenger()) && onServer(Entity::isPassenger), "still in the boat");
		List<String> sent = context.computeOnClient(mc -> PacketProbe.movement());
		check(sent.isEmpty(), "no movement packets, were " + sent);
	}

	private void heldBoatObeysATeleport() {
		ride("oak_boat", start);
		viewWithCamera();
		context.waitTicks(3);
		double before = vehicle().x;
		// Relative, which Minecraft glides to in the boat's own ticks.
		command("execute as @e[tag=mount] at @s run tp @s ~20 ~ ~");
		context.waitTicks(5);
		check(Math.abs(vehicle().x - before - 20) < SAME, "boat 20 blocks on from " + before + ", was " + vehicle());
		checkSame(body(), bodyOnServer(), "body");
		checkStays(20);
	}

	/** The view tilts with the hurt timer, so a timer that stands still would tilt it again every tick. */
	private void hurtHeldBodyDoesNotShake() {
		viewWithCamera();
		context.waitTicks(3);
		command("damage @p 1");
		context.waitFor(mc -> mc.player.hurtTime > 0);
		context.waitTicks(12);
		check(held(), "body is held");
		int left = context.computeOnClient(mc -> mc.player.hurtTime);
		check(left == 0, "hurt timer ran out, was " + left);
	}

	private void flyersAreSafeToHold() {
		for (String mode : List.of("creative", "spectator")) {
			command("gamemode " + mode + " @a");
			tp(start.add(0, 30, 0));
			context.waitTicks(5);
			check(context.computeOnClient(mc -> !mc.player.onGround()), "in the air in " + mode);
			check(safe(), "safe in mid-air in " + mode);
		}
		reset();
		command("gamemode creative @a");
		ride("oak_boat", start);
		command("tp @e[tag=mount] ~ ~30 ~");
		context.waitTicks(5);
		check(!safe(), "a falling boat is not safe in creative either");
	}

	/** The server moves a minecart, so holding it here would only leave this client behind. */
	private void minecartCarriesTheBodyOn() {
		ride("minecart", start);
		viewWithCamera();
		context.waitTicks(3);
		world.getServer().runOnServer(s -> {
			Entity cart = s.getPlayerList().getPlayers().getFirst().getVehicle();
			cart.setPos(cart.position().add(20, 0, 0));
		});
		context.waitTicks(10);
		check(!held(), "a body in a minecart is not held");
		check(vehicle().x > start.x + 5, "the minecart moves on, was " + vehicle());
		endView();
		context.waitFor(mc -> hasChunkAt(mc, start) && hasChunkAt(mc, start.add(20, 0, 0)));
		context.waitTicks(10);
		check(vehicle().distanceTo(start.add(20, 0, 0)) < 1, "minecart followed to +20, was " + vehicle());
		check(body().distanceTo(bodyOnServer()) < 0.1, "body at " + bodyOnServer() + ", was " + body());
	}

	private void bodyIsHeldUntilItsGroundReturns() {
		viewWithCamera();
		context.waitTicks(3);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		check(held(), "held with the camera off, as the ground is not back");
		checkStays(60);
		endView();
		context.waitFor(mc -> hasChunkAt(mc, start));
		context.waitTicks(3);
		check(!held(), "free once the ground is back");
		checkStays(10);
		command("fill ~-1 ~-1 ~-1 ~1 ~-1 ~1 air");
		context.waitTicks(20);
		checkSame(body(), start.add(0, -1, 0), "body");
	}

	/** In the outermost chunk the client keeps, with its only floor in the next one. */
	private void bodyOnAChunkBorderIsHeld() {
		double edge = SectionPos.blockToSectionCoord(zone.x) * 16 + 48;
		Vec3 on = new Vec3(edge - 0.1, start.y + 10, zone.z);
		command("setblock %d %d %d stone".formatted((int) edge, (int) Math.floor(start.y) + 9, (int) Math.floor(zone.z)));
		tp(on);
		context.waitFor(mc -> hasChunkAt(mc, on.add(1, 0, 0)));
		context.waitTicks(20);
		checkSame(body(), on, "body stands on the edge first,");
		turnOn();
		context.waitTicks(3);
		view(on.add(1, 0, 0));
		check(context.computeOnClient(mc -> hasChunkAt(mc, on)), "the body's own chunk is kept");
		checkStays(40);
		check(held(), "body is held");
	}

	private void heldBodyLetsGoOfSneakAndSprint() {
		var input = context.getInput();
		view(start);
		input.holdKey(o -> o.keyShift);
		context.waitTicks(3);
		check(onServer(ServerPlayer::isShiftKeyDown), "the body sneaks first");
		// In one go, as Minecraft ends a sprint without a forward key at the next tick.
		context.runOnClient(mc -> {
			PacketProbe.clear();
			mc.player.setSprinting(true);
			send(mc);
			CameraRig.get().turnOn();
		});
		context.waitTicks(5);
		boolean sneaks = onServer(ServerPlayer::isShiftKeyDown);
		boolean sprints = onServer(ServerPlayer::isSprinting);
		input.releaseKey(o -> o.keyShift);
		check(held(), "body is held");
		check(!sneaks, "the server knows that sneak was let go");
		var sent = context.computeOnClient(mc -> PacketProbe.sprints());
		check(sent.equals(List.of(Action.START_SPRINTING, Action.STOP_SPRINTING)), "sprint started and stopped, was " + sent);
		check(!sprints, "the server knows that the sprint is over");
	}

	/** The server reports a sprint back to its player, which may arrive after the camera has ended it. */
	private void lateSprintReportDoesNotRestartIt() {
		for (int ticks = 0; ticks < 4; ticks++) {
			view(start);
			context.runOnClient(mc -> CameraRig.get().turnOff());
			context.waitTicks(10);
			context.runOnClient(mc -> {
				mc.player.setSprinting(true);
				send(mc);
			});
			if (ticks > 0) {
				context.waitTicks(ticks);
			}
			context.runOnClient(mc -> {
				PacketProbe.clear();
				CameraRig.get().turnOn();
			});
			context.waitTicks(20);
			var sent = context.computeOnClient(mc -> PacketProbe.sprints());
			check(!sent.contains(Action.START_SPRINTING), "no new sprint " + ticks + " ticks after it began, was " + sent);
			check(!onServer(ServerPlayer::isSprinting), "the server knows that the sprint is over");
		}
	}

	private boolean safe() {
		return context.computeOnClient(mc -> BodyGuard.safeToHold(mc.player));
	}

	private void midAirIsNotSafeToHold() {
		check(safe(), "safe on the ground");
		tp(start.add(0, 30, 0));
		context.waitTicks(5);
		check(!safe(), "not safe in the air");
		reset();
		command("fill ~-1 ~ ~-1 ~1 ~3 ~1 water");
		tp(start.add(0, 1.5, 0));
		context.waitTicks(2);
		check(context.computeOnClient(mc -> !mc.player.onGround()), "swims above the ground");
		check(safe(), "safe in water");
		reset();
		ride("oak_boat", start);
		check(safe(), "safe in a boat on the ground");
		command("tp @e[tag=mount] ~ ~30 ~");
		context.waitTicks(5);
		check(vehicle().y > start.y + 5, "the boat is in the air");
		check(!safe(), "not safe in a falling boat");
		reset();
		ride("minecart", start);
		command("tp @e[tag=mount] ~ ~30 ~");
		context.waitTicks(5);
		check(vehicle().y > start.y + 5 && context.computeOnClient(mc -> !mc.player.getRootVehicle().onGround()), "the minecart is in the air");
		check(safe(), "safe in a minecart, which the server moves");
	}

	private void deathTurnsCameraOff() {
		turnOn();
		context.waitTicks(3);
		command("kill @a");
		context.waitFor(mc -> mc.player.isDeadOrDying());
		context.waitTicks(2);
		check(context.computeOnClient(mc -> mc.player.isDeadOrDying()), "still dead");
		check(!context.computeOnClient(mc -> CameraRig.get().active()), "camera off");
		turnOn();
		check(!context.computeOnClient(mc -> CameraRig.get().active()), "a dead body has no camera");
	}

	private void dimensionChangeTurnsCameraOff() {
		viewWithCamera();
		check(context.computeOnClient(mc -> CameraRig.get().active()), "camera on first");
		world.getServer().runCommand("execute in the_end run tp @a 0 200 0");
		context.waitFor(mc -> mc.level.dimension() == Level.END && mc.gui.screen() == null);
		context.runOnClient(mc -> {
			check(!CameraRig.get().active(), "camera off");
			check(!BodyGuard.held(), "the new body is not held");
			check(mc.getCameraEntity() == mc.player, "the body is the camera again");
		});
	}

	/** Without our camera a body whose ground is missing sinks, as it always did. */
	private void cameraOffIsVanilla() {
		view(start);
		check(!held(), "not held");
		context.runOnClient(mc -> PacketProbe.clear());
		double lowest = start.y;
		for (int i = 0; i < 20; i++) {
			context.waitTick();
			// The server puts it back now and then.
			lowest = Math.min(lowest, body().y);
		}
		check(lowest < start.y - 0.05, "sinks as in vanilla, got to " + lowest);
		check(!context.computeOnClient(mc -> PacketProbe.movement()).isEmpty(), "sends its movement");
	}
}
