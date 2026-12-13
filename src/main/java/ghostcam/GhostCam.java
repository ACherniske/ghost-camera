package ghostcam;

import ghostcam.net.GhostNet;
import net.fabricmc.api.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class GhostCam implements ModInitializer {
	public static final String MOD_ID = "ghostcam";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		GhostNet.register();
		LOGGER.info("Ghost Camera loaded");
	}
}
