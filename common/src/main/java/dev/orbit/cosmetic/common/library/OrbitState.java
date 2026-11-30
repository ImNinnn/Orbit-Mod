package dev.orbit.cosmetic.common.library;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * What the player chose, kept in {@code Orbit/orbit-state.json}: equipped cosmetics and their alternate textures, how
 * each emote plays, the emote wheels, the skin and cape, and saved outfits. Cosmetics are referenced by their path inside {@code Orbit/Cosmetics}; emotes by
 * {@code <file inside Orbit/Emotes>#<animation name>}.
 */
public final class OrbitState {
	private static final Logger LOGGER = LoggerFactory.getLogger("Orbit");

	public static final int WHEEL_SLOTS = 8;
	public static final int MAX_WHEELS = 10;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** One emote wheel: a name and eight slots holding emote keys (or null). */
	public static final class Wheel {
		public String name;
		public String[] slots = new String[WHEEL_SLOTS];

		public Wheel(String name) {
			this.name = name;
		}
	}

	/**
	 * A saved look: cosmetics (with their alternate textures), and optionally a skin (a file in Orbit/Skins) and a cape
	 * (an ID, "" for none; null keeps whatever is worn).
	 */
	public static final class Outfit {
		public String name;
		public List<String> equipped = new ArrayList<>();
		public Map<String, Integer> styles = new LinkedHashMap<>();
		public String skin;
		public String cape;
		/** The Orbit cape (a file in Orbit/Capes), "" for none; null keeps whatever is worn. */
		public String orbitCape;
		/**
		 * Cosmetics of the outfit (restored from Orbit Cloud) whose files are on neither this computer nor Orbit
		 * Cloud: shown as missing, and kept so the outfit stays whole for the other computers.
		 */
		public List<MissingItem> missing = new ArrayList<>();

		public Outfit(String name) {
			this.name = name;
		}
	}

	/** A cosmetic of an outfit this computer does not have: its file's SHA-256, name and alternate texture. */
	public static final class MissingItem {
		public String sha256;
		public String name;
		public int style;
		public boolean bodyPart;

		public MissingItem(String sha256, String name, int style, boolean bodyPart) {
			this.sha256 = sha256;
			this.name = name;
			this.style = style;
			this.bodyPart = bodyPart;
		}
	}

	private static final class Stored {
		List<String> equipped = new ArrayList<>();
		/** Cosmetic key -> chosen alternate texture; cosmetics not listed use the first. */
		Map<String, Integer> styles = new LinkedHashMap<>();
		List<Wheel> wheels = new ArrayList<>();
		int wheel;
		/** The skin worn (a file name in Orbit/Skins), or null for the account's own. */
		String skin;
		/** The cape worn: an ID, "" for none, or null for the account's own. */
		String cape;
		/** The Orbit cape worn (a file name in Orbit/Capes), or null for none. */
		String orbitCape;
		/** Skin file hash -> Mojang's texture of it, once Mojang accepted it (so switching back needs no upload). */
		Map<String, String> skinTextures = new LinkedHashMap<>();
		List<Outfit> outfits = new ArrayList<>();
		/** Seconds spent in worlds and on servers with Orbit. */
		long playedSeconds;
		/** Each account's skin and cape (the ones above are the account playing now's), by account UUID. */
		Map<String, Look> looks = new LinkedHashMap<>();
		/** The account {@link #skin} and {@link #cape} belong to (null before accounts were told apart). */
		String account;
	}

	/** An account's skin and capes, as {@link Stored#skin}, {@link Stored#cape} and {@link Stored#orbitCape}. */
	private static final class Look {
		String skin;
		String cape;
		String orbitCape;

		Look(String skin, String cape, String orbitCape) {
			this.skin = skin;
			this.cape = cape;
			this.orbitCape = orbitCape;
		}
	}

	private final Path file;
	private Stored stored = new Stored();

	public OrbitState(Path file) {
		this.file = file;
		load();
	}

	public List<String> equipped() {
		return stored.equipped;
	}

	public Map<String, Integer> styles() {
		return stored.styles;
	}

	public String skin() {
		return stored.skin;
	}

	public void setSkin(String skin) {
		stored.skin = skin;
	}

	public String cape() {
		return stored.cape;
	}

	public void setCape(String cape) {
		stored.cape = cape;
	}

	public String orbitCape() {
		return stored.orbitCape;
	}

	public void setOrbitCape(String orbitCape) {
		stored.orbitCape = orbitCape;
	}

	/**
	 * The player switched account: the old account's skin and cape are kept for it, and the new account's come back
	 * (its own skin and cape when it never chose any). Each account looks as its player made it.
	 */
	public void switchLook(String oldAccount, String newAccount) {
		stored.looks.put(oldAccount, new Look(stored.skin, stored.cape, stored.orbitCape));
		Look look = stored.looks.get(newAccount);
		stored.skin = look == null ? null : look.skin;
		stored.cape = look == null ? null : look.cape;
		stored.orbitCape = look == null ? null : look.orbitCape;
		stored.account = newAccount;
	}

	/** The game started with an account: when the skin and cape here were another's, that account's come back. */
	public void startedAs(String account) {
		if (stored.account != null && !stored.account.equals(account)) {
			switchLook(stored.account, account);
		}
		stored.account = account;
	}

	public Map<String, String> skinTextures() {
		return stored.skinTextures;
	}

	public List<Outfit> outfits() {
		return stored.outfits;
	}

	public List<Wheel> wheels() {
		return stored.wheels;
	}

	public int selectedWheel() {
		return Math.floorMod(stored.wheel, stored.wheels.size());
	}

	public long playedSeconds() {
		return stored.playedSeconds;
	}

	/** Adds time played (saved with the next save). */
	public void addPlayed(long seconds) {
		stored.playedSeconds += seconds;
	}

	public void selectWheel(int index) {
		stored.wheel = Math.floorMod(index, stored.wheels.size());
		save();
	}

	private void load() {
		if (Files.exists(file)) {
			try {
				Stored loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Stored.class);
				if (loaded != null) {
					stored = loaded;
				}
			} catch (IOException | JsonParseException e) {
				LOGGER.warn("Could not read {}", file, e);
			}
		}
		// Whatever the file holds, keep the shape the rest of the mod relies on.
		if (stored.equipped == null) {
			stored.equipped = new ArrayList<>();
		}
		if (stored.styles == null) {
			stored.styles = new LinkedHashMap<>();
		}
		stored.styles.values().removeIf(style -> style == null);
		if (stored.looks == null) {
			stored.looks = new LinkedHashMap<>();
		}
		stored.looks.values().removeIf(look -> look == null);
		if (stored.skinTextures == null) {
			stored.skinTextures = new LinkedHashMap<>();
		}
		if (stored.outfits == null) {
			stored.outfits = new ArrayList<>();
		}
		stored.outfits.removeIf(outfit -> outfit == null);
		for (Outfit outfit : stored.outfits) {
			outfit.name = outfit.name == null || outfit.name.isBlank() ? "Outfit" : outfit.name;
			outfit.equipped = outfit.equipped == null ? new ArrayList<>() : outfit.equipped;
			outfit.styles = outfit.styles == null ? new LinkedHashMap<>() : outfit.styles;
		}
		if (stored.wheels == null) {
			stored.wheels = new ArrayList<>();
		}
		stored.wheels.removeIf(wheel -> wheel == null);
		if (stored.wheels.size() > MAX_WHEELS) {
			stored.wheels = new ArrayList<>(stored.wheels.subList(0, MAX_WHEELS));
		}
		for (Wheel wheel : stored.wheels) {
			wheel.slots = wheel.slots == null ? new String[WHEEL_SLOTS] : Arrays.copyOf(wheel.slots, WHEEL_SLOTS);
			if (wheel.name == null || wheel.name.isBlank()) {
				wheel.name = "Wheel";
			}
		}
		if (stored.wheels.isEmpty()) {
			stored.wheels.add(new Wheel("Wheel #1"));
		}
	}

	public void save() {
		try {
			Files.createDirectories(file.getParent());
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(stored), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", file, e);
		}
	}
}
