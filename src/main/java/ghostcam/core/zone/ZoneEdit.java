package ghostcam.core.zone;

import ghostcam.core.geom.Box3i;
import java.util.Optional;
import java.util.UUID;

/** One change to a zone that a player asks for. {@link ZoneEdits#apply} decides whether it happens. */
public sealed interface ZoneEdit {
	/** The id of the zone; for a new one the server may have to choose another. */
	String zone();

	record Create(String name, String dimension, Box3i box) implements ZoneEdit {
		@Override
		public String zone() {
			return ZoneEdits.idFrom(name);
		}
	}

	record Delete(String zone) implements ZoneEdit {
	}

	record Rename(String zone, String name) implements ZoneEdit {
	}

	record AddBox(String zone, Box3i box) implements ZoneEdit {
	}

	record RemoveBox(String zone, Box3i box) implements ZoneEdit {
	}

	/** Whether everyone may view it. If not, the owners and the listed viewers may. */
	record OpenToAll(String zone, boolean open) implements ZoneEdit {
	}

	record AddPlayer(String zone, UUID player, boolean owner) implements ZoneEdit {
	}

	record RemovePlayer(String zone, UUID player, boolean owner) implements ZoneEdit {
	}

	record BroadcastGroup(String zone, Optional<String> group) implements ZoneEdit {
	}

	/** The camera's own id is not used: the server makes a free one from the name. */
	record AddCamera(String zone, Camera camera) implements ZoneEdit {
	}

	record RenameCamera(String zone, String camera, String name) implements ZoneEdit {
	}

	/** A camera with this id is there already. */
	record ChangeCamera(String zone, Camera camera) implements ZoneEdit {
	}

	record RemoveCamera(String zone, String camera) implements ZoneEdit {
	}

	/** An area with an unknown id is new, and gets a free id made from its name. */
	record PutArea(String zone, Area area) implements ZoneEdit {
	}

	record RemoveArea(String zone, String area) implements ZoneEdit {
	}

	/** Whether runs through an area are timed, or through the whole zone if none is named. */
	record TimeRuns(String zone, Optional<String> area, boolean on) implements ZoneEdit {
	}
}
