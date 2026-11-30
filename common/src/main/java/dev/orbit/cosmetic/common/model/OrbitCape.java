package dev.orbit.cosmetic.common.model;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.util.DataUrls;
import dev.orbit.cosmetic.common.util.PngInfo;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;

/**
 * Orbit capes: a cape picture of the player's own, shown to Orbit players instead of their Minecraft cape. It is
 * shared as a Blockbench model holding the picture ({@code "orbit_cape": true}), so everything Orbit Cloud does with
 * cosmetics (previews, reports, blocking, the cache) works for capes too. The model is a cape's shape on the back,
 * which is what Orbit Cloud's previews and versions of Orbit without capes show. The same picture always makes the
 * same file, so it is shared once.
 */
public final class OrbitCape {
	/** Small enough to fit an upload once it is in the model. */
	public static final int MAX_PNG_BYTES = 512 * 1024;
	private static final int MAX_WIDTH = 512;
	private static final String MARK = "orbit_cape";

	private OrbitCape() {
	}

	/** Whether a picture has the layout of a cape: 64 by 32, or the same two, four or eight times as large. */
	public static boolean fits(PngInfo info) {
		return info != null && info.width() == info.height() * 2 && info.width() >= 64 && info.width() <= MAX_WIDTH && Integer.bitCount(info.width()) == 1;
	}

	/** Whether these bytes are a picture that can be worn as a cape. */
	public static boolean fits(byte[] png) {
		return png != null && png.length <= MAX_PNG_BYTES && fits(PngInfo.read(png));
	}

	/**
	 * The picture without what a drawing program or camera wrote next to it (the author, the place, comments): only
	 * its pixels are shared. Null when the file is cut short.
	 */
	public static byte[] clean(byte[] png) {
		ByteArrayOutputStream out = new ByteArrayOutputStream(png.length);
		out.write(png, 0, 8);
		int at = 8;
		while (at + 12 <= png.length) {
			int length = (png[at] & 0xFF) << 24 | (png[at + 1] & 0xFF) << 16 | (png[at + 2] & 0xFF) << 8 | png[at + 3] & 0xFF;
			if (length < 0 || length > png.length - at - 12) {
				return null;
			}
			String type = new String(png, at + 4, 4, StandardCharsets.ISO_8859_1);
			if (type.equals("IHDR") || type.equals("PLTE") || type.equals("tRNS") || type.equals("IDAT") || type.equals("IEND")) {
				out.write(png, at, length + 12);
			}
			if (type.equals("IEND")) {
				return out.toByteArray();
			}
			at += length + 12;
		}
		return null;
	}

	/** The file a cape is shared as. */
	public static byte[] wrap(byte[] png) {
		JsonObject root = new JsonObject();
		JsonObject meta = new JsonObject();
		meta.addProperty("format_version", "4.10");
		meta.addProperty("model_format", "free");
		meta.addProperty("box_uv", false);
		root.add("meta", meta);
		root.addProperty("name", "Orbit cape");
		root.addProperty(MARK, true);
		JsonObject resolution = new JsonObject();
		resolution.addProperty("width", 64);
		resolution.addProperty("height", 32);
		root.add("resolution", resolution);

		// The cape as Minecraft hangs it: its outer side is the picture's left half.
		JsonObject cube = new JsonObject();
		cube.addProperty("name", "cape");
		cube.addProperty("type", "cube");
		cube.addProperty("uuid", "6f726269-7463-4170-8065-000000000001");
		cube.add("from", array(-5, 8, 2));
		cube.add("to", array(5, 24, 3));
		cube.add("origin", array(0, 24, 2));
		JsonObject faces = new JsonObject();
		faces.add("south", face(1, 1, 11, 17));
		faces.add("north", face(12, 1, 22, 17));
		faces.add("west", face(0, 1, 1, 17));
		faces.add("east", face(11, 1, 12, 17));
		faces.add("up", face(1, 0, 11, 1));
		faces.add("down", face(11, 0, 21, 1));
		cube.add("faces", faces);
		JsonArray elements = new JsonArray();
		elements.add(cube);
		root.add("elements", elements);
		JsonObject group = new JsonObject();
		group.addProperty("name", Anchor.BODY.name());
		group.addProperty("uuid", "6f726269-7463-4170-8065-000000000002");
		group.add("origin", array(0, 24, 0));
		group.addProperty("export", true);
		JsonArray children = new JsonArray();
		children.add(cube.get("uuid"));
		group.add("children", children);
		JsonArray outliner = new JsonArray();
		outliner.add(group);
		root.add("outliner", outliner);

		PngInfo info = PngInfo.read(png);
		JsonObject texture = new JsonObject();
		texture.addProperty("name", "cape.png");
		texture.addProperty("id", "0");
		texture.addProperty("width", info.width());
		texture.addProperty("height", info.height());
		texture.addProperty("uv_width", 64);
		texture.addProperty("uv_height", 32);
		texture.addProperty("uuid", "6f726269-7463-4170-8065-000000000003");
		texture.addProperty("source", DataUrls.encodePng(png));
		JsonArray textures = new JsonArray();
		textures.add(texture);
		root.add("textures", textures);
		return new Gson().toJson(root).getBytes(StandardCharsets.UTF_8);
	}

	/** The picture of a cape file, or null when these bytes are something else (or not a cape that can be worn). */
	public static byte[] unwrap(byte[] file) {
		if (file == null || file.length > MAX_PNG_BYTES * 2 || !new String(file, 0, Math.min(file.length, 512), StandardCharsets.ISO_8859_1).contains("\"" + MARK + "\"")) {
			return null;
		}
		try {
			JsonObject root = BBModelParser.readJson(file, MAX_PNG_BYTES * 2);
			JsonElement mark = root.get(MARK);
			if (mark == null || !mark.isJsonPrimitive() || !mark.getAsBoolean()) {
				return null;
			}
			JsonObject texture = root.getAsJsonArray("textures").get(0).getAsJsonObject();
			byte[] png = DataUrls.decodePng(texture.get("source").getAsString(), MAX_PNG_BYTES);
			return fits(png) ? png : null;
		} catch (RuntimeException | BBModelParser.InvalidModelException e) {
			return null;
		}
	}

	private static JsonObject face(int u0, int v0, int u1, int v1) {
		JsonObject face = new JsonObject();
		face.add("uv", array(u0, v0, u1, v1));
		face.addProperty("texture", 0);
		return face;
	}

	private static JsonArray array(int... values) {
		JsonArray array = new JsonArray();
		for (int value : values) {
			array.add(value);
		}
		return array;
	}
}
