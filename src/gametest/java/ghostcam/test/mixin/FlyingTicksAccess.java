package ghostcam.test.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How long the server thinks a player, or what they steer, has been flying. Past 80 it kicks them. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface FlyingTicksAccess {
	@Accessor("aboveGroundTickCount")
	int ghostcamtest$body();

	@Accessor("aboveGroundTickCount")
	void ghostcamtest$setBody(int ticks);

	@Accessor("aboveGroundVehicleTickCount")
	int ghostcamtest$vehicle();

	@Accessor("aboveGroundVehicleTickCount")
	void ghostcamtest$setVehicle(int ticks);
}
