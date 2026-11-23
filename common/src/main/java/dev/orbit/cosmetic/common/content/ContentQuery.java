package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

/**
 * What the game is, for picking versions: the Minecraft version and the loader (fabric, forge, neoforge). Resource
 * packs, shaders and datapacks ignore the loader.
 */
public record ContentQuery(String minecraft, String loader) {
	/** The loader to filter on for a kind, or null when it does not depend on one. */
	public @Nullable String loaderFor(ContentKind kind) {
		return kind.usesLoader() ? loader : null;
	}
}
