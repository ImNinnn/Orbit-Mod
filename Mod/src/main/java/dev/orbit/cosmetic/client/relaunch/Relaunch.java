package dev.orbit.cosmetic.client.relaunch;

import dev.orbit.cosmetic.client.OrbitClient;
import net.minecraft.client.Minecraft;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.storage.LevelResource;
import org.jspecify.annotations.Nullable;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * Starts Minecraft again: after installing mods or an update of Orbit, the game closes and comes back by itself, on the
 * server or in the world it was in. The window cannot stay open (it belongs to this process, and mods are loaded once,
 * when the game starts), so this game quits and a new one starts. How depends on the launcher:
 * <ul>
 *   <li>Galaxy Launcher starts the instance again itself (it keeps the account, logs and play time): the game runs it
 *   with {@code --launch <instance> --relaunch}, and it waits for this game to close.</li>
 *   <li>Other launchers of the MultiMC family (Prism...) give the game its instance ID: a small helper waits for this
 *   game to close, then asks the launcher to start the instance ({@code --launch}).</li>
 *   <li>Elsewhere (not on Windows, where a process cannot read its own command line) the helper starts this game's
 *   own command again. The launcher no longer sees that game (no logs in it).</li>
 * </ul>
 */
public final class Relaunch {
	/** How this game can start again. */
	public enum Way {
		GALAXY, LAUNCHER, SELF, NONE
	}

	/** Launchers whose program takes {@code --launch <instance>} (MultiMC and its forks), by their program's name. */
	private static final List<String> MULTIMC_FAMILY = List.of("prism", "polymc", "multimc", "galaxy", "ultimmc", "fjord");
	private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
	/** How long the new game waits after this one has closed (the self-updater removes the old jar then). */
	private static final int DELAY_SECONDS = 2;
	private static @Nullable Way way;

	private Relaunch() {
	}

	/** How this game can start again (NONE: the player starts it again). */
	public static synchronized Way way() {
		if (way == null) {
			way = find();
			OrbitClient.LOGGER.info("Restarting Minecraft: {}", way);
		}
		return way;
	}

	public static boolean available() {
		return way() != Way.NONE;
	}

	private static Way find() {
		String instance = System.getenv("INST_ID");
		String galaxy = System.getenv("GALAXY_LAUNCHER");
		if (instance != null && !instance.isBlank() && galaxy != null && Files.isExecutable(Path.of(galaxy))) {
			return Way.GALAXY;
		}
		if (instance != null && !instance.isBlank() && launcherProgram() != null) {
			return Way.LAUNCHER;
		}
		if (!WINDOWS && ownCommand() != null) {
			return Way.SELF;
		}
		return Way.NONE;
	}

	/** The launcher that started this game, when it is one of the MultiMC family (its program's path). */
	private static @Nullable String launcherProgram() {
		Optional<ProcessHandle> parent = ProcessHandle.current().parent();
		if (parent.isPresent() && String.valueOf(parent.get().pid()).equals(System.getProperty("orbit.launchedBy"))) {
			// This game went on after an update: the first one is between it and the launcher.
			parent = parent.get().parent();
		}
		Optional<String> command = parent.flatMap(process -> process.info().command());
		if (command.isEmpty()) {
			return null;
		}
		String name = Path.of(command.get()).getFileName().toString().toLowerCase(Locale.ROOT);
		return MULTIMC_FAMILY.stream().anyMatch(name::contains) && Files.isExecutable(Path.of(command.get())) ? command.get() : null;
	}

	/** This game's own command line (Java and its arguments), when the system gives it. */
	private static @Nullable List<String> ownCommand() {
		ProcessHandle.Info info = ProcessHandle.current().info();
		if (info.command().isPresent() && info.arguments().isPresent() && info.arguments().get().length > 0) {
			List<String> command = new ArrayList<>();
			command.add(info.command().get());
			command.addAll(List.of(info.arguments().get()));
			return command;
		}
		// Java gives up on long command lines (Forge's module path): on Linux the whole line is in /proc.
		try {
			Path cmdline = Path.of("/proc/self/cmdline");
			if (Files.isReadable(cmdline)) {
				String[] parts = new String(Files.readAllBytes(cmdline), java.nio.charset.StandardCharsets.UTF_8).split("\0");
				if (parts.length > 1) {
					List<String> command = new ArrayList<>(List.of(parts));
					// The program as a full path (the line may name just "java").
					info.command().ifPresent(program -> command.set(0, program));
					return command;
				}
			}
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.debug("Restarting Minecraft: no command line ({})", e.toString());
		}
		return null;
	}

	/** Where the new game goes: the server played on, or the singleplayer world (by its folder); null for the menus. */
	private record Target(@Nullable String server, @Nullable String world) {
		static Target now(Minecraft minecraft) {
			IntegratedServer integrated = minecraft.getSingleplayerServer();
			if (integrated != null) {
				Path folder = integrated.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
				return new Target(null, folder.getFileName() == null ? null : folder.getFileName().toString());
			}
			if (minecraft.getCurrentServer() != null && minecraft.player != null) {
				return new Target(minecraft.getCurrentServer().ip, null);
			}
			return new Target(null, null);
		}
	}

	/**
	 * Closes this game and starts it again (saving the world, as quitting does). False, with the game left running,
	 * when it could not be arranged.
	 */
	public static boolean restart() {
		return restart(Target.now(Minecraft.getInstance()));
	}

	/** The same, the new game joining a server (the one the player was about to join, after installing its mods). */
	public static boolean restartInto(String server) {
		return restart(new Target(server, null));
	}

	private static boolean restart(Target target) {
		Minecraft minecraft = Minecraft.getInstance();
		try {
			switch (way()) {
				case GALAXY -> askGalaxy(target);
				case LAUNCHER -> afterExit(launcherCommand(target));
				case SELF -> afterExit(selfCommand(target));
				default -> {
					return false;
				}
			}
		} catch (IOException | RuntimeException e) {
			OrbitClient.LOGGER.warn("Could not restart Minecraft: {}", e.toString());
			return false;
		}
		OrbitClient.LOGGER.info("Restarting Minecraft ({}){}", way(),
			target.server() != null ? " on " + target.server() : target.world() != null ? " in " + target.world() : "");
		minecraft.stop();
		return true;
	}

	/** Galaxy: it is asked now, and starts the instance once this game has closed. */
	private static void askGalaxy(Target target) throws IOException {
		List<String> command = new ArrayList<>(List.of(System.getenv("GALAXY_LAUNCHER"), "--launch", System.getenv("INST_ID"), "--relaunch"));
		addTarget(command, target);
		Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
		try {
			// It hands the request to the running launcher and ends.
			if (!process.waitFor(15, TimeUnit.SECONDS)) {
				process.destroy();
				throw new IOException("Galaxy did not answer");
			}
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IOException("interrupted");
		}
		if (process.exitValue() != 0) {
			throw new IOException("Galaxy refused (" + process.exitValue() + ")");
		}
	}

	private static List<String> launcherCommand(Target target) {
		List<String> command = new ArrayList<>(List.of(launcherProgram(), "--launch", System.getenv("INST_ID")));
		addTarget(command, target);
		return command;
	}

	private static void addTarget(List<String> command, Target target) {
		if (target.server() != null) {
			command.addAll(List.of("--server", target.server()));
		} else if (target.world() != null) {
			command.addAll(List.of("--world", target.world()));
		}
	}

	/** This game's command again, with Minecraft's quick play pointing where it was (an earlier quick play dropped). */
	private static List<String> selfCommand(Target target) {
		List<String> command = expandArgumentFiles(ownCommand());
		// Only true of this game (see launcherProgram).
		command.removeIf(argument -> argument.startsWith("-Dorbit.launchedBy=") || argument.startsWith("-Dorbit.launchArguments=") || argument.startsWith("-Dorbit.updated="));
		for (String option : List.of("--quickPlayMultiplayer", "--quickPlaySingleplayer", "--quickPlayRealms", "--server", "--port")) {
			for (int index = command.indexOf(option); index > 0 && index + 1 < command.size(); index = command.indexOf(option)) {
				command.remove(index + 1);
				command.remove(index);
			}
		}
		if (target.server() != null) {
			command.addAll(List.of("--quickPlayMultiplayer", target.server()));
		} else if (target.world() != null) {
			command.addAll(List.of("--quickPlaySingleplayer", target.world()));
		}
		return command;
	}

	/**
	 * Java's argument files ({@code @file}: arguments separated by spaces or lines, quoted when they hold spaces) written
	 * out, so the quick play options inside them can be replaced.
	 */
	private static List<String> expandArgumentFiles(List<String> command) {
		List<String> out = new ArrayList<>();
		for (int i = 0; i < command.size(); i++) {
			String argument = command.get(i);
			Path file = i > 0 && argument.startsWith("@") && !argument.startsWith("@@") ? Path.of(argument.substring(1)) : null;
			if (file == null || !Files.isRegularFile(file)) {
				out.add(argument);
				continue;
			}
			try {
				out.addAll(splitArgumentFile(Files.readString(file)));
			} catch (IOException e) {
				out.add(argument);
			}
		}
		return out;
	}

	private static List<String> splitArgumentFile(String text) {
		List<String> arguments = new ArrayList<>();
		StringBuilder current = new StringBuilder();
		boolean inArgument = false;
		char quote = 0;
		for (int i = 0; i < text.length(); i++) {
			char c = text.charAt(i);
			if (quote != 0) {
				if (c == quote) {
					quote = 0;
				} else if (c == '\\' && i + 1 < text.length()) {
					current.append(text.charAt(++i));
				} else {
					current.append(c);
				}
			} else if (c == '"' || c == '\'') {
				quote = c;
				inArgument = true;
			} else if (c == '#' && !inArgument) {
				// A comment, to the end of the line.
				while (i + 1 < text.length() && text.charAt(i + 1) != '\n') {
					i++;
				}
			} else if (Character.isWhitespace(c)) {
				if (inArgument) {
					arguments.add(current.toString());
					current.setLength(0);
					inArgument = false;
				}
			} else {
				current.append(c);
				inArgument = true;
			}
		}
		if (inArgument) {
			arguments.add(current.toString());
		}
		return arguments;
	}

	/** A small helper outside the game: it waits for this game to close, then runs the command. */
	private static void afterExit(List<String> command) throws IOException {
		long pid = ProcessHandle.current().pid();
		List<String> helper = new ArrayList<>();
		if (WINDOWS) {
			StringBuilder arguments = new StringBuilder();
			for (String argument : command.subList(1, command.size())) {
				arguments.append(arguments.length() == 0 ? "" : ",").append(quotePowerShell(argument));
			}
			helper.addAll(List.of("powershell", "-NoProfile", "-NonInteractive", "-WindowStyle", "Hidden", "-Command",
				"Wait-Process -Id " + pid + " -ErrorAction SilentlyContinue; Start-Sleep -Seconds " + DELAY_SECONDS + "; Start-Process -FilePath "
					+ quotePowerShell(command.get(0)) + (arguments.length() == 0 ? "" : " -ArgumentList @(" + arguments + ")")));
		} else {
			// setsid keeps it alive if the launcher stops this game's whole process group.
			if (Files.isExecutable(Path.of("/usr/bin/setsid")) || Files.isExecutable(Path.of("/bin/setsid"))) {
				helper.add("setsid");
			}
			helper.addAll(List.of("/bin/sh", "-c", "while kill -0 \"$0\" 2>/dev/null; do sleep 0.5; done; sleep " + DELAY_SECONDS + "; exec \"$@\"",
				Long.toString(pid)));
			helper.addAll(command);
		}
		new ProcessBuilder(helper).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
	}

	private static String quotePowerShell(String value) {
		return "'" + value.replace("'", "''") + "'";
	}
}
