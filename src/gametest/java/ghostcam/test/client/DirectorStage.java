package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.authlib.GameProfile;
import com.mojang.blaze3d.platform.InputConstants;
import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.camera.SettingsFile;
import ghostcam.client.director.AutoDirector;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.FollowMode;
import ghostcam.core.director.Shot;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import io.netty.channel.embedded.EmbeddedChannel;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** A flat world with players and mobs for the director to film. */
abstract class DirectorStage implements FabricClientGameTest {
	ClientGameTestContext context;
	TestSingleplayerContext world;
	Vec3 start;

	void reset() {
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

	void command(String command) {
		world.getServer().runCommand("execute positioned %.3f %.3f %.3f run %s".formatted(start.x, start.y, start.z, command));
	}

	void waitUntil(Predicate<Minecraft> what, String expected) {
		for (int i = 0; i < 200; i++) {
			if (context.computeOnClient(what::test)) {
				return;
			}
			context.waitTick();
		}
		check(false, expected + ", was " + context.computeOnClient(mc -> AutoDirector.get().shot()));
	}

	static Optional<Entity> entity(Minecraft mc, String name) {
		for (Entity entity : mc.level.entitiesForRendering()) {
			if (entity.getName().getString().equals(name)) {
				return Optional.of(entity);
			}
		}
		return Optional.empty();
	}

	void summon(String type, String name, Vec3 at, int yaw) {
		command("summon %s %.3f %.3f %.3f {CustomName:\"%s\",NoAI:1b,PersistenceRequired:1b,Rotation:[%df,0f]}".formatted(type, at.x, at.y, at.z, name, yaw));
		waitUntil(mc -> entity(mc, name).isPresent(), name + " in sight");
	}

	void join(String name, Vec3 at) {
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

	void film(String name) {
		context.runOnClient(mc -> CameraRig.get().follow(entity(mc, name).orElseThrow()));
		press(InputConstants.KEY_G);
		check(on(), "the director is on");
	}

	void press(int key) {
		context.getInput().pressKey(key);
		context.waitTicks(2);
	}

	boolean on() {
		return context.computeOnClient(mc -> AutoDirector.get().on());
	}

	String subject() {
		return context.computeOnClient(mc -> AutoDirector.get().subject().map(e -> e.getName().getString()).orElse("nobody"));
	}

	String followed() {
		return context.computeOnClient(mc -> CameraRig.get().target().map(e -> e.getName().getString()).orElse("nobody"));
	}

	CameraPose camera() {
		return context.computeOnClient(mc -> CameraRig.get().pose());
	}

	/** Shows this shot, as if the director had picked it. */
	void direct(Shot shot, String name, Camera camera) {
		context.runOnClient(mc -> CameraRig.get().direct(shot, entity(mc, name).orElseThrow(), camera, null));
		context.waitTicks(3);
	}

	/** Degrees between where the camera looks and where the eyes are. */
	double offCentre(String name) {
		return context.computeOnClient(mc -> {
			CameraPose pose = CameraRig.get().pose();
			Vec3 to = entity(mc, name).orElseThrow().getEyePosition().subtract(pose.pos().x(), pose.pos().y(), pose.pos().z()).normalize();
			return Math.toDegrees(Math.acos(Math.clamp(Vec3.directionFromRotation(pose.pitch(), pose.yaw()).dot(to), -1, 1)));
		});
	}

	Shot.Kind kind() {
		return context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow().kind());
	}

	Shot shot() {
		return context.computeOnClient(mc -> AutoDirector.get().shot().orElseThrow());
	}

	/** Moves alice to this place, seen from the start, in small steps, and looks at each. */
	void walk(Vec3 from, Vec3 to, double step, Runnable each) {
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

	String box(int x, int y, int z, int toX, int toY, int toZ) {
		int sx = (int) Math.floor(start.x);
		int sy = (int) start.y;
		int sz = (int) Math.floor(start.z);
		return "%d %d %d %d %d %d ".formatted(sx + x, sy + y, sz + z, sx + toX, sy + toY, sz + toZ);
	}

	void motion(double motion) {
		context.runOnClient(mc -> SettingsFile.get().set(SettingsFile.get().settings().withCameraMotion(motion)));
	}

	/** As the other, but the director goes on filming, and so knows how long the target has stood. */
	boolean picksOn(Shot.Kind kind, int times) {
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

	/** The first number of {@code new Random(1)}, {@code new Random(2)} and so on is nearly the same. */
	static Random random(int number) {
		return new Random(number * 1_000_003L);
	}

	/** Whether a point this far to the right of the middle of her chest is in sight. */
	boolean inSight(String name, double right) {
		return context.computeOnClient(mc -> {
			Pos at = CameraRig.get().pose().pos();
			Vec3 from = new Vec3(at.x(), at.y(), at.z());
			Vec3 chest = entity(mc, name).orElseThrow().getEyePosition().add(0, -0.4, 0);
			Vec3 side = chest.subtract(from).multiply(1, 0, 1).normalize().yRot((float) -Math.PI / 2).scale(right);
			return mc.level.clip(new ClipContext(from, chest.add(side), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS;
		});
	}

	boolean visible(String name) {
		return context.computeOnClient(mc -> {
			Pos at = CameraRig.get().pose().pos();
			return mc.level.clip(new ClipContext(new Vec3(at.x(), at.y(), at.z()), entity(mc, name).orElseThrow().getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, mc.player))
					.getType() == HitResult.Type.MISS;
		});
	}

	/** What the camera makes of who it follows, for the message of a test that fails now and then. */
	String state(String name) {
		return context.computeOnClient(mc -> {
			CameraRig rig = CameraRig.get();
			return rig.pose() + " of " + entity(mc, name).map(Entity::getEyePosition).orElse(null) + ", lost " + rig.lost() + ", shown " + rig.shown() + ", for the last " + mc.getDeltaTracker().getRealtimeDeltaTicks() + " ticks";
		});
	}

	double nearHer() {
		Pos at = camera().pos();
		return context.computeOnClient(mc -> entity(mc, "alice").orElseThrow().getEyePosition().distanceTo(new Vec3(at.x(), at.y(), at.z())));
	}

	boolean drawn(String name) {
		context.waitTicks(2);
		return context.computeOnClient(mc -> {
			Entity entity = entity(mc, name).orElseThrow();
			return FrameProbe.entities.stream().anyMatch(d -> d.type() == entity.getType() && d.at().distanceTo(entity.position()) < 0.5);
		});
	}
}
