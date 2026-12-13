package ghostcam.core.zone;

import java.util.Set;
import java.util.UUID;

/** Who may do something: everyone, or a fixed list of players. */
public sealed interface Access {
	boolean allows(UUID player);

	record Everyone() implements Access {
		@Override
		public boolean allows(UUID player) {
			return true;
		}
	}

	record Listed(Set<UUID> players) implements Access {
		public Listed {
			players = Set.copyOf(players);
		}

		@Override
		public boolean allows(UUID player) {
			return players.contains(player);
		}
	}
}
