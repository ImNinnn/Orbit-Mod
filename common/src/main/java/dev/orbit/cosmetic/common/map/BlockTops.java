package dev.orbit.cosmetic.common.map;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.jspecify.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * What blocks look like from above, for the map: read from the resource packs' own files (block states, models,
 * textures) and drawn flat, 16 by 16 pixels. The game's baked models would do too, but every Minecraft version has
 * other classes for them, while the files stayed the same.
 * <p>
 * One thread at a time.
 */
public final class BlockTops {
	public static final int SIZE = 16;

	/** A texture: ARGB pixels, row by row. */
	public record Picture(int width, int height, int[] pixels) {
	}

	/** Where the files come from. */
	public interface Source {
		/** A JSON file ("minecraft:blockstates/stone.json"), or null. */
		@Nullable JsonObject json(String file);

		/** A texture ("minecraft:block/stone"), or null. */
		@Nullable Picture texture(String id);
	}

	/**
	 * @param pixels   ARGB, 0 where one sees past the block
	 * @param tints    for each pixel: 0 as it is, else 1 + the model's tint index (grass, leaves...: takes the biome's colour)
	 * @param standing nothing of it faces up (a flower): the pixels are its picture from the side
	 */
	public record Top(int[] pixels, byte[] tints, boolean standing) {
		/** Whether nothing shows through. */
		public boolean opaque() {
			for (int pixel : pixels) {
				if (pixel >>> 24 < 255) {
					return false;
				}
			}
			return true;
		}
	}

	private record Model(@Nullable JsonArray elements, Map<String, String> textures) {
	}

	/** A face as it lies after every turn: a corner and two edges from it (x, y, z), and the texture's part at the four corners. */
	private record Face(double[][] corners, double[][] uv, Picture texture, int tint, double height, boolean lockUv) {
	}

	private final Source source;
	private final Map<String, Model> models = new HashMap<>();
	private final Map<String, Picture> textures = new HashMap<>();

	public BlockTops(Source source) {
		this.source = source;
	}

	/** A block in a state (its properties by name), or null when the packs do not say what it looks like. */
	public @Nullable Top look(String block, Map<String, String> properties) {
		int colon = block.indexOf(':');
		String namespace = colon < 0 ? "minecraft" : block.substring(0, colon);
		JsonObject states = source.json(namespace + ":blockstates/" + block.substring(colon + 1) + ".json");
		if (states == null) {
			return null;
		}
		List<JsonObject> variants = variants(states, properties);
		List<Face> up = new ArrayList<>();
		List<Face> sides = new ArrayList<>();
		String particle = null;
		for (JsonObject variant : variants) {
			Model model = model(text(variant, "model"), 0);
			if (particle == null) {
				particle = resolve(model, "#particle");
			}
			if (model.elements() == null) {
				continue;
			}
			boolean lock = variant.has("uvlock") && variant.get("uvlock").getAsBoolean();
			for (JsonElement element : model.elements()) {
				faces(model, element.getAsJsonObject(), number(variant, "x", 0), number(variant, "y", 0), lock, up, sides);
			}
		}
		if (!up.isEmpty()) {
			return draw(up);
		}
		Picture flat = sides.isEmpty() ? particle == null ? null : texture(particle) : sides.get(0).texture();
		if (flat == null) {
			return null;
		}
		int[] pixels = new int[SIZE * SIZE];
		byte[] tints = new byte[SIZE * SIZE];
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = sample(flat, (i % SIZE + 0.5) / SIZE, (i / SIZE + 0.5) / SIZE);
			tints[i] = (byte) (sides.isEmpty() ? 0 : sides.get(0).tint() + 1);
		}
		return new Top(pixels, tints, !sides.isEmpty());
	}

	/** A texture alone, 16 by 16 (water, lava), or null. */
	public int @Nullable [] flat(String texture) {
		Picture picture = texture(texture);
		if (picture == null) {
			return null;
		}
		int[] pixels = new int[SIZE * SIZE];
		for (int i = 0; i < pixels.length; i++) {
			pixels[i] = sample(picture, (i % SIZE + 0.5) / SIZE, (i / SIZE + 0.5) / SIZE);
		}
		return pixels;
	}

	// ---------------------------------------------------------------- the files

	private static List<JsonObject> variants(JsonObject states, Map<String, String> properties) {
		List<JsonObject> out = new ArrayList<>();
		if (states.get("variants") instanceof JsonObject variants) {
			for (Map.Entry<String, JsonElement> entry : variants.entrySet()) {
				if (matches(entry.getKey(), properties)) {
					add(out, entry.getValue());
					break;
				}
			}
		}
		if (states.get("multipart") instanceof JsonArray parts) {
			for (JsonElement part : parts) {
				JsonObject json = part.getAsJsonObject();
				if (!json.has("when") || matches(json.getAsJsonObject("when"), properties)) {
					add(out, json.get("apply"));
				}
			}
		}
		return out;
	}

	/** One of several looks chosen at random in the game: the first is taken. */
	private static void add(List<JsonObject> out, @Nullable JsonElement variant) {
		if (variant instanceof JsonArray several) {
			if (!several.isEmpty()) {
				out.add(several.get(0).getAsJsonObject());
			}
		} else if (variant instanceof JsonObject one) {
			out.add(one);
		}
	}

	private static boolean matches(String variant, Map<String, String> properties) {
		if (variant.isEmpty() || variant.equals("normal")) {
			return true;
		}
		for (String condition : variant.split(",")) {
			int equals = condition.indexOf('=');
			if (equals > 0 && !condition.substring(equals + 1).equals(properties.get(condition.substring(0, equals)))) {
				return false;
			}
		}
		return true;
	}

	private static boolean matches(JsonObject when, Map<String, String> properties) {
		for (Map.Entry<String, JsonElement> entry : when.entrySet()) {
			if (entry.getValue() instanceof JsonArray list && (entry.getKey().equals("OR") || entry.getKey().equals("AND"))) {
				boolean any = false;
				boolean all = true;
				for (JsonElement one : list) {
					boolean good = matches(one.getAsJsonObject(), properties);
					any |= good;
					all &= good;
				}
				if (entry.getKey().equals("OR") ? !any : !all) {
					return false;
				}
				continue;
			}
			String wanted = entry.getValue().getAsString();
			boolean not = wanted.startsWith("!");
			boolean found = List.of((not ? wanted.substring(1) : wanted).split("\\|")).contains(String.valueOf(properties.get(entry.getKey())));
			if (found == not) {
				return false;
			}
		}
		return true;
	}

	/** A model with what it takes from its parents. */
	private Model model(@Nullable String id, int depth) {
		if (id == null || depth > 20) {
			return new Model(null, Map.of());
		}
		String key = id.indexOf(':') < 0 ? "minecraft:" + id : id;
		Model known = models.get(key);
		if (known != null) {
			return known;
		}
		int colon = key.indexOf(':');
		JsonObject json = source.json(key.substring(0, colon) + ":models/" + key.substring(colon + 1) + ".json");
		Model model;
		if (json == null) {
			model = new Model(null, Map.of());
		} else {
			Model parent = json.has("parent") ? model(json.get("parent").getAsString(), depth + 1) : new Model(null, Map.of());
			Map<String, String> named = new HashMap<>(parent.textures());
			if (json.get("textures") instanceof JsonObject own) {
				for (Map.Entry<String, JsonElement> entry : own.entrySet()) {
					// Newer versions may write a texture as an object with its name in it.
					JsonElement value = entry.getValue() instanceof JsonObject object ? object.get("sprite") : entry.getValue();
					if (value != null && value.isJsonPrimitive()) {
						named.put(entry.getKey(), value.getAsString());
					}
				}
			}
			model = new Model(json.get("elements") instanceof JsonArray own ? own : parent.elements(), named);
		}
		models.put(key, model);
		return model;
	}

	/** "#side" as the texture it stands for, or null. */
	private static @Nullable String resolve(Model model, @Nullable String name) {
		for (int i = 0; i < 20 && name != null && name.startsWith("#"); i++) {
			name = model.textures().get(name.substring(1));
		}
		return name == null || name.startsWith("#") ? null : name;
	}

	private @Nullable Picture texture(String id) {
		String key = id.indexOf(':') < 0 ? "minecraft:" + id : id;
		if (!textures.containsKey(key)) {
			textures.put(key, source.texture(key));
		}
		return textures.get(key);
	}

	// ---------------------------------------------------------------- the shapes

	private void faces(Model model, JsonObject element, double turnX, double turnY, boolean lock, List<Face> up, List<Face> sides) {
		double[] from = vector(element.getAsJsonArray("from"));
		double[] to = vector(element.getAsJsonArray("to"));
		if (!(element.get("faces") instanceof JsonObject faces)) {
			return;
		}
		for (Map.Entry<String, JsonElement> entry : faces.entrySet()) {
			JsonObject face = entry.getValue().getAsJsonObject();
			String name = resolve(model, face.has("texture") ? slot(face.get("texture").getAsString()) : null);
			Picture texture = name == null ? null : texture(name);
			double[][] corners = corners(entry.getKey(), from, to);
			if (texture == null || corners == null) {
				continue;
			}
			double[] part = face.get("uv") instanceof JsonArray uv && uv.size() == 4
				? new double[] {uv.get(0).getAsDouble(), uv.get(1).getAsDouble(), uv.get(2).getAsDouble(), uv.get(3).getAsDouble()} : defaultUv(entry.getKey(), from, to);
			int shift = (int) number(face, "rotation", 0) / 90;
			double[][] at = new double[4][];
			for (int i = 0; i < 4; i++) {
				int corner = Math.floorMod(i + shift, 4);
				at[i] = new double[] {corner < 2 ? part[0] : part[2], corner == 0 || corner == 3 ? part[1] : part[3]};
				if (element.get("rotation") instanceof JsonObject rotation) {
					turn(corners[i], rotation);
				}
				rotateX(corners[i], -turnX, 8, 8);
				rotateY(corners[i], -turnY, 8, 8);
			}
			double facing = (corners[1][0] - corners[0][0]) * (corners[3][2] - corners[0][2]) - (corners[1][2] - corners[0][2]) * (corners[3][0] - corners[0][0]);
			Face placed = new Face(corners, at, texture, (int) number(face, "tintindex", -1),
				(corners[0][1] + corners[1][1] + corners[2][1] + corners[3][1]) / 4, lock);
			if (facing < -0.01) {
				up.add(placed);
			} else if (Math.abs(facing) <= 0.01) {
				sides.add(placed);
			}
		}
	}

	/** Models may leave out the "#" of a texture's name. */
	private static String slot(String texture) {
		return texture.startsWith("#") || texture.indexOf('/') >= 0 || texture.indexOf(':') >= 0 ? texture : "#" + texture;
	}

	/** A face's corners in the order the game gives them (its texture's corners go with them). */
	private static double @Nullable [][] corners(String side, double[] a, double[] b) {
		return switch (side) {
			case "up" -> new double[][] {{a[0], b[1], a[2]}, {a[0], b[1], b[2]}, {b[0], b[1], b[2]}, {b[0], b[1], a[2]}};
			case "down", "bottom" -> new double[][] {{a[0], a[1], b[2]}, {a[0], a[1], a[2]}, {b[0], a[1], a[2]}, {b[0], a[1], b[2]}};
			case "north" -> new double[][] {{b[0], b[1], a[2]}, {b[0], a[1], a[2]}, {a[0], a[1], a[2]}, {a[0], b[1], a[2]}};
			case "south" -> new double[][] {{a[0], b[1], b[2]}, {a[0], a[1], b[2]}, {b[0], a[1], b[2]}, {b[0], b[1], b[2]}};
			case "west" -> new double[][] {{a[0], b[1], a[2]}, {a[0], a[1], a[2]}, {a[0], a[1], b[2]}, {a[0], b[1], b[2]}};
			case "east" -> new double[][] {{b[0], b[1], b[2]}, {b[0], a[1], b[2]}, {b[0], a[1], a[2]}, {b[0], b[1], a[2]}};
			default -> null;
		};
	}

	private static double[] defaultUv(String side, double[] a, double[] b) {
		return switch (side) {
			case "up" -> new double[] {a[0], a[2], b[0], b[2]};
			case "down", "bottom" -> new double[] {a[0], 16 - b[2], b[0], 16 - a[2]};
			case "north" -> new double[] {16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]};
			case "south" -> new double[] {a[0], 16 - b[1], b[0], 16 - a[1]};
			case "west" -> new double[] {a[2], 16 - b[1], b[2], 16 - a[1]};
			default -> new double[] {16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]};
		};
	}

	/** An element's own turn (a flower's crossed planes, a lever). */
	private static void turn(double[] point, JsonObject rotation) {
		double[] origin = rotation.get("origin") instanceof JsonArray at ? vector(at) : new double[] {8, 8, 8};
		double x = number(rotation, "x", 0);
		double y = number(rotation, "y", 0);
		double z = number(rotation, "z", 0);
		if (rotation.has("axis")) {
			double angle = number(rotation, "angle", 0);
			switch (rotation.get("axis").getAsString()) {
				case "x" -> x = angle;
				case "y" -> y = angle;
				default -> z = angle;
			}
		}
		rotateX(point, x, origin[1], origin[2]);
		rotateY(point, y, origin[0], origin[2]);
		double cos = Math.cos(Math.toRadians(z));
		double sin = Math.sin(Math.toRadians(z));
		double px = point[0] - origin[0];
		double py = point[1] - origin[1];
		point[0] = origin[0] + px * cos - py * sin;
		point[1] = origin[1] + px * sin + py * cos;
	}

	private static void rotateX(double[] point, double degrees, double originY, double originZ) {
		if (degrees != 0) {
			double cos = Math.cos(Math.toRadians(degrees));
			double sin = Math.sin(Math.toRadians(degrees));
			double y = point[1] - originY;
			double z = point[2] - originZ;
			point[1] = originY + y * cos - z * sin;
			point[2] = originZ + y * sin + z * cos;
		}
	}

	private static void rotateY(double[] point, double degrees, double originX, double originZ) {
		if (degrees != 0) {
			double cos = Math.cos(Math.toRadians(degrees));
			double sin = Math.sin(Math.toRadians(degrees));
			double x = point[0] - originX;
			double z = point[2] - originZ;
			point[0] = originX + x * cos + z * sin;
			point[2] = originZ - x * sin + z * cos;
		}
	}

	/** The faces seen from above, the higher ones over the lower ones. */
	private static Top draw(List<Face> faces) {
		int[] pixels = new int[SIZE * SIZE];
		byte[] tints = new byte[SIZE * SIZE];
		faces.sort(Comparator.comparingDouble(Face::height));
		for (Face face : faces) {
			double[] a = face.corners()[0];
			double[] b = face.corners()[1];
			double[] d = face.corners()[3];
			double bx = b[0] - a[0];
			double bz = b[2] - a[2];
			double dx = d[0] - a[0];
			double dz = d[2] - a[2];
			double area = bx * dz - bz * dx;
			for (int i = 0; i < pixels.length; i++) {
				double px = i % SIZE + 0.5 - a[0];
				double pz = i / SIZE + 0.5 - a[2];
				double s = (px * dz - pz * dx) / area;
				double t = (bx * pz - bz * px) / area;
				if (s < 0 || s > 1 || t < 0 || t > 1) {
					continue;
				}
				double[][] uv = face.uv();
				double u = face.lockUv() ? i % SIZE + 0.5 : uv[0][0] + s * (uv[1][0] - uv[0][0]) + t * (uv[3][0] - uv[0][0]);
				double v = face.lockUv() ? i / SIZE + 0.5 : uv[0][1] + s * (uv[1][1] - uv[0][1]) + t * (uv[3][1] - uv[0][1]);
				int color = sample(face.texture(), u / 16, v / 16);
				if (color >>> 24 > 0) {
					boolean covers = color >>> 24 >= 128 || pixels[i] == 0;
					pixels[i] = over(color, pixels[i]);
					if (covers) {
						tints[i] = (byte) (face.tint() + 1);
					}
				}
			}
		}
		return new Top(pixels, tints, false);
	}

	/** A place (0 to 1) of a texture's first frame; larger textures are averaged to 16 pixels. */
	private static int sample(Picture texture, double u, double v) {
		int side = Math.min(texture.width(), texture.height());
		int step = Math.max(1, side / SIZE);
		int x = Math.max(0, Math.min(side - step, (int) Math.floor(u * side / step) * step));
		int y = Math.max(0, Math.min(side - step, (int) Math.floor(v * side / step) * step));
		if (step == 1) {
			return texture.pixels()[y * texture.width() + x];
		}
		long a = 0, r = 0, g = 0, b = 0;
		for (int j = 0; j < step; j++) {
			for (int i = 0; i < step; i++) {
				int color = texture.pixels()[(y + j) * texture.width() + x + i];
				int alpha = color >>> 24;
				a += alpha;
				r += (long) (color >> 16 & 255) * alpha;
				g += (long) (color >> 8 & 255) * alpha;
				b += (long) (color & 255) * alpha;
			}
		}
		return a == 0 ? 0 : (int) (a / (step * step)) << 24 | (int) (r / a) << 16 | (int) (g / a) << 8 | (int) (b / a);
	}

	/** A colour drawn over another (ARGB). */
	public static int over(int top, int under) {
		int alpha = top >>> 24;
		int below = under >>> 24;
		if (alpha == 255 || below == 0) {
			return top;
		}
		if (alpha == 0) {
			return under;
		}
		int out = alpha + below * (255 - alpha) / 255;
		int color = out << 24;
		for (int shift = 0; shift <= 16; shift += 8) {
			int c = ((top >> shift & 255) * alpha + (under >> shift & 255) * below * (255 - alpha) / 255) / out;
			color |= Math.min(255, c) << shift;
		}
		return color;
	}

	private static double[] vector(JsonArray array) {
		return new double[] {array.get(0).getAsDouble(), array.get(1).getAsDouble(), array.get(2).getAsDouble()};
	}

	private static double number(JsonObject json, String name, double otherwise) {
		return json.has(name) ? json.get(name).getAsDouble() : otherwise;
	}

	private static @Nullable String text(JsonObject json, String name) {
		return json.has(name) ? json.get(name).getAsString() : null;
	}
}
