package dev.orbit.cosmetic.common.content;

import java.util.Locale;

/**
 * The kinds of content the Content menu installs, with where each goes in the game folder and what the sources call
 * it. Datapacks go to Orbit's own folder, copied into every new world.
 */
public enum ContentKind {
	MOD("mod", "mods", 6),
	RESOURCE_PACK("resourcepack", "resourcepacks", 12),
	SHADER("shader", "shaderpacks", 6552),
	DATAPACK("datapack", "Orbit/Datapacks", 6945);

	/** Modrinth's (and Gravity's) project type. */
	public final String modrinthType;
	/** The folder in the game directory (datapacks: Orbit's, copied into each new world). */
	public final String folder;
	/** CurseForge's class ID (Minecraft: mods 6, resource packs 12, shaders 6552, data packs 6945). */
	public final int curseForgeClass;

	ContentKind(String modrinthType, String folder, int curseForgeClass) {
		this.modrinthType = modrinthType;
		this.folder = folder;
		this.curseForgeClass = curseForgeClass;
	}

	/** Whether this kind is made for a mod loader (only mods are). */
	public boolean usesLoader() {
		return this == MOD;
	}

	public String id() {
		return name().toLowerCase(Locale.ROOT);
	}
}
