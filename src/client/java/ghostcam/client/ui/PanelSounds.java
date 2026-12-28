package ghostcam.client.ui;

import ghostcam.net.TargetInfoPayload.OpenContainer;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.ItemStack;

/** The clicks that Minecraft plays for nobody but who makes them. All others come from the server. */
final class PanelSounds {
	private PanelSounds() {
	}

	static void changed(OpenContainer before, OpenContainer now) {
		if (!before.kind().equals(now.kind()) || !before.title().equals(now.title())) {
			return;
		}
		of(before, now).ifPresent(sound -> Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, 1)));
	}

	private static Optional<SoundEvent> of(OpenContainer before, OpenContainer now) {
		return Optional.ofNullable(switch (now.kind().map(Object::toString).orElse("")) {
			case "minecraft:stonecutter" -> chosen(before, now, 1) ? SoundEvents.UI_STONECUTTER_SELECT_RECIPE : null;
			case "minecraft:loom" -> chosen(before, now, 3) ? SoundEvents.UI_LOOM_SELECT_PATTERN : null;
			case "minecraft:merchant" -> number(now) >= 0 && number(now) != number(before) ? SoundEvents.UI_BUTTON_CLICK.value() : null;
			case "minecraft:crafter_3x3" -> number(now) != number(before) ? SoundEvents.UI_BUTTON_CLICK.value() : null;
			// That of a lectern is heard by all.
			case "ghostcam:book" -> number(now) != number(before) ? SoundEvents.BOOK_PAGE_TURN : null;
			default -> null;
		});
	}

	private static int number(OpenContainer open) {
		return open.numbers().isEmpty() ? -1 : open.numbers().getFirst();
	}

	/** Whether the same things make something else now. */
	private static boolean chosen(OpenContainer before, OpenContainer now, int result) {
		List<ItemStack> was = before.items();
		List<ItemStack> is = now.items();
		return is.size() > result && was.size() == is.size() && !is.get(result).isEmpty() && !ItemStack.matches(was.get(result), is.get(result))
				&& ItemStack.listMatches(was.subList(0, result), is.subList(0, result));
	}
}
