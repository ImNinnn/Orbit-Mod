package dev.orbit.cosmetic.common.library;

import dev.orbit.cosmetic.common.util.Json;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import dev.orbit.cosmetic.common.anim.AnimationClip;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.AnimationTrigger;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.LoopMode;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.armor.ArmorSlot;
import dev.orbit.cosmetic.common.anim.PhysicsSource;
import dev.orbit.cosmetic.common.model.ArmsPart;
import dev.orbit.cosmetic.common.model.BBModelParser;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.cosmetic.common.model.ParticleEmitters;
import dev.orbit.cosmetic.common.protocol.EquipCodec;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The shareable settings of one cosmetic, stored next to the model with the same name:
 * {@code top_hat.bbmodel} has {@code top_hat.json}. It holds optional details (name, author, description), the
 * animation settings by animation name, the movement physics by part, and the colours of its tile in the Orbit
 * menu (one or two hex colours, see {@link TileColors}). Send both files to share a configured cosmetic.
 *
 * <pre>{@code
 * {
 *   "orbitCosmetic": 1,
 *   "model": "top_hat.bbmodel",
 *   "name": "Top hat", "author": "...", "description": "...",
 *   "animations": { "idle": { "trigger": "idle", "loop": "LOOP", "speed": 1.0, "priority": 10, "interrupt": false } },
 *   "physics": { "<group uuid>": { "part": "brim", "rotation_x": { "source": "FORWARD", "strength": 8, "min": 0, "max": 40, "resistance": 0.6 } } },
 *   "avoid_blocks": { "<group uuid>": { "part": "tail", "max": 45 } },
 *   "inside": { "<group uuid>": { "part": "tail", "mode": "split", "delay": 2 } },
 *             (or { "part": "rope", "mode": "ragdoll", "stiffness": 0.3, "gravity": 1, "damping": 0.3 })
 *   "when": { "<group uuid>": { "part": "wing", "mode": "except", "actions": ["gliding"] } },
 *   "particles": { "<group uuid>": { "part": "particle1", "enabled": true, "texture": "particle", "glow": false, "speedY": 0.5,
 *                  "when": { "mode": "only", "actions": ["gliding"] }, ... } },
 *   "armor": { "<group or element uuid>": { "part": "chestplate", "slot": "chest", "hide": false } },
 *   "gradient": ["#3B82F6"]
 * }
 * }</pre>
 *
 * Emote files have the same kind of file, with {@code "mode"} (standard or mobile) and {@code "particles"}.
 *
 * Files may come from other people, so they are read as untrusted data: size-limited, every value sanitized,
 * unknown keys kept untouched. A same-named JSON without the {@code orbitCosmetic} key belongs to another
 * program (Blockbench can export one) and is never overwritten.
 */
public final class CosmeticSettingsFile {
	public static final String MARKER = "orbitCosmetic";
	public static final int FORMAT = 1;
	private static final int MAX_BYTES = 256 * 1024;
	private static final int MAX_TEXT = 512;
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

	/** What was read from disk. {@code root} keeps unknown keys so rewriting does not lose them. */
	public record Data(
		JsonObject root,
		boolean exists,
		boolean foreign,
		String problem,
		long modified,
		String name,
		String author,
		String description,
		Map<String, AnimationSettings> animations,
		Map<String, List<AxisDrive>> physics,
		Map<String, SavedParticles> particles
	) {
		static Data empty() {
			return new Data(new JsonObject(), false, false, null, -1, null, null, null, Map.of(), new LinkedHashMap<>(), new LinkedHashMap<>());
		}
	}

	/**
	 * Saved settings of one particle emitter. The texture is kept by name, so it survives textures being added or
	 * reordered; the settings' bone and texture indexes are filled in against the model when used.
	 */
	public record SavedParticles(String texture, ParticleSettings settings) {
	}

	private CosmeticSettingsFile() {
	}

	public static Path pathFor(Path model) {
		String file = model.getFileName().toString();
		String base = file.toLowerCase(Locale.ROOT).endsWith(".bbmodel") ? file.substring(0, file.length() - ".bbmodel".length()) : file;
		return model.resolveSibling(base + ".json");
	}

	public static long modified(Path model) {
		try {
			Path file = pathFor(model);
			return Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) ? Files.getLastModifiedTime(file).toMillis() : -1;
		} catch (IOException e) {
			return -1;
		}
	}

	/** Reads the settings file of a model. Blocking; never throws. */
	public static Data read(Path model) {
		Path file = pathFor(model);
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) {
			return Data.empty();
		}
		long modified = modified(model);
		JsonObject root;
		try {
			if (Files.size(file) > MAX_BYTES) {
				return new Data(new JsonObject(), true, true, file.getFileName() + " is larger than " + MAX_BYTES / 1024 + " KiB and was ignored", modified, null, null, null, Map.of(), new LinkedHashMap<>(), new LinkedHashMap<>());
			}
			root = parse(Files.readString(file, StandardCharsets.UTF_8));
		} catch (IOException | JsonParseException | IllegalStateException | StackOverflowError e) {
			return new Data(new JsonObject(), true, true, file.getFileName() + " could not be read; it is left untouched and defaults are used", modified, null, null, null, Map.of(), new LinkedHashMap<>(), new LinkedHashMap<>());
		}
		if (root == null || !root.has(MARKER)) {
			return new Data(new JsonObject(), true, true, file.getFileName() + " is not an Orbit settings file; settings changes are not saved to it", modified, null, null, null, Map.of(), new LinkedHashMap<>(), new LinkedHashMap<>());
		}
		return new Data(root, true, false, null, modified, text(root, "name"), text(root, "author"), text(root, "description"),
			readAnimations(root), readPhysics(root), readParticles(root));
	}

	/** Parses settings JSON (also used for imported files). Returns null if it is not a JSON object. */
	public static JsonObject parse(String text) {
		JsonElement element = Json.parseLenient(text, 32);
		return element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	private static Map<String, AnimationSettings> readAnimations(JsonObject root) {
		Map<String, AnimationSettings> result = new LinkedHashMap<>();
		JsonObject animations = object(root, "animations");
		if (animations == null) {
			return result;
		}
		for (Map.Entry<String, JsonElement> entry : animations.entrySet()) {
			if (result.size() >= EquipCodec.MAX_ANIMATIONS || !entry.getValue().isJsonObject()) {
				continue;
			}
			JsonObject s = entry.getValue().getAsJsonObject();
			// EZAnims names, or Orbit's older ones (IDLE, SNEAK, BACKWARDS…), which stay readable.
			AnimationTrigger named = AnimationTrigger.byName(text(s, "trigger"));
			AnimationTrigger trigger = named == null ? AnimationTrigger.NONE : named;
			result.put(BBModelParser.sanitizeName(entry.getKey()), new AnimationSettings(
				trigger,
				parseEnum(LoopMode.class, text(s, "loop"), trigger.defaultLoop()),
				number(s, "speed", 1),
				(int) number(s, "priority", trigger.defaultPriority()),
				bool(s, "interrupt"),
				number(s, "minWait", AnimationSettings.DEFAULT_MIN_WAIT),
				number(s, "maxWait", AnimationSettings.DEFAULT_MAX_WAIT)
			));
		}
		return result;
	}

	private static Map<String, List<AxisDrive>> readPhysics(JsonObject root) {
		Map<String, List<AxisDrive>> result = new LinkedHashMap<>();
		JsonObject physics = object(root, "physics");
		if (physics == null) {
			return result;
		}
		for (Map.Entry<String, JsonElement> entry : physics.entrySet()) {
			if (result.size() >= EquipCodec.MAX_PHYSICS_LINKS || !entry.getValue().isJsonObject() || entry.getKey().length() > MAX_TEXT) {
				continue;
			}
			JsonObject part = entry.getValue().getAsJsonObject();
			List<AxisDrive> axes = new ArrayList<>(PhysicsLink.AXES);
			for (int axis = 0; axis < PhysicsLink.AXES; axis++) {
				JsonObject drive = object(part, PhysicsLink.AXIS_NAMES[axis]);
				axes.add(drive == null ? AxisDrive.OFF : new AxisDrive(
					parseEnum(PhysicsSource.class, text(drive, "source"), PhysicsSource.NONE),
					number(drive, "strength", 0),
					number(drive, "min", 0),
					number(drive, "max", 0),
					number(drive, "resistance", 0.5f)
				).clamped(axis >= 3));
			}
			result.put(entry.getKey(), List.copyOf(axes));
		}
		return result;
	}

	/** The particle emitters' settings by part key, as stored. Values are clamped like any {@link ParticleSettings}. */
	static Map<String, SavedParticles> readParticles(JsonObject root) {
		Map<String, SavedParticles> result = new LinkedHashMap<>();
		JsonObject particles = object(root, "particles");
		if (particles == null) {
			return result;
		}
		for (Map.Entry<String, JsonElement> entry : particles.entrySet()) {
			if (result.size() >= ParticleSettings.MAX_EMITTERS || !entry.getValue().isJsonObject() || entry.getKey().length() > MAX_TEXT) {
				continue;
			}
			JsonObject json = entry.getValue().getAsJsonObject();
			ParticleSettings defaults = ParticleSettings.defaults(0, 0);
			float[] values = defaults.values();
			for (int i = 0; i < values.length; i++) {
				values[i] = number(json, ParticleSettings.VALUE_NAMES[i], values[i]);
			}
			JsonElement enabled = json.get("enabled");
			ParticleSettings settings = defaults.withValues(values)
				.withEnabled(enabled == null || !enabled.isJsonPrimitive() || !enabled.getAsJsonPrimitive().isBoolean() || enabled.getAsBoolean())
				.withGlow(bool(json, "glow"))
				.withWhen(dev.orbit.cosmetic.common.anim.ActionCondition.fromJson(json.get("when")));
			result.put(entry.getKey(), new SavedParticles(text(json, "texture"), settings));
		}
		return result;
	}

	/** Puts particle settings into a settings file's JSON (replacing what it had). */
	public static void writeParticles(JsonObject out, CosmeticModel model, Map<String, SavedParticles> particles) {
		JsonObject parts = new JsonObject();
		for (Map.Entry<String, SavedParticles> entry : particles.entrySet()) {
			ParticleSettings settings = entry.getValue().settings();
			JsonObject json = new JsonObject();
			String name = partName(model, entry.getKey());
			if (name != null) {
				json.addProperty("part", name);
			}
			json.addProperty("enabled", settings.enabled());
			if (entry.getValue().texture() != null) {
				json.addProperty("texture", entry.getValue().texture());
			}
			json.addProperty("glow", settings.glow());
			JsonObject when = settings.when().toJson();
			if (when != null) {
				json.add("when", when);
			}
			float[] values = settings.values();
			for (int i = 0; i < values.length; i++) {
				json.addProperty(ParticleSettings.VALUE_NAMES[i], values[i]);
			}
			parts.add(entry.getKey(), json);
		}
		out.add("particles", parts);
	}

	/**
	 * The emitters' settings for this model: the groups that have saved particle settings and still exist, in model
	 * order. A saved texture the model no longer has falls back to the default one.
	 */
	public static List<ParticleSettings> particles(CosmeticModel model, Map<String, SavedParticles> saved) {
		List<ParticleSettings> result = new ArrayList<>();
		for (Bone bone : model.bones()) {
			SavedParticles entry = saved.get(boneKey(bone));
			if (entry == null || result.size() >= ParticleSettings.MAX_EMITTERS) {
				continue;
			}
			int texture = textureIndex(model, entry.texture());
			result.add(entry.settings().withBone(bone.index()).withTexture(texture >= 0 ? texture : ParticleEmitters.defaultTexture(model)));
		}
		return result;
	}

	/**
	 * The particle emitters in a settings file (a featured item's, for previews), for this model; empty when the
	 * file has none or cannot be read.
	 */
	/**
	 * The animated textures (frames stacked in the image): as set in the settings file ({@code "textures"}, by
	 * texture name), else as Blockbench saved them in the model.
	 */
	public static List<dev.orbit.cosmetic.common.anim.TextureAnimation> textureAnimations(CosmeticModel model, JsonObject root) {
		List<dev.orbit.cosmetic.common.anim.TextureAnimation> defaults = dev.orbit.cosmetic.common.anim.TextureAnimation.defaults(model.textures());
		JsonObject saved = root != null && root.get("textures") instanceof JsonObject object ? object : null;
		if (saved == null) {
			return defaults;
		}
		List<dev.orbit.cosmetic.common.anim.TextureAnimation> result = new ArrayList<>();
		for (int i = 0; i < model.textures().size() && result.size() < dev.orbit.cosmetic.common.anim.TextureAnimation.MAX_PER_COSMETIC; i++) {
			var texture = model.textures().get(i);
			int index = i;
			if (saved.get(texture.name()) instanceof JsonObject json) {
				var animation = new dev.orbit.cosmetic.common.anim.TextureAnimation(i, integer(json, "frame_width", texture.width()),
					integer(json, "frame_height", texture.height()), integer(json, "frame_ticks", 1));
				if (animation.frames(texture) > 1) {
					result.add(animation);
				}
				continue;
			}
			defaults.stream().filter(animation -> animation.texture() == index).findFirst().ifPresent(result::add);
		}
		return List.copyOf(result);
	}

	/** The settings with a texture's animation set: frames of this size, each shown {@code ticks} ticks. */
	public static JsonObject withTextureAnimation(JsonObject root, String texture, int frameWidth, int frameHeight, int ticks) {
		JsonObject result = root.deepCopy();
		JsonObject textures = result.get("textures") instanceof JsonObject object ? object : new JsonObject();
		JsonObject json = new JsonObject();
		json.addProperty("frame_width", frameWidth);
		json.addProperty("frame_height", frameHeight);
		json.addProperty("frame_ticks", ticks);
		textures.add(texture, json);
		result.add("textures", textures);
		return result;
	}

	private static int integer(JsonObject json, String key, int fallback) {
		try {
			return json.has(key) ? json.get(key).getAsInt() : fallback;
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	/**
	 * The player's own parts a settings file's JSON hides ({@code "player": {"hide": {"HEAD": true, ...}}}; bits of
	 * the anchor ordinals), whether or not the model can hide them.
	 */
	public static int hiddenParts(JsonObject root) {
		int mask = 0;
		if (root != null && root.get("player") instanceof JsonObject player && player.get("hide") instanceof JsonObject hide) {
			for (dev.orbit.cosmetic.common.model.Anchor part : dev.orbit.cosmetic.common.model.BodyParts.PARTS) {
				JsonElement value = hide.get(part.name());
				if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isBoolean() && value.getAsBoolean()) {
					mask |= dev.orbit.cosmetic.common.model.BodyParts.bit(part);
				}
			}
		}
		return mask;
	}

	/** Like {@link #hiddenParts(JsonObject)}, from a settings file's bytes (0 when they do not read). */
	public static int hiddenPartsIn(byte[] settings) {
		try {
			return hiddenParts(parse(new String(settings, java.nio.charset.StandardCharsets.UTF_8)));
		} catch (RuntimeException e) {
			return 0;
		}
	}

	public static List<ParticleSettings> particlesIn(byte[] settings, CosmeticModel model) {
		try {
			JsonObject root = parse(new String(settings, java.nio.charset.StandardCharsets.UTF_8));
			return root == null ? List.of() : particles(model, readParticles(root));
		} catch (RuntimeException e) {
			return List.of();
		}
	}

	/**
	 * The armor parts in a settings file's JSON ({@code "armor"}), for this model: groups that still exist, in model
	 * order, then elements (keyed by their uuid), at most {@link ArmorPart#MAX_PER_COSMETIC}.
	 */
	public static List<ArmorPart> armorParts(CosmeticModel model, JsonObject root) {
		JsonObject armor = object(root, "armor");
		List<ArmorPart> result = new ArrayList<>();
		if (armor == null) {
			return result;
		}
		for (Bone bone : model.bones()) {
			JsonObject json = object(armor, boneKey(bone));
			ArmorSlot slot = json == null ? null : ArmorSlot.byName(text(json, "slot"));
			if (slot != null && result.size() < ArmorPart.MAX_PER_COSMETIC) {
				result.add(new ArmorPart(bone.index(), slot, bool(json, "hide")));
			}
		}
		for (int e = 0; e < model.elements().size(); e++) {
			CosmeticModel.Element element = model.elements().get(e);
			JsonObject json = object(armor, element.uuid());
			ArmorSlot slot = json == null ? null : ArmorSlot.byName(text(json, "slot"));
			if (slot != null && result.size() < ArmorPart.MAX_PER_COSMETIC) {
				result.add(new ArmorPart(element.bone(), slot, bool(json, "hide"), e));
			}
		}
		return result;
	}

	/**
	 * A copy of a settings file's JSON where a group, or an element ({@code unit}: see {@link ArmorPart#unit}), is an
	 * armor part for {@code slot} (null: not armor any more), hiding Minecraft's own piece or not.
	 */
	public static JsonObject withArmor(JsonObject root, CosmeticModel model, int unit, ArmorSlot slot, boolean hide) {
		JsonObject out = root.deepCopy();
		JsonObject armor = object(out, "armor");
		if (armor == null) {
			armor = new JsonObject();
			out.add("armor", armor);
		}
		boolean element = unit >= model.bones().size();
		String key = element ? model.elements().get(unit - model.bones().size()).uuid() : boneKey(model.bones().get(unit));
		String name = element ? model.elements().get(unit - model.bones().size()).name() : model.bones().get(unit).name();
		if (slot == null) {
			armor.remove(key);
		} else {
			JsonObject json = new JsonObject();
			json.addProperty("part", name);
			json.addProperty("slot", slot.id());
			json.addProperty("hide", hide);
			armor.add(key, json);
		}
		return out;
	}

	/**
	 * The parts that only show with slim or with classic arms ({@code "arms": {"<key>": {"part", "show": "slim" |
	 * "classic" | "always"}}}), on top of those the group names make (see {@link ArmsPart}).
	 */
	public static List<ArmsPart> armsParts(CosmeticModel model, JsonObject root) {
		JsonObject arms = object(root, "arms");
		if (arms == null) {
			return ArmsPart.defaults(model);
		}
		List<ArmsPart> result = new ArrayList<>();
		int units = model.bones().size() + model.elements().size();
		for (int unit = 0; unit < units && result.size() < ArmsPart.MAX_PER_COSMETIC; unit++) {
			Boolean slim = armsByName(model, unit);
			JsonObject json = object(arms, unitKey(model, unit));
			String show = json == null ? null : text(json, "show");
			if (show != null) {
				slim = show.equals("slim") ? Boolean.TRUE : show.equals("classic") ? Boolean.FALSE : null;
			}
			if (slim != null) {
				result.add(new ArmsPart(unit, slim));
			}
		}
		return result;
	}

	private static Boolean armsByName(CosmeticModel model, int unit) {
		return unit < model.bones().size() ? ArmsPart.byName(model.bones().get(unit).name()) : null;
	}

	/** What a group or an element ({@code unit}: see {@link ArmorPart#unit}) is named by in the settings file. */
	private static String unitKey(CosmeticModel model, int unit) {
		return unit >= model.bones().size() ? model.elements().get(unit - model.bones().size()).uuid() : boneKey(model.bones().get(unit));
	}

	/** A copy of the settings where a part shows with slim arms (TRUE), classic ones (FALSE) or both (null). */
	public static JsonObject withArms(JsonObject root, CosmeticModel model, int unit, Boolean slim) {
		JsonObject out = root.deepCopy();
		JsonObject arms = object(out, "arms");
		if (arms == null) {
			arms = new JsonObject();
			out.add("arms", arms);
		}
		String key = unitKey(model, unit);
		if (java.util.Objects.equals(slim, armsByName(model, unit))) {
			arms.remove(key);
		} else {
			JsonObject json = new JsonObject();
			json.addProperty("part", unit >= model.bones().size() ? model.elements().get(unit - model.bones().size()).name() : model.bones().get(unit).name());
			json.addProperty("show", slim == null ? "always" : slim ? "slim" : "classic");
			arms.add(key, json);
		}
		if (arms.size() == 0) {
			out.remove("arms");
		}
		return out;
	}

	/**
	 * How far each movement part bends away from blocks ({@code "avoid_blocks": {"<group key>": {"part", "max"}}}),
	 * in degrees by group index; parts that go through blocks are left out.
	 */
	public static Map<Integer, Integer> avoidBlocks(CosmeticModel model, JsonObject root) {
		JsonObject avoid = object(root, "avoid_blocks");
		Map<Integer, Integer> result = new LinkedHashMap<>();
		if (avoid == null) {
			return result;
		}
		for (Bone bone : model.bones()) {
			JsonObject json = object(avoid, boneKey(bone));
			int degrees = json == null ? 0 : Math.round(number(json, "max", 0));
			if (degrees > 0) {
				result.put(bone.index(), Math.min(PhysicsLink.MAX_AVOID_BLOCKS, degrees));
			}
		}
		return result;
	}

	/**
	 * When each movement part moves ({@code "when": {"<group key>": {"part", "mode": "only"|"except", "actions": [...]}}}),
	 * by group index; parts that always move are left out.
	 */
	public static Map<Integer, dev.orbit.cosmetic.common.anim.ActionCondition> when(CosmeticModel model, JsonObject root) {
		JsonObject when = object(root, "when");
		Map<Integer, dev.orbit.cosmetic.common.anim.ActionCondition> result = new LinkedHashMap<>();
		if (when == null) {
			return result;
		}
		for (Bone bone : model.bones()) {
			dev.orbit.cosmetic.common.anim.ActionCondition condition = dev.orbit.cosmetic.common.anim.ActionCondition.fromJson(when.get(boneKey(bone)));
			if (!condition.isAlways()) {
				result.put(bone.index(), condition);
			}
		}
		return result;
	}

	/** A copy of a settings file's JSON where a movement part moves only (or except) while... ({@code always}: removed). */
	public static JsonObject withWhen(JsonObject root, CosmeticModel model, int bone, dev.orbit.cosmetic.common.anim.ActionCondition condition) {
		JsonObject out = root.deepCopy();
		JsonObject when = object(out, "when");
		if (when == null) {
			when = new JsonObject();
			out.add("when", when);
		}
		Bone b = model.bones().get(bone);
		JsonObject json = condition.toJson();
		if (json == null) {
			when.remove(boneKey(b));
		} else {
			JsonObject entry = new JsonObject();
			entry.addProperty("part", b.name());
			entry.add("mode", json.get("mode"));
			entry.add("actions", json.get("actions"));
			when.add(boneKey(b), entry);
		}
		return out;
	}

	/** A copy of a settings file's JSON where a group bends up to {@code degrees} away from blocks (0: not at all). */
	public static JsonObject withAvoidBlocks(JsonObject root, CosmeticModel model, int bone, int degrees) {
		JsonObject out = root.deepCopy();
		JsonObject avoid = object(out, "avoid_blocks");
		if (avoid == null) {
			avoid = new JsonObject();
			out.add("avoid_blocks", avoid);
		}
		Bone b = model.bones().get(bone);
		if (degrees <= 0) {
			avoid.remove(boneKey(b));
		} else {
			JsonObject json = new JsonObject();
			json.addProperty("part", b.name());
			json.addProperty("max", Math.min(PhysicsLink.MAX_AVOID_BLOCKS, degrees));
			avoid.add(boneKey(b), json);
		}
		return out;
	}

	/**
	 * How a movement part's movement goes to the groups inside it: see {@link PhysicsLink#inside},
	 * {@link PhysicsLink#followDelay} and {@link PhysicsLink#ragdoll}.
	 */
	public record InsideSetting(PhysicsLink.Inside mode, int delay, PhysicsLink.Ragdoll ragdoll) {
		public static final InsideSetting OFF = new InsideSetting(PhysicsLink.Inside.OFF, 0, PhysicsLink.Ragdoll.DEFAULT);

		public InsideSetting {
			if (ragdoll == null) {
				ragdoll = PhysicsLink.Ragdoll.DEFAULT;
			}
		}

		public InsideSetting withMode(PhysicsLink.Inside value) {
			return new InsideSetting(value, delay, ragdoll);
		}

		public InsideSetting withDelay(int value) {
			return new InsideSetting(mode, value, ragdoll);
		}

		public InsideSetting withRagdoll(PhysicsLink.Ragdoll value) {
			return new InsideSetting(mode, delay, value);
		}
	}

	/**
	 * Which movement parts move the groups inside them too
	 * ({@code "inside": {"<group key>": {"part", "mode": "split" or "each", "delay": ticks}}}, or for a ragdoll
	 * {@code {"part", "mode": "ragdoll", "stiffness", "gravity", "damping"}}), by group index; parts that move alone are
	 * left out.
	 */
	public static Map<Integer, InsideSetting> inside(CosmeticModel model, JsonObject root) {
		JsonObject inside = object(root, "inside");
		Map<Integer, InsideSetting> result = new LinkedHashMap<>();
		if (inside == null) {
			return result;
		}
		for (Bone bone : model.bones()) {
			JsonObject json = object(inside, boneKey(bone));
			if (json == null || !json.has("mode") || !json.get("mode").isJsonPrimitive()) {
				continue;
			}
			PhysicsLink.Inside mode = switch (json.get("mode").getAsString().toLowerCase(java.util.Locale.ROOT)) {
				case "split" -> PhysicsLink.Inside.SPLIT;
				case "each" -> PhysicsLink.Inside.EACH;
				case "ragdoll" -> PhysicsLink.Inside.RAGDOLL;
				default -> PhysicsLink.Inside.OFF;
			};
			if (mode != PhysicsLink.Inside.OFF) {
				int delay = Math.max(0, Math.min(PhysicsLink.MAX_FOLLOW_DELAY, Math.round(number(json, "delay", 0))));
				PhysicsLink.Ragdoll defaults = PhysicsLink.Ragdoll.DEFAULT;
				PhysicsLink.Ragdoll ragdoll = new PhysicsLink.Ragdoll(number(json, "stiffness", defaults.stiffness()), number(json, "gravity", defaults.gravity()),
					number(json, "damping", defaults.damping()));
				result.put(bone.index(), new InsideSetting(mode, delay, ragdoll));
			}
		}
		return result;
	}

	/** A copy of a settings file's JSON where a group's movement goes to the groups inside it as {@code setting} says. */
	public static JsonObject withInside(JsonObject root, CosmeticModel model, int bone, InsideSetting setting) {
		JsonObject out = root.deepCopy();
		JsonObject inside = object(out, "inside");
		if (inside == null) {
			inside = new JsonObject();
			out.add("inside", inside);
		}
		Bone b = model.bones().get(bone);
		if (setting.mode() == PhysicsLink.Inside.OFF) {
			inside.remove(boneKey(b));
			if (inside.size() == 0) {
				out.remove("inside");
			}
		} else {
			JsonObject json = new JsonObject();
			json.addProperty("part", b.name());
			json.addProperty("mode", setting.mode().name().toLowerCase(java.util.Locale.ROOT));
			if (setting.mode() == PhysicsLink.Inside.RAGDOLL) {
				json.addProperty("stiffness", round2(setting.ragdoll().stiffness()));
				json.addProperty("gravity", round2(setting.ragdoll().gravity()));
				json.addProperty("damping", round2(setting.ragdoll().damping()));
			} else {
				json.addProperty("delay", Math.max(0, Math.min(PhysicsLink.MAX_FOLLOW_DELAY, setting.delay())));
			}
			inside.add(boneKey(b), json);
		}
		return out;
	}

	private static float round2(float value) {
		return Math.round(value * 100) / 100F;
	}

	/** Settings for a group that just became an emitter. */
	public static ParticleSettings newEmitter(CosmeticModel model, int bone) {
		return ParticleSettings.defaults(bone, ParticleEmitters.defaultTexture(model));
	}

	/** The key a part's settings are stored under: its group's UUID, or its name when it has none. */
	public static String boneKey(Bone bone) {
		return bone.uuid() != null ? bone.uuid() : "name:" + bone.name();
	}

	static int textureIndex(CosmeticModel model, String name) {
		if (name == null) {
			return -1;
		}
		for (int i = 0; i < model.textures().size(); i++) {
			if (name.equals(model.textures().get(i).name())) {
				return i;
			}
		}
		return -1;
	}

	/**
	 * Writes the settings, keeping details and unknown keys already in the file.
	 *
	 * @return the new modification time, or -1 if writing failed
	 */
	public static long write(Path model, JsonObject root, CosmeticModel cosmetic, List<AnimationSettings> settings, Map<String, List<AxisDrive>> physics,
		Map<String, SavedParticles> particles) {
		JsonObject out = root.deepCopy();
		out.addProperty(MARKER, FORMAT);
		out.addProperty("model", model.getFileName().toString());
		JsonObject animations = new JsonObject();
		for (int i = 0; i < cosmetic.animations().size() && i < settings.size(); i++) {
			AnimationClip clip = cosmetic.animations().get(i);
			AnimationSettings s = settings.get(i);
			JsonObject json = new JsonObject();
			json.addProperty("trigger", s.trigger().id());
			json.addProperty("loop", s.loop().name());
			json.addProperty("speed", s.speed());
			json.addProperty("priority", s.priority());
			json.addProperty("interrupt", s.interrupt());
			if (s.trigger() == AnimationTrigger.RANDOM) {
				json.addProperty("minWait", s.minWait());
				json.addProperty("maxWait", s.maxWait());
			}
			animations.add(clip.name(), json);
		}
		out.add("animations", animations);
		JsonObject parts = new JsonObject();
		for (Map.Entry<String, List<AxisDrive>> entry : physics.entrySet()) {
			JsonObject part = new JsonObject();
			String name = partName(cosmetic, entry.getKey());
			if (name != null) {
				part.addProperty("part", name);
			}
			for (int axis = 0; axis < PhysicsLink.AXES && axis < entry.getValue().size(); axis++) {
				AxisDrive drive = entry.getValue().get(axis);
				if (drive.source() == PhysicsSource.NONE && drive.strength() == 0 && drive.min() == 0 && drive.max() == 0) {
					continue;
				}
				JsonObject json = new JsonObject();
				json.addProperty("source", drive.source().name());
				json.addProperty("strength", drive.strength());
				json.addProperty("min", drive.min());
				json.addProperty("max", drive.max());
				json.addProperty("resistance", drive.resistance());
				part.add(PhysicsLink.AXIS_NAMES[axis], json);
			}
			parts.add(entry.getKey(), part);
		}
		out.add("physics", parts);
		writeParticles(out, cosmetic, particles);
		return save(model, root, out);
	}

	/** Writes {@code out} as the model's settings file and makes {@code root} hold it; returns the new modification time or -1. */
	public static long save(Path model, JsonObject root, JsonObject out) {
		Path file = pathFor(model);
		try {
			Path temp = file.resolveSibling(file.getFileName() + ".tmp");
			Files.writeString(temp, GSON.toJson(out), StandardCharsets.UTF_8);
			Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
			root.entrySet().clear();
			out.entrySet().forEach(e -> root.add(e.getKey(), e.getValue()));
			return modified(model);
		} catch (IOException e) {
			return -1;
		}
	}

	/** Whether a file is an Orbit settings file (checked before importing a JSON next to a model). */
	public static boolean isSettingsFile(Path file) {
		try {
			if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) || Files.size(file) > MAX_BYTES) {
				return false;
			}
			JsonObject root = parse(Files.readString(file, StandardCharsets.UTF_8));
			return root != null && root.has(MARKER);
		} catch (IOException | JsonParseException | IllegalStateException | StackOverflowError e) {
			return false;
		}
	}

	/** A new settings file holding only the marker and the model's name (for emote files). */
	public static byte[] minimal(String modelFile) {
		JsonObject root = new JsonObject();
		root.addProperty(MARKER, FORMAT);
		root.addProperty("model", modelFile);
		return GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
	}

	/** Whether downloaded bytes are an Orbit settings file (size-limited JSON object with the marker key). */
	public static boolean isSettingsJson(byte[] bytes) {
		if (bytes.length > MAX_BYTES) {
			return false;
		}
		try {
			JsonObject root = parse(new String(bytes, StandardCharsets.UTF_8));
			return root != null && root.has(MARKER);
		} catch (JsonParseException | IllegalStateException | StackOverflowError e) {
			return false;
		}
	}

	/**
	 * A settings file with tile colours: {@code settings} (an Orbit settings file, or null for a new one) with its
	 * {@code "gradient"} set, unless it has one already.
	 */
	public static byte[] withGradient(byte[] settings, String modelFile, JsonElement gradient) {
		JsonObject root = settings == null ? null : parse(new String(settings, StandardCharsets.UTF_8));
		if (root == null) {
			root = new JsonObject();
			root.addProperty(MARKER, FORMAT);
			root.addProperty("model", modelFile);
		}
		if (!root.has("gradient")) {
			root.add("gradient", gradient.deepCopy());
		}
		return GSON.toJson(root).getBytes(StandardCharsets.UTF_8);
	}

	private static String partName(CosmeticModel model, String key) {
		for (Bone bone : model.bones()) {
			String boneKey = bone.uuid() != null ? bone.uuid() : "name:" + bone.name();
			if (boneKey.equals(key)) {
				return bone.name();
			}
		}
		return null;
	}

	private static JsonObject object(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
	}

	private static String text(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		if (element == null || !element.isJsonPrimitive()) {
			return null;
		}
		String value = element.getAsString();
		if (value.length() > MAX_TEXT) {
			value = value.substring(0, MAX_TEXT);
		}
		// Strip control characters and formatting codes so shared text cannot mess up the UI.
		return value.replaceAll("[\\p{Cntrl}§]", " ").trim();
	}

	private static float number(JsonObject parent, String key, float fallback) {
		JsonElement element = parent.get(key);
		if (element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber()) {
			float value = element.getAsFloat();
			return Float.isFinite(value) ? value : fallback;
		}
		return fallback;
	}

	private static boolean bool(JsonObject parent, String key) {
		JsonElement element = parent.get(key);
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean() && element.getAsBoolean();
	}

	private static <E extends Enum<E>> E parseEnum(Class<E> type, String name, E fallback) {
		if (name == null) {
			return fallback;
		}
		try {
			return Enum.valueOf(type, name.toUpperCase(Locale.ROOT));
		} catch (IllegalArgumentException e) {
			return fallback;
		}
	}
}
