package ghostcam.net;

import static org.junit.jupiter.api.Assertions.*;

import ghostcam.core.geom.Box3i;
import ghostcam.core.view.ViewMode;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.ZoneInfo;
import io.netty.buffer.Unpooled;
import java.util.List;
import java.util.OptionalInt;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.Test;

class PayloadCodecTest {
	private static <T> T roundTrip(StreamCodec<RegistryFriendlyByteBuf, T> codec, T value) {
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		codec.encode(buf, value);
		T decoded = codec.decode(buf);
		assertEquals(0, buf.readableBytes(), "decoder left bytes unread");
		return decoded;
	}

	private static CameraUpdatePayload camera(double x, OptionalInt follow) {
		return new CameraUpdatePayload(true, x, 64.123456789, -2000.25, 90f, -15f,
				Identifier.withDefaultNamespace("overworld"), follow, AudioMode.RUNNER);
	}

	@Test
	void cameraUpdateRoundTripsWithFollow() {
		var p = camera(100.123456789, OptionalInt.of(42));
		assertEquals(p, roundTrip(CameraUpdatePayload.STREAM_CODEC, p));
	}

	@Test
	void cameraUpdateRoundTripsWithoutFollow() {
		var p = camera(100.123456789, OptionalInt.empty());
		assertEquals(p, roundTrip(CameraUpdatePayload.STREAM_CODEC, p));
	}

	@Test
	void cameraUpdateCarriesNonFiniteUnchanged() {
		var p = camera(Double.NaN, OptionalInt.empty());
		assertTrue(Double.isNaN(roundTrip(CameraUpdatePayload.STREAM_CODEC, p).x()));
	}

	@Test
	void viewGrantedRoundTrips() {
		var p = new ViewGrantedPayload("do3", ViewMode.WHOLE_ZONE, -12, 40, 20);
		assertEquals(p, roundTrip(ViewGrantedPayload.STREAM_CODEC, p));
	}

	@Test
	void viewRevokedRoundTrips() {
		var p = new ViewRevokedPayload("do3", "left zone");
		assertEquals(p, roundTrip(ViewRevokedPayload.STREAM_CODEC, p));
	}

	@Test
	void stayingMobsRoundTrip() {
		for (var p : List.of(new StayingMobsPayload(List.of()), new StayingMobsPayload(List.of(3, 70_000)))) {
			assertEquals(p, roundTrip(StayingMobsPayload.STREAM_CODEC, p));
		}
		var many = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		many.writeVarInt(StayingMobsPayload.MOST + 1);
		assertThrows(io.netty.handler.codec.DecoderException.class, () -> StayingMobsPayload.STREAM_CODEC.decode(many));
	}

	@Test
	void bodyDamagedRoundTrips() {
		var p = new BodyDamagedPayload(3.5f, 16.5f);
		assertEquals(p, roundTrip(BodyDamagedPayload.STREAM_CODEC, p));
	}

	@Test
	void zoneListRoundTrips() {
		var one = new ZoneInfo("do3", "Decked Out", "minecraft:overworld",
				List.of(new Box3i(-30_000_000, -64, -5, -1, 319, 30_000_000), new Box3i(1, 2, 3, 4, 5, 6)));
		var two = new ZoneInfo("end", "End run", "minecraft:the_end", List.of(new Box3i(0, 0, 0, 0, 0, 0)));
		for (var p : List.of(new ZoneListPayload(List.of(one, two)), new ZoneListPayload(List.of()))) {
			assertEquals(p, roundTrip(ZoneListPayload.STREAM_CODEC, p));
		}
	}

	@Test
	void unknownEnumIdFailsDecode() {
		var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
		ViewGrantedPayload.STREAM_CODEC.encode(buf, new ViewGrantedPayload("do3", ViewMode.WHOLE_ZONE, 0, 0, 1));
		buf.setByte(1 + 3, 7);
		assertThrows(io.netty.handler.codec.DecoderException.class, () -> ViewGrantedPayload.STREAM_CODEC.decode(buf));
	}

	@Test
	void targetView() {
		var value = new TargetViewPayload(1234, 5_000_000_000L, 1.23456789, 64.0625, -2000.25, 1.27f, 179.123f, -33.333f);
		assertEquals(value, roundTrip(TargetViewPayload.STREAM_CODEC, value));
	}
}
