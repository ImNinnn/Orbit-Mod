package dev.orbit.cosmetic.common.content;

import java.nio.file.Path;

/** A mod the game loaded from its mods folder: its ID, name and version as the loader has them, and its file. */
public record LoadedMod(String id, String name, String version, Path file) {
}
