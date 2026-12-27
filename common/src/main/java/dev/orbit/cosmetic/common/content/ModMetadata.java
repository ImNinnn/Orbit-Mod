package dev.orbit.cosmetic.common.content;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.Json;
import org.jspecify.annotations.Nullable;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipInputStream;

/**
 * A mod file's ID and name as its loader sees them (fabric.mod.json, quilt.mod.json, Forge's mods.toml or NeoForge's
 * neoforge.mods.toml), read from the jar: also for mods turned off, which the game has not loaded.
 */
public record ModMetadata(String id, String name) {
	private static final Pattern MOD_ID = Pattern.compile("(?m)^\\s*modId\\s*=\\s*[\"']([^\"']+)[\"']");
	private static final Pattern DISPLAY_NAME = Pattern.compile("(?m)^\\s*displayName\\s*=\\s*[\"']([^\"']+)[\"']");

	public static @Nullable ModMetadata read(Path jar) {
		try (ZipFile zip = new ZipFile(jar.toFile())) {
			String fabric = text(zip, "fabric.mod.json");
			if (fabric != null) {
				JsonObject json = Json.parseLenient(fabric, 32).getAsJsonObject();
				String id = string(json, "id");
				return id == null ? null : new ModMetadata(id, name(string(json, "name"), id));
			}
			String quilt = text(zip, "quilt.mod.json");
			if (quilt != null) {
				JsonObject loader = Json.parseLenient(quilt, 32).getAsJsonObject().getAsJsonObject("quilt_loader");
				String id = loader == null ? null : string(loader, "id");
				JsonObject metadata = loader == null || !(loader.get("metadata") instanceof JsonObject inner) ? null : inner;
				return id == null ? null : new ModMetadata(id, name(metadata == null ? null : string(metadata, "name"), id));
			}
			for (String toml : new String[] {"META-INF/neoforge.mods.toml", "META-INF/mods.toml"}) {
				String text = text(zip, toml);
				if (text != null) {
					Matcher id = MOD_ID.matcher(text);
					if (id.find()) {
						Matcher display = DISPLAY_NAME.matcher(text);
						return new ModMetadata(id.group(1), name(display.find() ? display.group(1) : null, id.group(1)));
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			return null;
		}
		return null;
	}

	/** Whether a jar is (or, as one of several in it, has) the mod with this ID, for any loader. */
	public static boolean contains(byte[] jar, String modId) {
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				String text = switch (entry.getName()) {
					case "fabric.mod.json", "quilt.mod.json", "META-INF/neoforge.mods.toml", "META-INF/mods.toml" ->
						new String(zip.readNBytes(1 << 20), StandardCharsets.UTF_8);
					default -> null;
				};
				if (text == null) {
					continue;
				}
				if (entry.getName().endsWith(".toml")) {
					Matcher id = MOD_ID.matcher(text);
					while (id.find()) {
						// (The IDs of what it needs are there too, under [[dependencies.its_id]].)
						int section = text.lastIndexOf("[[", id.start());
						if (id.group(1).equals(modId) && (section < 0 || !text.startsWith("[[dependencies", section))) {
							return true;
						}
					}
				} else {
					JsonObject json = Json.parseLenient(text, 32).getAsJsonObject();
					JsonObject mod = json.get("quilt_loader") instanceof JsonObject quilt ? quilt : json;
					if (modId.equals(string(mod, "id"))) {
						return true;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			// Not a jar any loader reads either.
			return false;
		}
		return false;
	}

	/** What a Fabric mod needs: mod IDs with the versions that will do (one of them must match), empty for other jars. */
	public static Map<String, List<String>> fabricNeeds(byte[] jar) {
		Map<String, List<String>> needs = new LinkedHashMap<>();
		try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(jar))) {
			for (ZipEntry entry = zip.getNextEntry(); entry != null; entry = zip.getNextEntry()) {
				if (!entry.getName().equals("fabric.mod.json")) {
					continue;
				}
				JsonObject json = Json.parseLenient(new String(zip.readNBytes(1 << 20), StandardCharsets.UTF_8), 32).getAsJsonObject();
				if (json.get("depends") instanceof JsonObject depends) {
					for (Map.Entry<String, JsonElement> need : depends.entrySet()) {
						List<String> versions = new ArrayList<>();
						if (need.getValue() instanceof JsonArray several) {
							several.forEach(version -> versions.add(version.getAsString()));
						} else {
							versions.add(need.getValue().getAsString());
						}
						needs.put(need.getKey(), versions);
					}
				}
				break;
			}
		} catch (IOException | RuntimeException e) {
			return Map.of();
		}
		return needs;
	}

	private static String name(@Nullable String name, String id) {
		return name == null || name.isBlank() ? id : name;
	}

	private static @Nullable String text(ZipFile zip, String name) throws IOException {
		ZipEntry entry = zip.getEntry(name);
		if (entry == null || entry.getSize() > 1 << 20) {
			return null;
		}
		try (InputStream in = zip.getInputStream(entry)) {
			return new String(in.readNBytes(1 << 20), StandardCharsets.UTF_8);
		}
	}

	private static @Nullable String string(JsonObject json, String key) {
		JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}
}
