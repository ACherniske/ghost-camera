package ghostcam.client.ui;

import ghostcam.client.ui.ActionList.Action;
import ghostcam.client.ui.ActionList.Row;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.geom.Box3i;
import ghostcam.core.zone.Area;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.Screen;
import org.jspecify.annotations.Nullable;

/** One area of a zone: its boxes, and the cameras the director prefers there, the best first. */
class AreaScreen extends ListScreen {
	private record Source(Area area, List<Camera> cameras, Optional<Box3i> marked, boolean timed) {
	}

	private final String zone;
	private final String id;

	AreaScreen(String zone, Area area, @Nullable Screen parent) {
		super(ZoneScreen.text("area_title", area.name()), parent);
		this.zone = zone;
		this.id = area.id();
	}

	private Optional<ZoneInfo> zone() {
		return ZoneEditor.zone(zone).filter(z -> z.rights().isPresent());
	}

	private Optional<Area> area() {
		return zone().flatMap(z -> z.areas().stream().filter(a -> a.id().equals(id)).findFirst()).map(a -> ZoneEditor.get().expected(zone, a));
	}

	private boolean timed() {
		return zone().flatMap(ZoneInfo::rights).filter(r -> r.timer().areas().contains(id)).isPresent();
	}

	@Override
	protected @Nullable Object source() {
		return area().map(a -> new Source(a, zone().orElseThrow().cameras(), ZoneEditor.get().box(), timed())).orElse(null);
	}

	@Override
	protected List<Row> rows() {
		Area area = area().orElseThrow();
		var cameras = zone().orElseThrow().cameras();
		var rows = new ArrayList<Row>();
		rows.add(new Row(ZoneScreen.line("name", area.name()), () -> minecraft.gui.setScreen(new NameScreen(ZoneScreen.text("name_area"), area.name(), this,
				name -> put(name, area.boxes(), area.cameraIds())))));
		boolean timed = timed();
		rows.add(new Row(ZoneScreen.line(timed ? "area_timed" : "area_not_timed"), () -> ZoneEditor.get().ask(new ZoneEdit.TimeRuns(zone, Optional.of(id), !timed))));
		for (int i = 0; i < area.boxes().size(); i++) {
			Box3i box = area.boxes().get(i);
			String label = ZoneScreen.line("box", i + 1, ZoneEditor.describe(box));
			rows.add(area.boxes().size() == 1 ? new Row(label, null)
					: new Row(label, null, new Action(ZoneScreen.text("remove"), () -> put(area.name(), without(area.boxes(), box), area.cameraIds()))));
		}
		ZoneEditor.get().box().ifPresent(box -> rows.add(new Row(ZoneScreen.line("add_box"), () -> put(area.name(), with(area.boxes(), box), area.cameraIds()))));
		for (int i = 0; i < area.cameraIds().size(); i++) {
			String camera = area.cameraIds().get(i);
			var remove = new Action(ZoneScreen.text("remove"), () -> put(area.name(), area.boxes(), without(area.cameraIds(), camera)));
			String label = ZoneScreen.line("area_camera", i + 1, name(cameras, camera));
			int place = i;
			rows.add(i == 0 ? new Row(label, null, remove)
					: new Row(label, null, new Action(ZoneScreen.text("earlier"), () -> put(area.name(), area.boxes(), earlier(area.cameraIds(), place))), remove));
		}
		cameras.stream().filter(c -> !area.cameraIds().contains(c.id()))
				.forEach(c -> rows.add(new Row(ZoneScreen.line("use_camera", c.name()), () -> put(area.name(), area.boxes(), with(area.cameraIds(), c.id())))));
		return rows;
	}

	private void put(String name, List<Box3i> boxes, List<String> cameras) {
		ZoneEditor.get().ask(new ZoneEdit.PutArea(zone, new Area(id, name, boxes, cameras)));
	}

	private static String name(List<Camera> cameras, String id) {
		return cameras.stream().filter(c -> c.id().equals(id)).map(Camera::name).findFirst().orElse(id);
	}

	private static <T> List<T> with(List<T> list, T one) {
		var all = new ArrayList<>(list);
		all.add(one);
		return all;
	}

	private static <T> List<T> without(List<T> list, T one) {
		return list.stream().filter(x -> !x.equals(one)).toList();
	}

	private static List<String> earlier(List<String> list, int place) {
		var all = new ArrayList<>(list);
		all.add(place - 1, all.remove(place));
		return all;
	}
}
