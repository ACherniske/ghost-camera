package ghostcam.server;

import ghostcam.net.OwnScreenPayload;
import net.minecraft.network.chat.Component;

/** What Minecraft's server does not remember of the menus of a player. */
public interface MenuMemory {
	/** The title over the menu the player opened last, which Minecraft only sends to that player. */
	Component ghostcam$menuTitle();

	/** Whether the player looks at their own inventory. */
	boolean ghostcam$inventoryOpen();

	void ghostcam$setInventoryOpen(boolean open);

	/** What the player's own client has told, if it has this mod. */
	OwnScreenPayload ghostcam$ownScreen();

	void ghostcam$setOwnScreen(OwnScreenPayload screen);
}
