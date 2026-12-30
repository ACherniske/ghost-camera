package ghostcam.test.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.client.director.Finish;
import ghostcam.client.ui.PlayerInfo;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.director.Framing;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.net.TargetInfoPayload;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.Collections;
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
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import static ghostcam.test.client.ClientTestKit.check;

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
			kit.test("keysHoldAndSkipAShot", this::keysHoldAndSkipAShot, this::reset);
			kit.test("keyKeepsOutOfTheEyes", this::keyKeepsOutOfTheEyes, this::reset);
			kit.test("darkPlacesAreLifted", this::darkPlacesAreLifted, this::reset);
			kit.test("actionIsFollowed", this::actionIsFollowed, this::reset);
			kit.test("actionLeavesSpectatorsOut", this::actionLeavesSpectatorsOut, this::reset);
			kit.test("actionIsLeftAloneIfOff", this::actionIsLeftAloneIfOff, this::reset);
			kit.test("deathMovesOnToTheAction", this::deathMovesOnToTheAction, this::reset);
			kit.test("nextPlayerIsFilmed", this::nextPlayerIsFilmed, this::reset);
			kit.test("hunterShowsItsView", this::hunterShowsItsView, this::reset);
			kit.test("surpriseShowsBoth", this::surpriseShowsBoth, this::reset);
			kit.test("openChestHidesTheMob", this::openChestHidesTheMob, this::reset);
			kit.test("mobThatWasSeenIsNoSurprise", this::mobThatWasSeenIsNoSurprise, this::reset);
			kit.test("surpriseInANookIsTheMobsView", this::surpriseInANookIsTheMobsView, this::reset);
			kit.test("noShotFromInsideAWall", this::noShotFromInsideAWall, this::reset);
			kit.test("nobodyStandsInAShot", this::nobodyStandsInAShot, this::reset);
			kit.test("cameraWithoutItsOwnFovIsAShot", this::cameraWithoutItsOwnFovIsAShot, this::reset);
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
			kit.test("wallAheadLeavesNoShotFromTheSide", this::wallAheadLeavesNoShotFromTheSide, this::reset);
			kit.test("mobByTheLensIsNotDrawn", this::mobByTheLensIsNotDrawn, this::reset);
			kit.test("chaseInATunnelKeepsOffTheWalls", this::chaseInATunnelKeepsOffTheWalls, this::reset);
			kit.test("pursuitShowsBothOnTheRun", this::pursuitShowsBothOnTheRun, this::reset);
			kit.test("pursuitIsSteadyWhenSheLooksBack", this::pursuitIsSteadyWhenSheLooksBack, this::reset);
			kit.test("pursuitEndsWithoutThePursuer", this::pursuitEndsWithoutThePursuer, this::reset);
			kit.test("mobBehindAWallIsNoReasonToCut", this::mobBehindAWallIsNoReasonToCut, this::reset);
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
			kit.test("surpriseIsLeftWithoutTheMob", this::surpriseIsLeftWithoutTheMob, this::reset);
			kit.test("noNameOverWhoIsFilmed", this::noNameOverWhoIsFilmed, this::reset);
			kit.test("chaseComesOutFromUnderARoof", this::chaseComesOutFromUnderARoof, this::reset);
			kit.test("noNameBeforeTheEyes", this::noNameBeforeTheEyes, this::reset);
			kit.test("nameEndsWithItsShot", this::nameEndsWithItsShot, this::reset);
			kit.test("nobodyRunsBackThroughAChase", this::nobodyRunsBackThroughAChase, this::reset);
			kit.test("flyByStepsAside", this::flyByStepsAside, this::reset);
			kit.test("powderSnowHidesAMob", this::powderSnowHidesAMob, this::reset);
			kit.test("chestLidHidesNoHero", this::chestLidHidesNoHero, this::reset);
			kit.test("bookOnALecternHidesNobody", this::bookOnALecternHidesNobody, this::reset);
			kit.test("noShotFromTheTopUnderAHighCeiling", this::noShotFromTheTopUnderAHighCeiling, this::reset);
			kit.test("wanderingMobIsNoHunter", this::wanderingMobIsNoHunter, this::reset);
			kit.test("noRevealThroughAWindow", this::noRevealThroughAWindow, this::reset);
			kit.test("revealIsLeftIfOnlyHerEyesShow", this::revealIsLeftIfOnlyHerEyesShow, this::reset);
			kit.test("chaseGoesOnThoughSheIsHalfHidden", this::chaseGoesOnThoughSheIsHalfHidden, this::reset);
			kit.test("wholeBodyIsInSight", this::wholeBodyIsInSight, this::reset);
			kit.test("chaseKeepsOffLanterns", this::chaseKeepsOffLanterns, this::reset);
			kit.test("openChestIsShown", this::openChestIsShown, this::reset);
			kit.test("nookIsFilmedThroughHerEyes", this::nookIsFilmedThroughHerEyes, this::reset);
			kit.test("hunterThatLooksAwayIsLeft", this::hunterThatLooksAwayIsLeft, this::reset);
			kit.test("chaseGoesRoundACorner", this::chaseGoesRoundACorner, this::reset);
			kit.test("chaseIsNeverInTheFace", this::chaseIsNeverInTheFace, this::reset);
			kit.test("stairsAreSeenOnTheWayUpAndDown", this::stairsAreSeenOnTheWayUpAndDown, this::reset);
			kit.test("whoFallsDownAShaftStaysInThePicture", () -> whoFallsDownAShaftStaysInThePicture(false), this::reset);
			kit.test("floorThatClosesIsNoReasonForHerEyes", () -> whoFallsDownAShaftStaysInThePicture(true), this::reset);
			kit.test("chaseDoesNotLookUpAtAClimberForLong", this::chaseDoesNotLookUpAtAClimberForLong, this::reset);
			kit.test("jumpsDoNotRockTheCamera", this::jumpsDoNotRockTheCamera, this::reset);
			kit.test("bigRoomIsWatchedFromItsCorner", this::bigRoomIsWatchedFromItsCorner, this::reset);
			kit.test("roomIsNotWatchedThroughItsWindow", this::roomIsNotWatchedThroughItsWindow, this::reset);
			kit.test("findIsShown", this::findIsShown, this::reset);
			kit.test("aDeathIsLeftSlowly", this::aDeathIsLeftSlowly, this::motionBack);
			kit.test("noRevealOfSomebodyWhoOnlySlowsDown", this::noRevealOfSomebodyWhoOnlySlowsDown, this::reset);
			kit.test("mobThatStandsAboutIsNotShown", this::mobThatStandsAboutIsNotShown, this::reset);
			kit.test("mobThatSheSeesIsShown", this::mobThatSheSeesIsShown, this::reset);
			kit.test("lostTargetIsHeldThenTheNextPlayer", this::lostTargetIsHeldThenTheNextPlayer, this::reset);
			kit.test("deathInAHuntersShotShowsTheBody", this::deathInAHuntersShotShowsTheBody, this::reset);
			kit.test("deathInANicheShowsTheBody", this::deathInANicheShowsTheBody, this::reset);
			kit.test("deathInACornerKeepsOffTheWalls", this::deathInACornerKeepsOffTheWalls, this::reset);
			kit.test("eyesAreLeftWhenAMobFillsThem", this::eyesAreLeftWhenAMobFillsThem, this::reset);
			kit.test("noLanternBeforeTheLens", this::noLanternBeforeTheLens, this::reset);
			kit.test("cornerCameraKeepsOffLanterns", this::cornerCameraKeepsOffLanterns, this::reset);
			kit.test("hazardAheadIsShownWithHer", this::hazardAheadIsShownWithHer, this::reset);
			kit.test("sculkIsNoHazard", this::sculkIsNoHazard, this::reset);
			kit.test("flyByWaitsAndTurnsAfterHer", this::flyByWaitsAndTurnsAfterHer, this::reset);
			kit.test("doorwayWaitsInTheNextRoom", this::doorwayWaitsInTheNextRoom, this::reset);
			kit.test("lowRunsBesideHerFeet", this::lowRunsBesideHerFeet, this::reset);
			kit.test("lowHasRoomInAHall", this::lowHasRoomInAHall, this::reset);
			kit.test("noLowThroughTheGrass", this::noLowThroughTheGrass, this::reset);
			kit.test("passOverLooksBack", this::passOverLooksBack, this::reset);
			kit.test("faceIsACloseUp", this::faceIsACloseUp, this::reset);
			kit.test("handIsSeenAtTheChest", this::handIsSeenAtTheChest, this::reset);
			kit.test("lightBehindHerMakesASilhouette", this::lightBehindHerMakesASilhouette, this::reset);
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
			AutoDirector.get().setStillComesForTest(false);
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
		// Nobody looks at a wall for a second.
		context.waitTicks(12);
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

	private void keysHoldAndSkipAShot() {
		press(InputConstants.KEY_COMMA);
		check(!on(), "nothing to hold");
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		Shot first = shot();
		press(InputConstants.KEY_COMMA);
		for (int i = 0; i < 300; i++) {
			context.waitTick();
			check(shot() == first, "held, was " + shot() + " after " + first);
		}
		context.takeScreenshot("held-shot");
		press(InputConstants.KEY_PERIOD);
		context.waitTicks(2);
		check(shot().kind() != first.kind(), "another shot, was " + shot() + " after " + first);
		check(!context.computeOnClient(mc -> AutoDirector.get().holds()), "no longer held");
	}

	private void keyKeepsOutOfTheEyes() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		press(InputConstants.KEY_I);
		for (int i = 0; i < 40; i++) {
			check(kind() != Shot.Kind.FIRST_PERSON, "not her eyes, was " + shot());
			press(InputConstants.KEY_PERIOD);
			context.waitTicks(2);
		}
		press(InputConstants.KEY_I);
		check(!context.computeOnClient(mc -> !SettingsFile.get().settings().shot(Shot.Kind.FIRST_PERSON)), "allowed again");
	}

	/** Pixels, as the light of the game is computed on the graphics card. */
	private void darkPlacesAreLifted() {
		int x = (int) Math.floor(start.x);
		int y = (int) Math.floor(start.y);
		int z = (int) Math.floor(start.z);
		command("fill %d %d %d %d %d %d stone hollow".formatted(x - 8, y - 1, z + 2, x + 8, y + 8, z + 18));
		try {
			join("alice", new Vec3(x + 0.5, y, z + 10.5));
			settings(s -> s.withLook(ClientSettings.Look.OFF).withBrightenDark(0));
			film("alice");
			context.waitTicks(100);
			float before = context.computeOnClient(mc -> Finish.get().lift());
			context.takeScreenshot("dark-as-it-is");
			settings(s -> s.withBrightenDark(1));
			context.waitTicks(60);
			float after = context.computeOnClient(mc -> Finish.get().lift());
			context.takeScreenshot("dark-lifted");
			check(before == 0 && after > 0.08, "lifted, was " + before + " then " + after);
		} finally {
			settings(s -> s.withLook(ClientSettings.DEFAULTS.look()).withBrightenDark(ClientSettings.DEFAULTS.brightenDark()));
			command("fill %d %d %d %d %d %d air".formatted(x - 8, y, z + 2, x + 8, y + 8, z + 18));
			command("fill %d %d %d %d %d %d grass_block".formatted(x - 8, y - 1, z + 2, x + 8, y - 1, z + 18));
		}
	}

	private void actionIsFollowed() {
		join("alice", start.add(0, 0, 8));
		join("bob", start.add(30, 0, 8));
		film("alice");
		try {
			press(InputConstants.KEY_Y);
			context.waitTicks(200);
			check(subject().equals("alice"), "nothing happens, was " + subject());
			summon("ravager", "Beast", start.add(30, 0, 14), 180);
			anger("Beast");
			context.waitTicks(20);
			check(subject().equals("bob"), "bob is hunted, was " + subject());
			context.takeScreenshot("follows-the-action");
			// Back to alice by hand: there she stays, and with a held shot for good.
			press(InputConstants.KEY_LBRACKET);
			press(InputConstants.KEY_COMMA);
			for (int i = 0; i < 500; i++) {
				context.waitTick();
				check(subject().equals("alice"), "held, was " + subject() + " after " + i);
			}
			press(InputConstants.KEY_COMMA);
			context.waitTicks(20);
			check(subject().equals("bob"), "goes on to bob, was " + subject());
		} finally {
			settings(s -> s.with(Toggle.FOLLOW_ACTION, false));
		}
	}

	private void actionLeavesSpectatorsOut() {
		join("aaron", start.add(4, 0, 8));
		join("alice", start.add(0, 0, 8));
		join("bob", start.add(12, 0, 8));
		// Only spectators see spectators.
		String before = context.computeOnClient(mc -> mc.gameMode.getPlayerMode().getName());
		command("gamemode spectator @a[name=!alice,name=!bob]");
		try {
			waitUntil(mc -> mc.player.isSpectator() && entity(mc, "aaron").filter(Entity::isSpectator).isPresent(), "a spectator in sight");
			press(InputConstants.KEY_G);
			check(subject().equals("alice"), "the first who plays, was " + subject());
			command("kill alice");
			waitUntil(mc -> AutoDirector.get().subject().filter(e -> !e.getName().getString().equals("alice")).isPresent(), "somebody else's film begins");
			check(subject().equals("bob"), "the next who plays, was " + subject());
		} finally {
			command("gamemode " + before + " @a[name=!alice,name=!bob,name=!aaron]");
			waitUntil(mc -> !mc.player.isSpectator(), "no spectator any more");
		}
	}

	private void actionIsLeftAloneIfOff() {
		join("alice", start.add(0, 0, 8));
		join("bob", start.add(30, 0, 8));
		film("alice");
		summon("ravager", "Beast", start.add(30, 0, 14), 180);
		anger("Beast");
		for (int i = 0; i < 300; i++) {
			context.waitTick();
			check(subject().equals("alice"), "stays with alice, was " + subject());
		}
	}

	private void deathMovesOnToTheAction() {
		join("alice", start.add(0, 0, 8));
		join("bob", start.add(12, 0, 8));
		join("carol", start.add(30, 0, 8));
		settings(s -> s.with(Toggle.FOLLOW_ACTION, true));
		try {
			film("alice");
			summon("ravager", "Beast", start.add(30, 0, 14), 180);
			anger("Beast");
			command("kill alice");
			waitUntil(mc -> AutoDirector.get().subject().filter(e -> !e.getName().getString().equals("alice")).isPresent(), "somebody else's film begins");
			check(subject().equals("carol"), "carol is hunted, was " + subject());
		} finally {
			settings(s -> s.with(Toggle.FOLLOW_ACTION, false));
		}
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
		attack("Beast");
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

	/** It stands still, but is shown as if it came. */
	private void attack(String name) {
		context.runOnClient(mc -> AutoDirector.get().setStillComesForTest(true));
		anger(name);
	}

	private void anger(String name) {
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
		settings(s -> s.withLook(ClientSettings.Look.NATURAL).with(Toggle.CINEMA_BARS, false));
		reset();
	}

	private boolean applied(String look) {
		//? if >=26.3 {
		return context.computeOnClient(mc -> mc.gameRenderer.getAppliedPostEffects().contains(Identifier.fromNamespaceAndPath("ghostcam", look)));
		//?} else
		//return context.computeOnClient(mc -> Identifier.fromNamespaceAndPath("ghostcam", look).equals(FrameProbe.look));
	}

	private void looksChangeThePicture() {
		join("alice", start.add(0, 0, 8));
		context.waitTicks(3);
		check(!applied("natural"), "nothing without the director");
		film("alice");
		context.waitTicks(3);
		check(applied("natural"), "the natural look");
		for (var look : List.of(ClientSettings.Look.WARM, ClientSettings.Look.COLD, ClientSettings.Look.NOIR)) {
			settings(s -> s.withLook(look).with(Toggle.CINEMA_BARS, true));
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
		film("alice");
		check(picks(Shot.Kind.HIGH, 100), "a shot from above");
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

	/** In a shaft there is no room to draw back. */
	private void aDeathIsHeld() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		String box = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 1, (int) start.y, (int) start.z + 7, (int) Math.floor(start.x) + 1, (int) start.y + 3, (int) start.z + 9);
		command("fill " + box + " stone hollow");
		try {
			context.waitTicks(5);
			film("alice");
			context.waitTicks(10);
			command("kill alice");
			waitUntil(mc -> CameraRig.get().targetLost(), "she is dead");
			CameraPose before = camera();
			context.waitTicks(60);
			check(distance(camera().pos(), before.pos()) < 1.5, "the camera stays, was " + camera() + " after " + before);
		} finally {
			command("fill " + box + " air");
		}
	}

	private static double distance(Pos a, Pos b) {
		return new Vec3(a.x(), a.y(), a.z()).distanceTo(new Vec3(b.x(), b.y(), b.z()));
	}

	private void aDeathIsLeftSlowly() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(10);
		waitUntil(mc -> AutoDirector.get().shot().filter(s -> s.kind() == Shot.Kind.CHASE || s.kind() == Shot.Kind.ORBIT || s.kind() == Shot.Kind.HERO).isPresent(), "a shot of her");
		context.waitTicks(3);
		Pos body = new Pos(start.x, start.y + 0.5, start.z + 8);
		command("kill alice");
		waitUntil(mc -> CameraRig.get().targetLost(), "she is dead");
		double before = distance(camera().pos(), body);
		Pos last = camera().pos();
		double most = 0;
		for (int i = 0; i < 90; i++) {
			context.waitTick();
			most = Math.max(most, distance(camera().pos(), last));
			last = camera().pos();
		}
		check(distance(last, body) > before + 1.2 && last.y() > body.y() + 2, "back and up, was " + camera() + ", " + before + " before");
		check(most < 0.3, "slowly, was " + most + " in a tick");
		Vec3 to = new Vec3(body.x() - last.x(), body.y() - last.y(), body.z() - last.z()).normalize();
		check(Vec3.directionFromRotation(camera().pitch(), camera().yaw()).dot(to) > 0.99, "looks at the place, was " + camera());
	}

	/** Moves alice to this place, seen from the start, in small steps, and looks at each. */
	private void walk(Vec3 from, Vec3 to, double step, Runnable each) {
		int steps = (int) Math.ceil(from.distanceTo(to) / step);
		float yaw = (float) Math.toDegrees(Math.atan2(from.x - to.x, to.z - from.z));
		for (int i = 1; i <= steps; i++) {
			Vec3 at = start.add(from.lerp(to, (double) i / steps));
			world.getServer().runOnServer(s -> {
				ServerPlayer alice = s.getPlayerList().getPlayers().getLast();
				alice.snapTo(at.x, at.y, at.z, yaw, 0);
				alice.setYHeadRot(yaw);
				alice.setOnGround(true);
			});
			context.waitTick();
			each.run();
		}
	}

	/** She climbs out from under a low roof, and the camera is still below it. */
	private void chaseDoesNotLookUpAtAClimberForLong() {
		motion(0);
		String all = box(-3, 0, 0, 3, 3, 24);
		command("fill " + all + "stone");
		command("fill " + box(-1, 0, 0, 1, 1, 20) + "air");
		command("fill " + box(0, 0, 19, 0, 3, 20) + "air");
		try {
			join("alice", start.add(0, 0, 4));
			film("alice");
			int[] looks = {0, 0};
			Runnable each = () -> {
				CameraPose at = camera();
				Vec3 her = context.computeOnClient(mc -> entity(mc, "alice").orElseThrow().getEyePosition());
				boolean up = shot().follows() && at.pitch() < -24 && her.distanceTo(new Vec3(at.pos().x(), at.pos().y(), at.pos().z())) < 2.4;
				looks[0] = up ? looks[0] + 1 : 0;
				looks[1] = Math.max(looks[1], looks[0]);
			};
			walk(new Vec3(0, 0, 4), new Vec3(0, 0, 19.6), 0.2, each);
			walk(new Vec3(0, 0, 19.6), new Vec3(0, 4, 20), 0.1, each);
			walk(new Vec3(0, 4, 20), new Vec3(0, 4, 30), 0.2, each);
			context.takeScreenshot("director-climber");
			check(looks[1] < 12, "it looks up at her for " + looks[1]);
		} finally {
			command("fill " + all + "air");
		}
	}

	/** She climbs steeply out from under a wide roof. As soon as there is room behind her above it, that is where the camera is. */
	private void chaseComesOutFromUnderARoof() {
		motion(0);
		String all = box(-5, 0, -4, 5, 4, 24);
		command("fill " + box(-5, 0, -4, 5, 3, 15) + "stone");
		command("fill " + box(-1, 0, -4, 1, 2, 15) + "air");
		command("fill " + box(-5, 0, 18, 5, 3, 24) + "stone");
		try {
			join("alice", start.add(0, 0, 0));
			film("alice");
			walk(new Vec3(0, 0, 0), new Vec3(0, 0, 12), 0.2, () -> { });
			check(picksOn(Shot.Kind.CHASE, 60), "a chase");
			int[] looks = {0, 0};
			Runnable each = () -> {
				CameraPose at = camera();
				looks[0] = shot().follows() && at.pitch() < -22 && nearHer() < 4.5 ? looks[0] + 1 : 0;
				looks[1] = Math.max(looks[1], looks[0]);
			};
			walk(new Vec3(0, 0, 12), new Vec3(0, 0, 15.8), 0.13, each);
			walk(new Vec3(0, 0, 15.8), new Vec3(0, 4, 17.6), 0.14, each);
			walk(new Vec3(0, 4, 17.6), new Vec3(0, 4, 19), 0.05, each);
			check(looks[1] < 12, "it looks up at her for " + looks[1]);
		} finally {
			command("fill " + all + "air");
		}
	}

	private void jumpsDoNotRockTheCamera() {
		motion(0);
		join("alice", start.add(0, 0, 6));
		film("alice");
		walk(new Vec3(0, 0, 6), new Vec3(0, 0, 12), 0.25, () -> { });
		check(picksOn(Shot.Kind.CHASE, 60), "a chase");
		double[] arc = {0.42, 0.75, 1, 1.17, 1.25, 1.18, 1.02, 0.79, 0.49, 0.12, 0, 0};
		float[] most = {0};
		float[] before = {Float.NaN};
		for (int i = 0; i < 72; i++) {
			double up = arc[i % arc.length];
			double z = 12 + i * 0.25;
			world.getServer().runOnServer(s -> {
				ServerPlayer alice = s.getPlayerList().getPlayers().getLast();
				alice.snapTo(start.x, start.y + up, start.z + z, 0, 0);
				alice.setOnGround(up == 0);
			});
			context.waitTick();
			float pitch = camera().pitch();
			if (i > 12 && kind() == Shot.Kind.CHASE && !Float.isNaN(before[0])) {
				most[0] = Math.max(most[0], Math.abs(pitch - before[0]));
			}
			before[0] = kind() == Shot.Kind.CHASE ? pitch : Float.NaN;
		}
		check(most[0] < 2, "hardly tips from tick to tick, was " + most[0]);
	}

	/** Along a corridor and then down a hole in its floor, which may close again. */
	private void whoFallsDownAShaftStaysInThePicture(boolean closes) {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		String all = "%d %d %d %d %d %d".formatted(x - 2, y, z + 4, x + 2, y + 28, z + 24);
		command("fill " + all + " stone");
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y + 24, z + 5, x + 1, y + 26, z + 23));
		command("fill %d %d %d %d %d %d air".formatted(x, y, z + 20, x, y + 23, z + 20));
		try {
			join("alice", start.add(0, 24, 7));
			film("alice");
			walk(new Vec3(0, 24, 7), new Vec3(0, 24, 14), 0.2, () -> { });
			check(picksOn(Shot.Kind.CHASE, 60), "a chase");
			walk(new Vec3(0, 24, 14), new Vec3(0, 24, 20), 0.25, () -> { });
			double[] most = {0};
			double fall = 0;
			for (double up = 24; up > 0;) {
				fall += 0.08;
				double from = up;
				up = Math.max(0, up - fall);
				double at = up;
				world.getServer().runOnServer(s -> {
					ServerPlayer alice = s.getPlayerList().getPlayers().getLast();
					alice.snapTo(start.x, start.y + at, start.z + 20, 0, 0);
					alice.setOnGround(at == 0);
				});
				if (closes && from > 21 && up <= 21) {
					command("setblock %d %d %d stone".formatted(x, y + 23, z + 20));
				}
				context.waitTick();
				check(kind() == Shot.Kind.CHASE, "still the chase at " + from + ", was " + shot());
				// It may lose her for a moment behind the floor.
				most[0] = closes && up > 12 ? 0 : Math.max(most[0], offCentre("alice"));
			}
			check(most[0] < 35, "in the picture all the way down, was " + most[0]);
		} finally {
			command("fill " + all + " air");
		}
	}

	/** Three wide and three high, along z and then along x. */
	private void chaseGoesRoundACorner() {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		String all = "%d %d %d %d %d %d".formatted(x - 2, y, z + 6, x + 30, y + 3, z + 30);
		command("fill " + all + " stone");
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y, z + 6, x + 1, y + 2, z + 25));
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y, z + 23, x + 28, y + 2, z + 25));
		try {
			join("alice", start.add(0, 0, 8));
			film("alice");
			Vec3 corner = new Vec3(0, 0, 24);
			int[] eyes = {0};
			int[] ticks = {0};
			double[] most = {0};
			Pos[] last = {null};
			Shot.Kind[] kind = {null};
			Runnable look = () -> {
				ticks[0]++;
				eyes[0] += kind() == Shot.Kind.FIRST_PERSON ? 1 : 0;
				Pos at = camera().pos();
				if (kind[0] == kind() && kind[0] == Shot.Kind.CHASE) {
					most[0] = Math.max(most[0], distance(at, last[0]));
				}
				kind[0] = kind();
				last[0] = at;
			};
			walk(new Vec3(0, 0, 8), corner, 0.25, look);
			walk(corner, new Vec3(26, 0, 24), 0.25, look);
			check(eyes[0] < ticks[0] * 0.35, "in the eyes for " + eyes[0] + " of " + ticks[0]);
			check(most[0] < 0.9, "no jumps in a chase, was " + most[0]);
		} finally {
			command("fill " + all + " air");
		}
	}

	/** Down a passage and back again. */
	private void chaseIsNeverInTheFace() {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		String all = "%d %d %d %d %d %d".formatted(x - 2, y, z + 6, x + 2, y + 3, z + 30);
		command("fill " + all + " stone");
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y, z + 6, x + 1, y + 2, z + 29));
		try {
			join("alice", start.add(0, 0, 8));
			film("alice");
			int[] near = {0};
			Runnable look = () -> near[0] += kind() != Shot.Kind.FIRST_PERSON && distance(camera().pos(), context.computeOnClient(mc -> {
				Vec3 eyes = entity(mc, "alice").orElseThrow().getEyePosition();
				return new Pos(eyes.x, eyes.y, eyes.z);
			})) < 0.9 ? 1 : 0;
			for (int i = 0; i < 3; i++) {
				walk(new Vec3(0, 0, 8), new Vec3(0, 0, 26), 0.25, look);
				walk(new Vec3(0, 0, 26), new Vec3(0, 0, 8), 0.25, look);
			}
			check(near[0] <= 6, "off her face, but for " + near[0] + " ticks");
		} finally {
			command("fill " + all + " air");
		}
	}

	private void stairsAreSeenOnTheWayUpAndDown() {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		for (int i = 0; i < 16; i++) {
			command("fill %d %d %d %d %d %d stone".formatted(x - 2, y, z + 14 + i, x + 2, y + i, z + 14 + i));
			if (i < 15) {
				command("fill %d %d %d %d %d %d stone".formatted(x - 2, y, z + 67 - i, x + 2, y + i, z + 67 - i));
			}
		}
		command("fill %d %d %d %d %d %d stone".formatted(x - 2, y + 14, z + 29, x + 2, y + 14, z + 53));
		try {
			join("alice", start.add(0, 0, 6));
			film("alice");
			walk(new Vec3(0, 0, 6), new Vec3(0, 0, 13.4), 0.2, () -> { });
			boolean[] seen = {false, false};
			float[] lowest = {0};
			walk(new Vec3(0, 0, 13.4), new Vec3(0, 15, 28.4), 0.25, () -> {
				seen[0] |= kind() == Shot.Kind.STAIRS;
				lowest[0] = Math.min(lowest[0], kind() == Shot.Kind.STAIRS ? camera().pitch() : 0);
			});
			// Over the top, and down on the other side.
			for (int i = 0; i < 4 && !seen[1]; i++) {
				// Not if another shot has just begun.
				walk(new Vec3(0, 15, 28.4), new Vec3(0, 15, 54), 0.2, () -> { });
				walk(new Vec3(0, 15, 54), new Vec3(0, 0, 69), 0.2, () -> seen[1] |= kind() == Shot.Kind.STAIRS && camera().pitch() > 20);
			}
			check(seen[0], "a shot of the stairs on the way up, was " + shot() + " " + camera());
			check(lowest[0] > -22, "but it hardly looks up, was " + lowest[0]);
			check(seen[1], "looks down on her on the way down, was " + shot() + " " + camera());
		} finally {
			command("fill %d %d %d %d %d %d air".formatted(x - 2, y, z + 14, x + 2, y + 16, z + 68));
		}
	}

	private void bigRoomIsWatchedFromItsCorner() {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		String all = "%d %d %d %d %d %d".formatted(x - 12, y, z + 4, x + 12, y + 8, z + 40);
		command("fill " + all + " stone hollow");
		command("fill %d %d %d %d %d %d stone".formatted(x - 11, y, z + 5, x + 11, y + 7, z + 15));
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y, z + 5, x + 1, y + 2, z + 15));
		try {
			join("alice", start.add(0, 0, 7));
			film("alice");
			walk(new Vec3(0, 0, 7), new Vec3(0, 0, 14), 0.1, () -> { });
			boolean[] seen = {false};
			walk(new Vec3(0, 0, 14), new Vec3(0, 0, 32), 0.15, () -> {
				if (kind() == Shot.Kind.CAMERA && !seen[0]) {
					seen[0] = true;
					check(visible("alice") && offCentre("alice") < 6, "sees her, from " + camera());
					check(camera().pos().y() > start.y + 2.2, "from above, was " + camera());
				}
			});
			check(seen[0], "a camera in the room, was " + shot());
		} finally {
			command("fill " + all + " air");
			command("fill %d %d %d %d %d %d grass_block".formatted(x - 12, y - 1, z + 4, x + 12, y - 1, z + 40));
		}
	}

	private void roomIsNotWatchedThroughItsWindow() {
		motion(0);
		int x = (int) Math.floor(start.x);
		int y = (int) start.y;
		int z = (int) start.z;
		String all = "%d %d %d %d %d %d".formatted(x - 12, y, z + 4, x + 12, y + 8, z + 40);
		command("fill " + all + " stone hollow");
		command("fill %d %d %d %d %d %d stone".formatted(x - 11, y, z + 5, x + 11, y + 7, z + 15));
		command("fill %d %d %d %d %d %d air".formatted(x - 1, y, z + 5, x + 1, y + 2, z + 15));
		command("fill %d %d %d %d %d %d stone".formatted(x - 11, y, z + 25, x + 11, y + 7, z + 25));
		command("fill %d %d %d %d %d %d glass".formatted(x - 10, y + 3, z + 25, x + 10, y + 7, z + 25));
		try {
			join("alice", start.add(0, 0, 7));
			film("alice");
			walk(new Vec3(0, 0, 7), new Vec3(0, 0, 14), 0.1, () -> { });
			boolean[] seen = {false};
			walk(new Vec3(0, 0, 14), new Vec3(0, 0, 23), 0.08, () -> {
				if (kind() == Shot.Kind.CAMERA) {
					seen[0] = true;
					check(camera().pos().z() < z + 25, "on her side of the glass, was " + camera());
				}
			});
			check(seen[0], "a camera in the room, was " + shot());
		} finally {
			command("fill " + all + " air");
			command("fill %d %d %d %d %d %d grass_block".formatted(x - 12, y - 1, z + 4, x + 12, y - 1, z + 40));
		}
	}

	private void findIsShown() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(80);
		command("summon item ~1 ~ ~8 {Item:{id:\"diamond\",count:1}}");
		context.waitTicks(3);
		// Nothing ticks her, so she picks nothing up by herself.
		world.getServer().runOnServer(s -> {
			for (Entity entity : s.overworld().getAllEntities()) {
				if (entity instanceof ItemEntity) {
					s.getPlayerList().getPlayers().getLast().take(entity, 1);
				}
			}
		});
		boolean near = false;
		for (int i = 0; i < 80 && !near; i++) {
			context.waitTick();
			Shot shot = shot();
			near = shot.kind() == Shot.Kind.FACE || shot.seconds() == 4 && Math.abs(shot.yawOffset()) >= 110 && shot.distance() <= 3.5;
		}
		check(near, "her face, was " + shot());
	}

	private void mobThatStandsAboutIsNotShown() {
		join("alice", start.add(0, 0, 16));
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(180));
		film("alice");
		context.waitTicks(30);
		summon("ravager", "Beast", start.add(0, 0, 4), 0);
		anger("Beast");
		for (int i = 0; i < 200; i++) {
			context.waitTick();
			check(kind() != Shot.Kind.HUNTER && kind() != Shot.Kind.MONSTER && kind() != Shot.Kind.PURSUIT, "no picture of an idle beast, was " + shot());
		}
	}

	private void mobThatSheSeesIsShown() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(60);
		// Behind her, and nothing to do with her.
		summon("zombie", "Bob", start.add(0, 0, -4), 90);
		context.waitTicks(20);
		boolean[] seen = {false};
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setYHeadRot(180));
		for (int i = 0; i < 60 && !seen[0]; i++) {
			context.waitTick();
			seen[0] = kind() == Shot.Kind.SURPRISE;
		}
		check(seen[0] || kind() == Shot.Kind.FIRST_PERSON, "what she sees, was " + shot());
		context.waitTicks(3);
		check(kind() == Shot.Kind.FIRST_PERSON || offCentre("Bob") < 45, "with him in the picture, off by " + offCentre("Bob"));
		context.takeScreenshot("director-spotted");
	}

	/** She runs along, stops for half a second and runs on. */
	private void noRevealOfSomebodyWhoOnlySlowsDown() {
		join("alice", start.add(0, 0, 8));
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		command("fill ~ ~ ~4 ~ ~3 ~4 stone");
		try {
			film("alice");
			for (int i = 0; i < 12; i++) {
				double from = i % 2 == 0 ? -2 : 2;
				walk(new Vec3(from, 0, 8), new Vec3(-from, 0, 8), 0.2, () -> check(kind() != Shot.Kind.REVEAL, "a reveal of a runner"));
				for (int t = 0; t < 12; t++) {
					context.waitTick();
					check(kind() != Shot.Kind.REVEAL, "a reveal of somebody who only slowed down");
				}
			}
		} finally {
			command("fill ~ ~ ~12 ~ ~3 ~12 air");
			command("fill ~ ~ ~4 ~ ~3 ~4 air");
		}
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

	private void wallAheadLeavesNoShotFromTheSide() {
		join("alice", start.add(0, 0, 8));
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 12, (int) start.y, (int) start.z + 17, (int) Math.floor(start.x) + 12, (int) start.y + 5, (int) start.z + 17);
		command("fill " + at + " stone");
		try {
			var kinds = firstShots();
			check(!kinds.contains(Shot.Kind.HIGH) && !kinds.contains(Shot.Kind.SIDE), "nobody knows where she turns, was " + kinds);
			check(kinds.contains(Shot.Kind.CHASE), "a chase goes where she goes, was " + kinds);
		} finally {
			command("fill " + at + " air");
		}
	}

	private void mobByTheLensIsNotDrawn() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		film("Hamlet");
		context.waitTicks(3);
		check(kind() != Shot.Kind.FIRST_PERSON, "a camera in the open, was " + shot());
		Pos lens = camera().pos();
		summon("zombie", "Aside", start.add(3, 0, 12), 0);
		summon("zombie", "Lens", new Vec3(lens.x(), lens.y() - 1, lens.z()), 0);
		check(drawn("Aside"), "who stands aside is drawn");
		check(!drawn("Lens"), "nobody is drawn whom the camera is in");
	}

	private boolean drawn(String name) {
		context.waitTicks(2);
		return context.computeOnClient(mc -> {
			Entity entity = entity(mc, name).orElseThrow();
			return FrameProbe.entities.stream().anyMatch(d -> d.type() == entity.getType() && d.at().distanceTo(entity.position()) < 0.5);
		});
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
			for (int i = 0; i < 4; i++) {
				// A new picker cuts at once.
				int another = 100 * i;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(s + another)));
				run(11.2 + i * 0.56, false);
				run(11.48 + i * 0.56, false);
				kinds.add(kind());
			}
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
					// It turns back to the middle at 1.07. Pressed to the wall it would be at 1.2.
					check(off < 1.15, "the middle of the tunnel, off by " + off + " in " + shot());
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
		int seed = 4;
		for (double z = 8; z < 60; z += 0.25) {
			run(z, true);
			if (z % 8 == 0) {
				// At her speed by now.
				int next = seed++;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(new Random(next)));
			}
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
		for (int i = 0; i < 40; i++) {
			z += 0.25;
			run(z, false);
		}
		check(kind() != Shot.Kind.PURSUIT, "nobody is after her any more");
	}

	/** A beast runs along with her in a closed passage beside her: whatever is cut to, nobody would see why. */
	private void mobBehindAWallIsNoReasonToCut() {
		motion(0);
		String passage = box(3, 0, -4, 7, 4, 80);
		command("fill " + passage + "stone hollow");
		try {
			join("alice", start.add(0, 0, 8));
			summon("ravager", "Beast", start.add(5, 0, 2), 0);
			attack("Beast");
			film("alice");
			var shown = java.util.EnumSet.noneOf(Shot.Kind.class);
			double z = 8;
			for (int i = 0; i < 260; i++) {
				z += 0.25;
				double at = z;
				world.getServer().runOnServer(s -> {
					for (Entity entity : s.overworld().getAllEntities()) {
						if (entity.getName().getString().equals("alice")) {
							entity.setPos(start.x, start.y, start.z + at);
						} else if (entity.getName().getString().equals("Beast")) {
							entity.setPos(start.x + 5, start.y, start.z + at - 6);
						}
					}
				});
				if (i % 20 == 0) {
					int seed = i;
					context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(seed)));
				}
				context.waitTick();
				if (i > 20) {
					shown.add(kind());
				}
			}
			check(java.util.EnumSet.of(Shot.Kind.CHASE, Shot.Kind.STAIRS).containsAll(shown), "only from behind, were " + shown);
		} finally {
			command("fill " + passage + "air");
		}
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
			case CHASE, SIDE, ORBIT, PURSUIT, HERO, HIGH, TOP, CRANE, STAIRS, FACE, LOW, PASS_OVER -> true;
			case CAMERA, FIRST_PERSON, HUNTER, SURPRISE, REVEAL, MONSTER, TOGETHER, HAND, FLY_BY, DOORWAY, SILHOUETTE -> false;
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

	/** It has the player's own. */
	private void cameraWithoutItsOwnFovIsAShot() {
		summon("pig", "Hamlet", start.add(0, 0, 10), 0);
		context.runOnClient(mc -> CameraFile.get().cameras().add("plain", mc.level.dimension().identifier().toString(),
				new CameraPose(new Pos(start.x + 6, start.y + 4, start.z + 10), 0, 0), null, CameraKind.FIXED));
		film("Hamlet");
		check(picks(Shot.Kind.CAMERA, 100), "the saved camera is used");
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
			// A new shot is given 1.6 seconds, and calm ones last 8 seconds or more.
			context.waitTicks(40);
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
		double[] first = heightAndSeconds();
		double before = first[0];
		double shown = first[1];
		check(before < start.y + 1.6, "low at first, was " + camera());
		context.takeScreenshot("director-crane-low");
		for (int i = 0; i < 110; i++) {
			context.waitTick();
			double[] next = heightAndSeconds();
			double now = next[0];
			// A slow computer may show more of the shot in one tick.
			double seconds = next[1] - shown;
			check(now >= before - 0.01 && now < before + 4 * seconds + 0.01, "rises gently, from " + before + " to " + now + " in " + seconds + " s");
			check(offCentre("alice") < 3, "alice in the middle, off by " + offCentre("alice"));
			before = now;
			shown = next[1];
		}
		check(Math.abs(before - (start.y + 1.62 + 7.5)) < 0.2 && Math.abs(cameraDistance("alice") - Math.hypot(12, 7.5)) < 0.2, "at its end, was " + camera());
		context.takeScreenshot("director-crane-high");
	}

	/** How high the camera is, and how many seconds of its shot it has shown by then. */
	private double[] heightAndSeconds() {
		return context.computeOnClient(mc -> new double[] {CameraRig.get().pose().pos().y(), CameraRig.get().shown()});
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

	/** As the other, but the director goes on filming, and so knows how long the target has stood. */
	private boolean picksOn(Shot.Kind kind, int times) {
		for (int seed = 0; seed < times; seed++) {
			int s = seed;
			context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(s)));
			context.waitTick();
			if (kind() == kind) {
				return true;
			}
		}
		return false;
	}

	private void revealComesOutFromBehindAPillar() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		// It comes only when she has stood for a while.
		context.waitTicks(45);
		check(!picksOn(Shot.Kind.REVEAL, 40), "nothing to come out from behind of in the open");
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 1, 12))).isAir(), "the pillar is there");
			boolean picked = picksOn(Shot.Kind.REVEAL, 200);
			check(picked, "a reveal");
			context.waitTicks(1);
			check(!visible("alice"), "hidden at first, from " + camera());
			check(context.computeOnClient(mc -> Finish.get().hidesNameOf(entity(mc, "alice").orElseThrow())), "and no name through the wall");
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

	private void noRevealThroughAWindow() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(45);
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		command("fill ~-14 ~ ~10 ~14 ~8 ~10 glass");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 1, 10))).isAir(), "the window is there");
			check(!picksOn(Shot.Kind.REVEAL, 200), "a reveal through the glass, from " + camera());
		} finally {
			command("fill ~ ~ ~12 ~ ~3 ~12 air");
			command("fill ~-14 ~ ~10 ~14 ~8 ~10 air");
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
			context.waitTicks(40);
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

	/** A wall comes between the camera and the mob, and alice stands before it alone. */
	private void surpriseIsLeftWithoutTheMob() {
		filmAlice(start.add(0, 0, 14));
		summon("ravager", "Beast", start.add(0, 0, 5), 0);
		attack("Beast");
		waitForKind(Shot.Kind.SURPRISE);
		context.waitTicks(5);
		check(visible("Beast"), "the beast is there at first");
		command("fill " + box(-8, 0, 9, 8, 6, 9) + "stone");
		try {
			int ticks = 0;
			while (kind() == Shot.Kind.SURPRISE && ticks < 100) {
				context.waitTick();
				ticks++;
			}
			check(ticks < 40, "it goes on without the beast for " + ticks);
		} finally {
			command("fill " + box(-8, 0, 9, 8, 6, 9) + "air");
		}
	}

	/** It would hang on the wall that she has gone behind, however far away she is. */
	private void noNameOverWhoIsFilmed() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(3);
		summon("zombie", "Bob", start.add(4, 0, 12), 90);
		check(hidesName("alice"), "her name is hidden from far away");
		check(!hidesName("Bob"), "but not that of somebody else");
		press(InputConstants.KEY_G);
		context.waitTicks(3);
		check(!hidesName("alice"), "and hers only by the director");
	}

	/** Who is filmed is said once, and not over the next shots too. */
	private void nameEndsWithItsShot() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(3);
		check(caption().equals("alice"), "says whom it films, was " + caption());
		press(InputConstants.KEY_PERIOD);
		context.waitTicks(1);
		check(caption().isEmpty(), "no name over the next shot, was " + caption());
	}

	/** Neither where the film begins in her eyes, nor where it cuts from a shot of her into them. */
	private void noNameBeforeTheEyes() {
		String all = box(-3, 0, 5, 3, 5, 11);
		String cell = box(0, 0, 8, 0, 1, 8);
		join("alice", start.add(0, 0, 8));
		try {
			for (boolean fromOutside : new boolean[] {true, false}) {
				if (fromOutside) {
					film("alice");
					check(kind() != Shot.Kind.FIRST_PERSON && caption().equals("alice"), "says whom it films, was " + caption() + " in " + shot());
				}
				command("fill " + all + "stone");
				command("fill " + cell + "air");
				if (!fromOutside) {
					context.waitTicks(5);
					film("alice");
				}
				for (int i = 0; i < 30; i++) {
					check(kind() != Shot.Kind.FIRST_PERSON || caption().isEmpty(), "no name before her eyes, was " + caption() + " from outside " + fromOutside);
					context.waitTick();
				}
				check(kind() == Shot.Kind.FIRST_PERSON, "her eyes, was " + shot());
				press(InputConstants.KEY_G);
				command("fill " + all + "air");
				context.waitTicks(5);
			}
		} finally {
			command("fill " + all + "air");
		}
	}

	private String caption() {
		return context.computeOnClient(mc -> PlayerInfo.get().caption().map(Component::getString).orElse(""));
	}

	private boolean hidesName(String name) {
		return context.computeOnClient(mc -> Finish.get().hidesNameOf(entity(mc, name).orElseThrow()));
	}

	private double nearHer() {
		Pos at = camera().pos();
		return context.computeOnClient(mc -> entity(mc, "alice").orElseThrow().getEyePosition().distanceTo(new Vec3(at.x(), at.y(), at.z())));
	}

	/** She turns round in a corridor and runs back to where the camera is. */
	private void nobodyRunsBackThroughAChase() {
		motion(0);
		String all = box(-4, 0, -8, 4, 4, 28);
		command("fill " + all + "stone");
		command("fill " + box(-1, 0, -7, 1, 2, 27) + "air");
		try {
			join("alice", start.add(0, 0, 0));
			film("alice");
			walk(new Vec3(0, 0, 0), new Vec3(0, 0, 16), 0.25, () -> { });
			check(picksOn(Shot.Kind.CHASE, 60), "a chase");
			walk(new Vec3(0, 0, 16), new Vec3(0, 0, 20), 0.25, () -> { });
			double[] least = {9};
			walk(new Vec3(0, 0, 20), new Vec3(0, 0, 4), 0.28, () -> {
				least[0] = kind() == Shot.Kind.FIRST_PERSON ? least[0] : Math.min(least[0], nearHer());
			});
			check(least[0] > 0.8, "she comes as near as " + least[0]);
		} finally {
			command("fill " + all + "air");
		}
	}

	/** She turns off her way right towards the camera beside it, and jumps over it. */
	private void flyByStepsAside() {
		motion(0);
		join("alice", start.add(0, 0, 4));
		film("alice");
		Vec3[] at = {new Vec3(0, 0, 4), null};
		double[] seen = {9, 0};
		int[] ticks = {0};
		for (int i = 0; i < 170 && ticks[0] < 45; i++) {
			Vec3 from = at[0];
			Vec3 way = new Vec3(0, 0, 0.28);
			if (kind() == Shot.Kind.FLY_BY) {
				ticks[0]++;
				Pos camera = camera().pos();
				Vec3 to = new Vec3(camera.x() - start.x, 0, camera.z() - start.z);
				if (at[1] == null && to.z - from.z < 3.5) {
					at[1] = to.subtract(from).multiply(1, 0, 1).normalize().scale(0.28);
				}
				if (at[1] != null) {
					way = at[1];
				}
				seen[0] = Math.min(seen[0], nearHer());
				seen[1] = Math.max(seen[1], -camera().pitch());
			} else if (at[1] != null) {
				break;
			} else {
				int seed = i;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(seed)));
			}
			double up = at[1] == null ? 0 : 1.1;
			at[0] = from.add(way);
			walk(from.add(0, from.y == 0 ? up : 0, 0), at[0].multiply(1, 0, 1).add(0, up, 0), 0.29, () -> { });
		}
		check(at[1] != null, "a fly-by that she runs towards");
		check(ticks[0] > 35, "and it goes on, was " + ticks[0]);
		check(seen[0] > 1.2, "she comes as near as " + seen[0]);
		check(seen[1] < 38, "it looks up at her by " + seen[1]);
	}

	/** Minecraft looks through it, but nobody else does. */
	private void powderSnowHidesAMob() {
		command("fill " + box(-8, 0, 9, 8, 6, 9) + "powder_snow");
		try {
			filmAlice(start.add(0, 0, 14));
			summon("ravager", "Beast", start.add(0, 0, 2), 0);
			attack("Beast");
			for (int i = 0; i < 24; i++) {
				context.waitTick();
				check(kind() != Shot.Kind.SURPRISE, "nobody sees the beast yet, after " + i);
			}
		} finally {
			command("fill " + box(-8, 0, 9, 8, 6, 9) + "air");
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

	/** The book stands up from the lectern, but one can reach through it. */
	private void bookOnALecternHidesNobody() {
		join("alice", start.add(0, 0, 2));
		film("alice");
		command("setblock ~ ~ ~3 lectern[facing=north,has_book=true]{Book:{id:\"written_book\",count:1}}");
		try {
			world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getLast().setXRot(35));
			context.waitTicks(10);
			BlockPos lectern = BlockPos.containing(start.add(0, 0, 3));
			AABB book = new AABB(lectern).setMaxY(lectern.getY() + 1.3);
			Vec3 eyes = context.computeOnClient(mc -> AutoDirector.get().subject().orElseThrow().getEyePosition());
			int[] shots = {0};
			eachShot(200, shot -> {
				if (shot.kind() == Shot.Kind.FIRST_PERSON) {
					return;
				}
				shots[0]++;
				Pos at = camera().pos();
				Vec3 from = new Vec3(at.x(), at.y(), at.z());
				check(book.clip(from, eyes).isEmpty() && book.clip(from, eyes.add(0, -0.36, 0)).isEmpty(), "nobody behind the book in " + shot);
			});
			check(shots[0] > 15, "shots, was " + shots[0]);
		} finally {
			command("setblock ~ ~ ~3 air");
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
		context.waitTicks(45);
		command("fill ~ ~ ~12 ~ ~3 ~12 stone");
		String[] ring = {"~-1 ~ ~7 ~1 ~ ~7", "~-1 ~ ~9 ~1 ~ ~9", "~-1 ~ ~8 ~-1 ~ ~8", "~1 ~ ~8 ~1 ~ ~8"};
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 1, 12))).isAir(), "the pillar is there");
			check(picksOn(Shot.Kind.REVEAL, 200), "a reveal");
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
		context.waitTicks(40);
		check(kind() != Shot.Kind.HUNTER, "a shot that shows her, was " + shot());
	}

	/** The last picture of a film is of the one it was about, not what the beast sees then. */
	private void deathInAHuntersShotShowsTheBody() {
		join("alice", start.add(0, 0, 14));
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
		film("alice");
		context.waitTicks(20);
		summon("ravager", "Beast", start.add(0, 0, 8), 0);
		attack("Beast");
		waitForTheHunter();
		context.waitTicks(5);
		command("kill alice");
		context.waitTicks(8);
		check(followed().equals("alice") && context.computeOnClient(mc -> CameraRig.get().mode()) != FollowMode.FIRST_PERSON, "a shot of her, was of " + followed());
		var pose = camera();
		Vec3 body = start.add(0, 0.5, 14);
		Vec3 way = body.subtract(pose.pos().x(), pose.pos().y(), pose.pos().z());
		double off = Math.abs(Math.IEEEremainder(Math.toDegrees(Math.atan2(-way.x, way.z)) - pose.yaw(), 360));
		check(way.length() < 7 && off < 8, "near her body and turned to it, was " + way.length() + " away and " + off + " off");
		context.takeScreenshot("director-death-in-a-hunters-shot");
		context.waitTicks(60);
		check(on() && followed().equals("alice"), "still, was " + followed());
	}

	/** With walls all round her there is only the way that the beast came. */
	private void deathInANicheShowsTheBody() {
		join("alice", start.add(0, 0, 14));
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
		film("alice");
		context.waitTicks(20);
		summon("ravager", "Beast", start.add(0, 0, 8), 0);
		attack("Beast");
		waitForTheHunter();
		command("fill " + box(-1, 0, 13, 1, 3, 15) + "stone");
		command("fill " + box(0, 0, 13, 0, 2, 14) + "air");
		command("tp @e[name=Beast,limit=1] %.2f %.2f %.2f".formatted(start.x, start.y, start.z + 11.6));
		try {
			context.waitTicks(3);
			command("kill alice");
			context.waitTicks(8);
			check(followed().equals("alice"), "a shot of her, was of " + followed());
			var pose = camera();
			Vec3 way = start.add(0, 0.5, 14).subtract(pose.pos().x(), pose.pos().y(), pose.pos().z());
			double off = Math.abs(Math.IEEEremainder(Math.toDegrees(Math.atan2(-way.x, way.z)) - pose.yaw(), 360));
			check(way.length() < 7 && off < 8, "near her body and turned to it, was " + way.length() + " away and " + off + " off");
			context.takeScreenshot("director-death-in-a-niche");
		} finally {
			command("fill " + box(-1, 0, 13, 1, 3, 15) + "air");
		}
	}

	/** A lens right beside a wall looks into it. */
	private void deathInACornerKeepsOffTheWalls() {
		// How far round from the way along the wall the killer comes from.
		for (int from : new int[] {19, 71}) {
			int side = 1;
			// Nearer to the wall than a block.
			Vec3 at = start.add(0.2 * side, 0, 14.2);
			join("alice", at);
			context.runOnClient(mc -> AutoDirector.get().setLooseForTest(LAST));
			film("alice");
			context.waitTicks(20);
			summon("ravager", "Beast", start.add(0, 0, 8), 0);
			attack("Beast");
			waitForTheHunter();
			command("fill " + box(side, 0, 4, side, 4, 15) + "stone");
			command("fill " + box(-8, 0, 15, 8, 4, 15) + "stone");
			try {
				double turn = Math.toRadians(from);
				command("tp @e[name=Beast,limit=1] %.2f %.2f %.2f".formatted(at.x - 3 * Math.sin(turn), at.y, at.z - 3 * Math.cos(turn)));
				context.waitTicks(3);
				command("kill alice");
				for (int i = 0; i < 60; i++) {
					context.waitTick();
					if (i < 5) {
						continue;
					}
					Pos camera = camera().pos();
					check(followed().equals("alice"), "a shot of her, was of " + followed());
					double beside = Math.min(Math.abs(Math.floor(start.x) + (side > 0 ? 1 : 0) - camera.x()), start.z + 14.5 - camera.z());
					check(beside > 0.35, "off the walls, was " + beside + " after " + i + " ticks, the beast from " + from);
				}
				context.takeScreenshot("director-death-in-a-corner");
			} finally {
				command("fill " + box(-8, 0, 4, 8, 4, 15) + "air");
			}
			reset();
		}
	}

	/** With every number that the director may draw, as it does not often choose the eyes. */
	private void eyesAreLeftWhenAMobFillsThem() {
		int most = 0;
		for (int i = 0; i < 10; i++) {
			double number = (i + 0.5) / 10;
			join("alice", start.add(0, 0, 14));
			context.runOnClient(mc -> AutoDirector.get().setLooseForTest(new RandomGenerator() {
				@Override
				public long nextLong() {
					return 0x5DEECE66DL * 77;
				}

				@Override
				public double nextDouble() {
					return number;
				}
			}));
			// Right before her face.
			summon("ravager", "Beast", start.add(0, 0, 16.2), 180);
			attack("Beast");
			film("alice");
			int eyes = 0;
			for (int tick = 0; tick < 200; tick++) {
				context.waitTick();
				eyes = kind() == Shot.Kind.FIRST_PERSON ? eyes + 1 : 0;
				most = Math.max(most, eyes);
			}
			if (eyes > 0) {
				context.takeScreenshot("director-beast-in-the-eyes");
			}
			reset();
		}
		check(most < 10, "nothing but the beast for " + most + " ticks");
	}

	/** Wherever it is in the picture. One that is far away or beside the picture does no harm. */
	private void cornerCameraKeepsOffLanterns() {
		join("alice", start.add(0, 0, 14));
		// The middle of a block, looking a little down at her.
		Vec3 camera = new Vec3(Math.floor(start.x) + 0.5, start.y + 4.3, Math.floor(start.z) + 0.5);
		String wrong = "";
		// Blocks from the camera: to the side, up, ahead, and whether it is in the way.
		int[][] places = {{0, 0, 1, 1}, {0, 0, 2, 1}, {0, -1, 2, 1}, {1, 0, 2, 1}, {-1, 0, 2, 1}, {0, 0, 7, 0}, {0, 0, -1, 0}, {3, 0, 1, 0}, {0, 2, 1, 0}};
		for (int[] place : places) {
			String at = "%d %d %d ".formatted((int) Math.floor(camera.x) + place[0], (int) start.y + 4 + place[1], (int) Math.floor(camera.z) + place[2]);
			command("setblock " + at + "lantern[hanging=true] strict");
			context.waitTicks(3);
			boolean clear = context.computeOnClient(mc -> AutoDirector.clearOfThings(camera, entity(mc, "alice").orElseThrow().getEyePosition(), entity(mc, "alice").orElseThrow()));
			wrong += clear == (place[3] == 0) ? "" : java.util.Arrays.toString(place) + " ";
			command("setblock " + at + "air");
		}
		check(wrong.isEmpty(), "each lantern judged as it looks, not " + wrong);
	}

	/** Under a ceiling as low as they are, a camera above her would have each of them right before it. */
	private void noLanternBeforeTheLens() {
		join("alice", start.add(0, 0, 8));
		String at = "%d %d %d %d %d %d".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y + 3, (int) start.z + 110);
		command("fill " + at + " stone hollow");
		for (int z = 4; z < 110; z += 5) {
			command("setblock %d %d %d lantern[hanging=true]".formatted((int) Math.floor(start.x), (int) start.y + 2, (int) start.z + z));
		}
		try {
			film("alice");
			double z = 8;
			int chases = 0;
			int hidden = 0;
			double worst = 0;
			String when = "";
			for (int i = 0; i < 380; i++) {
				z += 0.25;
				run(z, false);
				if (kind() != Shot.Kind.CHASE) {
					continue;
				}
				chases++;
				var pose = camera();
				// The next one before it.
				double along = 5 - ((pose.pos().z() - start.z - 4) % 5 + 5) % 5;
				Vec3 lantern = new Vec3(Math.floor(start.x) + 0.5 - pose.pos().x(), start.y + 2.3 - pose.pos().y(), along);
				double up = Math.toDegrees(Math.atan2(lantern.y, Math.hypot(lantern.x, lantern.z))) + pose.pitch();
				double beside = Math.abs(Math.IEEEremainder(Math.toDegrees(Math.atan2(-lantern.x, lantern.z)) - pose.yaw(), 360));
				// How high it is in the picture, of 60 degrees.
				double size = 0.5 / lantern.length();
				if (up < 30 && beside < 48 && size > 0.4) {
					hidden++;
				}
				if (up < 30 && beside < 48 && size > worst) {
					worst = size;
					when = "%.2f away, %.0f up, %.0f beside, camera %.2f above the floor in %s".formatted(lantern.length(), up, beside, pose.pos().y() - start.y, shot());
					context.takeScreenshot("director-lantern");
				}
			}
			check(chases > 30, "a chase, was " + chases);
			check(hidden == 0, "a lantern before the lens for " + hidden + " of " + chases + " ticks, the worst " + when);
		} finally {
			command("fill " + at + " air");
			command("fill %d %d %d %d %d %d grass_block".formatted((int) Math.floor(start.x) - 2, (int) start.y - 1, (int) start.z, (int) Math.floor(start.x) + 2, (int) start.y - 1, (int) start.z + 110));
		}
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

	/** Has alice walk, five blocks a second, until this kind of shot can be made. Then each further tick of it is looked at. Whether there was one. */
	private boolean walkInA(Shot.Kind kind, Vec3 from, Vec3 to, double step, Runnable each) {
		int[] seed = {0};
		boolean[] on = {false, false};
		walk(from, to, step, () -> {
			if (!on[0]) {
				if (kind() == kind) {
					on[0] = true;
				} else {
					int next = seed[0]++;
					context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(next)));
				}
			}
			if (on[0] && !on[1]) {
				on[1] = kind() != kind;
			}
			if (on[0] && !on[1]) {
				each.run();
			}
		});
		return on[0];
	}

	private String box(int x, int y, int z, int toX, int toY, int toZ) {
		int sx = (int) Math.floor(start.x);
		int sy = (int) start.y;
		int sz = (int) start.z;
		return "%d %d %d %d %d %d ".formatted(sx + x, sy + y, sz + z, sx + toX, sy + toY, sz + toZ);
	}

	private void hazardAheadIsShownWithHer() {
		join("alice", start.add(0, 0, 4));
		command("fill " + box(-3, -1, 30, 3, -1, 32) + "lava");
		try {
			int[] together = {0};
			for (int seed = 0; seed < 6; seed++) {
				int s = seed;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(s)));
				film("alice");
				int[] ticks = {0};
				walk(new Vec3(0, 0, 4), new Vec3(0, 0, 29), 0.25, () -> {
					if (kind() == Shot.Kind.TOGETHER && ++ticks[0] == 4) {
						together[0]++;
						Pos at = camera().pos();
						Vec3 look = Vec3.directionFromRotation(camera().pitch(), camera().yaw());
						Vec3 lava = start.add(0, 0, 30.5).subtract(at.x(), at.y(), at.z()).normalize();
						check(look.dot(lava) > Math.cos(Math.toRadians(45)), "the lava in the picture from " + camera());
						check(offCentre("alice") < 20, "and alice, off by " + offCentre("alice"));
						context.takeScreenshot("director-together");
					}
				});
				press(InputConstants.KEY_G);
			}
			check(together[0] > 0, "a warning");
		} finally {
			command("fill " + box(-3, -1, 30, 3, -1, 32) + "grass_block");
		}
	}

	private void sculkIsNoHazard() {
		join("alice", start.add(0, 0, 4));
		command("fill " + box(-3, -1, 14, 3, -1, 30) + "sculk_sensor");
		try {
			for (int seed = 0; seed < 4; seed++) {
				int s = seed;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(s)));
				film("alice");
				walk(new Vec3(0, 0, 4), new Vec3(0, 0, 29), 0.25, () -> check(kind() != Shot.Kind.TOGETHER, "nothing to warn of"));
				press(InputConstants.KEY_G);
			}
		} finally {
			command("fill " + box(-3, -1, 14, 3, -1, 30) + "grass_block");
		}
	}

	private void flyByWaitsAndTurnsAfterHer() {
		motion(0);
		join("alice", start.add(0, 0, 4));
		film("alice");
		var poses = new java.util.ArrayList<CameraPose>();
		double[] off = {0};
		boolean some = walkInA(Shot.Kind.FLY_BY, new Vec3(0, 0, 4), new Vec3(0, 0, 44), 0.25, () -> {
			poses.add(camera());
			if (poses.size() > 2) {
				off[0] = Math.max(off[0], offCentre("alice"));
			}
			if (poses.size() == 12 || poses.size() == 45) {
				context.takeScreenshot("director-fly-by-" + poses.size());
			}
		});
		check(some, "a fly-by");
		check(poses.size() > 60, "long enough to read, was " + poses.size() + " ticks");
		check(distance(poses.get(2).pos(), poses.getLast().pos()) < 0.01, "it stands still");
		check(poses.getLast().pos().y() < start.y + 1.3, "low, was " + poses.getLast());
		check(Math.abs(Math.IEEEremainder(poses.get(2).yaw() - poses.getLast().yaw(), 360)) > 90, "turns after her, from " + poses.get(2) + " to " + poses.getLast());
		check(off[0] < 25, "she stays in the picture, was off by " + off[0]);
	}

	private void doorwayWaitsInTheNextRoom() {
		motion(0);
		String all = box(-8, 0, 6, 8, 5, 40);
		command("fill " + all + "stone");
		command("fill " + box(-1, 0, 6, 1, 2, 24) + "air");
		command("fill " + box(-7, 0, 25, 7, 4, 39) + "air");
		try {
			join("alice", start.add(0, 0, 8));
			film("alice");
			int[] ticks = {0};
			boolean some = walkInA(Shot.Kind.DOORWAY, new Vec3(0, 0, 8), new Vec3(0, 0, 34), 0.25, () -> {
				ticks[0]++;
				check(camera().pos().z() > start.z + 26 || ticks[0] < 2, "in the room, was " + camera());
				if (ticks[0] == 25 || ticks[0] == 45) {
					check(visible("alice"), "she comes in, from " + camera());
					context.takeScreenshot("director-doorway-" + ticks[0]);
				}
			});
			check(some && ticks[0] > 45, "a camera behind the door for " + ticks[0]);
		} finally {
			command("fill " + all + "air");
		}
	}

	private void lowRunsBesideHerFeet() {
		motion(0);
		join("alice", start.add(0, 0, 4));
		film("alice");
		int[] ticks = {0};
		boolean some = walkInA(Shot.Kind.LOW, new Vec3(0, 0, 4), new Vec3(0, 0, 50), 0.28, () -> {
			if (++ticks[0] < 10) {
				return;
			}
			check(camera().pos().y() < start.y + 0.8, "near the floor, was " + camera());
			check(look().y < 0.2, "and not up at the sky, was " + look());
			check(visible("alice"), "alice in sight");
			if (ticks[0] == 30) {
				context.takeScreenshot("director-low");
			}
		});
		check(some && ticks[0] > 60, "a shot beside her feet for " + ticks[0]);
	}

	private void lowHasRoomInAHall() {
		motion(0);
		String all = box(-6, -1, 2, 6, 6, 30);
		command("fill " + all + "stone hollow");
		try {
			join("alice", start.add(0, 0, 4));
			film("alice");
			check(walkInA(Shot.Kind.LOW, new Vec3(0, 0, 4), new Vec3(0, 0, 27), 0.28, () -> { }), "a shot beside her feet, though there is a wall further on");
		} finally {
			command("fill " + box(-6, 0, 2, 6, 6, 30) + "air");
			command("fill " + box(-6, -1, 2, 6, -1, 30) + "grass_block");
		}
	}

	private void noLowThroughTheGrass() {
		motion(0);
		command("fill " + box(-6, 0, 2, 6, 0, 60) + "short_grass");
		try {
			join("alice", start.add(0, 0, 4));
			film("alice");
			check(!walkInA(Shot.Kind.LOW, new Vec3(0, 0, 4), new Vec3(0, 0, 40), 0.28, () -> { }), "no shot with grass before the lens");
		} finally {
			command("fill " + box(-6, 0, 2, 6, 0, 60) + "air");
		}
	}

	private void passOverLooksBack() {
		motion(0);
		join("alice", start.add(0, 0, 4));
		film("alice");
		double[] highest = {0};
		double[] turned = {0};
		CameraPose[] last = {null};
		int[] ticks = {0};
		// By the clock and over some ticks: a screenshot or a slow computer makes one longer, and the camera turns on.
		int over = 5;
		double[] yaws = new double[over];
		long[] times = new long[over];
		boolean some = walkInA(Shot.Kind.PASS_OVER, new Vec3(0, 0, 4), new Vec3(0, 0, 50), 0.2, () -> {
			ticks[0]++;
			highest[0] = Math.max(highest[0], camera().pos().y() - start.y - 1.62);
			int slot = ticks[0] % over;
			long now = System.nanoTime();
			double yaw = camera().yaw();
			if (ticks[0] > over + 3) {
				turned[0] = Math.max(turned[0], Math.abs(Math.IEEEremainder(yaw - yaws[slot], 360)) / Math.max(over * 0.05, (now - times[slot]) / 1e9));
			}
			yaws[slot] = yaw;
			times[slot] = now;
			last[0] = camera();
			if (ticks[0] == 5 || ticks[0] == 50 || ticks[0] == 100) {
				context.takeScreenshot("director-pass-over-" + ticks[0]);
			}
		});
		check(some && ticks[0] > 100, "a pass, for " + ticks[0]);
		check(highest[0] > 1.1, "over her, was " + highest[0]);
		check(Math.abs(Math.IEEEremainder(last[0].yaw() - 180, 360)) < 45, "looks back at her, was " + last[0]);
		check(turned[0] < 80, "no whip, was " + turned[0] + " degrees a second");
	}

	private void faceIsACloseUp() {
		motion(0);
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(20);
		check(picksOn(Shot.Kind.FACE, 300), "a close-up");
		context.waitTicks(20);
		check(kind() == Shot.Kind.FACE && visible("alice"), "her face");
		check(camera().pos().z() > start.z + 9, "from before her, was " + camera());
		context.takeScreenshot("director-face");
	}

	private void handIsSeenAtTheChest() {
		motion(0);
		join("alice", start.add(0, 0, 2));
		film("alice");
		context.waitTicks(70);
		command("setblock ~ ~ ~4 chest[facing=north]");
		try {
			waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 0, 4))).isAir(), "the chest is there");
			world.getServer().runOnServer(s -> {
				s.getPlayerList().getPlayers().getLast().setXRot(35);
				var chest = BlockPos.containing(start.add(0, 0, 4));
				s.overworld().blockEvent(chest, s.overworld().getBlockState(chest).getBlock(), 1, 1);
			});
			// There is no zone here, so this is said by hand. Before the cut, as in a game.
			world.getServer().runOnServer(s -> ServerPlayNetworking.send(s.getPlayerList().getPlayers().getFirst(), new TargetInfoPayload(s.getPlayerList().getPlayers().getLast().getId(), 20, List.of(), 0,
					Collections.nCopies(9, ItemStack.EMPTY), Optional.of(new TargetInfoPayload.OpenContainer(Component.literal("Loot"), Collections.nCopies(27, new ItemStack(Items.BREAD)), ItemStack.EMPTY, ItemStack.EMPTY,
							Optional.of(Identifier.withDefaultNamespace("generic_9x3")), List.of(), Optional.empty())))));
			waitForKind(Shot.Kind.HAND);
			context.waitTicks(10);
			Pos at = camera().pos();
			Vec3 chest = start.add(0, 0.7, 4);
			check(look().dot(chest.subtract(at.x(), at.y(), at.z()).normalize()) > 0.85, "the chest in the picture, from " + camera() + " to " + look());
			check(chest.distanceTo(new Vec3(at.x(), at.y(), at.z())) < 3.5, "from near, was " + at);
			check(visible("alice"), "and alice");
			context.takeScreenshot("director-hand");
			waitUntil(mc -> FrameProbe.allTexts.contains("Loot"), "what is in it");
			context.waitTicks(9);
			check(kind() == Shot.Kind.HAND, "still the close-up, was " + kind());
			// In this shot she is at one side, and the chest at the other.
			Vec3 to = start.add(0, 1.6, 2).subtract(at.x(), at.y(), at.z());
			boolean right = look().cross(new Vec3(0, 1, 0)).dot(to) > 0;
			double panel = context.computeOnClient(mc -> FrameProbe.textAt.get("Loot"));
			check(right ? panel < 0.2 : panel > 0.4, "the panel is not over her at the " + (right ? "right" : "left") + ", was at " + panel);
			context.takeScreenshot("director-hand-panel");
		} finally {
			command("setblock ~ ~ ~4 air");
		}
	}

	private void lightBehindHerMakesASilhouette() {
		motion(0);
		String all = box(-6, -1, 2, 6, 6, 30);
		command("fill " + all + "stone hollow");
		command("fill " + box(-5, 0, 29, 5, 5, 29) + "glowstone");
		try {
			join("alice", start.add(0, 0, 9));
			film("alice");
			context.waitTicks(40);
			check(picksOn(Shot.Kind.SILHOUETTE, 300), "a silhouette");
			context.waitTicks(20);
			check(kind() == Shot.Kind.SILHOUETTE && look().z > 0.85, "towards the light, was " + look());
			check(context.computeOnClient(mc -> Finish.get().lift()) == 0, "and it stays dark");
			context.takeScreenshot("director-silhouette");
		} finally {
			command("fill " + box(-6, 0, 2, 6, 6, 30) + "air");
			command("fill " + box(-6, -1, 2, 6, -1, 30) + "grass_block");
		}
	}
}
