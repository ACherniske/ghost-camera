package ghostcam.client.ui;

import ghostcam.client.ui.ActionList.Row;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import ghostcam.core.zone.ZoneInfo.Person;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** Chooses a player who is online as an owner or viewer of a zone. */
class PlayersScreen extends ListScreen {
	private final String zone;
	private final boolean owner;

	PlayersScreen(String zone, boolean owner, @Nullable Screen parent) {
		super(ZoneScreen.text(owner ? "add_owner" : "add_viewer"), parent);
		this.zone = zone;
		this.owner = owner;
	}

	@Override
	protected @Nullable Object source() {
		var rights = ZoneEditor.zone(zone).flatMap(ZoneInfo::rights);
		if (rights.isEmpty() || minecraft.getConnection() == null) {
			return null;
		}
		var there = owner ? rights.get().owners() : rights.get().viewers().orElse(List.of());
		return minecraft.getConnection().getOnlinePlayers().stream().map(p -> new Person(p.getProfile().id(), p.getProfile().name()))
				.filter(p -> there.stream().noneMatch(t -> t.id().equals(p.id())))
				.sorted(Comparator.comparing(Person::name, String.CASE_INSENSITIVE_ORDER)).toList();
	}

	@Override
	@SuppressWarnings("unchecked")
	protected List<Row> rows() {
		var people = (List<Person>) source();
		return people.isEmpty() ? List.of(new Row(ZoneScreen.line("nobody"), null)) : people.stream().map(p -> new Row(p.name(), () -> {
			ZoneEditor.get().ask(new ZoneEdit.AddPlayer(zone, p.id(), owner));
			onClose();
		})).toList();
	}
}
