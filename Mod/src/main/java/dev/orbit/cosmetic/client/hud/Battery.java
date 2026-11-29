package dev.orbit.cosmetic.client.hud;

import dev.orbit.cosmetic.client.OrbitClient;
import oshi.SystemInfo;
import oshi.hardware.PowerSource;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;

/**
 * The computer's own battery, looked at every 20 seconds while there is a component for it. Linux: its files (those of
 * mice and headsets are left out); elsewhere OSHI, which Minecraft brings.
 */
public final class Battery {
	/** {@code percent} is -1 without a battery. */
	public record State(int percent, boolean charging) {
	}

	private static volatile State state = new State(-1, false);
	private static boolean started;

	private Battery() {
	}

	public static State state() {
		return state;
	}

	static void start(BooleanSupplier wanted) {
		if (started) {
			return;
		}
		started = true;
		Thread thread = new Thread(() -> {
			while (true) {
				try {
					if (wanted.getAsBoolean()) {
						state = read();
						Thread.sleep(20_000);
					} else {
						Thread.sleep(1_000);
					}
				} catch (InterruptedException e) {
					return;
				} catch (RuntimeException | LinkageError e) {
					OrbitClient.LOGGER.debug("Battery: {}", e.toString());
					return;
				}
			}
		}, "Orbit battery");
		thread.setDaemon(true);
		thread.start();
	}

	private static State read() {
		if (System.getProperty("os.name", "").toLowerCase(Locale.ROOT).contains("linux")) {
			return linux(Path.of("/sys/class/power_supply"));
		}
		List<PowerSource> sources = new SystemInfo().getHardware().getPowerSources();
		for (PowerSource source : sources) {
			if (source.getMaxCapacity() > 1) {
				return new State((int) Math.round(Math.max(0, Math.min(1, source.getRemainingCapacityPercent())) * 100), source.isCharging() || source.isPowerOnLine());
			}
		}
		return new State(-1, false);
	}

	static State linux(Path folder) {
		int percent = -1;
		int batteries = 0;
		int sum = 0;
		boolean charging = false;
		try (DirectoryStream<Path> supplies = Files.newDirectoryStream(folder)) {
			for (Path supply : supplies) {
				if (!"Battery".equals(text(supply, "type")) || "Device".equals(text(supply, "scope"))) {
					continue;
				}
				String capacity = text(supply, "capacity");
				if (capacity.matches("\\d{1,3}")) {
					batteries++;
					sum += Math.min(100, Integer.parseInt(capacity));
					String status = text(supply, "status");
					charging |= status.equals("Charging") || status.equals("Full") || status.equals("Not charging");
				}
			}
			if (batteries > 0) {
				percent = sum / batteries;
			}
		} catch (IOException e) {
			// none
		}
		return new State(percent, charging);
	}

	private static String text(Path supply, String name) {
		try {
			return Files.readString(supply.resolve(name), StandardCharsets.US_ASCII).strip();
		} catch (IOException e) {
			return "";
		}
	}
}
