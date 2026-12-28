package ghostcam.core.zone;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.rules.ServerConfig;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** What the editor asks for. Everything here comes from a client, which may send anything. */
class ZoneEditTest {
	private static final UUID OWNER = new UUID(0, 1);
	private static final UUID OTHER = new UUID(0, 2);
	private static final UUID THIRD = new UUID(0, 3);
	private static final String WORLD = "minecraft:overworld";
	private static final Box3i BOX = Box3i.of(0, 0, 0, 15, 20, 15);
	private static final Box3i NEXT = Box3i.of(16, 0, 0, 31, 20, 15);
	private static final String ID = "decked_out_2";

	private final ZoneRegistry registry = new ZoneRegistry();

	@BeforeEach
	void zone() {
		assertEquals("ok", edit(new ZoneEdit.Create(" Decked Out 2! ", WORLD, BOX)));
	}

	private Zone now() {
		return registry.get(ID).orElseThrow();
	}

	private String edit(ZoneEdit edit) {
		return edit(OWNER, false, edit);
	}

	private String edit(UUID by, boolean admin, ZoneEdit edit) {
		return edit(ServerConfig.defaults(), by, admin, edit);
	}

	private String edit(ServerConfig config, UUID by, boolean admin, ZoneEdit edit) {
		var before = registry.all();
		return switch (ZoneEdits.apply(registry, config, by, admin, edit)) {
			case ZoneEdits.Result.Ok(Zone zone) -> "ok";
			case ZoneEdits.Result.Rejected(String reason) -> {
				assertEquals(before, registry.all(), "nothing changed");
				yield reason;
			}
		};
	}

	private static Camera camera(String name, double x) {
		return new Camera("from the client", name, new Pos(x, 5, 5), 90, 10, null, CameraKind.FIXED);
	}

	private static ServerConfig off() {
		var d = ServerConfig.defaults();
		return new ServerConfig(false, d.createZones(), d.useGhost(), d.maxZoneChunks(), d.wholeZoneMaxChunks(), d.maxGhostViewers());
	}

	/** One of each kind. */
	private static List<ZoneEdit> all() {
		return List.of(new ZoneEdit.Rename(ID, "x"), new ZoneEdit.AddBox(ID, NEXT), new ZoneEdit.RemoveBox(ID, BOX), new ZoneEdit.OpenToAll(ID, false),
				new ZoneEdit.AddPlayer(ID, THIRD, true), new ZoneEdit.RemovePlayer(ID, OWNER, true), new ZoneEdit.BroadcastGroup(ID, Optional.of("g")),
				new ZoneEdit.AddCamera(ID, camera("a", 5)), new ZoneEdit.RenameCamera(ID, "a", "b"), new ZoneEdit.ChangeCamera(ID, camera("a", 5)), new ZoneEdit.RemoveCamera(ID, "a"),
				new ZoneEdit.PutArea(ID, new Area("", "a", List.of(BOX), List.of())), new ZoneEdit.RemoveArea(ID, "a"), new ZoneEdit.TimeRuns(ID, Optional.empty(), true), new ZoneEdit.Delete(ID));
	}

	@Test
	void theIdComesFromTheName() {
		assertEquals("Decked Out 2!", now().name());
		assertEquals(Set.of(OWNER), now().owners());
		assertEquals("ok", edit(new ZoneEdit.Create("decked out 2", WORLD, Box3i.of(500, 0, 0, 501, 1, 1))));
		assertEquals("decked out 2", registry.get(ID + "_2").orElseThrow().name());
		assertEquals("overlaps " + ID, edit(new ZoneEdit.Create("x", WORLD, BOX)));
		assertEquals("zone", ZoneEdits.idFrom("ダンジョン"));
		assertEquals(32, ZoneEdits.idFrom("a".repeat(99)).length());
	}

	@Test
	void onlyOwnersAndAdminsEdit() {
		for (ZoneEdit edit : all()) {
			assertEquals("not permitted", edit(OTHER, false, edit), edit.toString());
		}
		assertEquals("ok", edit(OTHER, true, new ZoneEdit.Rename(ID, "Admin's")));
		assertEquals("ok", edit(OTHER, true, new ZoneEdit.Delete(ID)));
	}

	@Test
	void unknownZonesAndASwitchedOffModAreRefused() {
		assertEquals("no such zone", edit(new ZoneEdit.Rename("nope", "x")));
		for (ZoneEdit edit : all()) {
			if (!(edit instanceof ZoneEdit.Delete)) {
				assertEquals("disabled", edit(off(), OWNER, true, edit), edit.toString());
			}
		}
		assertEquals("disabled", edit(off(), OWNER, true, new ZoneEdit.Create("b", WORLD, Box3i.of(500, 0, 0, 501, 1, 1))));
		assertEquals("ok", edit(off(), OWNER, false, new ZoneEdit.Delete(ID)));
	}

	@Test
	void namesAreChecked() {
		for (String bad : List.of("", "  ", "a".repeat(33), "a\nb", "\u00a7cred")) {
			assertEquals("bad name", edit(new ZoneEdit.Create(bad, WORLD, Box3i.of(500, 0, 0, 501, 1, 1))), bad);
			assertEquals("bad name", edit(new ZoneEdit.Rename(ID, bad)), bad);
			assertEquals("bad name", edit(new ZoneEdit.BroadcastGroup(ID, Optional.of(bad))), bad);
			assertEquals("bad name", edit(new ZoneEdit.AddCamera(ID, camera(bad, 5))), bad);
			assertEquals("bad name", edit(new ZoneEdit.PutArea(ID, new Area("", bad, List.of(BOX), List.of()))), bad);
		}
		assertEquals("ok", edit(new ZoneEdit.Rename(ID, " New ")));
		assertEquals("New", now().name());
		assertEquals(ID, now().id());
	}

	@Test
	void boxesComeAndGo() {
		assertEquals("last box", edit(new ZoneEdit.RemoveBox(ID, BOX)));
		assertEquals("ok", edit(new ZoneEdit.AddBox(ID, NEXT)));
		assertEquals("has that box", edit(new ZoneEdit.AddBox(ID, NEXT)));
		assertEquals("ok", edit(new ZoneEdit.AddCamera(ID, camera("in the next", 20))));
		assertEquals("cameras in it", edit(new ZoneEdit.RemoveBox(ID, NEXT)));
		assertEquals("ok", edit(new ZoneEdit.RemoveCamera(ID, "in_the_next")));
		assertEquals("ok", edit(new ZoneEdit.RemoveBox(ID, NEXT)));
		assertEquals("no such box", edit(new ZoneEdit.RemoveBox(ID, NEXT)));
		assertEquals(List.of(BOX), now().boxes());
		assertEquals("too large", edit(new ZoneEdit.AddBox(ID, Box3i.of(0, 0, 0, 1_000_000, 1, 1_000_000))));
	}

	@Test
	void viewersAreAList() {
		assertEquals("open to all", edit(new ZoneEdit.AddPlayer(ID, OTHER, false)));
		assertEquals("ok", edit(new ZoneEdit.OpenToAll(ID, false)));
		assertEquals(new Access.Listed(Set.of(OWNER)), now().viewers());
		assertEquals("ok", edit(new ZoneEdit.AddPlayer(ID, OTHER, false)));
		assertEquals("ok", edit(new ZoneEdit.OpenToAll(ID, false)), "asked twice");
		assertEquals(new Access.Listed(Set.of(OWNER, OTHER)), now().viewers());
		assertEquals("is owner", edit(new ZoneEdit.RemovePlayer(ID, OWNER, false)));
		assertEquals("ok", edit(new ZoneEdit.RemovePlayer(ID, OTHER, false)));
		assertEquals("no such player", edit(new ZoneEdit.RemovePlayer(ID, OTHER, false)));
		assertEquals("ok", edit(new ZoneEdit.OpenToAll(ID, true)));
		assertEquals(new Access.Everyone(), now().viewers());
	}

	@Test
	void ownersAreNeverAllGone() {
		assertEquals("last owner", edit(new ZoneEdit.RemovePlayer(ID, OWNER, true)));
		assertEquals("ok", edit(new ZoneEdit.OpenToAll(ID, false)));
		assertEquals("ok", edit(new ZoneEdit.AddPlayer(ID, OTHER, true)));
		assertEquals(Set.of(OWNER, OTHER), now().owners());
		assertEquals(true, now().viewers().allows(OTHER), "an owner may also view");
		assertEquals("ok", edit(OTHER, false, new ZoneEdit.RemovePlayer(ID, OWNER, true)));
		assertEquals(Set.of(OTHER), now().owners());
		assertEquals("no such player", edit(OTHER, false, new ZoneEdit.RemovePlayer(ID, THIRD, true)));
	}

	@Test
	void theVoiceGroupCanBeSetAndCleared() {
		assertEquals("ok", edit(new ZoneEdit.BroadcastGroup(ID, Optional.of(" Commentary "))));
		assertEquals(Optional.of("Commentary"), now().settings().broadcastGroup());
		assertEquals("ok", edit(new ZoneEdit.BroadcastGroup(ID, Optional.empty())));
		assertEquals(ZoneSettings.defaults(), now().settings());
	}

	@Test
	void camerasGetTheirOwnIds() {
		assertEquals("ok", edit(new ZoneEdit.AddCamera(ID, camera("Door", 5))));
		assertEquals("ok", edit(new ZoneEdit.AddCamera(ID, camera("door", 6))));
		assertEquals(List.of("door", "door_2"), now().cameras().stream().map(Camera::id).toList());
		assertEquals("ok", edit(new ZoneEdit.RenameCamera(ID, "door", "Gate")));
		assertEquals(new Camera("door", "Gate", new Pos(5, 5, 5), 90, 10, null, CameraKind.FIXED), now().cameras().getFirst());
		assertEquals("no such camera", edit(new ZoneEdit.RenameCamera(ID, "gate", "x")));
		assertEquals("no such camera", edit(new ZoneEdit.RemoveCamera(ID, "gate")));
	}

	@Test
	void cameraIsChangedInItsPlace() {
		edit(new ZoneEdit.AddCamera(ID, camera("Door", 5)));
		edit(new ZoneEdit.AddCamera(ID, camera("Gate", 6)));
		var changed = new Camera("door", " Hall ", new Pos(7, 5, 5), 1, 2, 50.0, CameraKind.LOOK_AT_TARGET);
		assertEquals("ok", edit(new ZoneEdit.ChangeCamera(ID, changed)));
		assertEquals(List.of("door", "gate"), now().cameras().stream().map(Camera::id).toList());
		assertEquals(new Camera("door", "Hall", new Pos(7, 5, 5), 1, 2, 50.0, CameraKind.LOOK_AT_TARGET), now().cameras().getFirst());
		assertEquals("no such camera", edit(new ZoneEdit.ChangeCamera(ID, camera("a", 5))));
		assertEquals("outside the zone", edit(new ZoneEdit.ChangeCamera(ID, new Camera("door", "a", new Pos(16, 5, 5), 0, 0, null, CameraKind.FIXED))));
		assertEquals("bad camera", edit(new ZoneEdit.ChangeCamera(ID, new Camera("door", "a", new Pos(5, 5, 5), 0, 91, null, CameraKind.FIXED))));
		assertEquals("bad name", edit(new ZoneEdit.ChangeCamera(ID, new Camera("door", " ", new Pos(5, 5, 5), 0, 0, null, CameraKind.FIXED))));
	}

	@Test
	void impossibleCamerasAreRefused() {
		assertEquals("outside the zone", edit(new ZoneEdit.AddCamera(ID, camera("a", 16))));
		var bad = new ArrayList<Camera>();
		for (double x : new double[] {Double.NaN, Double.POSITIVE_INFINITY}) {
			bad.add(camera("a", x));
		}
		bad.add(new Camera("", "a", new Pos(5, 5, 5), Float.NaN, 0, null, CameraKind.FIXED));
		bad.add(new Camera("", "a", new Pos(5, 5, 5), 0, 91, null, CameraKind.FIXED));
		bad.add(new Camera("", "a", new Pos(5, 5, 5), 0, 0, 5.0, CameraKind.FIXED));
		bad.add(new Camera("", "a", new Pos(5, 5, 5), 0, 0, Double.NaN, CameraKind.FIXED));
		bad.forEach(c -> assertEquals("bad camera", edit(new ZoneEdit.AddCamera(ID, c)), c.toString()));
		for (int i = 0; i < ZoneEdits.MAX_CAMERAS; i++) {
			assertEquals("ok", edit(new ZoneEdit.AddCamera(ID, camera("a", 5))));
		}
		assertEquals("too many cameras", edit(new ZoneEdit.AddCamera(ID, camera("a", 5))));
	}

	@Test
	void areasNameTheirCameras() {
		edit(new ZoneEdit.AddCamera(ID, camera("a", 5)));
		edit(new ZoneEdit.AddCamera(ID, camera("b", 6)));
		assertEquals("ok", edit(new ZoneEdit.PutArea(ID, new Area("", "Mistwell", List.of(BOX), List.of("b", "a")))));
		assertEquals(List.of(new Area("mistwell", "Mistwell", List.of(BOX), List.of("b", "a"))), now().areas());
		assertEquals("ok", edit(new ZoneEdit.PutArea(ID, new Area("mistwell", "Caverns", List.of(BOX), List.of("a")))));
		assertEquals(List.of(new Area("mistwell", "Caverns", List.of(BOX), List.of("a"))), now().areas());
		assertEquals("ok", edit(new ZoneEdit.RemoveCamera(ID, "a")));
		assertEquals(List.of(), now().areas().getFirst().cameraIds(), "a removed camera leaves its areas");
		assertEquals("ok", edit(new ZoneEdit.RemoveArea(ID, "mistwell")));
		assertEquals("no such area", edit(new ZoneEdit.RemoveArea(ID, "mistwell")));
	}

	@Test
	void impossibleAreasAreRefused() {
		edit(new ZoneEdit.AddCamera(ID, camera("a", 5)));
		assertEquals("no such camera", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(BOX), List.of("z")))));
		assertEquals("no such camera", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(BOX), List.of("a", "a")))));
		assertEquals("outside the zone", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(NEXT), List.of()))));
		assertEquals("bad boxes", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(), List.of()))));
		for (int i = 0; i < ZoneEdits.MAX_AREAS; i++) {
			assertEquals("ok", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(BOX), List.of()))));
		}
		assertEquals("too many areas", edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(BOX), List.of()))));
	}

	@Test
	void runsAreTimedInAreasOrEverywhere() {
		Pos inside = new Pos(2.5, 5, 2.5);
		Pos beside = new Pos(10.5, 5, 10.5);
		edit(new ZoneEdit.PutArea(ID, new Area("", "Hall", List.of(Box3i.of(0, 0, 0, 4, 20, 4)), List.of())));
		assertEquals(false, now().timed(inside));
		assertEquals("no such area", edit(new ZoneEdit.TimeRuns(ID, Optional.of("cellar"), true)));
		assertEquals("ok", edit(new ZoneEdit.TimeRuns(ID, Optional.of("hall"), true)));
		assertEquals(List.of(true, false), List.of(now().timed(inside), now().timed(beside)));
		assertEquals("ok", edit(new ZoneEdit.BroadcastGroup(ID, Optional.of("g"))));
		assertEquals(true, now().timed(inside), "the group changes nothing else");
		assertEquals("ok", edit(new ZoneEdit.TimeRuns(ID, Optional.empty(), true)));
		assertEquals(true, now().timed(beside));
		assertEquals("ok", edit(new ZoneEdit.TimeRuns(ID, Optional.empty(), false)));
		assertEquals(List.of(true, false), List.of(now().timed(inside), now().timed(beside)), "the areas are kept");
		assertEquals("ok", edit(new ZoneEdit.RemoveArea(ID, "hall")));
		assertEquals(RunTimer.OFF, now().settings().timer());
	}

	@Test
	void editsSurviveSaving() {
		edit(new ZoneEdit.AddCamera(ID, camera("a", 5)));
		edit(new ZoneEdit.PutArea(ID, new Area("", "x", List.of(BOX), List.of("a"))));
		edit(new ZoneEdit.BroadcastGroup(ID, Optional.of("g")));
		assertEquals(registry.all(), ZoneJson.fromJson(ZoneJson.toJson(registry.all())));
		assertInstanceOf(Zone.class, now());
	}
}
