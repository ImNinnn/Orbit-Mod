package dev.orbit.cosmetic.common.protocol;

import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.anim.TextureAnimation;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * An emote as published to Orbit Cloud: which file (SHA-256), whether it keeps playing while the player moves, a
 * number that changes every time an emote starts (so playing the same emote again restarts it), and its particles.
 *
 * @param textures its animated textures as the player set them, or null: as the emote file has them
 */
public record EmoteSignal(String sha256, boolean mobile, int seq, List<ParticleSettings> particles, List<TextureAnimation> textures) {
	public EmoteSignal {
		particles = particles == null ? List.of() : List.copyOf(particles);
		textures = textures == null ? null : List.copyOf(textures);
	}
}
