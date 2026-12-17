package dev.orbit.cosmetic.common.model;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import dev.orbit.cosmetic.common.armor.ArmorTextures;
import dev.orbit.cosmetic.common.util.DataUrls;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * What names do: some group and texture names change how Orbit treats them ({@code HEAD}, {@code ROTATION},
 * {@code RightItemPivot}, {@code SKIN}, {@code armor_diamond}...). Here each of those is a role, so a screen can list
 * them and give a group or texture another one, which renames it in the model file.
 */
public final class ModelNames {
	/** The role of a name that does nothing. */
	public static final String NONE = "none";
	private static final String PIVOT = "pivot_";
	private static final String ARMOR = "armor_";
	private static final String STYLE = "style_";
	/** The armor materials a texture can be given in a list (others by typing the name). */
	private static final List<String> MATERIALS = List.of("leather", "chainmail", "iron", "copper", "gold", "diamond", "netherite", "turtle");
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().serializeNulls().create();

	private ModelNames() {
	}

	// ---------------------------------------------------------------- groups

	/** Every role a group can have, in menu order, {@link #NONE} first. */
	public static List<String> groupRoles() {
		List<String> roles = new ArrayList<>();
		roles.add(NONE);
		for (Anchor anchor : Anchor.values()) {
			if (anchor != Anchor.ROOT) {
				roles.add(anchor.name().toLowerCase(Locale.ROOT));
			}
		}
		roles.add("slim");
		roles.add("classic");
		for (int i = 0; i < FiguraPivot.count(); i++) {
			roles.add(PIVOT + FiguraPivot.byOrdinal(i).name().toLowerCase(Locale.ROOT));
		}
		return roles;
	}

	public static String groupRole(String name) {
		Anchor anchor = Anchor.fromGroupName(name);
		if (anchor != null) {
			return anchor.name().toLowerCase(Locale.ROOT);
		}
		Boolean slim = ArmsPart.byName(name);
		if (slim != null) {
			return slim ? "slim" : "classic";
		}
		FiguraPivot pivot = FiguraPivot.of(name);
		return pivot == null ? NONE : PIVOT + pivot.name().toLowerCase(Locale.ROOT);
	}

	/** The name that gives a group this role, keeping what it can of the one it has. */
	public static String groupName(String role, String name) {
		if (role.equals(groupRole(name))) {
			return name;
		}
		if (role.equals(NONE)) {
			String bare = withoutArms(name);
			return groupRole(bare).equals(NONE) ? bare : "my_" + bare.toLowerCase(Locale.ROOT);
		}
		if (role.equals("slim") || role.equals("classic")) {
			return withoutArms(name) + "_" + role.toUpperCase(Locale.ROOT);
		}
		if (role.startsWith(PIVOT)) {
			StringBuilder camel = new StringBuilder();
			for (String word : role.substring(PIVOT.length()).split("_")) {
				camel.append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
			}
			return camel.toString().equals("Cape") ? "Cape" : camel + "Pivot";
		}
		return role.toUpperCase(Locale.ROOT);
	}

	private static String withoutArms(String name) {
		String bare = name.trim().replaceAll("(?i)^(slim|classic)[^a-z0-9]+", "").replaceAll("(?i)[^a-z0-9]+(slim|classic)$", "");
		return ArmsPart.byName(bare) == null && !bare.isEmpty() ? bare : "group";
	}

	// ---------------------------------------------------------------- textures

	/** Every role a texture can be given from a list, {@link #NONE} first. */
	public static List<String> textureRoles() {
		List<String> roles = new ArrayList<>(Arrays.asList(NONE, "skin", "particle"));
		for (String material : MATERIALS) {
			roles.add(ARMOR + material);
		}
		roles.addAll(List.of("armor_default", "armor_leather_overlay", "elytra", "trim"));
		for (int style = 1; style <= TextureStyles.MAX; style++) {
			roles.add(STYLE + style);
		}
		return roles;
	}

	/** A texture's role; modded armor gives {@code armor_<material>}, which is not in {@link #textureRoles()}. */
	public static String textureRole(TextureData texture) {
		if (texture.isSkinSlot()) {
			return "skin";
		}
		String name = texture.name() == null ? "" : texture.name();
		String armor = ArmorTextures.key(name);
		if (armor != null) {
			return armor.equals(ArmorTextures.ELYTRA) ? "elytra" : ARMOR + armor;
		}
		if (ArmorTextures.trimKey(name) != null) {
			return "trim";
		}
		String base = withoutPng(name);
		if (TextureStyles.baseName(name) != null) {
			return STYLE + base.charAt(base.length() - 1);
		}
		return base.toLowerCase(Locale.ROOT).contains("particle") ? "particle" : NONE;
	}

	/** The name that gives a texture this role, keeping what it can of the one it has (and its .png). */
	public static String textureName(String role, TextureData texture) {
		String name = texture.name() == null ? "" : texture.name().trim();
		String now = textureRole(texture);
		if (role.equals(now)) {
			return name;
		}
		String bare = withoutPng(name);
		String png = name.substring(bare.length());
		if (role.startsWith(STYLE)) {
			String base = now.startsWith(STYLE) ? bare.substring(0, bare.length() - 3) : now.equals(NONE) || now.equals("particle") ? bare : "texture";
			return base + "_t" + role.substring(STYLE.length()) + png;
		}
		if (role.equals("skin")) {
			return "SKIN" + png;
		}
		if (role.equals("trim")) {
			// Any pattern: the first trim texture stands for those without one.
			return "trim_" + (now.equals(NONE) ? bare.toLowerCase(Locale.ROOT).replace(' ', '_') : "all") + png;
		}
		if (!role.equals(NONE)) {
			return role + png;
		}
		return (now.startsWith(STYLE) ? bare.substring(0, bare.length() - 3) : "texture") + png;
	}

	private static String withoutPng(String name) {
		String trimmed = name.trim();
		return trimmed.toLowerCase(Locale.ROOT).endsWith(".png") ? trimmed.substring(0, trimmed.length() - 4) : trimmed;
	}

	// ---------------------------------------------------------------- the model file

	/** The model file with a group renamed, or null when it is not in it. */
	public static byte[] renameGroup(byte[] model, Bone group, String name) throws BBModelParser.InvalidModelException {
		JsonObject root = BBModelParser.readJson(model, ModelLimits.HARD.maxFileBytes());
		// Format 5 keeps groups' names in "groups", older ones in the outliner's tree.
		boolean renamed = renameIn(root.get("groups"), group, name) | renameIn(root.get("outliner"), group, name);
		return renamed ? GSON.toJson(root).getBytes(StandardCharsets.UTF_8) : null;
	}

	private static boolean renameIn(JsonElement nodes, Bone group, String name) {
		if (!(nodes instanceof JsonArray)) {
			return false;
		}
		boolean renamed = false;
		for (JsonElement node : nodes.getAsJsonArray()) {
			if (!(node instanceof JsonObject)) {
				continue;
			}
			JsonObject object = node.getAsJsonObject();
			boolean same = group.uuid() != null ? group.uuid().equals(text(object, "uuid")) : group.name().equals(BBModelParser.sanitizeName(text(object, "name")));
			if (same && object.has("name")) {
				object.addProperty("name", name);
				renamed = true;
			}
			renamed |= renameIn(object.get("children"), group, name);
		}
		return renamed;
	}

	/** The model file (with its textures embedded) with a texture renamed, or null when it is not in it. */
	public static byte[] renameTexture(byte[] model, TextureData texture, String name) throws BBModelParser.InvalidModelException {
		JsonObject root = BBModelParser.readJson(model, ModelLimits.HARD.maxFileBytes());
		if (!(root.get("textures") instanceof JsonArray)) {
			return null;
		}
		JsonArray textures = root.getAsJsonArray("textures");
		for (int i = 0; i < textures.size(); i++) {
			if (!(textures.get(i) instanceof JsonObject)) {
				continue;
			}
			JsonObject object = textures.get(i).getAsJsonObject();
			String now = object.has("name") ? BBModelParser.sanitizeName(text(object, "name")) : "texture_" + i;
			String source = text(object, "source");
			// (Two textures can have the same name: the picture tells them apart.)
			if (texture.name().equals(now) && source != null && Arrays.equals(texture.png(), DataUrls.decodePng(source, ModelLimits.HARD.maxTotalTextureBytes()))) {
				object.addProperty("name", name);
				return GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
			}
		}
		return null;
	}

	private static String text(JsonObject object, String key) {
		JsonElement value = object.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
	}
}
