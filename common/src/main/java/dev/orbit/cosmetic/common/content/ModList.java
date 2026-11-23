package dev.orbit.cosmetic.common.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The mods of a player's game, as shared with friends, party members and players joining their world: the Minecraft
 * version and loader, and each mod with the project it is on a source (when found by its file), to download it.
 */
public record ModList(String minecraft, String loader, List<Mod> mods) {
	/** A mod: its ID (the loader's), name and version, and its project on Modrinth, CurseForge or Gravity if known. */
	public record Mod(String id, String name, String version, @Nullable String source, @Nullable String project, @Nullable String icon) {
		public boolean downloadable() {
			return source != null && project != null;
		}
	}

	/** "NeoForge 1.21.1". */
	public String game() {
		return loader + " " + minecraft;
	}

	/** Same Minecraft version and loader (the loader's name in any case). */
	public boolean sameGame(ModList other) {
		return minecraft.equals(other.minecraft) && loader.toLowerCase(Locale.ROOT).equals(other.loader.toLowerCase(Locale.ROOT));
	}

	public JsonObject toJson() {
		JsonObject json = new JsonObject();
		json.addProperty("minecraft", minecraft);
		json.addProperty("loader", loader);
		JsonArray array = new JsonArray();
		for (Mod mod : mods) {
			JsonObject entry = new JsonObject();
			entry.addProperty("id", mod.id());
			entry.addProperty("name", mod.name());
			entry.addProperty("version", mod.version());
			if (mod.downloadable()) {
				entry.addProperty("source", mod.source());
				entry.addProperty("project", mod.project());
			}
			if (mod.icon() != null) {
				entry.addProperty("icon", mod.icon());
			}
			array.add(entry);
		}
		json.add("mods", array);
		return json;
	}

	/** A list as Orbit Cloud gives it; null when it is not one. */
	public static @Nullable ModList fromJson(@Nullable JsonElement element) {
		if (element == null || !element.isJsonObject()) {
			return null;
		}
		JsonObject json = element.getAsJsonObject();
		List<Mod> mods = new ArrayList<>();
		if (json.get("mods") instanceof JsonArray array) {
			for (JsonElement each : array) {
				if (each.isJsonObject() && each.getAsJsonObject().has("id")) {
					JsonObject mod = each.getAsJsonObject();
					String id = text(mod, "id");
					mods.add(new Mod(id, text(mod, "name").isEmpty() ? id : text(mod, "name"), text(mod, "version"), nullable(mod, "source"), nullable(mod, "project"),
						nullable(mod, "icon")));
				}
			}
		}
		return new ModList(text(json, "minecraft"), text(json, "loader"), mods);
	}

	private static String text(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
	}

	private static @Nullable String nullable(JsonObject json, String key) {
		String value = text(json, key);
		return value.isEmpty() ? null : value;
	}
}
