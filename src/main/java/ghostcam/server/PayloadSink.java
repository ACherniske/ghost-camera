package ghostcam.server;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Where ghost session payloads go; game tests swap in a recorder. */
public interface PayloadSink {
	void send(ServerPlayer player, CustomPacketPayload payload);

	/** Sends through Fabric networking, and only to clients that registered the payload (vanilla clients get nothing). */
	static PayloadSink fabric() {
		return (player, payload) -> {
			if (ServerPlayNetworking.canSend(player, payload.type())) {
				ServerPlayNetworking.send(player, payload);
			}
		};
	}
}
