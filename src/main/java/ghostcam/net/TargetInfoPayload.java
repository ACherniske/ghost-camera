package ghostcam.net;

import ghostcam.GhostCam;
import java.util.List;
import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;

/**
 * S2C, when it changes: what only the followed player's own client knows.
 *
 * @param food half drumsticks, 0 to 20
 * @param hotbar its nine items
 * @param container what is open in front of the player; their own inventory too, if their client says so
 */
public record TargetInfoPayload(int entityId, int food, List<MobEffectInstance> effects, int selected, List<ItemStack> hotbar, Optional<OpenContainer> container)
		implements CustomPacketPayload {
	/**
	 * @param items in the order of its slots
	 * @param carried what the mouse holds
	 * @param pointed what the mouse rests on, if the player has this mod too
	 * @param kind which kind of menu, as Minecraft calls it; empty if it has no name for it
	 * @param numbers what the menu shows besides: see {@code OpenScreen}
	 * @param page the open page of the book on a lectern
	 */
	public record OpenContainer(Component title, List<ItemStack> items, ItemStack carried, ItemStack pointed, Optional<Identifier> kind, List<Integer> numbers, Optional<Component> page) {
		static final StreamCodec<RegistryFriendlyByteBuf, OpenContainer> STREAM_CODEC = StreamCodec.composite(
				ComponentSerialization.STREAM_CODEC, OpenContainer::title,
				ItemStack.OPTIONAL_LIST_STREAM_CODEC, OpenContainer::items,
				ItemStack.OPTIONAL_STREAM_CODEC, OpenContainer::carried,
				ItemStack.OPTIONAL_STREAM_CODEC, OpenContainer::pointed,
				Identifier.STREAM_CODEC.apply(ByteBufCodecs::optional), OpenContainer::kind,
				ByteBufCodecs.VAR_INT.apply(ByteBufCodecs.list()), OpenContainer::numbers,
				ComponentSerialization.OPTIONAL_STREAM_CODEC, OpenContainer::page,
				OpenContainer::new);

		private boolean same(OpenContainer other) {
			return title.equals(other.title) && ItemStack.listMatches(items, other.items) && ItemStack.matches(carried, other.carried) && ItemStack.matches(pointed, other.pointed)
					&& kind.equals(other.kind) && numbers.equals(other.numbers) && page.equals(other.page);
		}
	}

	public static final Type<TargetInfoPayload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(GhostCam.MOD_ID, "target_info"));
	public static final StreamCodec<RegistryFriendlyByteBuf, TargetInfoPayload> STREAM_CODEC = StreamCodec.composite(
			ByteBufCodecs.VAR_INT, TargetInfoPayload::entityId,
			ByteBufCodecs.VAR_INT, TargetInfoPayload::food,
			MobEffectInstance.STREAM_CODEC.apply(ByteBufCodecs.list()), TargetInfoPayload::effects,
			ByteBufCodecs.VAR_INT, TargetInfoPayload::selected,
			ItemStack.OPTIONAL_LIST_STREAM_CODEC, TargetInfoPayload::hotbar,
			OpenContainer.STREAM_CODEC.apply(ByteBufCodecs::optional), TargetInfoPayload::container,
			TargetInfoPayload::new);

	/** Whether it says the same, but for the time that effects have left. */
	public boolean same(TargetInfoPayload other) {
		return entityId == other.entityId && food == other.food && selected == other.selected && ItemStack.listMatches(hotbar, other.hotbar)
				&& effects.size() == other.effects.size() && effects.stream().allMatch(e -> other.effects.stream().anyMatch(o -> o.getEffect().equals(e.getEffect()) && o.getAmplifier() == e.getAmplifier()))
				&& (container.isEmpty() ? other.container.isEmpty() : other.container.isPresent() && container.get().same(other.container.get()));
	}

	@Override
	public Type<TargetInfoPayload> type() {
		return TYPE;
	}
}
