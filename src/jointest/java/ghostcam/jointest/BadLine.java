package ghostcam.jointest;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.Arrays;
import java.util.Random;
import java.util.concurrent.LinkedBlockingQueue;

/** Passes on to the server what comes in, and back: late, unevenly so, and now and then not at all for a second. */
final class BadLine {
	/** Milliseconds one way. */
	private static final int LATE = 60;
	private static final int UNEVEN = 120;
	private static final int STOPS_EVERY = 6000;
	private static final int STOPS_FOR = 1000;

	private final ServerSocket socket;

	BadLine(int to) throws IOException {
		socket = new ServerSocket(0, 1, InetAddress.getLoopbackAddress());
		start(() -> {
			Socket in = socket.accept();
			var out = new Socket(InetAddress.getLoopbackAddress(), to);
			in.setTcpNoDelay(true);
			out.setTcpNoDelay(true);
			pass(in, out);
			pass(out, in);
		});
	}

	int port() {
		return socket.getLocalPort();
	}

	private record Part(byte[] bytes, long due) {
	}

	private static void pass(Socket from, Socket to) {
		var parts = new LinkedBlockingQueue<Part>();
		start(() -> {
			var random = new Random(1);
			byte[] buffer = new byte[65536];
			long due = 0;
			for (int read = from.getInputStream().read(buffer); read >= 0; read = from.getInputStream().read(buffer)) {
				long now = System.currentTimeMillis();
				long stop = now % STOPS_EVERY < STOPS_FOR ? STOPS_FOR - now % STOPS_EVERY : 0;
				// Nothing overtakes what was sent before.
				due = Math.max(due, now + LATE + random.nextInt(UNEVEN) + stop);
				parts.add(new Part(Arrays.copyOf(buffer, read), due));
			}
			parts.add(new Part(new byte[0], due));
		});
		start(() -> {
			for (Part part = parts.take(); part.bytes.length > 0; part = parts.take()) {
				Thread.sleep(Math.max(0, part.due - System.currentTimeMillis()));
				to.getOutputStream().write(part.bytes);
			}
			to.close();
		});
	}

	private interface Work {
		void run() throws IOException, InterruptedException;
	}

	private static void start(Work work) {
		var thread = new Thread(() -> {
			try {
				work.run();
			} catch (IOException | InterruptedException e) {
				// The game or the server has gone.
			}
		}, "bad line");
		thread.setDaemon(true);
		thread.start();
	}
}
