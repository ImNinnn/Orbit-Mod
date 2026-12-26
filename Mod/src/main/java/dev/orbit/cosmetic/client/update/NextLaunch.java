package dev.orbit.cosmetic.client.update;

import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.TimeUnit;

/**
 * Lets a launch go on after an update installed before Minecraft loaded. Fabric has read the mods folder by then, so
 * the game is started once more, the way the launcher did (the same Java, options, account and folder), and this
 * process stays behind it until it closes: the launcher sees one launch, with its log, play time and way to stop it.
 *
 * <p>Works out the command from inside Java, as some launchers hand the game its arguments in other ways than on the
 * command line. Only Fabric Loader and the JDK are used here: Minecraft's classes are not loaded yet.
 */
final class NextLaunch {
	private static final Logger LOGGER = LoggerFactory.getLogger("Orbit");
	/** Tells the game started here which process waits for it (relaunch/Relaunch looks past that one, too). */
	private static final String LAUNCHED_BY = "orbit.launchedBy";
	/** ...the file with its arguments, among them the account's token... */
	private static final String ARGUMENTS = "orbit.launchArguments";
	/** ...and the version it was updated to. */
	private static final String UPDATED = "orbit.updated";

	private NextLaunch() {
	}

	/** Whether the game can be started once more from here. */
	static boolean possible() {
		try {
			return command("") != null;
		} catch (RuntimeException e) {
			LOGGER.debug("The launch cannot go on after an update: {}", e.toString());
			return false;
		}
	}

	/** Whether this very launch was already updated to a version: it is not asked about again. */
	static boolean updatedTo(String version) {
		return version.equals(System.getProperty(UPDATED));
	}

	/** Starts the game with the updated mods and ends with it. Only returns (with an exception) when it does not start. */
	static void go(String version) throws IOException {
		List<String> command = command(version);
		if (command == null) {
			throw new IOException("the way it was started is not known");
		}
		boolean posix = Files.getFileStore(Path.of(System.getProperty("java.io.tmpdir"))).supportsFileAttributeView("posix");
		Path file = posix ? Files.createTempFile("orbit-launch", ".args", PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")))
			: Files.createTempFile("orbit-launch", ".args");
		Process game;
		try {
			StringBuilder text = new StringBuilder();
			quote(text, "-D" + ARGUMENTS + "=" + file);
			command.subList(1, command.size()).forEach(argument -> quote(text, argument));
			// (Java reads argument files in the system's own encoding.)
			Files.write(file, text.toString().getBytes(Charset.forName(System.getProperty("native.encoding", "UTF-8"))));
			ProcessBuilder builder = new ProcessBuilder(command.get(0), "@" + file).inheritIO();
			// Already among the options.
			builder.environment().remove("JDK_JAVA_OPTIONS");
			releaseLog();
			game = builder.start();
		} catch (IOException | RuntimeException e) {
			Files.deleteIfExists(file);
			throw e instanceof IOException io ? io : new IOException(e);
		}
		// Stopped by the launcher: the game too.
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			game.destroy();
			try {
				game.waitFor(10, TimeUnit.SECONDS);
			} catch (InterruptedException e) {
				// it ends by itself (see watch)
			}
			delete(file);
		}, "Orbit launch"));
		// Little is left to do here: memory goes back to the system.
		System.gc();
		while (true) {
			try {
				int code = game.waitFor();
				delete(file);
				Runtime.getRuntime().halt(code);
			} catch (InterruptedException e) {
				// waits on
			}
		}
	}

	/**
	 * In the game started above: ends it when the process behind it is stopped the hard way. Told by the game getting
	 * another parent: the stopped one itself can look alive for as long as the launcher does not notice.
	 */
	static void watch() {
		String behind = System.getProperty(LAUNCHED_BY);
		if (behind == null || !behind.equals(parent())) {
			return;
		}
		Thread thread = new Thread(() -> {
			while (behind.equals(parent())) {
				try {
					Thread.sleep(1000);
				} catch (InterruptedException e) {
					return;
				}
			}
			delete(Path.of(System.getProperty(ARGUMENTS, "")));
			System.exit(143);
		}, "Orbit launch");
		thread.setDaemon(true);
		thread.start();
	}

	private static String parent() {
		return ProcessHandle.current().parent().map(process -> String.valueOf(process.pid())).orElse("");
	}

	private static void delete(Path file) {
		try {
			if (file.toString().endsWith(".args")) {
				Files.deleteIfExists(file);
			}
		} catch (IOException e) {
			// a temporary file, for this user only
		}
	}

	/** The new game writes the same latest.log: on Windows it could not put the old one away while it is open here. */
	private static void releaseLog() {
		try {
			Class.forName("org.apache.logging.log4j.LogManager").getMethod("shutdown").invoke(null);
		} catch (ReflectiveOperationException | RuntimeException e) {
			// not there: nothing to let go of
		}
	}

	/** Java and all its arguments, or null when they are not known (or starting twice would take the memory twice). */
	private static List<String> command(String version) {
		String main = null;
		for (StackTraceElement frame : Thread.currentThread().getStackTrace()) {
			if (frame.getMethodName().equals("main") && frame.getClassName().endsWith("KnotClient")) {
				main = frame.getClassName();
			}
		}
		String classes = System.getProperty("java.class.path", "");
		List<String> options = ManagementFactory.getRuntimeMXBean().getInputArguments();
		if (main == null || classes.isEmpty() || options.contains("-XX:+AlwaysPreTouch")) {
			return null;
		}
		String system = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
		Path java = ProcessHandle.current().info().command().map(Path::of).filter(path -> path.getFileName().toString().startsWith("java"))
			.orElse(Path.of(System.getProperty("java.home"), "bin", system.startsWith("windows") ? "javaw.exe" : "java"));
		List<String> command = new ArrayList<>(List.of(java.toString()));
		for (String option : options) {
			// A debugger's or monitor's port is taken by this process.
			if (!option.startsWith("-agentlib:jdwp") && !option.startsWith("-Xrunjdwp") && !option.startsWith("-Dcom.sun.management.jmxremote.port") && !option.startsWith("-Dorbit.updated=")
				&& !option.startsWith("-Dorbit.launchedBy=") && !option.startsWith("-Dorbit.launchArguments=")) {
				command.add(option);
			}
		}
		if (system.startsWith("mac") && !command.contains("-XstartOnFirstThread")) {
			command.add("-XstartOnFirstThread");
		}
		command.add("-D" + LAUNCHED_BY + "=" + ProcessHandle.current().pid());
		command.add("-D" + UPDATED + "=" + version);
		command.addAll(List.of("-cp", classes, main));
		command.addAll(List.of(FabricLoader.getInstance().getLaunchArguments(false)));
		return command;
	}

	/** One argument on a line of an argument file. */
	private static void quote(StringBuilder text, String argument) {
		text.append('"').append(argument.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r")).append("\"\n");
	}
}
