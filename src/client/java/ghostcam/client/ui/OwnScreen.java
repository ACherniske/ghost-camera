package ghostcam.client.ui;

import ghostcam.client.mixin.BookScreenAccess;
import ghostcam.client.mixin.ContainerScreenAccess;
import ghostcam.net.OwnScreenPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.gui.screens.inventory.LecternScreen;

/** Tells the server what this player has on the screen, for those who follow them, as far as Minecraft does not. */
public final class OwnScreen {
	/** The mouse crosses many slots on its way: only where it stays so many ticks counts. */
	private static final int REST = 3;

	private static OwnScreenPayload told = OwnScreenPayload.NOTHING;
	private static int slot = -1;
	private static int rests;

	private OwnScreen() {
	}

	public static void register() {
		ClientPlayConnectionEvents.JOIN.register((listener, sender, client) -> told = OwnScreenPayload.NOTHING);
	}

	/** Once per game tick. */
	public static void tick() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.player == null || !ClientPlayNetworking.canSend(OwnScreenPayload.TYPE)) {
			return;
		}
		var now = of(minecraft.gui.screen());
		if (!now.equals(told)) {
			told = now;
			ClientPlayNetworking.send(now);
		}
	}

	private static OwnScreenPayload of(Screen screen) {
		// The slots of the creative inventory are not those that the server knows.
		if (screen instanceof AbstractContainerScreen<?> open && !(screen instanceof CreativeModeInventoryScreen)) {
			//? if >=26.4 {
			/*var widget = ((ContainerScreenAccess) open).ghostcam$widget();
			var hovered = widget == null ? null : widget.slot();
			*///?} else
			var hovered = ((ContainerScreenAccess) open).ghostcam$hovered();
			int at = hovered == null ? -1 : hovered.index;
			rests = at == slot ? rests + 1 : 0;
			slot = at;
			int menu = open.getMenu().containerId;
			int before = told.menu() == menu ? told.slot() : -1;
			return new OwnScreenPayload(screen instanceof InventoryScreen, menu, rests >= REST ? at : before, -1);
		}
		slot = -1;
		rests = 0;
		boolean book = screen instanceof BookViewScreen && !(screen instanceof LecternScreen);
		return book ? new OwnScreenPayload(false, 0, -1, ((BookScreenAccess) screen).ghostcam$page()) : OwnScreenPayload.NOTHING;
	}
}
