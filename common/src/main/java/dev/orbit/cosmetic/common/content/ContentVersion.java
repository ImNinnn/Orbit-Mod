package dev.orbit.cosmetic.common.content;

import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * One version of a project: its files (the primary one is what gets installed), the Minecraft versions and loaders it
 * is for, the projects it needs, and its release type ("release", "beta" or "alpha").
 */
public record ContentVersion(String source, String projectId, String id, String name, String versionNumber, List<String> gameVersions,
	List<String> loaders, List<File> files, List<Dependency> dependencies, long published, String type) {

	/** A file of a version; {@code url} is null when the source does not allow downloading it elsewhere. */
	public record File(@Nullable String url, String filename, @Nullable String sha1, long size, boolean primary) {
	}

	/** Another project this version needs (or works with); its version is optional. */
	public record Dependency(@Nullable String projectId, @Nullable String versionId, boolean required) {
	}

	/** The file to install: the primary one, or the first. */
	public @Nullable File primaryFile() {
		return files.stream().filter(File::primary).findFirst().orElse(files.isEmpty() ? null : files.get(0));
	}
}
