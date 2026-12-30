package ghostcam.core.camera;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Files a player may have edited by hand, so nothing in them is lost. */
final class PlayerFile {
	private PlayerFile() {
	}

	/** Copies the file next to itself, unless an earlier copy has the same bytes. */
	static Path backUp(Path file) throws IOException {
		if (!Files.isRegularFile(file)) {
			throw new IOException("not a file: " + file);
		}
		for (int i = 1; ; i++) {
			Path copy = file.resolveSibling(file.getFileName() + ".broken" + (i == 1 ? "" : i));
			if (!Files.exists(copy)) {
				return Files.copy(file, copy);
			}
			if (Files.mismatch(file, copy) < 0) {
				return copy;
			}
		}
	}

	/** Writes a second file and swaps it in, so a crash never leaves half a file. */
	static void write(Path file, String text) throws IOException {
		Files.createDirectories(file.getParent());
		Path next = file.resolveSibling(file.getFileName() + ".tmp");
		Files.writeString(next, text);
		Files.move(next, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
	}
}
