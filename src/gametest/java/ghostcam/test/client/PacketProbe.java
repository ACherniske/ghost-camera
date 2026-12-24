package ghostcam.test.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.minecraft.network.protocol.Packet;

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

	/** Names of the sent packets, without those a player standing still sends too. */
	static List<String> actions() {
		return SENT.stream().map(p -> p.getClass().getSimpleName())
				.filter(n -> n.contains("Action") || n.contains("Attack") || n.contains("Interact") || n.contains("Punch")
						|| n.contains("Swing") || n.contains("Use") || n.contains("Pick") || n.contains("Carried"))
				.toList();
	}
}
