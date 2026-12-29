package ghostcam.server;

import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;

/** Who counts as an operator. */
public final class Ops {
	public static final PermissionCheck GAMEMASTER = new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER);

	private Ops() {
	}
}
