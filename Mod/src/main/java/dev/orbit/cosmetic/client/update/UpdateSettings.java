package dev.orbit.cosmetic.client.update;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.orbit.cosmetic.client.OrbitData;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * The self-updater's own settings, in {@code updates.json} beside Orbit's {@code settings.json} (the same on every
 * instance). Kept apart so the builds for mod sites, which have no updater, know nothing of them. Read before
 * Minecraft loads too: only Gson and the JDK here.
 */
public final class UpdateSettings {
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Look for a newer Orbit when Minecraft starts. */
	public boolean check = true;
	/** The version whose prompt on the title screen the player asked not to see again ("" for none). */
	public String skipped = "";

	private static Path file() {
		return OrbitData.folder().resolve("updates.json");
	}

	/** Read fresh from the file each time (the game and the check before it share it). */
	public static UpdateSettings read() {
		Path file = file();
		try {
			if (Files.isRegularFile(file)) {
				UpdateSettings read = GSON.fromJson(Files.readString(file), UpdateSettings.class);
				if (read != null) {
					if (read.skipped == null) {
						read.skipped = "";
					}
					return read;
				}
			}
		} catch (IOException | RuntimeException e) {
			// The defaults below.
		}
		UpdateSettings settings = new UpdateSettings();
		// Until 3.4.13 the choice was in settings.json, which no longer keeps it.
		try {
			JsonElement old = JsonParser.parseString(Files.readString(OrbitData.folder().resolve("settings.json")));
			if (old.isJsonObject() && old.getAsJsonObject().get("checkUpdates") instanceof com.google.gson.JsonPrimitive value && value.isBoolean()) {
				settings.check = value.getAsBoolean();
				settings.save();
			}
		} catch (IOException | RuntimeException e) {
			// No settings yet: the defaults.
		}
		return settings;
	}

	public void save() {
		try {
			Files.writeString(file(), GSON.toJson(this));
		} catch (IOException e) {
			// Asked again next time.
		}
	}
}
