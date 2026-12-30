package ghostcam.test;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.RunTimer;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.net.ZoneEditPayload;
import ghostcam.net.ZoneEditResultPayload;
import ghostcam.net.ZoneListPayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.ZoneStore;
import ghostcam.test.GhostTestKit.RecordingSink;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.fabric.api.gametest.v1.GameTest;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Zone edits as clients send them, by players with and without rights. */
public class ZoneEditGameTests {
	private static final int ZONE_Y = 270;

	private static ServerPlayer player(GameTestHelper helper) {
		return TestPlayers.survivalAt(helper, Vec3.atCenterOf(helper.absolutePos(BlockPos.ZERO)).add(300, 0, 0));
	}

	private static Box3i box(GameTestHelper helper, int dy) {
		BlockPos o = helper.absolutePos(BlockPos.ZERO);
		return Box3i.of(o.getX(), o.getY() + ZONE_Y + dy, o.getZ(), o.getX() + 7, o.getY() + ZONE_Y + dy + 3, o.getZ() + 7);
	}

	private static Pos inside(Box3i box) {
		return new Pos(box.minX() + 1, box.minY() + 1, box.minZ() + 1);
	}

	/** What the server answers; empty if it was done. */
	private static String edit(ServerPlayer player, ZoneEdit edit) {
		GhostSessions.get(player.level().getServer()).edit(player, new ZoneEditPayload(edit));
		return RecordingSink.INSTANCE.sentTo(player, ZoneEditResultPayload.class).getLast().refused().orElse("");
	}

	private static Optional<ZoneInfo> told(ServerPlayer player, String zone) {
		var lists = RecordingSink.INSTANCE.sentTo(player, ZoneListPayload.class);
		return lists.isEmpty() ? Optional.empty() : lists.getLast().zones().stream().filter(z -> z.id().equals(zone)).findFirst();
	}

	/** The id of a zone that this player has just made. */
	private static String created(GameTestHelper helper, ServerPlayer owner) {
		String name = "e" + UUID.randomUUID().toString().replace("-", "").substring(0, 12);
		TestPlayers.atEnd(helper, () -> ZoneStore.get(helper.getLevel().getServer()).registry().remove(name));
		helper.assertValueEqual(edit(owner, new ZoneEdit.Create(name, GhostTestKit.dimension(helper), box(helper, 0))), "", "created");
		return name;
	}

	private static Zone stored(GameTestHelper helper, String zone) {
		return ZoneStore.get(helper.getLevel().getServer()).registry().get(zone).orElseThrow();
	}

	@GameTest
	public void onlyOwnersAreToldTheRights(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer other = player(helper);
		String zone = created(helper, owner);
		helper.assertValueEqual(edit(owner, new ZoneEdit.BroadcastGroup(zone, Optional.of("Commentary"))), "", "group set");
		var rights = told(owner, zone).orElseThrow().rights().orElseThrow();
		helper.assertValueEqual(rights, new ZoneInfo.Rights(List.of(new ZoneInfo.Person(owner.getUUID(), owner.getGameProfile().name())),
				Optional.empty(), Optional.of("Commentary"), RunTimer.OFF), "the owner's copy");
		helper.assertTrue(told(other, zone).orElseThrow().rights().isEmpty(), "nothing private for others");
		helper.succeed();
	}

	@GameTest
	public void othersCannotEdit(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer other = player(helper);
		String zone = created(helper, owner);
		Zone before = stored(helper, zone);
		helper.assertValueEqual(edit(other, new ZoneEdit.Rename(zone, "Mine")), "not permitted", "rename");
		helper.assertValueEqual(edit(other, new ZoneEdit.Delete(zone)), "not permitted", "delete");
		helper.assertValueEqual(edit(other, new ZoneEdit.AddPlayer(zone, other.getUUID(), true)), "not permitted", "become owner");
		helper.assertValueEqual(stored(helper, zone), before, "unchanged");
		helper.assertValueEqual(edit(owner, new ZoneEdit.AddPlayer(zone, other.getUUID(), true)), "", "made owner by the owner");
		helper.assertValueEqual(edit(other, new ZoneEdit.Rename(zone, "Ours")), "", "a new owner may");
		helper.assertValueEqual(told(owner, zone).orElseThrow().name(), "Ours", "and everyone is told");
		helper.succeed();
	}

	@GameTest
	public void sharedCamerasReachEveryViewer(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer other = player(helper);
		String zone = created(helper, owner);
		var camera = new Camera("", "Door", inside(box(helper, 0)), 90, 10, 70.0, CameraKind.FIXED);
		helper.assertValueEqual(edit(owner, new ZoneEdit.AddCamera(zone, camera)), "", "added");
		var expected = new Camera("door", "Door", camera.pos(), 90, 10, 70.0, CameraKind.FIXED);
		helper.assertValueEqual(told(other, zone).orElseThrow().cameras(), List.of(expected), "another viewer's cameras");
		helper.succeed();
	}

	@GameTest
	public void barredViewerIsTurnedOut(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer viewer = player(helper);
		String zone = created(helper, owner);
		Pos at = inside(box(helper, 0));
		GhostTestKit.submit(sessions, viewer, at.x(), at.y(), at.z(), true);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.cameraOf(viewer).isPresent(), "views at first");
					helper.assertValueEqual(edit(owner, new ZoneEdit.OpenToAll(zone, false)), "", "closed");
					helper.assertTrue(sessions.cameraOf(viewer).isEmpty(), "view ended at once");
					helper.assertTrue(told(viewer, zone).isEmpty(), "and the zone is off the list");
					helper.assertValueEqual(edit(owner, new ZoneEdit.AddPlayer(zone, viewer.getUUID(), false)), "", "let in by name");
					helper.assertTrue(told(viewer, zone).isPresent(), "told again");
				})
				.thenSucceed();
	}

	@GameTest
	public void removedBoxEndsTheViewInIt(GameTestHelper helper) {
		GhostSessions sessions = GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer viewer = player(helper);
		String zone = created(helper, owner);
		Box3i above = box(helper, 10);
		helper.assertValueEqual(edit(owner, new ZoneEdit.AddBox(zone, above)), "", "box added");
		Pos at = inside(above);
		GhostTestKit.submit(sessions, viewer, at.x(), at.y(), at.z(), true);
		helper.startSequence()
				.thenIdle(1)
				.thenExecute(() -> {
					helper.assertTrue(sessions.cameraOf(viewer).isPresent(), "views the new box");
					helper.assertValueEqual(edit(owner, new ZoneEdit.RemoveBox(zone, above)), "", "box removed");
					helper.assertTrue(sessions.cameraOf(viewer).isEmpty(), "view ended");
				})
				.thenSucceed();
	}

	@GameTest
	public void deletedZoneIsGoneForAll(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		ServerPlayer other = player(helper);
		String zone = created(helper, owner);
		helper.assertTrue(told(other, zone).isPresent(), "there first");
		helper.assertValueEqual(edit(owner, new ZoneEdit.Delete(zone)), "", "deleted");
		helper.assertTrue(told(other, zone).isEmpty() && told(owner, zone).isEmpty(), "off both lists");
		helper.succeed();
	}

	@GameTest
	public void claimsOfTheClientAreChecked(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		String zone = created(helper, owner);
		helper.assertValueEqual(edit(owner, new ZoneEdit.Create("x", "minecraft:the_end", box(helper, 20))), "other dimension", "a zone elsewhere");
		helper.assertValueEqual(edit(owner, new ZoneEdit.AddPlayer(zone, UUID.randomUUID(), true)), "not online", "someone unknown");
		helper.succeed();
	}

	@GameTest(maxTicks = 60)
	public void aFloodOfEditsIsStopped(GameTestHelper helper) {
		GhostTestKit.sessions(helper);
		ServerPlayer owner = player(helper);
		String zone = created(helper, owner);
		for (int i = 0; i < 9; i++) {
			helper.assertValueEqual(edit(owner, new ZoneEdit.Rename(zone, "Name " + i)), "", "edit " + i);
		}
		helper.assertValueEqual(edit(owner, new ZoneEdit.Rename(zone, "One more")), "too fast", "the eleventh");
		helper.startSequence().thenIdle(10)
				.thenExecute(() -> helper.assertValueEqual(edit(owner, new ZoneEdit.Rename(zone, "One more")), "too fast", "after half a second"))
				.thenWaitUntil(() -> helper.assertTrue(helper.getTick() >= 21, "a second"))
				.thenExecute(() -> helper.assertValueEqual(edit(owner, new ZoneEdit.Rename(zone, "Later")), "", "a second later"))
				.thenSucceed();
	}
}
