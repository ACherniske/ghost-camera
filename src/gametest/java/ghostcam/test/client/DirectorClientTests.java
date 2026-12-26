package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.director.Finish;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.director.Framing;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.random.RandomGenerator;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The camera that films by itself. */
public class DirectorClientTests implements FabricClientGameTest {
	/** Always takes the last choice: first person when all is calm, a hunter's view when there is one. */
	private static final RandomGenerator LAST = new RandomGenerator() {
		@Override
		public long nextLong() {
			return -1;
		}

		@Override
		public double nextDouble() {
			return 0.999;
		}

		/** Drawn from the highest numbers, Java would draw again for ever. */
		@Override
		public int nextInt(int bound) {
			return bound - 1;
		}
	};

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private Vec3 start;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			start = context.computeOnClient(mc -> mc.player.position());
			command("gamerule spawn_mobs false");
			command("time set day");
			reset();
			kit.test("keyFilmsWhoIsFollowed", this::keyFilmsWhoIsFollowed, this::reset);
			kit.test("nobodyToFilmIsSaid", this::nobodyToFilmIsSaid, this::reset);
			kit.test("shotsChangeByThemselves", this::shotsChangeByThemselves, this::reset);
			kit.test("everyShotShowsTheTarget", this::everyShotShowsTheTarget, this::reset);
			kit.test("orbitTurnsByItself", this::orbitTurnsByItself, this::reset);
			kit.test("savedCameraIsAShot", this::savedCameraIsAShot, this::reset);
			kit.test("mouseAndWheelDoNotSpoilAShot", this::mouseAndWheelDoNotSpoilAShot, this::reset);
			kit.test("movingTakesOver", this::movingTakesOver, this::reset);
			kit.test("modeKeyTakesOver", this::modeKeyTakesOver, this::reset);
			kit.test("nextPlayerIsFilmed", this::nextPlayerIsFilmed, this::reset);
			kit.test("hunterShowsItsView", this::hunterShowsItsView, this::reset);
			kit.test("surpriseShowsBoth", this::surpriseShowsBoth, this::reset);
			kit.test("openChestHidesTheMob", this::openChestHidesTheMob, this::reset);
			kit.test("mobThatWasSeenIsNoSurprise", this::mobThatWasSeenIsNoSurprise, this::reset);
			kit.test("surpriseInANookIsTheMobsView", this::surpriseInANookIsTheMobsView, this::reset);
			kit.test("noShotFromInsideAWall", this::noShotFromInsideAWall, this::reset);
			kit.test("nobodyStandsInAShot", this::nobodyStandsInAShot, this::reset);
			kit.test("farCameraIsNoShot", this::farCameraIsNoShot, this::reset);
			kit.test("shotIsLeftWhenWallsCloseIn", this::shotIsLeftWhenWallsCloseIn, this::reset);
			kit.test("runnerHasRoomAhead", this::runnerHasRoomAhead, this::motionBack);
			kit.test("explosionShakesThePicture", this::explosionShakesThePicture, this::motionBack);
			kit.test("savedCameraZoomsIn", this::savedCameraZoomsIn, this::motionBack);
			kit.test("looksChangeThePicture", this::looksChangeThePicture, this::looksBack);
			kit.test("newPlaceIsShownFromAbove", this::newPlaceIsShownFromAbove, this::reset);
			kit.test("heroIsSeenFromBelow", this::heroIsSeenFromBelow, this::reset);
			kit.test("aDeathIsHeld", this::aDeathIsHeld, this::motionBack);
			kit.test("chaseIsSteadyWhenSheLooksBack", this::chaseIsSteadyWhenSheLooksBack, this::reset);
			kit.test("chaseIntoATunnelMovesToItsMiddle", this::chaseIntoATunnelMovesToItsMiddle, this::reset);
			kit.test("noShotThatADoorwayEnds", this::noShotThatADoorwayEnds, this::reset);
			kit.test("chaseInATunnelKeepsOffTheWalls", this::chaseInATunnelKeepsOffTheWalls, this::reset);
			kit.test("pursuitShowsBothOnTheRun", this::pursuitShowsBothOnTheRun, this::reset);
			kit.test("pursuitIsSteadyWhenSheLooksBack", this::pursuitIsSteadyWhenSheLooksBack, this::reset);
			kit.test("pursuitEndsWithoutThePursuer", this::pursuitEndsWithoutThePursuer, this::reset);
			kit.test("topLooksStraightDown", this::topLooksStraightDown, this::reset);
			kit.test("craneRises", this::craneRises, this::reset);
			kit.test("revealComesOutFromBehindAPillar", this::revealComesOutFromBehindAPillar, this::reset);
			kit.test("bigMobGetsItsEntrance", this::bigMobGetsItsEntrance, this::reset);
			kit.test("dangerIsToldFromWideToClose", this::dangerIsToldFromWideToClose, this::reset);
			kit.test("entranceKeepsOutOfTheGrass", this::entranceKeepsOutOfTheGrass, this::reset);
			kit.test("entranceKeepsOutOfTheGrassOnItsWay", this::entranceKeepsOutOfTheGrassOnItsWay, this::reset);
			kit.test("roofLeavesNoShotFromTheTop", this::roofLeavesNoShotFromTheTop, this::reset);
			kit.test("lowRoofPressesNoCameraOntoHer", this::lowRoofPressesNoCameraOntoHer, this::reset);
			kit.test("noShotFromTheTopBesideATower", this::noShotFromTheTopBesideATower, this::reset);
			kit.test("surpriseIsLeftWhenAWallPressesIt", this::surpriseIsLeftWhenAWallPressesIt, this::reset);
			kit.test("chestLidHidesNoHero", this::chestLidHidesNoHero, this::reset);
			kit.test("noShotFromTheTopUnderAHighCeiling", this::noShotFromTheTopUnderAHighCeiling, this::reset);
			kit.test("wanderingMobIsNoHunter", this::wanderingMobIsNoHunter, this::reset);
			kit.test("revealIsLeftIfOnlyHerEyesShow", this::revealIsLeftIfOnlyHerEyesShow, this::reset);
			kit.test("chaseGoesOnThoughSheIsHalfHidden", this::chaseGoesOnThoughSheIsHalfHidden, this::reset);
			kit.test("wholeBodyIsInSight", this::wholeBodyIsInSight, this::reset);
			kit.test("chaseKeepsOffLanterns", this::chaseKeepsOffLanterns, this::reset);
			kit.test("openChestIsShown", this::openChestIsShown, this::reset);
			kit.test("nookIsFilmedThroughHerEyes", this::nookIsFilmedThroughHerEyes, this::reset);
			kit.test("hunterThatLooksAwayIsLeft", this::hunterThatLooksAwayIsLeft, this::reset);
			kit.test("lostTargetIsHeldThenTheNextPlayer", this::lostTargetIsHeldThenTheNextPlayer, this::reset);
		});
		kit.finish();
	}

	private void reset() {
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			if (AutoDirector.get().on()) {
				AutoDirector.get().toggle();
			}
			AutoDirector.get().setRandomForTest(new Random(1));
			CameraRig rig = CameraRig.get();
			for (int i = 0; i < 4 && rig.target().isPresent() && rig.mode() != FollowMode.CHASE; i++) {
				rig.nextMode();
			}
			rig.turnOff();
			var cameras = CameraFile.get().cameras();
			cameras.all().forEach(c -> cameras.remove(c.number()));
		});
		world.getServer().runOnServer(s -> {
			for (ServerPlayer player : List.copyOf(s.getPlayerList().getPlayers())) {
				if (player != s.getPlayerList().getPlayers().getFirst()) {
					s.getPlayerList().remove(player);
				}
			}
		});
		command("kill @e[type=!player]");
		command("tp @a ~ ~ ~ 0 0");
		waitUntil(mc -> {
			for (Entity entity : mc.level.entitiesForRendering()) {
				if (entity instanceof LivingEntity && entity != mc.player) {
					return false;
				}
			}
			return true;
		}, "everyone else is gone");
		context.waitTicks(3);
	}

	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private void waitUntil(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 200; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected + ", was " + context.computeOnClient(mc -> AutoDirector.get().shot()));
	}

	private static Optional<Entity> entity(Minecraft mc, String name) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals(name)) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	private void summon(String type, String name, Vec3 at, int yaw) {
		command("summon %s %.3f %.3f %.3f {CustomName:\"%s\",NoAI:1b,PersistenceRequired:1b,Rotation:[%df,0f]}".formatted(type, at.x, at.y, at.z, name, yaw));
		waitUntil(mc -> entity(mc, name).isPresent(), name + " in sight");
	}

	private void join(String name, Vec3 at) {
		world.getServer().runOnServer(s -> {
			var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), name), false);
			ServerPlayer player = new ServerPlayer(s, s.overworld(), cookie.gameProfile(), cookie.clientInformation());
			Connection connection = new Connection(PacketFlow.SERVERBOUND);
			new EmbeddedChannel(connection);
			s.getPlayerList().placeNewPlayer(connection, player, cookie);
			player.setGameMode(GameType.SURVIVAL);
			player.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());
			player.teleportTo(s.overworld(), at.x, at.y, at.z, Set.of(), 0, 0, true);
		});
		waitUntil(mc -> entity(mc, name).filter(e -> e.position().distanceTo(at) < 0.1).isPresent(), name + " in sight");
	}

	private void film(String name) {
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, name).orElseThrow()));
		press(InputConstants.KEY_G);
		check(on(), "the director is on");
	}

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private boolean on() {
		return context.computeOnClient(mc -> AutoDirector.get().on());
	}

	private String subject() {
		return context.computeOnClient(mc -> AutoDirector.get().subject().map(e -> e.getName().getString()).orElse("nobody"));
	}

	private String followed() {
		return context.computeOnClient(mc -> CameraRig.get().target().map(e -> e.getName().getString()).orElse("nobody"));
	}

	private CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	/** Shows this shot, as if the director had picked it. */
	private void direct(Shot shot, String name, Camera camera) {
		context.runOnClient(mc -> CameraRig.get().direct(shot, entity(mc, name).orElseThrow(), camera, null));
		context.waitTicks(3);
	}

	/** Degrees between where the camera looks and where the eyes are. */
	private double offCentre(String name) {
		return context.computeOnClient(mc -> {
			CameraPose pose = CameraRig.get().pose();
			Vec3 to = entity(mc, name).orElseThrow().getEyePosition().subtract(pose.pos().x(), pose.pos().y(), pose.pos().z()).normalize();
			return Math.toDegrees(Math.acos(Math.clamp(Vec3.directionFromRotation(pose.pitch(), pose.yaw()).dot(to), -1, 1)));
		});
	}

	private void keyFilmsWhoIsFollowed() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		check(subject().equals("Hamlet") && followed().equals("Hamlet"), "films Hamlet, was " + subject());
		press(InputConstants.KEY_G);
		check(!on(), "off again");
		check(followed().equals("Hamlet"), "still followed, was " + followed());
		check(context.computeOnClient(mc -> CameraRig.get().active()), "the camera stays on");
	}

	private void nobodyToFilmIsSaid() {
		press(InputConstants.KEY_G);
		check(!on() && context.computeOnClient(mc -> !CameraRig.get().active()), "nothing starts");
	}

	private void shotsChangeByThemselves() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		var shots = new HashSet<Shot>();
		for (int i = 0; i < 400; i++) {
			context.waitTick();
			context.computeOnClient(mc -> AutoDirector.get().shot()).ifPresent(shots::add);
			check(followed().equals("Hamlet"), "stays with Hamlet, was " + followed());
		}
		check(shots.size() >= 3 && shots.size() <= 5, "3 to 5 shots in 20 seconds, were " + shots.size());
	}

	private void everyShotShowsTheTarget() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		var eyes = context.computeOnClient(mc -> entity(mc, "Hamlet").orElseThrow().getEyePosition());
		for (Shot shot : List.of(new Shot(Shot.Kind.CHASE, 0, 20, 8, 3, 0, 5), new Shot(Shot.Kind.CHASE, 0, -20, 4.5, 0, 0, 5),
				new Shot(Shot.Kind.SIDE, 0, 110, 4.5, 0.5, 0, 5), new Shot(Shot.Kind.ORBIT, 0, -90, 5, 2, 12, 5))) {
			direct(shot, "Hamlet", null);
			check(offCentre("Hamlet") < 1, shot + " looks at Hamlet, off by " + offCentre("Hamlet"));
			Pos at = camera().pos();
			double distance = new Vec3(at.x(), at.y(), at.z()).distanceTo(eyes);
			double wanted = shot.kind() == Shot.Kind.ORBIT ? shot.distance() : Math.hypot(shot.distance(), shot.height());
			check(Math.abs(distance - wanted) < 0.3, shot + " at its distance, was " + distance);
			context.takeScreenshot("director-" + shot.kind().name().toLowerCase(java.util.Locale.ROOT) + "-" + (int) shot.distance());
		}
	}

	private void orbitTurnsByItself() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		direct(new Shot(Shot.Kind.ORBIT, 0, 90, 5, 1, 12, 9), "Hamlet", null);
		double before = camera().yaw();
		context.waitTicks(40);
		double turned = Math.IEEEremainder(camera().yaw() - before, 360);
		check(turned > 12 && turned < 40, "about 24 degrees in 2 seconds, was " + turned);
	}

	private void savedCameraIsAShot() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		Pos at = new Pos(start.x + 6, start.y + 4, start.z + 10);
		context.runOnClient(mc -> CameraFile.get().cameras().add("tower", mc.level.dimension().identifier().toString(),
				new CameraPose(at, 0, 0), 50.0, CameraKind.FIXED));
		film("Hamlet");
		check(picks(Shot.Kind.CAMERA, 100), "the saved camera is used");
		context.waitTicks(2);
		check(camera().pos().equals(at), "at the camera, was " + camera());
		check(offCentre("Hamlet") < 1, "and turned to Hamlet, off by " + offCentre("Hamlet"));
		check(context.computeOnClient(mc -> CameraRig.get().fov()) == 50, "with its field of view");
		command("fill %d %d %d %d %d %d stone".formatted((int) Math.floor(start.x) + 3, (int) start.y, (int) start.z + 5, (int) Math.floor(start.x) + 3, (int) start.y + 6, (int) start.z + 15));
		for (int i = 0; i < 40; i++) {
			context.waitTick();
		}
		boolean left = context.computeOnClient(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.CAMERA).isEmpty());
		command("fill %d %d %d %d %d %d air".formatted((int) Math.floor(start.x) + 3, (int) start.y, (int) start.z + 5, (int) Math.floor(start.x) + 3, (int) start.y + 6, (int) start.z + 15));
		check(left, "a wall in the way ends the shot");
	}

	private void mouseAndWheelDoNotSpoilAShot() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		direct(new Shot(Shot.Kind.ORBIT, 0, 90, 7, 1, 0, 9), "Hamlet", null);
		context.waitTicks(5);
		CameraPose before = camera();
		turnMouse();
		context.getInput().scroll(3);
		context.waitTicks(20);
		CameraPose after = camera();
		check(Math.abs(after.yaw() - before.yaw()) < 0.1 && Math.abs(after.pos().x() - before.pos().x()) < 0.05, "same picture, from " + before + " to " + after);
		context.runOnClient(mc -> CameraRig.get().endDirection());
		context.waitTicks(40);
		var eyes = context.computeOnClient(mc -> entity(mc, "Hamlet").orElseThrow().getEyePosition());
		Pos at = camera().pos();
		check(Math.abs(new Vec3(at.x(), at.y(), at.z()).distanceTo(eyes) - 5) < 0.1, "the user's own distance is as before, camera " + camera());
		turnMouse();
		check(Math.abs(camera().yaw() - before.yaw()) > 5, "afterwards the mouse turns it, was " + camera());
	}

	/** Minecraft ignores the first movement. */
	private void turnMouse() {
		context.getInput().moveCursor(1, 1);
		context.waitTick();
		context.getInput().moveCursor(200, 0);
		context.waitTicks(20);
	}

	private void movingTakesOver() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		context.waitTicks(5);
		context.getInput().holdKeyFor(o -> o.keyUp, 5);
		context.waitTicks(2);
		check(!on(), "the user flies");
	}

	private void modeKeyTakesOver() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		press(InputConstants.KEY_B);
		check(!on() && followed().equals("Hamlet"), "the user follows Hamlet, was " + followed());
	}

	private void nextPlayerIsFilmed() {
		join("alice", start.add(0, 0, 6));
		join("bob", start.add(4, 0, 6));
		film("alice");
		press(InputConstants.KEY_RBRACKET);
		check(on() && subject().equals("bob") && followed().equals("bob"), "films bob now, was " + subject());
	}

	private void hunterShowsItsView() {
		join("alice", start.add(0, 0, 14));
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
		film("alice");
		context.waitTicks(20);
		check(followed().equals("alice"), "alice while all is calm, was " + followed());
		// Too near for an entrance.
		summon("ravager", "Beast", start.add(0, 0, 8), 0);
		world.getServer().runOnServer(s -> {
			for (Entity entity : s.overworld().getAllEntities()) {
				if (entity instanceof Mob mob && mob.getName().getString().equals("Beast")) {
					mob.setAggressive(true);
				}
			}
		});
		waitForTheHunter();
		context.waitTicks(3);
		check(followed().equals("Beast") && subject().equals("alice"), "the beast's view of alice, was " + followed() + " of " + subject());
		check(context.computeOnClient(mc -> CameraRig.get().mode()) == FollowMode.FIRST_PERSON, "through its eyes");
		context.takeScreenshot("director-hunter");
		waitUntil(mc -> CameraRig.get().target().filter(e -> e.getName().getString().equals("alice")).isPresent(), "back to alice");
		check(on(), "still on");
	}

	/** Its view is never the first shot of the danger here. */
	private void waitForTheHunter() {
		for (int i = 0; i < 400 && kind() != Shot.Kind.HUNTER; i++) {
			context.waitTick();
		}
		check(kind() == Shot.Kind.HUNTER, "a shot of the hunter, was " + shot());
	}

	private void attack(String name) {
		world.getServer().runOnServer(s -> {
			for (Entity entity : s.overworld().getAllEntities()) {
				if (entity instanceof Mob mob && mob.getName().getString().equals(name)) {
					mob.setAggressive(true);
				}
			}
		});
	}

	/** Films alice, who looks south, for long enough that a surprise counts. */
	private void filmAlice(Vec3 at) {
		join("alice", at);
		film("alice");
		context.waitTicks(65);
	}

	private Shot.Kind kind() {
		return context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow().kind());
	}

	private void waitForKind(Shot.Kind kind) {
		waitUntil(mc -> AutoDirector.get().shot().filter(s -> s.kind() == kind).isPresent(), "a shot " + kind);
	}

	private void surpriseShowsBoth() {
		filmAlice(start.add(0, 0, 14));
		summon("ravager", "Beast", start.add(0, 0, 5), 0);
		attack("Beast");
		waitForKind(Shot.Kind.SURPRISE);
		context.waitTicks(3);
		check(followed().equals("alice") && subject().equals("alice"), "alice, was " + followed());
		check(offCentre("alice") < 1, "alice in the middle, off by " + offCentre("alice"));
		check(offCentre("Beast") > 3 && offCentre("Beast") < 45, "the beast beside her, off by " + offCentre("Beast"));
		check(camera().pos().z() > start.z + 15, "seen from in front of her, was " + camera());
		CameraPose before = camera();
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(90));
		context.waitTicks(10);
		check(camera().equals(before), "stands still when she turns, was " + camera());
		context.takeScreenshot("director-surprise");
	}

	/** The mob is right in front of her, behind the chest. */
	private void openChestHidesTheMob() {
		filmAlice(start.add(0, 0, 2));
		command("setblock ~ ~ ~4 chest[facing=north]");
		world.getServer().runOnServer(s -> {
			var alice = s.getPlayerList().getPlayers().getLast();
			alice.setXRot(35);
			var chest = BlockPos.containing(start.add(0, 0, 4));
			s.overworld().blockEvent(chest, s.overworld().getBlockState(chest).getBlock(), 1, 1);
		});
		context.waitTicks(10);
		summon("ravager", "Beast", start.add(0, 0, 11), 180);
		attack("Beast");
		boolean[] shown = new boolean[1];
		for (int i = 0; i < 60 && !shown[0]; i++) {
			context.waitTick();
			shown[0] = kind() == Shot.Kind.SURPRISE;
		}
		context.takeScreenshot("director-surprise-chest");
		command("setblock ~ ~ ~4 air");
		check(shown[0], "a surprise in the chest");
	}

	private void mobThatWasSeenIsNoSurprise() {
		filmAlice(start.add(0, 0, 2));
		summon("ravager", "Beast", start.add(0, 0, 11), 180);
		attack("Beast");
		for (int i = 0; i < 100; i++) {
			context.waitTick();
			check(kind() != Shot.Kind.SURPRISE, "no surprise, as she sees it");
			if (i == 40) {
				world.getServer().runOnServer(s -> {
					var alice = s.getPlayerList().getPlayers().getLast();
					alice.teleportTo(s.overworld(), alice.getX(), alice.getY(), alice.getZ(), Set.of(), 180, 0, true);
				});
			}
		}
	}

	/** Walls on both sides and in front leave no place for the camera. */
	private void surpriseInANookIsTheMobsView() {
		String walls = "fill ~-1 ~ ~13 ~1 ~3 ~15 ";
		command(walls + "stone");
		command("fill ~ ~ ~13 ~ ~3 ~14 air");
		try {
			filmAlice(start.add(0, 0, 14));
			summon("ravager", "Beast", start.add(0, 0, 5), 0);
			attack("Beast");
			Shot.Kind before = kind();
			waitUntil(mc -> AutoDirector.get().shot().orElseThrow().kind() != before, "a cut");
			check(kind() == Shot.Kind.HUNTER, "the first cut is to the beast, was " + kind());
			context.waitTicks(2);
			check(followed().equals("Beast") && subject().equals("alice"), "the beast's view of alice, was " + followed());
		} finally {
			command(walls + "air");
		}
	}

	/** Moves alice south, away from the beast behind her, which keeps up if it is there. */
	private void run(double z, boolean beast) {
		world.getServer().runOnServer(s -> {
			for (Entity entity : s.overworld().getAllEntities()) {
				String name = entity.getName().getString();
				if (name.equals("alice") || beast && name.equals("Beast")) {
					entity.setPos(start.x, start.y, start.z + z - (name.equals("alice") ? 0 : 6));
				}
			}
		});
		context.waitTick();
	}

	private void motion(double motion) {
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withCameraMotion(motion)));
	}

	private void motionBack() {
		motion(1);
		reset();
	}

	/** Degrees the picture is turned to the right of the shot, up from it, and the part of its field of view it shows. */
	private Vec3 look() {
		return context.computeOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			return new Vec3(rig.picture().yaw() - rig.pose().yaw(), rig.pose().pitch() - rig.picture().pitch(), rig.pictureFov() / rig.fov());
		});
	}

	private void runnerHasRoomAhead() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		Pos at = new Pos(start.x + 10, start.y + 2, start.z + 12);
		context.runOnClient(mc -> CameraFile.get().cameras().add("east", mc.level.dimension().identifier().toString(), new CameraPose(at, 0, 0), 70.0, CameraKind.FIXED));
		film("alice");
		check(picks(Shot.Kind.CAMERA, 100), "the saved camera is used");
		context.waitTicks(2);
		check(Math.abs(look().x) < 1, "in the middle while she stands, was " + look().x);
		double z = 8;
		for (int i = 0; i < 30; i++) {
			z += 0.28;
			run(z, false);
		}
		check(kind() == Shot.Kind.CAMERA, "still the saved camera, was " + kind());
		// She runs south; seen from the east that is to the left.
		check(look().x < -5 && look().x > -12, "room ahead of her, was " + look().x);
	}

	private void explosionShakesThePicture() {
		join("alice", start.add(0, 0, 8));
		// A hit shakes the picture too.
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").setPermanentlyInvulnerable(true));
		film("alice");
		// Near enough to feel it.
		waitUntil(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.CHASE || s.kind() == Shot.Kind.ORBIT || s.kind() == Shot.Kind.HERO).isPresent(), "a shot from near");
		context.waitTicks(3);
		double calm = most(10);
		// Next to the camera, or it would be weaker in a shot from further away.
		Pos at = context.computeOnClient(mc -> CameraRig.get().pose().pos());
		world.getServer().runOnServer(s -> s.overworld().explode(null, at.x(), at.y(), at.z(), 2, Level.ExplosionInteraction.NONE));
		double shaken = most(10);
		check(calm < 0.45, "a calm picture first, moved by " + calm);
		check(shaken > 0.5 && shaken < 4, "a shake, was " + shaken);
		context.waitTicks(20);
		double after = most(5);
		check(after < 0.45, "over soon, was " + after);
	}

	/** The most the picture is turned up or down in any frame of so many ticks; a shake is quicker than the ticks. */
	private double most(int ticks) {
		context.runOnClient(mc -> FrameProbe.mostPitch = 0);
		context.waitTicks(ticks);
		return context.computeOnClient(mc -> FrameProbe.mostPitch);
	}

	private void savedCameraZoomsIn() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		Pos at = new Pos(start.x + 14, start.y + 2, start.z + 8);
		context.runOnClient(mc -> CameraFile.get().cameras().add("far", mc.level.dimension().identifier().toString(), new CameraPose(at, 0, 0), 70.0, CameraKind.FIXED));
		film("alice");
		check(picks(Shot.Kind.CAMERA, 100), "the saved camera is used");
		context.waitTicks(2);
		check(look().z > 0.5 && look().z < 0.65, "alice is brought closer, was " + look().z);
		check(context.computeOnClient(mc -> CameraRig.get().fov()) == 70, "the camera itself stays as it is");
	}

	private void settings(UnaryOperator<ClientSettings> change) {
		context.runOnClient(mc -> SettingsFile.get().set(change.apply(SettingsFile.get().settings())));
	}

	private void looksBack() {
		settings(s -> s.withLook(ClientSettings.Look.NATURAL).withCinemaBars(false));
		reset();
	}

	private boolean applied(String look) {
		return context.computeOnClient(mc -> mc.gameRenderer.getAppliedPostEffects().contains(Identifier.fromNamespaceAndPath("ghostcam", look)));
	}

	private void looksChangeThePicture() {
		join("alice", start.add(0, 0, 8));
		context.waitTicks(3);
		check(!applied("natural"), "nothing without the director");
		film("alice");
		context.waitTicks(3);
		check(applied("natural"), "the natural look");
		for (var look : List.of(ClientSettings.Look.WARM, ClientSettings.Look.COLD, ClientSettings.Look.NOIR)) {
			settings(s -> s.withLook(look).withCinemaBars(true));
			context.waitTicks(15);
			check(applied(look.name().toLowerCase(Locale.ROOT)), "the look " + look);
			check(!applied("natural"), "and no other");
			context.takeScreenshot("look-" + look.name().toLowerCase(Locale.ROOT));
		}
		settings(s -> s.withLook(ClientSettings.Look.OFF));
		context.waitTicks(3);
		check(!applied("noir"), "none");
	}

	private void newPlaceIsShownFromAbove() {
		join("alice", start.add(0, 0, 8));
		context.runOnClient(mc -> AutoDirector.get().setRandomForTest(random(1)));
		film("alice");
		// It may be the third or fourth shot.
		for (int i = 0; i < 700 && kind() != Shot.Kind.HIGH; i++) {
			context.waitTick();
		}
		check(kind() == Shot.Kind.HIGH, "a shot from above");
		context.waitTicks(3);
		check(camera().pos().y() > start.y + 6, "high up, was " + camera());
		check(offCentre("alice") < 3, "alice in the middle, off by " + offCentre("alice"));
		context.takeScreenshot("director-high");
		waitUntil(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.HIGH).isEmpty(), "it ends");
		for (int i = 0; i < 600; i++) {
			context.waitTick();
			check(kind() != Shot.Kind.HIGH, "the place was shown already");
		}
		// 65 blocks from there.
		run(-57, false);
		for (int i = 0; i < 700 && kind() != Shot.Kind.HIGH && kind() != Shot.Kind.CRANE; i++) {
			context.waitTick();
		}
		check(kind() == Shot.Kind.HIGH || kind() == Shot.Kind.CRANE && shot().height() > 4, "another place, from above again, was " + shot());
	}

	private void heroIsSeenFromBelow() {
		join("alice", start.add(0, 0, 8));
		direct(new Shot(Shot.Kind.HERO, 0, 145, 3.2, -0.9, 0, 5), "alice", null);
		check(camera().pitch() < -5 && camera().pos().y() > start.y + 0.2, "low and looking up, was " + camera());
		check(camera().pos().z() > start.z + 9, "from before her, was " + camera());
		context.takeScreenshot("director-hero");
	}

	private void aDeathIsHeld() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(10);
		waitUntil(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.CHASE || s.kind() == Shot.Kind.ORBIT).isPresent(), "a shot of her");
		context.waitTicks(3);
		command("kill alice");
		waitUntil(mc -> CameraRig.get().targetLost(), "she is dead");
		CameraPose before = camera();
		double wide = look().z;
		context.waitTicks(60);
		check(camera().equals(before), "the camera stays, was " + camera() + " after " + before);
		check(look().z < wide * 0.9, "and goes in, was " + look().z + " after " + wide);
	}

	private void chaseIsSteadyWhenSheLooksBack() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		// Before she runs out of sight of the body.
		check(picks(Shot.Kind.CHASE, 100), "a chase");
		double z = 8;
		int chases = 0;
		for (int i = 0; i < 700 && chases < 60; i++) {
			z += 0.28;
			boolean back = i % 40 > 25;
			world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(back ? 150 : 0));
			run(z, false);
			if (kind() == Shot.Kind.CHASE && i > 5) {
				chases++;
				check(offCentre("alice") < 12, "alice in the middle, off by " + offCentre("alice"));
				check(camera().pos().z() < start.z + z - 1.5, "behind her, was " + camera() + " for " + (start.z + z));
			}
		}
		check(chases >= 60, "enough of a chase, was " + chases);
	}

	private void chaseIntoATunnelMovesToItsMiddle() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z + 14, (int) Math.floor(start.x) + 2, (int) start.y + 3, (int) start.z + 60);
		command("fill " + at + " stone hollow");
		// Three wide and three high, and open at the front.
		command("fill %d %d %d %d %d %d air".formatted((int) Math.floor(start.x) - 1, (int) start.y, (int) start.z + 14, (int) Math.floor(start.x) + 1, (int) start.y + 2, (int) start.z + 14));
		try {
			film("alice");
			Shot last = shot();
			for (int i = 0; i < 1200 && !(shot() != last && kind() == Shot.Kind.CHASE && Math.abs(shot().yawOffset()) > 12 && shot().distance() < 5); i++) {
				last = shot();
				context.waitTick();
			}
			Shot chase = shot();
			check(chase.kind() == Shot.Kind.CHASE && Math.abs(chase.yawOffset()) > 12, "a chase shot from an angle, was " + chase);
			check(Math.abs(camera().pos().x() - start.x) > 0.6, "at an angle in the open, was " + camera());
			for (double z = 8; z < 30; z += 0.28) {
				run(z, false);
			}
			check(shot() == chase, "the same shot, was " + shot());
			double off = Math.abs(camera().pos().x() - start.x);
			check(off < 0.35, "in the middle of the tunnel, off by " + off + " in " + chase);
		} finally {
			command("fill " + at + " air replace stone");
			command("fill %d %d %d %d %d %d grass_block".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z + 14, (int) Math.floor(start.x) + 2, (int) start.y - 1, (int) start.z + 60));
		}
	}

	private void noShotThatADoorwayEnds() {
		join("alice", start.add(0, 0, 8));
		var open = firstShots();
		check(open.contains(Shot.Kind.HIGH) && open.contains(Shot.Kind.SIDE), "from above and from the side in the open, was " + open);
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z + 15, (int) Math.floor(start.x) + 2, (int) start.y + 3, (int) start.z + 40);
		command("fill " + at + " stone hollow");
		command("fill %d %d %d %d %d %d air".formatted((int) Math.floor(start.x) - 1, (int) start.y, (int) start.z + 15, (int) Math.floor(start.x) + 1, (int) start.y + 2, (int) start.z + 15));
		try {
			var door = firstShots();
			check(!door.contains(Shot.Kind.HIGH) && !door.contains(Shot.Kind.SIDE), "she is in the tunnel in a second, was " + door);
		} finally {
			command("fill " + at + " air replace stone");
			command("fill %d %d %d %d %d %d grass_block".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z + 15, (int) Math.floor(start.x) + 2, (int) start.y - 1, (int) start.z + 40));
		}
	}

	/** What the director may cut to while alice runs, four blocks before z 15. */
	private Set<Shot.Kind> firstShots() {
		var kinds = EnumSet.noneOf(Shot.Kind.class);
		for (int seed = 1; seed <= 24; seed++) {
			int s = seed;
			run(7.7, false);
			film("alice");
			for (double z = 8; z < 11; z += 0.28) {
				run(z, false);
			}
			// A new picker cuts at once.
			context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(s)));
			run(11.2, false);
			run(11.5, false);
			kinds.add(kind());
			context.runOnClient(mc -> CameraRig.get().turnOff());
			context.waitTick();
		}
		return kinds;
	}

	private void chaseInATunnelKeepsOffTheWalls() {
		join("alice", start.add(0, 0, 8));
		// Three wide and three high.
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y + 3, (int) start.z + 110);
		command("fill " + at + " stone hollow");
		try {
			film("alice");
			double z = 8;
			int chases = 0;
			for (int i = 0; i < 380; i++) {
				z += 0.25;
				run(z, false);
				if (kind() == Shot.Kind.CHASE) {
					chases++;
					double off = Math.abs(camera().pos().x() - start.x);
					check(off < 1, "the middle of the tunnel, off by " + off + " in " + shot());
				}
			}
			check(chases > 30, "a chase, was " + chases);
		} finally {
			command("fill " + at + " air replace stone");
			command("fill %d %d %d %d %d %d grass_block".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y - 1, (int) start.z + 110));
		}
	}

	private Shot shot() {
		return context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow());
	}

	private double pursuit() {
		join("alice", start.add(0, 0, 8));
		summon("ravager", "Beast", start.add(0, 0, 2), 0);
		attack("Beast");
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(new Random(4)));
		film("alice");
		for (double z = 8; z < 60; z += 0.25) {
			run(z, true);
			if (kind() == Shot.Kind.PURSUIT) {
				return z;
			}
		}
		check(false, "a shot of the pursuit");
		return 0;
	}

	private void pursuitShowsBothOnTheRun() {
		double z = pursuit();
		for (int i = 0; i < 30; i++) {
			z += 0.25;
			run(z, true);
			check(kind() == Shot.Kind.PURSUIT, "still the pursuit after " + i + " ticks, was " + kind());
			check(followed().equals("alice") && offCentre("alice") < 8, "alice in the middle, off by " + offCentre("alice"));
			check(offCentre("Beast") < 35, "the beast behind her, off by " + offCentre("Beast"));
		}
		check(camera().pos().z() > start.z + z + 2, "ahead of her, was " + camera() + " for " + (start.z + z));
		context.takeScreenshot("director-pursuit");
	}

	private void pursuitIsSteadyWhenSheLooksBack() {
		double z = pursuit();
		for (int i = 0; i < 30; i++) {
			z += 0.25;
			world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(150));
			run(z, true);
			check(kind() == Shot.Kind.PURSUIT, "still the pursuit after " + i + " ticks, was " + kind());
			check(offCentre("Beast") < 35, "the beast behind her, off by " + offCentre("Beast"));
			check(camera().pos().z() > start.z + z + 2, "ahead of her, was " + camera() + " for " + (start.z + z));
		}
	}

	private void pursuitEndsWithoutThePursuer() {
		double z = pursuit();
		command("kill @e[type=ravager]");
		for (int i = 0; i < 24; i++) {
			z += 0.25;
			run(z, false);
		}
		check(kind() != Shot.Kind.PURSUIT, "nobody is after her any more");
	}

	private double cameraDistance(String name) {
		return context.computeOnClient(mc -> {
			Pos at = CameraRig.get().pose().pos();
			return entity(mc, name).orElseThrow().getEyePosition().distanceTo(new Vec3(at.x(), at.y(), at.z()));
		});
	}

	/** Has the director pick this many shots, and looks at each once it stands. */
	private void eachShot(int shots, java.util.function.Consumer<Shot> look) {
		for (int i = 0; i < shots; i++) {
			int seed = i;
			context.runOnClient(mc -> {
				AutoDirector.get().toggle();
				AutoDirector.get().setLooseForTest(random(seed));
				AutoDirector.get().toggle();
			});
			context.waitTicks(2);
			look.accept(context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow()));
		}
	}

	private static boolean fromOutside(Shot shot) {
		return switch (shot.kind()) {
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, TOP, CRANE -> true;
			case CAMERA, FIRST_PERSON, HUNTER, SURPRISE, REVEAL, MONSTER -> false;
		};
	}

	private void noShotFromInsideAWall() {
		String walls = "fill ~-2 ~ ~2 ~2 ~4 ~30 ";
		command(walls + "stone");
		command("fill ~-1 ~ ~2 ~1 ~3 ~30 air");
		try {
			summon("pig", "Hamlet", start.add(0, 0, 16), 0);
			film("Hamlet");
			var kinds = new HashSet<Shot.Kind>();
			eachShot(40, shot -> {
				kinds.add(shot.kind());
				double wanted = Framing.distance(shot);
				check(!fromOutside(shot) || cameraDistance("Hamlet") >= wanted * 0.69, shot + " has room, was " + cameraDistance("Hamlet"));
			});
			check(kinds.contains(Shot.Kind.CHASE), "still a chase at times, were " + kinds);
		} finally {
			command(walls + "air");
		}
	}

	private void nobodyStandsInAShot() {
		summon("pig", "Hamlet", start.add(0, 0, 16), 0);
		summon("ravager", "Beast", start.add(0, 0, 13), 0);
		film("Hamlet");
		var kinds = new HashSet<Shot.Kind>();
		eachShot(40, shot -> {
			kinds.add(shot.kind());
			boolean covered = context.computeOnClient(mc -> {
				Pos at = CameraRig.get().pose().pos();
				var beast = entity(mc, "Beast").orElseThrow().getBoundingBox();
				return beast.clip(new Vec3(at.x(), at.y(), at.z()), entity(mc, "Hamlet").orElseThrow().getEyePosition()).isPresent();
			});
			check(!fromOutside(shot) || !covered, "the beast is not in " + shot);
		});
		check(kinds.contains(Shot.Kind.ORBIT), "from the other side, were " + kinds);
	}

	private void farCameraIsNoShot() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		saveCamera("far", start.add(25, 8, 10));
		saveCamera("near", start.add(6, 4, 10));
		film("Hamlet");
		var used = new HashSet<Integer>();
		eachShot(40, shot -> {
			if (shot.kind() == Shot.Kind.CAMERA) {
				used.add(shot.camera());
			}
		});
		check(used.equals(Set.of(2)), "only the near one, were " + used);
	}

	private void saveCamera(String name, Vec3 at) {
		context.runOnClient(mc -> CameraFile.get().cameras().add(name, mc.level.dimension().identifier().toString(),
				new CameraPose(new Pos(at.x, at.y, at.z), 0, 0), 70.0, CameraKind.FIXED));
	}

	/** The first number of {@code new Random(1)}, {@code new Random(2)} and so on is nearly the same. */
	private static Random random(int number) {
		return new Random(number * 1_000_003L);
	}

	private void shotIsLeftWhenWallsCloseIn() {
		summon("pig", "Hamlet", start.add(0, 0, 16), 0);
		film("Hamlet");
		int[] seed = {0};
		while (!fromOutside(context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow()))) {
			context.runOnClient(mc -> {
				AutoDirector.get().toggle();
				AutoDirector.get().setLooseForTest(random(seed[0]++));
				AutoDirector.get().toggle();
			});
			context.waitTicks(2);
			check(seed[0] < 100, "a shot from outside, was " + shot());
		}
		Shot before = context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow());
		String walls = "fill ~-2 ~ ~14 ~2 ~4 ~18 ";
		command(walls + "stone");
		command("fill ~-1 ~ ~15 ~1 ~3 ~17 air");
		try {
			// Calm shots last 5 seconds or more.
			context.waitTicks(30);
			check(context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow() != before), "left soon");
			context.waitTicks(2);
			boolean soon = context.computeOnClient(mc -> !fromOutside(AutoDirector.get().shot().orElseThrow()) || AutoDirector.get().shot().orElseThrow().distance() < 4);
			check(soon, "something that fits, was " + context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow()));
		} finally {
			command(walls + "air");
		}
	}

	private void topLooksStraightDown() {
		join("alice", start.add(0, 0, 8));
		direct(new Shot(Shot.Kind.TOP, 0, 20, 0.4, 11, 4, 5), "alice", null);
		check(camera().pitch() > 85 && camera().pos().y() > start.y + 11, "right above her, was " + camera());
		check(offCentre("alice") < 1, "alice in the middle, off by " + offCentre("alice"));
		context.takeScreenshot("director-top");
	}

	private void craneRises() {
		join("alice", start.add(0, 0, 8));
		direct(new Shot(Shot.Kind.CRANE, 0, 30, 3.8, -0.4, 3, 6, new Shot.End(12, 7.5)), "alice", null);
		double before = camera().pos().y();
		check(before < start.y + 1.6, "low at first, was " + camera());
		context.takeScreenshot("director-crane-low");
		for (int i = 0; i < 110; i++) {
			context.waitTick();
			double now = camera().pos().y();
			check(now >= before - 0.01 && now < before + 0.2, "rises gently, from " + before + " to " + now);
			check(offCentre("alice") < 3, "alice in the middle, off by " + offCentre("alice"));
			before = now;
		}
		check(Math.abs(before - (start.y + 1.62 + 7.5)) < 0.2 && Math.abs(cameraDistance("alice") - Math.hypot(12, 7.5)) < 0.2, "at its end, was " + camera());
		context.takeScreenshot("director-crane-high");
	}

	private boolean visible(String name) {
		return context.computeOnClient(mc -> {
			Pos at = CameraRig.get().pose().pos();
			return mc.level.clip(new ClipContext(new Vec3(at.x(), at.y(), at.z()), entity(mc, name).orElseThrow().getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
					.getType() == HitResult.Type.MISS;
		});
	}

	/** Has the director pick again and again until it is this kind. */
	private boolean picks(Shot.Kind kind, int times) {
		for (int seed = 0; seed < times; seed++) {
			int s = seed;
			context.runOnClient(mc -> {
				AutoDirector.get().toggle();
				AutoDirector.get().setLooseForTest(random(s));
				AutoDirector.get().toggle();
			});
			if (kind() == kind) {
				return true;
			}
			context.waitTick();
		}
		return false;
	}

	private void revealComesOutFromBehindAPillar() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		check(!picks(Shot.Kind.REVEAL, 40), "nothing to come out from behind of in the open");
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 1, 12))).isAir(), "the pillar is there");
			boolean picked = picks(Shot.Kind.REVEAL, 200);
			check(picked, "a reveal");
			context.waitTicks(1);
			check(!visible("alice"), "hidden at first, from " + camera());
			check(context.computeOnClient(mc -> Finish.get().hidesNameOf(entity(mc, "alice").orElseThrow(), 400)), "and no name through the wall");
			context.takeScreenshot("director-reveal-hidden");
			context.waitTicks(30);
			check(kind() == Shot.Kind.REVEAL, "still on, was " + kind());
			for (int i = 0; i < 50; i++) {
				check(visible("alice"), "in sight from now on, from " + camera());
				context.waitTick();
			}
			check(kind() == Shot.Kind.REVEAL && offCentre("alice") < 1, "to the end, off by " + offCentre("alice"));
			context.takeScreenshot("director-reveal-seen");
		} finally {
			command("fill ~ ~ ~12 ~ ~3 ~12 air");
		}
	}

	private void bigMobGetsItsEntrance() {
		join("alice", start.add(0, 0, 16));
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(180));
		film("alice");
		context.waitTicks(30);
		// She sees it, so it is no surprise.
		summon("ravager", "Beast", start.add(0, 0, 4), 0);
		attack("Beast");
		waitForKind(Shot.Kind.MONSTER);
		context.waitTicks(3);
		check(followed().equals("Beast") && subject().equals("alice"), "the beast in alice's film, was " + followed() + " of " + subject());
		check(camera().pos().y() < start.y + 0.7 && camera().pitch() < -5, "from the ground, was " + camera());
		check(camera().pos().z() > start.z + 6, "from before it, was " + camera());
		check(offCentre("Beast") < 3, "the beast in the middle, off by " + offCentre("Beast"));
		context.takeScreenshot("director-monster");
		waitUntil(mc -> AutoDirector.get().shot().orElseThrow().kind() != Shot.Kind.MONSTER, "it ends");
		for (int i = 0; i < 200; i++) {
			context.waitTick();
			check(kind() != Shot.Kind.MONSTER, "only once");
		}
	}

	/** The film begins with her in peace; then the beast comes. */
	private void dangerIsToldFromWideToClose() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		double z = 8;
		for (int i = 0; i < 50; i++) {
			run(z += 0.25, false);
		}
		Shot calm = shot();
		summon("ravager", "Beast", start.add(0, 0, z - 6), 0);
		attack("Beast");
		var shots = new java.util.ArrayList<Shot>();
		for (int i = 0; i < 520 && shots.size() < 4; i++) {
			run(z += 0.18, true);
			// It may surprise her; then the sequence goes on.
			if (shot() != calm && kind() != Shot.Kind.SURPRISE && (shots.isEmpty() || shots.getLast() != shot())) {
				shots.add(shot());
				context.takeScreenshot("director-danger-" + shots.size());
			}
		}
		check(shots.size() >= 3, "three shots, were " + shots);
		check(shots.get(0).kind() == Shot.Kind.TOP || shots.get(0).kind() == Shot.Kind.CHASE && shots.get(0).distance() >= 8, "wide first, were " + shots);
		check(shots.get(2).kind() == Shot.Kind.FIRST_PERSON || Framing.distance(shots.get(2)) < 4, "close last, were " + shots);
		check(shots.get(0).seconds() > shots.get(1).seconds() && shots.get(1).seconds() > shots.get(2).seconds(), "faster and faster, were " + shots);
	}

	private void entranceKeepsOutOfTheGrass() {
		entranceBeside("fill ~-8 ~ ~-2 ~8 ~ ~14 ");
	}

	/** The camera goes backwards before the mob. */
	private void entranceKeepsOutOfTheGrassOnItsWay() {
		entranceBeside("fill ~-8 ~ ~11 ~8 ~ ~14 ");
	}

	private void entranceBeside(String grass) {
		join("alice", start.add(0, 0, 16));
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(180));
		command(grass + "short_grass");
		try {
			film("alice");
			context.waitTicks(60);
			summon("ravager", "Beast", start.add(0, 0, 4), 0);
			attack("Beast");
			waitForKind(Shot.Kind.MONSTER);
			context.waitTicks(3);
			check(camera().pos().y() > start.y + 0.95 && camera().pitch() < 0, "above the grass and looking up, was " + camera());
			context.takeScreenshot("director-monster-grass");
		} finally {
			command(grass + "air");
		}
	}

	private void roofLeavesNoShotFromTheTop() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		check(picks(Shot.Kind.CRANE, 200), "a crane in the open");
		command("fill ~-12 ~4 ~-4 ~12 ~4 ~20 stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 4, 8))).isAir(), "the roof is there");
			check(!picks(Shot.Kind.CRANE, 60), "no crane through the roof");
			for (int i = 0; i < 900; i++) {
				context.waitTick();
				check(kind() != Shot.Kind.TOP && kind() != Shot.Kind.CRANE, "nothing from above the roof, was " + kind());
			}
		} finally {
			command("fill ~-12 ~4 ~-4 ~12 ~4 ~20 air");
		}
	}

	private void notInHerFace(String when) {
		check(kind() == Shot.Kind.FIRST_PERSON || cameraDistance("alice") >= 1.4, "off her face " + when + ", was " + cameraDistance("alice") + " in " + shot());
	}

	private void lowRoofPressesNoCameraOntoHer() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		check(picks(Shot.Kind.TOP, 300), "a shot from above in the open");
		command("fill ~-6 ~2 ~14 ~6 ~3 ~30 stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 2, 20))).isAir(), "the roof is there");
			for (double z = 8; z < 24; z += 0.28) {
				check(z > 12 || kind() == Shot.Kind.TOP, "from above up to the roof, was " + kind());
				run(z, false);
				notInHerFace("at " + z);
			}
		} finally {
			command("fill ~-6 ~2 ~14 ~6 ~3 ~30 air");
		}
	}

	/** It leaves room above her, but would fill half of the picture. */
	private void noShotFromTheTopBesideATower() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		check(picks(Shot.Kind.TOP, 300), "a shot from above in the open");
		String tower = "fill ~2 ~ ~2 ~4 ~14 ~14 ";
		command(tower + "stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(2, 10, 8))).isAir(), "the tower is there");
			context.waitTicks(20);
			check(kind() != Shot.Kind.TOP, "left soon, was " + shot());
			check(!picks(Shot.Kind.TOP, 300), "none beside the tower, was " + shot());
		} finally {
			command(tower + "air");
		}
	}

	/** The camera goes along with her until a wall behind it stops it. */
	private void surpriseIsLeftWhenAWallPressesIt() {
		String wall = "fill ~-6 ~ ~22 ~6 ~5 ~23 ";
		command(wall + "stone");
		try {
			filmAlice(start.add(0, 0, 14));
			summon("ravager", "Beast", start.add(0, 0, 5), 0);
			attack("Beast");
			waitForKind(Shot.Kind.SURPRISE);
			for (double z = 14; z < 21.4; z += 0.28) {
				check(z > 16 || kind() == Shot.Kind.SURPRISE, "still on far from the wall, was " + kind());
				run(z, false);
				notInHerFace("at " + z);
			}
		} finally {
			command(wall + "air");
		}
	}

	/** The hero's camera is where the open lid is. */
	private void chestLidHidesNoHero() {
		join("alice", start.add(0, 0, 2));
		film("alice");
		check(picks(Shot.Kind.HERO, 300), "a hero in the open");
		command("setblock ~ ~ ~4 chest[facing=north]");
		try {
			world.getServer().runOnServer(s -> {
				s.getPlayerList().getPlayers().getLast().setXRot(35);
				var chest = BlockPos.containing(start.add(0, 0, 4));
				s.overworld().blockEvent(chest, s.overworld().getBlockState(chest).getBlock(), 1, 1);
			});
			context.waitTicks(10);
			check(!picks(Shot.Kind.HERO, 300), "none behind the lid, was " + shot());
		} finally {
			command("setblock ~ ~ ~4 air");
		}
	}

	private void noShotFromTheTopUnderAHighCeiling() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		check(picks(Shot.Kind.TOP, 300), "a shot from above in the open");
		String ceiling = "fill ~-12 ~14 ~-4 ~12 ~14 ~20 ";
		command(ceiling + "stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 14, 8))).isAir(), "the ceiling is there");
			check(!picks(Shot.Kind.TOP, 300), "none indoors, was " + shot());
		} finally {
			command(ceiling + "air");
		}
	}

	/** It comes her way and looks at her, but only by chance. */
	private void wanderingMobIsNoHunter() {
		join("alice", start.add(0, 0, 14));
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
		film("alice");
		context.waitTicks(20);
		summon("ravager", "Beast", start.add(0, 0, 7.5), 0);
		for (int i = 0; i < 160; i++) {
			double z = 7.5 + i * 0.02;
			world.getServer().runOnServer(s -> {
				for (Entity entity : s.overworld().getAllEntities()) {
					if (entity.getName().getString().equals("Beast")) {
						entity.setPos(start.x, start.y, start.z + z);
					}
				}
			});
			context.waitTick();
			check(kind() != Shot.Kind.HUNTER, "not its view after " + i + " ticks");
		}
	}

	/** Pillars all round leave her eyes in sight, but often not all of her. */
	private void wholeBodyIsInSight() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		for (int i = 0; i < 12; i++) {
			command(pillar(i, "stone"));
		}
		try {
			context.waitTicks(10);
			int[] outside = {0};
			eachShot(150, shot -> {
				if (fromOutside(shot) && shot.kind() != Shot.Kind.REVEAL) {
					outside[0]++;
					check(inSight("alice", 0.2) && inSight("alice", -0.2), "both sides of her in sight in " + shot);
				}
			});
			check(outside[0] > 30, "shots from outside, was " + outside[0]);
		} finally {
			for (int i = 0; i < 12; i++) {
				command(pillar(i, "air"));
			}
		}
	}

	/** Her eyes are over the wall, but nobody would know her by them. */
	private void revealIsLeftIfOnlyHerEyesShow() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		String[] ring = {"~-1 ~ ~7 ~1 ~ ~7", "~-1 ~ ~9 ~1 ~ ~9", "~-1 ~ ~8 ~-1 ~ ~8", "~1 ~ ~8 ~1 ~ ~8"};
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 1, 12))).isAir(), "the pillar is there");
			check(picks(Shot.Kind.REVEAL, 200), "a reveal");
			context.waitTicks(45);
			check(kind() == Shot.Kind.REVEAL && inSight("alice", 0.2), "she has come out");
			for (String side : ring) {
				command("fill " + side + " stone");
				command("fill " + side.replace(" ~ ", " ~1 ") + " stone_slab");
			}
			context.waitTicks(5);
			check(kind() == Shot.Kind.REVEAL && !inSight("alice", 0.2), "only her eyes are over it");
			context.waitTicks(30);
			check(kind() != Shot.Kind.REVEAL, "no shot of a wall, was " + shot());
		} finally {
			for (String side : ring) {
				command("fill " + side + " air");
				command("fill " + side.replace(" ~ ", " ~1 ") + " air");
			}
			command("fill ~ ~ ~12 ~ ~3 ~12 air");
		}
	}

	private static String pillar(int number, String block) {
		double turn = number * Math.PI / 6;
		int x = (int) Math.round(3 * Math.sin(turn));
		int z = 8 + (int) Math.round(3 * Math.cos(turn));
		return number % 2 == 0 ? "setblock ~" + x + " ~ ~" + z + " air" : "fill ~%d ~ ~%d ~%d ~4 ~%d %s".formatted(x, z, x, z, block);
	}

	/** Whether a point this far to the right of the middle of her chest is in sight. */
	private boolean inSight(String name, double right) {
		return context.computeOnClient(mc -> {
			Pos at = CameraRig.get().pose().pos();
			Vec3 from = new Vec3(at.x(), at.y(), at.z());
			Vec3 chest = entity(mc, name).orElseThrow().getEyePosition().add(0, -0.4, 0);
			Vec3 side = chest.subtract(from).multiply(1, 0, 1).normalize().yRot((float) -Math.PI / 2).scale(right);
			return mc.level.clip(new ClipContext(from, chest.add(side), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
		});
	}

	/** Whoever runs is half behind something again and again, but never for long: a cut would be worse. */
	private void chaseGoesOnThoughSheIsHalfHidden() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		double z = 8;
		boolean low = false;
		for (int seed = 0; seed < 400 && !low; seed++) {
			int s = seed;
			context.runOnClient(mc -> {
				AutoDirector.get().toggle();
				AutoDirector.get().setLooseForTest(random(s));
				AutoDirector.get().toggle();
			});
			context.waitTick();
			low = kind() == Shot.Kind.CHASE && shot().height() < 0.5 && shot().distance() > 3.4;
		}
		check(low, "a low chase, was " + shot());
		Shot chase = shot();
		int hidden = 0;
		for (int i = 0; i < 55; i++) {
			run(z += 0.25, false);
			if (i > 10 && i < 45) {
				wallBehind(z - 1.2, "stone", "stone_slab");
				wallBehind(z - 2.2, "air", "air");
				hidden += inSight("alice", 0.2) ? 0 : 1;
			} else if (i == 45) {
				wallBehind(z - 1.2, "air", "air");
				wallBehind(z - 1.45, "air", "air");
				wallBehind(z - 2.45, "air", "air");
			}
		}
		check(shot().equals(chase), "the same chase, was " + shot() + " after " + chase);
		check(hidden > 25, "her body behind a wall for a while, was " + hidden);
	}

	private void wallBehind(double z, String block, String slab) {
		int row = (int) Math.floor(start.z + z);
		int x = (int) Math.floor(start.x);
		command("fill %d %d %d %d %d %d %s".formatted(x - 1, (int) start.y, row, x + 1, (int) start.y, row, block));
		command("fill %d %d %d %d %d %d %s".formatted(x - 1, (int) start.y + 1, row, x + 1, (int) start.y + 1, row, slab));
	}

	/** Lanterns hang from the ceiling of a corridor, where a high camera would hit each of them. */
	private void chaseKeepsOffLanterns() {
		join("alice", start.add(0, 0, 8));
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y + 4, (int) start.z + 110);
		command("fill " + at + " stone hollow");
		for (int z = 4; z < 110; z += 5) {
			command("setblock %d %d %d lantern[hanging=true]".formatted((int) Math.floor(start.x), (int) start.y + 3, (int) start.z + z));
		}
		try {
			film("alice");
			double z = 8;
			int chases = 0;
			for (int i = 0; i < 380; i++) {
				z += 0.25;
				run(z, false);
				if (kind() == Shot.Kind.CHASE) {
					chases++;
					Pos camera = camera().pos();
					// The next one that is not behind it.
					double along = 5 - ((camera.z() - start.z - 4.3) % 5 + 5) % 5;
					double off = Math.hypot(Math.hypot(camera.x() - Math.floor(start.x) - 0.5, camera.y() - start.y - 3.3), along);
					check(off > 0.8, "off the lanterns, was " + off + " in " + shot());
					check(shot().distance() < 7, "near in a corridor, was " + shot());
				}
			}
			check(chases > 30, "a chase, was " + chases);
		} finally {
			command("fill " + at + " air");
			command("fill %d %d %d %d %d %d grass_block".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y - 1, (int) start.z + 110));
		}
	}

	/** It stands in a niche, where a camera beside or behind the wall does not see it. */
	private void openChestIsShown() {
		join("alice", start.add(0, 0, 2));
		film("alice");
		command("setblock ~ ~ ~4 chest[facing=north]");
		command("fill ~-2 ~ ~4 ~-1 ~3 ~4 stone");
		command("fill ~1 ~ ~3 ~1 ~3 ~4 stone");
		try {
			world.getServer().runOnServer(s -> {
				s.getPlayerList().getPlayers().getLast().setXRot(35);
				var chest = BlockPos.containing(start.add(0, 0, 4));
				s.overworld().blockEvent(chest, s.overworld().getBlockState(chest).getBlock(), 1, 1);
			});
			context.waitTicks(10);
			int[] near = {0};
			eachShot(120, shot -> {
				if (Set.of(Shot.Kind.CHASE, Shot.Kind.ORBIT, Shot.Kind.SIDE).contains(shot.kind())) {
					near[0]++;
					Pos at = camera().pos();
					Vec3 chest = Vec3.atCenterOf(BlockPos.containing(start.add(0, 0, 4)));
					var hit = context.computeOnClient(mc -> mc.level.clip(new ClipContext(new Vec3(at.x(), at.y(), at.z()), chest, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)));
					check(hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(BlockPos.containing(chest)), "the chest in sight in " + shot);
				}
			});
			check(near[0] > 15, "shots from near, was " + near[0]);
		} finally {
			command("fill ~-2 ~ ~3 ~1 ~3 ~4 air");
		}
	}

	private void nookIsFilmedThroughHerEyes() {
		String walls = "fill ~-1 ~ ~13 ~1 ~2 ~15 ";
		command(walls + "stone");
		command("fill ~ ~ ~14 ~ ~1 ~14 air");
		try {
			join("alice", start.add(0, 0, 14));
			film("alice");
			for (int i = 0; i < 500; i++) {
				context.waitTick();
				notInHerFace("after " + i + " ticks");
			}
		} finally {
			command(walls + "air");
		}
	}

	/** It goes round a corner, say, with its head to the side. */
	private void hunterThatLooksAwayIsLeft() {
		join("alice", start.add(0, 0, 14));
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
		film("alice");
		context.waitTicks(20);
		summon("ravager", "Beast", start.add(0, 0, 8), 0);
		attack("Beast");
		waitForTheHunter();
		world.getServer().runOnServer(s -> {
			for (Entity entity : s.overworld().getAllEntities()) {
				if (entity.getName().getString().equals("Beast")) {
					entity.setYRot(100);
					entity.setYHeadRot(100);
				}
			}
		});
		context.waitTicks(24);
		check(kind() != Shot.Kind.HUNTER, "a shot that shows her, was " + shot());
	}

	private void lostTargetIsHeldThenTheNextPlayer() {
		join("alice", start.add(0, 0, 8));
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		command("kill @e[type=pig]");
		context.waitTicks(40);
		check(on() && followed().equals("Hamlet"), "held for a while, was " + followed());
		waitUntil(mc -> AutoDirector.get().subject().filter(e -> e.getName().getString().equals("alice")).isPresent(), "alice's film begins");
	}
}
