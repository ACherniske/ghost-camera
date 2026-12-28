package ghostcam.client.ui;

import ghostcam.client.camera.CameraFile;
import ghostcam.client.camera.CameraRig;
import ghostcam.client.ui.ActionList.Action;
import ghostcam.client.ui.ActionList.Row;
import ghostcam.client.zone.ZoneEditor;
import ghostcam.core.camera.CameraPose;
import ghostcam.core.camera.SavedCameras;
import ghostcam.core.camera.SavedCameras.Saved;
import ghostcam.core.zone.Camera;
import ghostcam.core.zone.CameraKind;
import ghostcam.core.zone.ZoneEdit;
import ghostcam.core.zone.ZoneInfo;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Everything about one camera: one of the player's own, or a shared one of a zone they may edit. */
abstract class CameraScreen extends ListScreen {
	private static final double MIN_FOV = 30;
	private static final double MAX_FOV = 110;

	private record Source(Saved camera, boolean shot, List<ZoneInfo> zones) {
	}

	private CameraScreen(String name, @Nullable Screen parent) {
		super(text("title", name), parent);
	}

	/** It may be gone. */
	protected abstract Optional<Saved> camera();

	protected abstract void change(Saved changed);

	protected abstract void remove();

	/** What only this kind of camera has. */
	protected abstract List<Row> more(Saved camera);

	private static Component text(String key, Object... values) {
		return Component.translatable("ghostcam.camera." + key, values);
	}

	private static String line(String key, Object... values) {
		return text(key, values).getString();
	}

	@Override
	protected @Nullable Object source() {
		return camera().map(c -> new Source(c, CameraRig.get().active(), ZoneEditor.editable())).orElse(null);
	}

	@Override
	protected List<Row> rows() {
		var saved = camera().orElseThrow();
		var c = saved.camera();
		var rows = new ArrayList<Row>();
		rows.add(new Row(line("show"), () -> {
			minecraft.gui.setScreen(null);
			CameraRig.get().goTo(saved);
		}));
		rows.add(new Row(line("name", c.name()), () -> ask("rename", c.name(), name -> put(saved, new Camera(c.id(), name, c.pos(), c.yaw(), c.pitch(), c.fov(), c.kind())))));
		Runnable setFov = () -> ask("set_fov", String.valueOf(Math.round(c.fov() == null ? minecraft.options.fov().get() : c.fov())), typed -> fov(typed)
				.ifPresentOrElse(fov -> put(saved, withFov(c, fov)), () -> CameraFile.tell(text("bad_fov"))));
		rows.add(c.fov() == null ? new Row(line("own_fov"), setFov)
				: new Row(line("fov", Math.round(c.fov())), setFov, new Action(text("use_own"), () -> put(saved, withFov(c, null)))));
		boolean looks = c.kind() == CameraKind.LOOK_AT_TARGET;
		rows.add(new Row(line(looks ? "looks" : "looks_not"), () -> put(saved, new Camera(c.id(), c.name(), c.pos(), c.yaw(), c.pitch(), c.fov(), looks ? CameraKind.FIXED : CameraKind.LOOK_AT_TARGET))));
		if (CameraRig.get().active()) {
			rows.add(new Row(line("replace"), () -> replace(saved)));
		} else {
			rows.add(new Row(line("replace_off"), null));
		}
		rows.addAll(more(saved));
		rows.add(new Row(line("remove"), () -> confirm(minecraft, this, text("remove_title", c.name()), text("remove_text"), this::remove)));
		return rows;
	}

	private static Camera withFov(Camera c, @Nullable Double fov) {
		return new Camera(c.id(), c.name(), c.pos(), c.yaw(), c.pitch(), fov, c.kind());
	}

	private static Optional<Double> fov(String typed) {
		try {
			double fov = Double.parseDouble(typed.strip().replace(',', '.'));
			return fov >= MIN_FOV && fov <= MAX_FOV ? Optional.of(fov) : Optional.empty();
		} catch (NumberFormatException e) {
			return Optional.empty();
		}
	}

	private void put(Saved before, Camera changed) {
		change(new Saved(before.number(), before.dimension(), changed));
	}

	/** Asks first, as the old shot cannot be brought back. The shot is that of the moment of the question. */
	private void replace(Saved old) {
		var shot = CameraFile.shot(minecraft);
		CameraPose pose = shot.pose();
		confirm(minecraft, this, text("replace_title", old.camera().name()), text("replace_text"), () -> change(new Saved(old.number(), shot.dimension(),
				new Camera(old.camera().id(), old.camera().name(), pose.pos(), pose.yaw(), pose.pitch(), shot.fov(), shot.kind()))));
	}

	private void ask(String title, String before, Consumer<String> chosen) {
		minecraft.gui.setScreen(new NameScreen(text(title), before, this, chosen));
	}

	/** One of the player's own. */
	static CameraScreen own(int number, String name, @Nullable Screen parent) {
		return new Own(number, name, parent);
	}

	static CameraScreen shared(ZoneInfo zone, Camera camera, @Nullable Screen parent) {
		return new Shared(zone.id(), camera, parent);
	}

	private static final class Own extends CameraScreen {
		private int number;

		private Own(int number, String name, @Nullable Screen parent) {
			super(name, parent);
			this.number = number;
		}

		@Override
		protected Optional<Saved> camera() {
			return CameraFile.get().cameras().get(number);
		}

		@Override
		protected void change(Saved changed) {
			CameraFile.get().change(changed);
		}

		@Override
		protected void remove() {
			CameraFile.get().remove(number);
		}

		@Override
		protected List<Row> more(Saved saved) {
			var c = saved.camera();
			var rows = new ArrayList<Row>();
			rows.add(new Row(line("number", number), () -> minecraft.gui.setScreen(new NumberScreen(this))));
			for (ZoneInfo zone : ZoneEditor.editable()) {
				if (zone.dimension().equals(saved.dimension()) && zone.contains(c.pos())) {
					rows.add(new Row(line("share", zone.name()), () -> ZoneEditor.get().ask(new ZoneEdit.AddCamera(zone.id(), c))));
				}
			}
			return rows;
		}
	}

	/** Which key shows it. A camera that has the key already gets the old one. */
	private static final class NumberScreen extends ListScreen {
		private final Own camera;

		private NumberScreen(Own camera) {
			super(text("choose_number"), camera);
			this.camera = camera;
		}

		@Override
		protected Object source() {
			return CameraFile.get().cameras().all();
		}

		@Override
		protected List<Row> rows() {
			var cameras = CameraFile.get().cameras();
			return IntStream.rangeClosed(1, SavedCameras.MAX).mapToObj(n -> new Row(cameras.get(n).map(c -> n + ": " + c.camera().name()).orElseGet(() -> line("free", n)), n == camera.number ? null : () -> {
				CameraFile.get().move(camera.number, n);
				camera.number = n;
				onClose();
			})).toList();
		}
	}

	private static final class Shared extends CameraScreen {
		private final String zone;
		private final String id;

		private Shared(String zone, Camera camera, @Nullable Screen parent) {
			super(camera.name(), parent);
			this.zone = zone;
			this.id = camera.id();
		}

		@Override
		protected Optional<Saved> camera() {
			return ZoneEditor.zone(zone).filter(z -> z.rights().isPresent())
					.flatMap(z -> z.cameras().stream().filter(c -> c.id().equals(id)).findFirst().map(c -> new Saved(0, z.dimension(), c)));
		}

		@Override
		protected void change(Saved changed) {
			if (camera().filter(c -> c.dimension().equals(changed.dimension())).isEmpty()) {
				CameraFile.tell(Component.translatable("ghostcam.edit.refused.outside_the_zone"));
				return;
			}
			ZoneEditor.get().ask(new ZoneEdit.ChangeCamera(zone, changed.camera()));
		}

		@Override
		protected void remove() {
			ZoneEditor.get().ask(new ZoneEdit.RemoveCamera(zone, id));
		}

		@Override
		protected List<Row> more(Saved camera) {
			return List.of(new Row(line("in_zone", ZoneEditor.zone(zone).map(ZoneInfo::name).orElse(zone)), null));
		}
	}
}
