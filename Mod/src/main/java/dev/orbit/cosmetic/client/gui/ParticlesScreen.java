package dev.orbit.cosmetic.client.gui;

import dev.orbit.cosmetic.client.OrbitClient;
import dev.orbit.cosmetic.client.compat.Compat;
import dev.orbit.settings.ui.FlatButton;
import dev.orbit.settings.ui.FlatCycle;
import dev.orbit.cosmetic.client.library.EmoteLibrary;
import dev.orbit.cosmetic.client.library.LocalCosmetic;
import dev.orbit.cosmetic.common.anim.ParticleSettings;
import dev.orbit.cosmetic.common.emote.EmoteMode;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * The particle emitters of a cosmetic (its Particles tab) or of an emote (its settings' first tab, with the Standard /
 * Mobile choice at the top): every group that makes particles, each with its texture and whether it is on.
 */
public final class ParticlesScreen extends EditorScreen {
	private final EmoteLibrary.@Nullable LocalEmote emote;

	ParticlesScreen(Screen parent, EditorTarget target) {
		super(Component.translatable(target.emote() != null ? "orbit_cosmetic.emote_settings.title" : "orbit_cosmetic.particles.title", target.name()),
			Component.translatable("orbit_cosmetic.particles.subtitle", ParticleSettings.MAX_PER_PLAYER), parent, target, Tab.PARTICLES);
		this.emote = target.emote();
	}

	/** A cosmetic's Particles tab. */
	public static ParticlesScreen forCosmetic(Screen parent, LocalCosmetic cosmetic) {
		return new ParticlesScreen(parent, EditorTarget.of(cosmetic));
	}

	/** An emote's settings: its particles and whether it is Standard or Mobile. */
	public static ParticlesScreen forEmote(Screen parent, EmoteLibrary.LocalEmote emote) {
		return new ParticlesScreen(parent, EditorTarget.of(emote));
	}

	@Override
	protected void build() {
		int right = left() + rowWidth();
		if (emote != null) {
			EmoteLibrary emotes = OrbitClient.get().emotes();
			int row = nextRow();
			name(row, Component.translatable("orbit_cosmetic.emote_settings.mode").getString(), Component.translatable("orbit_cosmetic.emote_settings.mode.detail"), rowWidth() - 128);
			FlatButton mode = add(row, FlatCycle.of(right - 124, 0, 124, 20, Component.empty(), List.of(EmoteMode.values()),
				emotes.mode(emote), value -> Component.translatable("orbit_cosmetic.menu.emote.mode." + value.name().toLowerCase(Locale.ROOT)),
				value -> Component.translatable(value == EmoteMode.MOBILE ? "orbit_cosmetic.menu.emote.mobile_hint" : "orbit_cosmetic.menu.emote.standard_hint"),
				value -> emotes.setMode(emote, value)));
			if (emote.animation().isMobile()) {
				// It has animations for player states: always Mobile.
				mode.active = false;
				mode.setTooltip(Tooltip.create(Component.translatable("orbit_cosmetic.emote_settings.mode.walking")));
			}
		}
		List<ParticleSettings> particles = target.particles();
		if (particles.isEmpty()) {
			paragraph(Component.translatable("orbit_cosmetic.particles.empty"));
		}
		for (ParticleSettings settings : particles) {
			int row = nextRow();
			name(row, target.model().bones().get(settings.bone()).name(), Component.literal(textureName(target, settings.texture())), rowWidth() - 238);
			FlatButton toggle = add(row, FlatCycle.onOff(right - 234, 0, 106, 20, Component.translatable("orbit_cosmetic.particles.enabled"),
				settings.enabled(), Component.translatable("orbit_cosmetic.particles.enabled.tooltip"), value -> target.set(currentOf(settings.bone()).withEnabled(value))));
			toggle.active = target.editable() && settings.texture() >= 0;
			add(row, new FlatButton(right - 124, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.edit"), null, FlatButton.Style.SECONDARY,
				b -> Compat.setScreen(new ParticleEditScreen(this, target, settings.bone())))).active = target.editable();
			add(row, new FlatButton(right - 60, 0, 60, 20, Component.translatable("orbit_cosmetic.physics.remove"), null, FlatButton.Style.SECONDARY, b -> {
				target.remove(settings.bone());
				rebuildWidgets();
			})).active = target.editable();
		}
	}

	@Override
	protected List<FlatButton> footer() {
		FlatButton add = new FlatButton(0, 0, 0, 20, Component.translatable("orbit_cosmetic.particles.add"), "plus", FlatButton.Style.PRIMARY,
			b -> Compat.setScreen(new PartTreeScreen(this, target.model(), bone -> target.get(bone) != null, bone -> {
				target.add(bone);
				Compat.setScreen(target.get(bone) != null ? new ParticleEditScreen(this, target, bone) : this);
			})));
		add.active = target.editable() && target.model() != null && target.particles().size() < ParticleSettings.MAX_EMITTERS;
		return List.of(add);
	}

	private ParticleSettings currentOf(int bone) {
		ParticleSettings current = target.get(bone);
		return current != null ? current : ParticleSettings.defaults(bone, -1);
	}

	static String textureName(EditorTarget target, int texture) {
		return texture >= 0 && texture < target.model().textures().size() ? target.model().textures().get(texture).name()
			: Component.translatable("orbit_cosmetic.particles.no_texture").getString();
	}
}
