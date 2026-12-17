package dev.orbit.cosmetic.common.protocol;

import dev.orbit.cosmetic.common.anim.AnimationSettings;
import dev.orbit.cosmetic.common.armor.ArmorPart;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.PhysicsLink;
import dev.orbit.cosmetic.common.anim.TextureAnimation;
import dev.orbit.cosmetic.common.model.ArmsPart;

import java.util.List;

/**
 * One cosmetic in a player's equipped configuration: which asset, how its animations are assigned, which parts
 * react to movement, and which of its alternate textures it is drawn with.
 *
 * @param name display name supplied by the wearer; informational only and never trusted for identity
 * @param animations settings per animation index of the asset
 * @param physics movement-driven parts (see {@link PhysicsLink})
 * @param style the alternate texture, from 0 (see {@link dev.orbit.cosmetic.common.model.TextureStyles})
 * @param particles its particle emitters (see {@link ParticleSettings})
 * @param replaces the player's own parts it hides (see {@link dev.orbit.cosmetic.common.model.BodyParts}); 0 for none
 * @param textures its animated textures (see {@link TextureAnimation})
 * @param armor its armor parts (see {@link ArmorPart})
 * @param scale how much bigger the player looks with it (see BodyParts#clampScale); 1 to leave the player's size
 * @param cape how much the wearer's cape swings with it (0: not at all, so it does not go through a backpack; 1: as usual)
 * @param arms its parts for slim or for classic arms only (see {@link ArmsPart})
 */
public record EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles,
	int replaces, List<TextureAnimation> textures, List<ArmorPart> armor, float scale, float cape, List<ArmsPart> arms) {
	public EquippedCosmetic {
		scale = dev.orbit.cosmetic.common.model.BodyParts.clampScale(scale);
		cape = Float.isFinite(cape) ? Math.max(0, Math.min(1, cape)) : 1;
		arms = arms == null ? List.of() : List.copyOf(arms);
		armor = armor == null ? List.of() : List.copyOf(armor);
		animations = List.copyOf(animations);
		physics = physics == null ? List.of() : List.copyOf(physics);
		particles = particles == null ? List.of() : List.copyOf(particles);
		replaces &= dev.orbit.cosmetic.common.model.BodyParts.all();
		textures = textures == null ? List.of() : List.copyOf(textures);
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles,
		int replaces, List<TextureAnimation> textures, List<ArmorPart> armor, float scale) {
		this(asset, name, animations, physics, style, particles, replaces, textures, armor, scale, 1, List.of());
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles,
		int replaces, List<TextureAnimation> textures, List<ArmorPart> armor) {
		this(asset, name, animations, physics, style, particles, replaces, textures, armor, 1);
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles,
		int replaces, List<TextureAnimation> textures) {
		this(asset, name, animations, physics, style, particles, replaces, textures, List.of());
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles,
		int replaces) {
		this(asset, name, animations, physics, style, particles, replaces, List.of());
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style, List<ParticleSettings> particles) {
		this(asset, name, animations, physics, style, particles, 0);
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics, int style) {
		this(asset, name, animations, physics, style, List.of());
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations, List<PhysicsLink> physics) {
		this(asset, name, animations, physics, 0, List.of());
	}

	public EquippedCosmetic(AssetId asset, String name, List<AnimationSettings> animations) {
		this(asset, name, animations, List.of(), 0, List.of());
	}

	public EquippedCosmetic withParticles(List<ParticleSettings> value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, value, replaces, textures, armor, scale, cape, arms);
	}

	public EquippedCosmetic withStyle(int value) {
		return new EquippedCosmetic(asset, name, animations, physics, value, particles, replaces, textures, armor, scale, cape, arms);
	}

	public EquippedCosmetic withTextures(List<TextureAnimation> value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, particles, replaces, value, armor, scale, cape, arms);
	}

	public EquippedCosmetic withArmor(List<ArmorPart> value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, particles, replaces, textures, value, scale, cape, arms);
	}

	public EquippedCosmetic withScale(float value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, particles, replaces, textures, armor, value, cape, arms);
	}

	public EquippedCosmetic withCape(float value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, particles, replaces, textures, armor, scale, value, arms);
	}

	public EquippedCosmetic withArms(List<ArmsPart> value) {
		return new EquippedCosmetic(asset, name, animations, physics, style, particles, replaces, textures, armor, scale, cape, value);
	}
}
