package ghostcam.test.client;

import ghostcam.net.CameraUpdatePayload;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket.Action;

/** Every packet the client sent since the last {@link #clear()}, filled by a probe mixin. */
public final class PacketProbe {
	private static final List<Packet<?>> SENT = new CopyOnWriteArrayList<>();

	private PacketProbe() {
	}

	public static void add(Packet<?> packet) {
		SENT.add(packet);
	}

	static void clear() {
		SENT.clear();
	}

	/** Names of the sent packets that tell the server where the body or its vehicle is. */
	static List<String> movement() {
		return SENT.stream().filter(p -> p instanceof ServerboundMovePlayerPacket || p instanceof ServerboundMoveVehiclePacket)
				.map(p -> p.getClass().getSimpleName()).toList();
	}

	static long cameraUpdates() {
		return SENT.stream().filter(p -> p instanceof ServerboundCustomPayloadPacket c && c.payload() instanceof CameraUpdatePayload).count();
	}

	/** The last camera update sent, if any. */
	static Optional<CameraUpdatePayload> lastCameraUpdate() {
		return SENT.stream().filter(p -> p instanceof ServerboundCustomPayloadPacket c && c.payload() instanceof CameraUpdatePayload)
				.map(p -> (CameraUpdatePayload) ((ServerboundCustomPayloadPacket) p).payload()).reduce((first, second) -> second);
	}

	/** The sent starts and stops of sprinting, in order. */
	static List<Action> sprints() {
		return SENT.stream().filter(ServerboundPlayerCommandPacket.class::isInstance).map(p -> ((ServerboundPlayerCommandPacket) p).getAction())
				.filter(a -> a == Action.START_SPRINTING || a == Action.STOP_SPRINTING).toList();
	}

	/** Names of the sent packets, without those a player standing still sends too. */
	static List<String> actions() {
		return SENT.stream().map(p -> p.getClass().getSimpleName())
				.filter(n -> n.contains("Action") || n.contains("Attack") || n.contains("Interact") || n.contains("Punch")
						|| n.contains("Swing") || n.contains("Use") || n.contains("Pick") || n.contains("Carried"))
				.toList();
	}
}
