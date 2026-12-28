package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.body.BodyGuard;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.view.GhostView;
import ghostcam.client.view.Replay;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ViewState;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Views asked for by flying the camera into a zone, against the real server side. */
public class ViewClientTests implements FabricClientGameTest {
	private static final double SAME = 1e-3;

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where every test starts: on the ground, in the middle of a chunk. */
	private Vec3 start;
	/** The middle of a loaded zone of 3x3 chunks, far from the body. */
	private Vec3 far;
	/** The middle of a zone of 3x3 chunks that nobody has loaded. */
	private Vec3 empty;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			far = start.add(608, 0, 0);
			empty = start.add(0, 0, 3200);
			int x = (int) Math.floor(far.x);
			int z = (int) Math.floor(far.z);
			command("forceload add %d %d %d %d".formatted(x - 40, z - 40, x + 40, z + 40));
			config(ServerConfig.defaults());
			makeZone("far", far, 24);
			makeZone("empty", empty, 24);
			makeZone("near", start, 8);
			context.waitTicks(20);
			command("setblock %d %d %d gold_block".formatted(x, (int) far.y, z));
			reset();
			kit.test("farZoneArrives", this::farZoneArrives, this::reset);
			kit.test("cameraStopsAtTheZoneEdge", this::cameraStopsAtTheZoneEdge, this::reset);
			kit.test("cameraMayLeaveNearTheBody", this::cameraMayLeaveNearTheBody, this::reset);
			kit.test("jumpToAnotherZoneIsNotPulledBack", this::jumpToAnotherZoneIsNotPulledBack, this::reset);
			kit.test("limitUsesTheServersDistance", this::limitUsesTheServersDistance, this::reset);
			kit.test("inAReplayNobodyIsAsked", this::inAReplayNobodyIsAsked, this::reset);
			kit.test("cameraOffBringsTheBodysViewBack", this::cameraOffBringsTheBodysViewBack, this::reset);
			kit.test("emptyZoneKeepsBodyHeld", this::emptyZoneKeepsBodyHeld, this::reset);
			kit.test("midAirBodyWaitsForTheGround", this::midAirBodyWaitsForTheGround, this::reset);
			kit.test("midAirBodyMayViewItsOwnZone", this::midAirBodyMayViewItsOwnZone, this::reset);
			kit.test("secondDenialIsAnswered", this::secondDenialIsAnswered, this::reset);
			kit.test("commandEndsTheView", this::commandEndsTheView, this::reset);
			kit.test("cameraKnowsTheViewACommandOpened", this::cameraKnowsTheViewACommandOpened, this::reset);
			kit.test("midAirBodyMayEnterTheViewItHas", this::midAirBodyMayEnterTheViewItHas, this::reset);
			kit.test("withoutTheAddOnNothingIsSent", this::withoutTheAddOnNothingIsSent, this::addOnBack);
			kit.test("farMobFallsOver", this::farMobFallsOver, this::reset);
			kit.test("farTorchHasParticles", this::farTorchHasParticles, this::reset);
			kit.test("terrainStaysInsideABlock", this::terrainStaysInsideABlock, this::reset);
		});
		kit.finish();
	}

	private void config(ServerConfig config) {
		world.getServer().runOnServer(s -> GhostSessions.get(s).setConfigForTest(() -> config));
	}

	/** Reaches {@code half} blocks from the middle, so 8 is one chunk. */
	private void makeZone(String id, Vec3 middle, int half) {
		int x = (int) Math.floor(middle.x);
		int z = (int) Math.floor(middle.z);
		world.getServer().runOnServer(s -> {
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), id,
					Level.OVERWORLD.identifier().toString(), Box3i.of(x - half, -64, z - half, x + half - 1, 100, z + half - 1));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
			ZoneBroadcast.sendToAll(s);
		});
	}

	private void reset() {
		context.runOnClient(mc -> CameraRig.get().turnOff());
		world.getServer().runOnServer(s -> GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), "test over"));
		config(ServerConfig.defaults());
		command("gamemode survival @a");
		command("kill @e[type=!player]");
		command("effect clear @a");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		context.waitFor(mc -> mc.player.position().distanceTo(start) < 0.1 && hasChunkAt(mc, start) && mc.player.onGround());
		context.waitTicks(5);
	}

	/** Runs at the start position, whatever happened to the body. */
	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private static boolean hasChunkAt(Minecraft mc, Vec3 pos) {
		return mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.x), SectionPos.blockToSectionCoord(pos.z));
	}

	private static Pos pos(Vec3 v) {
		return new Pos(v.x, v.y, v.z);
	}

	private void cameraTo(Vec3 to) {
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(pos(to), 0, 0));
		});
	}

	private Pos camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose().pos());
	}

	private static boolean viewing(String zone) {
		return GhostView.get().state().viewing().filter(z -> z.id().equals(zone)).isPresent();
	}

	private boolean isViewing(String zone) {
		return context.computeOnClient(mc -> viewing(zone));
	}

	private void waitForView(String zone) {
		waitUntil(mc -> viewing(zone), "viewing " + zone);
	}

	private void waitUntil(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 100; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected);
	}

	private Optional<String> endReason() {
		return context.computeOnClient(mc -> GhostView.get().state().endReason());
	}

	private void view(String zone, Vec3 camera) {
		cameraTo(camera);
		waitForView(zone);
		waitUntil(mc -> hasChunkAt(mc, camera), "chunks of " + zone);
	}

	/** The viewer goes along instead, as only what is around it is played. */
	private void inAReplayNobodyIsAsked() {
		command("gamemode spectator @a");
		context.waitFor(mc -> mc.player.isSpectator());
		context.runOnClient(mc -> Replay.setPlayingForTest(true));
		try {
			Vec3 at = far.add(0, 5, 0);
			var reason = endReason();
			cameraTo(at);
			waitUntil(mc -> mc.level.getBlockState(BlockPos.containing(far)).is(Blocks.GOLD_BLOCK), "what is there");
			check(!isViewing("far") && endReason().equals(reason), "no view, and no refusal");
			check(world.getServer().computeOnServer(s -> s.getPlayerList().getPlayers().getFirst().getEyePosition()).distanceTo(at) < 0.1, "the viewer at the camera");
			Pos there = pos(at);
			Pos outside = new Pos(there.x() + 60, there.y(), there.z());
			check(context.computeOnClient(mc -> GhostView.get().shows(there, outside) && GhostView.get().sameSurroundings(there, outside) && GhostView.get().covers(outside)), "no edge");
		} finally {
			context.runOnClient(mc -> Replay.setPlayingForTest(false));
		}
	}

	private void viewFar() {
		view("far", far.add(0, 5, 0));
	}

	private void fly(int ticks) {
		context.getInput().holdKeyFor(o -> o.keyUp, ticks);
	}

	private void farZoneArrives() {
		cameraTo(far.add(0, 5, 0));
		waitForView("far");
		waitUntil(mc -> mc.level.getBlockState(BlockPos.containing(far)).is(Blocks.GOLD_BLOCK), "the marker block");
	}

	private void cameraStopsAtTheZoneEdge() {
		viewFar();
		double edge = Math.floor(far.z) + 24;
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(far.x, far.y + 5, edge - 3), 0, 0)));
		fly(20);
		check(Math.abs(camera().z() - edge) < 0.01, "at the edge " + edge + ", was " + camera());
		check(isViewing("far"), "still viewing");
	}

	private void cameraMayLeaveNearTheBody() {
		view("near", start.add(0, 5, 0));
		fly(40);
		double edge = Math.floor(start.z) + 8;
		check(camera().z() > edge + 1, "past the edge " + edge + ", was " + camera());
		check(!isViewing("near"), "view ended");
		check(endReason().isEmpty(), "leaving needs no reason, was " + endReason());
	}

	private void jumpToAnotherZoneIsNotPulledBack() {
		viewFar();
		Vec3 to = empty.add(0, 5, 0);
		// Frames drawn before the next ask, which waits if the last one was just sent.
		context.runOnClient(mc -> check(GhostView.get().limit(pos(to), pos(to)).equals(pos(to)), "free outside the old zone, was " + GhostView.get().limit(pos(to), pos(to))));
		cameraTo(to);
		waitForView("empty");
		check(camera().equals(pos(to)), "camera at " + to + ", was " + camera());
	}

	/** The server may send less than the player's own setting asks for. */
	private void limitUsesTheServersDistance() {
		int real = context.computeOnClient(mc -> mc.options.getEffectiveRenderDistance());
		context.runOnClient(mc -> mc.options.setServerRenderDistance(2));
		context.waitTicks(3);
		view("near", start.add(0, 5, 0));
		context.runOnClient(mc -> {
			// What a wide zone would set.
			mc.options.setServerRenderDistance(real);
		});
		context.waitTicks(3);
		context.runOnClient(mc -> {
			Pos from = pos(start.add(0, 5, 0));
			Pos close = pos(start.add(32, 5, 0));
			Pos away = pos(start.add(48, 5, 0));
			check(mc.options.renderDistance().get() >= 3, "own distance reaches further");
			check(GhostView.get().limit(from, close).equals(close), "free at 2 chunks, was " + GhostView.get().limit(from, close));
			check(GhostView.get().limit(from, away).x() < start.x + 8, "held at 3 chunks, was " + GhostView.get().limit(from, away));
		});
	}

	private void cameraOffBringsTheBodysViewBack() {
		viewFar();
		check(!context.computeOnClient(mc -> hasChunkAt(mc, start)), "the body's ground is gone");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		waitUntil(mc -> hasChunkAt(mc, start), "the body's ground");
		check(!isViewing("far"), "view ended");
		check(endReason().isEmpty(), "camera off needs no reason, was " + endReason());
	}

	private void emptyZoneKeepsBodyHeld() {
		cameraTo(empty.add(0, 5, 0));
		waitForView("empty");
		waitUntil(mc -> !hasChunkAt(mc, start), "the body's ground is gone");
		context.waitTicks(40);
		Vec3 body = context.computeOnClient(mc -> mc.player.position());
		check(context.computeOnClient(mc -> BodyGuard.held()), "body is held");
		check(body.distanceTo(start) < SAME, "body at " + start + ", was " + body);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		waitUntil(mc -> hasChunkAt(mc, start) && !BodyGuard.held(), "the body is back on its ground");
	}

	private void intoTheAir() {
		command("effect give @a slow_falling infinite 0 true");
		command("tp @a ~ ~6 ~");
		context.waitFor(mc -> mc.player.position().y > start.y + 4 && !mc.player.onGround());
	}

	private void midAirBodyWaitsForTheGround() {
		intoTheAir();
		cameraTo(far.add(0, 5, 0));
		context.waitTicks(10);
		check(!isViewing("far"), "not viewing");
		check(endReason().equals(Optional.of(ViewState.UNSAFE_BODY)), "told why, was " + endReason());
		waitUntil(mc -> mc.player.onGround(), "landed");
		waitForView("far");
	}

	private void midAirBodyMayViewItsOwnZone() {
		intoTheAir();
		cameraTo(start.add(0, 5, 0));
		waitForView("near");
		check(!context.computeOnClient(mc -> mc.player.onGround()), "still in the air");
	}

	private void secondDenialIsAnswered() {
		var d = ServerConfig.defaults();
		config(new ServerConfig(true, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), 0));
		cameraTo(far.add(0, 5, 0));
		waitUntil(mc -> GhostView.get().state().endReason().equals(Optional.of("viewer limit")), "denied");
		context.runOnClient(mc -> GhostView.get().state().askAgain());
		waitUntil(mc -> GhostView.get().state().endReason().isEmpty(), "asked again");
		waitUntil(mc -> GhostView.get().state().endReason().equals(Optional.of("viewer limit")), "denied again");
	}

	private void commandEndsTheView() {
		viewFar();
		command("execute as @p run ghostcam view off");
		waitUntil(mc -> !viewing("far"), "view ended");
		check(endReason().equals(Optional.of("turned off by command")), "told why, was " + endReason());
		cameraTo(far.add(3, 5, 0));
		context.waitTicks(20);
		check(!isViewing("far"), "moving the camera does not bring it back");
	}

	private void viewFarByCommand() {
		command("execute as @p run ghostcam view %.3f %.3f %.3f".formatted(far.x, far.y + 5, far.z));
		waitUntil(mc -> hasChunkAt(mc, far) && !hasChunkAt(mc, mc.player.position()), "chunks of far instead of the body's ground");
	}

	/** The view has already taken the ground, so entering it makes nothing worse. */
	private void midAirBodyMayEnterTheViewItHas() {
		intoTheAir();
		viewFarByCommand();
		check(!context.computeOnClient(mc -> mc.player.onGround()), "still in the air");
		cameraTo(far.add(0, 5, 0));
		waitForView("far");
	}

	private void cameraKnowsTheViewACommandOpened() {
		viewFarByCommand();
		cameraTo(far.add(0, 5, 0));
		waitForView("far");
	}

	private void withoutTheAddOnNothingIsSent() {
		var type = CameraUpdatePayload.TYPE;
		world.getServer().runOnServer(s -> ServerPlayNetworking.unregisterReceiver(s.getPlayerList().getPlayers().getFirst().connection, type.id()));
		context.waitFor(mc -> !ClientPlayNetworking.canSend(type));
		context.runOnClient(mc -> PacketProbe.clear());
		cameraTo(far.add(0, 5, 0));
		context.waitTicks(5);
		Pos before = camera();
		var reason = endReason();
		fly(10);
		check(camera().z() > before.z() + 2, "camera flies on from " + before + ", was " + camera());
		check(PacketProbe.cameraUpdates() == 0, "no camera updates, were " + PacketProbe.cameraUpdates());
		check(endReason().equals(reason), "no new reason, was " + endReason());
	}

	private void addOnBack() {
		var type = CameraUpdatePayload.TYPE;
		world.getServer().runOnServer(s -> ServerPlayNetworking.registerReceiver(s.getPlayerList().getPlayers().getFirst().connection, type,
				(payload, c) -> GhostSessions.get(c.server()).submit(c.player(), payload)));
		context.waitFor(mc -> ClientPlayNetworking.canSend(type));
		reset();
	}

	private void farMobFallsOver() {
		viewFar();
		command("summon pig %.3f %.3f %.3f {NoAI:1b}".formatted(far.x + 3, far.y, far.z));
		waitUntil(mc -> pig(mc).isPresent(), "pig in sight");
		command("kill @e[type=pig]");
		waitUntil(mc -> pig(mc).filter(p -> p.deathTime > 5).isPresent(), "pig falls over");
	}

	private static Optional<LivingEntity> pig(Minecraft mc) {
		for (var entity : mc.level.entitiesForRendering()) {
			if (entity instanceof Pig pig) {
				return Optional.of(pig);
			}
		}
		return Optional.empty();
	}

	private void farTorchHasParticles() {
		viewFar();
		// Smoke of an earlier test's mob may still hang there, or only come when it has fallen over, a second after its death.
		int calm = 0;
		for (int i = 0; i < 400 && calm < 40; i++) {
			context.waitTick();
			calm = particles() == 0 ? calm + 1 : 0;
		}
		check(particles() == 0, "none before, were " + particles());
		command("fill %d %d %d %d %d %d torch".formatted((int) far.x - 5, (int) far.y, (int) far.z - 5, (int) far.x - 1, (int) far.y, (int) far.z + 5));
		for (int i = 0; i < 100 && particles() == 0; i++) {
			context.waitTick();
		}
		check(particles() > 0, "torch particles");
		command("fill %d %d %d %d %d %d air".formatted((int) far.x - 5, (int) far.y, (int) far.z - 5, (int) far.x - 1, (int) far.y, (int) far.z + 5));
	}

	private int particles() {
		return context.computeOnClient(mc -> {
			String counts = mc.particleEngine.countParticles();
			return Integer.parseInt(counts.substring(counts.lastIndexOf(' ') + 1));
		});
	}

	private void terrainStaysInsideABlock() {
		cameraTo(start.add(0, 5, 0));
		context.waitTicks(3);
		check(FrameProbe.smartCull, "hidden terrain is left out in the open");
		cameraTo(start.add(0, -1.5, 0));
		context.waitTicks(3);
		check(!FrameProbe.smartCull, "nothing is left out inside a block");
	}
}
