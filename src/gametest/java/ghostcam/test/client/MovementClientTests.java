package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import com.mojang.datafixers.util.Pair;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.director.Shot;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** The director films a player who does not walk: one who flies, swims, crawls, rides, or is suddenly elsewhere. */
public class MovementClientTests extends DirectorStage {
	/** The director chooses again after so many ticks, so that one test sees several shots. */
	private static final int CUTS = 30;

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
			kit.test("flyerStaysInThePicture", this::flyerStaysInThePicture, this::reset);
			kit.test("diveStaysInThePicture", this::diveStaysInThePicture, this::reset);
			kit.test("swimmerStaysInThePicture", this::swimmerStaysInThePicture, this::reset);
			kit.test("crawlerStaysInThePicture", this::crawlerStaysInThePicture, this::reset);
			kit.test("riderIsShownWithTheHorse", this::riderIsShownWithTheHorse, this::reset);
			kit.test("sleeperStaysInThePicture", this::sleeperStaysInThePicture, this::reset);
			kit.test("pearlIsFollowedAtOnce", this::pearlIsFollowedAtOnce, this::reset);
			kit.test("whoComesBackThroughAPortalIsFilmedAgain", this::whoComesBackThroughAPortalIsFilmedAgain, this::reset);
			kit.test("invisiblePlayerIsShown", this::invisiblePlayerIsShown, this::reset);
		});
		kit.finish();
	}

	/** How long at a time something was wrong with the picture. */
	private final class Watch implements Runnable {
		private final int[] now = new int[3];
		private final int[] most = new int[3];
		private int ticks;
		private int eyes;
		private int cuts;
		private int inBlocks;
		private double far;
		private Shot before;
		private final StringBuilder shots = new StringBuilder();

		@Override
		public void run() {
			Shot shot = shot();
			boolean inEyes = shot.kind() == Shot.Kind.FIRST_PERSON;
			CameraPose at = camera();
			if (++ticks % CUTS == 0) {
				int seed = ticks / CUTS;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(seed)));
			}
			eyes += inEyes ? 1 : 0;
			if (!shot.equals(before)) {
				cuts++;
				shots.append(shot.kind()).append('@').append(ticks).append(' ');
				before = shot;
			}
			far = Math.max(far, nearHer());
			inBlocks += context.computeOnClient(mc -> mc.level.getBlockState(BlockPos.containing(at.pos().x(), at.pos().y(), at.pos().z())).isSolidRender()) ? 1 : 0;
			count(0, !inEyes && !visible("alice"));
			count(1, !inEyes && offCentre("alice") > 40);
			count(2, !inEyes && nearHer() > 24);
		}

		private void count(int what, boolean wrong) {
			now[what] = wrong ? now[what] + 1 : 0;
			most[what] = Math.max(most[what], now[what]);
		}

		private void good() {
			check(most[0] < 15 && most[1] < 10 && most[2] < 20 && inBlocks == 0, "a picture of her, was " + this);
			check(eyes < ticks / 2, "mostly from outside, was " + this);
		}

		@Override
		public String toString() {
			return "%d ticks, unseen for %d, out of the picture for %d, far off for %d, at most %.1f away, %d in blocks, %d through her eyes, %d shots: %s".formatted(ticks, most[0], most[1], most[2], far, inBlocks, eyes, cuts, shots);
		}
	}

	private void alice(Consumer<ServerPlayer> what) {
		world.getServer().runOnServer(s -> what.accept(s.getPlayerList().getPlayerByName("alice")));
	}

	/** To this place, seen from the start, in one tick. */
	private void go(Vec3 to, float yaw, float pitch) {
		Vec3 at = start.add(to);
		alice(p -> {
			p.snapTo(at.x, at.y, at.z, yaw, pitch);
			p.setYHeadRot(yaw);
			p.setOnGround(false);
		});
		context.waitTick();
	}

	private static float yaw(Vec3 way) {
		return (float) Math.toDegrees(Math.atan2(-way.x, way.z));
	}

	private void glides() {
		alice(p -> {
			var elytra = new ItemStack(Items.ELYTRA);
			p.setItemSlot(EquipmentSlot.CHEST, elytra);
			p.level().getServer().getPlayerList().getPlayers().getFirst().connection.send(new ClientboundSetEquipmentPacket(p.getId(), List.of(Pair.of(EquipmentSlot.CHEST, elytra))));
			p.startFallFlying();
			p.setPose(Pose.FALL_FLYING);
		});
		poses(Pose.FALL_FLYING);
		check(context.computeOnClient(mc -> ((LivingEntity) entity(mc, "alice").orElseThrow()).isFallFlying()), "she glides");
	}

	private void poses(Pose pose) {
		waitUntil(mc -> entity(mc, "alice").orElseThrow().getPose() == pose, "she is " + pose);
	}

	/** In curves, up and down, at 25 blocks a second. */
	private void flyerStaysInThePicture() {
		join("alice", start.add(0, 12, 20));
		film("alice");
		glides();
		var watch = new Watch();
		Vec3 last = new Vec3(0, 12, 20);
		for (int i = 1; i <= 240; i++) {
			double round = i * 1.25 / 20;
			Vec3 at = new Vec3(20 * Math.sin(round), 12 + 5 * Math.sin(i / 14.0), 20 * Math.cos(round));
			Vec3 way = at.subtract(last);
			go(at, yaw(way), (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
			last = at;
			watch.run();
		}
		context.takeScreenshot("movement-flyer");
		watch.good();
	}

	/** Steeply down from a height, close over the ground and up again. */
	private void diveStaysInThePicture() {
		join("alice", start.add(0, 40, -30));
		film("alice");
		glides();
		var watch = new Watch();
		Vec3 last = new Vec3(0, 40, -30);
		for (int i = 1; i <= 80; i++) {
			double z = -30 + i;
			Vec3 at = new Vec3(0, 2 + 38 * Math.pow(z / 30, 2), z);
			Vec3 way = at.subtract(last);
			go(at, 0, (float) -Math.toDegrees(Math.atan2(way.y, way.horizontalDistance())));
			last = at;
			watch.run();
		}
		watch.good();
	}

	private void swimmerStaysInThePicture() {
		String all = box(-6, 0, 2, 6, 7, 40);
		command("fill " + all + "stone");
		command("fill " + box(-5, 1, 3, 5, 6, 39) + "water");
		try {
			join("alice", start.add(0, 5, 6));
			alice(p -> {
				p.setSwimming(true);
				p.setPose(Pose.SWIMMING);
			});
			poses(Pose.SWIMMING);
			film("alice");
			var watch = new Watch();
			for (int i = 1; i <= 160; i++) {
				double round = i * 0.28 / 4;
				// Down to the bottom and up to the surface.
				go(new Vec3(3 * Math.sin(round), 4 + 2.4 * Math.cos(i / 20.0), 6 + i * 0.17), yaw(new Vec3(Math.cos(round), 0, 0.8)), 0);
				watch.run();
				if (i == 60) {
					context.takeScreenshot("movement-swimmer");
				}
			}
			watch.good();
		} finally {
			command("fill " + all + "air");
		}
	}

	/** Through a tunnel one block high between two rooms. */
	private void crawlerStaysInThePicture() {
		String all = box(-4, 0, 0, 4, 4, 34);
		command("fill " + all + "stone");
		command("fill " + box(-3, 0, 1, 3, 2, 9) + "air");
		command("fill " + box(0, 0, 10, 0, 0, 22) + "air");
		command("fill " + box(-3, 0, 23, 3, 2, 33) + "air");
		try {
			join("alice", start.add(0, 0, 3));
			film("alice");
			var watch = new Watch();
			walk(new Vec3(0, 0, 3), new Vec3(0, 0, 9), 0.2, watch);
			alice(p -> p.setPose(Pose.SWIMMING));
			walk(new Vec3(0, 0, 9), new Vec3(0, 0, 23.5), 0.1, watch);
			alice(p -> p.setPose(Pose.STANDING));
			walk(new Vec3(0, 0, 23.5), new Vec3(0, 0, 30), 0.2, watch);
			// In there is no room for a camera but in her eyes.
			check(watch.most[0] < 15 && watch.most[1] < 10 && watch.inBlocks == 0, "a picture of her, was " + watch);
		} finally {
			command("fill " + all + "air");
		}
	}

	/** At a gallop, which is faster than a player can run. */
	private void riderIsShownWithTheHorse() {
		join("alice", start.add(0, 0, 4));
		summon("horse", "Star", start.add(0, 0, 4), 0);
		command("ride alice mount @e[type=horse,limit=1]");
		waitUntil(mc -> entity(mc, "alice").orElseThrow().isPassenger(), "she rides");
		film("alice");
		var watch = new Watch();
		int[] without = {0};
		for (int i = 1; i <= 200; i++) {
			double round = i * 0.6 / 14;
			Vec3 at = start.add(14 * Math.sin(round), 0, 18 - 14 * Math.cos(round));
			float yaw = yaw(new Vec3(Math.cos(round), 0, Math.sin(round)));
			world.getServer().runOnServer(s -> {
				ServerPlayer alice = s.getPlayerList().getPlayerByName("alice");
				Entity horse = alice.getVehicle();
				horse.snapTo(at.x, at.y, at.z, yaw, 0);
				horse.setYHeadRot(yaw);
				horse.setYBodyRot(yaw);
				alice.setYRot(yaw);
				alice.setYHeadRot(yaw);
			});
			context.waitTick();
			watch.run();
			if (i % 20 == 0 && shot().kind() != Shot.Kind.FIRST_PERSON && !drawn("Star")) {
				without[0]++;
			}
		}
		context.takeScreenshot("movement-rider");
		watch.good();
		check(without[0] == 0, "never without the horse, was " + without[0] + " times");
	}

	private void sleeperStaysInThePicture() {
		String all = box(-4, 0, 3, 4, 5, 13);
		command("fill " + all + "stone hollow");
		command("setblock " + box(0, 1, 9, 0, 1, 9).replaceAll("^(\\S+ \\S+ \\S+) .*", "$1") + " red_bed[facing=south,part=head]");
		command("setblock " + box(0, 1, 8, 0, 1, 8).replaceAll("^(\\S+ \\S+ \\S+) .*", "$1") + " red_bed[facing=south,part=foot]");
		try {
			join("alice", start.add(0, 1, 5));
			film("alice");
			alice(p -> p.startSleeping(BlockPos.containing(start.add(0, 1, 9))));
			var watch = new Watch();
			for (int i = 0; i < 160; i++) {
				context.waitTick();
				watch.run();
			}
			context.takeScreenshot("movement-sleeper");
			watch.good();
		} finally {
			command("fill " + all + "air");
		}
	}

	/** Into another room, thirty blocks away. */
	private void pearlIsFollowedAtOnce() {
		command("fill " + box(-6, 0, 20, 6, 6, 20) + "stone");
		try {
			join("alice", start.add(0, 0, 4));
			film("alice");
			walk(new Vec3(0, 0, 4), new Vec3(0, 0, 12), 0.25, () -> { });
			Vec3 there = start.add(3, 0, 42);
			alice(p -> p.teleportTo(p.level(), there.x, there.y, there.z, Set.of(), 0, 0, true));
			waitUntil(mc -> entity(mc, "alice").orElseThrow().position().distanceTo(there) < 1, "she is there");
			int late = 0;
			for (int i = 0; i < 60; i++) {
				context.waitTick();
				if (shot().kind() != Shot.Kind.FIRST_PERSON && (!visible("alice") || offCentre("alice") > 40 || nearHer() > 16)) {
					late = i + 1;
				}
			}
			context.takeScreenshot("movement-pearl");
			check(late < 6, "the camera is there too, was " + late + " ticks late, " + shot());
		} finally {
			command("fill " + box(-6, 0, 20, 6, 6, 20) + "air");
		}
	}

	private void whoComesBackThroughAPortalIsFilmedAgain() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		context.waitTicks(20);
		UUID her = context.computeOnClient(mc -> entity(mc, "alice").orElseThrow().getUUID());
		alice(p -> {
			ServerLevel nether = p.level().getServer().getLevel(Level.NETHER);
			p.teleportTo(nether, 0, 100, 0, Set.of(), 0, 0, true);
		});
		waitUntil(mc -> entity(mc, "alice").isEmpty(), "she is gone");
		context.waitTicks(60);
		check(on(), "the director waits");
		Vec3 back = start.add(4, 0, 12);
		alice(p -> p.teleportTo(p.level().getServer().overworld(), back.x, back.y, back.z, Set.of(), 0, 0, true));
		waitUntil(mc -> entity(mc, "alice").isPresent(), "she is back");
		int late = 0;
		for (int i = 0; i < 100; i++) {
			context.waitTick();
			boolean filmed = context.computeOnClient(mc -> CameraRig.get().target().filter(t -> t.getUUID().equals(her)).isPresent() && !CameraRig.get().targetLost() && AutoDirector.get().shot().isPresent());
			if (!filmed || shot().kind() != Shot.Kind.FIRST_PERSON && offCentre("alice") > 40) {
				late = i + 1;
			}
		}
		check(on() && late < 20, "she is filmed again, was " + late + " ticks late");
	}

	private void invisiblePlayerIsShown() {
		join("alice", start.add(0, 0, 8));
		film("alice");
		command("effect give alice invisibility 60 0 true");
		waitUntil(mc -> entity(mc, "alice").orElseThrow().isInvisible(), "she cannot be seen");
		context.waitTicks(5);
		context.takeScreenshot("movement-invisible");
		check(drawn("alice") && context.computeOnClient(mc -> FrameProbe.seeThrough), "she is drawn, though one can see through her");
	}
}
