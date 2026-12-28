package ghostcam.client.ui;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.ui.ActionList.Action;
import ghostcam.client.ui.ActionList.Row;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Everything about one zone, for its owners. */
public class ZoneScreen extends ListScreen {
	private record Source(ZoneInfo zone, Optional<Box3i> marked, boolean outlined, boolean camera) {
	}

	private final String id;

	public ZoneScreen(ZoneInfo zone, @Nullable Screen parent) {
		super(Component.translatable("ghostcam.zone.title", zone.name()), parent);
		this.id = zone.id();
	}

	static Component text(String key, Object... values) {
		return Component.translatable("ghostcam.zone." + key, values);
	}

	static String line(String key, Object... values) {
		return text(key, values).getString();
	}

	private static void ask(ZoneEdit edit) {
		ZoneEditor.get().ask(edit);
	}

	/** Gone, or not the player's to edit any more: null. */
	@Override
	protected @Nullable Object source() {
		return ZoneEditor.zone(id).filter(z -> z.rights().isPresent())
				.map(z -> new Source(z, ZoneEditor.get().box(), ZoneEditor.get().outlined(id), CameraRig.get().active())).orElse(null);
	}

	@Override
	protected List<Row> rows() {
		ZoneInfo zone = ZoneEditor.zone(id).orElseThrow();
		var rights = zone.rights().orElseThrow();
		var marked = ZoneEditor.get().box();
		var rows = new ArrayList<Row>();
		boolean outlined = ZoneEditor.get().outlined(id);
		rows.add(new Row(line("name", zone.name()), () -> name("rename", zone.name(), n -> ask(new ZoneEdit.Rename(id, n)))));
		rows.add(new Row(line(outlined ? "outlines_on" : "outlines_off"), () -> ZoneEditor.get().outline(id, !outlined)));
		for (int i = 0; i < zone.boxes().size(); i++) {
			Box3i box = zone.boxes().get(i);
			String label = line("box", i + 1, ZoneEditor.describe(box));
			rows.add(zone.boxes().size() == 1 ? new Row(label, null) : new Row(label, null, remove(label, new ZoneEdit.RemoveBox(id, box))));
		}
		marked.ifPresent(box -> rows.add(new Row(line("add_box"), () -> ask(new ZoneEdit.AddBox(id, box)))));

		for (Camera camera : zone.cameras()) {
			rows.add(new Row(line("camera", camera.name()), () -> {
				minecraft.gui.setScreen(null);
				CameraRig.get().goTo(new Saved(0, zone.dimension(), camera));
			}, new Action(text("rename"), () -> name("rename_camera", camera.name(), n -> ask(new ZoneEdit.RenameCamera(id, camera.id(), n)))),
					remove(line("camera", camera.name()), new ZoneEdit.RemoveCamera(id, camera.id()))));
		}
		if (CameraRig.get().active()) {
			rows.add(new Row(line("add_camera"), this::addCamera));
		}

		for (Area area : zone.areas()) {
			rows.add(new Row(line("area", area.name(), area.cameraIds().size()), () -> minecraft.gui.setScreen(new AreaScreen(id, area, this)),
					remove(line("area", area.name(), area.cameraIds().size()), new ZoneEdit.RemoveArea(id, area.id()))));
		}
		marked.ifPresent(box -> rows.add(new Row(line("add_area"),
				() -> name("name_area", line("area_default", zone.areas().size() + 1), n -> ask(new ZoneEdit.PutArea(id, new Area("", n, List.of(box), List.of())))))));

		boolean timed = rights.timer().everywhere();
		int areas = (int) zone.areas().stream().filter(a -> rights.timer().areas().contains(a.id())).count();
		rows.add(new Row(timed ? line("timer_everywhere") : areas == 0 ? line("timer_off") : line("timer_areas", areas), () -> ask(new ZoneEdit.TimeRuns(id, Optional.empty(), !timed))));

		boolean open = rights.viewers().isEmpty();
		rows.add(new Row(line(open ? "open" : "closed"), () -> ask(new ZoneEdit.OpenToAll(id, !open))));
		rights.viewers().ifPresent(viewers -> {
			viewers.forEach(p -> rows.add(new Row(line("viewer", p.name()), null, take(p, false))));
			rows.add(new Row(line("add_viewer"), () -> minecraft.gui.setScreen(new PlayersScreen(id, false, this))));
		});
		rights.owners().forEach(p -> rows.add(rights.owners().size() == 1 ? new Row(line("owner", p.name()), null) : new Row(line("owner", p.name()), null, take(p, true))));
		rows.add(new Row(line("add_owner"), () -> minecraft.gui.setScreen(new PlayersScreen(id, true, this))));

		Runnable setGroup = () -> name("name_group", rights.broadcastGroup().orElse(""), n -> {
			if (!n.isBlank()) {
				ask(new ZoneEdit.BroadcastGroup(id, Optional.of(n)));
			}
		});
		rows.add(rights.broadcastGroup().map(g -> new Row(line("group", g), setGroup, new Action(text("clear"), () -> ask(new ZoneEdit.BroadcastGroup(id, Optional.empty())))))
				.orElseGet(() -> new Row(line("no_group"), setGroup)));
		rows.add(new Row(line("delete"), () -> confirm(minecraft, this, text("delete_title", zone.name()), text("delete_text"), () -> ask(new ZoneEdit.Delete(id)))));
		return rows;
	}

	private Action take(ZoneInfo.Person person, boolean owner) {
		return remove(line(owner ? "owner" : "viewer", person.name()), new ZoneEdit.RemovePlayer(id, person.id(), owner));
	}

	/** Asks first, as it cannot be taken back. */
	private Action remove(String what, ZoneEdit edit) {
		return new Action(text("remove"), () -> confirm(minecraft, this, text("remove_title"), Component.literal(what), () -> ask(edit)));
	}

	private void name(String title, String before, Consumer<String> chosen) {
		minecraft.gui.setScreen(new NameScreen(text(title), before, this, chosen));
	}

	/** The picture of this moment, as the camera may go on while the name is typed. */
	private void addCamera() {
		var shot = CameraFile.shot(Minecraft.getInstance());
		int number = ZoneEditor.zone(id).map(z -> z.cameras().size()).orElse(0) + 1;
		name("name_camera", Component.translatable("ghostcam.name.default", number).getString(), n -> ask(new ZoneEdit.AddCamera(id,
				new Camera("", n, shot.pose().pos(), shot.pose().yaw(), shot.pose().pitch(), shot.fov(), shot.kind()))));
	}
}
