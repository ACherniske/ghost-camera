package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.Keys;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.geom.Pos;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.TestInput;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** What keys and mouse do with the camera on, pressed as a player presses them. */
public class InputClientTests implements FabricClientGameTest {
	private static final List<Function<Options, KeyMapping>> HELD = List.of(o -> o.keyUp, o -> o.keyDown, o -> o.keyLeft, o -> o.keyRight,
			o -> o.keyJump, o -> o.keyShift, o -> o.keySprint, o -> o.keyUse, o -> o.keyAttack);

	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	private TestInput input;
	/** Where every test starts: on the ground, looking along +z. */
	private Vec3 start;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		input = context.getInput();
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			start = Vec3.atBottomCenterOf(context.computeOnClient(mc -> mc.player.blockPosition()));
			world.getServer().runCommand("gamemode survival @a");
			reset();
			kit.test("toggleKeyTurnsTheCameraOnAndOff", this::toggleKeyTurnsTheCameraOnAndOff, this::reset);
			kit.test("holdingTheToggleKeyDoesNotFlicker", this::holdingTheToggleKeyDoesNotFlicker, this::reset);
			kit.test("toggleKeyIsFreeAndNamed", this::toggleKeyIsFreeAndNamed, this::reset);
			kit.test("forwardKeyFliesTheCamera", this::forwardKeyFliesTheCamera, this::reset);
			kit.test("everyMovementKeyFliesItsWay", this::everyMovementKeyFliesItsWay, this::reset);
			kit.test("sprintKeyFliesFaster", this::sprintKeyFliesFaster, this::reset);
			kit.test("jumpsAndSwitchingOnForgetMotion", this::jumpsAndSwitchingOnForgetMotion, this::reset);
			kit.test("mouseTurnsTheCameraNotTheBody", this::mouseTurnsTheCameraNotTheBody, this::reset);
			kit.test("scrollChangesSpeedNotTheSlot", this::scrollChangesSpeedNotTheSlot, this::reset);
			kit.test("attackAndUseDoNothing", this::attackAndUseDoNothing, this::reset);
			kit.test("nothingIsTargeted", this::nothingIsTargeted, this::reset);
			kit.test("dropAndSwapDoNothing", this::dropAndSwapDoNothing, this::reset);
			kit.test("chatStillOpens", this::chatStillOpens, this::reset);
			kit.test("heldKeysAreReleasedForTheBody", this::heldKeysAreReleasedForTheBody, this::reset);
			kit.test("heldJumpStopsAtTheGround", this::heldJumpStopsAtTheGround, this::reset);
			kit.test("blockBreakingStops", this::blockBreakingStops, this::reset);
			kit.test("drawnBowDoesNotShoot", this::drawnBowDoesNotShoot, this::reset);
			kit.test("offHandShieldStaysUp", this::offHandShieldStaysUp, this::reset);
			kit.test("turningOffLetsGoOfTheKeys", this::turningOffLetsGoOfTheKeys, this::reset);
			kit.test("toggledKeysDoNotComeBack", this::toggledKeysDoNotComeBack, this::reset);
			kit.test("keysWorkAsBeforeWithTheCameraOff", this::keysWorkAsBeforeWithTheCameraOff, this::reset);
		});
		kit.finish();
	}

	private void reset() {
		HELD.forEach(input::releaseKey);
		input.releaseKey(Keys.TOGGLE);
		context.runOnClient(mc -> {
			CameraRig.get().turnOff();
			mc.gui.setScreen(null);
			mc.options.setCameraType(CameraType.FIRST_PERSON);
			mc.options.toggleCrouch().set(false);
			mc.options.toggleSprint().set(false);
			KeyMapping.releaseAll();
			mc.player.getInventory().setSelectedSlot(0);
		});
		command("clear @a");
		command("kill @e[type=!player]");
		command("fill ~-3 ~ ~-3 ~3 ~3 ~3 air");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		context.waitTicks(5);
	}

	/** Runs at the start position, whatever happened to the body. */
	private void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	private void give(String slot, String item) {
		command("item replace entity @a " + slot + " with " + item);
		context.waitTicks(3);
	}

	private void turnOn() {
		context.runOnClient(mc -> CameraRig.get().turnOn());
		context.waitTicks(2);
	}

	private void turnOff() {
		context.runOnClient(mc -> CameraRig.get().turnOff());
	}

	private boolean active() {
		return context.computeOnClient(mc -> CameraRig.get().active());
	}

	private CameraPose pose() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	private Vec3 camera() {
		Pos pos = pose().pos();
		return new Vec3(pos.x(), pos.y(), pos.z());
	}

	private Vec3 body() {
		return context.computeOnClient(mc -> mc.player.position());
	}

	private <T> T onServer(Function<ServerPlayer, T> question) {
		return world.getServer().computeOnServer(s -> question.apply(s.getPlayerList().getPlayers().getFirst()));
	}

	private void checkBodyStays(int ticks) {
		Vec3 here = body();
		Vec3 there = onServer(ServerPlayer::position);
		context.waitTicks(ticks);
		check(body().distanceTo(here) < 1e-3, "body stays at " + here + ", was " + body());
		Vec3 now = onServer(ServerPlayer::position);
		check(now.distanceTo(there) < 1e-3, "body on the server stays at " + there + ", was " + now);
	}

	private void toggleKeyTurnsTheCameraOnAndOff() {
		input.pressKey(Keys.TOGGLE);
		check(active(), "camera on after one press");
		context.waitTicks(3);
		input.pressKey(Keys.TOGGLE);
		check(!active(), "camera off after the next press");
	}

	/** A held key repeats, and Minecraft counts every repeat as a press. */
	private void repeatToggle(boolean on) {
		for (int i = 0; i < 5; i++) {
			context.runOnClient(mc -> {
				var key = KeyMappingHelper.getBoundKeyOf(Keys.TOGGLE);
				KeyMapping.set(key, true);
				KeyMapping.click(key);
			});
			context.waitTick();
			check(active() == on, "camera " + (on ? "on" : "off") + " at repeat " + i);
		}
	}

	private void holdingTheToggleKeyDoesNotFlicker() {
		input.holdKey(Keys.TOGGLE);
		context.waitTicks(3);
		repeatToggle(true);
		input.releaseKey(Keys.TOGGLE);
		context.waitTicks(3);
		input.holdKey(Keys.TOGGLE);
		context.waitTicks(3);
		repeatToggle(false);
	}

	private static boolean named(String key) {
		return !I18n.get(key).equals(key);
	}

	private void toggleKeyIsFreeAndNamed() {
		context.runOnClient(mc -> {
			var clashes = Arrays.stream(mc.options.keyMappings)
					// Only pressed together with F3.
					.filter(k -> k != Keys.TOGGLE && k != mc.options.keyDebugDebugOptions && k.getDefaultKey().equals(Keys.TOGGLE.getDefaultKey()))
					.map(KeyMapping::getName).toList();
			check(clashes.isEmpty(), "no other key on F6, was " + clashes);
			check(Arrays.asList(mc.options.keyMappings).contains(Keys.TOGGLE), "listed in Controls");
			check(named(Keys.TOGGLE.getName()), "the key has a name");
			check(named(Keys.TOGGLE.getCategory().id().toLanguageKey("key.category")), "the category has a name");
		});
	}

	private void forwardKeyFliesTheCamera() {
		turnOn();
		Vec3 from = camera();
		Vec3 body = body();
		input.holdKeyFor(o -> o.keyUp, 10);
		Vec3 moved = camera().subtract(from);
		check(moved.z > 2 && Math.abs(moved.x) < 1e-3 && Math.abs(moved.y) < 1e-3, "camera flies along +z, moved " + moved);
		check(body().distanceTo(body) < 1e-3, "body stays at " + body + ", was " + body());
	}

	private Vec3 flown(Function<Options, KeyMapping> key) {
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(start.x, start.y + 5, start.z), 0, 0)));
		Vec3 from = camera();
		input.holdKeyFor(key, 10);
		return camera().subtract(from);
	}

	private void everyMovementKeyFliesItsWay() {
		turnOn();
		Vec3 body = body();
		check(flown(o -> o.keyDown).z < -2, "back flies back");
		check(flown(o -> o.keyLeft).x > 2, "left flies left");
		check(flown(o -> o.keyRight).x < -2, "right flies right");
		check(flown(o -> o.keyJump).y > 2, "jump flies up");
		check(flown(o -> o.keyShift).y < -2, "sneak flies down");
		check(body().distanceTo(body) < 1e-3, "body stays at " + body + ", was " + body());
		check(!onServer(ServerPlayer::isShiftKeyDown), "body does not sneak");
	}

	private void sprintKeyFliesFaster() {
		turnOn();
		double normal = flown(o -> o.keyUp).z;
		input.holdKey(o -> o.keySprint);
		double fast = flown(o -> o.keyUp).z;
		check(normal > 2 && fast > 2 * normal, "sprint flies faster than " + normal + ", was " + fast);
	}

	private void jumpsAndSwitchingOnForgetMotion() {
		turnOn();
		input.holdKey(o -> o.keyUp);
		context.waitTicks(10);
		input.releaseKey(o -> o.keyUp);
		context.runOnClient(mc -> CameraRig.get().setPose(new CameraPose(new Pos(0, 100, 0), 0, 0)));
		context.waitTicks(5);
		check(camera().distanceTo(new Vec3(0, 100, 0)) < 1e-3, "no drift after a jump, was at " + camera());
		input.holdKey(o -> o.keyUp);
		context.waitTicks(10);
		turnOff();
		input.releaseKey(o -> o.keyUp);
		context.waitTicks(2);
		turnOn();
		Vec3 eyes = context.computeOnClient(mc -> mc.player.getEyePosition());
		context.waitTicks(5);
		check(camera().distanceTo(eyes) < 1e-3, "no drift after switching on, was " + camera() + " for " + eyes);
	}

	private void mouseTurnsTheCameraNotTheBody() {
		// Minecraft ignores the first move after it takes the mouse.
		input.moveCursor(1, 1);
		context.waitTicks(2);
		context.runOnClient(mc -> mc.player.snapTo(mc.player.position(), 0, 0));
		input.moveCursor(60, 30);
		context.waitTicks(2);
		float yaw = context.computeOnClient(mc -> mc.player.getYRot());
		float pitch = context.computeOnClient(mc -> mc.player.getXRot());
		check(yaw > 1 && pitch > 1, "the mouse turns the body first, was " + yaw + "/" + pitch);
		turnOn();
		input.moveCursor(60, 30);
		context.waitTicks(2);
		CameraPose pose = pose();
		check(Math.abs(pose.yaw() - 2 * yaw) < 0.01 && Math.abs(pose.pitch() - 2 * pitch) < 0.01,
				"camera turns as far as the body did (" + yaw + "/" + pitch + "), was " + pose);
		context.runOnClient(mc -> check(mc.player.getYRot() == yaw && mc.player.getXRot() == pitch, "body looks the same way"));
	}

	private int slot() {
		return context.computeOnClient(mc -> mc.player.getInventory().getSelectedSlot());
	}

	private double speed() {
		return context.computeOnClient(mc -> CameraRig.get().speed());
	}

	private void scrollChangesSpeedNotTheSlot() {
		turnOn();
		double before = speed();
		input.scroll(1);
		context.waitTick();
		check(speed() > before, "scrolling up is faster than " + before + ", was " + speed());
		check(slot() == 0, "same slot, was " + slot());
		input.scroll(-1);
		context.waitTick();
		check(Math.abs(speed() - before) < 1e-6, "scrolling back restores " + before + ", was " + speed());
		check(slot() == 0, "same slot, was " + slot());
	}

	/** A dirt block in front of the eyes, one a player digs out by hand in under two seconds. */
	private BlockPos blockInFront(String block) {
		command("setblock ~ ~1 ~2 " + block);
		context.waitTicks(3);
		return BlockPos.containing(start.add(0, 1, 2));
	}

	private boolean isAir(BlockPos pos) {
		return onServer(p -> p.level().getBlockState(pos).isAir());
	}

	private void attackAndUseDoNothing() {
		BlockPos block = blockInFront("dirt");
		give("weapon.mainhand", "stone");
		turnOn();
		context.runOnClient(mc -> PacketProbe.clear());
		input.holdKeyFor(o -> o.keyAttack, 40);
		input.holdKeyFor(o -> o.keyUse, 10);
		input.pressKey(o -> o.keyPickItem);
		context.waitTicks(3);
		List<String> sent = context.computeOnClient(mc -> PacketProbe.actions());
		check(sent.isEmpty(), "no action packets, were " + sent);
		check(!isAir(block), "block is still there");
		turnOff();
		context.waitTicks(5);
		check(context.computeOnClient(mc -> PacketProbe.actions()).isEmpty(), "nothing is made up for afterwards");
	}

	private void nothingIsTargeted() {
		blockInFront("stone");
		context.runOnClient(mc -> check(mc.hitResult.getType() == HitResult.Type.BLOCK, "the body targets the block first"));
		turnOn();
		context.runOnClient(mc -> check(mc.hitResult.getType() == HitResult.Type.MISS, "camera targets nothing, was " + mc.hitResult.getType()));
		command("summon cow ~ ~ ~2");
		command("setblock ~ ~1 ~2 air");
		context.waitTicks(3);
		context.runOnClient(mc -> check(mc.hitResult.getType() == HitResult.Type.MISS && mc.crosshairPickEntity == null, "no mob either"));
	}

	private void dropAndSwapDoNothing() {
		give("weapon.mainhand", "stick");
		turnOn();
		input.pressKey(o -> o.keyDrop);
		input.pressKey(o -> o.keySwapOffhand);
		input.pressKey(o -> o.keyHotbarSlots[4]);
		input.pressKey(o -> o.keyTogglePerspective);
		input.pressKey(o -> o.keyInventory);
		context.waitTicks(3);
		checkNothingDropped("with the camera on");
		turnOff();
		context.waitTicks(3);
		checkNothingDropped("after it is off");
	}

	private void checkNothingDropped(String when) {
		check(onServer(p -> p.getMainHandItem().is(Items.STICK)), "stick still in the hand " + when);
		check(slot() == 0, "same slot " + when);
		context.runOnClient(mc -> {
			check(mc.gui.screen() == null, "no inventory screen " + when);
			check(mc.options.getCameraType() == CameraType.FIRST_PERSON, "same perspective " + when);
		});
	}

	private void chatStillOpens() {
		turnOn();
		input.pressKey(o -> o.keyChat);
		context.waitTick();
		context.runOnClient(mc -> check(mc.gui.screen() instanceof ChatScreen, "chat open, was " + mc.gui.screen()));
		check(active(), "camera still on");
	}

	private void heldKeysAreReleasedForTheBody() {
		give("weapon.mainhand", "golden_apple");
		input.holdKey(o -> o.keyUp);
		input.holdKey(o -> o.keyLeft);
		input.holdKey(o -> o.keyUse);
		context.waitTicks(8);
		check(onServer(ServerPlayer::isUsingItem), "eating first");
		check(body().z > start.z + 0.05 && body().x > start.x + 0.05, "walking first");
		turnOn();
		context.waitTicks(10);
		check(!onServer(ServerPlayer::isUsingItem), "not eating any more on the server");
		check(!context.computeOnClient(mc -> mc.player.isUsingItem()), "nor on the client");
		checkBodyStays(40);
		check(onServer(p -> p.getMainHandItem().is(Items.GOLDEN_APPLE)), "apple not eaten");
		check(slot() == 0 && onServer(p -> p.getInventory().getSelectedSlot()) == 0, "same slot");
		input.releaseKey(o -> o.keyUp);
		input.releaseKey(o -> o.keyLeft);
		input.releaseKey(o -> o.keyUse);
		turnOff();
		// The server hears now where the body came to rest.
		context.waitTicks(3);
		checkBodyStays(10);
		check(onServer(ServerPlayer::position).distanceTo(body()) < 1e-3, "client and server agree on the body");
	}

	private void heldJumpStopsAtTheGround() {
		input.holdKey(o -> o.keySprint);
		input.holdKey(o -> o.keyUp);
		input.holdKey(o -> o.keyJump);
		context.waitTicks(5);
		check(context.computeOnClient(mc -> mc.player.isSprinting()), "sprinting first");
		turnOn();
		context.waitTicks(20);
		Vec3 here = body();
		for (int i = 0; i < 20; i++) {
			context.waitTick();
			check(body().distanceTo(here) < 1e-3, "body stays on the ground at " + here + ", was " + body());
		}
		check(!context.computeOnClient(mc -> mc.player.isSprinting()) && !onServer(ServerPlayer::isSprinting), "not sprinting any more");
	}

	private void blockBreakingStops() {
		BlockPos block = blockInFront("stone");
		input.holdKey(o -> o.keyAttack);
		context.waitTicks(10);
		check(context.computeOnClient(mc -> mc.gameMode.isDestroying()), "digging first");
		turnOn();
		check(!context.computeOnClient(mc -> mc.gameMode.isDestroying()), "not digging any more");
		context.waitTicks(20);
		check(!isAir(block), "block is still there");
	}

	private void drawnBowDoesNotShoot() {
		give("weapon.mainhand", "bow");
		give("container.9", "arrow 5");
		input.holdKey(o -> o.keyUse);
		context.waitTicks(25);
		check(onServer(ServerPlayer::isUsingItem), "bow drawn first");
		turnOn();
		context.waitTicks(3);
		check(!onServer(ServerPlayer::isUsingItem), "bow let down");
		int arrows = onServer(p -> p.level().getEntitiesOfClass(AbstractArrow.class, p.getBoundingBox().inflate(100)).size());
		check(arrows == 0, "no arrow in the air");
		check(onServer(p -> p.getInventory().countItem(Items.ARROW)) == 5, "all arrows kept");
		check(slot() == 0 && onServer(p -> p.getInventory().getSelectedSlot()) == 0, "same slot");
	}

	private void offHandShieldStaysUp() {
		give("weapon.offhand", "shield");
		input.holdKey(o -> o.keyUse);
		context.waitTicks(10);
		check(onServer(ServerPlayer::isUsingItem), "shield up first");
		turnOn();
		input.releaseKey(o -> o.keyUse);
		context.waitTicks(10);
		check(onServer(ServerPlayer::isUsingItem), "shield still up");
		check(context.computeOnClient(mc -> mc.player.isUsingItem()), "also on the client");
		turnOff();
		context.waitTicks(3);
		check(!onServer(ServerPlayer::isUsingItem), "shield down after the camera");
	}

	private void turningOffLetsGoOfTheKeys() {
		give("weapon.mainhand", "golden_apple");
		turnOn();
		input.holdKey(o -> o.keyUp);
		input.holdKey(o -> o.keyUse);
		context.waitTicks(5);
		input.pressKey(Keys.TOGGLE);
		check(!active(), "camera off");
		checkBodyStays(10);
		check(!onServer(ServerPlayer::isUsingItem), "not eating");
		input.releaseKey(o -> o.keyUp);
		Vec3 here = body();
		input.holdKeyFor(o -> o.keyUp, 10);
		check(body().z > here.z + 0.5, "pressing the key again walks");
	}

	private void toggledKeysDoNotComeBack() {
		context.runOnClient(mc -> {
			mc.options.toggleCrouch().set(true);
			mc.options.toggleSprint().set(true);
		});
		turnOn();
		input.pressKey(o -> o.keyShift);
		input.pressKey(o -> o.keySprint);
		check(toggled().equals(List.of(true, true)), "sneak and sprint are toggled first");
		turnOff();
		check(toggled().equals(List.of(false, false)), "both off with the camera, were " + toggled());
		context.waitTick();
		context.setScreen(() -> new ChatScreen("", false));
		context.setScreen(() -> null);
		context.waitTick();
		check(toggled().equals(List.of(false, false)), "both stay off after chat, were " + toggled());
	}

	/** Sneak and sprint. */
	private List<Boolean> toggled() {
		return context.computeOnClient(mc -> List.of(mc.options.keyShift.isDown(), mc.options.keySprint.isDown()));
	}

	private void keysWorkAsBeforeWithTheCameraOff() {
		turnOn();
		turnOff();
		context.waitTicks(2);
		give("weapon.mainhand", "stick");
		input.scroll(-1);
		context.waitTick();
		check(slot() == 1, "scrolling changes the slot, was " + slot());
		input.pressKey(o -> o.keyHotbarSlots[0]);
		check(slot() == 0, "number keys change the slot, was " + slot());
		input.pressKey(o -> o.keyDrop);
		context.waitTicks(3);
		check(onServer(p -> p.getMainHandItem().isEmpty()), "stick dropped");
		BlockPos block = blockInFront("dirt");
		input.holdKeyFor(o -> o.keyAttack, 40);
		check(isAir(block), "block dug out");
		Vec3 here = body();
		input.holdKeyFor(o -> o.keyUp, 10);
		check(body().z > here.z + 0.5, "body walks, moved " + body().subtract(here));
	}
}
