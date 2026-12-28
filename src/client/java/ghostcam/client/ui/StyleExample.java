package ghostcam.client.ui;

import ghostcam.core.camera.ClientSettings;
import ghostcam.core.run.RunClock;
import ghostcam.net.TargetDeathPayload;
import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** What a part of the picture looks like in a style, for the settings. The same code draws the real ones. */
final class StyleExample {
	private static final int RUN_TICKS = 1487;

	private StyleExample() {
	}

	/** In the middle of this space. */
	static void extract(GuiGraphicsExtractor graphics, ClientSettings.Part part, ClientSettings.Panel panel, int x, int y, int width, int height) {
		var look = PanelLook.valueOf(panel.name());
		var pose = graphics.pose();
		graphics.enableScissor(x, y, x + width, y + height);
		graphics.fill(x, y, x + width, y + height, 0x70000000);
		pose.pushMatrix();
		pose.translate(x + width / 2f, y + height / 2f);
		switch (part) {
			case CHESTS -> ContainerPanel.example(graphics, chest(), panel);
			case POPUPS -> Toasts.example(graphics, look, Component.translatable("ghostcam.info.found"), new ItemStack(Items.DIAMOND));
			case RUN_TIMER -> RunDisplay.draw(graphics, look, RunClock.State.RUNNING, RUN_TICKS);
			case DEATH_CARD -> Moments.example(graphics, look, new TargetDeathPayload(Component.translatable("ghostcam.settings.example_death"), RUN_TICKS, List.of(new ItemStack(Items.IRON_SWORD), new ItemStack(Items.GOLDEN_CARROT, 9), new ItemStack(Items.COMPASS)), 0));
			case MAP -> PlayerInfo.exampleMap(graphics, panel, height - 16);
		}
		pose.popMatrix();
		graphics.disableScissor();
	}

	private static OpenContainer chest() {
		var none = ItemStack.EMPTY;
		return new OpenContainer(Component.translatable("container.chest"), List.of(new ItemStack(Items.EMERALD, 12), none, new ItemStack(Items.IRON_PICKAXE), none, new ItemStack(Items.BREAD, 5), none, new ItemStack(Items.TORCH, 32), none, new ItemStack(Items.DIAMOND, 3)),
				none, none, Optional.of(Identifier.withDefaultNamespace("generic_3x3")), List.of(), Optional.empty());
	}
}
