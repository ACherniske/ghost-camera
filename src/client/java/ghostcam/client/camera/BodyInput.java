package ghostcam.client.camera;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.ToggleKeyMapping;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.entity.player.Inventory;

/** Takes the player's input away from the body, and gives it back. */
public final class BodyInput {
	private BodyInput() {
	}

	/** Ends what the held keys started. Without this the body walks on, as Minecraft only fades its last input. */
	static void stop(Minecraft minecraft, LocalPlayer body) {
		// A held body never asks the keys again, and the server must hear that they were let go.
		body.input.keyPresses = Input.EMPTY;
		body.xxa = 0;
		body.zza = 0;
		body.setJumping(false);
		body.setSprinting(false);
		minecraft.gameMode.stopDestroyBlock();
		// The off hand has no way to stop without letting go, which would shoot a drawn bow.
		if (body.isUsingItem() && body.getUsedItemHand() == InteractionHand.MAIN_HAND) {
			putAwayUsedItem(body);
		}
	}

	/** Letting go would shoot a drawn bow or throw a trident. Changing the slot does not, so change it and change back: the server puts the item away and says so. */
	private static void putAwayUsedItem(LocalPlayer body) {
		int slot = body.getInventory().getSelectedSlot();
		body.connection.send(new ServerboundSetCarriedItemPacket((slot + 1) % Inventory.getSelectionSize()));
		body.connection.send(new ServerboundSetCarriedItemPacket(slot));
	}

	/** Lets go of every key, so one held for flying does not move the body. It counts again when pressed again. */
	static void releaseKeys(Options options) {
		boolean toggleHeld = Keys.TOGGLE.isDown();
		KeyMapping.releaseAll();
		// Else the next repeat of the held key looks like a new press.
		Keys.TOGGLE.setDown(toggleHeld);
		forgetToggled(options.keyShift);
		forgetToggled(options.keySprint);
	}

	/** Minecraft turns a released toggle key back on when the next screen closes. Asking makes it forget. */
	private static void forgetToggled(KeyMapping key) {
		if (key instanceof ToggleKeyMapping toggle) {
			toggle.shouldRestoreStateOnScreenClosed();
		}
	}

	/** Drops the presses Minecraft would act on for the body, now or once the camera is off. */
	public static void ignorePresses(Options options) {
		// Letting go of a toggle key does not clear its presses.
		drain(options.keyAttack);
		drain(options.keyUse);
		drain(options.keyDrop);
		drain(options.keySwapOffhand);
		drain(options.keyInventory);
		drain(options.keyTogglePerspective);
		for (KeyMapping slot : options.keyHotbarSlots) {
			drain(slot);
		}
	}

	private static void drain(KeyMapping key) {
		while (key.consumeClick()) {
			// Only counts down.
		}
	}
}
