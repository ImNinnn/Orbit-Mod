package dev.orbit.settings.api;

/**
 * A Fabric mod's way in: listed under {@code "orbit_settings_api"} in its fabric.mod.json entrypoints, it is called
 * once, the first time settings are shown, to describe its settings through {@link OrbitSettings#mod}.
 */
@FunctionalInterface
public interface OrbitSettingsEntrypoint {
	void register();
}
