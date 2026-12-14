# Orbit Settings API

Settings screens in [Orbit](https://orbitcosmetics.dev)'s look, for any Fabric mod. You describe your settings, and
the library draws them, with your mod's own accent colour and background.

* **Rows:** toggles, sliders, choices, buttons, colours (with a picker), key bindings, text fields, headings and
  sub-pages.
* **Layout:** a sidebar of categories, smooth scrolling, and links and a footer if you want them.
* **Configure buttons:** in Mod Menu's list, for every mod that registers. A mod's own Mod Menu screen still wins.
* **Other mods:** a dropdown in the header switches to the settings of every other mod using the library (Orbit
  included).
* **Saving (optional):** the library can keep a JSON file in `config/` for you, or you save your own config when
  something changes.
* **The player decides:** menu animations, Minecraft's buttons instead of the flat ones, and whether a grid shows or
  moves are the player's choices. With Orbit installed they come from Orbit's settings; without it, from the
  library's own page (also in the dropdown). Your style applies where the player has no say.

Licence: MIT. Mod id `orbit_settings_api`, packages `dev.orbit.settings.api` (yours to use) and
`dev.orbit.settings.impl` / `dev.orbit.settings.ui` (the library's insides, which may change).

## Versions

One jar per Minecraft version: `orbit-settings-api-<library version>+mc<Minecraft version>`, for Fabric on 1.20.1,
1.21.1, 1.21.8, 1.21.10, 1.21.11, 26.1, 26.2, 26.3 and 26.4 (each also runs on the releases its Orbit jar covers, such
as 1.21.6 to 1.21.8). Carry it inside your mod's jar (jar-in-jar). When several mods carry it, Fabric Loader runs the
newest copy only, so your mod never needs Orbit installed. Every version and its sources are listed on
[catalog.orbitcosmetics.dev](https://catalog.orbitcosmetics.dev/#/project/orbit-settings-api).

## Adding it to your mod

It is in the Gravity Studios catalogue's Maven repository. In your mod's `build.gradle`:

```groovy
repositories {
	maven { url = 'https://api.orbitcosmetics.dev/v1/catalog/maven' }
}

dependencies {
	implementation 'dev.orbit:orbit-settings-api:1.1.0+mc26.3'
	// Inside your jar: players need nothing else.
	include 'dev.orbit:orbit-settings-api:1.1.0+mc26.3'
}
```

Before 26.1 (where Minecraft is obfuscated and Loom remaps mods), use `modImplementation` instead of
`implementation`. Sources jars are published too, so your IDE shows the library's code and comments.

To try a change to the library in your mod before it is released, `./gradlew :Mod:26.3:publishSettingsApiPublicationToMavenLocal`
in Orbit's repository puts it in your computer's own Maven repository (`~/.m2`), found through `mavenLocal()`.

Releasing a new version (Orbit's maintainers): raise `settings_api_version` in `gradle.properties`, then
`./gradlew settingsApiRelease` puts every Fabric version's jar and sources jar into Orbit Cloud's releases folder,
where the catalogue and its Maven repository offer them.

In your `fabric.mod.json`, name the class that registers your settings, and depend on the library:

```json
"entrypoints": {
	"orbit_settings_api": ["com.example.mymod.MySettings"]
},
"depends": {
	"orbit_settings_api": ">=1.1.0"
}
```

## Registering settings

```java
public final class MySettings implements OrbitSettingsEntrypoint {
	// The library keeps config/my_mod.json (optional: see "Saving").
	public static final ConfigFile<Config> CONFIG = ConfigFile.of("my_mod", Config.class, Config::new);

	public static final class Config {
		public boolean enabled = true;
		public double strength = 0.5;
		public Mode mode = Mode.SOFT;
		public int color = 0x4DA6FF;
		public String label = "";
	}

	@Override
	public void register() {
		Config config = CONFIG.get();
		OrbitSettings.mod("my_mod")
			.style(Style.accent(0xFF4DA6FF).background(Background.solid(0xFF101820).grid()))
			.saves(CONFIG)
			.link("github", Component.literal("Source code"), "https://github.com/me/my_mod")
			.category("general", page -> page
				.heading(Component.translatable("my_mod.settings.heading.main"))
				.toggle("enabled", () -> config.enabled, v -> config.enabled = v)
				.slider("strength", 0, 1, 0.05, () -> config.strength, v -> config.strength = v)
				.choice("mode", Mode.values(), () -> config.mode, v -> config.mode = v)
				.color("color", () -> config.color, v -> config.color = v)
				.text("label", () -> config.label, v -> config.label = v)
				.key("zoom", MyKeys.ZOOM)
				.page("advanced", advanced -> advanced
					.action("reset", () -> Component.translatable("my_mod.settings.reset.button"), MySettings::reset)));
	}
}
```

The entrypoint runs the first time any settings screen (or Mod Menu's list) asks for the mods. Registering from
your own client initializer with `OrbitSettings.mod("my_mod")` works too.

Opening your screen yourself, from a key or a button of your own:

```java
OrbitSettings.open("my_mod");                     // over the current screen
Screen screen = OrbitSettings.screen("my_mod", parent);
```

### Rows

| Row | What it is |
|---|---|
| `heading(text)` | A title between rows. |
| `toggle(id, get, set)` | A switch. |
| `slider(id, min, max, step, get, set[, format])` | A slider. It shows whole numbers when the step is whole, otherwise two decimals; `format` changes that. |
| `choice(id, values, get, set)` | A drop-down list of an enum's values. |
| `action(id, label, run)` | A button. `label` is read each time it is drawn. |
| `color(id, get, set)` | A colour as `0xRRGGBB`: a swatch that opens a picker with presets and a hex code field. |
| `key(id, mapping)` | One of the game's key bindings: click, then press a key (Escape unbinds it). |
| `text(id, get, set)` | A text field: Enter or clicking elsewhere keeps the text, Escape cancels. |
| `page(id, build)` | A button opening a page of its own (without the sidebar), built like a category. |

A category is built again each time it is shown, so rows can depend on other settings (add a row only
`if (config.enabled)`).

### Reset buttons

Add `.resetsTo(value)` right after a setting to give it a default. Once the player changes the setting away from
it, a reset button shows by the control and puts the default back:

```java
Config defaults = new Config();
page.toggle("enabled", () -> config.enabled, v -> config.enabled = v).resetsTo(defaults.enabled)
	.slider("strength", 0, 1, 0.05, () -> config.strength, v -> config.strength = v).resetsTo(defaults.strength);
```

A toggle takes a boolean, a slider a number, a choice one of its values, a colour `0xRRGGBB` and a text row a
string. Key rows reset to the binding's own default without being told. Headings, actions and sub-pages have no
value, so `resetsTo` throws on them (as it does for a value of the wrong kind).

### Texts

Texts come from your language files, under `<mod id>.settings` (`translations(prefix)` changes the prefix):

| Key | Text |
|---|---|
| `my_mod.settings.title` | Your mod's name in the header and the dropdown (or `name(Component)`; otherwise the mod id). |
| `my_mod.settings.category.general` | A category's name in the sidebar. |
| `my_mod.settings.enabled` | A row's title. |
| `my_mod.settings.enabled.description` | The smaller text under it (optional). |
| `my_mod.settings.mode.soft` | A choice's value (the enum constant, lower case). |

A key binding's title is the binding's own name.

### Style

`Style.accent(color)` colours switches, sliders, checkboxes and main buttons (`0xAARRGGBB`). Text on the accent
turns dark by itself when the colour is light. `.background(...)` picks what is behind the screen:

| Background | Looks like |
|---|---|
| `Background.vanilla()` | Minecraft's own menu background. |
| `Background.solid(color)` | A plain colour. |
| `Background.solid(color).grid()` | A plain colour with Orbit's grid. |
| `Background.solid(color).movingGrid()` | The same with the grid drifting. |
| `Background.orbit()` | Orbit's dark background with its grid. |

`Style.ORBIT` is Orbit's own red look.

### Saving

There are two ways:

* `ConfigFile.of(name, Class, defaults)` keeps a class's public fields in `config/<name>.json` (with Gson; a field
  missing from the file keeps its default). `ModSettings.saves(file)` saves it whenever a setting changes and when
  the screen closes. A file that cannot be read is renamed `.broken` instead of being written over.
* With a config of your own, `onSave(runnable)` is called at the same moments.

### Other options

* `link(icon, label, url)`: an icon button in the top right corner that opens a web page (Minecraft asks first).
  The icon is one of the library's: `web`, `github`, `discord`, and more in
  `assets/orbit_settings_api/textures/gui/sprites/icon`.
* `footer(() -> text)`: a line at the bottom of the sidebar, such as your version.
* `select(categoryId)`: the category to open on next time (by default, the one shown last).

## Forge and NeoForge

The library is published for Fabric only. Orbit's Forge and NeoForge builds carry the same code inside Orbit's own
jar, and give registered mods the Config button in Forge's and NeoForge's mod lists.
