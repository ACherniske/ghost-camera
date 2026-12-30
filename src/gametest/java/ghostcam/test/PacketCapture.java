package ghostcam.test;

import io.netty.channel.embedded.EmbeddedChannel;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.protocol.BundlePacket;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.level.ServerPlayer;

/** Records the packets the server sends to a mock player made by {@link TestPlayers}. */
public final class PacketCapture {
	private final EmbeddedChannel channel;

	private PacketCapture(EmbeddedChannel channel) {
		this.channel = channel;
	}

	public static PacketCapture of(ServerPlayer player) {
		return new PacketCapture(TestPlayers.channelOf(player));
	}

	/**
	 * Every packet sent since the last drain, bundles unwrapped. Flushes first: during a server tick
	 * vanilla writes packets without flushing them (ServerCommonPacketListenerImpl.suspendFlushing).
	 */
	public List<Packet<?>> drain() {
		channel.runPendingTasks();
		channel.flushOutbound();
		List<Packet<?>> out = new ArrayList<>();
		Object msg;
		while ((msg = channel.readOutbound()) != null) {
			if (msg instanceof Packet<?> packet) {
				add(out, packet);
			}
		}
		return out;
	}

	/** Drains, then keeps the packets of one type. */
	public <T> List<T> ofType(Class<T> type) {
		return drain().stream().filter(type::isInstance).map(type::cast).toList();
	}

	private static void add(List<Packet<?>> out, Packet<?> packet) {
		if (packet instanceof BundlePacket<?> bundle) {
			for (Packet<?> sub : bundle.subPackets()) {
				add(out, sub);
			}
		} else {
			out.add(packet);
		}
	}
}
