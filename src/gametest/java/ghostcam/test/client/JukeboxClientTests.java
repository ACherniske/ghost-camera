package ghostcam.test.client;

import static ghostcam.test.client.ClientTestKit.check;

import ghostcam.client.camera.CameraRig;
import ghostcam.client.view.GhostView;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import java.util.UUID;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.phys.Vec3;

/** The "Now Playing" text of real jukeboxes, near the camera and far from it. */
public class JukeboxClientTests implements FabricClientGameTest {
	private ClientGameTestContext context;
	private TestSingleplayerContext world;
	/** Where the body stands. */
	private Vec3 start;
	/** Where the far jukebox goes: near one side of a wide loaded zone, far from the body. */
	private BlockPos farBox;
	private BlockPos bodyBox;

	@Override
	public void runTest(ClientGameTestContext context) {
		this.context = context;
		ClientTestKit kit = new ClientTestKit();
		ClientTestKit.inWorld(context, world -> {
			this.world = world;
			Vec3 spawn = context.computeOnClient(mc -> mc.player.position());
			start = new Vec3(SectionPos.blockToSectionCoord(spawn.x) * 16 + 8.5, spawn.y, SectionPos.blockToSectionCoord(spawn.z) * 16 + 8.5);
			bodyBox = BlockPos.containing(start.add(0, 0, 10));
			farBox = BlockPos.containing(start.add(608, 0, 0));
			command("forceload add %d %d %d %d".formatted(farBox.getX() - 16, farBox.getZ() - 16, farBox.getX() + 112, farBox.getZ() + 16));
			world.getServer().runOnServer(s -> {
				GhostSessions.get(s).setConfigForTest(ServerConfig::defaults);
				var made = ZoneEdits.create(ZoneStore.get(s).registry(), ServerConfig.defaults(), UUID.randomUUID(), "wide",
						Level.OVERWORLD.identifier().toString(),
						Box3i.of(farBox.getX() - 8, -64, farBox.getZ() - 8, farBox.getX() + 103, 100, farBox.getZ() + 7));
				check(made instanceof ZoneEdits.Result.Ok, "zone made, was " + made);
				ZoneBroadcast.sendToAll(s);
			});
			context.waitTicks(20);
			reset();
			kit.test("farJukeboxShowsNothing", this::farJukeboxShowsNothing, this::reset);
			kit.test("nearJukeboxShowsItsName", this::nearJukeboxShowsItsName, this::reset);
			kit.test("shownJustInsideTheLimit", this::shownJustInsideTheLimit, this::reset);
			kit.test("hiddenJustPastTheLimit", this::hiddenJustPastTheLimit, this::reset);
			kit.test("cameraOffIsVanilla", this::cameraOffIsVanilla, this::reset);
		});
		kit.finish();
	}

	private void reset() {
		context.runOnClient(mc -> CameraRig.get().turnOff());
		for (BlockPos box : new BlockPos[] {farBox, bodyBox}) {
			command("setblock %d %d %d air".formatted(box.getX(), box.getY(), box.getZ()));
		}
		command("kill @e[type=!player]");
		command("tp @a %.3f %.3f %.3f 0 0".formatted(start.x, start.y, start.z));
		waitUntil(mc -> GhostView.get().state().viewing().isEmpty() && hasChunkAt(mc, start), "the body's own view");
		context.waitTicks(5);
		context.runOnClient(mc -> {
			mc.gui.hud.setOverlayMessage(Component.empty(), false);
			FrameProbe.resetCounts();
		});
	}

	/** Runs in the overworld, whatever happened to the body. */
	private void command(String command) {
		world.getServer().runCommand(command);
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

	/** Views the zone from a point measured from the middle of the far jukebox. */
	private void viewFrom(double x, double y) {
		Vec3 camera = Vec3.atCenterOf(farBox).add(x, y, 0);
		context.runOnClient(mc -> {
			CameraRig.get().turnOn();
			CameraRig.get().setPose(new CameraPose(new Pos(camera.x, camera.y, camera.z), 0, 0));
		});
		waitUntil(mc -> GhostView.get().state().viewing().filter(z -> z.id().equals("wide")).isPresent()
				&& hasChunkAt(mc, Vec3.atCenterOf(farBox)), "viewing the zone");
	}

	/** Puts a disc in a new jukebox, and waits until the song has started on the client and a few frames are drawn. */
	private void play(BlockPos box) {
		world.getServer().runOnServer(s -> {
			s.overworld().setBlockAndUpdate(box, Blocks.JUKEBOX.defaultBlockState());
			((JukeboxBlockEntity) s.overworld().getBlockEntity(box)).setTheItem(new ItemStack(Items.MUSIC_DISC_CAT));
		});
		waitUntil(mc -> FrameProbe.songs > 0, "the song plays");
		context.waitTicks(3);
	}

	private String shown() {
		return context.computeOnClient(mc -> FrameProbe.overlayText);
	}

	private void checkShown() {
		check(shown().startsWith("Now Playing: ") && shown().endsWith("cat"), "the song's name, was '" + shown() + "'");
	}

	private void checkHidden() {
		check(shown().isEmpty(), "no text, was '" + shown() + "'");
	}

	private void farJukeboxShowsNothing() {
		viewFrom(95, 5);
		play(farBox);
		checkHidden();
	}

	private void nearJukeboxShowsItsName() {
		viewFrom(10, 5);
		play(farBox);
		checkShown();
	}

	private void shownJustInsideTheLimit() {
		viewFrom(63.5, 0);
		play(farBox);
		checkShown();
	}

	/** 64.5 blocks away, but only 50 along the ground. */
	private void hiddenJustPastTheLimit() {
		viewFrom(50, Math.sqrt(64.5 * 64.5 - 50 * 50));
		play(farBox);
		checkHidden();
	}

	/** The camera was last far from the body, which hears the jukebox beside it. */
	private void cameraOffIsVanilla() {
		viewFrom(95, 5);
		context.runOnClient(mc -> CameraRig.get().turnOff());
		waitUntil(mc -> GhostView.get().state().viewing().isEmpty() && hasChunkAt(mc, start), "the body's own view");
		context.waitTicks(5);
		play(bodyBox);
		checkShown();
	}
}
