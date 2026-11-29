package dev.orbit.cosmetic.common.discord;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.jspecify.annotations.Nullable;

import java.io.Closeable;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.net.StandardProtocolFamily;
import java.net.UnixDomainSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Discord's local socket (a named pipe on Windows): frames of an opcode and a length (little-endian), then JSON. One
 * thread may read while another writes.
 */
public abstract class DiscordPipe implements Closeable {
	public static final int HANDSHAKE = 0;
	public static final int FRAME = 1;
	public static final int CLOSE = 2;
	public static final int PING = 3;
	public static final int PONG = 4;

	/** One message from Discord. */
	public record Message(int op, JsonObject json) {
	}

	abstract void writeBytes(byte[] bytes) throws IOException;

	abstract void readFully(byte[] bytes) throws IOException;

	public synchronized void write(int op, JsonObject json) throws IOException {
		byte[] body = json.toString().getBytes(StandardCharsets.UTF_8);
		ByteBuffer frame = ByteBuffer.allocate(8 + body.length).order(ByteOrder.LITTLE_ENDIAN);
		frame.putInt(op).putInt(body.length).put(body);
		writeBytes(frame.array());
	}

	/** Waits for the next message. */
	public Message read() throws IOException {
		byte[] header = new byte[8];
		readFully(header);
		ByteBuffer numbers = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN);
		int op = numbers.getInt(0);
		int length = numbers.getInt(4);
		if (length < 0 || length > 1 << 20) {
			throw new IOException("Unexpected answer from Discord");
		}
		byte[] body = new byte[length];
		readFully(body);
		try {
			return new Message(op, JsonParser.parseString(new String(body, StandardCharsets.UTF_8)).getAsJsonObject());
		} catch (RuntimeException e) {
			throw new IOException("Unexpected answer from Discord");
		}
	}

	/** Says hello as an application; the answer is READY (or a reason to close). */
	public Message handshake(String application) throws IOException {
		JsonObject hello = new JsonObject();
		hello.addProperty("v", 1);
		hello.addProperty("client_id", application);
		write(HANDSHAKE, hello);
		return read();
	}

	/** The first Discord there is, or null. */
	public static @Nullable DiscordPipe open() {
		for (int i = 0; i < places().size(); i++) {
			DiscordPipe pipe = open(places().get(i));
			if (pipe != null) {
				return pipe;
			}
		}
		return null;
	}

	/** Where Discord clients listen (several may run): what {@link #open(String)} takes. */
	public static List<String> places() {
		List<String> places = new ArrayList<>();
		boolean windows = windows();
		for (int i = 0; i < 10; i++) {
			if (windows) {
				places.add("\\\\.\\pipe\\discord-ipc-" + i);
				continue;
			}
			for (Path folder : unixFolders()) {
				Path socket = folder.resolve("discord-ipc-" + i);
				if (Files.exists(socket) && !places.contains(socket.toString())) {
					places.add(socket.toString());
				}
			}
		}
		return places;
	}

	public static @Nullable DiscordPipe open(String place) {
		try {
			if (windows()) {
				return new WindowsPipe(new RandomAccessFile(place, "rw"));
			}
			SocketChannel channel = SocketChannel.open(StandardProtocolFamily.UNIX);
			try {
				channel.connect(UnixDomainSocketAddress.of(place));
				return new UnixPipe(channel);
			} catch (IOException e) {
				channel.close();
				throw e;
			}
		} catch (IOException e) {
			return null;
		}
	}

	private static boolean windows() {
		return System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("win");
	}

	/** Where Discord puts its socket: the runtime and temp folders, and inside them Flatpak and Snap installs. */
	private static List<Path> unixFolders() {
		List<Path> roots = new ArrayList<>();
		for (String name : new String[] {"XDG_RUNTIME_DIR", "TMPDIR", "TMP", "TEMP"}) {
			String value = System.getenv(name);
			if (value != null && !value.isBlank()) {
				roots.add(Path.of(value));
			}
		}
		roots.add(Path.of("/tmp"));
		List<Path> folders = new ArrayList<>();
		for (Path root : roots) {
			folders.add(root);
			folders.add(root.resolve("app/com.discordapp.Discord"));
			folders.add(root.resolve("app/dev.vencord.Vesktop"));
			folders.add(root.resolve("snap.discord"));
		}
		return folders;
	}

	private static final class UnixPipe extends DiscordPipe {
		private final SocketChannel channel;

		UnixPipe(SocketChannel channel) {
			this.channel = channel;
		}

		@Override
		void writeBytes(byte[] bytes) throws IOException {
			ByteBuffer buffer = ByteBuffer.wrap(bytes);
			while (buffer.hasRemaining()) {
				channel.write(buffer);
			}
		}

		@Override
		void readFully(byte[] bytes) throws IOException {
			ByteBuffer buffer = ByteBuffer.wrap(bytes);
			while (buffer.hasRemaining()) {
				if (channel.read(buffer) < 0) {
					throw new IOException("Discord closed the connection");
				}
			}
		}

		@Override
		public void close() throws IOException {
			channel.close();
		}
	}

	private static final class WindowsPipe extends DiscordPipe {
		private final RandomAccessFile file;
		private volatile boolean closed;

		WindowsPipe(RandomAccessFile file) {
			this.file = file;
		}

		@Override
		void writeBytes(byte[] bytes) throws IOException {
			file.write(bytes);
		}

		@Override
		void readFully(byte[] bytes) throws IOException {
			// A read that waits would keep every write waiting too: only read what is there (a pipe's length).
			while (file.length() < bytes.length) {
				if (closed) {
					throw new IOException("closed");
				}
				try {
					Thread.sleep(20);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					throw new IOException("interrupted");
				}
			}
			file.readFully(bytes);
		}

		@Override
		public void close() throws IOException {
			closed = true;
			file.close();
		}
	}
}
