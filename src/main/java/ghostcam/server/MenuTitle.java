package ghostcam.server;

import net.minecraft.network.chat.Component;

/** The title over the menu a player opened last, which Minecraft only sends to that player. */
public interface MenuTitle {
	Component ghostcam$menuTitle();
}
