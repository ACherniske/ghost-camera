package ghostcam.core.camera;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.camera.ViewState.Update;
import ghostcam.core.geom.Box3i;
import ghostcam.core.geom.Pos;
import ghostcam.core.zone.ZoneInfo;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ViewStateTest {
	private static final String WORLD = "minecraft:overworld";
	private static final ZoneInfo A = zone("a", 0);
	/** Touches A. */
	private static final ZoneInfo B = zone("b", 10);
	private static final ZoneInfo FAR = zone("far", 100);
	private static final Optional<Update> EXIT = Optional.of(new Update.Exit());

	private final ViewState state = new ViewState();
	private boolean safe = true;
	private boolean wanted = true;
	private double now;

	private static ZoneInfo zone(String id, int x) {
		return new ZoneInfo(id, id, WORLD, List.of(Box3i.of(x, 0, 0, x + 9, 9, 9)));
	}

	private static CameraPose at(double x) {
		return new CameraPose(new Pos(x, 5, 5), 0, 0);
	}

	private static Optional<Update> active(double x) {
		return Optional.of(new Update.Active(at(x)));
	}

	/** A tick long enough after the last one that the rate limit does not matter. */
	private Optional<Update> tick(double x) {
		now += 1;
		return state.tick(at(x), WORLD, zone -> wanted, zone -> safe, now);
	}

	private void viewA() {
		state.zones(List.of(A, B, FAR));
		assertEquals(active(5), tick(5));
		state.granted("a");
	}

	@Test
	void asksOnEnteringAZone() {
		state.zones(List.of(A));
		assertEquals(Optional.empty(), tick(-5));
		assertEquals(active(5), tick(5));
		assertEquals(Optional.empty(), state.viewing(), "not before the server agrees");
		state.granted("a");
		assertEquals(Optional.of(A), state.viewing());
	}

	@Test
	void unwantedZoneIsNotEntered() {
		state.zones(List.of(A));
		wanted = false;
		assertEquals(Optional.empty(), tick(5));
		assertEquals(Optional.empty(), state.endReason(), "nothing to tell the user");
		wanted = true;
		assertEquals(active(5), tick(5));
	}

	@Test
	void openViewStaysWhenNoLongerWanted() {
		viewA();
		wanted = false;
		assertEquals(active(6), tick(6));
		assertEquals(Optional.of(A), state.viewing());
	}

	@Test
	void openViewStaysWhereAWantedZoneOverlaps() {
		var over = new ZoneInfo("over", "over", WORLD, List.of(Box3i.of(0, 0, 0, 19, 9, 9)));
		state.zones(List.of(A, over));
		tick(5);
		state.granted("a");
		now += 1;
		assertEquals(active(6), state.tick(at(6), WORLD, zone -> zone.id().equals("over"), zone -> true, now));
		assertEquals(Optional.of(A), state.viewing());
	}

	@Test
	void stillCameraSendsNothing() {
		viewA();
		assertEquals(Optional.empty(), tick(5));
		assertEquals(active(6), tick(6));
		assertEquals(Optional.empty(), tick(6));
		now += 1;
		var turned = new CameraPose(at(6).pos(), 10, 0);
		assertEquals(Optional.of(new Update.Active(turned)), state.tick(turned, WORLD, zone -> true, zone -> true, now));
	}

	@Test
	void atMostTwentyASecond() {
		state.zones(List.of(A));
		int sent = 0;
		for (int i = 0; i < 1000; i++) {
			sent += state.tick(at(1 + i * 0.005), WORLD, zone -> true, zone -> true, i / 1000.0).isPresent() ? 1 : 0;
		}
		assertEquals(20, sent);
	}

	@Test
	void leavingTheZoneSendsExitOnce() {
		viewA();
		assertEquals(EXIT, tick(-5));
		assertEquals(Optional.empty(), state.viewing());
		assertEquals(Optional.empty(), tick(-6));
		assertEquals(active(5), tick(5), "and coming back asks again");
	}

	@Test
	void lateRevokeKeepsFirstReason() {
		viewA();
		state.revoked("", "zone removed");
		assertEquals(Optional.empty(), state.viewing());
		state.revoked("", "outside zone");
		assertEquals(Optional.of("zone removed"), state.endReason());
	}

	@Test
	void nextAskForgetsTheReason() {
		viewA();
		state.revoked("", "disabled");
		tick(5);
		assertEquals(active(105), tick(105));
		assertEquals(Optional.empty(), state.endReason());
		state.revoked("", "viewer limit");
		assertEquals(Optional.of("viewer limit"), state.endReason());
	}

	/** The answer to our own exit may arrive after we have asked again. */
	@Test
	void answerToOurExitIsIgnored() {
		viewA();
		assertEquals(EXIT, tick(-5));
		tick(5);
		state.revoked("", ViewState.CLIENT_EXIT);
		assertEquals(Optional.empty(), state.endReason());
		state.granted("a");
		assertEquals(Optional.of(A), state.viewing());
	}

	@Test
	void deniedDoesNotRepeat() {
		state.zones(List.of(A, FAR));
		tick(5);
		state.revoked("", "not permitted");
		assertEquals(EXIT, tick(5), "an update on its way may have opened the view again");
		assertEquals(Optional.empty(), tick(6));
		assertEquals(Optional.empty(), tick(-5));
		assertEquals(Optional.empty(), tick(6), "the same zone again");
		assertEquals(active(105), tick(105), "another zone");
	}

	@Test
	void deniedAsksAgainWhenZonesChange() {
		state.zones(List.of(A));
		tick(5);
		state.revoked("", "not permitted");
		tick(5);
		state.zones(List.of(A));
		assertEquals(Optional.empty(), tick(5), "the same list again");
		state.zones(List.of(A, FAR));
		assertEquals(active(5), tick(5));
	}

	@Test
	void deniedAsksAgainWhenTold() {
		state.zones(List.of(A));
		tick(5);
		state.revoked("", "viewer limit");
		tick(5);
		state.askAgain();
		assertEquals(active(5), tick(5));
	}

	@Test
	void grantAfterExitIsIgnored() {
		state.zones(List.of(A));
		tick(5);
		assertEquals(EXIT, state.cameraOff());
		state.granted("a");
		assertEquals(Optional.empty(), state.viewing());
	}

	@Test
	void secondGrantKeepsTheView() {
		viewA();
		state.granted("a");
		assertEquals(Optional.of(A), state.viewing());
		assertEquals(Optional.empty(), tick(5));
	}

	@Test
	void changedZoneKeepsTheView() {
		viewA();
		var wider = new ZoneInfo("a", "a", WORLD, List.of(A.boxes().getFirst(), Box3i.of(-10, 0, 0, -1, 9, 9)));
		state.zones(List.of(wider, FAR));
		assertEquals(Optional.of(wider), state.viewing());
		assertEquals(active(-5), tick(-5));
	}

	@Test
	void cameraOffSendsExitOnce() {
		assertEquals(Optional.empty(), state.cameraOff(), "nothing was asked");
		viewA();
		assertEquals(EXIT, state.cameraOff());
		assertEquals(Optional.empty(), state.viewing());
		assertEquals(Optional.empty(), state.cameraOff());
		assertEquals(active(5), tick(5), "camera on again");
	}

	@Test
	void cameraOffForgetsADenial() {
		state.zones(List.of(A));
		tick(5);
		state.revoked("", "viewer limit");
		assertEquals(EXIT, state.cameraOff());
		assertEquals(active(5), tick(5));
	}

	@Test
	void deniedZoneIsAskedAgainAfterAnother() {
		viewA();
		state.revoked("", "viewer limit");
		tick(5);
		assertEquals(active(105), tick(105));
		assertEquals(active(5), tick(5));
	}

	@Test
	void overlappingZoneDoesNotTakeOver() {
		var wide = new ZoneInfo("wide", "wide", WORLD, List.of(Box3i.of(5, 0, 0, 50, 9, 9)));
		state.zones(List.of(A, wide));
		tick(20);
		state.granted("wide");
		assertEquals(active(7), tick(7), "in both");
		assertEquals(Optional.of(wide), state.viewing());
	}

	@Test
	void lateRevokeKeepsTheUnsafeReason() {
		viewA();
		safe = false;
		tick(105);
		tick(105);
		state.revoked("", "zone removed");
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.endReason());
	}

	/** While it is off, the reason may still be shown: death ends both. */
	@Test
	void cameraOnForgetsTheOldReason() {
		viewA();
		state.revoked("", "death");
		state.cameraOff();
		assertEquals(Optional.of("death"), state.endReason());
		tick(-5);
		assertEquals(Optional.empty(), state.endReason());
	}

	@Test
	void otherDimensionZoneIsNotAsked() {
		state.zones(List.of(new ZoneInfo("n", "n", "minecraft:the_nether", A.boxes())));
		assertEquals(Optional.empty(), tick(5));
	}

	@Test
	void jumpToAnotherZoneIsOneUpdate() {
		viewA();
		assertEquals(active(105), tick(105));
		assertEquals(Optional.empty(), state.viewing());
		state.granted("a");
		assertEquals(Optional.empty(), state.viewing(), "a grant from before the jump");
		state.granted("far");
		assertEquals(Optional.of(FAR), state.viewing());
	}

	/** The server keeps the old zone's view for a camera this close to it. */
	@Test
	void touchingZoneIsAskedAfterAnExit() {
		viewA();
		assertEquals(EXIT, tick(11));
		assertEquals(active(11), tick(11));
		state.granted("b");
		assertEquals(Optional.of(B), state.viewing());
	}

	@Test
	void unsafeBodyAsksOnceItIsSafe() {
		safe = false;
		state.zones(List.of(A));
		assertEquals(Optional.empty(), tick(5));
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.endReason());
		safe = true;
		assertEquals(active(5), tick(5));
		assertEquals(Optional.empty(), state.endReason());
	}

	@Test
	void unsafeBodyLeavesTheOldView() {
		viewA();
		safe = false;
		assertEquals(active(6), tick(6), "a view that is open stays open");
		assertEquals(EXIT, tick(105));
		assertEquals(Optional.empty(), tick(105));
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.endReason());
	}

	/** The server keeps the view there too; leaving at once would end and reopen it at every wobble. */
	@Test
	void justOutsideTheEdgeKeepsTheView() {
		viewA();
		assertEquals(active(-1), tick(-1));
		assertEquals(Optional.of(A), state.viewing());
		assertEquals(active(1), tick(1));
		assertEquals(EXIT, tick(-3));
	}

	@Test
	void justOutsideInAnotherDimensionIsLeaving() {
		viewA();
		now += 1;
		assertEquals(EXIT, state.tick(at(-1), "minecraft:the_nether", zone -> true, zone -> true, now));
	}

	/** The old view ended while the jump to the next zone was on its way. */
	@Test
	void revokeOfTheLastZoneKeepsTheNext() {
		viewA();
		assertEquals(active(105), tick(105));
		state.revoked("a", "turned off by command");
		state.granted("far");
		assertEquals(Optional.of(FAR), state.viewing());
		assertEquals(Optional.empty(), state.endReason());
		assertEquals(active(106), tick(106));
		state.revoked("far", "zone removed");
		assertEquals(Optional.of("zone removed"), state.endReason());
	}

	@Test
	void endReasonIsNewsOnce() {
		viewA();
		assertEquals(Optional.empty(), state.takeNews());
		state.revoked("a", "zone removed");
		assertEquals(Optional.of("zone removed"), state.takeNews());
		assertEquals(Optional.empty(), state.takeNews());
		assertEquals(Optional.of("zone removed"), state.endReason(), "still known");
	}

	@Test
	void unsafeBodyIsNewsOnEveryTry() {
		state.zones(List.of(A));
		safe = false;
		tick(5);
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.takeNews());
		tick(5);
		assertEquals(Optional.empty(), state.takeNews(), "the same try");
		tick(-5);
		assertEquals(Optional.empty(), state.endReason(), "over once the camera is out of the zone");
		tick(5);
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.takeNews(), "back in the zone");
		state.askAgain();
		tick(5);
		assertEquals(Optional.of(ViewState.UNSAFE_BODY), state.takeNews(), "asked again by the user");
	}

	@Test
	void serversReasonStaysAfterLeavingTheZone() {
		viewA();
		state.revoked("a", "zone removed");
		tick(-5);
		tick(-5);
		assertEquals(Optional.of("zone removed"), state.endReason());
	}
}
