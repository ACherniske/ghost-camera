package ghostcam.server.command;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import ghostcam.core.geom.Box3i;
import ghostcam.core.rules.GhostSessionPolicy.Decision;
import ghostcam.core.view.ChunkPlanner;
import ghostcam.core.zone.AudioMode;
import ghostcam.core.zone.Zone;
import ghostcam.core.zone.ZoneEdits;
import ghostcam.net.CameraUpdatePayload;
import ghostcam.server.GhostSessions;
import ghostcam.server.Ops;
import ghostcam.server.ZoneBroadcast;
import ghostcam.server.ZoneStore;
import java.util.List;
import java.util.OptionalInt;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/**
 * /ghostcam: zones and ghost view without the client. Any player may use it, as far as the mod's own
 * permissions allow; only reload, and removing someone else's zone, need an admin.
 */
public final class GhostCamCommands {
	private static final SimpleCommandExceptionType OTHER_DIMENSION =
			new SimpleCommandExceptionType(Component.literal("Run this in the dimension you are in"));

	private GhostCamCommands() {
	}

	public static void register() {
		CommandRegistrationCallback.EVENT.register((dispatcher, context, environment) -> dispatcher.register(literal("ghostcam")
				.then(zone())
				.then(literal("view")
						.then(literal("off").executes(c -> viewOff(c.getSource())))
						.then(argument("pos", Vec3Argument.vec3()).executes(c -> view(c.getSource(), Vec3Argument.getVec3(c, "pos")))))
				.then(literal("reload")
						.requires(Commands.hasPermission(Ops.GAMEMASTER))
						.executes(c -> reload(c.getSource())))));
	}

	private static LiteralArgumentBuilder<CommandSourceStack> zone() {
		return literal("zone")
				.then(literal("create").then(argument("id", StringArgumentType.word())
						.then(argument("from", BlockPosArgument.blockPos())
								.then(argument("to", BlockPosArgument.blockPos()).executes(GhostCamCommands::createZone)))))
				.then(literal("addbox").then(argument("id", StringArgumentType.word())
						.then(argument("from", BlockPosArgument.blockPos())
								.then(argument("to", BlockPosArgument.blockPos()).executes(GhostCamCommands::addBox)))))
				.then(literal("remove").then(argument("id", StringArgumentType.word()).executes(GhostCamCommands::removeZone)))
				.then(literal("list").executes(c -> listZones(c.getSource())));
	}

	private static int createZone(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = playerInTheirDimension(c.getSource());
		var result = ZoneEdits.create(zones(c).registry(), sessions(c.getSource()).config(), player.getUUID(), id(c),
				player.level().dimension().identifier().toString(), box(c));
		return switch (result) {
			case ZoneEdits.Result.Ok(Zone zone) ->
				saved(c, "Created zone " + zone.id() + " (" + chunks(zone) + " chunks)");
			case ZoneEdits.Result.Rejected(String reason) -> failed(c.getSource(), "Can't create zone: " + reason);
		};
	}

	private static int addBox(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		ServerPlayer player = playerInTheirDimension(c.getSource());
		GhostSessions sessions = sessions(c.getSource());
		var result = ZoneEdits.addBox(zones(c).registry(), sessions.config(), player.getUUID(), id(c), box(c));
		return switch (result) {
			case ZoneEdits.Result.Ok(Zone zone) -> {
				sessions.refreshZone(zone);
				yield saved(c, "Added a box to zone " + zone.id() + " (" + chunks(zone) + " chunks)");
			}
			case ZoneEdits.Result.Rejected(String reason) -> failed(c.getSource(), "Can't add box: " + reason);
		};
	}

	private static int removeZone(CommandContext<CommandSourceStack> c) throws CommandSyntaxException {
		CommandSourceStack source = c.getSource();
		var registry = zones(c).registry();
		var result = Ops.GAMEMASTER.check(source.permissions())
				? ZoneEdits.removeAny(registry, id(c))
				: ZoneEdits.remove(registry, source.getPlayerOrException().getUUID(), id(c));
		return switch (result) {
			case ZoneEdits.Result.Ok(Zone zone) -> {
				sessions(source).endZone(zone.id(), "zone removed");
				yield saved(c, "Removed zone " + zone.id());
			}
			case ZoneEdits.Result.Rejected(String reason) -> failed(source, "Can't remove zone: " + reason);
		};
	}

	private static int listZones(CommandSourceStack source) {
		List<Zone> zones = ZoneStore.get(source.getServer()).registry().all();
		if (zones.isEmpty()) {
			reply(source, "No zones");
		}
		for (Zone zone : zones) {
			reply(source, zone.id() + " " + zone.dimension() + " " + zone.boxes().size() + " boxes, " + chunks(zone) + " chunks");
		}
		return zones.size();
	}

	/** The answer comes when the server decides, at the end of this tick. */
	private static int view(CommandSourceStack source, Vec3 pos) throws CommandSyntaxException {
		ServerPlayer player = playerInTheirDimension(source);
		var update = new CameraUpdatePayload(true, pos.x, pos.y, pos.z, 0f, 0f, player.level().dimension().identifier(),
				OptionalInt.empty(), AudioMode.CAMERA);
		sessions(source).submit(player, update, decision -> {
			switch (decision) {
				case Decision.Grant(String zoneId) -> reply(source, "Ghost view on in zone " + zoneId);
				case Decision.Deny(String reason) -> failed(source, "No ghost view: " + reason);
			}
		});
		return 1;
	}

	private static int viewOff(CommandSourceStack source) throws CommandSyntaxException {
		if (!sessions(source).exit(source.getPlayerOrException(), "turned off by command")) {
			return failed(source, "You are not in ghost view");
		}
		reply(source, "Ghost view off");
		return 1;
	}

	/** For commands with positions: "execute in" would measure them in a dimension the player is not in. */
	private static ServerPlayer playerInTheirDimension(CommandSourceStack source) throws CommandSyntaxException {
		ServerPlayer player = source.getPlayerOrException();
		if (source.getLevel() != player.level()) {
			throw OTHER_DIMENSION.create();
		}
		return player;
	}

	private static int reload(CommandSourceStack source) {
		boolean on = sessions(source).reloadConfig().enabled();
		source.sendSuccess(() -> Component.literal(on ? "Ghost Camera config reloaded"
				: "Ghost viewing is now OFF: the config turns it off, or has a mistake (see the server log)"), true);
		return 1;
	}

	/** Marks the edited zones for saving, tells the players' clients, and reports the edit, also to admins and the server log. */
	private static int saved(CommandContext<CommandSourceStack> c, String message) {
		zones(c).setDirty();
		ZoneBroadcast.sendToAll(c.getSource().getServer());
		c.getSource().sendSuccess(() -> Component.literal(message), true);
		return 1;
	}

	private static void reply(CommandSourceStack source, String message) {
		source.sendSuccess(() -> Component.literal(message), false);
	}

	private static int failed(CommandSourceStack source, String message) {
		source.sendFailure(Component.literal(message));
		return 0;
	}

	private static GhostSessions sessions(CommandSourceStack source) {
		return GhostSessions.get(source.getServer());
	}

	private static ZoneStore zones(CommandContext<CommandSourceStack> c) {
		return ZoneStore.get(c.getSource().getServer());
	}

	private static String id(CommandContext<CommandSourceStack> c) {
		return StringArgumentType.getString(c, "id");
	}

	/** The corners may be in chunks that are not loaded. */
	private static Box3i box(CommandContext<CommandSourceStack> c) {
		BlockPos from = BlockPosArgument.getBlockPos(c, "from");
		BlockPos to = BlockPosArgument.getBlockPos(c, "to");
		return Box3i.of(from.getX(), from.getY(), from.getZ(), to.getX(), to.getY(), to.getZ());
	}

	private static int chunks(Zone zone) {
		return ChunkPlanner.chunksOf(zone.boxes()).size();
	}
}
