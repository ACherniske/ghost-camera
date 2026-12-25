package ghostcam.client.ui;

import java.util.function.Consumer;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

/** Asks for the name of a camera. An empty name is replaced by the one it started with. */
public class NameScreen extends Screen {
	private static final Component NAME = Component.translatable("ghostcam.name.box");
	private static final int WIDTH = 200;
	private static final int HEIGHT = 20;
	private static final int GAP = 8;
	private static final int MAX_LENGTH = 32;

	private final String before;
	private final @Nullable Screen parent;
	private final Consumer<String> chosen;
	private EditBox box;

	/** {@code parent} is shown afterwards; null for the game. */
	public NameScreen(Component title, String before, @Nullable Screen parent, Consumer<String> chosen) {
		super(title);
		this.before = before;
		this.parent = parent;
		this.chosen = chosen;
	}

	@Override
	protected void init() {
		int left = (width - WIDTH) / 2;
		int top = height / 3;
		addRenderableWidget(new StringWidget((width - font.width(title)) / 2, top - font.lineHeight - GAP, font.width(title), font.lineHeight, title, font));
		// The old box keeps its text when the window changes size.
		EditBox old = box;
		box = new EditBox(font, left, top, WIDTH, HEIGHT, old, NAME);
		box.setMaxLength(MAX_LENGTH);
		if (old == null) {
			box.setValue(before);
			// All selected, so that typing replaces it.
			box.moveCursorToEnd(false);
			box.setHighlightPos(0);
		}
		addRenderableWidget(box);
		int button = (WIDTH - GAP) / 2;
		addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> done()).bounds(left, top + HEIGHT + GAP, button, HEIGHT).build());
		addRenderableWidget(Button.builder(CommonComponents.GUI_CANCEL, b -> onClose()).bounds(left + WIDTH - button, top + HEIGHT + GAP, button, HEIGHT).build());
	}

	@Override
	protected void setInitialFocus() {
		setInitialFocus(box);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (event.isConfirmation() && box.isFocused()) {
			done();
			return true;
		}
		return super.keyPressed(event);
	}

	@Override
	public void onClose() {
		minecraft.gui.setScreen(parent);
	}

	private void done() {
		String name = box.getValue().strip();
		chosen.accept(name.isEmpty() ? before : name);
		onClose();
	}
}
