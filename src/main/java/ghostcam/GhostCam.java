package ghostcam;

import ghostcam.net.CameraUpdatePayload;
import ghostcam.net.GhostNet;
import ghostcam.net.OwnScreenPayload;
import ghostcam.net.StayingMobsPayload;
import ghostcam.net.ZoneEditPayload;
import ghostcam.server.GhostLifecycle;
import ghostcam.server.GhostSessions;
import ghostcam.server.MenuMemory;
import ghostcam.server.PayloadSink;
import ghostcam.server.StayingMobs;
import ghostcam.server.command.GhostCamCommands;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GhostCam implements ModInitializer {
	public static final String MOD_ID = "ghostcam";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		GhostNet.register();
		ServerLifecycleEvents.SERVER_STARTED.register(server -> {
			var configFile = FabricLoader.getInstance().getConfigDir().resolve("ghostcam-server.json");
			GhostSessions.start(server, new GhostSessions(configFile, PayloadSink.fabric()));
		});
		ServerLifecycleEvents.SERVER_STOPPED.register(GhostSessions::stop);
		ServerTickEvents.END_SERVER_TICK.register(server -> GhostSessions.get(server).tick(server));
		GhostLifecycle.register();
		GhostCamCommands.register();
		ServerPlayNetworking.registerGlobalReceiver(CameraUpdatePayload.TYPE,
				(payload, context) -> GhostSessions.get(context.server()).submit(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(ZoneEditPayload.TYPE,
				(payload, context) -> GhostSessions.get(context.server()).edit(context.player(), payload));
		ServerPlayNetworking.registerGlobalReceiver(OwnScreenPayload.TYPE, (payload, context) -> ((MenuMemory) context.player()).ghostcam$setOwnScreen(payload));
		ServerPlayNetworking.registerGlobalReceiver(StayingMobsPayload.TYPE, (payload, context) -> context.responseSender().sendPacket(StayingMobs.among(context.player(), payload)));
		LOGGER.info("Ghost Camera loaded");
	}
}
