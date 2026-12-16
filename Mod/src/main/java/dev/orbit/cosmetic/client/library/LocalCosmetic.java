package dev.orbit.cosmetic.client.library;

import dev.orbit.cosmetic.common.library.CosmeticSettingsFile;
import dev.orbit.cosmetic.common.anim.AnimationClip;
import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.anim.AxisDrive;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.model.Bone;
import dev.orbit.cosmetic.common.protocol.EquippedCosmetic;
import dev.orbit.cosmetic.common.model.CosmeticModel;
import dev.orbit.cosmetic.common.model.Issue;
import dev.orbit.cosmetic.common.protocol.AssetId;

import com.google.gson.JsonObject;

import dev.orbit.cosmetic.common.model.Anchor;
import dev.orbit.cosmetic.common.model.BodyParts;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.Set;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** A cosmetic in Orbit/Cosmetics: one .bbmodel in its own folder. Mutated only on the client thread. */
public final class LocalCosmetic {
	/** Where a cosmetic sits on the player, for the Orbit menu's sections. */
	public enum Category {
		HEAD,
		BODY,
		ARMS,
		LEGS
	}

	public enum Status {
		/** Being read and validated in the background. */
		CHECKING,
		READY,
		INVALID
	}

	final Path path;
	/** Path relative to Orbit/Cosmetics with '/' separators; the key used in orbit-state.json. */
	final String key;
	long modified;
	long size;
	Status status = Status.CHECKING;
	List<Issue> issues = List.of();
	CosmeticModel model;
	AssetId asset;
	byte[] bytes;
	boolean loaded;
	String duplicateOf;
	/** Saved settings by animation name; survives edits of the model that reorder animations. */
	Map<String, AnimationSettings> savedSettings = Map.of();
	/** Saved physics by part key (see {@link #boneKey}); survives edits that reorder groups. */
	Map<String, List<AxisDrive>> savedPhysics = new LinkedHashMap<>();
	/** Saved particle settings by part key; emitters without any use the defaults. */
	Map<String, CosmeticSettingsFile.SavedParticles> savedParticles = new LinkedHashMap<>();
	/** Contents of the settings file, kept so unknown keys survive rewriting. */
	JsonObject settingsRoot = new JsonObject();
	long settingsModified = -1;
	/** A same-named JSON exists that is not an Orbit settings file; it is never written. */
	boolean settingsForeign;
	String settingsProblem;
	String nameOverride;
	/** The cosmetic's folder name, or its file name when a folder holds several models (set by every scan). */
	String baseName = "";
	String author;
	String description;
	/** The chosen alternate texture (see {@link dev.orbit.cosmetic.common.model.TextureStyles}). */
	int style;
	/** Tile colours from the settings file, or null. */
	int[] gradient;
	/** The player's parts it can hide (see {@link BodyParts#valid}), and those its settings hide. */
	int hideableParts;
	int hiddenParts;

	LocalCosmetic(Path path, String key) {
		this.path = path;
		this.key = key;
	}

	public Path path() {
		return path;
	}

	/**
	 * The player's own parts it can hide: those it draws something where they are (bits of {@link Anchor#ordinal()},
	 * see {@link BodyParts}).
	 */
	public int hideableParts() {
		return hideableParts;
	}

	/** The parts its settings hide ({@code "player": {"hide": {...}}}), whether or not they can be. */
	public int hiddenSetting() {
		return hiddenParts;
	}

	/** The player's parts it hides when worn: those its settings hide that it can hide. */
	public int replacedParts() {
		return hideableParts & hiddenParts;
	}

	/** Claimed from the featured catalog: kept as Orbit Cloud has it, and not edited. */
	public boolean isFeatured() {
		return key.startsWith(CosmeticLibrary.FEATURED);
	}

	public String key() {
		return key;
	}

	public String displayName() {
		if (nameOverride != null) {
			return nameOverride;
		}
		// The folder name, with underscores as spaces: Orbit/Cosmetics/cool_wings/ is "cool wings".
		return baseName.replace('_', ' ').trim();
	}

	public Status status() {
		return status;
	}

	public List<Issue> issues() {
		if (settingsProblem == null) {
			return issues;
		}
		List<Issue> all = new ArrayList<>(issues);
		all.add(Issue.warning("settings_file", settingsProblem));
		return all;
	}

	/** The JSON file next to the model that holds this cosmetic's settings and details. */
	public Path settingsPath() {
		return CosmeticSettingsFile.pathFor(path);
	}

	public String author() {
		return author;
	}

	public String description() {
		return description;
	}

	public CosmeticModel model() {
		return model;
	}

	public AssetId asset() {
		return asset;
	}

	/** Canonical (texture-embedded) bytes; what gets uploaded and what {@link #asset()} hashes. */
	public byte[] bytes() {
		return bytes;
	}

	public boolean isLoaded() {
		return loaded;
	}

	public boolean isUsable() {
		return status == Status.READY && duplicateOf == null;
	}

	public String duplicateOf() {
		return duplicateOf;
	}

	/** The sections of the Orbit menu this cosmetic appears in, from the body parts its geometry follows. */
	public Set<Category> categories() {
		Set<Category> categories = EnumSet.noneOf(Category.class);
		if (model == null) {
			return categories;
		}
		for (Anchor anchor : model.anchorsUsed()) {
			categories.add(switch (anchor) {
				case HEAD -> Category.HEAD;
				case LEFT_ARM, RIGHT_ARM -> Category.ARMS;
				case LEFT_LEG, RIGHT_LEG -> Category.LEGS;
				case BODY, ROOT, ROTATION -> Category.BODY;
			});
		}
		return categories;
	}

	public boolean hasAnimations() {
		return model != null && model.hasAnimations();
	}

	/** Stable identity of a part: its Blockbench uuid, or its name for files without uuids. */
	public String boneKey(int bone) {
		if (model == null || bone < 0 || bone >= model.bones().size()) {
			return null;
		}
		Bone b = model.bones().get(bone);
		return b.uuid() != null ? b.uuid() : "name:" + b.name();
	}

	/** Physics links resolved against the current model; links to parts that no longer exist are skipped. */
	public List<PhysicsLink> physicsLinks() {
		if (model == null) {
			return List.of();
		}
		List<PhysicsLink> links = new ArrayList<>();
		Map<Integer, Integer> avoid = CosmeticSettingsFile.avoidBlocks(model, settingsRoot);
		Map<Integer, CosmeticSettingsFile.InsideSetting> inside = CosmeticSettingsFile.inside(model, settingsRoot);
		Map<Integer, dev.orbit.cosmetic.common.anim.ActionCondition> when = CosmeticSettingsFile.when(model, settingsRoot);
		for (Map.Entry<String, List<AxisDrive>> entry : savedPhysics.entrySet()) {
			for (Bone bone : model.bones()) {
				String key = bone.uuid() != null ? bone.uuid() : "name:" + bone.name();
				if (key.equals(entry.getKey())) {
					CosmeticSettingsFile.InsideSetting setting = inside.getOrDefault(bone.index(), CosmeticSettingsFile.InsideSetting.OFF);
					links.add(new PhysicsLink(bone.index(), entry.getValue(), avoid.getOrDefault(bone.index(), 0), setting.mode(), setting.delay(), 0, setting.ragdoll(),
						when.getOrDefault(bone.index(), dev.orbit.cosmetic.common.anim.ActionCondition.ALWAYS)));
					break;
				}
			}
		}
		return links;
	}

	/** When a movement part moves (always, or only / except while the wearer does some actions). */
	public dev.orbit.cosmetic.common.anim.ActionCondition whenFor(int bone) {
		return model == null ? dev.orbit.cosmetic.common.anim.ActionCondition.ALWAYS
			: CosmeticSettingsFile.when(model, settingsRoot).getOrDefault(bone, dev.orbit.cosmetic.common.anim.ActionCondition.ALWAYS);
	}

	/** How far a part bends away from blocks, in degrees (0: it goes through them). */
	public int avoidBlocksFor(int bone) {
		return model == null ? 0 : CosmeticSettingsFile.avoidBlocks(model, settingsRoot).getOrDefault(bone, 0);
	}

	/** How a part's movement goes to the groups inside it. */
	public CosmeticSettingsFile.InsideSetting insideFor(int bone) {
		return model == null ? CosmeticSettingsFile.InsideSetting.OFF
			: CosmeticSettingsFile.inside(model, settingsRoot).getOrDefault(bone, CosmeticSettingsFile.InsideSetting.OFF);
	}

	/** The axes configured for a part, or null if it has no physics. */
	public List<AxisDrive> physicsFor(int bone) {
		String key = boneKey(bone);
		return key == null ? null : savedPhysics.get(key);
	}

	/** Every particle emitter's settings (saved, or the defaults), resolved against the current model. */
	public List<ParticleSettings> particles() {
		return model == null ? List.of() : CosmeticSettingsFile.particles(model, savedParticles);
	}

	/** Its armor parts (see ArmorPart), from the settings file. */
	/** How big it makes the player look ({@code "player": {"scale": ...}} in the settings file), 1 by default. */
	public float bodyScale() {
		if (!(settingsRoot.get("player") instanceof com.google.gson.JsonObject body) || !(body.get("scale") instanceof com.google.gson.JsonPrimitive value) || !value.isNumber()) {
			return 1;
		}
		return dev.orbit.cosmetic.common.model.BodyParts.clampScale(value.getAsFloat());
	}

	public List<dev.orbit.cosmetic.common.armor.ArmorPart> armorParts() {
		return model == null ? List.of() : CosmeticSettingsFile.armorParts(model, settingsRoot);
	}

	/** What this cosmetic looks like in the equipped list published to Orbit Cloud. */
	public EquippedCosmetic toEquipped() {
		return new EquippedCosmetic(asset, displayName(), animationSettings(), physicsLinks(), style, particles(), replacedParts(), textureAnimations(), armorParts(),
			bodyScale());
	}

	/**
	 * The animated textures (frames stacked in the image): as set in the settings file ({@code "textures"}, by
	 * texture name), else as Blockbench saved them in the model.
	 */
	public List<dev.orbit.cosmetic.common.anim.TextureAnimation> textureAnimations() {
		if (model == null) {
			return List.of();
		}
		List<dev.orbit.cosmetic.common.anim.TextureAnimation> defaults = dev.orbit.cosmetic.common.anim.TextureAnimation.defaults(model.textures());
		com.google.gson.JsonObject saved = settingsRoot.get("textures") instanceof com.google.gson.JsonObject object ? object : null;
		List<dev.orbit.cosmetic.common.anim.TextureAnimation> result = new ArrayList<>();
		for (int i = 0; i < model.textures().size() && result.size() < dev.orbit.cosmetic.common.anim.TextureAnimation.MAX_PER_COSMETIC; i++) {
			var texture = model.textures().get(i);
			int index = i;
			if (saved != null && saved.get(texture.name()) instanceof com.google.gson.JsonObject json) {
				var animation = new dev.orbit.cosmetic.common.anim.TextureAnimation(i, number(json, "frame_width", texture.width()),
					number(json, "frame_height", texture.height()), number(json, "frame_ticks", 1));
				if (animation.frames(texture) > 1) {
					result.add(animation);
				}
				continue;
			}
			defaults.stream().filter(animation -> animation.texture() == index).findFirst().ifPresent(result::add);
		}
		return List.copyOf(result);
	}

	private static int number(com.google.gson.JsonObject json, String key, int fallback) {
		try {
			return json.has(key) ? json.get(key).getAsInt() : fallback;
		} catch (RuntimeException e) {
			return fallback;
		}
	}

	/** The chosen alternate texture, from 0. */
	public int style() {
		return style;
	}

	/** The tile's top and bottom colours from the settings file ({@code "gradient"}), or null. */
	public int[] gradient() {
		return gradient;
	}

	/** Settings for every animation of the model, in model order. */
	public List<AnimationSettings> animationSettings() {
		if (model == null) {
			return List.of();
		}
		List<AnimationSettings> result = new ArrayList<>(model.animations().size());
		for (AnimationClip clip : model.animations()) {
			AnimationSettings saved = savedSettings.get(clip.name());
			result.add(saved != null ? saved : AnimationSettings.defaultsFor(clip));
		}
		return result;
	}
}
