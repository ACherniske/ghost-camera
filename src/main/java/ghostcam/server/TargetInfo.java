package ghostcam.server;

import ghostcam.net.TargetInfoPayload;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Tells viewers what the player they follow has in the hotbar, in front of them and in the blood. */
final class TargetInfo {
	/** Effects are sent again after so many ticks: the client counts their time itself, but milk or a second potion change it. */
	private static final int AGAIN = 20;

	private final Map<UUID, TargetInfoPayload> last = new HashMap<>();

	void tick(ServerPlayer viewer, ServerPlayer target, int tick, PayloadSink sink) {
		var now = of(target);
		var before = last.get(viewer.getUUID());
		if (before != null && now.same(before) && (now.effects().isEmpty() || tick % AGAIN != 0)) {
			return;
		}
		last.put(viewer.getUUID(), now);
		sink.send(viewer, now);
	}

	void forget(ServerPlayer viewer) {
		last.remove(viewer.getUUID());
	}

	/** With copies: the stacks go on changing. */
	private static TargetInfoPayload of(ServerPlayer target) {
		var inventory = target.getInventory();
		List<ItemStack> hotbar = IntStream.range(0, Inventory.getSelectionSize()).mapToObj(i -> inventory.getItem(i).copy()).toList();
		List<MobEffectInstance> effects = target.getActiveEffects().stream().filter(MobEffectInstance::showIcon).map(MobEffectInstance::new).toList();
		return new TargetInfoPayload(target.getId(), target.getFoodData().getFoodLevel(), effects, inventory.getSelectedSlot(), hotbar, container(target));
	}

	private static Optional<TargetInfoPayload.OpenContainer> container(ServerPlayer target) {
		if (!target.hasContainerOpen()) {
			return Optional.empty();
		}
		var menu = target.containerMenu;
		var items = menu.slots.stream().filter(s -> s.container != target.getInventory()).map(s -> s.getItem().copy()).toList();
		return items.isEmpty() ? Optional.empty() : Optional.of(new TargetInfoPayload.OpenContainer(title(target), items, menu.getCarried().copy()));
	}

	private static Component title(ServerPlayer target) {
		return ((MenuTitle) target).ghostcam$menuTitle();
	}
}
