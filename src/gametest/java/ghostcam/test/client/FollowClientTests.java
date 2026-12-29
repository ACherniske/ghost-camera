package ghostcam.test.client;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.target.Targets;
import ghostcam.client.ui.PickerScreen;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.ClientSettings.Toggle;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.ObjectSelectionList;
//? if >=26.3
import net.minecraft.client.renderer.state.level.PlayerRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.minecraft.world.phys.Vec3;
import static ghostcam.test.client.ClientTestKit.check;

/** Following players and mobs that the real server sends. */
public class FollowClientTests implements FabricClientGameTest {
	private static final double SAME = 1e-3;
	/** About a quarter of a tick. */
	private static final long FRAME_SHIFT_NANOS = 13_000_000;
	/** How far a chase is from the eyes: 5 back and 1.5 up. */
	private static final double CHASE = Math.hypot(5, 1.5);

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where every test starts: on the ground, in the middle of a chunk. */
	private Vec3 start;
	/** The middle of a loaded zone of 3x3 chunks, far from the body. */
	private Vec3 far;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			far = start.add(608, 0, 0);
			int x = (int) Math.floor(far.x);
			int z = (int) Math.floor(far.z);
			command("gamerule spawn_mobs false");
			command("forceload add %d %d %d %d".formatted(x - 40, z - 40, x + 40, z + 40));
			world.getServer().runOnServer(s -> {
				GhostSessions.get(s).setConfigForTest(ServerConfig::defaults);
				var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "far",
						Level.OVERWORLD.identifier().toString(), Box3i.of(x - 24, -64, z - 24, x + 23, 100, z + 23));
				check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
				ZoneBroadcast.sendToAll(s);
			});
			context.waitTicks(20);
			reset();
			kit.test("followsAMovingMob", this::followsAMovingMob, this::reset);
			kit.test("followsBetweenTicks", this::followsBetweenTicks, this::reset);
			kit.test("nextGoesRoundThePlayers", this::nextGoesRoundThePlayers, this::reset);
			kit.test("heldKeyGoesOneOn", this::heldKeyGoesOneOn, this::reset);
			kit.test("mobIsFoundByNameTag", this::mobIsFoundByNameTag, this::reset);
			kit.test("mobIsFoundByType", this::mobIsFoundByType, this::reset);
			kit.test("listFollowsWhatIsChosen", this::listFollowsWhatIsChosen, this::reset);
			kit.test("newTargetIsACut", this::newTargetIsACut, this::reset);
			kit.test("movingReturnsToFreecam", this::movingReturnsToFreecam, this::reset);
			kit.test("keyHeldFromBeforeKeepsTheTarget", this::keyHeldFromBeforeKeepsTheTarget, this::reset);
			kit.test("movingInLookAtKeepsTheTarget", this::movingInLookAtKeepsTheTarget, this::reset);
			kit.test("modeKeyGoesRound", this::modeKeyGoesRound, this::reset);
			kit.test("hearsWithTheFollowedPlayersEars", this::hearsWithTheFollowedPlayersEars, this::reset);
			kit.test("sightEffectsAreTheTargets", this::sightEffectsAreTheTargets, this::reset);
			kit.test("serverIsToldWhoseEars", this::serverIsToldWhoseEars, this::reset);
			kit.test("mouseTurnsOnlyTheOrbit", this::mouseTurnsOnlyTheOrbit, this::reset);
			kit.test("wheelChangesTheDistance", this::wheelChangesTheDistance, this::reset);
			kit.test("wallBringsTheCameraCloser", this::wallBringsTheCameraCloser, this::reset);
			kit.test("zoneEdgeBringsTheCameraCloser", this::zoneEdgeBringsTheCameraCloser, this::reset);
			kit.test("lostTargetHoldsTheShot", this::lostTargetHoldsTheShot, this::reset);
			kit.test("lostLookAtCanStillTurn", this::lostLookAtCanStillTurn, this::reset);
			kit.test("targetOutsideTheZoneIsLost", this::targetOutsideTheZoneIsLost, this::reset);
			kit.test("respawnedPlayerIsFollowedAgain", this::respawnedPlayerIsFollowedAgain, this::reset);
			kit.test("followSendsTheTargetId", this::followSendsTheTargetId, this::reset);
			kit.test("otherPlacesEndFollowing", this::otherPlacesEndFollowing, this::reset);
			kit.test("targetIsNotDrawnInFirstPerson", this::targetIsNotDrawnInFirstPerson, this::reset);
			kit.test("otherModesDrawTheTarget", this::otherModesDrawTheTarget, this::reset);
			kit.test("targetThatLeftTheZoneIsDrawn", this::targetThatLeftTheZoneIsDrawn, this::reset);
			kit.test("newTargetInFirstPersonIsAtItsEyes", this::newTargetInFirstPersonIsAtItsEyes, this::reset);
			kit.test("heldItemsOfTheTargetAreDrawn", this::heldItemsOfTheTargetAreDrawn, this::reset);
			kit.test("newItemOfTheTargetComesUp", this::newItemOfTheTargetComesUp, this::reset);
			kit.test("targetSwingsAndDrawsItsBow", this::targetSwingsAndDrawsItsBow, this::reset);
			kit.test("nextTargetShowsItsOwnItem", this::nextTargetShowsItsOwnItem, this::reset);
			kit.test("noHandsWithoutAPlayerTarget", this::noHandsWithoutAPlayerTarget, this::reset);
			kit.test("burningBodyDoesNotShow", this::burningBodyDoesNotShow, this::reset);
			kit.test("sneakingTargetLowersTheCamera", this::sneakingTargetLowersTheCamera, this::reset);
			kit.test("firstPersonShowsTheExactView", this::firstPersonShowsTheExactView, this::reset);
			kit.test("firstPersonOutsideZonesUsesWhatMinecraftSends", this::firstPersonOutsideZonesUsesWhatMinecraftSends, this::reset);
			kit.test("chaseFromInsideAZoneKeepsATargetOutside", this::chaseFromInsideAZoneKeepsATargetOutside, this::reset);
			kit.test("chaseStaysInTheZoneOfItsTarget", this::chaseStaysInTheZoneOfItsTarget, this::reset);
			kit.test("handsAreDrawnAfterThirdPerson", this::handsAreDrawnAfterThirdPerson, this::reset);
			kit.test("spectatorSeesHandsMapAndFire", this::spectatorSeesHandsMapAndFire, this::reset);
			kit.test("glideKeepsLookingAtTheTarget", this::glideKeepsLookingAtTheTarget, this::reset);
			kit.test("changedItemShowsAtOnceWhenFollowedAgain", this::changedItemShowsAtOnceWhenFollowedAgain, this::reset);
			kit.test("openingAScreenKeepsTheTarget", this::openingAScreenKeepsTheTarget, this::reset);
			// Last, as the world is left with it. Minecraft goes on drawing then, without a world.
			kit.test("worldIsLeftWhileFollowing", this::worldIsLeftWhileFollowing, () -> { });
		});
		kit.test("leavingTheWorldEndsFollowing", () -> check(context.computeOnClient(mc -> !CameraRig.get().active() && CameraRig.get().target().isEmpty()), "camera off"), () -> { });
		kit.finish();
	}

	private void worldIsLeftWhileFollowing() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		context.waitTicks(3);
		check(targetName().equals("Hamlet"), "following when leaving, was " + targetName());
	}

	private void reset() {
		hearTarget(true);
		context.setScreen(() -> null);
		context.runOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			ClientTestKit.glide(false);
			// The mode outlives the target.
			for (int i = 0; i < 4 && rig.target().isPresent() && rig.mode() != FollowMode.CHASE; i++) {
				rig.nextMode();
			}
			rig.turnOff();
		});
		world.getServer().runOnServer(s -> {
			GhostSessions.get(s).exit(s.getPlayerList().getPlayers().getFirst(), "test over");
			ZoneEdits.removeAny(ZoneStore.get(s).registry(), "near");
			ZoneBroadcast.sendToAll(s);
			for (ServerPlayer player : List.copyOf(s.getPlayerList().getPlayers())) {
				if (player != s.getPlayerList().getPlayers().getFirst()) {
					s.getPlayerList().remove(player);
				}
			}
		});
		command("gamemode survival @a");
		command("kill @e[type=!player]");
		command("tp @a ~ ~ ~ 0 0");
		context.waitFor(mc -> mc.player.position().distanceTo(start) < 0.1 && hasChunkAt(mc, start) && mc.player.onGround());
		waitUntil(FollowClientTests::alone, "everyone else is gone, the dead too");
		// The client does not know the dying in the far zone, but would meet them in the next test.
		for (int i = 0; i < 100 && mobsOnServer() > 0; i++) {
			context.waitTick();
		}
		check(mobsOnServer() == 0, "no mobs on the server");
		context.waitTicks(5);
	}

	/** Runs at the start position, whatever happened to the body. */
	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private static boolean hasChunkAt(Minecraft mc, Vec3 pos) {
		return mc.level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.x), SectionPos.blockToSectionCoord(pos.z));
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

	private int mobsOnServer() {
		return world.getServer().computeOnServer(s -> {
			int mobs = 0;
			for (Entity entity : s.overworld().getAllEntities()) {
				mobs += entity instanceof Mob ? 1 : 0;
			}
			return mobs;
		});
	}

	private static boolean alone(Minecraft mc) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity instanceof LivingEntity && entity != mc.player) {
				return false;
			}
		}
		return true;
	}

	private static Optional<Entity> entity(Minecraft mc, String name) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals(name)) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	/** A pig that stands still, looks along +z, and is known to the client. */
	private void pig(String name, Vec3 at) {
		summon("pig", name, at);
	}

	private void summon(String type, String name, Vec3 at) {
		command("summon %s %.3f %.3f %.3f {NoAI:1b,Rotation:[0f,0f],CustomName:\"%s\"}".formatted(type, at.x, at.y, at.z, name));
		waitUntil(mc -> entity(mc, name).isPresent(), name + " in sight");
	}

	private void movePig(String name, Vec3 to) {
		command("tp @e[type=pig,name=\"%s\"] %.3f %.3f %.3f".formatted(name, to.x, to.y, to.z));
	}

	/** Another player, whose packets go nowhere. */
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

	private void follow(String name) {
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, name).orElseThrow()));
		context.waitTicks(2);
		check(targetName().equals(name), "following " + name + ", was " + targetName());
	}

	private String targetName() {
		return context.computeOnClient(mc -> CameraRig.get().target().map(e -> e.getName().getString()).orElse("nobody"));
	}

	private boolean lost() {
		return context.computeOnClient(mc -> CameraRig.get().targetLost());
	}

	private void mode(FollowMode mode) {
		context.runOnClient(mc -> {
			for (int i = 0; i < 4 && CameraRig.get().mode() != mode; i++) {
				CameraRig.get().nextMode();
			}
			check(CameraRig.get().mode() == mode, "mode " + mode);
		});
	}

	private CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	private static double distance(Pos a, Vec3 b) {
		return new Vec3(a.x(), a.y(), a.z()).distanceTo(b);
	}

	private Vec3 eyes(String name) {
		return context.computeOnClient(mc -> entity(mc, name).orElseThrow().getEyePosition());
	}

	/** Degrees between where the camera looks and the eyes of its target. */
	private double offCentre(String name) {
		CameraPose pose = camera();
		Vec3 to = eyes(name).subtract(pose.pos().x(), pose.pos().y(), pose.pos().z()).normalize();
		return Math.toDegrees(Math.acos(Math.min(1, to.dot(Vec3.directionFromRotation(pose.pitch(), pose.yaw())))));
	}

	private void viewFar() {
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(far.x, far.y + 5, far.z), 0, 0));
		});
		waitUntil(mc -> GhostView.get().state().viewing().isPresent() && hasChunkAt(mc, far), "viewing far");
	}

	private void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	private void followsAMovingMob() {
		Vec3 at = start.add(0, 0, 12);
		pig("Hamlet", at);
		follow("Hamlet");
		check(context.computeOnClient(mc -> CameraRig.get().active()), "following turns the camera on");
		check(Math.abs(distance(camera().pos(), eyes("Hamlet")) - CHASE) < 0.01, "behind the pig at " + CHASE + ", was " + camera());
		check(camera().pos().z() < at.z - 4 && offCentre("Hamlet") < 0.5, "looks at it from behind, was " + camera());
		movePig("Hamlet", at.add(4, 0, 0));
		context.waitTicks(40);
		check(Math.abs(camera().pos().x() - at.x - 4) < 0.05, "went along by 4, was " + camera());
		check(!lost(), "not lost");
	}

	/** Frames show a target between its last two ticks, and the camera must use the same spot. */
	private void followsBetweenTicks() {
		Vec3 at = start.add(0, 0, 12);
		pig("Hamlet", at);
		follow("Hamlet");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		int moving = 0;
		// Frames can come just before every tick, where the difference does not show: then try another moment.
		for (int move = 1; move <= 8 && moving == 0; move++) {
			movePig("Hamlet", at.add(move % 2 * 4, 0, 0));
			for (int i = 0; i < 10; i++) {
				context.waitTick();
				boolean between = context.computeOnClient(mc -> {
					Entity pig = entity(mc, "Hamlet").orElseThrow();
					double camera = CameraRig.get().pose().pos().x();
					return Math.abs(pig.getX() - pig.xo) > 0.05 && Math.abs(camera - pig.getX()) > 0.01 && Math.abs(camera - pig.xo) > 0.01;
				});
				moving += between ? 1 : 0;
			}
			context.runOnClient(mc -> LockSupport.parkNanos(FRAME_SHIFT_NANOS));
		}
		check(moving > 0, "a frame behind the last tick");
	}

	private void nextGoesRoundThePlayers() {
		join("carol", start.add(4, 0, 6));
		join("alice", start.add(0, 0, 6));
		join("Bob", start.add(-4, 0, 6));
		pig("Hamlet", start.add(0, 0, 12));
		check(context.computeOnClient(mc -> Targets.players().stream().map(e -> e.getName().getString()).toList()).equals(List.of("alice", "Bob", "carol")),
				"others by name");
		for (String name : List.of("alice", "Bob", "carol", "alice")) {
			press(InputConstants.KEY_RBRACKET);
			check(targetName().equals(name), "next is " + name + ", was " + targetName());
		}
		for (String name : List.of("carol", "Bob")) {
			press(InputConstants.KEY_LBRACKET);
			check(targetName().equals(name), "previous is " + name + ", was " + targetName());
		}
		follow("Hamlet");
		press(InputConstants.KEY_LBRACKET);
		check(targetName().equals("carol"), "from a mob back to the last player, was " + targetName());
	}

	private void heldKeyGoesOneOn() {
		join("alice", start.add(0, 0, 6));
		join("bob", start.add(-4, 0, 6));
		join("carol", start.add(4, 0, 6));
		var key = InputConstants.Type.KEYBOARD.getOrCreate(InputConstants.KEY_RBRACKET);
		// A held key repeats, and every repeat counts as a press.
		for (int i = 0; i < 3; i++) {
			context.runOnClient(mc -> {
				KeyMapping.set(key, true);
				KeyMapping.click(key);
			});
			context.waitTicks(2);
		}
		context.runOnClient(mc -> KeyMapping.set(key, false));
		check(targetName().equals("alice"), "the first only, was " + targetName());
	}

	private List<String> mobs(String search) {
		return context.computeOnClient(mc -> Targets.mobs(search).stream().map(e -> e.getName().getString()).toList());
	}

	private void mobIsFoundByNameTag() {
		pig("Hamlet", start.add(0, 0, 12));
		pig("Othello", start.add(3, 0, 12));
		check(mobs("aMLe").equals(List.of("Hamlet")), "Hamlet only, were " + mobs("aMLe"));
	}

	private void mobIsFoundByType() {
		pig("Hamlet", start.add(0, 0, 12));
		pig("Othello", start.add(0, 0, 6));
		summon("cow", "Daisy", start.add(0, 0, 3));
		join("piggy", start.add(3, 0, 3));
		check(mobs("PIG").equals(List.of("Othello", "Hamlet")), "both pigs, nearest first, were " + mobs("PIG"));
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(start.x, start.y + 3, start.z + 14), 0, 0));
		});
		check(mobs("pig").equals(List.of("Hamlet", "Othello")), "nearest to the camera, not to the body, were " + mobs("pig"));
		check(mobs("").size() == 3, "all without a search, were " + mobs(""));
	}

	private static List<? extends ObjectSelectionList.Entry<?>> rows(Minecraft mc) {
		for (var child : mc.gui.screen().children()) {
			if (child instanceof ObjectSelectionList<?> list) {
				return list.children();
			}
		}
		return List.of();
	}

	private List<String> labels() {
		return context.computeOnClient(mc -> rows(mc).stream().map(r -> r.getNarration().getString().replace("Selected: ", "")).toList());
	}

	private void listFollowsWhatIsChosen() {
		pig("Hamlet", start.add(0, 0, 12));
		command("summon cow ~ ~ ~6 {NoAI:1b}");
		join("alice", start.add(3, 0, 3));
		waitUntil(mc -> Targets.mobs("cow").size() == 1, "cow in sight");
		press(InputConstants.KEY_J);
		check(context.computeOnClient(mc -> mc.gui.screen() instanceof PickerScreen), "the list is open");
		ClientTestKit.tab(context, "players");
		check(labels().equals(List.of("alice")), "players, were " + labels());
		ClientTestKit.tab(context, "zones");
		check(labels().equals(List.of("far")), "zones, were " + labels());
		ClientTestKit.tab(context, "mobs");
		check(labels().equals(List.of("Cow", "Hamlet (Pig)")), "mobs, were " + labels());
		context.getInput().typeChars("pig");
		context.waitTick();
		check(labels().equals(List.of("Hamlet (Pig)")), "the pig only, were " + labels());
		press(InputConstants.KEY_TAB);
		press(InputConstants.KEY_RETURN);
		check(targetName().equals("Hamlet"), "following Hamlet, was " + targetName());
	}

	private void newTargetIsACut() {
		pig("Hamlet", start.add(0, 0, 12));
		pig("Othello", start.add(5, 0, 12));
		follow("Hamlet");
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, "Othello").orElseThrow()));
		context.waitTick();
		check(Math.abs(camera().pos().x() - start.x - 5) < SAME, "behind Othello at once, was " + camera());
	}

	private void movingReturnsToFreecam() {
		pig("Hamlet", start.add(0, 0, 12));
		// Following starts in full flight, and that motion must not come back.
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.getInput().holdKey(o -> o.keyLeft);
		context.waitTicks(5);
		context.runOnClient(mc -> {
			mc.options.keyLeft.setDown(false);
			CameraRig.get().follow(entity(mc, "Hamlet").orElseThrow());
		});
		context.getInput().releaseKey(o -> o.keyLeft);
		context.waitTicks(2);
		context.waitTicks(3);
		CameraPose shot = camera();
		context.getInput().holdKeyFor(o -> o.keyJump, 5);
		check(targetName().equals("nobody"), "freecam, was following " + targetName());
		check(camera().pos().y() > shot.pos().y() + 0.5, "flies up from the shot, was " + camera());
		check(Math.abs(camera().pos().x() - shot.pos().x()) < 0.1 && Math.abs(camera().pos().z() - shot.pos().z()) < 0.1, "from " + shot + ", was " + camera());
	}

	/** Else choosing a target in full flight would be undone at once. */
	private void keyHeldFromBeforeKeepsTheTarget() {
		pig("Hamlet", start.add(0, 0, 12));
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(3);
		follow("Hamlet");
		context.waitTicks(3);
		check(targetName().equals("Hamlet"), "chosen in flight, was " + targetName());
		context.getInput().releaseKey(o -> o.keyUp);
		context.waitTicks(3);
		mode(FollowMode.LOOK_AT);
		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(3);
		context.runOnClient(mc -> CameraRig.get().nextMode());
		context.waitTicks(3);
		String afterMode = targetName();
		mode(FollowMode.CHASE);
		context.getInput().releaseKey(o -> o.keyUp);
		context.waitTicks(3);
		check(afterMode.equals("Hamlet"), "mode changed in flight, was " + afterMode);
		context.getInput().holdKeyFor(o -> o.keyUp, 3);
		check(targetName().equals("nobody"), "a new press returns to freecam, was " + targetName());
	}

	private void movingInLookAtKeepsTheTarget() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		mode(FollowMode.LOOK_AT);
		context.waitTicks(3);
		CameraPose shot = camera();
		context.getInput().holdKeyFor(o -> o.keyLeft, 10);
		context.waitTicks(30);
		check(targetName().equals("Hamlet"), "still following, was " + targetName());
		check(distance(shot.pos(), new Vec3(camera().pos().x(), camera().pos().y(), camera().pos().z())) > 2, "flew from " + shot + ", was " + camera());
		check(offCentre("Hamlet") < 0.5, "looks at it, off by " + offCentre("Hamlet"));
	}

	private void modeKeyGoesRound() {
		press(InputConstants.KEY_B);
		check(context.computeOnClient(mc -> CameraRig.get().mode()) == FollowMode.CHASE, "nothing without a target");
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		for (FollowMode mode : List.of(FollowMode.ORBIT, FollowMode.LOOK_AT, FollowMode.FIRST_PERSON, FollowMode.CHASE)) {
			press(InputConstants.KEY_B);
			FollowMode now = context.computeOnClient(mc -> CameraRig.get().mode());
			check(now == mode, "mode " + mode + ", was " + now);
		}
	}

	private void turnMouse() {
		// Minecraft ignores the first move after grabbing the mouse.
		context.getInput().moveCursor(1, 1);
		context.waitTicks(2);
		context.getInput().moveCursor(200, 0);
		context.waitTicks(20);
	}

	private void mouseTurnsOnlyTheOrbit() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		context.waitTicks(3);
		CameraPose chase = camera();
		turnMouse();
		check(Math.abs(camera().yaw() - chase.yaw()) < 0.01, "a chase keeps its angle " + chase + ", was " + camera());
		mode(FollowMode.ORBIT);
		context.waitTicks(3);
		turnMouse();
		check(Math.abs(camera().yaw() - chase.yaw()) > 5, "an orbit turns from " + chase + ", was " + camera());
		check(offCentre("Hamlet") < 0.5, "around the pig, off by " + offCentre("Hamlet"));
	}

	private void hearsWithTheFollowedPlayersEars() {
		join("Tester2", start.add(0, 0, 12));
		pig("Hamlet", start.add(3, 0, 12));
		follow("Tester2");
		context.waitTicks(5);
		check(listener().distanceTo(eyesNow("Tester2")) < 0.05, "at the eyes " + eyesNow("Tester2") + ", was " + listener());
		context.runOnClient(mc -> {
			var forward = mc.getSoundManager().getListenerTransform().forward();
			check(forward.distanceTo(new Vec3(mc.gameRenderer.mainCamera().forwardVector())) < 0.01, "turned as the picture, was " + forward);
		});
		hearTarget(false);
		context.waitTicks(3);
		check(listener().distanceTo(cameraNow()) < 0.05, "switched off, at the camera " + cameraNow() + ", was " + listener());
		hearTarget(true);
		follow("Hamlet");
		context.waitTicks(5);
		check(listener().distanceTo(cameraNow()) < 0.05, "for a mob, at the camera " + cameraNow() + ", was " + listener());
		follow("Tester2");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(3);
		check(listener().distanceTo(cameraNow()) < 0.05, "without the ghost camera, at the player's own " + cameraNow() + ", was " + listener());
	}

	/** The camera is still, so only the change itself can send an update. */
	private void serverIsToldWhoseEars() {
		viewFar();
		join("Tester2", far.add(0, 0, 10));
		follow("Tester2");
		mode(FollowMode.LOOK_AT);
		context.waitTicks(15);
		check(sentAudio().equals("RUNNER"), "the player's ears, was " + sentAudio());
		hearTarget(false);
		context.waitTicks(15);
		check(sentAudio().equals("CAMERA"), "the camera's, was " + sentAudio());
		hearTarget(true);
		context.waitTicks(15);
		check(sentAudio().equals("RUNNER"), "the player's again, was " + sentAudio());
	}

	/** Whether the picture has each: sky hidden, night vision, and fog no further than 20 blocks. */
	private String sightEffects() {
		return context.computeOnClient(mc -> {
			//? if >=26 {
			var state = mc.gameRenderer.gameRenderState();
			var camera = state.levelRenderState.cameraRenderState;
			return "sky hidden " + camera.entityRenderState.doesMobEffectBlockSky + ", night vision " + (state.lightmapRenderState.nightVisionEffectIntensity > 0)
					+ ", fog " + (camera.fogData.environmentalEnd <= 20);
			//?} else {
			/*boolean hidden = ((ghostcam.test.client.mixin.LevelBefore261Access) mc.levelRenderer).ghostcam$skyHidden(mc.gameRenderer.getMainCamera());
			return "sky hidden " + hidden + ", night vision " + (FrameProbe.light.get(3) > 0) + ", fog " + (FrameProbe.fogEnd <= 20);
			*///?}
		});
	}

	private void sightEffectsAreTheTargets() {
		String clear = "sky hidden false, night vision false, fog false";
		viewFar();
		join("Tester2", far.add(0, 0, 10));
		follow("Tester2");
		command("effect give Tester2 blindness 60");
		context.waitTicks(30);
		check(sightEffects().equals(clear), "from outside " + clear + ", was " + sightEffects());
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		check(sightEffects().equals("sky hidden true, night vision false, fog true"), "blind, was " + sightEffects());
		command("effect clear Tester2");
		command("effect give Tester2 darkness 60");
		context.waitTicks(40);
		check(sightEffects().equals("sky hidden true, night vision false, fog true"), "dark, was " + sightEffects());
		command("effect clear Tester2");
		command("effect give Tester2 night_vision 60");
		context.waitTicks(10);
		check(sightEffects().equals("sky hidden false, night vision true, fog false"), "night vision, was " + sightEffects());
		check(context.computeOnClient(mc -> mc.player.getActiveEffects().isEmpty()), "nothing on the body");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(3);
		check(sightEffects().equals(clear), "afterwards " + clear + ", was " + sightEffects());
		// The mode outlives the target, also into the next test. The one far away is not loaded any more.
		join("Tester3", start.add(0, 0, 5));
		context.runOnClient(mc -> CameraRig.get().turnOn());
		follow("Tester3");
		mode(FollowMode.CHASE);
	}

	private static String sentAudio() {
		return PacketProbe.lastCameraUpdate().map(u -> u.audioMode().name()).orElse("nothing");
	}

	private Vec3 listener() {
		return context.computeOnClient(mc -> mc.getSoundManager().getListenerTransform().position());
	}

	private Vec3 cameraNow() {
		return context.computeOnClient(mc -> mc.gameRenderer.mainCamera().position());
	}

	private Vec3 eyesNow(String name) {
		return context.computeOnClient(mc -> entity(mc, name).orElseThrow().getEyePosition());
	}

	private void hearTarget(boolean on) {
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().with(Toggle.HEAR_TARGET, on)));
	}

	private void wheelChangesTheDistance() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		double speed = context.computeOnClient(mc -> CameraRig.get().speed());
		context.getInput().scroll(1);
		context.waitTicks(40);
		double closer = distance(camera().pos(), eyes("Hamlet"));
		context.getInput().scroll(-1);
		context.waitTicks(40);
		double back = distance(camera().pos(), eyes("Hamlet"));
		check(closer < CHASE - 0.3, "closer than " + CHASE + ", was " + closer);
		check(Math.abs(back - CHASE) < 0.05, "back at " + CHASE + ", was " + back);
		check(context.computeOnClient(mc -> CameraRig.get().speed()) == speed, "flying speed unchanged");
		mode(FollowMode.LOOK_AT);
		context.waitTicks(2);
		context.getInput().scroll(1);
		context.waitTicks(2);
		double faster = context.computeOnClient(mc -> CameraRig.get().speed());
		context.getInput().scroll(-1);
		context.waitTicks(2);
		check(faster > speed, "in look-at the wheel sets the flying speed, was " + faster);
	}

	private void wallBringsTheCameraCloser() {
		Vec3 at = start.add(0, 0, 12);
		pig("Hamlet", at);
		command("fill ~-3 ~ ~9 ~3 ~5 ~9 stone");
		waitUntil(mc -> !mc.level.getBlockState(BlockPos.containing(start.add(0, 0, 9))).isAir(), "the wall");
		follow("Hamlet");
		CameraPose pose = camera();
		double off = offCentre("Hamlet");
		command("fill ~-3 ~ ~9 ~3 ~5 ~9 air");
		double wall = Math.floor(start.z) + 10;
		check(pose.pos().z() > wall, "in front of the wall at " + wall + ", was " + pose);
		check(off < 0.5, "still in the middle, off by " + off);
	}

	private void zoneEdgeBringsTheCameraCloser() {
		viewFar();
		double edge = Math.floor(far.z) - 24;
		pig("Hamlet", new Vec3(far.x, far.y, edge + 2));
		follow("Hamlet");
		context.waitTicks(10);
		check(camera().pos().z() >= edge, "inside the edge " + edge + ", was " + camera());
		check(offCentre("Hamlet") < 0.5, "still in the middle, off by " + offCentre("Hamlet"));
		check(context.computeOnClient(mc -> GhostView.get().state().viewing().isPresent()), "still viewing");
	}

	private void lostTargetHoldsTheShot() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		context.waitTicks(5);
		command("kill @e[type=pig]");
		waitUntil(mc -> CameraRig.get().targetLost(), "lost when dead");
		CameraPose shot = camera();
		check(context.computeOnClient(mc -> entity(mc, "Hamlet").isPresent()), "before it is gone");
		context.waitTicks(40);
		check(context.computeOnClient(mc -> entity(mc, "Hamlet").isEmpty()), "the pig is gone");
		turnMouse();
		check(lost(), "still lost");
		check(camera().equals(shot), "held at " + shot + ", was " + camera());
		check(targetName().equals("Hamlet"), "still known, was " + targetName());
		context.getInput().holdKeyFor(o -> o.keyUp, 3);
		check(targetName().equals("nobody") && !lost(), "moving returns to freecam");
	}

	private void lostLookAtCanStillTurn() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		mode(FollowMode.LOOK_AT);
		context.waitTicks(20);
		command("kill @e[type=pig]");
		waitUntil(mc -> CameraRig.get().targetLost(), "lost");
		CameraPose shot = camera();
		turnMouse();
		context.getInput().holdKeyFor(o -> o.keyJump, 5);
		check(Math.abs(camera().yaw() - shot.yaw()) > 5, "turned from " + shot + ", was " + camera());
		check(camera().pos().y() > shot.pos().y() + 0.5, "flew up from " + shot + ", was " + camera());
		check(targetName().equals("Hamlet"), "still waiting for it, was " + targetName());
	}

	private void targetOutsideTheZoneIsLost() {
		viewFar();
		double edge = Math.floor(far.z) + 24;
		Vec3 inside = new Vec3(far.x, far.y, edge - 1);
		pig("Hamlet", inside);
		follow("Hamlet");
		context.waitTicks(10);
		check(!lost(), "in the zone");
		movePig("Hamlet", inside.add(0, 0, 2));
		waitUntil(mc -> CameraRig.get().targetLost(), "lost outside");
		check(context.computeOnClient(mc -> Targets.mobs("").isEmpty()), "not offered either");
		context.waitTicks(3);
		CameraPose shot = camera();
		context.waitTicks(10);
		check(camera().equals(shot), "held at " + shot + ", was " + camera());
		movePig("Hamlet", inside);
		waitUntil(mc -> !CameraRig.get().targetLost(), "found again");
		// The server still sends what is above the zone.
		movePig("Hamlet", new Vec3(inside.x, 102, inside.z));
		waitUntil(mc -> CameraRig.get().targetLost(), "lost above");
		check(context.computeOnClient(mc -> entity(mc, "Hamlet").isPresent()), "though the client knows it");
	}

	private void respawnedPlayerIsFollowedAgain() {
		join("alice", start.add(0, 0, 6));
		follow("alice");
		context.waitTicks(3);
		command("kill alice");
		waitUntil(mc -> CameraRig.get().targetLost(), "lost when dead");
		Entity old = context.computeOnClient(mc -> CameraRig.get().target().orElseThrow());
		world.getServer().runOnServer(s -> {
			ServerPlayer dead = s.getPlayerList().getPlayerByName("alice");
			dead.connection.player = s.getPlayerList().respawn(dead, false, Entity.RemovalReason.KILLED);
		});
		waitUntil(mc -> !CameraRig.get().targetLost(), "found again");
		context.waitTicks(40);
		check(context.computeOnClient(mc -> CameraRig.get().target().orElseThrow() != old), "the new entity");
		check(targetName().equals("alice"), "alice, was " + targetName());
		double distance = distance(camera().pos(), eyes("alice"));
		check(distance < CHASE + 0.05, "at her, was " + distance + " away");
	}

	private void followSendsTheTargetId() {
		viewFar();
		pig("Hamlet", far);
		int id = context.computeOnClient(mc -> entity(mc, "Hamlet").orElseThrow().getId());
		context.runOnClient(mc -> PacketProbe.clear());
		follow("Hamlet");
		context.waitTicks(5);
		var sent = PacketProbe.lastCameraUpdate().orElseThrow().followEntityId();
		check(sent.isPresent() && sent.getAsInt() == id, "id " + id + ", was " + sent);
		context.getInput().holdKeyFor(o -> o.keyJump, 5);
		context.waitTicks(3);
		check(PacketProbe.lastCameraUpdate().orElseThrow().followEntityId().isEmpty(), "none in freecam");
	}

	private void otherPlacesEndFollowing() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		context.runOnClient(mc -> CameraRig.get().enterZone(GhostView.get().state().zones().getFirst()));
		check(targetName().equals("nobody"), "entering a zone ends following, was " + targetName());
		waitUntil(mc -> GhostView.get().state().viewing().isPresent(), "viewing far");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		waitUntil(mc -> entity(mc, "Hamlet").isPresent(), "Hamlet back in sight");
		follow("Hamlet");
		context.runOnClient(mc -> CameraRig.get().turnOff());
		check(targetName().equals("nobody"), "the camera off ends following, was " + targetName());
	}

	/** Whether the last frame held it. */
	private boolean drawn(String name) {
		return context.computeOnClient(mc -> {
			Entity entity = entity(mc, name).orElseThrow();
			return FrameProbe.entities.stream().anyMatch(d -> d.type() == entity.getType() && d.at().distanceTo(entity.position()) < 0.5);
		});
	}

	private void targetIsNotDrawnInFirstPerson() {
		pig("Hamlet", start.add(0, 0, 12));
		pig("Othello", start.add(0, 0, 18));
		follow("Hamlet");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		check(!drawn("Hamlet"), "no pig around the camera");
		check(drawn("Othello"), "the other pig is drawn");
		command("kill @e[type=pig,name=Hamlet]");
		waitUntil(mc -> CameraRig.get().targetLost(), "lost when dead");
		context.waitTick();
		check(!drawn("Hamlet"), "nor a dead one");
		join("alice", start.add(0, 0, 6));
		follow("alice");
		check(!drawn("alice"), "no player around the camera");
	}

	private void otherModesDrawTheTarget() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		for (FollowMode mode : List.of(FollowMode.CHASE, FollowMode.ORBIT, FollowMode.LOOK_AT)) {
			mode(mode);
			context.waitTicks(3);
			check(drawn("Hamlet"), "drawn in " + mode);
		}
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		context.getInput().holdKeyFor(o -> o.keyDown, 10);
		context.waitTicks(3);
		String name = targetName();
		boolean drawn = drawn("Hamlet");
		// Only with a target can the mode be put back for the next test.
		follow("Hamlet");
		check(name.equals("nobody") && drawn, "drawn in freecam again");
	}

	/** The camera stays behind at the edge, so the target is no longer around it. */
	private void targetThatLeftTheZoneIsDrawn() {
		viewFar();
		Vec3 top = new Vec3(far.x, 99, far.z);
		pig("Hamlet", top);
		follow("Hamlet");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		check(!drawn("Hamlet"), "not drawn in the zone");
		movePig("Hamlet", top.add(0, 3, 10));
		waitUntil(mc -> CameraRig.get().targetLost(), "lost above");
		context.waitTicks(10);
		check(drawn("Hamlet"), "seen from the edge, camera " + camera());
	}

	/** The eased eye height belongs to one target. */
	private void newTargetInFirstPersonIsAtItsEyes() {
		join("alice", start.add(0, 0, 6));
		pig("Hamlet", start.add(0, 0, 12));
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, "Hamlet").orElseThrow()));
		context.waitTick();
		check(Math.abs(camera().pos().y() - eyes("Hamlet").y) < SAME, "at the pig's eyes " + eyes("Hamlet") + " at once, was " + camera());
	}

	/** Makes the zone "near", 3 chunks wide around the body's x, from this many chunks past the body's along z. */
	private void nearZone(int firstChunk, int lastChunk) {
		int x = SectionPos.blockToSectionCoord(start.x) * 16;
		int z = SectionPos.blockToSectionCoord(start.z) * 16;
		command("forceload add %d %d %d %d".formatted(x - 16, z + firstChunk * 16, x + 31, z + lastChunk * 16 + 15));
		world.getServer().runOnServer(s -> {
			var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "near",
					Level.OVERWORLD.identifier().toString(), Box3i.of(x - 16, -64, z + firstChunk * 16, x + 31, 100, z + lastChunk * 16 + 15));
			check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
			ZoneBroadcast.sendToAll(s);
		});
		waitUntil(mc -> GhostView.get().state().zones().size() == 2, "the zone is known");
	}

	private boolean viewing(String zone) {
		return context.computeOnClient(mc -> GhostView.get().state().viewing().filter(z -> z.id().equals(zone)).isPresent());
	}

	/** A view would hide everything outside the zone, and so the target. */
	private void chaseFromInsideAZoneKeepsATargetOutside() {
		nearZone(1, 1);
		double edge = Math.floor(start.z) - 8 + 32;
		pig("Hamlet", new Vec3(start.x, start.y, edge + 2));
		follow("Hamlet");
		mode(FollowMode.CHASE);
		context.waitTicks(40);
		check(camera().pos().z() < edge - 1, "the camera is in the zone, was " + camera());
		check(!lost() && context.computeOnClient(mc -> entity(mc, "Hamlet").isPresent()), "still in sight");
		check(offCentre("Hamlet") < 0.5, "looks at it, off by " + offCentre("Hamlet"));
		check(!viewing("near"), "no view was opened");
		context.runOnClient(mc -> CameraRig.get().unfollow());
		waitUntil(mc -> GhostView.get().state().viewing().isPresent(), "a view once the user flies there");
	}

	/** Also where the camera could go on because the body's own surroundings begin. */
	private void chaseStaysInTheZoneOfItsTarget() {
		int reach = context.computeOnClient(mc -> mc.options.getEffectiveRenderDistance());
		nearZone(reach + 1, reach + 2);
		double edge = Math.floor(start.z) - 8 + (reach + 1) * 16;
		Vec3 at = new Vec3(start.x, start.y, edge + 2);
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(at.x, at.y + 5, at.z + 5), 0, 0));
		});
		waitUntil(mc -> GhostView.get().state().viewing().isPresent() && hasChunkAt(mc, at), "viewing near");
		pig("Hamlet", at);
		follow("Hamlet");
		mode(FollowMode.CHASE);
		context.waitTicks(20);
		check(camera().pos().z() >= edge, "inside the edge " + edge + ", was " + camera());
		check(viewing("near") && !lost(), "still viewing");
	}

	/** Minecraft draws no hands in third person, a setting that the camera leaves alone. */
	private void handsAreDrawnAfterThirdPerson() {
		join("alice", start.add(0, 0, 6));
		hold("alice", Items.DIAMOND_SWORD, Items.SHIELD);
		context.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		try {
			follow("alice");
			mode(FollowMode.FIRST_PERSON);
			context.waitTicks(30);
			check(handItems().equals(List.of(Items.DIAMOND_SWORD, Items.SHIELD)), "hers, were " + hands());
			check(context.computeOnClient(mc -> mc.options.getCameraType()) == CameraType.THIRD_PERSON_BACK, "the setting is left alone");
			follow("alice");
			mode(FollowMode.CHASE);
			context.runOnClient(mc -> CameraRig.get().turnOff());
			context.waitTicks(3);
			check(hands().isEmpty(), "none for the body in third person, were " + hands());
		} finally {
			context.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
	}

	/** Minecraft draws no hands for a spectator, sends the picture of a map only to who holds it, and the fire is hers, not the body's. */
	private void spectatorSeesHandsMapAndFire() {
		int reach = context.computeOnClient(mc -> mc.options.getEffectiveRenderDistance());
		nearZone(reach + 1, reach + 2);
		Vec3 at = new Vec3(start.x, start.y, Math.floor(start.z) + 8 + (reach + 1) * 16);
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(at.x, at.y + 5, at.z + 5), 0, 0));
		});
		waitUntil(mc -> GhostView.get().state().viewing().isPresent() && hasChunkAt(mc, at), "viewing near");
		join("alice", at);
		command("gamemode spectator @a[name=!alice]");
		hold("alice", Items.DIAMOND_SWORD, Items.SHIELD);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		check(handItems().equals(List.of(Items.DIAMOND_SWORD, Items.SHIELD)), "both, were " + hands());
		as("alice", p -> p.setItemInHand(InteractionHand.MAIN_HAND, MapItem.create(p.level(), 0, 0, (byte) 0, false, false)));
		waitUntil(mc -> FrameProbe.mapKnown, "the picture of her map");
		check(!context.computeOnClient(mc -> FrameProbe.fireDrawn), "no fire yet");
		as("alice", p -> {
			p.addEffect(new MobEffectInstance(MobEffects.FIRE_RESISTANCE, 1200));
			p.setRemainingFireTicks(400);
		});
		waitUntil(mc -> FrameProbe.fireDrawn, "her fire");
		mode(FollowMode.CHASE);
		context.waitTicks(3);
		check(!context.computeOnClient(mc -> FrameProbe.fireDrawn), "no fire over a chase");
	}

	private void glideKeepsLookingAtTheTarget() {
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		context.waitTicks(10);
		Vec3 to = start.add(10, 6, 12);
		context.runOnClient(mc -> {
			ClientTestKit.glide(true);
			CameraRig.get().goTo(new Saved(1, Level.OVERWORLD.identifier().toString(),
					new Camera("1", "side", new Pos(to.x, to.y, to.z), 0, -60, null, CameraKind.LOOK_AT_TARGET)));
		});
		double worst = 0;
		boolean onTheWay = false;
		for (int i = 0; i < 40; i++) {
			context.waitTick();
			worst = Math.max(worst, offCentre("Hamlet"));
			double left = distance(camera().pos(), to);
			onTheWay |= left > 2 && left < 8;
		}
		check(onTheWay, "it glides");
		check(distance(camera().pos(), to) < SAME, "arrived, was " + camera());
		// Turning lags 0.1 s behind, here at up to 11 blocks a second and 7 blocks away.
		check(worst < 15, "looks at the pig all the way, was off by " + worst);
	}

	private void changedItemShowsAtOnceWhenFollowedAgain() {
		join("alice", start.add(0, 0, 6));
		hold("alice", Items.DIAMOND_SWORD, Items.AIR);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		context.runOnClient(mc -> CameraRig.get().unfollow());
		hold("alice", Items.STICK, Items.AIR);
		//? if >=26.3 {
		var again = new PlayerRenderState();
		context.runOnClient(mc -> {
			CameraRig.get().follow(entity(mc, "alice").orElseThrow());
			CameraRig.get().extractHands(mc.getDeltaTracker(), again);
		});
		var hands = again.firstPersonHandsAndItems;
		check(hands.mainHandItem.is(Items.STICK) && hands.mainHandHeight == 1, "the stick at once, was " + hands.mainHandItem);
		//?} else {
		/*context.runOnClient(mc -> {
			CameraRig.get().follow(entity(mc, "alice").orElseThrow());
			var hand = CameraRig.get().hands().drawn(CameraRig.get().handsOf(), InteractionHand.MAIN_HAND, 1);
			check(hand.item().is(Items.STICK) && hand.lowered() == 0, "the stick at once, was " + hand);
		});
		*///?}
	}

	/** A screen lets go of every key, and Minecraft presses those still held again when it closes. */
	private void openingAScreenKeepsTheTarget() {
		pig("Hamlet", start.add(0, 0, 12));
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.getInput().holdKey(o -> o.keyUp);
		context.waitTicks(3);
		follow("Hamlet");
		press(InputConstants.KEY_J);
		check(context.computeOnClient(mc -> mc.gui.screen() instanceof PickerScreen && !mc.options.keyUp.isDown()), "a screen, and the key is let go");
		press(InputConstants.KEY_ESCAPE);
		check(context.computeOnClient(mc -> mc.gui.screen() == null && mc.options.keyUp.isDown()), "the key is down again");
		String afterScreen = targetName();
		context.getInput().releaseKey(o -> o.keyUp);
		context.waitTicks(3);
		check(afterScreen.equals("Hamlet"), "still followed, was " + afterScreen);
		context.getInput().holdKeyFor(o -> o.keyUp, 3);
		check(targetName().equals("nobody"), "a new press returns to freecam, was " + targetName());
	}

	private void sneakingTargetLowersTheCamera() {
		join("alice", start.add(0, 0, 6));
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		double standing = camera().pos().y();
		check(Math.abs(standing - eyes("alice").y) < SAME, "at her eyes, was " + camera());
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayerByName("alice").setPose(Pose.CROUCHING));
		waitUntil(mc -> CameraRig.get().pose().pos().y() < standing - SAME, "lower");
		double sinking = camera().pos().y();
		context.waitTicks(20);
		double sneaking = camera().pos().y();
		check(Math.abs(sneaking - eyes("alice").y) < 0.01 && sneaking < standing - 0.3, "at her sneaking eyes, was " + sneaking + " from " + standing);
		check(sinking > sneaking + 0.02, "sinks and does not jump, was at " + sinking + " between " + standing + " and " + sneaking);
	}

	/** Minecraft sends a head in steps of 1.4 degrees; the server's own message is exact. */
	private void firstPersonShowsTheExactView() {
		viewFar();
		join("alice", far);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		as("alice", p -> {
			p.setYRot(33.37f);
			p.setXRot(-12.34f);
		});
		context.waitTicks(30);
		check(Math.abs(camera().yaw() - 33.37) < SAME && Math.abs(camera().pitch() + 12.34) < SAME, "alice's exact look, was " + camera());
		check(Math.abs(camera().pos().y() - eyes("alice").y) < SAME, "at her eyes, was " + camera());
		context.runOnClient(mc -> CameraRig.get().nextMode());
		context.waitTicks(5);
		check(camera().pos().y() > eyes("alice").y + 0.2 || context.computeOnClient(mc -> CameraRig.get().mode()) != FollowMode.CHASE, "other modes are not at the eyes");
	}

	private void firstPersonOutsideZonesUsesWhatMinecraftSends() {
		join("alice", start.add(0, 0, 6));
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		as("alice", p -> {
			p.setYRot(33.37f);
			p.setXRot(-12.34f);
		});
		context.waitTicks(30);
		check(Math.abs(camera().yaw() - 33.37) < 1.5 && Math.abs(camera().pitch() + 12.34) < 1.5, "alice's look, was " + camera());
	}

	/** Runs on the server's side of a joined player. Nobody ticks those, so what they hold is sent by a tick by hand. */
	private void as(String name, Consumer<ServerPlayer> action) {
		world.getServer().runOnServer(s -> {
			ServerPlayer player = s.getPlayerList().getPlayerByName(name);
			action.accept(player);
			player.doTick();
		});
	}

	private void hold(String name, Item main, Item off) {
		as(name, p -> {
			p.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(main));
			p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(off));
		});
		waitUntil(mc -> entity(mc, name).orElseThrow() instanceof LivingEntity e && e.getMainHandItem().is(main) && e.getOffhandItem().is(off), name + " holds " + main);
	}

	private List<FrameProbe.Hand> hands() {
		return context.computeOnClient(mc -> List.copyOf(FrameProbe.hands));
	}

	private List<Item> handItems() {
		return hands().stream().map(FrameProbe.Hand::item).toList();
	}

	private void heldItemsOfTheTargetAreDrawn() {
		command("item replace entity @a weapon.mainhand with stone");
		join("alice", start.add(0, 0, 6));
		hold("alice", Items.DIAMOND_SWORD, Items.SHIELD);
		follow("alice");
		context.waitTicks(3);
		check(hands().isEmpty(), "none in a chase, were " + hands());
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		check(handItems().equals(List.of(Items.DIAMOND_SWORD, Items.SHIELD)), "hers, were " + hands());
		check(hands().stream().allMatch(h -> h.lowered() < 0.01 && h.swing() == 0), "held up and still, were " + hands());
		MapId id = new MapId(12345);
		as("alice", p -> {
			ItemStack map = new ItemStack(Items.FILLED_MAP);
			map.set(DataComponents.MAP_ID, id);
			p.setItemInHand(InteractionHand.MAIN_HAND, map);
		});
		context.waitTicks(30);
		check(handItems().getFirst() == Items.FILLED_MAP, "a map, were " + hands());
		check(!context.computeOnClient(mc -> FrameProbe.mapKnown), "without a picture, as only its owner is sent that");
		context.runOnClient(mc -> mc.level.overrideMapData(id, MapItemSavedData.createForClient((byte) 0, false, Level.OVERWORLD)));
		context.waitTicks(2);
		check(context.computeOnClient(mc -> FrameProbe.mapKnown), "with the picture once it is known");
		as("alice", p -> p.setHealth(0));
		waitUntil(mc -> CameraRig.get().targetLost(), "lost when dead");
		context.waitTicks(2);
		check(hands().isEmpty(), "none when dead, were " + hands());
	}

	private void newItemOfTheTargetComesUp() {
		join("alice", start.add(0, 0, 6));
		hold("alice", Items.DIAMOND_SWORD, Items.AIR);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		hold("alice", Items.STICK, Items.AIR);
		boolean swordGoesDown = false;
		boolean stickComesUp = false;
		for (int i = 0; i < 30; i++) {
			var main = hands().getFirst();
			swordGoesDown |= main.item() == Items.DIAMOND_SWORD && main.lowered() > 0.1;
			stickComesUp |= main.item() == Items.STICK && main.lowered() > 0.1 && main.lowered() < 0.95;
			context.waitTick();
		}
		check(swordGoesDown, "the sword goes down first");
		check(stickComesUp, "the stick comes up");
		check(hands().getFirst().item() == Items.STICK && hands().getFirst().lowered() < 0.01, "the stick is up, was " + hands());
	}

	private void targetSwingsAndDrawsItsBow() {
		join("alice", start.add(0, 0, 6));
		hold("alice", Items.BOW, Items.TORCH);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		check(handItems().equals(List.of(Items.BOW, Items.TORCH)), "both hands, were " + hands());
		as("alice", p -> p.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, false));
		boolean swung = false;
		for (int i = 0; i < 10; i++) {
			context.waitTick();
			swung |= hands().getLast().swing() > 0 && hands().getFirst().swing() == 0;
		}
		check(swung, "the off hand swings");
		as("alice", p -> p.startUsingItem(InteractionHand.MAIN_HAND));
		waitUntil(mc -> FrameProbe.useTicksLeft > 0, "draws the bow");
		context.waitTicks(2);
		check(handItems().equals(List.of(Items.BOW)), "the bow alone, were " + hands());
	}

	private void nextTargetShowsItsOwnItem() {
		join("alice", start.add(0, 0, 6));
		join("bob", start.add(3, 0, 6));
		hold("alice", Items.DIAMOND_SWORD, Items.AIR);
		hold("bob", Items.STICK, Items.AIR);
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(30);
		//? if >=26.3 {
		var next = new PlayerRenderState();
		// A frame can come before the next tick.
		context.runOnClient(mc -> {
			CameraRig.get().follow(entity(mc, "bob").orElseThrow());
			CameraRig.get().extractHands(mc.getDeltaTracker(), next);
		});
		var hands = next.firstPersonHandsAndItems;
		check(hands.mainHandItem.is(Items.STICK) && hands.mainHandHeight == 1, "his at once, was " + hands.mainHandItem);
		//?} else {
		/*context.runOnClient(mc -> {
			CameraRig.get().follow(entity(mc, "bob").orElseThrow());
			var hand = CameraRig.get().hands().drawn(CameraRig.get().handsOf(), InteractionHand.MAIN_HAND, 1);
			check(hand.item().is(Items.STICK) && hand.lowered() == 0, "his at once, was " + hand);
		});
		*///?}
	}

	private void noHandsWithoutAPlayerTarget() {
		command("item replace entity @a weapon.mainhand with stone");
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.waitTicks(3);
		check(hands().isEmpty(), "none in freecam, were " + hands());
		pig("Hamlet", start.add(0, 0, 12));
		follow("Hamlet");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		check(hands().isEmpty(), "none on a pig, were " + hands());
		context.runOnClient(mc -> CameraRig.get().turnOff());
		context.waitTicks(30);
		check(handItems().contains(Items.STONE), "the body's own again, were " + hands());
	}

	private void burningBodyDoesNotShow() {
		join("alice", start.add(0, 0, 6));
		command("effect give @a fire_resistance 60");
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().setRemainingFireTicks(400));
		waitUntil(mc -> FrameProbe.bodyOverlay, "the body sees fire");
		follow("alice");
		mode(FollowMode.FIRST_PERSON);
		context.waitTicks(3);
		boolean fire = context.computeOnClient(mc -> FrameProbe.bodyOverlay);
		boolean ready = context.computeOnClient(mc -> FrameProbe.handsReady);
		world.getServer().runOnServer(s -> s.getPlayerList().getPlayers().getFirst().clearFire());
		command("effect clear @a");
		waitUntil(mc -> !mc.player.isOnFire(), "the fire is out");
		check(ready && !fire, "her hands without the fire of the body");
	}
}
