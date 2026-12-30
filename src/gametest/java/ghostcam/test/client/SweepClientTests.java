package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.director.AutoDirector;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.director.Shot;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.stream.DoubleStream;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.PlayerRideable;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Vex;
import net.minecraft.world.entity.monster.illager.Evoker;
import net.minecraft.world.entity.monster.illager.SpellcasterIllager;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.vehicle.VehicleEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Not what somebody thought of, but all there is: every block, mob, effect, vehicle and kind of damage of the game. */
public class SweepClientTests extends DirectorStage {
	private static final Logger LOGGER = LoggerFactory.getLogger("ghostcam-sweep");
	/** The director chooses again after so many ticks. */
	private static final int CUTS = 30;
	/** All of them take a quarter of an hour. Without -PsweepAll it is only one in so many. */
	private static final int EACH = Boolean.getBoolean("ghostcam.sweepAll") ? 1 : 8;

	/** What went wrong with which of them. */
	private final Map<String, String> wrong = new LinkedHashMap<>();
	private int cases;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			start = context.computeOnClient(mc -> mc.player.position());
			command("gamerule spawn_mobs false");
			command("gamerule mob_griefing false");
			command("gamerule fire_spread_radius_around_player 0");
			command("difficulty normal");
			// Whoever has the camera is no prey.
			command("gamemode creative @a");
			command("time set midnight");
			reset();
			kit.test("everyBlockLeavesHerInThePicture", this::everyBlockLeavesHerInThePicture, this::reset);
			kit.test("everyMobThatHurtsIsSeenComing", this::everyMobThatHurtsIsSeenComing, this::reset);
			kit.test("mobsOutOfSightAreNoDanger", this::mobsOutOfSightAreNoDanger, this::reset);
			kit.test("hiddenEvokerIsNoDangerButItsVexesAre", this::hiddenEvokerIsNoDangerButItsVexesAre, this::reset);
			kit.test("everyEffectLeavesHerInThePicture", this::everyEffectLeavesHerInThePicture, this::reset);
			kit.test("everyVehicleLeavesHerInThePicture", this::everyVehicleLeavesHerInThePicture, this::reset);
			kit.test("everyThingAlongTheWayLeavesHerInThePicture", this::everyThingAlongTheWayLeavesHerInThePicture, this::reset);
			kit.test("everySizeOfHerIsFilmed", this::everySizeOfHerIsFilmed, this::reset);
			kit.test("everyDeathIsFilmed", this::everyDeathIsFilmed, this::reset);
		});
		kit.finish();
	}

	private void alice(Consumer<ServerPlayer> what) {
		world.getServer().runOnServer(s -> what.accept(s.getPlayerList().getPlayerByName("alice")));
	}

	private void all(int count) {
		wrong.forEach((name, what) -> LOGGER.warn("SWEEP {}: {}", name, what));
		String list = String.join("; ", wrong.entrySet().stream().map(e -> e.getKey() + ": " + e.getValue()).toList());
		int bad = wrong.size();
		wrong.clear();
		int looked = (cases + EACH - 1) / EACH;
		cases = 0;
		LOGGER.info("SWEEP {} of {} looked at", looked, count);
		check(count > 10 && bad == 0, "all " + looked + " well filmed, but " + bad + " are not: " + list);
	}

	/** One of them must not end the others. */
	private void each(String name, Runnable what) {
		if (cases++ % EACH != 0) {
			return;
		}
		try {
			what.run();
		} catch (AssertionError | RuntimeException e) {
			wrong.put(name, e.toString());
		}
	}

	/** How long at a time something was wrong with the picture. */
	private final class Watch {
		private int ticks;
		private int unseen;
		private int unseenMost;
		private int out;
		private int outMost;
		private int inside;
		private final StringBuilder shots = new StringBuilder();
		private Shot before;

		void tick() {
			if (++ticks % CUTS == 0) {
				int seed = ticks / CUTS;
				context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(seed)));
			}
			Shot shot = shot();
			if (!shot.equals(before)) {
				shots.append(shot.kind()).append('@').append(ticks).append(' ');
				before = shot;
			}
			boolean ofHer = switch (shot.kind()) {
				case FIRST_PERSON, HUNTER, MONSTER, SURPRISE, HAND -> false;
				default -> true;
			};
			unseen = ofHer && hidden() ? unseen + 1 : 0;
			unseenMost = Math.max(unseenMost, unseen);
			out = ofHer && offCentre("alice") > 40 ? out + 1 : 0;
			outMost = Math.max(outMost, out);
			CameraPose at = camera();
			inside += shot.kind() != Shot.Kind.FIRST_PERSON && context.computeOnClient(mc -> {
				var pos = BlockPos.containing(at.pos().x(), at.pos().y(), at.pos().z());
				var state = mc.level.getBlockState(pos);
				Vec3 in = new Vec3(at.pos().x() - pos.getX(), at.pos().y() - pos.getY(), at.pos().z() - pos.getZ());
				return state.getShape(mc.level, pos).toAabbs().stream().anyMatch(b -> b.contains(in));
			}) ? 1 : 0;
		}

		/** Whether anything that is drawn is before both her eyes and her chest, small things too. */
		private boolean hidden() {
			return context.computeOnClient(mc -> {
				CameraPose pose = CameraRig.get().pose();
				Vec3 from = new Vec3(pose.pos().x(), pose.pos().y(), pose.pos().z());
				Entity her = entity(mc, "alice").orElse(null);
				if (her == null) {
					return false;
				}
				for (double down : new double[] {0, her.getBbHeight() * 0.25, her.getBbHeight() * 0.5}) {
					if (mc.level.clip(new ClipContext(from, her.getEyePosition().add(0, -down, 0), ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player)).getType() == HitResult.Type.MISS) {
						return false;
					}
				}
				return true;
			});
		}

		void judge(String name, int unseenAllowed, int insideAllowed) {
			if (unseenMost > unseenAllowed || outMost > 12 || inside > insideAllowed) {
				wrong.put(name, "of %d ticks unseen for %d, out of the picture for %d, camera inside for %d, %s".formatted(ticks, unseenMost, outMost, inside, shots));
			}
		}
	}

	private void go(Vec3 to, float yaw) {
		Vec3 at = start.add(to);
		alice(p -> {
			p.snapTo(at.x, at.y, at.z, yaw, 0);
			p.setYHeadRot(yaw);
			p.setOnGround(true);
			p.setHealth(p.getMaxHealth());
		});
		context.waitTick();
	}

	/** One block for each shape there is: as it hangs from a ceiling, stands beside the way, and stands in it. */
	private void everyBlockLeavesHerInThePicture() {
		Map<String, String> shapes = new LinkedHashMap<>();
		context.runOnClient(mc -> BuiltInRegistries.BLOCK.forEach(block -> {
			var state = block.defaultBlockState();
			var level = EmptyBlockGetter.INSTANCE;
			var shape = state.getShape(level, BlockPos.ZERO);
			if (!shape.isEmpty() && !state.isSolidRender()) {
				String kind = rough(shape.bounds()) + " " + state.getCollisionShape(level, BlockPos.ZERO).isEmpty() + " " + state.getVisualShape(level, BlockPos.ZERO, CollisionContext.empty()).isEmpty();
				shapes.putIfAbsent(kind, BuiltInRegistries.BLOCK.getKey(block).toString());
			}
		}));
		LOGGER.info("SWEEP blocks {}", shapes.values());
		join("alice", start.add(0, 0, 2));
		film("alice");
		int count = 0;
		for (String block : shapes.values()) {
			for (String how : List.of("hangs", "beside", "across")) {
				count++;
				each(block + " " + how, () -> {
					String area = box(-6, 0, -8, 6, 4, 36);
					command("fill " + area + "air strict");
					if (how.equals("hangs")) {
						command("fill " + box(-3, 3, -8, 3, 3, 36) + "stone strict");
						for (int z = 4; z < 32; z += 3) {
							command("fill " + box(-1, 2, z, 1, 2, z) + block + " strict");
						}
					} else if (how.equals("beside")) {
						command("fill " + box(-4, 0, -4, -1, 2, 32) + block + " strict");
						command("fill " + box(1, 0, -4, 4, 2, 32) + block + " strict");
					} else {
						for (int z = 6; z < 32; z += 8) {
							command("fill " + box(-4, 0, z, 4, 2, z) + block + " strict");
							// She goes through it, or through a doorway in it.
							if (blocksTheWay(block)) {
								command("fill " + box(0, 0, z, 0, 2, z) + "air strict");
							}
						}
					}
					var watch = new Watch();
					go(new Vec3(0, 0, -7), 0);
					context.waitTicks(3);
					again();
					for (int i = 0; i < 85; i++) {
						// She walks in from outside, so there is a way for the camera to follow.
						go(new Vec3(0, 0, i * 0.25 - 7), 0);
						if (i >= 25) {
							watch.tick();
						}
					}
					// Past a thing across the way, or onto a path between plants higher than her, it takes the camera a moment.
					watch.judge(block + " " + how, how.equals("across") ? 25 : how.equals("beside") ? 20 : 12, how.equals("across") ? 12 : how.equals("beside") ? 10 : 3);
				});
			}
		}
		command("fill " + box(-6, 0, -8, 6, 4, 36) + "air strict");
		all(count);
	}

	private static boolean blocksTheWay(String block) {
		return !BuiltInRegistries.BLOCK.getValue(Identifier.parse(block)).defaultBlockState().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty();
	}

	/** To a quarter of a block: finer differences look the same. */
	private static String rough(AABB b) {
		return DoubleStream.of(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ).mapToObj(d -> "" + Math.round(d * 4)).toList().toString();
	}

	private List<String> mobs(boolean onlyWhoHurts) {
		var names = new ArrayList<String>();
		world.getServer().runOnServer(s -> BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
			var entity = type.create(s.overworld(), EntitySpawnReason.COMMAND);
			if (entity instanceof Mob mob && (!onlyWhoHurts || mob instanceof Enemy || mob instanceof NeutralMob || mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE))) {
				names.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
			}
			if (entity != null) {
				entity.discard();
			}
		}));
		return names;
	}

	private void tank() {
		command("fill " + box(-9, 0, -9, 9, 9, 13) + "stone");
		command("fill " + box(-8, 1, -8, 8, 8, 12) + "water");
	}

	private void noTank() {
		command("fill " + box(-9, 0, -9, 9, 9, 13) + "air strict");
	}

	private void remove(String name) {
		world.getServer().runOnServer(s -> {
			var left = new ArrayList<Entity>();
			s.overworld().getAllEntities().forEach(e -> {
				if (!(e instanceof ServerPlayer)) {
					left.add(e);
				}
			});
			left.forEach(Entity::discard);
		});
		context.waitTicks(3);
	}

	/** With all it does by itself: whoever hurts her was known as a danger, and a shot of it shows it. */
	private void everyMobThatHurtsIsSeenComing() {
		var names = mobs(true);
		LOGGER.info("SWEEP mobs {}", names);
		join("alice", start.add(0, 1, 0));
		film("alice");
		int count = 0;
		for (boolean water : new boolean[] {false, true}) {
			if (water) {
				tank();
			}
			for (String name : names) {
				boolean swims = name.contains("guardian") || name.contains("drowned") || name.contains("nautilus") || name.contains("dolphin");
				if (water != swims) {
					continue;
				}
				count++;
				each(name, () -> attack(name, water));
			}
		}
		noTank();
		all(count);
	}

	private void attack(String name, boolean water) {
		var watch = new Watch();
		double y = water ? 3 : 0;
		int[] seen = {0, 0, 0, 0};
		String[] by = {""};
		int[] id = {0};
		alice(p -> {
			var mob = (Mob) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(name)).create(p.level(), EntitySpawnReason.COMMAND);
			mob.snapTo(start.x, start.y + y, start.z + 9, 180, 0);
			mob.finalizeSpawn((ServerLevelAccessor) p.level(), p.level().getCurrentDifficultyAt(mob.blockPosition()), EntitySpawnReason.COMMAND, null);
			mob.setPersistenceRequired();
			p.level().addFreshEntity(mob);
			if (mob instanceof NeutralMob neutral) {
				neutral.setTarget(p);
				neutral.startPersistentAngerTimer();
			}
			mob.setTarget(p);
			id[0] = mob.getId();
		});
		// A shot of the last mob would go on.
		context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(0)));
		for (int i = 0; i < 160; i++) {
			double round = i * 0.03;
			go(new Vec3(3 * Math.sin(round), y, 3 * Math.cos(round) - 3), (float) Math.toDegrees(-round) + 270);
			watch.tick();
			boolean[] now = {false};
			alice(p -> {
				var source = p.getLastDamageSource();
				if (p.hurtTime > 0 && source != null && source.getEntity() != null) {
					now[0] = true;
					by[0] = source.typeHolder().getRegisteredName();
				}
				// Nobody plays her, so no time goes by for this.
				p.hurtTime = 0;
				if (p.level().getEntity(id[0]) instanceof Mob mob && mob.getTarget() == null) {
					mob.setTarget(p);
				}
			});
			boolean known = context.computeOnClient(mc -> AutoDirector.get().hunter().filter(h -> h.getId() == id[0]).isPresent());
			seen[2] += known ? 1 : 0;
			// Before the first hit, not because of it.
			if (now[0] && seen[0]++ == 0 && seen[2] == 0) {
				seen[1] = i + 1;
			}
			seen[3] = Math.max(seen[3], context.computeOnClient(mc -> {
				var kind = AutoDirector.get().shot().map(Shot::kind).orElse(null);
				var mob = mc.level.getEntity(id[0]);
				if (mob == null || kind != Shot.Kind.MONSTER) {
					return 0;
				}
				CameraPose pose = CameraRig.get().pose();
				Vec3 to = mob.getBoundingBox().getCenter().subtract(pose.pos().x(), pose.pos().y(), pose.pos().z()).normalize();
				return (int) Math.toDegrees(Math.acos(Math.clamp(Vec3.directionFromRotation(pose.pitch(), pose.yaw()).dot(to), -1, 1)));
			}));
		}
		watch.judge(name, 15, 3);
		if (seen[1] > 0) {
			wrong.merge(name, "hurt her by " + by[0] + " after " + seen[1] + " ticks and was not known before", (a, b) -> a + ", " + b);
		}
		if (seen[3] > 45) {
			wrong.merge(name, "its own shot does not show it, " + seen[3] + " degrees off", (a, b) -> a + ", " + b);
		}
		LOGGER.info("SWEEP {} hits {} known for {} of 160: {}", name, seen[0], seen[2], watch.shots);
		remove(name);
	}

	/** Every mob, wide awake and after her, but shut in behind a wall, under the floor, above the ceiling, or in the rock beside her; and one nobody can see. */
	private void mobsOutOfSightAreNoDanger() {
		// Below the flat world there is no room for the floor.
		int up = 12;
		String all = box(-14, 0, -14, 14, up + 14, 14);
		join("alice", start.add(0, up, 0));
		film("alice");
		int count = 0;
		Map<String, int[]> rooms = new LinkedHashMap<>();
		rooms.put("behind the wall", new int[] {0, up, 7});
		rooms.put("under the floor", new int[] {0, up - 7, 0});
		rooms.put("above the ceiling", new int[] {0, up + 6, 0});
		rooms.put("in the rock", new int[] {7, up, 7});
		try {
			command("fill " + box(-14, 0, -14, 14, up - 1, 14) + "stone");
			command("fill " + box(-14, up, -14, 14, up + 14, 14) + "stone");
			command("fill " + box(-3, up, -3, 3, up + 3, 3) + "air");
			for (int[] room : rooms.values()) {
				command("fill " + box(room[0] - 2, room[1], room[2] - 2, room[0] + 2, room[1] + 4, room[2] + 2) + "air");
			}
			for (String name : mobs(true)) {
				for (var room : rooms.entrySet()) {
					count++;
					String which = name + " " + room.getKey();
					each(which, () -> outOfSight(which, name, room.getValue(), up, false));
				}
				count++;
				each(name + " unseen", () -> outOfSight(name + " unseen", name, new int[] {2, up, 2}, up, true));
			}
		} finally {
			command("fill " + all + "air strict");
		}
		all(count);
	}

	private void outOfSight(String which, String name, int[] room, int up, boolean invisible) {
		int[] id = {0};
		alice(p -> {
			var mob = (Mob) BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(name)).create(p.level(), EntitySpawnReason.COMMAND);
			mob.snapTo(Math.floor(start.x) + room[0] + 0.5, start.y + room[1], Math.floor(start.z) + room[2] + 0.5, 180, 0);
			mob.setYHeadRot(180);
			mob.setPersistenceRequired();
			mob.setNoAi(invisible);
			mob.setInvisible(invisible);
			p.level().addFreshEntity(mob);
			id[0] = mob.getId();
		});
		int known = 0;
		int filmed = 0;
		int hidden = 0;
		for (int i = 0; i < 40; i++) {
			go(new Vec3(Math.sin(i * 0.1), up, 0), 0);
			alice(p -> {
				if (p.level().getEntity(id[0]) instanceof Mob mob) {
					mob.setTarget(p);
					mob.setAggressive(true);
					mob.setInvisible(invisible);
				}
			});
			int[] now = context.computeOnClient(mc -> {
				Entity mob = mc.level.getEntity(id[0]);
				Entity her = entity(mc, "alice").orElseThrow();
				if (mob == null) {
					return new int[3];
				}
				boolean clear = mc.level.clip(new ClipContext(mob.getEyePosition(), her.getEyePosition(), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, her)).getType() == HitResult.Type.MISS;
				boolean is = AutoDirector.get().hunter().filter(h -> h == mob).isPresent();
				boolean ofIt = AutoDirector.get().shot().map(Shot::kind).filter(k -> k == Shot.Kind.MONSTER || k == Shot.Kind.HUNTER || k == Shot.Kind.SURPRISE || k == Shot.Kind.PURSUIT).isPresent();
				return new int[] {invisible || !clear ? 1 : 0, is ? 1 : 0, is && ofIt ? 1 : 0};
			});
			// Some get out, as vexes and endermen do. Then they are a danger.
			hidden = now[0] == 1 ? hidden + 1 : -60;
			known += hidden > 2 ? now[1] : 0;
			filmed += hidden > 2 ? now[2] : 0;
		}
		if (known > 0) {
			wrong.put(which, "a danger for " + known + " of 40 ticks, filmed for " + filmed);
		}
		remove(name);
	}

	/** As in Decked Out 2: it is shut in by the walls and only there to send vexes, which come out through them. */
	private void hiddenEvokerIsNoDangerButItsVexesAre() {
		join("alice", start.add(0, 0, 0));
		film("alice");
		String rock = box(-4, 0, 5, 4, 6, 12);
		command("fill " + rock + "stone");
		command("fill " + box(0, 1, 8, 0, 2, 8) + "air");
		try {
			command("summon evoker %.3f %.3f %.3f {CustomName:\"Evoker\",PersistenceRequired:1b,Rotation:[180f,0f]}".formatted(Math.floor(start.x) + 0.5, start.y + 1, Math.floor(start.z) + 8.5));
			waitUntil(mc -> entity(mc, "Evoker").isPresent(), "an evoker in the rock");
			int evoker = 0;
			int vex = 0;
			int cast = 0;
			int pictures = 0;
			for (int i = 0; i < 400; i++) {
				double round = i * 0.03;
				go(new Vec3(3 * Math.sin(round), 0, 3 * Math.cos(round) - 5), (float) Math.toDegrees(-round) + 270);
				alice(p -> {
					// It knows of her, although it does not see her.
					for (Entity e : p.level().getAllEntities()) {
						if (e instanceof Mob mob) {
							mob.setTarget(p);
						}
					}
				});
				if (i % CUTS == 0) {
					int seed = i / CUTS;
					context.runOnClient(mc -> AutoDirector.get().setLooseForTest(random(seed)));
				}
				int[] now = context.computeOnClient(mc -> {
					var hunter = AutoDirector.get().hunter().orElse(null);
					boolean ofIt = AutoDirector.get().shot().map(Shot::kind).filter(k -> k == Shot.Kind.MONSTER || k == Shot.Kind.HUNTER || k == Shot.Kind.SURPRISE || k == Shot.Kind.PURSUIT).isPresent();
					boolean isEvoker = hunter instanceof Evoker;
					boolean isVex = hunter instanceof Vex;
					boolean inRock = hunter != null && mc.level.getBlockState(BlockPos.containing(hunter.getEyePosition())).isSolidRender();
					boolean casts = entity(mc, "Evoker").filter(e -> ((SpellcasterIllager) e).isCastingSpell()).isPresent();
					return new int[] {isEvoker ? 1 : 0, isVex ? 1 : 0, casts ? 1 : 0, ofIt && (isEvoker || inRock) ? 1 : 0};
				});
				evoker += now[0];
				vex += now[1];
				cast += now[2];
				pictures += now[3];
			}
			String was = "evoker a danger for %d ticks, a vex for %d, it cast for %d, shots of what is in the rock for %d".formatted(evoker, vex, cast, pictures);
			LOGGER.info("SWEEP hidden evoker: {}", was);
			check(cast > 20 && vex > 20, "it casts and its vexes come, was " + was);
			check(evoker == 0 && pictures < 10, "nobody films what is shut in, was " + was);
		} finally {
			command("fill " + rock + "air");
		}
	}

	private List<String> registry(BiConsumer<RegistryAccess, List<String>> what) {
		var names = new ArrayList<String>();
		world.getServer().runOnServer(s -> what.accept(s.registryAccess(), names));
		return names;
	}

	private boolean shown() {
		return context.computeOnClient(mc -> {
			Entity her = entity(mc, "alice").orElseThrow();
			return FrameProbe.entities.stream().anyMatch(d -> d.type() == her.getType() && d.at().distanceTo(her.position()) < 1.5);
		});
	}

	private void everyEffectLeavesHerInThePicture() {
		join("alice", start.add(0, 0, 0));
		film("alice");
		var names = registry((r, n) -> r.lookupOrThrow(Registries.MOB_EFFECT).listElementIds().forEach(k -> n.add(k.identifier().toString())));
		for (String name : names) {
			each(name, () -> {
				command("effect give alice " + name + " 30 1");
				var watch = new Watch();
				for (int i = 0; i < 60; i++) {
					go(new Vec3(0, name.contains("levitation") ? i * 0.1 : 0, i * 0.2), 0);
					watch.tick();
					if (i > 10 && !shown() && shot().kind() != Shot.Kind.FIRST_PERSON) {
						wrong.put(name, "she is not drawn in " + shot().kind());
					}
				}
				watch.judge(name, 10, 0);
				command("effect clear alice");
			});
		}
		all(names.size());
	}

	/** Rows of everything that is no block on both sides of her way: stands, boats, crystals, paintings, crowds of each mob. */
	private void everyThingAlongTheWayLeavesHerInThePicture() {
		var names = new ArrayList<String>();
		world.getServer().runOnServer(s -> BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
			var entity = type.create(s.overworld(), EntitySpawnReason.COMMAND);
			if (entity != null) {
				// What flies or falls is gone in a moment, and what has no size is not in the way.
				if (!(entity instanceof Projectile) && entity.getBbWidth() > 0.3 && entity.getBbHeight() > 0.6 && entity.getBbWidth() < 4) {
					names.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
				}
				entity.discard();
			}
		}));
		LOGGER.info("SWEEP things {}", names);
		join("alice", start.add(0, 0, -7));
		film("alice");
		for (String name : names) {
			each(name, () -> {
				go(new Vec3(0, 0, -7), 0);
				alice(p -> {
					for (int z = -4; z < 18; z += 3) {
						for (int side = -1; side <= 1; side += 2) {
							var it = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(name)).create(p.level(), EntitySpawnReason.COMMAND);
							it.snapTo(start.x + side * (0.5 + it.getBbWidth() / 2), start.y, start.z + z, 0, 0);
							it.setNoGravity(true);
							if (it instanceof Mob mob) {
								mob.setNoAi(true);
							}
							p.level().addFreshEntity(it);
						}
					}
				});
				context.waitTicks(3);
				again();
				var watch = new Watch();
				int behind = 0;
				int behindMost = 0;
				int inIt = 0;
				for (int i = 0; i < 80; i++) {
					go(new Vec3(0, 0, i * 0.25 - 7), 0);
					if (i < 20) {
						continue;
					}
					watch.tick();
					int[] now = context.computeOnClient(mc -> {
						CameraPose pose = CameraRig.get().pose();
						Vec3 from = new Vec3(pose.pos().x(), pose.pos().y(), pose.pos().z());
						Entity her = entity(mc, "alice").orElseThrow();
						var kind = AutoDirector.get().shot().map(Shot::kind).orElse(null);
						if (kind == Shot.Kind.FIRST_PERSON || kind == Shot.Kind.MONSTER || kind == Shot.Kind.HUNTER) {
							return new int[2];
						}
						int in = 0;
						int before = 0;
						for (Entity it : mc.level.entitiesForRendering()) {
							// The game does not draw whom the camera goes through.
							if (it == her || it == mc.player || AutoDirector.get().byTheLens(it)) {
								continue;
							}
							in |= it.getBoundingBox().contains(from) ? 1 : 0;
							before |= it.getBoundingBox().clip(from, her.getEyePosition()).isPresent() && it.getBoundingBox().clip(from, her.getEyePosition().subtract(0, 0.8, 0)).isPresent() ? 1 : 0;
						}
						return new int[] {in, before};
					});
					inIt += now[0];
					behind = now[1] == 1 ? behind + 1 : 0;
					behindMost = Math.max(behindMost, behind);
				}
				watch.judge(name, 12, 3);
				if (behindMost > 20 || inIt > 4) {
					wrong.merge(name, "behind them for " + behindMost + " ticks, in one for " + inIt + ", " + watch.shots, (x, y) -> x + ", " + y);
				}
			});
			remove(name);
		}
		all(names.size());
	}

	/** Smaller or larger than a player is, as maps and servers make them. */
	private void everySizeOfHerIsFilmed() {
		join("alice", start.add(0, 0, -7));
		film("alice");
		double[] sizes = {0.1, 0.25, 0.5, 0.75, 1.5, 2, 3, 5};
		for (double size : sizes) {
			for (double speed : new double[] {0, 0.25}) {
				String which = "size " + size + (speed > 0 ? " walking" : " standing");
				each(which, () -> {
					go(new Vec3(0, 0, -7), 0);
					alice(p -> p.getAttribute(Attributes.SCALE).setBaseValue(size));
					context.waitTicks(5);
					again();
					var watch = new Watch();
					int inHer = 0;
					double least = 9;
					double most = 0;
					for (int i = 0; i < 80; i++) {
						go(new Vec3(0, 0, i * speed - 7), 0);
						if (i < 20) {
							continue;
						}
						watch.tick();
						double[] now = context.computeOnClient(mc -> {
							CameraPose pose = CameraRig.get().pose();
							Vec3 from = new Vec3(pose.pos().x(), pose.pos().y(), pose.pos().z());
							Entity her = entity(mc, "alice").orElseThrow();
							boolean outside = AutoDirector.get().shot().map(Shot::kind).orElse(null) != Shot.Kind.FIRST_PERSON;
							double height = 2 * Math.toDegrees(Math.atan(her.getBbHeight() / 2 / Math.max(0.1, from.distanceTo(her.getBoundingBox().getCenter())))) / 70;
							return new double[] {outside && her.getBoundingBox().contains(from) ? 1 : 0, outside ? height : -1};
						});
						inHer += (int) now[0];
						if (now[1] >= 0) {
							least = Math.min(least, now[1]);
							most = Math.max(most, now[1]);
						}
					}
					context.takeScreenshot("sweep-size-" + size);
					LOGGER.info("SWEEP {}: she fills {} to {} of the height, {}", which, "%.2f".formatted(least), "%.2f".formatted(most), watch.shots);
					watch.judge(which, 12, 3);
					if (inHer > 0) {
						wrong.merge(which, "the camera in her for " + inHer, (x, y) -> x + ", " + y);
					}
				});
			}
		}
		all(sizes.length * 2);
	}

	/** A new shot from here, as if the camera had just come on. */
	private void again() {
		context.runOnClient(mc -> {
			AutoDirector.get().toggle();
			AutoDirector.get().setLooseForTest(random(0));
			AutoDirector.get().toggle();
		});
	}

	/** All that somebody can sit on, and what else is that big. */
	private void everyVehicleLeavesHerInThePicture() {
		var names = new ArrayList<String>();
		world.getServer().runOnServer(s -> BuiltInRegistries.ENTITY_TYPE.forEach(type -> {
			var entity = type.create(s.overworld(), EntitySpawnReason.COMMAND);
			if (entity instanceof PlayerRideable || entity instanceof VehicleEntity || entity instanceof LivingEntity && !(entity instanceof Enemy) && entity.getBbWidth() > 0.8) {
				names.add(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString());
			}
			if (entity != null) {
				entity.discard();
			}
		}));
		LOGGER.info("SWEEP vehicles {}", names);
		join("alice", start.add(0, 0, 0));
		film("alice");
		for (String name : names) {
			each(name, () -> {
				int[] id = {0};
				alice(p -> {
					var it = BuiltInRegistries.ENTITY_TYPE.getValue(Identifier.parse(name)).create(p.level(), EntitySpawnReason.COMMAND);
					it.snapTo(start.x, start.y, start.z, 0, 0);
					it.setNoGravity(true);
					if (it instanceof Mob mob) {
						mob.setNoAi(true);
					}
					p.level().addFreshEntity(it);
					id[0] = it.getId();
					p.startRiding(it, true, true);
				});
				context.waitTicks(3);
				var watch = new Watch();
				int inIt = 0;
				for (int i = 0; i < 90; i++) {
					double z = i * 0.3;
					alice(p -> {
						var it = p.level().getEntity(id[0]);
						if (it != null) {
							it.snapTo(start.x, start.y, start.z + z, 0, 0);
						}
					});
					context.waitTick();
					watch.tick();
					inIt += context.computeOnClient(mc -> {
						var it = mc.level.getEntity(id[0]);
						CameraPose pose = CameraRig.get().pose();
						return it != null && AutoDirector.get().shot().map(Shot::kind).orElse(null) != Shot.Kind.FIRST_PERSON && it.getBoundingBox().contains(pose.pos().x(), pose.pos().y(), pose.pos().z());
					}) ? 1 : 0;
				}
				context.takeScreenshot("sweep-on-" + name.replace("minecraft:", ""));
				watch.judge(name, 12, 0);
				if (inIt > 3) {
					wrong.merge(name, "camera inside it for " + inIt + " ticks", (a, b) -> a + ", " + b);
				}
				alice(p -> p.stopRiding());
				remove(name);
			});
		}
		all(names.size());
	}

	private void everyDeathIsFilmed() {
		var names = registry((r, n) -> r.lookupOrThrow(Registries.DAMAGE_TYPE).listElementIds().forEach(k -> n.add(k.identifier().toString())));
		for (String name : names) {
			each(name, () -> {
				join("alice", start.add(0, 0, 4));
				film("alice");
				for (int i = 0; i < 20; i++) {
					go(new Vec3(0, 0, 4 + i * 0.2), 0);
				}
				Vec3 body = start.add(0, 0.5, 4 + 19 * 0.2);
				command("damage alice 1000 " + name);
				waitUntil(mc -> entity(mc, "alice").filter(e -> !e.isAlive()).isPresent() || entity(mc, "alice").isEmpty(), "she dies");
				int off = 0;
				for (int i = 0; i < 50; i++) {
					context.waitTick();
					double degrees = context.computeOnClient(mc -> {
						CameraPose pose = CameraRig.get().pose();
						Vec3 to = body.subtract(pose.pos().x(), pose.pos().y(), pose.pos().z());
						return to.length() < 0.8 ? 180 : Math.toDegrees(Math.acos(Math.clamp(Vec3.directionFromRotation(pose.pitch(), pose.yaw()).dot(to.normalize()), -1, 1)));
					});
					off += i > 20 && degrees > 40 ? 1 : 0;
				}
				if (off > 5) {
					wrong.put(name, "where she died is out of the picture for " + off + " ticks, " + camera());
				}
			});
			reset();
		}
		all(names.size());
	}
}
